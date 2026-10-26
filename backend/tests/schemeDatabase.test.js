/**
 * Comprehensive Scheme Database & Accuracy Test Suite
 * Milestone 1 & 1.1: Central Government Scheme Database Quality & APIs (SIH26092)
 *
 * Verifies:
 * 1. Scheme model validation (missing schemeId, schemeName, category; enum checks)
 * 2. Conservative defaults (no assumed Central, Active, or All India values)
 * 3. Missing/ambiguous jurisdiction & missing state guards
 * 4. Target-group separation (`targetGroupOrPurpose` vs `eligibilityCriteria`, never "Target: ...")
 * 5. Source traceability (`sourcePlatform` preserved, myScheme homepage/directory rejected)
 * 6. `computeDataCompleteness` strict requirement: BOTH verification status AND real evidence required
 * 7. Safe merge preservation of ALL manually curated Verified fields on re-import
 * 8. Dry-run import & idempotent validation of all 100 source schemes
 * 9. Ordinary `GET /api/schemes` default inclusion of `schemeStatus = unknown` records
 * 10. Pagination (`page`, `limit`, `totalPages`), keyword search, category, Central/State, state filtering
 * 11. Honest `applicationStatus`, `schemeStatus`, and `verificationStatus` in API responses
 * 12. Lookup by canonical `schemeId` and MongoDB `_id`, 404 for invalid ID, and 503 when disconnected
 */

const assert = require('assert');
const http = require('http');
const mongoose = require('mongoose');
const path = require('path');
require('dotenv').config({ path: path.resolve(__dirname, '../.env') });

const Scheme = require('../src/models/Scheme');
const {
    runImport,
    mapRawRecordToScheme,
    mergeWithExistingScheme,
    detectRecordCorrectionNeeds,
    validateScheme,
    deriveGovernmentContext
} = require('../scripts/import-schemes');
const app = require('../src/app');

let server;
let baseUrl;

function makeRequest(method, endpoint) {
    return new Promise((resolve, reject) => {
        const url = new URL(endpoint, baseUrl);
        const options = {
            hostname: url.hostname,
            port: url.port,
            path: url.pathname + url.search,
            method,
            timeout: 10000
        };

        const req = http.request(options, (res) => {
            let data = '';
            res.on('data', chunk => data += chunk);
            res.on('end', () => {
                let parsed = null;
                try {
                    parsed = JSON.parse(data);
                } catch (e) {
                    parsed = data;
                }
                resolve({
                    status: res.statusCode,
                    headers: res.headers,
                    body: parsed
                });
            });
        });

        req.on('error', reject);
        req.on('timeout', () => {
            req.destroy();
            reject(new Error(`Request to ${endpoint} timed out`));
        });

        req.end();
    });
}

async function runTestSuite() {
    console.log('\n=== JANSAARTHI Scheme Database & Accuracy Test Suite (Milestone 1.1) ===\n');

    let passed = 0;
    let failed = 0;

    async function test(name, fn) {
        process.stdout.write(`• ${name}... `);
        try {
            await fn();
            console.log('PASSED');
            passed++;
        } catch (err) {
            console.log(`FAILED\n  Error: ${err.message}`);
            failed++;
        }
    }

    // -------------------------------------------------------------------------
    // Unit Tests: Model Defaults, Validation & Accuracy Guards
    // -------------------------------------------------------------------------

    await test('Scheme model rejects document missing schemeId', async () => {
        const doc = new Scheme({ schemeName: 'Test Scheme', category: 'Business & Entrepreneurship' });
        let err;
        try { await doc.validate(); } catch (e) { err = e; }
        assert(err && err.errors.schemeId, 'Expected schemeId validation error');
    });

    await test('Scheme model rejects document missing schemeName', async () => {
        const doc = new Scheme({ schemeId: 'SCH999', category: 'Agriculture' });
        let err;
        try { await doc.validate(); } catch (e) { err = e; }
        assert(err && err.errors.schemeName, 'Expected schemeName validation error');
    });

    await test('Scheme model rejects document missing category', async () => {
        const doc = new Scheme({ schemeId: 'SCH999', schemeName: 'Test Scheme' });
        let err;
        try { await doc.validate(); } catch (e) { err = e; }
        assert(err && err.errors.category, 'Expected category validation error');
    });

    await test('Scheme model validates enum values for governmentLevel and schemeStatus', async () => {
        const doc = new Scheme({
            schemeId: 'SCH999',
            schemeName: 'Test Scheme',
            category: 'Education',
            governmentLevel: 'InvalidLevel',
            schemeStatus: 'InvalidStatus'
        });
        let err;
        try { await doc.validate(); } catch (e) { err = e; }
        assert(err && err.errors.governmentLevel && err.errors.schemeStatus);
    });

    await test('Scheme model defaults omit invented Central, Active, or All India values', async () => {
        const doc = new Scheme({
            schemeId: 'SCH998',
            schemeName: 'Minimal Unverified Scheme',
            category: 'Education'
        });
        await doc.validate();
        assert.strictEqual(doc.governmentLevel, 'unknown');
        assert.deepStrictEqual(doc.applicableStates, []);
        assert.strictEqual(doc.schemeStatus, 'unknown');
        assert.strictEqual(doc.applicationStatus, 'unknown');
        assert.strictEqual(doc.verificationStatus, 'Unverified');
        assert.strictEqual(doc.eligibilityVerificationStatus, 'Unverified');
        assert.strictEqual(doc.sourceName, null);
        assert.strictEqual(doc.sourceUrl, null);
        assert.strictEqual(doc.dataCompleteness.hasVerifiedEligibility, false);
        assert.strictEqual(doc.dataCompleteness.hasVerifiedStatus, false);
        assert.strictEqual(doc.dataCompleteness.hasTraceableOfficialSource, false);
    });

    await test('Missing or ambiguous jurisdiction is NOT assumed Central and missing state is NOT All India', () => {
        const missing = deriveGovernmentContext(null);
        assert.strictEqual(missing.governmentLevel, 'unknown');
        assert.deepStrictEqual(missing.applicableStates, []);
        assert.strictEqual(missing.geographicalCriteria, null);

        const blank = deriveGovernmentContext('   ');
        assert.strictEqual(blank.governmentLevel, 'unknown');
        assert.deepStrictEqual(blank.applicableStates, []);

        const ambiguous = deriveGovernmentContext('Autonomous Welfare Board');
        assert.strictEqual(ambiguous.governmentLevel, 'unknown');
        assert.deepStrictEqual(ambiguous.applicableStates, []);
        assert.strictEqual(ambiguous.department, 'Autonomous Welfare Board');

        const central = deriveGovernmentContext('Ministry of Finance');
        assert.strictEqual(central.governmentLevel, 'Central');
        assert.deepStrictEqual(central.applicableStates, []);
        assert.strictEqual(central.geographicalCriteria, null);

        const gujarat = deriveGovernmentContext('Government of Gujarat');
        assert.strictEqual(gujarat.governmentLevel, 'State');
        assert.deepStrictEqual(gujarat.applicableStates, ['Gujarat']);

        const delhi = deriveGovernmentContext('Government of Delhi');
        assert.strictEqual(delhi.governmentLevel, 'Union Territory');
        assert.deepStrictEqual(delhi.applicableStates, ['Delhi']);
    });

    await test('computeDataCompleteness requires BOTH verification status and real non-placeholder evidence', () => {
        // 1. Status is Verified, but evidence is missing or placeholder -> all Verified flags MUST be false
        const statusWithoutEvidence = Scheme.computeDataCompleteness({
            verificationStatus: 'Verified',
            eligibilityVerificationStatus: 'Verified',
            schemeStatus: 'unknown',
            eligibilityCriteria: ['Target: Farmers', 'unknown', '   '],
            benefitType: 'unknown',
            subsidyDetails: 'N/A',
            otherBenefits: ['none'],
            requiredDocuments: ['unknown', ''],
            applicationProcess: '   ',
            sourceUrl: 'https://www.myscheme.gov.in',
            officialApplicationUrl: 'https://www.india.gov.in/home'
        });
        assert.strictEqual(statusWithoutEvidence.hasVerifiedEligibility, false);
        assert.strictEqual(statusWithoutEvidence.hasVerifiedBenefits, false);
        assert.strictEqual(statusWithoutEvidence.hasVerifiedDocuments, false);
        assert.strictEqual(statusWithoutEvidence.hasVerifiedApplicationProcess, false);
        assert.strictEqual(statusWithoutEvidence.hasVerifiedStatus, false);
        assert.strictEqual(statusWithoutEvidence.hasOfficialApplicationUrl, false);
        assert.strictEqual(statusWithoutEvidence.hasTraceableOfficialSource, false);

        // 2. Evidence exists, but verification status is Unverified / Partial -> all Verified flags MUST be false
        const evidenceWithoutStatus = Scheme.computeDataCompleteness({
            verificationStatus: 'Unverified',
            eligibilityVerificationStatus: 'Partial',
            schemeStatus: 'Active',
            eligibilityCriteria: ['Resident citizen aged 18 to 60 years'],
            benefitType: 'Collateral-free Loan',
            maximumBenefit: 1000000,
            requiredDocuments: ['Aadhaar Card', 'PAN Card'],
            applicationProcess: 'Apply via participating public sector bank branch'
        });
        assert.strictEqual(evidenceWithoutStatus.hasVerifiedEligibility, false);
        assert.strictEqual(evidenceWithoutStatus.hasVerifiedBenefits, false);
        assert.strictEqual(evidenceWithoutStatus.hasVerifiedDocuments, false);
        assert.strictEqual(evidenceWithoutStatus.hasVerifiedApplicationProcess, false);
        assert.strictEqual(evidenceWithoutStatus.hasVerifiedStatus, false);

        // 3. Both Verified status AND concrete evidence -> all expected flags true
        const fullyVerified = Scheme.computeDataCompleteness({
            verificationStatus: 'Verified',
            eligibilityVerificationStatus: 'Verified',
            schemeStatus: 'Active',
            eligibilityCriteria: ['Non-Farm small/micro enterprise applicant'],
            benefitType: 'Loan',
            maximumBenefit: 1000000,
            requiredDocuments: ['Aadhaar Card'],
            applicationProcess: 'Apply via Udyamimitra portal',
            sourceUrl: 'https://www.mudra.org.in/Offerings',
            officialApplicationUrl: 'https://www.udyamimitra.in/'
        });
        assert.strictEqual(fullyVerified.hasVerifiedEligibility, true);
        assert.strictEqual(fullyVerified.hasVerifiedBenefits, true);
        assert.strictEqual(fullyVerified.hasVerifiedDocuments, true);
        assert.strictEqual(fullyVerified.hasVerifiedApplicationProcess, true);
        assert.strictEqual(fullyVerified.hasVerifiedStatus, true);
        assert.strictEqual(fullyVerified.hasOfficialApplicationUrl, true);
        assert.strictEqual(fullyVerified.hasTraceableOfficialSource, true);
    });

    await test('Raw mapper separates targetGroupOrPurpose from eligibilityCriteria and avoids Active assumption', () => {
        const sampleRaw = {
            embedding_id: 'scheme-SCH002',
            scheme_id: 'SCH002',
            scheme_name: 'Pradhan Mantri Mudra Yojana',
            category: 'Business & Entrepreneurship',
            source_platform: 'myScheme.gov.in',
            document: 'scheme_id: SCH002\nscheme_name: Pradhan Mantri Mudra Yojana\ncategory: Business & Entrepreneurship\nministry_or_department: Ministry of Finance\ntarget_group_or_purpose: Micro-enterprise credit\nsource_platform: myScheme.gov.in\ndata_status: Launch date/year populated; exact date used where established, otherwise launch year/period.\nscheme_launch_date: 2015-04-08'
        };

        const mapped = mapRawRecordToScheme(sampleRaw);
        assert.strictEqual(mapped.schemeId, 'SCH002');
        assert.strictEqual(mapped.governmentLevel, 'Central');
        assert.deepStrictEqual(mapped.applicableStates, []);
        assert.strictEqual(mapped.targetGroupOrPurpose, 'Micro-enterprise credit');
        assert.deepStrictEqual(mapped.eligibilityCriteria, []);
        assert.strictEqual(mapped.eligibilityVerificationStatus, 'Unverified');
        assert.strictEqual(mapped.schemeStatus, 'unknown');
        assert.strictEqual(mapped.applicationStatus, 'unknown');
        assert.strictEqual(mapped.verificationStatus, 'Unverified');
        assert.strictEqual(mapped.sourcePlatform, 'myScheme.gov.in');
        assert.strictEqual(mapped.catalogueSource, 'myScheme.gov.in');
        assert.strictEqual(mapped.sourceName, null);
        assert.strictEqual(mapped.sourceUrl, null);
        assert.strictEqual(mapped.officialApplicationUrl, null);
        assert.strictEqual(mapped.fullDescription, null);
    });

    await test('Source URL sanitization rejects generic myScheme homepage while accepting specific URLs', () => {
        assert.strictEqual(Scheme.sanitizeSpecificUrl('https://www.myscheme.gov.in'), null);
        assert.strictEqual(Scheme.sanitizeSpecificUrl('https://myscheme.gov.in/'), null);
        assert.strictEqual(Scheme.sanitizeSpecificUrl('https://www.myscheme.gov.in/schemes'), null);
        assert.strictEqual(Scheme.sanitizeSpecificUrl('https://www.myscheme.gov.in/search'), null);
        assert.strictEqual(
            Scheme.sanitizeSpecificUrl('https://www.myscheme.gov.in/schemes/pmmy'),
            'https://www.myscheme.gov.in/schemes/pmmy'
        );
        assert.strictEqual(
            Scheme.sanitizeSpecificUrl('https://www.mudra.org.in'),
            'https://www.mudra.org.in'
        );
    });

    await test('Validation rejects corrupt scheme IDs or short names', () => {
        const errs1 = validateScheme({ schemeId: 'INVALID_1', schemeName: 'Valid Name', category: 'General' });
        assert(errs1.length > 0, 'Expected invalid schemeId to fail validation');

        const errs2 = validateScheme({ schemeId: 'SCH001', schemeName: 'X', category: 'General' });
        assert(errs2.length > 0, 'Expected short name to fail validation');
    });

    await test('Safe merge preserves ALL manually curated Verified fields when re-importing original metadata', () => {
        const raw = {
            embedding_id: 'scheme-SCH001',
            scheme_id: 'SCH001',
            scheme_name: 'Pradhan Mantri Jan Dhan Yojana',
            category: 'Banking, Financial Services and Insurance',
            source_platform: 'myScheme.gov.in',
            document: 'scheme_id: SCH001\nscheme_name: Pradhan Mantri Jan Dhan Yojana\ncategory: Banking, Financial Services and Insurance\nministry_or_department: Ministry of Finance\ntarget_group_or_purpose: Financial inclusion\nsource_platform: myScheme.gov.in\nscheme_launch_date: 2014-08-28'
        };
        const mapped = mapRawRecordToScheme(raw);

        // 1. Existing unverified record with Milestone 1 flaws -> corrected
        const staleDoc = {
            schemeId: 'SCH001',
            schemeStatus: 'Active',
            governmentLevel: 'Central',
            applicableStates: ['All India'],
            verificationStatus: 'Unverified',
            eligibilityCriteria: ['Target: Financial inclusion'],
            sourceUrl: 'https://www.myscheme.gov.in',
            sourceName: 'myScheme.gov.in'
        };
        assert(detectRecordCorrectionNeeds(staleDoc).length >= 5);
        const corrected = mergeWithExistingScheme(mapped, staleDoc);
        assert.strictEqual(corrected.schemeStatus, 'unknown');
        assert.deepStrictEqual(corrected.applicableStates, []);
        assert.deepStrictEqual(corrected.eligibilityCriteria, []);
        assert.strictEqual(corrected.sourceUrl, null);

        // 2. Existing curated Verified record -> ALL curated fields preserved against raw metadata re-import!
        const verifiedAt = new Date('2026-11-28T10:00:00Z');
        const curatedDoc = {
            schemeId: 'SCH001',
            schemeName: 'Pradhan Mantri Jan Dhan Yojana (PMJDY)',
            shortDescription: 'National Mission for Financial Inclusion',
            fullDescription: 'Ensures access to financial services, basic savings accounts, remittance, credit, insurance and pension.',
            subcategory: 'Basic Banking & Zero Balance Accounts',
            ministry: 'Ministry of Finance',
            department: 'Department of Financial Services',
            implementingAgency: 'Public & Private Sector Scheduled Commercial Banks',
            governmentLevel: 'Central',
            applicableStates: ['All India'],
            geographicalCriteria: 'Pan-India (Rural and Urban)',
            targetGroupOrPurpose: 'Unbanked Indian adult citizens',
            schemeStatus: 'Active',
            applicationStatus: 'Open',
            verificationStatus: 'Verified',
            eligibilityVerificationStatus: 'Verified',
            eligibilityCriteria: ['Resident Indian citizen aged 10+ years without existing BSBD account'],
            ageCriteria: { minAge: 10, maxAge: null, description: 'Minors above 10 can open independently' },
            benefitType: 'Bank Account & Accidental Insurance',
            requiredDocuments: ['Aadhaar Card', 'Voter ID or Driving Licence'],
            applicationProcess: 'Visit nearest bank branch or Business Correspondent (Bank Mitra)',
            sourceName: 'Department of Financial Services Official Portal',
            sourceUrl: 'https://pmjdy.gov.in/scheme',
            officialApplicationUrl: 'https://pmjdy.gov.in/account',
            officialGuidelinesUrl: 'https://pmjdy.gov.in/files/E-Documents/Continuation_of_PMJDY.pdf',
            lastVerifiedAt: verifiedAt
        };
        const preserved = mergeWithExistingScheme(mapped, curatedDoc);
        assert.strictEqual(preserved.schemeStatus, 'Active');
        assert.strictEqual(preserved.applicationStatus, 'Open');
        assert.strictEqual(preserved.verificationStatus, 'Verified');
        assert.strictEqual(preserved.department, 'Department of Financial Services');
        assert.strictEqual(preserved.implementingAgency, 'Public & Private Sector Scheduled Commercial Banks');
        assert.strictEqual(preserved.subcategory, 'Basic Banking & Zero Balance Accounts');
        assert.strictEqual(preserved.geographicalCriteria, 'Pan-India (Rural and Urban)');
        assert.strictEqual(preserved.fullDescription, curatedDoc.fullDescription);
        assert.strictEqual(preserved.shortDescription, curatedDoc.shortDescription);
        assert.strictEqual(preserved.benefitType, 'Bank Account & Accidental Insurance');
        assert.deepStrictEqual(preserved.requiredDocuments, ['Aadhaar Card', 'Voter ID or Driving Licence']);
        assert.strictEqual(preserved.applicationProcess, curatedDoc.applicationProcess);
        assert.deepStrictEqual(preserved.eligibilityCriteria, curatedDoc.eligibilityCriteria);
        assert.strictEqual(preserved.ageCriteria.minAge, 10);
        assert.strictEqual(preserved.sourceName, curatedDoc.sourceName);
        assert.strictEqual(preserved.sourceUrl, curatedDoc.sourceUrl);
        assert.strictEqual(preserved.officialApplicationUrl, curatedDoc.officialApplicationUrl);
        assert.strictEqual(preserved.officialGuidelinesUrl, curatedDoc.officialGuidelinesUrl);
        assert.deepStrictEqual(preserved.applicableStates, ['All India']);
        assert.strictEqual(preserved.dataCompleteness.hasVerifiedEligibility, true);
        assert.strictEqual(preserved.dataCompleteness.hasVerifiedBenefits, true);
        assert.strictEqual(preserved.dataCompleteness.hasVerifiedDocuments, true);
        assert.strictEqual(preserved.dataCompleteness.hasVerifiedApplicationProcess, true);
        assert.strictEqual(preserved.dataCompleteness.hasVerifiedStatus, true);
        assert.strictEqual(preserved.dataCompleteness.hasTraceableOfficialSource, true);
        assert.strictEqual(preserved.dataCompleteness.hasOfficialApplicationUrl, true);
    });

    await test('Dry-run import processes all 100 source records cleanly with zero writes', async () => {
        const result = await runImport({ apply: false, quiet: true });
        assert.strictEqual(result.totalFound, 100);
        assert.strictEqual(result.validCount, 100);
        assert.strictEqual(result.applied, false);
        assert.strictEqual(result.duplicateIds.length, 0);
        assert.strictEqual(result.recordsWithCompleteEligibility, 0);
        assert.strictEqual(result.recordsWithTraceableOfficialSource, 0);
    });

    // -------------------------------------------------------------------------
    // Integration Tests: HTTP Server & MongoDB Endpoints
    // -------------------------------------------------------------------------

    const mongoUri = process.env.MONGODB_URI;
    const dbName = process.env.MONGODB_DB_NAME || 'jansaarthi';

    let dbConnected = false;
    if (mongoUri) {
        try {
            await mongoose.connect(mongoUri, { dbName, serverSelectionTimeoutMS: 5000 });
            dbConnected = mongoose.connection.readyState === 1;
        } catch (e) {
            console.warn('[Test Warning] Could not connect to MongoDB Atlas:', e.message);
        }
    }

    server = http.createServer(app);
    await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
    const addr = server.address();
    baseUrl = `http://127.0.0.1:${addr.port}`;

    if (dbConnected) {
        await test('Ordinary GET /api/schemes returns all catalogue records by default including schemeStatus = unknown', async () => {
            const defaultRes = await makeRequest('GET', '/api/schemes');
            assert.strictEqual(defaultRes.status, 200);
            assert.strictEqual(defaultRes.body.status, 'success');
            assert.strictEqual(defaultRes.body.total, 100);
            assert.strictEqual(defaultRes.body.page, 1);
            assert.strictEqual(defaultRes.body.limit, 10);
            assert.strictEqual(defaultRes.body.totalPages, 10);
            assert.strictEqual(defaultRes.body.data.length, 10);

            const allRes = await makeRequest('GET', '/api/schemes?limit=100');
            assert.strictEqual(allRes.status, 200);
            assert.strictEqual(allRes.body.total, 100);
            assert.strictEqual(allRes.body.data.length, 100);
            assert(allRes.body.data.every(s => s.schemeStatus === 'unknown'), 'Expected schemes with schemeStatus = unknown to be included');
        });

        await test('GET /api/schemes pagination calculates totalPages correctly', async () => {
            const res = await makeRequest('GET', '/api/schemes?page=2&limit=10');
            assert.strictEqual(res.status, 200);
            assert.strictEqual(res.body.page, 2);
            assert.strictEqual(res.body.limit, 10);
            assert.strictEqual(res.body.data.length, 10);
            assert.strictEqual(res.body.totalPages, Math.ceil(res.body.total / 10));
        });

        await test('GET /api/schemes returns honest unknown applicationStatus and Unverified verificationStatus', async () => {
            const res = await makeRequest('GET', '/api/schemes?page=1&limit=5');
            assert.strictEqual(res.status, 200);
            for (const item of res.body.data) {
                assert.strictEqual(item.schemeStatus, 'unknown');
                assert.strictEqual(item.applicationStatus, 'unknown');
                assert.strictEqual(item.verificationStatus, 'Unverified');
                assert.strictEqual(item.eligibilityVerificationStatus, 'Unverified');
                assert.deepStrictEqual(item.eligibilityCriteria, []);
                assert(item.targetGroupOrPurpose, 'Expected targetGroupOrPurpose to hold beneficiary group');
                assert.strictEqual(item.sourcePlatform, 'myScheme.gov.in');
                assert.strictEqual(item.sourceUrl, null);
                assert.strictEqual(item.dataCompleteness.hasVerifiedEligibility, false);
                assert.strictEqual(item.dataCompleteness.hasTraceableOfficialSource, false);
                assert.strictEqual(item.dataCompleteness.hasVerifiedStatus, false);
            }
        });

        await test('GET /api/schemes search filters by keyword across schemeName and targetGroupOrPurpose', async () => {
            const res = await makeRequest('GET', '/api/schemes?search=Mudra');
            assert.strictEqual(res.status, 200);
            assert(res.body.data.some(s => s.schemeName.toLowerCase().includes('mudra')));
        });

        await test('GET /api/schemes filters accurately by category, verificationStatus, and completeness flags', async () => {
            const catRes = await makeRequest('GET', '/api/schemes?category=Business %26 Entrepreneurship&limit=50');
            assert.strictEqual(catRes.status, 200);
            assert(catRes.body.data.length >= 25);
            for (const s of catRes.body.data) {
                assert.strictEqual(s.category, 'Business & Entrepreneurship');
            }

            const unverifiedRes = await makeRequest('GET', '/api/schemes?verificationStatus=Unverified&hasVerifiedEligibility=false&limit=100');
            assert.strictEqual(unverifiedRes.status, 200);
            assert.strictEqual(unverifiedRes.body.total, 100);
        });

        await test('GET /api/schemes filters accurately by governmentLevel (Central vs State)', async () => {
            const centralRes = await makeRequest('GET', '/api/schemes?governmentLevel=Central&limit=100');
            assert.strictEqual(centralRes.status, 200);
            assert.strictEqual(centralRes.body.total, 83);
            for (const s of centralRes.body.data) {
                assert.strictEqual(s.governmentLevel, 'Central');
                assert.deepStrictEqual(s.applicableStates, []);
            }

            const stateRes = await makeRequest('GET', '/api/schemes?governmentLevel=State&limit=100');
            assert.strictEqual(stateRes.status, 200);
            assert.strictEqual(stateRes.body.total, 17);
            for (const s of stateRes.body.data) {
                assert.strictEqual(s.governmentLevel, 'State');
                assert(Array.isArray(s.applicableStates) && s.applicableStates.length === 1);
            }
        });

        await test('GET /api/schemes state filtering never falsely matches empty applicableStates', async () => {
            const gujaratRes = await makeRequest('GET', '/api/schemes?state=Gujarat');
            assert.strictEqual(gujaratRes.status, 200);
            assert.strictEqual(gujaratRes.body.data.length, 6);
            for (const s of gujaratRes.body.data) {
                assert(s.applicableStates.includes('Gujarat'));
            }

            const gujaratWithNat = await makeRequest('GET', '/api/schemes?state=Gujarat&includeNational=true');
            assert.strictEqual(gujaratWithNat.status, 200);
            assert.strictEqual(gujaratWithNat.body.data.length, 6);
        });

        await test('GET /api/schemes/:id retrieves SCH001 with accurate source traceability & empty unverified fields', async () => {
            const res = await makeRequest('GET', '/api/schemes/SCH001');
            assert.strictEqual(res.status, 200);
            assert.strictEqual(res.body.data.schemeId, 'SCH001');
            assert.strictEqual(res.body.data.targetGroupOrPurpose, 'Financial inclusion');
            assert.deepStrictEqual(res.body.data.eligibilityCriteria, []);
            assert.strictEqual(res.body.data.sourcePlatform, 'myScheme.gov.in');
            assert.strictEqual(res.body.data.catalogueSource, 'myScheme.gov.in');
            assert.strictEqual(res.body.data.sourceName, null);
            assert.strictEqual(res.body.data.sourceUrl, null);
            assert.strictEqual(res.body.data.schemeStatus, 'unknown');
            assert.strictEqual(res.body.data.applicationStatus, 'unknown');
            assert.strictEqual(res.body.data.verificationStatus, 'Unverified');
        });

        await test('GET /api/schemes/:id retrieves scheme by MongoDB ObjectId', async () => {
            const listRes = await makeRequest('GET', '/api/schemes?limit=1');
            const scheme = listRes.body.data[0];
            assert(scheme._id, 'Expected _id on scheme');

            const byIdRes = await makeRequest('GET', `/api/schemes/${scheme._id}`);
            assert.strictEqual(byIdRes.status, 200);
            assert.strictEqual(byIdRes.body.data.schemeId, scheme.schemeId);
        });

        await test('GET /api/schemes/:id returns HTTP 404 for non-existent scheme', async () => {
            const res = await makeRequest('GET', '/api/schemes/SCH99999');
            assert.strictEqual(res.status, 404);
            assert.strictEqual(res.body.code, 'SCHEME_NOT_FOUND');
        });
    } else {
        console.log('[Test Notice] Skipping live database queries because MongoDB is not connected in this test environment.');
    }

    await test('GET /api/schemes returns HTTP 503 when MongoDB is disconnected', async () => {
        if (mongoose.connection.readyState !== 0) {
            await mongoose.disconnect();
        }
        const res = await makeRequest('GET', '/api/schemes');
        assert.strictEqual(res.status, 503);
        assert.strictEqual(res.body.code, 'DATABASE_UNAVAILABLE');
    });

    server.close();
    if (mongoose.connection.readyState !== 0) {
        await mongoose.disconnect();
    }

    console.log(`\nScheme Database Test Summary: ${passed} passed, ${failed} failed`);
    if (failed > 0) process.exit(1);
}

runTestSuite().catch(err => {
    console.error('Test Suite Fatal Error:', err);
    process.exit(1);
});
