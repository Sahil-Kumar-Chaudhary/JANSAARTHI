const { generateRecommendations } = require('../services/recommendation');

const VALID_STRING_OVERRIDES = [
    'requirement', 'purpose', 'occupation', 'businessType', 'businessRegistrationStatus',
    'state', 'district', 'category', 'educationLevel', 'areaType', 'scCategory', 'gender'
];

const VALID_NUMERIC_OVERRIDES = ['age', 'annualFamilyIncome', 'requestedAmount', 'projectCost'];

function parsePositiveInt(val) {
    if (val === undefined || val === null || val === '') return undefined;
    const parsed = parseInt(val, 10);
    return Number.isNaN(parsed) ? NaN : parsed;
}

/**
 * Validates and extracts request-scoped recommendation parameters cleanly.
 * Never accepts or honors caller-supplied `userId` or `mobile` overrides.
 */
function extractValidatedRequest(req) {
    const sourceObj = req.method === 'POST' ? (req.body || {}) : {};
    const requestInput = {};

    if (req.method === 'POST' && (typeof req.body !== 'object' || Array.isArray(req.body))) {
        return { error: 'Request body must be a JSON object.' };
    }

    // Optional query string support for GET /api/recommendations?requirement=...
    if (typeof req.query.requirement === 'string' && req.query.requirement.trim()) {
        requestInput.requirement = req.query.requirement.trim();
    } else if (typeof req.query.purpose === 'string' && req.query.purpose.trim()) {
        requestInput.purpose = req.query.purpose.trim();
    }
    if (typeof req.query.category === 'string' && req.query.category.trim()) {
        requestInput.category = req.query.category.trim();
    }

    for (const field of VALID_STRING_OVERRIDES) {
        if (sourceObj[field] !== undefined && sourceObj[field] !== null) {
            if (typeof sourceObj[field] !== 'string') {
                return { error: `Field '${field}' must be a string.` };
            }
            const trimmed = sourceObj[field].trim();
            if (trimmed.length > 1000) {
                return { error: `Field '${field}' must not exceed 1000 characters.` };
            }
            if (trimmed.length > 0) {
                requestInput[field] = trimmed;
            }
        }
    }

    if (requestInput.requirement && requestInput.requirement.length > 1000) {
        return { error: "Field 'requirement' must not exceed 1000 characters." };
    }

    for (const field of VALID_NUMERIC_OVERRIDES) {
        if (sourceObj[field] !== undefined && sourceObj[field] !== null && sourceObj[field] !== '') {
            const num = Number(sourceObj[field]);
            if (!Number.isFinite(num) || num < 0) {
                return { error: `Field '${field}' must be a non-negative number.` };
            }
            requestInput[field] = num;
        }
    }

    const rawLimit = sourceObj.limit !== undefined ? sourceObj.limit : req.query.limit;
    const parsedLimit = parsePositiveInt(rawLimit);
    if (Number.isNaN(parsedLimit) || (parsedLimit !== undefined && parsedLimit < 1)) {
        return { error: "Parameter 'limit' must be a positive integer." };
    }

    const rawUseRag = sourceObj.useRag !== undefined ? sourceObj.useRag : req.query.useRag;
    const useRag = rawUseRag === false || rawUseRag === 'false' ? false : true;

    return {
        requestInput,
        options: {
            limit: parsedLimit || 10,
            useRag
        }
    };
}

/**
 * Shared handler for GET /api/recommendations and POST /api/recommendations.
 * Strictly authenticated via authMiddleware (`req.userId` from JWT only).
 */
async function handleRecommendations(req, res) {
    try {
        if (!req.userId) {
            return res.status(401).json({
                status: 'error',
                code: 'UNAUTHORIZED',
                message: 'Authentication required to generate personalized recommendations.'
            });
        }

        const validation = extractValidatedRequest(req);
        if (validation.error) {
            return res.status(400).json({
                status: 'error',
                code: 'INVALID_RECOMMENDATION_INPUT',
                message: validation.error
            });
        }

        const result = await generateRecommendations({
            userId: req.userId,
            requestInput: validation.requestInput,
            options: validation.options
        });

        if (result.notFound) {
            return res.status(404).json({
                status: 'error',
                code: 'USER_NOT_FOUND',
                message: 'Authenticated user profile was not found.'
            });
        }

        return res.status(200).json(result);
    } catch (error) {
        console.error('[RecommendationController] Error generating recommendations:', error);
        return res.status(500).json({
            status: 'error',
            code: 'RECOMMENDATION_FAILED',
            message: 'Failed to generate scheme recommendations due to an internal server error.'
        });
    }
}

exports.getRecommendations = handleRecommendations;
exports.postRecommendations = handleRecommendations;
exports.extractValidatedRequest = extractValidatedRequest;
