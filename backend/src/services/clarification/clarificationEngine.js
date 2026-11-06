const User = require('../../models/User');
const { loadAuthenticatedUserProfile, buildSafeProfileSummary } = require('../recommendation/profileLoader');
const { interpretRequirement, matchesPhrase } = require('../recommendation/requirementInterpreter');
const { classifyUserOccupation } = require('../recommendation/occupationMatcher');
const {
    QUESTION_IDS,
    SPECIAL_VALUES,
    buildQuestionPayload
} = require('./questionCatalog');

const MAX_QUESTIONS_PER_SESSION = 4;
const SESSION_TTL_MS = 30 * 60 * 1000; // 30 minutes expiration for abandoned clarification sessions

const GENERIC_INTENT_PHRASES = [
    'help', 'assistance', 'support', 'money', 'fund', 'funds', 'loan', 'scheme', 'schemes',
    'financial help', 'financial assistance', 'need help', 'need loan', 'government scheme', 'yojana'
];

function cleanStr(v) {
    if (typeof v !== 'string') return null;
    const trimmed = v.trim();
    return trimmed.length > 0 ? trimmed : null;
}

function isUnknownOrUncertainValue(val) {
    if (val === null || val === undefined) return true;
    const str = String(val).trim();
    if (!str) return true;
    return /^(unknown|not sure|none|na|n\/a|-|__not_sure__|__other__)$/i.test(str);
}

/**
 * Merges original requirement with any clarified sub-purpose without discarding original context.
 */
function buildEffectiveOverrides(originalRequirement, baseOverrides = {}, answers = []) {
    const merged = { ...(baseOverrides || {}) };
    const cleanOrigReq = cleanStr(originalRequirement);
    if (cleanOrigReq) {
        merged.requirement = cleanOrigReq;
    }

    let clarifiedPurpose = null;
    for (const ans of answers) {
        if (!ans || ans.skipped || ans.resolvedValue === null || ans.resolvedValue === undefined) {
            continue;
        }
        if (ans.field === 'purpose') {
            clarifiedPurpose = cleanStr(String(ans.resolvedValue));
            if (clarifiedPurpose) {
                merged.purpose = clarifiedPurpose;
            }
        } else if (ans.field === 'annualFamilyIncome') {
            const num = Number(ans.resolvedValue);
            if (Number.isFinite(num) && num >= 0) {
                merged.annualFamilyIncome = num;
            }
        } else if (typeof ans.resolvedValue === 'string' && ans.resolvedValue.trim()) {
            merged[ans.field] = ans.resolvedValue.trim();
        }
    }

    if (clarifiedPurpose && cleanOrigReq) {
        if (!cleanOrigReq.toLowerCase().includes(clarifiedPurpose.toLowerCase())) {
            merged.requirement = `${cleanOrigReq} - ${clarifiedPurpose}`;
        }
    } else if (clarifiedPurpose && !cleanOrigReq) {
        merged.requirement = clarifiedPurpose;
    }

    return merged;
}

function detectShopOrBusinessContext(interpretation, effectiveProfile, effectiveTextLower) {
    const intents = new Set(interpretation.detectedIntents || []);
    if (intents.has('business_expansion')) return true;
    if (effectiveProfile.businessType) return true;
    if (effectiveTextLower && /\b(shop|kirana|store|business|vendor|hawker|enterprise|msme|factory|manufacturing|tailor|artisan)\b/i.test(effectiveTextLower)) {
        return true;
    }
    const occClass = classifyUserOccupation(effectiveProfile);
    return Boolean(occClass.isGeneralEnterprise || occClass.isAmbiguous);
}

function needsPurposeClarification(interpretation, effectiveProfile, answers) {
    // Already answered or skipped purpose in this session
    if (answers.some(a => a.questionId === QUESTION_IDS.PURPOSE)) return false;

    const rawText = cleanStr(interpretation.explicitQuery || effectiveProfile.purpose);
    const hasIntents = (interpretation.detectedIntents || []).length > 0;

    if (!rawText || !hasIntents) {
        return true;
    }

    const lower = rawText.toLowerCase();
    // Specific sub-purpose cues mean user already clarified exact need
    const alreadySpecificSubPurpose = /\b(working capital|equipment|machinery|starting a new business|start business|new business|scholarship|postgraduate|post-matric|pre-matric|crop insurance|irrigation|solar pump|housing loan|home loan|maternity|ayushman|medicines|pension|life insurance)\b/i.test(lower);
    if (alreadySpecificSubPurpose) {
        return false;
    }

    // Ambiguous / generic business funding wording ("expand my shop", "financial assistance for business")
    if ((interpretation.detectedIntents || []).includes('business_expansion') &&
        /\b(financial assistance|assistance|help|support|loan|funds|money|expand|shop)\b/i.test(lower)) {
        return true;
    }

    const tokens = interpretation.tokens || [];
    if (tokens.length <= 2 && GENERIC_INTENT_PHRASES.some(p => matchesPhrase(lower, p))) {
        return true;
    }

    return false;
}

/**
 * Determines the next single highest-value deterministic clarification question
 * using existing profileLoader, requirementInterpreter, and occupationMatcher logic.
 * Returns `null` when enough clarity exists or further answers won't materially help.
 */
function selectNextClarificationQuestion({ userProfile, interpretation, askedQuestions = [], answers = [] }) {
    const askedSet = new Set(askedQuestions);
    const answeredCount = answers.length;

    if (askedSet.size >= MAX_QUESTIONS_PER_SESSION || answeredCount >= MAX_QUESTIONS_PER_SESSION) {
        return null;
    }

    const occClassification = classifyUserOccupation(userProfile);
    const effectiveLower = [
        interpretation.effectiveQuery,
        userProfile.purpose,
        userProfile.occupation,
        userProfile.businessType
    ].filter(Boolean).join(' ').toLowerCase();

    const isBusinessContext = detectShopOrBusinessContext(interpretation, userProfile, effectiveLower);
    const intents = new Set(interpretation.detectedIntents || []);
    const isEducationContext = intents.has('education_scholarship') || occClassification.identities.has('student');
    const isGeoAreaSensitiveContext = intents.has('agriculture_allied') ||
        intents.has('housing_shelter') ||
        intents.has('utility_sanitation') ||
        occClassification.identities.has('farmer');

    // 1. Vague or missing requirement intent -> ask Purpose first
    if (!askedSet.has(QUESTION_IDS.PURPOSE) && (!interpretation.hasExplicitPurpose || (interpretation.detectedIntents || []).length === 0)) {
        return buildQuestionPayload(
            QUESTION_IDS.PURPOSE,
            'Your goal needs a little more detail so we can identify the right government scheme category.'
        );
    }

    // 2. Occupation (missing, Unknown, or ambiguous terms like "Self-employed", "Vendor", "Business")
    if (!askedSet.has(QUESTION_IDS.OCCUPATION)) {
        if (occClassification.isUnknown) {
            return buildQuestionPayload(
                QUESTION_IDS.OCCUPATION,
                'Your occupation helps distinguish specialized schemes (such as street vendor, farmer, student, or artisan programs) from general business loans.'
            );
        }
        if (occClassification.isAmbiguous) {
            return buildQuestionPayload(
                QUESTION_IDS.OCCUPATION,
                `Your profile currently lists '${userProfile.occupation}', which is broad. Confirming your exact work role helps separate street-side vendor programs from permanent shop or artisan schemes without guessing.`
            );
        }
    }

    // 3. Business type (asked ONLY in business/enterprise/shop contexts when missing, and skipped if street vendor is already confirmed)
    if (!askedSet.has(QUESTION_IDS.BUSINESS_TYPE) &&
        isBusinessContext &&
        !userProfile.businessType &&
        !occClassification.isStreetVendor
    ) {
        const occIsShopkeeper = occClassification.isFixedShopkeeper;
        const customReason = occIsShopkeeper
            ? 'Knowing whether you operate a permanent retail/kirana shop, service, or manufacturing unit keeps general shopkeeper loans separate from specialized street-vendor schemes.'
            : null;
        return buildQuestionPayload(QUESTION_IDS.BUSINESS_TYPE, customReason);
    }

    // 4. Refine purpose if user asked for broad "financial assistance to expand my shop" without specifying working capital vs equipment vs expansion
    if (!askedSet.has(QUESTION_IDS.PURPOSE) && needsPurposeClarification(interpretation, userProfile, answers)) {
        return buildQuestionPayload(
            QUESTION_IDS.PURPOSE,
            'Clarifying whether you need working capital, equipment financing, or general expansion helps highlight the closest business support schemes.'
        );
    }

    // 5. Missing State (relevant for State-specific schemes and geographic ranking)
    if (!askedSet.has(QUESTION_IDS.STATE) && !userProfile.state) {
        return buildQuestionPayload(QUESTION_IDS.STATE);
    }

    // 6. Education level ONLY when Education/Student context and missing
    if (!askedSet.has(QUESTION_IDS.EDUCATION_LEVEL) && isEducationContext && !userProfile.educationLevel) {
        return buildQuestionPayload(QUESTION_IDS.EDUCATION_LEVEL);
    }

    // 7. Urban vs Rural ONLY when agriculture / housing / utility relevant and missing
    if (!askedSet.has(QUESTION_IDS.AREA_TYPE) && isGeoAreaSensitiveContext && !userProfile.areaType) {
        return buildQuestionPayload(QUESTION_IDS.AREA_TYPE);
    }

    // 8. Stop if meaningful occupational, purpose, and geographic signals are already gathered
    return null;
}

function resolveAnswerSubmission(questionPayload, payload = {}) {
    if (!questionPayload) {
        return { error: 'Unknown clarification question identifier.' };
    }

    const skipped = Boolean(payload.skipped);
    const freeText = cleanStr(payload.freeText);
    const selectedOptionId = cleanStr(payload.selectedOptionId);
    const selectedValue = cleanStr(payload.selectedValue);

    if (skipped) {
        return {
            answerRecord: {
                questionId: questionPayload.questionId,
                field: questionPayload.field,
                selectedOptionId: null,
                selectedValue: null,
                freeText: null,
                resolvedValue: null,
                displayLabel: 'Skipped',
                skipped: true,
                answeredAt: new Date()
            }
        };
    }

    const matchedOption = (questionPayload.options || []).find(opt =>
        (selectedOptionId && opt.id === selectedOptionId) ||
        (selectedValue && opt.value.toLowerCase() === selectedValue.toLowerCase()) ||
        (selectedValue && opt.label.toLowerCase() === selectedValue.toLowerCase())
    ) || null;

    if (matchedOption && matchedOption.isUncertain) {
        return {
            answerRecord: {
                questionId: questionPayload.questionId,
                field: questionPayload.field,
                selectedOptionId: matchedOption.id,
                selectedValue: matchedOption.value,
                freeText: null,
                resolvedValue: null,
                displayLabel: matchedOption.label,
                skipped: false,
                answeredAt: new Date()
            }
        };
    }

    if (matchedOption && matchedOption.requiresFreeText) {
        if (!freeText) {
            return { error: `Please enter your response for '${matchedOption.label}' or choose Skip.` };
        }
        if (freeText.length > 200) {
            return { error: 'Answer text must not exceed 200 characters.' };
        }
        return {
            answerRecord: {
                questionId: questionPayload.questionId,
                field: questionPayload.field,
                selectedOptionId: matchedOption.id,
                selectedValue: matchedOption.value,
                freeText,
                resolvedValue: freeText,
                displayLabel: freeText,
                skipped: false,
                answeredAt: new Date()
            }
        };
    }

    if (matchedOption) {
        const resolved = questionPayload.field === 'annualFamilyIncome'
            ? Number(matchedOption.value)
            : matchedOption.value;
        return {
            answerRecord: {
                questionId: questionPayload.questionId,
                field: questionPayload.field,
                selectedOptionId: matchedOption.id,
                selectedValue: matchedOption.value,
                freeText: null,
                resolvedValue: resolved,
                displayLabel: matchedOption.label,
                skipped: false,
                answeredAt: new Date()
            }
        };
    }

    // Accept explicit custom option text or freeText directly when valid (e.g., typed state or custom role)
    const directText = freeText || (
        selectedValue &&
            selectedValue !== SPECIAL_VALUES.OTHER &&
            selectedValue !== SPECIAL_VALUES.NOT_SURE
            ? selectedValue
            : null
    );

    if (!directText) {
        return { error: 'Please select an answer option, enter details, or choose Skip.' };
    }
    if (directText.length > 200) {
        return { error: 'Answer text must not exceed 200 characters.' };
    }

    if (questionPayload.field === 'annualFamilyIncome') {
        const num = Number(directText);
        if (!Number.isFinite(num) || num < 0) {
            return { error: 'Income value must be a valid non-negative number.' };
        }
        return {
            answerRecord: {
                questionId: questionPayload.questionId,
                field: questionPayload.field,
                selectedOptionId: null,
                selectedValue: null,
                freeText: directText,
                resolvedValue: num,
                displayLabel: `Rs. ${num.toLocaleString('en-IN')}`,
                skipped: false,
                answeredAt: new Date()
            }
        };
    }

    return {
        answerRecord: {
            questionId: questionPayload.questionId,
            field: questionPayload.field,
            selectedOptionId: null,
            selectedValue: null,
            freeText: directText,
            resolvedValue: directText,
            displayLabel: directText,
            skipped: false,
            answeredAt: new Date()
        }
    };
}

const SAVE_FIELD_LABELS = Object.freeze({
    occupation: 'Occupation',
    businessType: 'Business Type',
    purpose: 'Requirement Purpose',
    state: 'State',
    areaType: 'Area Type',
    educationLevel: 'Education Level',
    annualFamilyIncome: 'Annual Family Income'
});

/**
 * Builds non-empty, factual profile update suggestions strictly for explicitly answered
 * non-skipped fields that differ from the user's current permanent MongoDB profile.
 */
async function buildProfileSaveSuggestions(userId, answers = []) {
    const rawUser = await User.findById(userId)
        .select('occupation businessType purpose state areaType educationLevel annualFamilyIncome')
        .lean();

    if (!rawUser) return [];

    const suggestions = [];
    const seenFields = new Set();

    // Walk newest-first so edited answers take precedence cleanly
    for (let i = answers.length - 1; i >= 0; i--) {
        const ans = answers[i];
        if (!ans || ans.skipped || seenFields.has(ans.field)) continue;
        seenFields.add(ans.field);

        if (!SAVE_FIELD_LABELS[ans.field]) continue;
        if (isUnknownOrUncertainValue(ans.resolvedValue)) continue;

        const existingVal = rawUser[ans.field];
        const newValStr = String(ans.resolvedValue).trim();
        const existingStr = existingVal !== null && existingVal !== undefined
            ? String(existingVal).trim()
            : '';

        if (existingStr && existingStr.toLowerCase() === newValStr.toLowerCase()) {
            continue;
        }

        suggestions.unshift({
            field: ans.field,
            label: SAVE_FIELD_LABELS[ans.field],
            currentSavedValue: existingStr || null,
            newValue: ans.resolvedValue,
            displayNewValue: ans.displayLabel || newValStr
        });
    }

    return suggestions;
}

/**
 * Evaluates current clarification state from user profile + temporary overrides without mutating DB.
 */
async function evaluateClarificationState({
    userId,
    originalRequirement = null,
    initialContext = {},
    askedQuestions = [],
    answers = []
}) {
    const temporaryOverrides = buildEffectiveOverrides(originalRequirement, initialContext, answers);
    const userProfile = await loadAuthenticatedUserProfile(userId, temporaryOverrides);
    if (!userProfile) {
        return { notFound: true };
    }

    const interpretation = interpretRequirement(userProfile, temporaryOverrides);
    const nextQuestion = selectNextClarificationQuestion({
        userProfile,
        interpretation,
        askedQuestions,
        answers
    });

    const profileSummary = buildSafeProfileSummary(userProfile);

    return {
        notFound: false,
        userProfile,
        interpretation,
        temporaryOverrides,
        profileSummary,
        nextQuestion
    };
}

module.exports = {
    MAX_QUESTIONS_PER_SESSION,
    SESSION_TTL_MS,
    buildEffectiveOverrides,
    selectNextClarificationQuestion,
    resolveAnswerSubmission,
    buildProfileSaveSuggestions,
    evaluateClarificationState
};
