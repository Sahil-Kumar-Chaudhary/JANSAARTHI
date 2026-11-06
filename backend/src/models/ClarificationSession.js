const mongoose = require('mongoose');

const CLARIFICATION_STATUS = Object.freeze({
    ACTIVE: 'active',
    COMPLETED: 'completed',
    NOT_NEEDED: 'not_needed',
    EXPIRED: 'expired'
});

const clarificationAnswerSchema = new mongoose.Schema({
    questionId: { type: String, required: true, trim: true },
    field: { type: String, required: true, trim: true },
    selectedOptionId: { type: String, default: null },
    selectedValue: { type: String, default: null },
    freeText: { type: String, default: null },
    resolvedValue: { type: mongoose.Schema.Types.Mixed, default: null },
    displayLabel: { type: String, default: null },
    skipped: { type: Boolean, default: false },
    answeredAt: { type: Date, default: Date.now }
}, { _id: false });

/**
 * Temporary clarification session storing question-answer flow state for a single user
 * without mutating the permanent MongoDB User profile. Automatically expires via TTL.
 */
const clarificationSessionSchema = new mongoose.Schema({
    sessionId: {
        type: String,
        required: true,
        unique: true,
        index: true,
        trim: true
    },
    userId: {
        type: mongoose.Schema.Types.ObjectId,
        ref: 'User',
        required: true,
        index: true
    },
    originalRequirement: {
        type: String,
        default: null,
        maxlength: 1000
    },
    initialContext: {
        type: mongoose.Schema.Types.Mixed,
        default: {}
    },
    interpretedPurpose: {
        type: String,
        default: null
    },
    detectedIntents: {
        type: [String],
        default: []
    },
    askedQuestions: {
        type: [String],
        default: []
    },
    answers: {
        type: [clarificationAnswerSchema],
        default: []
    },
    temporaryOverrides: {
        type: mongoose.Schema.Types.Mixed,
        default: {}
    },
    status: {
        type: String,
        enum: Object.values(CLARIFICATION_STATUS),
        default: CLARIFICATION_STATUS.ACTIVE
    },
    expiresAt: {
        type: Date,
        required: true
    }
}, {
    timestamps: true,
    collection: 'clarification_sessions'
});

clarificationSessionSchema.index({ expiresAt: 1 }, { expireAfterSeconds: 0 });
clarificationSessionSchema.index({ userId: 1, createdAt: -1 });

const ClarificationSession = mongoose.model('ClarificationSession', clarificationSessionSchema);

module.exports = ClarificationSession;
module.exports.CLARIFICATION_STATUS = CLARIFICATION_STATUS;
