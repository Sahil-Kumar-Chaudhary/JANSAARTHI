/**
 * Builds truthful, human-readable explanations and explicit missing-information lists
 * grounded strictly in recorded database metadata and available user profile fields.
 */
function buildExplanation({ scheme, geoMatchType, userProfile, interpretation, relevance, eligibility, ragHint }) {
    const reasons = [];
    const occAssessment = relevance.occupationAssessment || {};
    const occNeedsClarification = Boolean(occAssessment.clarificationRequired);

    if (scheme.targetGroupOrPurpose) {
        if (occNeedsClarification) {
            reasons.push(
                `Recorded scheme purpose is '${scheme.targetGroupOrPurpose}', which overlaps with your stated goal ('${interpretation.explicitQuery || interpretation.effectiveQuery}'), subject to occupational clarification.`
            );
        } else if (interpretation.hasExplicitPurpose) {
            reasons.push(
                `Recorded scheme purpose is '${scheme.targetGroupOrPurpose}', which relates to your stated goal ('${interpretation.explicitQuery}').`
            );
        } else {
            reasons.push(
                `Recorded scheme purpose is '${scheme.targetGroupOrPurpose}', aligning with your profile context.`
            );
        }
    }

    if (occNeedsClarification && occAssessment.summary) {
        reasons.push(occAssessment.summary);
    } else if (occAssessment.hasMismatch && occAssessment.summary) {
        reasons.push(occAssessment.summary);
    } else if (relevance.dimensions.occupationScore > 0 && interpretation.occupationSignal) {
        reasons.push(
            occAssessment.summary ||
            `Target group metadata aligns with your occupation ('${interpretation.occupationSignal}').`
        );
    }

    if (relevance.dimensions.purposeScore >= 14 && scheme.category) {
        const hasCatFactor = relevance.matchingFactors.some(f => f.field === 'category');
        if (hasCatFactor) {
            reasons.push(`Categorized under '${scheme.category}', matching your requirement domain.`);
        }
    }

    if (geoMatchType === 'exact_state') {
        reasons.push(`Explicitly listed as applicable in your state (${userProfile.state}).`);
    } else if (geoMatchType === 'central_unconfirmed_states') {
        reasons.push(
            `Administered at the Central level${scheme.ministry ? ` (${scheme.ministry})` : ''}; state-level implementation list is not explicitly specified.`
        );
    } else if (geoMatchType === 'unknown_jurisdiction' || geoMatchType === 'unknown_jurisdiction_user_state_missing') {
        reasons.push('Government jurisdiction and state coverage are currently unknown in the catalogue dataset.');
    }

    if (ragHint) {
        reasons.push('Retrieved by semantic/hybrid scheme search as topically aligned with your requirement.');
    }

    if (reasons.length === 0) {
        reasons.push('Partial keyword correspondence found; profile details or scheme metadata are currently limited.');
    }

    // Build honest list of missing information preventing eligibility or target confirmation
    const missingInformation = [];
    if (occNeedsClarification && occAssessment.clarificationNote) {
        missingInformation.push(occAssessment.clarificationNote);
    }

    const completeness = scheme.dataCompleteness || {};

    if (!completeness.hasVerifiedEligibility) {
        missingInformation.push('Verified scheme eligibility rules and applicant conditions');
    }
    if (!completeness.hasVerifiedBenefits) {
        missingInformation.push('Verified benefit amounts, loan limits, or subsidy details');
    }
    if (!completeness.hasVerifiedDocuments) {
        missingInformation.push('Required documents list');
    }
    if (!completeness.hasVerifiedApplicationProcess) {
        missingInformation.push('Verified step-by-step application process');
    }
    if (!completeness.hasTraceableOfficialSource || !completeness.hasOfficialApplicationUrl) {
        missingInformation.push('Specific official government source webpage and application portal URL');
    }
    if (scheme.schemeStatus === 'unknown' || scheme.applicationStatus === 'unknown') {
        missingInformation.push('Confirmed official lifecycle (active/discontinued) and application status');
    }
    if ((scheme.governmentLevel || 'unknown').toLowerCase() === 'unknown') {
        missingInformation.push('Confirmed government jurisdiction level');
    } else if (scheme.governmentLevel === 'Central' && (!scheme.applicableStates || scheme.applicableStates.length === 0)) {
        missingInformation.push('Confirmed state-level applicability list (not automatically assumed All India)');
    }

    if (!userProfile.state) {
        missingInformation.push('User state not provided to confirm regional availability');
    }
    if (!interpretation.occupationSignal) {
        missingInformation.push('User occupation unknown or not provided');
    }
    if (userProfile.annualFamilyIncome === null) {
        missingInformation.push('Annual family income not provided (required once official income thresholds are verified)');
    }

    return {
        schemeId: scheme.schemeId,
        schemeName: scheme.schemeName,
        category: scheme.category,
        subcategory: scheme.subcategory || null,
        ministry: scheme.ministry || null,
        department: scheme.department || null,
        governmentLevel: scheme.governmentLevel || 'unknown',
        applicableStates: Array.isArray(scheme.applicableStates) ? scheme.applicableStates : [],
        relevantDescription: scheme.shortDescription || scheme.targetGroupOrPurpose || scheme.category,
        targetGroupOrPurpose: scheme.targetGroupOrPurpose || null,
        relevanceClassification: relevance.relevanceClassification,
        reasons,
        matchingProfileFactors: relevance.matchingFactors,
        missingInformation,
        occupationAssessment: {
            status: occAssessment.status || 'Unknown',
            clarificationRequired: occNeedsClarification,
            userOccupation: occAssessment.userOccupation ?? null,
            userBusinessType: occAssessment.userBusinessType ?? null,
            schemeRecordedTarget: occAssessment.schemeRecordedTarget ?? (scheme.targetGroupOrPurpose || null),
            summary: occAssessment.summary || null
        },
        eligibilityStatus: eligibility.status,
        eligibilityAssessment: eligibility,
        verificationStatus: scheme.verificationStatus || 'Unverified',
        schemeStatus: scheme.schemeStatus || 'unknown',
        applicationStatus: scheme.applicationStatus || 'unknown',
        sourceMetadata: {
            catalogueSource: scheme.catalogueSource || scheme.sourcePlatform || null,
            sourcePlatform: scheme.sourcePlatform || scheme.catalogueSource || null,
            sourceName: scheme.sourceName || null,
            sourceUrl: scheme.sourceUrl || null,
            officialApplicationUrl: scheme.officialApplicationUrl || null,
            officialGuidelinesUrl: scheme.officialGuidelinesUrl || null,
            dataCompleteness: completeness
        }
    };
}

module.exports = {
    buildExplanation
};
