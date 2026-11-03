const mongoose = require('mongoose');
const Scheme = require('../models/Scheme');

/**
 * Escapes special regex characters in a user search string to prevent ReDoS / injection.
 */
function escapeRegex(str) {
    if (!str || typeof str !== 'string') return '';
    return str.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

/**
 * Normalizes a lean Scheme document for public API responses.
 * Ensures source traceability, eligibility separation, and accurate dataCompleteness flags.
 */
function formatSchemeResponse(s) {
    const cleanEligibility = Array.isArray(s.eligibilityCriteria)
        ? s.eligibilityCriteria.filter(item => typeof item === 'string' && !/^Target:\s*/i.test(item.trim()))
        : [];

    const sourceUrl = Scheme.sanitizeSpecificUrl(s.sourceUrl);
    const officialApplicationUrl = Scheme.sanitizeSpecificUrl(s.officialApplicationUrl);
    const officialGuidelinesUrl = Scheme.sanitizeSpecificUrl(s.officialGuidelinesUrl);

    const normalized = {
        ...s,
        governmentLevel: s.governmentLevel || 'unknown',
        applicableStates: Array.isArray(s.applicableStates) ? s.applicableStates : [],
        schemeStatus: s.schemeStatus || 'unknown',
        applicationStatus: s.applicationStatus || 'unknown',
        verificationStatus: s.verificationStatus || 'Unverified',
        sourceUrl,
        officialApplicationUrl,
        officialGuidelinesUrl,
        eligibilityCriteria: cleanEligibility,
        eligibilityVerificationStatus: s.eligibilityVerificationStatus || 'Unverified',
        targetGroupOrPurpose: s.targetGroupOrPurpose || s.shortDescription || (Array.isArray(s.targetGroups) && s.targetGroups[0]) || null,
        sourcePlatform: s.sourcePlatform || s.catalogueSource || null,
        catalogueSource: s.catalogueSource || s.sourcePlatform || null
    };

    normalized.dataCompleteness = Scheme.computeDataCompleteness(normalized);

    return {
        ...normalized,
        id: normalized.schemeId,
        name: normalized.schemeName,
        purpose: normalized.targetGroupOrPurpose || normalized.shortDescription || ''
    };
}

/**
 * GET /api/schemes
 * Retrieves paginated, filterable, and searchable government schemes from MongoDB.
 *
 * Supported Query Parameters:
 * - page: Integer (default 1)
 * - limit: Integer (default 10, max 100)
 * - search / q: String (searches across name, category, ministry, department, targetGroupOrPurpose)
 * - name: String (filters by name match)
 * - category: String (e.g. "Business & Entrepreneurship")
 * - governmentLevel: "Central" | "State" | "Union Territory" | "unknown"
 * - state: String (e.g. "Gujarat", "Assam")
 * - includeNational: Boolean ("true" to include schemes explicitly marked "All India")
 * - schemeStatus / status: "Active" | "Discontinued" | "Proposed" | "unknown"
 * - applicationStatus: "Open" | "Closed" | "Upcoming" | "unknown"
 * - verificationStatus: "Verified" | "Unverified" | "Pending Review"
 * - eligibilityVerificationStatus: "Verified" | "Partial" | "Unverified"
 * - hasVerifiedEligibility: "true" | "false"
 * - hasTraceableOfficialSource: "true" | "false"
 * - sort: "name_asc" | "name_desc" | "newest" | "id_asc" | "id_desc" (default "id_asc")
 */
exports.getAllSchemes = async (req, res) => {
    try {
        const query = {};
        const andConditions = [];

        // 1. Pagination parameters
        let page = parseInt(req.query.page, 10);
        let limit = parseInt(req.query.limit, 10);

        if (isNaN(page) || page < 1) page = 1;
        if (isNaN(limit) || limit < 1) limit = 10;
        if (limit > 100) limit = 100;

        const skip = (page - 1) * limit;

        // 2. Search / Keyword filtering
        const searchTerm = (req.query.search || req.query.q || '').trim();
        const nameFilter = (req.query.name || '').trim();

        if (searchTerm) {
            const regex = new RegExp(escapeRegex(searchTerm), 'i');
            andConditions.push({
                $or: [
                    { schemeName: regex },
                    { schemeId: regex },
                    { category: regex },
                    { ministry: regex },
                    { department: regex },
                    { targetGroupOrPurpose: regex },
                    { shortDescription: regex },
                    { targetBeneficiaries: regex }
                ]
            });
        } else if (nameFilter) {
            query.schemeName = new RegExp(escapeRegex(nameFilter), 'i');
        }

        // 3. Category filtering
        const category = (req.query.category || '').trim();
        if (category && category.toLowerCase() !== 'all') {
            query.category = new RegExp(`^${escapeRegex(category)}$`, 'i');
        }

        // 4. Government level filtering
        const govLevel = (req.query.governmentLevel || '').trim();
        if (govLevel && govLevel.toLowerCase() !== 'all') {
            query.governmentLevel = new RegExp(`^${escapeRegex(govLevel)}$`, 'i');
        }

        // 5. State filtering (Never assumes empty [] equals 'All India')
        const state = (req.query.state || '').trim();
        const includeNational = req.query.includeNational === 'true';
        if (state && state.toLowerCase() !== 'all') {
            const escapedState = escapeRegex(state);
            if (includeNational) {
                andConditions.push({
                    $or: [
                        { applicableStates: new RegExp(`^${escapedState}$`, 'i') },
                        { applicableStates: 'All India' }
                    ]
                });
            } else {
                query.applicableStates = new RegExp(`^${escapedState}$`, 'i');
            }
        }

        // 6. Lifecycle & verification filters
        const status = (req.query.schemeStatus || req.query.status || '').trim();
        if (status && status.toLowerCase() !== 'all') {
            query.schemeStatus = new RegExp(`^${escapeRegex(status)}$`, 'i');
        }

        const appStatus = (req.query.applicationStatus || '').trim();
        if (appStatus && appStatus.toLowerCase() !== 'all') {
            query.applicationStatus = new RegExp(`^${escapeRegex(appStatus)}$`, 'i');
        }

        const verificationStatus = (req.query.verificationStatus || '').trim();
        if (verificationStatus && verificationStatus.toLowerCase() !== 'all') {
            query.verificationStatus = new RegExp(`^${escapeRegex(verificationStatus)}$`, 'i');
        }

        const eligVerStatus = (req.query.eligibilityVerificationStatus || '').trim();
        if (eligVerStatus && eligVerStatus.toLowerCase() !== 'all') {
            query.eligibilityVerificationStatus = new RegExp(`^${escapeRegex(eligVerStatus)}$`, 'i');
        }

        if (req.query.hasVerifiedEligibility === 'true') {
            query['dataCompleteness.hasVerifiedEligibility'] = true;
        } else if (req.query.hasVerifiedEligibility === 'false') {
            query['dataCompleteness.hasVerifiedEligibility'] = false;
        }

        if (req.query.hasTraceableOfficialSource === 'true') {
            query['dataCompleteness.hasTraceableOfficialSource'] = true;
        } else if (req.query.hasTraceableOfficialSource === 'false') {
            query['dataCompleteness.hasTraceableOfficialSource'] = false;
        }

        if (andConditions.length === 1) {
            query.$or = andConditions[0].$or;
        } else if (andConditions.length > 1) {
            query.$and = andConditions;
        }

        // 7. Sorting options
        let sortOption = { schemeId: 1 };
        const sortParam = (req.query.sort || '').toLowerCase();
        if (sortParam === 'name_asc') sortOption = { schemeName: 1 };
        else if (sortParam === 'name_desc') sortOption = { schemeName: -1 };
        else if (sortParam === 'newest') sortOption = { createdAt: -1 };
        else if (sortParam === 'id_desc') sortOption = { schemeId: -1 };

        // 8. Execute count and find queries in parallel
        const [total, schemes] = await Promise.all([
            Scheme.countDocuments(query),
            Scheme.find(query)
                .sort(sortOption)
                .skip(skip)
                .limit(limit)
                .lean({ virtuals: true })
        ]);

        const totalPages = total === 0 ? 1 : Math.ceil(total / limit);
        const formattedSchemes = schemes.map(formatSchemeResponse);

        res.status(200).json({
            status: 'success',
            total,
            page,
            limit,
            totalPages,
            data: formattedSchemes
        });
    } catch (error) {
        console.error('[SchemeController] Error in getAllSchemes:', error);
        res.status(500).json({
            status: 'error',
            code: 'SCHEME_FETCH_FAILED',
            message: 'Failed to retrieve government schemes from database.'
        });
    }
};

/**
 * GET /api/schemes/:id
 * Retrieves a single government scheme by its unique `schemeId` (e.g. "SCH001")
 * or MongoDB `_id`.
 */
exports.getSchemeById = async (req, res) => {
    try {
        const idParam = (req.params.id || '').trim();

        if (!idParam) {
            return res.status(400).json({
                status: 'error',
                code: 'INVALID_SCHEME_ID',
                message: 'A valid scheme identifier is required.'
            });
        }

        let scheme = await Scheme.findOne({ schemeId: idParam.toUpperCase() }).lean({ virtuals: true });

        if (!scheme && mongoose.Types.ObjectId.isValid(idParam)) {
            scheme = await Scheme.findById(idParam).lean({ virtuals: true });
        }

        if (!scheme) {
            return res.status(404).json({
                status: 'error',
                code: 'SCHEME_NOT_FOUND',
                message: `Government scheme with identifier '${idParam}' was not found in the database.`
            });
        }

        res.status(200).json({
            status: 'success',
            data: formatSchemeResponse(scheme)
        });
    } catch (error) {
        console.error(`[SchemeController] Error in getSchemeById (${req.params.id}):`, error);
        res.status(500).json({
            status: 'error',
            code: 'SCHEME_LOOKUP_FAILED',
            message: 'Failed to retrieve scheme details due to an internal server error.'
        });
    }
};

exports.formatSchemeResponse = formatSchemeResponse;
