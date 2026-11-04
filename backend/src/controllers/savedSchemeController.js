const mongoose = require('mongoose');
const SavedScheme = require('../models/SavedScheme');
const Scheme = require('../models/Scheme');
const { formatSchemeResponse } = require('./schemeController');

const CANONICAL_SCHEME_ID_RE = /^[A-Z0-9_-]{3,32}$/;

function parseCanonicalSchemeId(raw) {
    if (typeof raw !== 'string') return null;
    const cleaned = raw.trim().toUpperCase();
    if (!cleaned || !CANONICAL_SCHEME_ID_RE.test(cleaned)) {
        return null;
    }
    return cleaned;
}

function getAuthenticatedUserObjectId(req) {
    if (!req.userId || !mongoose.Types.ObjectId.isValid(String(req.userId))) {
        return null;
    }
    return new mongoose.Types.ObjectId(String(req.userId));
}

function formatSavedEntry(savedDoc, schemeMap) {
    const scheme = schemeMap.get(savedDoc.schemeId) || null;
    if (!scheme) {
        return {
            schemeId: savedDoc.schemeId,
            savedAt: savedDoc.savedAt,
            isAvailable: false,
            unavailableReason: 'This saved scheme is no longer available in the current catalogue.',
            scheme: null
        };
    }
    return {
        schemeId: savedDoc.schemeId,
        savedAt: savedDoc.savedAt,
        isAvailable: true,
        unavailableReason: null,
        scheme: formatSchemeResponse(scheme)
    };
}

/**
 * GET /api/saved-schemes
 * Lists the authenticated user's saved scheme references joined against live Scheme records.
 * Supports pagination (`page`, `limit`). Handles deleted/missing schemes gracefully.
 */
exports.getSavedSchemes = async (req, res) => {
    try {
        const userObjectId = getAuthenticatedUserObjectId(req);
        if (!userObjectId) {
            return res.status(401).json({
                status: 'error',
                code: 'UNAUTHORIZED',
                message: 'Valid authentication required to view saved schemes.'
            });
        }

        let page = parseInt(req.query.page, 10);
        let limit = parseInt(req.query.limit, 10);
        if (Number.isNaN(page) || page < 1) page = 1;
        if (Number.isNaN(limit) || limit < 1) limit = 50;
        if (limit > 100) limit = 100;
        const skip = (page - 1) * limit;

        const [total, savedDocs] = await Promise.all([
            SavedScheme.countDocuments({ userId: userObjectId }),
            SavedScheme.find({ userId: userObjectId })
                .sort({ savedAt: -1, schemeId: 1 })
                .skip(skip)
                .limit(limit)
                .lean()
        ]);

        const schemeIds = savedDocs.map(doc => doc.schemeId);
        const liveSchemes = schemeIds.length > 0
            ? await Scheme.find({ schemeId: { $in: schemeIds } }).lean({ virtuals: true })
            : [];
        const schemeMap = new Map(liveSchemes.map(s => [s.schemeId, s]));

        const data = savedDocs.map(doc => formatSavedEntry(doc, schemeMap));
        const totalPages = Math.max(1, Math.ceil(total / limit));

        return res.status(200).json({
            status: 'success',
            total,
            page,
            limit,
            totalPages,
            data
        });
    } catch (error) {
        console.error('[SavedSchemeController] Error in getSavedSchemes:', error);
        return res.status(500).json({
            status: 'error',
            code: 'SAVED_SCHEMES_FETCH_FAILED',
            message: 'Failed to retrieve saved schemes from database.'
        });
    }
};

/**
 * POST /api/saved-schemes
 * Saves a valid canonical schemeId exclusively for the authenticated user (`req.userId`).
 * Prevents duplicate saves per user with HTTP 409 Conflict.
 */
exports.saveScheme = async (req, res) => {
    try {
        const userObjectId = getAuthenticatedUserObjectId(req);
        if (!userObjectId) {
            return res.status(401).json({
                status: 'error',
                code: 'UNAUTHORIZED',
                message: 'Valid authentication required to save schemes.'
            });
        }

        if (!req.body || typeof req.body !== 'object' || Array.isArray(req.body)) {
            return res.status(400).json({
                status: 'error',
                code: 'INVALID_SCHEME_ID',
                message: 'Request body must be a JSON object containing a valid schemeId.'
            });
        }

        const canonicalSchemeId = parseCanonicalSchemeId(req.body.schemeId);
        if (!canonicalSchemeId) {
            return res.status(400).json({
                status: 'error',
                code: 'INVALID_SCHEME_ID',
                message: 'A valid canonical schemeId (e.g. SCH001) is required.'
            });
        }

        const scheme = await Scheme.findOne({ schemeId: canonicalSchemeId }).lean({ virtuals: true });
        if (!scheme) {
            return res.status(404).json({
                status: 'error',
                code: 'SCHEME_NOT_FOUND',
                message: `Government scheme '${canonicalSchemeId}' was not found in the database.`
            });
        }

        const existing = await SavedScheme.findOne({
            userId: userObjectId,
            schemeId: canonicalSchemeId
        }).lean();

        if (existing) {
            return res.status(409).json({
                status: 'error',
                code: 'ALREADY_SAVED',
                message: `Scheme '${canonicalSchemeId}' is already saved.`,
                data: formatSavedEntry(existing, new Map([[canonicalSchemeId, scheme]]))
            });
        }

        const created = await SavedScheme.create({
            userId: userObjectId,
            schemeId: canonicalSchemeId,
            savedAt: new Date()
        });

        return res.status(201).json({
            status: 'success',
            message: 'Scheme saved successfully.',
            data: formatSavedEntry(created.toObject(), new Map([[canonicalSchemeId, scheme]]))
        });
    } catch (error) {
        if (error && error.code === 11000) {
            return res.status(409).json({
                status: 'error',
                code: 'ALREADY_SAVED',
                message: 'This scheme is already saved.'
            });
        }
        console.error('[SavedSchemeController] Error in saveScheme:', error);
        return res.status(500).json({
            status: 'error',
            code: 'SAVE_SCHEME_FAILED',
            message: 'Failed to save scheme due to an internal server error.'
        });
    }
};

/**
 * DELETE /api/saved-schemes/:schemeId
 * Removes a saved scheme exclusively for the authenticated user (`req.userId`).
 */
exports.removeSavedScheme = async (req, res) => {
    try {
        const userObjectId = getAuthenticatedUserObjectId(req);
        if (!userObjectId) {
            return res.status(401).json({
                status: 'error',
                code: 'UNAUTHORIZED',
                message: 'Valid authentication required to remove saved schemes.'
            });
        }

        const canonicalSchemeId = parseCanonicalSchemeId(req.params.schemeId);
        if (!canonicalSchemeId) {
            return res.status(400).json({
                status: 'error',
                code: 'INVALID_SCHEME_ID',
                message: 'A valid canonical schemeId parameter (e.g. SCH001) is required.'
            });
        }

        const deleted = await SavedScheme.findOneAndDelete({
            userId: userObjectId,
            schemeId: canonicalSchemeId
        }).lean();

        if (!deleted) {
            return res.status(404).json({
                status: 'error',
                code: 'SAVED_SCHEME_NOT_FOUND',
                message: `Saved scheme '${canonicalSchemeId}' was not found for this user.`
            });
        }

        return res.status(200).json({
            status: 'success',
            message: 'Saved scheme removed successfully.',
            data: {
                schemeId: canonicalSchemeId
            }
        });
    } catch (error) {
        console.error('[SavedSchemeController] Error in removeSavedScheme:', error);
        return res.status(500).json({
            status: 'error',
            code: 'REMOVE_SAVED_SCHEME_FAILED',
            message: 'Failed to remove saved scheme due to an internal server error.'
        });
    }
};
