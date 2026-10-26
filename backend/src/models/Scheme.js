const mongoose = require('mongoose');

const PLACEHOLDER_STRINGS = new Set(['unknown', 'n/a', 'na', 'none', 'null', '-']);

/**
 * Returns true only when a string value carries real non-placeholder text.
 */
function hasMeaningfulText(val) {
    if (typeof val !== 'string') return false;
    const trimmed = val.trim();
    return trimmed.length > 0 && !PLACEHOLDER_STRINGS.has(trimmed.toLowerCase());
}

/**
 * Checks whether a URL is empty, malformed, or merely a generic portal homepage/directory
 * (such as https://www.myscheme.gov.in) rather than a scheme-specific webpage.
 */
function isGenericPortalHomepage(url) {
    if (!url || typeof url !== 'string') return false;
    const trimmed = url.trim();
    if (!trimmed) return false;
    try {
        const parsed = new URL(trimmed);
        const host = parsed.hostname.toLowerCase().replace(/^www\./, '');
        const cleanPath = parsed.pathname.replace(/\/+$/, '').toLowerCase();
        const genericHosts = new Set([
            'myscheme.gov.in',
            'india.gov.in',
            'services.india.gov.in',
            'umang.gov.in'
        ]);
        const genericPaths = new Set(['', '/schemes', '/home', '/search', '/index', '/index.html', '/en', '/hi']);
        if (genericHosts.has(host) && genericPaths.has(cleanPath)) {
            return true;
        }
        return false;
    } catch (_) {
        return false;
    }
}

/**
 * Sanitizes an external URL: returns null if missing, non-HTTP(S), or just a generic portal homepage.
 */
function sanitizeSpecificUrl(url) {
    if (!url || typeof url !== 'string') return null;
    const trimmed = url.trim();
    if (!trimmed || !/^https?:\/\//i.test(trimmed)) return null;
    if (isGenericPortalHomepage(trimmed)) return null;
    return trimmed;
}

/**
 * Deterministically computes trustworthy data-completeness flags from actual scheme fields.
 * A "Verified" completeness flag is true ONLY when both the required verification status
 * AND concrete, non-placeholder evidence exist.
 */
function computeDataCompleteness(scheme) {
    if (!scheme || typeof scheme !== 'object') {
        return {
            hasVerifiedEligibility: false,
            hasVerifiedBenefits: false,
            hasVerifiedDocuments: false,
            hasVerifiedApplicationProcess: false,
            hasOfficialApplicationUrl: false,
            hasVerifiedStatus: false,
            hasTraceableOfficialSource: false
        };
    }

    const isRecordVerified = scheme.verificationStatus === 'Verified';

    const hasEligibilityRules = Array.isArray(scheme.eligibilityCriteria) &&
        scheme.eligibilityCriteria.some(item => hasMeaningfulText(item) && !/^Target:\s*/i.test(item.trim()));
    const hasVerifiedEligibility = scheme.eligibilityVerificationStatus === 'Verified' && hasEligibilityRules;

    const hasNumericBenefit = (val) => typeof val === 'number' && !Number.isNaN(val);
    const hasAnyBenefit = Boolean(
        hasMeaningfulText(scheme.benefitType) ||
        hasNumericBenefit(scheme.minimumBenefit) ||
        hasNumericBenefit(scheme.maximumBenefit) ||
        hasMeaningfulText(scheme.subsidyDetails) ||
        hasMeaningfulText(scheme.loanDetails) ||
        hasMeaningfulText(scheme.interestDetails) ||
        (Array.isArray(scheme.otherBenefits) && scheme.otherBenefits.some(hasMeaningfulText))
    );
    const hasVerifiedBenefits = isRecordVerified && hasAnyBenefit;

    const hasDocuments = Array.isArray(scheme.requiredDocuments) && scheme.requiredDocuments.some(hasMeaningfulText);
    const hasVerifiedDocuments = isRecordVerified && hasDocuments;

    const hasProcess = hasMeaningfulText(scheme.applicationProcess);
    const hasVerifiedApplicationProcess = isRecordVerified && hasProcess;

    const hasOfficialApplicationUrl = Boolean(sanitizeSpecificUrl(scheme.officialApplicationUrl));
    const hasVerifiedStatus = isRecordVerified && ['Active', 'Discontinued', 'Proposed'].includes(scheme.schemeStatus);
    const hasTraceableOfficialSource = Boolean(sanitizeSpecificUrl(scheme.sourceUrl));

    return {
        hasVerifiedEligibility,
        hasVerifiedBenefits,
        hasVerifiedDocuments,
        hasVerifiedApplicationProcess,
        hasOfficialApplicationUrl,
        hasVerifiedStatus,
        hasTraceableOfficialSource
    };
}

/**
 * Scheme Schema for JANSAARTHI AI
 * Centralized Government Scheme Database Model (SIH26092)
 *
 * Milestone 1.1 Refinements:
 * - Unknown defaults: missing jurisdiction, state coverage, lifecycle status, and URLs remain
 *   'unknown', empty [], or null (never assumed Central / Active / All India).
 * - Target group (`targetGroupOrPurpose`) is strictly separated from `eligibilityCriteria`.
 * - Catalogue provenance (`sourcePlatform`, `catalogueSource`) is distinguished from official
 *   primary sources (`sourceName`, `sourceUrl`, `officialApplicationUrl`, `officialGuidelinesUrl`).
 * - Explicit `dataCompleteness` flags prevent missing data from being treated as verified.
 */
const schemeSchema = new mongoose.Schema({
    // =========================================================================
    // Basic Information
    // =========================================================================
    schemeId: {
        type: String,
        required: [true, 'schemeId is required'],
        unique: true,
        trim: true,
        uppercase: true,
        index: true
    },
    schemeName: {
        type: String,
        required: [true, 'schemeName is required'],
        trim: true,
        index: true
    },
    shortDescription: {
        type: String,
        default: null,
        trim: true
    },
    fullDescription: {
        type: String,
        default: null,
        trim: true
    },
    category: {
        type: String,
        required: [true, 'category is required'],
        trim: true,
        index: true
    },
    subcategory: {
        type: String,
        default: null,
        trim: true
    },

    // =========================================================================
    // Government Information (No automatic Central / All India assumptions)
    // =========================================================================
    governmentLevel: {
        type: String,
        enum: ['Central', 'State', 'Union Territory', 'unknown'],
        default: 'unknown',
        index: true
    },
    ministry: {
        type: String,
        default: null,
        trim: true,
        index: true
    },
    department: {
        type: String,
        default: null,
        trim: true
    },
    applicableStates: {
        type: [String],
        default: [],
        index: true
    },
    implementingAgency: {
        type: String,
        default: null,
        trim: true
    },

    // =========================================================================
    // Beneficiary & Target Group Information (Separated from Eligibility Rules)
    // =========================================================================
    targetGroupOrPurpose: {
        type: String,
        default: null,
        trim: true,
        index: true
    },
    targetBeneficiaries: {
        type: [String],
        default: []
    },
    targetGroups: {
        type: [String],
        default: []
    },
    occupation: {
        type: [String],
        default: []
    },
    ageCriteria: {
        minAge: { type: Number, default: null },
        maxAge: { type: Number, default: null },
        description: { type: String, default: null }
    },
    incomeCriteria: {
        maxIncome: { type: Number, default: null },
        currency: { type: String, default: 'INR' },
        description: { type: String, default: null }
    },
    socialCategoryCriteria: {
        type: [String],
        default: []
    },
    geographicalCriteria: {
        type: String,
        default: null,
        trim: true
    },

    // =========================================================================
    // Benefits
    // =========================================================================
    benefitType: {
        type: String,
        default: null,
        trim: true
    },
    minimumBenefit: {
        type: Number,
        default: null
    },
    maximumBenefit: {
        type: Number,
        default: null
    },
    subsidyDetails: {
        type: String,
        default: null,
        trim: true
    },
    loanDetails: {
        type: String,
        default: null,
        trim: true
    },
    interestDetails: {
        type: String,
        default: null,
        trim: true
    },
    otherBenefits: {
        type: [String],
        default: []
    },

    // =========================================================================
    // Application & Official Eligibility Information
    // =========================================================================
    requiredDocuments: {
        type: [String],
        default: []
    },
    eligibilityCriteria: {
        type: [String],
        default: []
    },
    eligibilityVerificationStatus: {
        type: String,
        enum: ['Verified', 'Partial', 'Unverified'],
        default: 'Unverified',
        index: true
    },
    applicationProcess: {
        type: String,
        default: null,
        trim: true
    },
    officialApplicationUrl: {
        type: String,
        default: null,
        trim: true
    },
    officialGuidelinesUrl: {
        type: String,
        default: null,
        trim: true
    },

    // =========================================================================
    // Verification, Lifecycle & Source Traceability
    // =========================================================================
    schemeStatus: {
        type: String,
        enum: ['Active', 'Discontinued', 'Proposed', 'unknown'],
        default: 'unknown',
        index: true
    },
    applicationStatus: {
        type: String,
        enum: ['Open', 'Closed', 'Upcoming', 'unknown'],
        default: 'unknown',
        index: true
    },
    verificationStatus: {
        type: String,
        enum: ['Verified', 'Unverified', 'Pending Review'],
        default: 'Unverified',
        index: true
    },
    // Catalogue source / aggregator platform (e.g. "myScheme.gov.in")
    sourcePlatform: {
        type: String,
        default: null,
        trim: true,
        index: true
    },
    catalogueSource: {
        type: String,
        default: null,
        trim: true
    },
    // Original primary government source & scheme-specific official page URL (null until verified)
    sourceName: {
        type: String,
        default: null,
        trim: true
    },
    sourceUrl: {
        type: String,
        default: null,
        trim: true
    },
    lastUpdatedAt: {
        type: Date,
        default: null
    },
    lastVerifiedAt: {
        type: Date,
        default: null
    },

    // =========================================================================
    // Data Completeness Flags
    // =========================================================================
    dataCompleteness: {
        hasVerifiedEligibility: { type: Boolean, default: false },
        hasVerifiedBenefits: { type: Boolean, default: false },
        hasVerifiedDocuments: { type: Boolean, default: false },
        hasVerifiedApplicationProcess: { type: Boolean, default: false },
        hasOfficialApplicationUrl: { type: Boolean, default: false },
        hasVerifiedStatus: { type: Boolean, default: false },
        hasTraceableOfficialSource: { type: Boolean, default: false }
    },

    // =========================================================================
    // Historical / Provenance & RAG Compatibility
    // =========================================================================
    schemeLaunchDate: {
        type: String,
        default: null,
        trim: true
    },
    dataStatus: {
        type: String,
        default: null,
        trim: true
    },
    embeddingId: {
        type: String,
        default: null,
        index: true
    }
}, {
    timestamps: true,
    collection: 'schemes',
    toJSON: {
        virtuals: true,
        transform: (doc, ret) => {
            ret.id = ret.schemeId;
            return ret;
        }
    },
    toObject: {
        virtuals: true
    }
});

// Keep URLs clean and dataCompleteness strictly accurate on save/validate
schemeSchema.pre('validate', function () {
    this.sourceUrl = sanitizeSpecificUrl(this.sourceUrl);
    this.officialApplicationUrl = sanitizeSpecificUrl(this.officialApplicationUrl);
    this.officialGuidelinesUrl = sanitizeSpecificUrl(this.officialGuidelinesUrl);
    this.dataCompleteness = computeDataCompleteness(this);
});

// Full-text search index (weights preserved to match existing MongoDB Atlas index definition)
schemeSchema.index({
    schemeName: 'text',
    shortDescription: 'text',
    category: 'text',
    ministry: 'text',
    targetBeneficiaries: 'text'
}, {
    name: 'SchemeTextIndex',
    weights: {
        schemeName: 10,
        category: 5,
        shortDescription: 3,
        ministry: 2,
        targetBeneficiaries: 2
    }
});

// Compound indexes for frequent catalogue queries
schemeSchema.index({ category: 1, governmentLevel: 1, schemeStatus: 1 });
schemeSchema.index({ applicableStates: 1, schemeStatus: 1 });
schemeSchema.index({ governmentLevel: 1, schemeStatus: 1 });

const Scheme = mongoose.model('Scheme', schemeSchema);
Scheme.computeDataCompleteness = computeDataCompleteness;
Scheme.isGenericPortalHomepage = isGenericPortalHomepage;
Scheme.sanitizeSpecificUrl = sanitizeSpecificUrl;

module.exports = Scheme;
