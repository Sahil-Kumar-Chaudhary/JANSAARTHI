const { RELEVANCE_CLASSIFICATION, TOTAL_SCORE_MAX } = require('./constants');

const TIER_PRIORITY = Object.freeze({
    [RELEVANCE_CLASSIFICATION.RELEVANT]: 3,
    [RELEVANCE_CLASSIFICATION.POTENTIALLY_RELEVANT]: 2,
    [RELEVANCE_CLASSIFICATION.INSUFFICIENT_INFO]: 1
});

function boundedInternalScore(item) {
    const raw = Number(item?.relevance?.internalScore);
    if (!Number.isFinite(raw)) return 0;
    return Math.min(TOTAL_SCORE_MAX, Math.max(0, raw));
}

/**
 * Deterministically ranks evaluated recommendation candidates without exposing arbitrary percentages.
 * Priority:
 * 1. Relevance tier (Relevant > Potentially relevant > Insufficient information)
 * 2. Confirmed occupation match (no pending occupational clarification) over ambiguous/clarification-needed
 * 3. Bounded internal weighted relevance score (0..100)
 * 4. Known jurisdiction over unknown jurisdiction
 * 5. Verified record before Unverified record
 * 6. Canonical schemeId ascending tie-breaker
 */
function rankRecommendations(evaluatedItems, limit = 10) {
    const sorted = [...evaluatedItems].sort((a, b) => {
        const tierDiff = (TIER_PRIORITY[b.relevance.relevanceClassification] || 0) -
            (TIER_PRIORITY[a.relevance.relevanceClassification] || 0);
        if (tierDiff !== 0) return tierDiff;

        const aClarify = a.relevance.occupationAssessment?.clarificationRequired ? 0 : 1;
        const bClarify = b.relevance.occupationAssessment?.clarificationRequired ? 0 : 1;
        if (bClarify !== aClarify) return bClarify - aClarify;

        const scoreDiff = boundedInternalScore(b) - boundedInternalScore(a);
        if (scoreDiff !== 0) return scoreDiff;

        const aKnownGov = a.scheme.governmentLevel && a.scheme.governmentLevel !== 'unknown' ? 1 : 0;
        const bKnownGov = b.scheme.governmentLevel && b.scheme.governmentLevel !== 'unknown' ? 1 : 0;
        if (bKnownGov !== aKnownGov) return bKnownGov - aKnownGov;

        const aVer = a.scheme.verificationStatus === 'Verified' ? 1 : 0;
        const bVer = b.scheme.verificationStatus === 'Verified' ? 1 : 0;
        if (bVer !== aVer) return bVer - aVer;

        return String(a.scheme.schemeId || '').localeCompare(String(b.scheme.schemeId || ''));
    });

    return sorted.slice(0, limit);
}

module.exports = {
    rankRecommendations,
    TIER_PRIORITY,
    boundedInternalScore
};
