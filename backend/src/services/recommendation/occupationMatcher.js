const {
    RANKING_WEIGHTS,
    OCCUPATION_ALIGNMENT_STATUS,
    AMBIGUOUS_OCCUPATION_TERMS,
    SPECIALIZED_OCCUPATION_GATES,
    RELEVANCE_CLASSIFICATION
} = require('./constants');
const { matchesPhrase } = require('./requirementInterpreter');

const UNKNOWN_OCCUPATION_RE = /^(unknown|na|n\/a|none|-)$/i;

const FIXED_SHOPKEEPER_TERMS = [
    'shopkeeper', 'kirana', 'kirana shop', 'kirana store', 'retail shop', 'retail store',
    'grocery shop', 'grocery store', 'permanent retail', 'permanent shopkeeper', 'permanent shop',
    'fixed shop', 'fixed store', 'store owner', 'shop owner', 'retailer', 'merchant', 'trader',
    'dukaan', 'showroom'
];

const GENERAL_ENTERPRISE_SCHEME_TERMS = [
    'micro-enterprise', 'enterprise', 'self-employment', 'self employment',
    'employment generation', 'credit guarantee', 'msme', 'startup', 'entrepreneur',
    'industrial investment', 'marketing support', 'innovation and rural entrepreneurship'
];

/**
 * Classifies the user's stated occupation and business type without ever conflating
 * permanent retail/kirana shopkeepers with street vendors or assuming ambiguous roles.
 */
function classifyUserOccupation(userProfile) {
    const rawOccupation = typeof userProfile.occupation === 'string' && userProfile.occupation.trim()
        ? userProfile.occupation.trim()
        : null;
    const rawBusinessType = typeof userProfile.businessType === 'string' && userProfile.businessType.trim()
        ? userProfile.businessType.trim()
        : null;

    const isUnknown = !rawOccupation || UNKNOWN_OCCUPATION_RE.test(rawOccupation);
    const combinedLower = [isUnknown ? null : rawOccupation, rawBusinessType]
        .filter(Boolean)
        .join(' ')
        .toLowerCase();

    const identities = new Set();

    for (const gate of SPECIALIZED_OCCUPATION_GATES) {
        if (combinedLower && gate.userConfirmTerms.some(term => matchesPhrase(combinedLower, term))) {
            identities.add(gate.id);
        }
    }

    const isStreetVendor = identities.has('street_vendor');
    const isFixedShopkeeper = !isStreetVendor &&
        Boolean(combinedLower) &&
        FIXED_SHOPKEEPER_TERMS.some(term => matchesPhrase(combinedLower, term));

    if (isFixedShopkeeper) {
        identities.add('fixed_shopkeeper');
    }

    const hasConcreteBusinessWord = Boolean(combinedLower) && [
        'entrepreneur', 'msme', 'micro-enterprise', 'business owner',
        'food processing', 'manufacturing', 'startup', 'artisan', 'handloom', 'coir'
    ].some(term => matchesPhrase(combinedLower, term));

    const isGeneralEnterprise = isFixedShopkeeper ||
        isStreetVendor ||
        identities.has('artisan_craftsperson') ||
        identities.has('handloom_weaver') ||
        identities.has('coir_worker') ||
        identities.has('food_processor') ||
        hasConcreteBusinessWord ||
        (!isUnknown && Boolean(rawBusinessType));

    const rawOccLower = rawOccupation ? rawOccupation.toLowerCase() : '';
    const extraPartialTerms = new Set([
        'freelancer', 'contractor', 'helper', 'agent', 'other', 'general', 'part-time', 'part time', 'casual'
    ]);
    const isAmbiguous = !isUnknown &&
        !isStreetVendor &&
        !isFixedShopkeeper &&
        !identities.has('farmer') &&
        !identities.has('student') &&
        !identities.has('artisan_craftsperson') &&
        !identities.has('handloom_weaver') &&
        !identities.has('coir_worker') &&
        !identities.has('food_processor') &&
        !identities.has('fisheries_aquaculture') &&
        !identities.has('livestock_dairy') &&
        !identities.has('commercial_pilot') &&
        !identities.has('manual_scavenger') &&
        (
            AMBIGUOUS_OCCUPATION_TERMS.has(rawOccLower) ||
            extraPartialTerms.has(rawOccLower) ||
            rawOccLower.length < 3 ||
            /\b(partial|misc|other|general)\b/i.test(rawOccLower)
        );

    return {
        rawOccupation: isUnknown ? null : rawOccupation,
        rawBusinessType,
        combinedLower,
        isUnknown,
        isAmbiguous,
        isFixedShopkeeper,
        isStreetVendor,
        isGeneralEnterprise,
        identities
    };
}

/**
 * Evaluates scheme occupational alignment strictly from documented scheme target metadata
 * and verified user profile identity, explicitly flagging clarification needs when ambiguous.
 */
function evaluateOccupationAlignment({ scheme, userProfile }) {
    const userOcc = classifyUserOccupation(userProfile);
    const schemeTargetRecorded = scheme.targetGroupOrPurpose || scheme.schemeName || 'unspecified target';
    const schemeTargetText = [
        scheme.targetGroupOrPurpose,
        scheme.schemeName,
        ...(Array.isArray(scheme.occupation) ? scheme.occupation : []),
        ...(Array.isArray(scheme.targetGroups) ? scheme.targetGroups : [])
    ]
        .filter(Boolean)
        .join(' ')
        .toLowerCase();

    // Hard demographic target check when applicant gender is explicitly stated as Male on women/girls-only schemes
    const targetsWomenOnly = /\b(girl|girls|women|woman|maternity|mahila|widow)\b/i.test(schemeTargetText);
    if (targetsWomenOnly && userProfile.gender && /^male$/i.test(userProfile.gender.trim())) {
        return {
            status: OCCUPATION_ALIGNMENT_STATUS.DIFFERENT,
            occupationScore: 0,
            clarificationRequired: false,
            hasMismatch: true,
            hasHardMismatch: true,
            capClassificationAt: null,
            matchedFactor: null,
            clarificationNote: null,
            userOccupation: userOcc.rawOccupation,
            userBusinessType: userOcc.rawBusinessType,
            schemeRecordedTarget: scheme.targetGroupOrPurpose || null,
            userOccProfile: userOcc,
            summary: `Recorded scheme target is '${schemeTargetRecorded}', which is designated for women/girls whereas your profile specifies gender '${userProfile.gender}'.`
        };
    }

    // Inspect specialized occupational gates first so narrow schemes (e.g. Street Vendor working capital)
    // never treat general shopkeepers as street vendors without explicit confirmation.
    const matchedGates = SPECIALIZED_OCCUPATION_GATES.filter(gate =>
        gate.schemeTriggers.some(trigger => matchesPhrase(schemeTargetText, trigger))
    );

    if (matchedGates.length > 0) {
        for (const gate of matchedGates) {
            if (userOcc.identities.has(gate.id)) {
                const rawTokens = (userOcc.rawOccupation || '').toLowerCase().match(/[a-z0-9-]+/g) || [];
                const directInTarget = rawTokens.some(t => t.length >= 3 && matchesPhrase(schemeTargetText, t)) ||
                    (userOcc.rawOccupation ? matchesPhrase(schemeTargetText, userOcc.rawOccupation.toLowerCase()) : false);

                const score = directInTarget ? RANKING_WEIGHTS.OCCUPATION_MAX : 15;
                const status = directInTarget
                    ? OCCUPATION_ALIGNMENT_STATUS.MATCHED
                    : OCCUPATION_ALIGNMENT_STATUS.DOMAIN_ALIGNED;

                return {
                    status,
                    occupationScore: score,
                    clarificationRequired: false,
                    hasMismatch: false,
                    hasHardMismatch: false,
                    capClassificationAt: null,
                    matchedFactor: {
                        field: 'occupation',
                        value: userOcc.rawOccupation,
                        detail: `Confirmed ${gate.label} alignment with recorded target '${schemeTargetRecorded}'`
                    },
                    clarificationNote: null,
                    userOccupation: userOcc.rawOccupation,
                    userBusinessType: userOcc.rawBusinessType,
                    schemeRecordedTarget: scheme.targetGroupOrPurpose || null,
                    userOccProfile: userOcc,
                    summary: `Your stated occupation ('${userOcc.rawOccupation}') aligns with the recorded scheme target '${schemeTargetRecorded}'.`
                };
            }
        }

        const primaryGate = matchedGates[0];
        const hardIncompatible = matchedGates.every(gate =>
            gate.hardIncompatibleOccupations.some(badId => userOcc.identities.has(badId))
        );

        if (hardIncompatible) {
            return {
                status: OCCUPATION_ALIGNMENT_STATUS.DIFFERENT,
                occupationScore: 0,
                clarificationRequired: false,
                hasMismatch: true,
                hasHardMismatch: true,
                capClassificationAt: null,
                matchedFactor: null,
                clarificationNote: null,
                userOccupation: userOcc.rawOccupation,
                userBusinessType: userOcc.rawBusinessType,
                schemeRecordedTarget: scheme.targetGroupOrPurpose || null,
                userOccProfile: userOcc,
                summary: `Recorded scheme target is '${schemeTargetRecorded}' (${primaryGate.label}), which is different from your recorded occupation ('${userOcc.rawOccupation}').`
            };
        }

        // Clarification state: do NOT auto-discard scheme if purpose overlaps, and NEVER claim occupation match
        const profileDesc = userOcc.rawOccupation
            ? `'${userOcc.rawOccupation}'${userOcc.rawBusinessType ? `, business type: '${userOcc.rawBusinessType}'` : ''}`
            : 'not provided';

        return {
            status: OCCUPATION_ALIGNMENT_STATUS.CLARIFICATION_REQUIRED,
            occupationScore: 0,
            clarificationRequired: true,
            hasMismatch: false,
            hasHardMismatch: false,
            capClassificationAt: RELEVANCE_CLASSIFICATION.POTENTIALLY_RELEVANT,
            matchedFactor: null,
            clarificationNote: `Clarification required on whether applicant meets recorded target '${schemeTargetRecorded}' (${primaryGate.label}); current profile occupation is ${profileDesc}`,
            userOccupation: userOcc.rawOccupation,
            userBusinessType: userOcc.rawBusinessType,
            schemeRecordedTarget: scheme.targetGroupOrPurpose || null,
            userOccProfile: userOcc,
            summary: `Recorded scheme target is '${schemeTargetRecorded}'. Your profile occupation (${profileDesc}) does not confirm ${primaryGate.label} status — clarification is required and no occupation match is claimed.`
        };
    }

    // General enterprise / MSME / self-employment schemes (e.g. Mudra, PMEGP, Credit Guarantee)
    const isGeneralEnterpriseScheme = GENERAL_ENTERPRISE_SCHEME_TERMS.some(term =>
        matchesPhrase(schemeTargetText, term)
    );

    if (userOcc.isUnknown) {
        return {
            status: OCCUPATION_ALIGNMENT_STATUS.UNKNOWN,
            occupationScore: 0,
            clarificationRequired: false,
            hasMismatch: false,
            hasHardMismatch: false,
            capClassificationAt: null,
            matchedFactor: null,
            clarificationNote: null,
            userOccupation: null,
            userBusinessType: userOcc.rawBusinessType,
            schemeRecordedTarget: scheme.targetGroupOrPurpose || null,
            userOccProfile: userOcc,
            summary: `User occupation is unknown or omitted; recorded scheme target is '${schemeTargetRecorded}'.`
        };
    }

    const occTokens = (userOcc.rawOccupation || '').toLowerCase().match(/[a-z0-9-]+/g) || [];
    const directOccMatches = occTokens.filter(t =>
        t.length >= 3 && !AMBIGUOUS_OCCUPATION_TERMS.has(t) && matchesPhrase(schemeTargetText, t)
    );

    if (directOccMatches.length > 0) {
        return {
            status: OCCUPATION_ALIGNMENT_STATUS.MATCHED,
            occupationScore: RANKING_WEIGHTS.OCCUPATION_MAX,
            clarificationRequired: false,
            hasMismatch: false,
            hasHardMismatch: false,
            capClassificationAt: null,
            matchedFactor: {
                field: 'occupation',
                value: userOcc.rawOccupation,
                detail: `Explicitly aligns with recorded scheme target '${schemeTargetRecorded}'`
            },
            clarificationNote: null,
            userOccupation: userOcc.rawOccupation,
            userBusinessType: userOcc.rawBusinessType,
            schemeRecordedTarget: scheme.targetGroupOrPurpose || null,
            userOccProfile: userOcc,
            summary: `Your occupation ('${userOcc.rawOccupation}') directly aligns with recorded target '${schemeTargetRecorded}'.`
        };
    }

    if (isGeneralEnterpriseScheme && userOcc.isGeneralEnterprise && !userOcc.isAmbiguous) {
        return {
            status: OCCUPATION_ALIGNMENT_STATUS.DOMAIN_ALIGNED,
            occupationScore: 15,
            clarificationRequired: false,
            hasMismatch: false,
            hasHardMismatch: false,
            capClassificationAt: null,
            matchedFactor: {
                field: 'occupation',
                value: userOcc.rawOccupation,
                detail: `Business/occupation profile aligns with general recorded target '${schemeTargetRecorded}'`
            },
            clarificationNote: null,
            userOccupation: userOcc.rawOccupation,
            userBusinessType: userOcc.rawBusinessType,
            schemeRecordedTarget: scheme.targetGroupOrPurpose || null,
            userOccProfile: userOcc,
            summary: `Your business occupation ('${userOcc.rawOccupation}') aligns with general enterprise scheme target '${schemeTargetRecorded}'.`
        };
    }

    if (userOcc.isAmbiguous) {
        const selfEmployedDirect = userOcc.rawOccupation.toLowerCase().includes('self') &&
            matchesPhrase(schemeTargetText, 'self-employment');
        if (selfEmployedDirect) {
            return {
                status: OCCUPATION_ALIGNMENT_STATUS.DOMAIN_ALIGNED,
                occupationScore: 15,
                clarificationRequired: false,
                hasMismatch: false,
                hasHardMismatch: false,
                capClassificationAt: null,
                matchedFactor: {
                    field: 'occupation',
                    value: userOcc.rawOccupation,
                    detail: `Aligns with self-employment target '${schemeTargetRecorded}'`
                },
                clarificationNote: null,
                userOccupation: userOcc.rawOccupation,
                userBusinessType: userOcc.rawBusinessType,
                schemeRecordedTarget: scheme.targetGroupOrPurpose || null,
                userOccProfile: userOcc,
                summary: `Your profile ('${userOcc.rawOccupation}') aligns with '${schemeTargetRecorded}'.`
            };
        }

        return {
            status: OCCUPATION_ALIGNMENT_STATUS.AMBIGUOUS,
            occupationScore: 0,
            clarificationRequired: true,
            hasMismatch: false,
            hasHardMismatch: false,
            capClassificationAt: RELEVANCE_CLASSIFICATION.POTENTIALLY_RELEVANT,
            matchedFactor: null,
            clarificationNote: `Partial/ambiguous occupation ('${userOcc.rawOccupation}') requires clearer occupational details against recorded target '${schemeTargetRecorded}'`,
            userOccupation: userOcc.rawOccupation,
            userBusinessType: userOcc.rawBusinessType,
            schemeRecordedTarget: scheme.targetGroupOrPurpose || null,
            userOccProfile: userOcc,
            summary: `Your occupation ('${userOcc.rawOccupation}') is partial or ambiguous relative to recorded scheme target '${schemeTargetRecorded}'. Clarification is required; no occupation match is claimed.`
        };
    }

    return {
        status: OCCUPATION_ALIGNMENT_STATUS.GENERAL_SCHEME,
        occupationScore: 0,
        clarificationRequired: false,
        hasMismatch: false,
        hasHardMismatch: false,
        capClassificationAt: null,
        matchedFactor: null,
        clarificationNote: null,
        userOccupation: userOcc.rawOccupation,
        userBusinessType: userOcc.rawBusinessType,
        schemeRecordedTarget: scheme.targetGroupOrPurpose || null,
        userOccProfile: userOcc,
        summary: `Recorded scheme target '${schemeTargetRecorded}' is not restricted to occupation '${userOcc.rawOccupation}'.`
    };
}

module.exports = {
    classifyUserOccupation,
    evaluateOccupationAlignment
};
