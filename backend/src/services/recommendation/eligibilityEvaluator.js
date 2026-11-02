const { ELIGIBILITY_STATUS } = require('./constants');

/**
 * Separates scheme eligibility evaluation strictly from topical relevance.
 * Never returns "Verified eligible" or "Verified ineligible" unless the scheme carries
 * verified record status AND verified eligibility rules/thresholds.
 */
function evaluateEligibility(scheme, userProfile) {
    const completeness = scheme.dataCompleteness || {};
    const hasVerifiedCriteria =
        scheme.verificationStatus === 'Verified' &&
        scheme.eligibilityVerificationStatus === 'Verified' &&
        completeness.hasVerifiedEligibility === true;

    if (!hasVerifiedCriteria) {
        return {
            status: ELIGIBILITY_STATUS.NOT_YET_ASSESSED,
            isVerified: false,
            summary: 'Official scheme eligibility rules have not been verified in the database. Target group categorization is not proof of eligibility.',
            evaluatedCriteria: [],
            pendingCriteria: [
                'Verified scheme eligibility rules',
                'Official age, income, or occupation thresholds',
                'Required document verification'
            ]
        };
    }

    const evaluatedCriteria = [];
    const undeterminedChecks = [];
    let failedRule = null;

    // 1. Verified age bounds check
    const ageCriteria = scheme.ageCriteria || {};
    if (ageCriteria.minAge !== null && ageCriteria.minAge !== undefined ||
        ageCriteria.maxAge !== null && ageCriteria.maxAge !== undefined) {
        if (userProfile.age === null) {
            undeterminedChecks.push('User age not provided to check verified age criteria.');
        } else {
            const minOk = ageCriteria.minAge == null || userProfile.age >= ageCriteria.minAge;
            const maxOk = ageCriteria.maxAge == null || userProfile.age <= ageCriteria.maxAge;
            if (!minOk || !maxOk) {
                failedRule = `User age (${userProfile.age}) is outside verified age criteria.`;
            } else {
                evaluatedCriteria.push(`Age (${userProfile.age}) matches verified age criteria.`);
            }
        }
    }

    // 2. Verified income ceiling check
    const incomeCriteria = scheme.incomeCriteria || {};
    if (incomeCriteria.maxIncome !== null && incomeCriteria.maxIncome !== undefined) {
        if (userProfile.annualFamilyIncome === null) {
            undeterminedChecks.push('Annual family income not provided to check verified income ceiling.');
        } else if (userProfile.annualFamilyIncome > incomeCriteria.maxIncome) {
            failedRule = failedRule || `Annual family income exceeds verified ceiling (${incomeCriteria.maxIncome}).`;
        } else {
            evaluatedCriteria.push('Annual family income falls within verified ceiling.');
        }
    }

    // 3. Verified social category check
    if (Array.isArray(scheme.socialCategoryCriteria) && scheme.socialCategoryCriteria.length > 0) {
        if (!userProfile.scCategory) {
            undeterminedChecks.push('Social category not provided to verify category-specific rule.');
        } else {
            const allowed = scheme.socialCategoryCriteria.map(c => c.toLowerCase());
            if (!allowed.includes(userProfile.scCategory.toLowerCase()) && !allowed.includes('all')) {
                failedRule = failedRule || `Social category (${userProfile.scCategory}) does not match verified scheme category restriction.`;
            } else {
                evaluatedCriteria.push(`Social category (${userProfile.scCategory}) matches verified restriction.`);
            }
        }
    }

    // 4. Verified state check when applicableStates is explicitly populated
    if (Array.isArray(scheme.applicableStates) && scheme.applicableStates.length > 0) {
        const statesLower = scheme.applicableStates.map(s => s.toLowerCase());
        if (!statesLower.includes('all india')) {
            if (!userProfile.state) {
                undeterminedChecks.push('User state not provided to confirm verified state coverage.');
            } else if (!statesLower.includes(userProfile.state.toLowerCase())) {
                failedRule = failedRule || `User state (${userProfile.state}) is outside verified applicable states.`;
            } else {
                evaluatedCriteria.push(`State (${userProfile.state}) matches verified applicable states.`);
            }
        }
    }

    if (failedRule) {
        return {
            status: ELIGIBILITY_STATUS.VERIFIED_INELIGIBLE,
            isVerified: true,
            summary: failedRule,
            evaluatedCriteria,
            pendingCriteria: []
        };
    }

    // If unstructured text rules exist alongside structured checks or some profile inputs were absent
    if (undeterminedChecks.length > 0) {
        return {
            status: ELIGIBILITY_STATUS.UNABLE_TO_DETERMINE,
            isVerified: true,
            summary: undeterminedChecks.join(' '),
            evaluatedCriteria,
            pendingCriteria: undeterminedChecks
        };
    }

    if (evaluatedCriteria.length === 0) {
        return {
            status: ELIGIBILITY_STATUS.UNABLE_TO_DETERMINE,
            isVerified: true,
            summary: 'Verified narrative rules exist but require manual document verification against applicant particulars.',
            evaluatedCriteria: scheme.eligibilityCriteria || [],
            pendingCriteria: ['Applicant verification against narrative eligibility criteria']
        };
    }

    return {
        status: ELIGIBILITY_STATUS.VERIFIED_ELIGIBLE,
        isVerified: true,
        summary: 'Verified structured eligibility criteria match provided profile attributes.',
        evaluatedCriteria,
        pendingCriteria: []
    };
}

module.exports = {
    evaluateEligibility
};
