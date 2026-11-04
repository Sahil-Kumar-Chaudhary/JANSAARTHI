const mongoose = require('mongoose');

/**
 * Dedicated SavedScheme model linking an authenticated user (`req.userId`)
 * to canonical government scheme identifiers (e.g. "SCH001") without duplicating
 * full Scheme documents or expanding the User collection.
 */
const savedSchemeSchema = new mongoose.Schema({
    userId: {
        type: mongoose.Schema.Types.ObjectId,
        ref: 'User',
        required: [true, 'userId is required'],
        index: true
    },
    schemeId: {
        type: String,
        required: [true, 'schemeId is required'],
        trim: true,
        uppercase: true,
        match: [/^[A-Z0-9_-]{3,32}$/, 'Invalid canonical schemeId format']
    },
    savedAt: {
        type: Date,
        default: Date.now,
        required: true
    }
}, {
    timestamps: false,
    collection: 'saved_schemes'
});

// Prevent duplicate saves per user while letting multiple users save the same scheme independently
savedSchemeSchema.index({ userId: 1, schemeId: 1 }, { unique: true });
savedSchemeSchema.index({ userId: 1, savedAt: -1 });

const SavedScheme = mongoose.model('SavedScheme', savedSchemeSchema);

module.exports = SavedScheme;
