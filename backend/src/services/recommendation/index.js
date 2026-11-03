const { loadAuthenticatedUserProfile, buildSafeProfileSummary } = require('./profileLoader');
const { interpretRequirement } = require('./requirementInterpreter');
const { retrieveRagCandidateHints } = require('./ragRetrievalAdapter');
const { retrieveCandidateSchemes } = require('./candidateRetriever');
const { evaluateRelevance } = require('./relevanceEvaluator');
const { evaluateEligibility } = require('./eligibilityEvaluator');
const { buildExplanation } = require('./explanationBuilder');
const { rankRecommendations } = require('./resultRanker');

/**
 * Orchestrates JANSAARTHI's explainable scheme recommendation pipeline:
 * 1. Load authenticated user profile (strictly scoped by JWT userId)
 * 2. Interpret requirement + occupational/business context
 * 3. Optional non-authoritative RAG semantic/hybrid retrieval for free-text queries
 * 4. Retrieve compatible MongoDB Scheme records
 * 5. Evaluate topical relevance separately from official eligibility status
 * 6. Deterministically rank results and assemble transparent explanations
 */
async function generateRecommendations({
    userId,
    requestInput = {},
    options = {},
    dependencies = {}
}) {
    const profileLoader = dependencies.loadUserProfile || loadAuthenticatedUserProfile;
    const ragRetriever = dependencies.retrieveRagHints || retrieveRagCandidateHints;
    const candidateFetcher = dependencies.retrieveCandidates || retrieveCandidateSchemes;

    const userProfile = await profileLoader(userId, requestInput);
    if (!userProfile) {
        return { notFound: true };
    }

    const limit = Math.min(25, Math.max(1, parseInt(options.limit, 10) || 10));
    const interpretation = interpretRequirement(userProfile, requestInput);

    if (!interpretation.hasMeaningfulIntent) {
        return {
            status: 'success',
            generatedAt: new Date().toISOString(),
            disclaimer: 'Recommendations reflect topical relevance based on available catalogue metadata. They do not confirm scheme eligibility, benefit amounts, or active application status.',
            profileSummary: buildSafeProfileSummary(userProfile),
            interpretedRequirement: {
                effectiveQuery: null,
                source: interpretation.requirementSource,
                detectedIntents: [],
                targetCategories: [],
                ragStatus: 'skipped'
            },
            totalRecommendations: 0,
            emptyReason: 'No stated requirement, purpose, occupation, or business goal is available yet. Please describe your goal or update your profile to view relevant government schemes.',
            recommendations: []
        };
    }

    const useRag = options.useRag !== false && Boolean(interpretation.explicitQuery);
    const { ragStatus, hintsById } = await ragRetriever({
        query: interpretation.explicitQuery,
        enabled: useRag,
        k: Math.min(10, Math.max(5, limit))
    });

    const candidates = await candidateFetcher({
        userProfile,
        interpretation,
        ragHintsById: hintsById
    });

    const evaluated = [];
    for (const candidate of candidates) {
        const ragHint = hintsById.get(candidate.scheme.schemeId) || null;
        const relevance = evaluateRelevance({
            scheme: candidate.scheme,
            geoMatchType: candidate.geoMatchType,
            userProfile,
            interpretation,
            ragHint
        });

        if (!relevance.included) {
            continue;
        }

        const eligibility = evaluateEligibility(candidate.scheme, userProfile);
        evaluated.push({
            scheme: candidate.scheme,
            geoMatchType: candidate.geoMatchType,
            relevance,
            eligibility,
            ragHint
        });
    }

    const ranked = rankRecommendations(evaluated, limit);
    const recommendations = ranked.map(item =>
        buildExplanation({
            scheme: item.scheme,
            geoMatchType: item.geoMatchType,
            userProfile,
            interpretation,
            relevance: item.relevance,
            eligibility: item.eligibility,
            ragHint: item.ragHint
        })
    );

    const response = {
        status: 'success',
        generatedAt: new Date().toISOString(),
        disclaimer: 'Recommendations reflect topical relevance to your profile and stated goal based on available catalogue metadata. They do not confirm scheme eligibility, benefit amounts, or active application status.',
        profileSummary: buildSafeProfileSummary(userProfile),
        interpretedRequirement: {
            effectiveQuery: interpretation.effectiveQuery,
            source: interpretation.requirementSource,
            detectedIntents: interpretation.detectedIntents,
            targetCategories: interpretation.targetCategories,
            ragStatus
        },
        totalRecommendations: recommendations.length,
        recommendations
    };

    if (recommendations.length === 0) {
        response.emptyReason = 'No government schemes in the catalogue matched your stated requirement and geographic criteria closely enough without fabricating relevance.';
    }

    return response;
}

module.exports = {
    generateRecommendations
};
