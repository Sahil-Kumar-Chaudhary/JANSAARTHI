const User = require('../../models/User');

/**
 * Derives numeric age either from explicit `user.age` or parseable `user.dob`.
 */
function resolveAge(user) {
    if (typeof user.age === 'number' && !Number.isNaN(user.age) && user.age > 0 && user.age < 130) {
        return user.age;
    }
    if (typeof user.dob === 'string' && user.dob.trim()) {
        const parsed = new Date(user.dob.trim());
        if (!Number.isNaN(parsed.getTime())) {
            const diffMs = Date.now() - parsed.getTime();
            const years = Math.floor(diffMs / (365.25 * 24 * 60 * 60 * 1000));
            if (years > 0 && years < 130) return years;
        }
    }
    return null;
}

function cleanString(val) {
    if (typeof val !== 'string') return null;
    const trimmed = val.trim();
    return trimmed.length > 0 ? trimmed : null;
}

function cleanPositiveNumber(val) {
    if (val === null || val === undefined || val === '') return null;
    const num = Number(val);
    return Number.isFinite(num) && num >= 0 ? num : null;
}

/**
 * Loads only the currently authenticated user's profile and merges non-persisted
 * request-scoped overrides (e.g. from POST /api/recommendations) without writing to DB
 * or exposing private auth/identity metadata.
 */
async function loadAuthenticatedUserProfile(userId, overrides = {}) {
    const user = await User.findById(userId)
        .select('-passwordHash -resetOtp -resetOtpExpires -profilePhoto -verificationDocUrl -verificationDocType')
        .lean();

    if (!user) {
        return null;
    }

    const effectivePurpose = cleanString(overrides.requirement) ||
        cleanString(overrides.purpose) ||
        cleanString(user.purpose);

    const profile = {
        userId: String(user._id),
        age: overrides.age !== undefined ? cleanPositiveNumber(overrides.age) : resolveAge(user),
        gender: cleanString(overrides.gender) || cleanString(user.gender),
        state: cleanString(overrides.state) || cleanString(user.state),
        district: cleanString(overrides.district) || cleanString(user.district),
        occupation: cleanString(overrides.occupation) || cleanString(user.occupation),
        scCategory: cleanString(overrides.scCategory) || cleanString(user.scCategory),
        annualFamilyIncome: overrides.annualFamilyIncome !== undefined
            ? cleanPositiveNumber(overrides.annualFamilyIncome)
            : cleanPositiveNumber(user.annualFamilyIncome),
        businessType: cleanString(overrides.businessType) || cleanString(user.businessType),
        businessRegistrationStatus: cleanString(overrides.businessRegistrationStatus) ||
            cleanString(user.businessRegistrationStatus),
        purpose: effectivePurpose,
        requestedAmount: overrides.requestedAmount !== undefined
            ? cleanPositiveNumber(overrides.requestedAmount)
            : cleanPositiveNumber(user.requestedAmount),
        projectCost: overrides.projectCost !== undefined
            ? cleanPositiveNumber(overrides.projectCost)
            : cleanPositiveNumber(user.projectCost),
        educationLevel: cleanString(overrides.educationLevel) || cleanString(user.educationLevel),
        areaType: cleanString(overrides.areaType) || cleanString(user.areaType),
        categoryPreference: cleanString(overrides.category)
    };

    const availableFields = [];
    const missingFields = [];

    const trackedFields = [
        'age', 'gender', 'state', 'district', 'occupation', 'scCategory',
        'annualFamilyIncome', 'educationLevel', 'areaType', 'businessType',
        'purpose', 'requestedAmount', 'projectCost'
    ];

    for (const key of trackedFields) {
        if (profile[key] !== null && profile[key] !== undefined && profile[key] !== '') {
            availableFields.push(key);
        } else {
            missingFields.push(key);
        }
    }

    profile.availableFields = availableFields;
    profile.missingFields = missingFields;

    return profile;
}

/**
 * Returns a clean, non-sensitive summary suitable for recommendation API responses.
 * Never leaks mobile number, internal DB user IDs, credentials, or verification document links.
 */
function buildSafeProfileSummary(profile) {
    return {
        availableFields: profile.availableFields,
        missingFields: profile.missingFields,
        state: profile.state,
        district: profile.district,
        occupation: profile.occupation,
        businessType: profile.businessType,
        purpose: profile.purpose,
        educationLevel: profile.educationLevel,
        areaType: profile.areaType,
        socialCategoryProvided: Boolean(profile.scCategory),
        incomeProvided: profile.annualFamilyIncome !== null,
        ageProvided: profile.age !== null
    };
}

module.exports = {
    loadAuthenticatedUserProfile,
    buildSafeProfileSummary
};
