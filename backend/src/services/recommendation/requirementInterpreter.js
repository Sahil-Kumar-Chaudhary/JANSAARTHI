const { INTENT_RULES, LOW_SIGNAL_STOPWORDS } = require('./constants');

/**
 * Tokenizes plain text into lowercase alphanumeric words, filtering generic filler words.
 */
function extractMeaningfulTokens(text) {
    if (!text || typeof text !== 'string') return [];
    const raw = text.toLowerCase().match(/[a-z0-9-]+/g) || [];
    const seen = new Set();
    const out = [];
    for (const tok of raw) {
        if (tok.length < 2 || LOW_SIGNAL_STOPWORDS.has(tok) || seen.has(tok)) continue;
        seen.add(tok);
        out.push(tok);
    }
    return out;
}

function matchesPhrase(textLower, phrase) {
    const escaped = phrase.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
    const pattern = new RegExp(`(^|[^a-z0-9])${escaped}([^a-z0-9]|$)`, 'i');
    return pattern.test(textLower);
}

/**
 * Deterministically interprets a user's stated requirement together with occupational
 * and business profile context into structured intents, target categories, and search terms.
 */
function interpretRequirement(userProfile, overrideInput = {}) {
    const explicitRequirement = typeof overrideInput.requirement === 'string'
        ? overrideInput.requirement.trim()
        : '';

    const requirementParts = [];
    let requirementSource = 'none';

    if (explicitRequirement) {
        requirementParts.push(explicitRequirement);
        requirementSource = 'request';
    } else if (userProfile.purpose) {
        requirementParts.push(userProfile.purpose);
        requirementSource = 'profile_purpose';
    }

    if (userProfile.businessType && !requirementParts.join(' ').toLowerCase().includes(userProfile.businessType.toLowerCase())) {
        requirementParts.push(userProfile.businessType);
        if (requirementSource === 'none') requirementSource = 'profile_context';
    }

    // Include occupation only when not "unknown"/"none"/"n/a"
    const cleanOccupation = userProfile.occupation &&
        !/^(unknown|na|n\/a|none|-)$/i.test(userProfile.occupation)
        ? userProfile.occupation
        : null;

    const fullSignalParts = [...requirementParts];
    if (cleanOccupation && !fullSignalParts.join(' ').toLowerCase().includes(cleanOccupation.toLowerCase())) {
        fullSignalParts.push(cleanOccupation);
        if (requirementSource === 'none') requirementSource = 'profile_occupation';
    }

    if (userProfile.categoryPreference) {
        fullSignalParts.push(userProfile.categoryPreference);
        if (requirementSource === 'none') requirementSource = 'request_category';
    }

    // Notice: if user only supplied business requestedAmount/projectCost without a verbal purpose,
    // note implicit enterprise finance cue without fabricating eligibility.
    const hasNumericBusinessNeed = !explicitRequirement &&
        !userProfile.purpose &&
        (userProfile.requestedAmount !== null || userProfile.projectCost !== null || userProfile.businessRegistrationStatus !== null);
    if (hasNumericBusinessNeed) {
        fullSignalParts.push('business enterprise loan');
        if (requirementSource === 'none') requirementSource = 'profile_business_need';
    }

    const combinedText = fullSignalParts.join(' ').trim();
    const combinedLower = combinedText.toLowerCase();

    const detectedIntents = [];
    const targetCategories = new Set();
    const expandedTerms = new Set(extractMeaningfulTokens(combinedText));

    for (const rule of INTENT_RULES) {
        const hit = rule.triggers.some(trigger => matchesPhrase(combinedLower, trigger));
        if (hit) {
            detectedIntents.push(rule.intent);
            rule.categories.forEach(c => targetCategories.add(c));
            rule.schemeTerms.forEach(t => expandedTerms.add(t));
        }
    }

    if (userProfile.categoryPreference) {
        targetCategories.add(userProfile.categoryPreference);
    }

    // Education-level contextual cue only when explicitly stating academic pursuit or student need
    const eduLower = (userProfile.educationLevel || '').toLowerCase();
    if (detectedIntents.includes('education_scholarship') && eduLower) {
        if (eduLower.includes('post') || eduLower.includes('master')) expandedTerms.add('postgraduate');
        if (eduLower.includes('grad') || eduLower.includes('college') || eduLower.includes('btech')) {
            expandedTerms.add('higher education');
        }
        if (eduLower.includes('school') || eduLower.includes('10') || eduLower.includes('12')) {
            expandedTerms.add('matric');
        }
    }

    const tokens = extractMeaningfulTokens(combinedText);
    const hasExplicitPurpose = Boolean(explicitRequirement || userProfile.purpose);
    const hasMeaningfulIntent = Boolean(
        hasExplicitPurpose ||
        cleanOccupation ||
        userProfile.businessType ||
        userProfile.categoryPreference ||
        hasNumericBusinessNeed
    );

    return {
        effectiveQuery: combinedText || null,
        explicitQuery: explicitRequirement || userProfile.purpose || null,
        requirementSource,
        tokens,
        detectedIntents,
        targetCategories: Array.from(targetCategories),
        expandedTerms: Array.from(expandedTerms),
        occupationSignal: cleanOccupation,
        hasExplicitPurpose,
        hasMeaningfulIntent
    };
}

module.exports = {
    extractMeaningfulTokens,
    matchesPhrase,
    interpretRequirement
};
