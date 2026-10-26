#!/usr/bin/env node
/**
 * JANSAARTHI AI — Scheme Database Ingestion & Accuracy Synchronization CLI
 * Milestone 1.1: Scheme Data Quality and Accuracy Refinement (SIH26092)
 *
 * Imports and refines the 100 government schemes from RAG metadata into MongoDB.
 *
 * Principles:
 * - Dry-run mode by default (no writes without explicit `--apply`).
 * - Unknown jurisdiction, missing state applicability, and unverified lifecycle status
 *   remain `unknown` or `[]` rather than assuming Central / All India / Active.
 * - Target group (`targetGroupOrPurpose`) is strictly separated from `eligibilityCriteria`.
 * - Catalogue platform (`sourcePlatform` / `catalogueSource`) is distinguished from official
 *   primary government sources (`sourceName`, `sourceUrl`, `officialApplicationUrl`).
 * - Generic portal homepages (e.g., https://www.myscheme.gov.in) are never stored as `sourceUrl`.
 * - Preserves already-verified existing records without resetting or dropping the database.
 * - Preserves existing `users` collection and sanitizes connection logs.
 */

const fs = require('fs');
const path = require('path');
const mongoose = require('mongoose');
require('dotenv').config({ path: path.resolve(__dirname, '../.env') });

const Scheme = require('../src/models/Scheme');

const UNION_TERRITORIES = new Set([
    'delhi',
    'nct of delhi',
    'puducherry',
    'chandigarh',
    'jammu and kashmir',
    'ladakh',
    'lakshadweep',
    'andaman and nicobar islands',
    'dadra and nagar haveli and daman and diu'
]);

const VALID_SCHEME_STATUSES = new Set(['Active', 'Discontinued', 'Proposed', 'unknown']);
const VALID_APPLICATION_STATUSES = new Set(['Open', 'Closed', 'Upcoming', 'unknown']);

/**
 * Sanitizes MongoDB connection URIs by redacting passwords and user credentials.
 */
function sanitizeUri(uri) {
    if (!uri) return '';
    return uri.replace(/:\/\/([^:]+):([^@]+)@/g, '://***:***@');
}

/**
 * Locates the scheme metadata file across canonical repository locations.
 */
function locateMetadataFile() {
    const candidatePaths = [
        path.resolve(__dirname, '../RAG/semantic_index/scheme_metadata.json'),
        path.resolve(__dirname, '../../RAG/semantic_index/scheme_metadata.json'),
        path.resolve(__dirname, '../../backend/RAG/semantic_index/scheme_metadata.json')
    ];

    for (const p of candidatePaths) {
        if (fs.existsSync(p)) {
            return p;
        }
    }
    throw new Error(`scheme_metadata.json not found in candidate paths: ${candidatePaths.join(', ')}`);
}

/**
 * Parses key-value pairs from the raw LangChain document string.
 */
function parseDocumentText(docText) {
    const result = {};
    if (!docText || typeof docText !== 'string') return result;

    const lines = docText.split('\n');
    for (const line of lines) {
        const colonIdx = line.indexOf(':');
        if (colonIdx !== -1) {
            const key = line.substring(0, colonIdx).trim();
            const value = line.substring(colonIdx + 1).trim();
            result[key] = value;
        }
    }
    return result;
}

/**
 * Derives government jurisdiction from explicit source authority strings.
 * Rules:
 * - Missing / ambiguous authority -> `governmentLevel: 'unknown'`, `applicableStates: []`.
 * - "Ministry of ..." or "Government of India" -> `governmentLevel: 'Central'`, `applicableStates: []`
 *   (because state coverage is not specified unless explicitly provided in source).
 * - "Government of <State/UT>" -> `'State'` or `'Union Territory'` with `applicableStates: [<State/UT>]`.
 */
function deriveGovernmentContext(ministryOrDept, explicitStates = null) {
    const cleanStates = Array.isArray(explicitStates)
        ? explicitStates.map(s => String(s).trim()).filter(Boolean)
        : (typeof explicitStates === 'string' && explicitStates.trim()
            ? explicitStates.split(',').map(s => s.trim()).filter(Boolean)
            : []);

    if (!ministryOrDept || typeof ministryOrDept !== 'string' || !ministryOrDept.trim()) {
        return {
            governmentLevel: 'unknown',
            applicableStates: cleanStates,
            ministry: null,
            department: null,
            geographicalCriteria: cleanStates.length > 0 ? cleanStates.join(', ') : null
        };
    }

    const trimmed = ministryOrDept.trim();

    if (/^Government of India$/i.test(trimmed)) {
        return {
            governmentLevel: 'Central',
            applicableStates: cleanStates,
            ministry: trimmed,
            department: null,
            geographicalCriteria: cleanStates.length > 0 ? cleanStates.join(', ') : null
        };
    }

    if (/^(Government of|Administration of|UT of)\s+/i.test(trimmed)) {
        const regionName = trimmed.replace(/^(Government of|Administration of|UT of)\s+/i, '').trim();
        if (!regionName) {
            return {
                governmentLevel: 'unknown',
                applicableStates: cleanStates,
                ministry: null,
                department: trimmed,
                geographicalCriteria: null
            };
        }
        const isUT = UNION_TERRITORIES.has(regionName.toLowerCase());
        const states = cleanStates.length > 0 ? cleanStates : [regionName];
        return {
            governmentLevel: isUT ? 'Union Territory' : 'State',
            applicableStates: states,
            ministry: trimmed,
            department: null,
            geographicalCriteria: regionName
        };
    }

    if (/^Ministry of\s+/i.test(trimmed) || /^Union Ministry\b/i.test(trimmed)) {
        return {
            governmentLevel: 'Central',
            applicableStates: cleanStates,
            ministry: trimmed,
            department: null,
            geographicalCriteria: cleanStates.length > 0 ? cleanStates.join(', ') : null
        };
    }

    // Ambiguous authority string without Central/State prefix remains unknown
    return {
        governmentLevel: 'unknown',
        applicableStates: cleanStates,
        ministry: null,
        department: trimmed,
        geographicalCriteria: cleanStates.length > 0 ? cleanStates.join(', ') : null
    };
}

/**
 * Parses actual eligibility rules only if explicitly supplied in source metadata.
 * Rejects synthetic "Target: ..." placeholders.
 */
function parseExplicitEligibility(rawValue) {
    if (!rawValue) return [];
    const items = Array.isArray(rawValue)
        ? rawValue
        : String(rawValue).split(/[;\n]+/);

    return items
        .map(v => (typeof v === 'string' ? v.trim() : ''))
        .filter(v => v.length > 0 && !/^Target:\s*/i.test(v));
}

/**
 * Transforms a raw scheme metadata record into the Milestone 1.1 MongoDB Scheme document format.
 */
function mapRawRecordToScheme(rawRecord) {
    const parsedDoc = parseDocumentText(rawRecord.document);

    const schemeId = (rawRecord.scheme_id || parsedDoc.scheme_id || '').trim().toUpperCase();
    const schemeName = (rawRecord.scheme_name || parsedDoc.scheme_name || '').trim();
    const category = (rawRecord.category || parsedDoc.category || '').trim();

    const rawSourcePlatform = (rawRecord.source_platform || parsedDoc.source_platform || '').trim() || null;
    const ministryOrDept = (rawRecord.ministry_or_department || parsedDoc.ministry_or_department || '').trim() || null;
    const targetGroupOrPurpose = (rawRecord.target_group_or_purpose || parsedDoc.target_group_or_purpose || '').trim() || null;
    const schemeLaunchDate = (rawRecord.scheme_launch_date || parsedDoc.scheme_launch_date || '').trim() || null;
    const dataStatus = (rawRecord.data_status || parsedDoc.data_status || '').trim() || null;
    const embeddingId = rawRecord.embedding_id || (schemeId ? `scheme-${schemeId}` : null);

    const explicitStates = rawRecord.applicable_states || parsedDoc.applicable_states || null;
    const govContext = deriveGovernmentContext(ministryOrDept, explicitStates);

    const rawLifecycleStatus = (rawRecord.scheme_status || parsedDoc.scheme_status || '').trim();
    const schemeStatus = VALID_SCHEME_STATUSES.has(rawLifecycleStatus) ? rawLifecycleStatus : 'unknown';

    const rawAppStatus = (rawRecord.application_status || parsedDoc.application_status || '').trim();
    const applicationStatus = VALID_APPLICATION_STATUSES.has(rawAppStatus) ? rawAppStatus : 'unknown';

    const explicitEligibility = parseExplicitEligibility(rawRecord.eligibility_criteria || parsedDoc.eligibility_criteria);
    const eligibilityVerificationStatus = (rawRecord.eligibility_verification_status === 'Verified' && explicitEligibility.length > 0)
        ? 'Verified'
        : 'Unverified';

    const verificationStatus = (rawRecord.verification_status === 'Verified' || rawRecord.verification_status === 'Pending Review')
        ? rawRecord.verification_status
        : 'Unverified';

    // Source traceability: keep official primary source separate from catalogue platform
    const rawSourceName = (rawRecord.source_name || parsedDoc.source_name || '').trim() || null;
    const sourceName = (rawSourceName && rawSourceName.toLowerCase() !== (rawSourcePlatform || '').toLowerCase())
        ? rawSourceName
        : null;

    const sourceUrl = Scheme.sanitizeSpecificUrl(rawRecord.source_url || parsedDoc.source_url || null);
    const officialApplicationUrl = Scheme.sanitizeSpecificUrl(rawRecord.official_application_url || parsedDoc.official_application_url || null);
    const officialGuidelinesUrl = Scheme.sanitizeSpecificUrl(rawRecord.official_guidelines_url || parsedDoc.official_guidelines_url || null);

    const shortDescription = (rawRecord.short_description || parsedDoc.short_description || '').trim() || null;
    const fullDescription = (rawRecord.full_description || parsedDoc.full_description || '').trim() || null;

    const record = {
        schemeId,
        schemeName,
        shortDescription,
        fullDescription,
        category,
        subcategory: (rawRecord.subcategory || parsedDoc.subcategory || '').trim() || null,

        // Government Context
        governmentLevel: govContext.governmentLevel,
        ministry: govContext.ministry,
        department: govContext.department,
        applicableStates: govContext.applicableStates,
        implementingAgency: (rawRecord.implementing_agency || parsedDoc.implementing_agency || '').trim() || null,

        // Beneficiary & Target Group (Strictly separated from eligibilityCriteria)
        targetGroupOrPurpose,
        targetBeneficiaries: targetGroupOrPurpose ? [targetGroupOrPurpose] : [],
        targetGroups: targetGroupOrPurpose ? [targetGroupOrPurpose] : [],
        occupation: [],
        ageCriteria: { minAge: null, maxAge: null, description: null },
        incomeCriteria: { maxIncome: null, currency: 'INR', description: null },
        socialCategoryCriteria: [],
        geographicalCriteria: govContext.geographicalCriteria,

        // Benefits (Preserve null where raw data is absent)
        benefitType: null,
        minimumBenefit: null,
        maximumBenefit: null,
        subsidyDetails: null,
        loanDetails: null,
        interestDetails: null,
        otherBenefits: [],

        // Application & Official Eligibility Information
        requiredDocuments: [],
        eligibilityCriteria: explicitEligibility,
        eligibilityVerificationStatus,
        applicationProcess: null,
        officialApplicationUrl,
        officialGuidelinesUrl,

        // Lifecycle, Verification & Source Traceability
        schemeStatus,
        applicationStatus,
        verificationStatus,
        sourcePlatform: rawSourcePlatform,
        catalogueSource: rawSourcePlatform,
        sourceName,
        sourceUrl,
        lastUpdatedAt: parsedDoc.last_updated_at ? new Date(parsedDoc.last_updated_at) : null,
        lastVerifiedAt: verificationStatus === 'Verified' && parsedDoc.last_verified_at
            ? new Date(parsedDoc.last_verified_at)
            : null,

        // Provenance & RAG Compatibility
        schemeLaunchDate,
        dataStatus,
        embeddingId
    };

    record.dataCompleteness = Scheme.computeDataCompleteness(record);
    return record;
}

/**
 * Safely merges newly mapped catalog data with an existing MongoDB document.
 * Preserves ALL manually curated verified data (both record-level and eligibility-level)
 * while correcting unverified Milestone 1 inaccurate assumptions.
 */
function mergeWithExistingScheme(mappedRecord, existingDoc) {
    if (!existingDoc) {
        return { ...mappedRecord, dataCompleteness: Scheme.computeDataCompleteness(mappedRecord) };
    }

    const merged = { ...mappedRecord };

    // Preserve ALL curated record-level fields when the existing scheme is Verified
    if (existingDoc.verificationStatus === 'Verified') {
        merged.schemeName = existingDoc.schemeName || merged.schemeName;
        merged.shortDescription = existingDoc.shortDescription ?? merged.shortDescription;
        merged.fullDescription = existingDoc.fullDescription ?? merged.fullDescription;
        merged.category = existingDoc.category || merged.category;
        merged.subcategory = existingDoc.subcategory ?? merged.subcategory;

        merged.governmentLevel = existingDoc.governmentLevel || merged.governmentLevel;
        merged.ministry = existingDoc.ministry ?? merged.ministry;
        merged.department = existingDoc.department ?? merged.department;
        merged.applicableStates = Array.isArray(existingDoc.applicableStates)
            ? existingDoc.applicableStates
            : merged.applicableStates;
        merged.implementingAgency = existingDoc.implementingAgency ?? merged.implementingAgency;
        merged.geographicalCriteria = existingDoc.geographicalCriteria ?? merged.geographicalCriteria;

        merged.targetGroupOrPurpose = existingDoc.targetGroupOrPurpose ?? merged.targetGroupOrPurpose;
        merged.targetBeneficiaries = (Array.isArray(existingDoc.targetBeneficiaries) && existingDoc.targetBeneficiaries.length > 0)
            ? existingDoc.targetBeneficiaries
            : merged.targetBeneficiaries;
        merged.targetGroups = (Array.isArray(existingDoc.targetGroups) && existingDoc.targetGroups.length > 0)
            ? existingDoc.targetGroups
            : merged.targetGroups;
        merged.occupation = Array.isArray(existingDoc.occupation) ? existingDoc.occupation : merged.occupation;
        merged.ageCriteria = existingDoc.ageCriteria || merged.ageCriteria;
        merged.incomeCriteria = existingDoc.incomeCriteria || merged.incomeCriteria;
        merged.socialCategoryCriteria = Array.isArray(existingDoc.socialCategoryCriteria)
            ? existingDoc.socialCategoryCriteria
            : merged.socialCategoryCriteria;

        merged.benefitType = existingDoc.benefitType ?? merged.benefitType;
        merged.minimumBenefit = existingDoc.minimumBenefit ?? merged.minimumBenefit;
        merged.maximumBenefit = existingDoc.maximumBenefit ?? merged.maximumBenefit;
        merged.subsidyDetails = existingDoc.subsidyDetails ?? merged.subsidyDetails;
        merged.loanDetails = existingDoc.loanDetails ?? merged.loanDetails;
        merged.interestDetails = existingDoc.interestDetails ?? merged.interestDetails;
        merged.otherBenefits = Array.isArray(existingDoc.otherBenefits) ? existingDoc.otherBenefits : merged.otherBenefits;

        merged.requiredDocuments = Array.isArray(existingDoc.requiredDocuments) ? existingDoc.requiredDocuments : merged.requiredDocuments;
        merged.applicationProcess = existingDoc.applicationProcess ?? merged.applicationProcess;
        merged.officialApplicationUrl = Scheme.sanitizeSpecificUrl(existingDoc.officialApplicationUrl) || merged.officialApplicationUrl;
        merged.officialGuidelinesUrl = Scheme.sanitizeSpecificUrl(existingDoc.officialGuidelinesUrl) || merged.officialGuidelinesUrl;

        merged.schemeStatus = existingDoc.schemeStatus || merged.schemeStatus;
        merged.applicationStatus = existingDoc.applicationStatus || merged.applicationStatus;
        merged.verificationStatus = 'Verified';
        merged.sourcePlatform = existingDoc.sourcePlatform || merged.sourcePlatform;
        merged.catalogueSource = existingDoc.catalogueSource || merged.catalogueSource;
        merged.sourceName = existingDoc.sourceName ?? merged.sourceName;
        merged.sourceUrl = Scheme.sanitizeSpecificUrl(existingDoc.sourceUrl) || merged.sourceUrl;
        merged.lastUpdatedAt = existingDoc.lastUpdatedAt ?? merged.lastUpdatedAt;
        merged.lastVerifiedAt = existingDoc.lastVerifiedAt ?? merged.lastVerifiedAt;
        merged.schemeLaunchDate = existingDoc.schemeLaunchDate ?? merged.schemeLaunchDate;
        merged.dataStatus = existingDoc.dataStatus ?? merged.dataStatus;
    } else if (existingDoc.verificationStatus === 'Pending Review') {
        merged.verificationStatus = 'Pending Review';
        merged.sourceName = existingDoc.sourceName ?? merged.sourceName;
        merged.sourceUrl = Scheme.sanitizeSpecificUrl(existingDoc.sourceUrl) || merged.sourceUrl;
        merged.officialApplicationUrl = Scheme.sanitizeSpecificUrl(existingDoc.officialApplicationUrl) || merged.officialApplicationUrl;
        merged.officialGuidelinesUrl = Scheme.sanitizeSpecificUrl(existingDoc.officialGuidelinesUrl) || merged.officialGuidelinesUrl;
    }

    // Preserve verified eligibility rules separately even if overall record is Pending Review
    if (existingDoc.eligibilityVerificationStatus === 'Verified') {
        const cleanExistingElig = parseExplicitEligibility(existingDoc.eligibilityCriteria);
        if (cleanExistingElig.length > 0) {
            merged.eligibilityCriteria = cleanExistingElig;
            merged.eligibilityVerificationStatus = 'Verified';
            merged.ageCriteria = existingDoc.ageCriteria || merged.ageCriteria;
            merged.incomeCriteria = existingDoc.incomeCriteria || merged.incomeCriteria;
            merged.socialCategoryCriteria = Array.isArray(existingDoc.socialCategoryCriteria)
                ? existingDoc.socialCategoryCriteria
                : merged.socialCategoryCriteria;
            merged.occupation = Array.isArray(existingDoc.occupation)
                ? existingDoc.occupation
                : merged.occupation;
        }
    }

    // Always sanitize URLs and recompute completeness flags honestly
    merged.sourceUrl = Scheme.sanitizeSpecificUrl(merged.sourceUrl);
    merged.officialApplicationUrl = Scheme.sanitizeSpecificUrl(merged.officialApplicationUrl);
    merged.officialGuidelinesUrl = Scheme.sanitizeSpecificUrl(merged.officialGuidelinesUrl);
    merged.dataCompleteness = Scheme.computeDataCompleteness(merged);

    return merged;
}

/**
 * Determines whether an existing DB record contains Milestone 1 data-quality inaccuracies
 * requiring Milestone 1.1 correction.
 */
function detectRecordCorrectionNeeds(existingDoc) {
    if (!existingDoc) return ['new_record'];
    const reasons = [];

    if (existingDoc.verificationStatus !== 'Verified' && existingDoc.schemeStatus === 'Active') {
        reasons.push('assumed_active_without_verification');
    }
    if (Array.isArray(existingDoc.eligibilityCriteria) &&
        existingDoc.eligibilityCriteria.some(c => typeof c === 'string' && c.startsWith('Target:'))) {
        reasons.push('target_group_in_eligibility_criteria');
    }
    if (!existingDoc.targetGroupOrPurpose && Array.isArray(existingDoc.targetGroups) && existingDoc.targetGroups.length > 0) {
        reasons.push('missing_targetGroupOrPurpose_field');
    }
    if (Scheme.isGenericPortalHomepage(existingDoc.sourceUrl)) {
        reasons.push('homepage_used_as_sourceUrl');
    }
    if (existingDoc.governmentLevel === 'Central' &&
        existingDoc.verificationStatus !== 'Verified' &&
        Array.isArray(existingDoc.applicableStates) &&
        existingDoc.applicableStates.includes('All India')) {
        reasons.push('unverified_all_india_state_assumption');
    }
    if (!existingDoc.sourcePlatform || !existingDoc.catalogueSource) {
        reasons.push('missing_sourcePlatform_or_catalogueSource');
    }
    if (!existingDoc.dataCompleteness || typeof existingDoc.dataCompleteness.hasVerifiedEligibility !== 'boolean') {
        reasons.push('missing_dataCompleteness_flags');
    }

    return reasons;
}

/**
 * Validates a mapped scheme object according to model rules.
 */
function validateScheme(scheme) {
    const errors = [];
    if (!scheme.schemeId || !/^SCH\d{3,}$/i.test(scheme.schemeId)) {
        errors.push(`Invalid schemeId: '${scheme.schemeId}'. Expected format SCH###.`);
    }
    if (!scheme.schemeName || scheme.schemeName.length < 3) {
        errors.push(`Invalid schemeName: '${scheme.schemeName}'. Must be at least 3 characters.`);
    }
    if (!scheme.category) {
        errors.push('Missing category.');
    }
    return errors;
}

/**
 * Main import runner
 */
async function runImport(options = {}) {
    const isApply = options.apply || process.argv.includes('--apply');
    const isQuiet = options.quiet || false;

    const log = (...args) => {
        if (!isQuiet) console.log(...args);
    };

    log('================================================================');
    log('JANSAARTHI AI — Scheme Data Quality & Accuracy Sync (Milestone 1.1)');
    log(`Mode: ${isApply ? 'APPLY (Updating MongoDB)' : 'DRY-RUN (Inspection & Validation Only)'}`);
    log('================================================================');

    // 1. Locate and read metadata file
    const metadataPath = locateMetadataFile();
    log(`[Source] Reading scheme metadata from: ${metadataPath}`);
    const rawContent = fs.readFileSync(metadataPath, 'utf-8');
    const rawRecords = JSON.parse(rawContent);

    if (!Array.isArray(rawRecords) || rawRecords.length === 0) {
        throw new Error(`Expected a non-empty array of scheme records in ${metadataPath}`);
    }

    log(`[Source] Found ${rawRecords.length} total scheme records in metadata.`);

    // 2. Validate, map, and detect duplicates
    const seenSchemeIds = new Set();
    const seenSchemeNames = new Set();
    const duplicateIds = [];
    const duplicateNames = [];
    const validSchemes = [];
    const validationFailures = [];

    for (let i = 0; i < rawRecords.length; i++) {
        const raw = rawRecords[i];
        const mapped = mapRawRecordToScheme(raw);
        const errors = validateScheme(mapped);

        if (errors.length > 0) {
            validationFailures.push({ index: i, schemeId: mapped.schemeId, errors });
            continue;
        }

        if (seenSchemeIds.has(mapped.schemeId)) {
            duplicateIds.push(mapped.schemeId);
        } else {
            seenSchemeIds.add(mapped.schemeId);
        }

        if (seenSchemeNames.has(mapped.schemeName.toLowerCase())) {
            duplicateNames.push(mapped.schemeName);
        } else {
            seenSchemeNames.add(mapped.schemeName.toLowerCase());
        }

        validSchemes.push(mapped);
    }

    if (validationFailures.length > 0) {
        console.error('\n[Validation Errors]:', JSON.stringify(validationFailures, null, 2));
        throw new Error(`Data validation failed for ${validationFailures.length} records.`);
    }

    if (duplicateIds.length > 0) {
        throw new Error(`Duplicate scheme IDs encountered: ${duplicateIds.join(', ')}`);
    }

    const centralCount = validSchemes.filter(s => s.governmentLevel === 'Central').length;
    const stateCount = validSchemes.filter(s => s.governmentLevel === 'State').length;
    const utCount = validSchemes.filter(s => s.governmentLevel === 'Union Territory').length;
    const unknownGovCount = validSchemes.filter(s => s.governmentLevel === 'unknown').length;
    const completeEligibilityCount = validSchemes.filter(s => s.dataCompleteness.hasVerifiedEligibility).length;
    const traceableSourceCount = validSchemes.filter(s => s.dataCompleteness.hasTraceableOfficialSource).length;

    log(`\n--- Source Data Accuracy Audit ---`);
    log(`Total records in source:          ${rawRecords.length}`);
    log(`Valid records mapped:             ${validSchemes.length}`);
    log(`Duplicate IDs / Names:            ${duplicateIds.length} / ${duplicateNames.length}`);
    log(`Jurisdiction breakdown:           Central=${centralCount}, State=${stateCount}, UT=${utCount}, unknown=${unknownGovCount}`);
    log(`Records w/ verified eligibility:  ${completeEligibilityCount}`);
    log(`Records w/ official source URL:   ${traceableSourceCount}`);

    if (!isApply) {
        log('\n[Dry-Run Notice] Dry-run complete. No database modifications were made.');
        log('To update MongoDB records safely, re-run with: node scripts/import-schemes.js --apply\n');
        return {
            totalFound: rawRecords.length,
            validCount: validSchemes.length,
            incompleteCount: validSchemes.length - completeEligibilityCount,
            recordsWithCompleteEligibility: completeEligibilityCount,
            recordsWithTraceableOfficialSource: traceableSourceCount,
            duplicateIds,
            duplicateNames,
            centralCount,
            stateCount,
            unknownGovCount,
            applied: false
        };
    }

    // 3. Connect to MongoDB and audit existing records before updating
    const mongoUri = process.env.MONGODB_URI;
    const targetDbName = process.env.MONGODB_DB_NAME || 'jansaarthi';

    if (!mongoUri) {
        throw new Error('MONGODB_URI is not defined in backend/.env. Cannot proceed with --apply.');
    }

    log(`[Database] Connecting to: ${sanitizeUri(mongoUri)}`);
    log(`[Database] Verifying target database name: '${targetDbName}'...`);

    await mongoose.connect(mongoUri, {
        dbName: targetDbName,
        serverSelectionTimeoutMS: 8000
    });

    const activeDbName = mongoose.connection.name;
    if (activeDbName !== targetDbName) {
        throw new Error(`Active database name '${activeDbName}' does not match expected target '${targetDbName}'. Aborting write.`);
    }

    const userCount = await mongoose.connection.db.collection('users').countDocuments();
    log(`[Database Safety] Connected to '${activeDbName}'. Confirmed ${userCount} records in 'users' remain untouched.`);

    // Inspect existing DB records for Milestone 1 corrections and preserve curated data
    const existingDocs = await Scheme.find().lean();
    const existingById = new Map(existingDocs.map(d => [d.schemeId, d]));

    let recordsNeedingCorrection = 0;
    const correctionReasonCounts = {};
    const bulkOps = [];

    for (const mapped of validSchemes) {
        const existingDoc = existingById.get(mapped.schemeId);
        const reasons = detectRecordCorrectionNeeds(existingDoc);
        if (reasons.length > 0 && !reasons.includes('new_record')) {
            recordsNeedingCorrection++;
            for (const r of reasons) {
                correctionReasonCounts[r] = (correctionReasonCounts[r] || 0) + 1;
            }
        }

        const finalRecord = mergeWithExistingScheme(mapped, existingDoc);

        bulkOps.push({
            updateOne: {
                filter: { schemeId: finalRecord.schemeId },
                update: {
                    $set: finalRecord,
                    $setOnInsert: { createdAt: new Date() }
                },
                upsert: true
            }
        });
    }

    log(`\n[Existing DB Audit] Inspected ${existingDocs.length} existing records; ${recordsNeedingCorrection} needed data-quality corrections.`);
    if (recordsNeedingCorrection > 0) {
        log('[Correction Reasons Breakdown]:', correctionReasonCounts);
    }

    log(`[Database] Executing idempotent bulk update for ${bulkOps.length} schemes...`);
    const bulkResult = await Scheme.bulkWrite(bulkOps, { ordered: false });

    const inserted = bulkResult.upsertedCount || 0;
    const updated = bulkResult.modifiedCount || 0;
    const matched = bulkResult.matchedCount || 0;

    const totalSchemesInDb = await Scheme.countDocuments();
    const verifiedEligInDb = await Scheme.countDocuments({ 'dataCompleteness.hasVerifiedEligibility': true });
    const traceableSourceInDb = await Scheme.countDocuments({ 'dataCompleteness.hasTraceableOfficialSource': true });

    log(`\n[SUCCESS] Milestone 1.1 Scheme Data Accuracy Synchronization Complete!`);
    log(`  Inserted (New):                ${inserted}`);
    log(`  Updated (Existing):            ${updated}`);
    log(`  Matched Unchanged:             ${matched - updated}`);
    log(`  Total in 'schemes' collection: ${totalSchemesInDb}`);
    log(`  Complete Eligibility in DB:    ${verifiedEligInDb}`);
    log(`  Traceable Official Source:     ${traceableSourceInDb}`);

    await mongoose.disconnect();
    log('[Database] Disconnected cleanly.\n');

    return {
        totalFound: rawRecords.length,
        validCount: validSchemes.length,
        inspectedInDb: existingDocs.length,
        recordsNeedingCorrection,
        correctionReasonCounts,
        recordsWithCompleteEligibility: verifiedEligInDb,
        recordsWithTraceableOfficialSource: traceableSourceInDb,
        duplicateIds,
        duplicateNames,
        applied: true,
        inserted,
        updated,
        totalInDb: totalSchemesInDb
    };
}

if (require.main === module) {
    runImport()
        .then(() => process.exit(0))
        .catch(err => {
            console.error('\n[FATAL ERROR]', err.message);
            process.exit(1);
        });
}

module.exports = {
    runImport,
    mapRawRecordToScheme,
    mergeWithExistingScheme,
    detectRecordCorrectionNeeds,
    validateScheme,
    deriveGovernmentContext,
    parseExplicitEligibility
};
