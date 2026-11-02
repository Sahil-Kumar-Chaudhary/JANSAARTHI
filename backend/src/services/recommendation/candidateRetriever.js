const Scheme = require('../../models/Scheme');
const { formatSchemeResponse } = require('../../controllers/schemeController');

function escapeRegex(str) {
    return str.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

/**
 * Checks whether a scheme's explicit state list is compatible with the user's known state.
 * Never assumes Central schemes with empty applicableStates cover All India.
 */
function evaluateGeographicCompatibility(scheme, userState) {
    const cleanUserState = typeof userState === 'string' && userState.trim() ? userState.trim() : null;
    const states = Array.isArray(scheme.applicableStates)
        ? scheme.applicableStates.map(s => String(s).trim()).filter(Boolean)
        : [];
    const govLevel = (scheme.governmentLevel || 'unknown').toLowerCase();

    if (!cleanUserState) {
        if (states.some(s => s.toLowerCase() === 'all india')) {
            return { compatible: true, matchType: 'explicit_all_india_user_state_missing' };
        }
        return {
            compatible: true,
            matchType: govLevel === 'unknown' ? 'unknown_jurisdiction_user_state_missing' : 'user_state_missing'
        };
    }

    const userLower = cleanUserState.toLowerCase();

    if (states.length > 0) {
        if (states.some(s => s.toLowerCase() === userLower)) {
            return { compatible: true, matchType: 'exact_state' };
        }
        if (states.some(s => s.toLowerCase() === 'all india')) {
            return { compatible: true, matchType: 'explicit_all_india' };
        }
        return { compatible: false, matchType: 'other_state_only' };
    }

    if (govLevel === 'central') {
        return { compatible: true, matchType: 'central_unconfirmed_states' };
    }

    return { compatible: true, matchType: 'unknown_jurisdiction' };
}

/**
 * Retrieves normalized Scheme candidates from MongoDB matching interpreted categories,
 * expanded requirement keywords, user occupation, user state, or RAG canonical IDs.
 */
async function retrieveCandidateSchemes({ userProfile, interpretation, ragHintsById = new Map() }) {
    if (!interpretation.hasMeaningfulIntent) {
        return [];
    }

    const orConditions = [];

    if (interpretation.targetCategories.length > 0) {
        orConditions.push({
            category: {
                $in: interpretation.targetCategories.map(cat => new RegExp(`^${escapeRegex(cat)}$`, 'i'))
            }
        });
    }

    const searchTerms = Array.from(
        new Set([...interpretation.tokens, ...interpretation.expandedTerms])
    ).slice(0, 18);

    for (const term of searchTerms) {
        if (term.length < 3) continue;
        const regex = new RegExp(escapeRegex(term), 'i');
        orConditions.push(
            { schemeName: regex },
            { targetGroupOrPurpose: regex },
            { subcategory: regex },
            { shortDescription: regex },
            { occupation: regex },
            { targetBeneficiaries: regex }
        );
    }

    const ragIds = Array.from(ragHintsById.keys());
    if (ragIds.length > 0) {
        orConditions.push({ schemeId: { $in: ragIds } });
    }

    if (userProfile.state) {
        orConditions.push({
            applicableStates: new RegExp(`^${escapeRegex(userProfile.state)}$`, 'i')
        });
    }

    if (orConditions.length === 0) {
        return [];
    }

    const rawDocs = await Scheme.find({ $or: orConditions }).lean({ virtuals: true });

    const compatibleCandidates = [];
    for (const doc of rawDocs) {
        const normalized = formatSchemeResponse(doc);
        const geo = evaluateGeographicCompatibility(normalized, userProfile.state);
        if (!geo.compatible) {
            continue;
        }
        compatibleCandidates.push({
            scheme: normalized,
            geoMatchType: geo.matchType
        });
    }

    return compatibleCandidates;
}

module.exports = {
    evaluateGeographicCompatibility,
    retrieveCandidateSchemes
};
