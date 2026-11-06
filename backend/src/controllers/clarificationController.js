const ClarificationSession = require('../models/ClarificationSession');
const { CLARIFICATION_STATUS } = require('../models/ClarificationSession');
const { extractValidatedRequest } = require('./recommendationController');
const {
    startClarificationSession,
    submitClarificationAnswer,
    completeClarificationSession,
    getClarificationSessionSnapshot
} = require('../services/clarification');

const VALID_SESSION_ID_RE = /^[a-zA-Z0-9_-]{8,64}$/;

/**
 * Loads an active or completed ClarificationSession while enforcing strict JWT ownership
 * and synchronous expiration checks (returns 400 / 403 / 404 / 410 cleanly).
 */
async function loadOwnedSession({ req, res, sessionIdRaw, allowCompleted = false }) {
    const sessionId = typeof sessionIdRaw === 'string' ? sessionIdRaw.trim() : '';
    if (!VALID_SESSION_ID_RE.test(sessionId)) {
        res.status(400).json({
            status: 'error',
            code: 'INVALID_SESSION_ID',
            message: 'Invalid clarification session identifier.'
        });
        return null;
    }

    const sessionDoc = await ClarificationSession.findOne({ sessionId });
    if (!sessionDoc) {
        res.status(404).json({
            status: 'error',
            code: 'CLARIFICATION_SESSION_NOT_FOUND',
            message: 'Clarification session was not found.'
        });
        return null;
    }

    if (String(sessionDoc.userId) !== String(req.userId)) {
        res.status(403).json({
            status: 'error',
            code: 'CLARIFICATION_SESSION_FORBIDDEN',
            message: 'You do not have permission to access this clarification session.'
        });
        return null;
    }

    const isExpiredByTime = sessionDoc.expiresAt && sessionDoc.expiresAt.getTime() <= Date.now();
    if (sessionDoc.status === CLARIFICATION_STATUS.EXPIRED || isExpiredByTime) {
        if (sessionDoc.status !== CLARIFICATION_STATUS.EXPIRED) {
            sessionDoc.status = CLARIFICATION_STATUS.EXPIRED;
            await sessionDoc.save();
        }
        res.status(410).json({
            status: 'error',
            code: 'CLARIFICATION_SESSION_EXPIRED',
            message: 'This clarification session has expired. Please start a new clarification session.'
        });
        return null;
    }

    if (!allowCompleted && sessionDoc.status === CLARIFICATION_STATUS.COMPLETED) {
        res.status(409).json({
            status: 'error',
            code: 'CLARIFICATION_SESSION_ALREADY_COMPLETED',
            message: 'Clarification session has already been completed.'
        });
        return null;
    }

    return sessionDoc;
}

/**
 * POST /api/recommendations/clarify/start
 */
exports.startClarification = async (req, res) => {
    try {
        if (!req.userId) {
            return res.status(401).json({
                status: 'error',
                code: 'UNAUTHORIZED',
                message: 'Authentication required to start requirement clarification.'
            });
        }

        const validation = extractValidatedRequest(req);
        if (validation.error) {
            return res.status(400).json({
                status: 'error',
                code: 'INVALID_CLARIFICATION_INPUT',
                message: validation.error
            });
        }

        const requirement = validation.requestInput.requirement || validation.requestInput.purpose || null;
        const result = await startClarificationSession({
            userId: req.userId,
            requirement,
            initialContext: validation.requestInput
        });

        if (result.notFound) {
            return res.status(404).json({
                status: 'error',
                code: 'USER_NOT_FOUND',
                message: 'Authenticated user profile was not found.'
            });
        }

        return res.status(200).json(result.payload);
    } catch (error) {
        console.error('[ClarificationController] Error starting clarification:', error);
        return res.status(500).json({
            status: 'error',
            code: 'CLARIFICATION_START_FAILED',
            message: 'Failed to start clarification session.'
        });
    }
};

/**
 * POST /api/recommendations/clarify/answer
 */
exports.answerClarification = async (req, res) => {
    try {
        if (!req.userId) {
            return res.status(401).json({
                status: 'error',
                code: 'UNAUTHORIZED',
                message: 'Authentication required to submit clarification answer.'
            });
        }

        if (!req.body || typeof req.body !== 'object' || Array.isArray(req.body)) {
            return res.status(400).json({
                status: 'error',
                code: 'INVALID_CLARIFICATION_ANSWER',
                message: 'Request body must be a JSON object.'
            });
        }

        const sessionDoc = await loadOwnedSession({
            req,
            res,
            sessionIdRaw: req.body.sessionId,
            allowCompleted: true // allow Answer Editing ("Edit Answers" flow) cleanly before re-completing
        });
        if (!sessionDoc) return;

        const result = await submitClarificationAnswer({
            sessionDoc,
            payload: req.body
        });

        if (result.validationError) {
            return res.status(400).json({
                status: 'error',
                code: 'INVALID_CLARIFICATION_ANSWER',
                message: result.validationError
            });
        }

        if (result.notFound) {
            return res.status(404).json({
                status: 'error',
                code: 'USER_NOT_FOUND',
                message: 'Authenticated user profile was not found.'
            });
        }

        return res.status(200).json(result.payload);
    } catch (error) {
        console.error('[ClarificationController] Error saving clarification answer:', error);
        return res.status(500).json({
            status: 'error',
            code: 'CLARIFICATION_ANSWER_FAILED',
            message: 'Failed to submit clarification answer.'
        });
    }
};

/**
 * POST /api/recommendations/clarify/complete
 */
exports.completeClarification = async (req, res) => {
    try {
        if (!req.userId) {
            return res.status(401).json({
                status: 'error',
                code: 'UNAUTHORIZED',
                message: 'Authentication required to complete clarification.'
            });
        }

        if (!req.body || typeof req.body !== 'object' || Array.isArray(req.body)) {
            return res.status(400).json({
                status: 'error',
                code: 'INVALID_CLARIFICATION_INPUT',
                message: 'Request body must be a JSON object.'
            });
        }

        const sessionDoc = await loadOwnedSession({
            req,
            res,
            sessionIdRaw: req.body.sessionId,
            allowCompleted: true
        });
        if (!sessionDoc) return;

        const rawLimit = parseInt(req.body.limit, 10);
        const limit = !Number.isNaN(rawLimit) && rawLimit >= 1 ? Math.min(25, rawLimit) : 25;
        const useRag = req.body.useRag === false || req.body.useRag === 'false' ? false : true;

        const result = await completeClarificationSession({
            sessionDoc,
            options: { limit, useRag }
        });

        if (result.notFound) {
            return res.status(404).json({
                status: 'error',
                code: 'USER_NOT_FOUND',
                message: 'Authenticated user profile was not found.'
            });
        }

        return res.status(200).json(result.payload);
    } catch (error) {
        console.error('[ClarificationController] Error completing clarification:', error);
        return res.status(500).json({
            status: 'error',
            code: 'CLARIFICATION_COMPLETE_FAILED',
            message: 'Failed to generate clarified scheme recommendations.'
        });
    }
};

/**
 * GET /api/recommendations/clarify/:sessionId
 */
exports.getClarificationSession = async (req, res) => {
    try {
        if (!req.userId) {
            return res.status(401).json({
                status: 'error',
                code: 'UNAUTHORIZED',
                message: 'Authentication required to inspect clarification session.'
            });
        }

        const sessionDoc = await loadOwnedSession({
            req,
            res,
            sessionIdRaw: req.params.sessionId,
            allowCompleted: true
        });
        if (!sessionDoc) return;

        const result = await getClarificationSessionSnapshot({ sessionDoc });
        if (result.notFound) {
            return res.status(404).json({
                status: 'error',
                code: 'USER_NOT_FOUND',
                message: 'Authenticated user profile was not found.'
            });
        }

        return res.status(200).json(result.payload);
    } catch (error) {
        console.error('[ClarificationController] Error loading clarification session:', error);
        return res.status(500).json({
            status: 'error',
            code: 'CLARIFICATION_GET_FAILED',
            message: 'Failed to retrieve clarification session.'
        });
    }
};
