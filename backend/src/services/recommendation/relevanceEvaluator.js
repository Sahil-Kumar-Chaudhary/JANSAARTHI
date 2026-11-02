const {
    RELEVANCE_CLASSIFICATION,
    RANKING_WEIGHTS,
    PURPOSE_SUBCOMPONENT_CAPS,
    PROFILE_CONTEXT_SUBCOMPONENT_CAPS,
    TOTAL_SCORE_MAX
} = require('./constants');
const { matchesPhrase } = require('./requirementInterpreter');
const { evaluateOccupationAlignment } = require('./occupationMatcher');

function clampScore(value, maxCap) {
    if (typeof value !== 'number' || !Number.isFinite(value)) return 0;
    return Math.min(maxCap, Math.max(0, value));
}

function buildSchemeSearchBlob(scheme) {
    return [
        scheme.schemeName,
        scheme.targetGroupOrPurpose,
        scheme.category,
        scheme.subcategory,
        scheme.shortDescription,
        scheme.ministry,
        scheme.department,
        ...(Array.isArray(scheme.occupation) ? scheme.occupation : []),
        ...(Array.isArray(scheme.targetGroups) ? scheme.targetGroups : []),
        ...(Array.isArray(scheme.targetBeneficiaries) ? scheme.targetBeneficiaries : [])
    ]
        .filter(Boolean)
        .join(' ')
        .toLowerCase();
}

function buildGeographicScopeBlob(scheme) {
    return [
        scheme.schemeName,
        scheme.targetGroupOrPurpose,
        scheme.shortDescription
    ]
        .filter(Boolean)
        .join(' ')
        .toLowerCase();
}

/**
 * Evaluates a candidate scheme across five mathematically bounded dimensions:
 * A. Purpose & Intent Relevance (0..45: category<=14 + tokens<=21 + expanded<=10)
 * B. Occupation Relevance (0..20: confirmed alignment only; never false-equates distinct roles)
 * C. Geographic Relevance (0..15: conservative jurisdiction handling)
 * D. Bounded RAG Semantic Corroboration (0..12: capped regardless of raw similarity score)
 * E. Profile Context Cues (0..8: areaType<=2 + scCategory<=3 + gender<=3)
 *
 * Total internal score is strictly clamped to 0..100 for deterministic sorting only
 * and is never exposed to clients as an eligibility or probability percentage.
 */
function evaluateRelevance({ scheme, geoMatchType, userProfile, interpretation, ragHint }) {
    const schemeNameLower = (scheme.schemeName || '').toLowerCase();
    const targetLower = (scheme.targetGroupOrPurpose || '').toLowerCase();
    const categoryLower = (scheme.category || '').toLowerCase();
    const blobLower = buildSchemeSearchBlob(scheme);
    const areaScopeLower = buildGeographicScopeBlob(scheme);

    const matchingFactors = [];
    const matchedTerms = [];

    // -------------------------------------------------------------------------
    // A. Purpose & Intent Relevance (max 45 = 14 + 21 + 10)
    // -------------------------------------------------------------------------
    const categoryMatched = interpretation.targetCategories.some(
        cat => cat.toLowerCase() === categoryLower
    );
    const categoryScore = categoryMatched ? PURPOSE_SUBCOMPONENT_CAPS.CATEGORY_ALIGNMENT : 0;
    if (categoryMatched) {
        matchingFactors.push({
            field: 'category',
            value: scheme.category,
            detail: 'Matches interpreted goal domain category'
        });
    }

    let tokenHitsInTargetOrTitle = 0;
    let tokenHitsBroad = 0;
    for (const token of interpretation.tokens) {
        if (matchesPhrase(targetLower, token) || matchesPhrase(schemeNameLower, token)) {
            tokenHitsInTargetOrTitle++;
            matchedTerms.push(token);
        } else if (matchesPhrase(blobLower, token)) {
            tokenHitsBroad++;
            matchedTerms.push(token);
        }
    }

    let expandedHits = 0;
    for (const term of interpretation.expandedTerms) {
        if (matchedTerms.includes(term)) continue;
        if (matchesPhrase(targetLower, term) || matchesPhrase(schemeNameLower, term)) {
            expandedHits++;
            matchedTerms.push(term);
        }
    }

    const directTokenScore = clampScore(
        tokenHitsInTargetOrTitle * 10 + tokenHitsBroad * 4,
        PURPOSE_SUBCOMPONENT_CAPS.DIRECT_AND_BROAD_TOKENS
    );
    const expandedTermScore = clampScore(
        expandedHits * 5,
        PURPOSE_SUBCOMPONENT_CAPS.EXPANDED_DOMAIN_TERMS
    );
    const purposeScore = clampScore(
        categoryScore + directTokenScore + expandedTermScore,
        RANKING_WEIGHTS.PURPOSE_INTENT_MAX
    );

    if (tokenHitsInTargetOrTitle > 0 || expandedHits > 0) {
        matchingFactors.push({
            field: interpretation.hasExplicitPurpose ? 'purpose' : 'requirementContext',
            value: interpretation.explicitQuery || interpretation.effectiveQuery,
            detail: `Matched terms in scheme title/purpose: ${Array.from(new Set(matchedTerms)).slice(0, 5).join(', ')}`
        });
    }

    // -------------------------------------------------------------------------
    // B. Occupation Relevance (max 20) — strict confirmed matches & clarification handling
    // -------------------------------------------------------------------------
    const occupationAssessment = evaluateOccupationAlignment({ scheme, userProfile });
    const occupationScore = clampScore(
        occupationAssessment.occupationScore,
        RANKING_WEIGHTS.OCCUPATION_MAX
    );

    if (occupationAssessment.matchedFactor) {
        matchingFactors.push(occupationAssessment.matchedFactor);
    }

    // Remove the transient userOccProfile helper before returning public assessment metadata
    const publicOccupationAssessment = {
        status: occupationAssessment.status,
        clarificationRequired: occupationAssessment.clarificationRequired,
        userOccupation: occupationAssessment.userOccupation,
        userBusinessType: occupationAssessment.userBusinessType,
        schemeRecordedTarget: occupationAssessment.schemeRecordedTarget,
        summary: occupationAssessment.summary,
        clarificationNote: occupationAssessment.clarificationNote
    };

    // Exclude hard incompatible target demographic/occupation mismatches unless explicitly queried by scheme name
    const schemeNameExplicitlyRequested = Boolean(
        interpretation.explicitQuery &&
        matchesPhrase(interpretation.explicitQuery.toLowerCase(), schemeNameLower.split(/[–-]/)[0].trim())
    );
    if (occupationAssessment.hasHardMismatch && !schemeNameExplicitlyRequested) {
        return {
            included: false,
            relevanceClassification: null,
            matchingFactors,
            matchedTerms: Array.from(new Set(matchedTerms)),
            internalScore: 0,
            dimensions: {
                purposeScore,
                occupationScore: 0,
                geographyScore: 0,
                ragBonus: 0,
                profileContextScore: 0
            },
            subcomponents: {
                purpose: { categoryScore, directTokenScore, expandedTermScore },
                profileContext: { areaScore: 0, socialScore: 0, genderScore: 0 }
            },
            occupationAssessment: publicOccupationAssessment
        };
    }

    // -------------------------------------------------------------------------
    // C. Geographic Relevance (max 15) — conservative jurisdiction handling
    // -------------------------------------------------------------------------
    let rawGeographyScore = 0;
    if (geoMatchType === 'exact_state') {
        rawGeographyScore = RANKING_WEIGHTS.GEOGRAPHY_MAX;
        matchingFactors.push({
            field: 'state',
            value: userProfile.state,
            detail: `Explicitly listed in scheme applicableStates (${(scheme.applicableStates || []).join(', ')})`
        });
    } else if (geoMatchType === 'explicit_all_india' || geoMatchType === 'explicit_all_india_user_state_missing') {
        rawGeographyScore = 10;
    } else if (geoMatchType === 'central_unconfirmed_states') {
        rawGeographyScore = 3;
    } else {
        rawGeographyScore = 0;
    }
    const geographyScore = clampScore(rawGeographyScore, RANKING_WEIGHTS.GEOGRAPHY_MAX);

    // -------------------------------------------------------------------------
    // D. Bounded RAG Semantic Corroboration (max 12)
    // -------------------------------------------------------------------------
    let rawRagBonus = 0;
    if (ragHint) {
        const rawScore = typeof ragHint.score === 'number' && Number.isFinite(ragHint.score)
            ? Math.min(1, Math.max(0, ragHint.score))
            : 0.6;
        rawRagBonus = Math.min(
            RANKING_WEIGHTS.RAG_SEMANTIC_BONUS_MAX,
            Math.max(4, Math.round(rawScore * RANKING_WEIGHTS.RAG_SEMANTIC_BONUS_MAX))
        );
    }
    const ragBonus = clampScore(rawRagBonus, RANKING_WEIGHTS.RAG_SEMANTIC_BONUS_MAX);

    // -------------------------------------------------------------------------
    // E. Profile Context Cues (max 8 = 2 + 3 + 3)
    // -------------------------------------------------------------------------
    let areaScore = 0;
    if (userProfile.areaType) {
        const areaLower = userProfile.areaType.toLowerCase();
        if (areaLower.includes('rural') && ['rural', 'gramin', 'village'].some(w => matchesPhrase(areaScopeLower, w))) {
            areaScore = PROFILE_CONTEXT_SUBCOMPONENT_CAPS.AREA_TYPE;
            matchingFactors.push({
                field: 'areaType',
                value: userProfile.areaType,
                detail: 'Topical alignment with rural-focused scheme scope'
            });
        } else if (areaLower.includes('urban') && ['urban', 'city', 'cities', 'municipal', 'town'].some(w => matchesPhrase(areaScopeLower, w))) {
            areaScore = PROFILE_CONTEXT_SUBCOMPONENT_CAPS.AREA_TYPE;
            matchingFactors.push({
                field: 'areaType',
                value: userProfile.areaType,
                detail: 'Topical alignment with urban-focused scheme scope'
            });
        }
    }

    let socialScore = 0;
    if (userProfile.scCategory) {
        const scLower = userProfile.scCategory.toLowerCase();
        if ((scLower.includes('sc') && /\bsc\b|sc\/st|sc-st/i.test(blobLower)) ||
            (scLower.includes('st') && /\bst\b|sc\/st|sc-st/i.test(blobLower)) ||
            (scLower.includes('obc') && /\bobc\b|backward classes/i.test(blobLower))) {
            socialScore = PROFILE_CONTEXT_SUBCOMPONENT_CAPS.SOCIAL_CATEGORY;
            matchingFactors.push({
                field: 'scCategory',
                value: userProfile.scCategory,
                detail: 'Topical reference in scheme target group (official criteria remain unverified)'
            });
        }
    }

    let genderScore = 0;
    if (userProfile.gender && /^(female|woman|girl)$/i.test(userProfile.gender)) {
        if (/\b(women|woman|girl|girls|mahila|maternity|matru|widow)\b/i.test(blobLower)) {
            genderScore = PROFILE_CONTEXT_SUBCOMPONENT_CAPS.GENDER_TARGET;
            matchingFactors.push({
                field: 'gender',
                value: userProfile.gender,
                detail: 'Topical reference to women/girls in scheme target group'
            });
        }
    }

    const profileContextScore = clampScore(
        areaScore + socialScore + genderScore,
        RANKING_WEIGHTS.PROFILE_CONTEXT_MAX
    );

    // Must have actual topical/purpose/occupation/RAG signal — geography or demographics alone never create a match
    const hasTopicalAlignment = purposeScore > 0 || occupationScore > 0 || ragBonus > 0;
    const rawTotal = purposeScore + occupationScore + geographyScore + ragBonus + profileContextScore;
    const internalScore = hasTopicalAlignment ? clampScore(rawTotal, TOTAL_SCORE_MAX) : 0;

    // -------------------------------------------------------------------------
    // Qualitative Relevance Classification (never overrides clarification or weak evidence)
    // -------------------------------------------------------------------------
    let classification = RELEVANCE_CLASSIFICATION.INSUFFICIENT_INFO;
    const hasStrongRagWithoutProfileEvidence =
        purposeScore === 0 && occupationScore === 0 && ragBonus >= 8;

    if (!hasTopicalAlignment || (internalScore < 12 && !hasStrongRagWithoutProfileEvidence)) {
        classification = null; // Filtered out as unrelated / noise
    } else if (purposeScore === 0 && occupationScore === 0) {
        // Pure RAG hint without structured purpose/occupation evidence must stay Insufficient information
        classification = RELEVANCE_CLASSIFICATION.INSUFFICIENT_INFO;
    } else if (!interpretation.hasExplicitPurpose && !interpretation.occupationSignal) {
        classification = RELEVANCE_CLASSIFICATION.INSUFFICIENT_INFO;
    } else if (
        (scheme.governmentLevel || 'unknown').toLowerCase() === 'unknown' &&
        purposeScore < 24 &&
        occupationScore === 0
    ) {
        classification = RELEVANCE_CLASSIFICATION.INSUFFICIENT_INFO;
    } else if (
        occupationAssessment.clarificationRequired ||
        (occupationAssessment.userOccProfile?.isAmbiguous && purposeScore < 24)
    ) {
        // Do NOT claim full relevance when occupation is ambiguous or specialized target requires clarification;
        // do NOT discard as irrelevant either if purposeful domain/keyword overlap exists.
        classification = purposeScore >= 14
            ? RELEVANCE_CLASSIFICATION.POTENTIALLY_RELEVANT
            : RELEVANCE_CLASSIFICATION.INSUFFICIENT_INFO;
    } else if (
        internalScore >= 38 &&
        (purposeScore >= 24 || (purposeScore >= 14 && occupationScore >= 15))
    ) {
        classification = RELEVANCE_CLASSIFICATION.RELEVANT;
    } else if (internalScore >= 18 && (purposeScore >= 14 || occupationScore >= 15)) {
        classification = RELEVANCE_CLASSIFICATION.POTENTIALLY_RELEVANT;
    } else {
        classification = RELEVANCE_CLASSIFICATION.INSUFFICIENT_INFO;
    }

    return {
        included: classification !== null,
        relevanceClassification: classification,
        matchingFactors,
        matchedTerms: Array.from(new Set(matchedTerms)),
        internalScore,
        dimensions: {
            purposeScore,
            occupationScore,
            geographyScore,
            ragBonus,
            profileContextScore
        },
        subcomponents: {
            purpose: { categoryScore, directTokenScore, expandedTermScore },
            profileContext: { areaScore, socialScore, genderScore }
        },
        occupationAssessment: publicOccupationAssessment
    };
}

module.exports = {
    evaluateRelevance,
    clampScore
};
