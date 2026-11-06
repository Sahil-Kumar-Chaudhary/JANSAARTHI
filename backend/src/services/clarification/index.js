const crypto = require('crypto');
const ClarificationSession = require('../../models/ClarificationSession');
const { CLARIFICATION_STATUS } = require('../../models/ClarificationSession');
const { generateRecommendations } = require('../recommendation');
const { buildQuestionPayload, QUESTION_IDS } = require('./questionCatalog');
const {
    MAX_QUESTIONS_PER_SESSION,
    SESSION_TTL_MS,
    buildEffectiveOverrides,
    resolveAnswerSubmission,
    buildProfileSaveSuggestions,
    evaluateClarificationState
} = require('./clarificationEngine');

function generateSessionId() {
    return `cs_${crypto.randomBytes(12).toString('hex')}`;
}

function formatClarificationAnswers(answers = []) {
    return answers.map(ans => ({
        questionId: ans.questionId,
        field: ans.field,
        selectedOptionId: ans.selectedOptionId || null,
        selectedValue: ans.selectedValue || null,
        freeText: ans.freeText || null,
        resolvedValue: ans.resolvedValue !== undefined ? ans.resolvedValue : null,
        displayLabel: ans.displayLabel || (ans.skipped ? 'Skipped' : null),
        skipped: Boolean(ans.skipped),
        answeredAt: ans.answeredAt ? new Date(ans.answeredAt).toISOString() : null
    }));
}

function formatSessionResponse({
    sessionDoc,
    currentQuestion,
    evaluation,
    profileSaveCandidates = []
}) {
    const isComplete = !currentQuestion || sessionDoc.status === CLARIFICATION_STATUS.COMPLETED;
    return {
        status: 'success',
        sessionId: sessionDoc.sessionId,
        sessionStatus: sessionDoc.status,
        clarificationNeeded: Boolean(currentQuestion),
        readyForRecommendations: isComplete,
        canCompleteEarly: Boolean(
            evaluation?.interpretation?.hasMeaningfulIntent ||
            sessionDoc.originalRequirement
        ),
        stepNumber: (sessionDoc.answers?.length || 0) + (currentQuestion ? 1 : 0),
        maxQuestionsCap: MAX_QUESTIONS_PER_SESSION,
        expiresAt: sessionDoc.expiresAt ? sessionDoc.expiresAt.toISOString() : null,
        originalRequirement: sessionDoc.originalRequirement || null,
        interpretedRequirement: evaluation
            ? {
                effectiveQuery: evaluation.interpretation.effectiveQuery,
                source: evaluation.interpretation.requirementSource,
                detectedIntents: evaluation.interpretation.detectedIntents,
                targetCategories: evaluation.interpretation.targetCategories
            }
            : null,
        profileSummary: evaluation ? evaluation.profileSummary : null,
        currentQuestion: currentQuestion || null,
        answers: formatClarificationAnswers(sessionDoc.answers),
        temporaryOverrides: sessionDoc.temporaryOverrides || {},
        profileSaveCandidates
    };
}

/**
 * Starts a temporary clarification session for an authenticated user without mutating User DB profile.
 */
async function startClarificationSession({ userId, requirement = null, initialContext = {} }) {
    const cleanReq = typeof requirement === 'string' && requirement.trim() ? requirement.trim() : null;
    const evaluation = await evaluateClarificationState({
        userId,
        originalRequirement: cleanReq,
        initialContext,
        askedQuestions: [],
        answers: []
    });

    if (evaluation.notFound) {
        return { notFound: true };
    }

    const nextQuestion = evaluation.nextQuestion;
    const askedQuestions = nextQuestion ? [nextQuestion.questionId] : [];
    const status = nextQuestion ? CLARIFICATION_STATUS.ACTIVE : CLARIFICATION_STATUS.NOT_NEEDED;

    const sessionDoc = await ClarificationSession.create({
        sessionId: generateSessionId(),
        userId,
        originalRequirement: cleanReq,
        initialContext: initialContext || {},
        interpretedPurpose: evaluation.interpretation.effectiveQuery || null,
        detectedIntents: evaluation.interpretation.detectedIntents || [],
        askedQuestions,
        answers: [],
        temporaryOverrides: evaluation.temporaryOverrides || {},
        status,
        expiresAt: new Date(Date.now() + SESSION_TTL_MS)
    });

    return {
        notFound: false,
        payload: formatSessionResponse({
            sessionDoc,
            currentQuestion: nextQuestion,
            evaluation,
            profileSaveCandidates: []
        })
    };
}

/**
 * Validates and applies an answer (or edits a previous answer cleanly by rewinding downstream steps),
 * prevents duplicate questions, and returns the next deterministic question or completion flag.
 */
async function submitClarificationAnswer({ sessionDoc, payload = {} }) {
    const questionId = typeof payload.questionId === 'string' ? payload.questionId.trim() : '';
    if (!Object.values(QUESTION_IDS).includes(questionId)) {
        return { validationError: `Invalid or unsupported questionId '${questionId}'.` };
    }

    // Reconstruct the exact question payload to validate option / free-text input
    const questionPayload = buildQuestionPayload(questionId);
    const resolution = resolveAnswerSubmission(questionPayload, payload);
    if (resolution.error) {
        return { validationError: resolution.error };
    }

    // Support clean answer editing when user navigated back to an earlier questionId:
    // keep answers strictly before that questionId and recompute subsequent flow from fresh overrides.
    const existingIdx = (sessionDoc.answers || []).findIndex(a => a.questionId === questionId);
    let baseAnswers = existingIdx >= 0
        ? sessionDoc.answers.slice(0, existingIdx)
        : [...(sessionDoc.answers || [])];

    // Prevent asking/submitting duplicate answers without explicit edit
    if (existingIdx >= 0 && payload.allowEdit === false) {
        return { validationError: `Question '${questionId}' was already answered in this session.` };
    }

    const updatedAnswers = [...baseAnswers, resolution.answerRecord];
    // Rebuild askedQuestions strictly from answered questions + next newly selected question (prevents duplicates!)
    const priorAskedIds = updatedAnswers.map(a => a.questionId);

    const evaluation = await evaluateClarificationState({
        userId: sessionDoc.userId,
        originalRequirement: sessionDoc.originalRequirement,
        initialContext: sessionDoc.initialContext,
        askedQuestions: priorAskedIds,
        answers: updatedAnswers
    });

    if (evaluation.notFound) {
        return { notFound: true };
    }

    const nextQuestion = evaluation.nextQuestion;
    const nextAskedQuestions = nextQuestion && !priorAskedIds.includes(nextQuestion.questionId)
        ? [...priorAskedIds, nextQuestion.questionId]
        : priorAskedIds;

    sessionDoc.answers = updatedAnswers;
    sessionDoc.askedQuestions = nextAskedQuestions;
    sessionDoc.temporaryOverrides = evaluation.temporaryOverrides;
    sessionDoc.interpretedPurpose = evaluation.interpretation.effectiveQuery || null;
    sessionDoc.detectedIntents = evaluation.interpretation.detectedIntents || [];
    sessionDoc.status = nextQuestion ? CLARIFICATION_STATUS.ACTIVE : CLARIFICATION_STATUS.ACTIVE;
    sessionDoc.expiresAt = new Date(Date.now() + SESSION_TTL_MS);
    await sessionDoc.save();

    const profileSaveCandidates = await buildProfileSaveSuggestions(sessionDoc.userId, updatedAnswers);

    return {
        notFound: false,
        payload: formatSessionResponse({
            sessionDoc,
            currentQuestion: nextQuestion,
            evaluation,
            profileSaveCandidates
        })
    };
}

/**
 * Completes the clarification session and runs the authoritative recommendation engine
 * with the session's temporary context overrides (without modifying User DB profile).
 */
async function completeClarificationSession({ sessionDoc, options = {} }) {
    const temporaryOverrides = buildEffectiveOverrides(
        sessionDoc.originalRequirement,
        sessionDoc.initialContext,
        sessionDoc.answers || []
    );

    const recResponse = await generateRecommendations({
        userId: sessionDoc.userId,
        requestInput: temporaryOverrides,
        options: {
            limit: options.limit || 25,
            useRag: options.useRag !== false
        }
    });

    if (recResponse.notFound) {
        return { notFound: true };
    }

    sessionDoc.status = CLARIFICATION_STATUS.COMPLETED;
    sessionDoc.temporaryOverrides = temporaryOverrides;
    await sessionDoc.save();

    const profileSaveCandidates = await buildProfileSaveSuggestions(
        sessionDoc.userId,
        sessionDoc.answers || []
    );

    return {
        notFound: false,
        payload: {
            ...recResponse,
            clarificationSession: {
                sessionId: sessionDoc.sessionId,
                originalRequirement: sessionDoc.originalRequirement || null,
                answers: formatClarificationAnswers(sessionDoc.answers),
                profileSaveCandidates
            }
        }
    };
}

async function getClarificationSessionSnapshot({ sessionDoc }) {
    const answers = sessionDoc.answers || [];
    const askedIds = Array.from(new Set([
        ...answers.map(a => a.questionId),
        ...(sessionDoc.askedQuestions || [])
    ]));

    const evaluation = await evaluateClarificationState({
        userId: sessionDoc.userId,
        originalRequirement: sessionDoc.originalRequirement,
        initialContext: sessionDoc.initialContext,
        askedQuestions: askedIds,
        answers
    });

    if (evaluation.notFound) {
        return { notFound: true };
    }

    // Reconstruct active unanswered question if any was issued cleanly
    const answeredIds = new Set(answers.map(a => a.questionId));
    const pendingAskedId = (sessionDoc.askedQuestions || []).find(id => !answeredIds.has(id));
    const currentQuestion = sessionDoc.status === CLARIFICATION_STATUS.COMPLETED
        ? null
        : (pendingAskedId ? buildQuestionPayload(pendingAskedId) : evaluation.nextQuestion);

    const profileSaveCandidates = await buildProfileSaveSuggestions(sessionDoc.userId, answers);

    return {
        notFound: false,
        payload: formatSessionResponse({
            sessionDoc,
            currentQuestion,
            evaluation,
            profileSaveCandidates
        })
    };
}

module.exports = {
    startClarificationSession,
    submitClarificationAnswer,
    completeClarificationSession,
    getClarificationSessionSnapshot
};
