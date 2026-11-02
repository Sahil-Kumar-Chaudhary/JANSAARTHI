/**
 * Shared constants, documented internal ranking weights, and domain intent rules
 * for JANSAARTHI AI's explainable scheme recommendation engine (Milestone 3A).
 */

const RELEVANCE_CLASSIFICATION = Object.freeze({
    RELEVANT: 'Relevant to the stated goal',
    POTENTIALLY_RELEVANT: 'Potentially relevant',
    INSUFFICIENT_INFO: 'Insufficient information'
});

const ELIGIBILITY_STATUS = Object.freeze({
    NOT_YET_ASSESSED: 'Not yet assessed',
    VERIFIED_ELIGIBLE: 'Verified eligible',
    VERIFIED_INELIGIBLE: 'Verified ineligible',
    UNABLE_TO_DETERMINE: 'Unable to determine'
});

/**
 * Internal weights used strictly for deterministic result sorting (sum = 100 max).
 * Never exposed to clients as an eligibility percentage or qualification probability.
 */
const RANKING_WEIGHTS = Object.freeze({
    PURPOSE_INTENT_MAX: 45,       // Category (<=14) + Direct/broad tokens (<=21) + Expanded terms (<=10)
    OCCUPATION_MAX: 20,           // Confirmed exact match (20) or verified non-conflicting domain alignment (15)
    GEOGRAPHY_MAX: 15,            // Confirmed state match (15) > explicit All India (10) > Central-unconfirmed (3) > unknown (0)
    RAG_SEMANTIC_BONUS_MAX: 12,   // Bounded corroboration from hybrid semantic retrieval (4..12)
    PROFILE_CONTEXT_MAX: 8        // Area scope (<=2) + Social category cue (<=3) + Gender cue (<=3)
});

const PURPOSE_SUBCOMPONENT_CAPS = Object.freeze({
    CATEGORY_ALIGNMENT: 14,
    DIRECT_AND_BROAD_TOKENS: 21,
    EXPANDED_DOMAIN_TERMS: 10
}); // 14 + 21 + 10 = 45 (PURPOSE_INTENT_MAX)

const PROFILE_CONTEXT_SUBCOMPONENT_CAPS = Object.freeze({
    AREA_TYPE: 2,
    SOCIAL_CATEGORY: 3,
    GENDER_TARGET: 3
}); // 2 + 3 + 3 = 8 (PROFILE_CONTEXT_MAX)

const TOTAL_SCORE_MAX =
    RANKING_WEIGHTS.PURPOSE_INTENT_MAX +
    RANKING_WEIGHTS.OCCUPATION_MAX +
    RANKING_WEIGHTS.GEOGRAPHY_MAX +
    RANKING_WEIGHTS.RAG_SEMANTIC_BONUS_MAX +
    RANKING_WEIGHTS.PROFILE_CONTEXT_MAX; // 100

const OCCUPATION_ALIGNMENT_STATUS = Object.freeze({
    MATCHED: 'Matched',
    DOMAIN_ALIGNED: 'Domain aligned',
    CLARIFICATION_REQUIRED: 'Clarification required',
    AMBIGUOUS: 'Ambiguous occupation',
    UNKNOWN: 'Unknown',
    DIFFERENT: 'Different occupation',
    GENERAL_SCHEME: 'Not occupation-restricted'
});

const AMBIGUOUS_OCCUPATION_TERMS = new Set([
    'vendor', 'seller', 'self-employed', 'self employed', 'worker', 'labourer', 'laborer',
    'business', 'small business', 'retail', 'trade', 'trading', 'service', 'services', 'associate'
]);

const SPECIALIZED_OCCUPATION_GATES = [
    {
        id: 'street_vendor',
        label: 'street vendor / hawker',
        schemeTriggers: ['street vendor', 'svanidhi', 'hawker', 'footpath vendor'],
        userConfirmTerms: [
            'street vendor', 'street vending', 'hawker', 'roadside vendor',
            'footpath vendor', 'thela', 'rehri', 'pheriwala', 'pushcart', 'mobile vendor'
        ],
        hardIncompatibleOccupations: ['student', 'commercial_pilot']
    },
    {
        id: 'artisan_craftsperson',
        label: 'traditional artisan or craftsperson',
        schemeTriggers: ['artisans', 'artisan', 'craftspeople', 'craftsperson', 'vishwakarma'],
        userConfirmTerms: [
            'artisan', 'craftsperson', 'craftspeople', 'vishwakarma', 'carpenter', 'blacksmith',
            'goldsmith', 'potter', 'sculptor', 'cobbler', 'tailor', 'barber', 'mason', 'handicraft'
        ],
        hardIncompatibleOccupations: ['student', 'commercial_pilot']
    },
    {
        id: 'handloom_weaver',
        label: 'handloom weaver',
        schemeTriggers: ['handloom', 'weaver', 'weaver mudra'],
        userConfirmTerms: ['handloom', 'weaver', 'weaving', 'loom'],
        hardIncompatibleOccupations: ['student', 'commercial_pilot']
    },
    {
        id: 'coir_worker',
        label: 'coir sector entrepreneur or artisan',
        schemeTriggers: ['coir'],
        userConfirmTerms: ['coir', 'coconut fibre', 'coconut fiber'],
        hardIncompatibleOccupations: ['student', 'commercial_pilot']
    },
    {
        id: 'food_processor',
        label: 'micro food processing enterprise',
        schemeTriggers: ['food processing'],
        userConfirmTerms: ['food processing', 'food processor', 'food manufacturing', 'mill', 'bakery'],
        hardIncompatibleOccupations: ['student', 'commercial_pilot']
    },
    {
        id: 'fisheries_aquaculture',
        label: 'fisheries or aquaculture operator',
        schemeTriggers: ['fisheries', 'aquaculture', 'fish hatcheries', 'biofloc', 'ras culture', 'mini ras', 'fish transport'],
        userConfirmTerms: ['fisherman', 'fisherwoman', 'fisher', 'fishery', 'fisheries', 'aquaculture', 'biofloc', 'hatchery', 'pisciculture', 'fish farming'],
        hardIncompatibleOccupations: ['student', 'commercial_pilot']
    },
    {
        id: 'livestock_dairy',
        label: 'livestock, dairy, or poultry farmer',
        schemeTriggers: ['livestock entrepreneurship', 'national livestock mission'],
        userConfirmTerms: ['livestock', 'dairy', 'cattle', 'poultry', 'goat', 'sheep', 'animal husbandry'],
        hardIncompatibleOccupations: ['student', 'commercial_pilot']
    },
    {
        id: 'manual_scavenger',
        label: 'manual scavenger rehabilitation beneficiary',
        schemeTriggers: ['manual scavengers'],
        userConfirmTerms: ['manual scavenger', 'manual scavenging'],
        hardIncompatibleOccupations: ['fixed_shopkeeper', 'street_vendor', 'farmer', 'student', 'artisan_craftsperson', 'commercial_pilot']
    },
    {
        id: 'commercial_pilot',
        label: 'commercial pilot trainee',
        schemeTriggers: ['commercial pilot'],
        userConfirmTerms: ['pilot', 'commercial pilot', 'aviation'],
        hardIncompatibleOccupations: ['fixed_shopkeeper', 'street_vendor', 'farmer', 'artisan_craftsperson', 'handloom_weaver']
    },
    {
        id: 'farmer',
        label: 'farmer / agricultural cultivator',
        schemeTriggers: [
            'farmer', 'farmers', 'kisan', 'krishi', 'crop insurance', 'crop productivity',
            'irrigation', 'organic farming', 'soil testing', 'agricultural development',
            'agricultural credit', 'agriculture infrastructure', 'farm mechanization',
            'horticulture', 'oil palm', 'bamboo development', 'sustainable agriculture',
            'storage and marketing infrastructure'
        ],
        userConfirmTerms: ['farmer', 'farmers', 'agriculturist', 'cultivator', 'kisan', 'krishi', 'farming', 'grower'],
        hardIncompatibleOccupations: []
    },
    {
        id: 'student',
        label: 'student / academic learner',
        schemeTriggers: [
            'scholarship', 'school education', 'school nutrition', 'higher education',
            'postgraduate', 'post-matric', 'pre-matric', 'upsc mains', 'student', 'students'
        ],
        userConfirmTerms: ['student', 'students', 'scholar', 'learner', 'undergraduate', 'postgraduate', 'school', 'college'],
        hardIncompatibleOccupations: []
    }
];

const INTENT_RULES = [
    {
        intent: 'business_expansion',
        triggers: [
            'business', 'shop', 'shopkeeper', 'kirana', 'kirana shop', 'shop owner', 'grocery',
            'retail', 'retailer', 'merchant', 'store', 'trade', 'enterprise', 'entrepreneur',
            'startup', 'msme', 'vendor', 'street vendor', 'hawker', 'artisan', 'handloom', 'weaver',
            'coir', 'cluster', 'manufacturing', 'factory', 'expansion', 'expand', 'working capital',
            'mudra', 'pmegp', 'svanidhi', 'machinery', 'commercial', 'self employment',
            'self-employment', 'food processing', 'incubation', 'innovation', 'marketing', 'export', 'loan'
        ],
        categories: ['Business & Entrepreneurship'],
        schemeTerms: [
            'micro-enterprise', 'enterprise', 'credit', 'entrepreneur', 'employment generation',
            'self-employment', 'working capital', 'msme',
            'marketing', 'incubation', 'loan', 'finance', 'startup'
        ]
    },
    {
        intent: 'agriculture_allied',
        triggers: [
            'agriculture', 'agricultural', 'farm', 'farmer', 'farming', 'crop', 'crops', 'kisan',
            'krishi', 'irrigation', 'drip', 'sprinkler', 'soil', 'organic', 'horticulture', 'tractor',
            'mechanization', 'livestock', 'dairy', 'poultry', 'goat', 'sheep', 'fish', 'fishery',
            'fisheries', 'aquaculture', 'biofloc', 'hatchery', 'ras', 'bamboo', 'solar pump',
            'oil palm', 'storage', 'mandi', 'fasal', 'kusum', 'seeds', 'fertilizer'
        ],
        categories: ['Agriculture, Rural & Environment'],
        schemeTerms: [
            'farmer', 'farmers', 'crop', 'agricultural', 'agriculture', 'irrigation', 'livestock',
            'fisheries', 'aquaculture', 'horticulture', 'organic', 'mechanization', 'soil',
            'solar energy', 'bamboo', 'marketing infrastructure'
        ]
    },
    {
        intent: 'education_scholarship',
        triggers: [
            'education', 'study', 'studies', 'student', 'students', 'college', 'university',
            'school', 'scholarship', 'fellowship', 'postgraduate', 'post-matric', 'pre-matric',
            'matric', 'engineering', 'technical', 'overseas', 'degree', 'tuition', 'exam', 'upsc',
            'pilot', 'higher education', 'merit'
        ],
        categories: ['Education & Learning', 'Skills & Employment'],
        schemeTerms: [
            'scholarship', 'education', 'higher education', 'school', 'postgraduate',
            'post-matric', 'pre-matric', 'overseas', 'technical education', 'competitive exam'
        ]
    },
    {
        intent: 'skills_employment',
        triggers: [
            'skill', 'skills', 'skilling', 'training', 'vocational', 'internship', 'job',
            'employability', 'certification', 'digital skilling', 'upskill', 'apprenticeship',
            'employment', 'pilot', 'handicraft'
        ],
        categories: ['Skills & Employment', 'Business & Entrepreneurship'],
        schemeTerms: [
            'skill', 'skilling', 'certification', 'vocational', 'internship', 'employability',
            'training', 'employment'
        ]
    },
    {
        intent: 'housing_shelter',
        triggers: [
            'house', 'housing', 'home', 'shelter', 'awas', 'pucca', 'home loan', 'interest subsidy',
            'construction', 'flat', 'residence'
        ],
        categories: ['Housing & Shelter'],
        schemeTerms: ['housing', 'urban housing', 'rural housing', 'housing finance', 'awas']
    },
    {
        intent: 'health_medical',
        triggers: [
            'health', 'medical', 'hospital', 'treatment', 'medicine', 'medicines', 'healthcare',
            'ayushman', 'maternity', 'pregnant', 'jan aushadhi', 'surgery', 'clinic'
        ],
        categories: ['Health & Wellness', 'Women and Child'],
        schemeTerms: ['health', 'insurance', 'affordable medicines', 'maternity']
    },
    {
        intent: 'banking_insurance_pension',
        triggers: [
            'bank', 'bank account', 'jan dhan', 'insurance', 'life insurance', 'accident insurance',
            'pension', 'retirement', 'old age', 'old-age', 'widow', 'girl child savings', 'sukanya',
            'savings'
        ],
        categories: ['Banking, Financial Services and Insurance', 'Social Welfare & Empowerment'],
        schemeTerms: ['financial inclusion', 'pension', 'life insurance', 'accident insurance', 'savings']
    },
    {
        intent: 'women_child_welfare',
        triggers: [
            'woman', 'women', 'female', 'girl', 'maternity', 'pregnant', 'widow', 'beti',
            'violence', 'helpline', 'sukanya'
        ],
        categories: ['Women and Child', 'Business & Entrepreneurship', 'Education & Learning', 'Social Welfare & Empowerment'],
        schemeTerms: ['women', 'girl', 'maternity', 'widow', 'female']
    },
    {
        intent: 'utility_sanitation',
        triggers: [
            'lpg', 'gas', 'cylinder', 'cooking fuel', 'ujjwala', 'water', 'tap water', 'jal jeevan',
            'toilet', 'sanitation', 'swachh', 'cleanliness'
        ],
        categories: ['Utility & Sanitation'],
        schemeTerms: ['cooking fuel', 'tap water', 'sanitation']
    },
    {
        intent: 'social_disability_welfare',
        triggers: [
            'disability', 'disabled', 'divyang', 'assistive', 'wheelchair', 'hearing aid',
            'senior citizen', 'elderly', 'pension', 'marginalized', 'manual scavenger',
            'transgender', 'rehabilitation'
        ],
        categories: ['Social Welfare & Empowerment', 'Education & Learning', 'Skills & Employment'],
        schemeTerms: ['disability', 'old-age', 'widow', 'social assistance', 'assistive devices', 'transgender', 'rehabilitation']
    }
];

const LOW_SIGNAL_STOPWORDS = new Set([
    'a', 'an', 'the', 'and', 'or', 'for', 'of', 'to', 'in', 'on', 'with', 'my', 'me',
    'i', 'want', 'need', 'looking', 'help', 'support', 'assistance', 'scheme', 'schemes',
    'government', 'yojana', 'program', 'programme', 'india', 'get', 'apply', 'about'
]);

const GENERIC_NON_DOMAIN_CATEGORIES = new Set([
    'Business & Entrepreneurship',
    'Agriculture, Rural & Environment',
    'Education & Learning',
    'Skills & Employment',
    'Social Welfare & Empowerment',
    'Banking, Financial Services and Insurance',
    'Utility & Sanitation',
    'Women and Child',
    'Housing & Shelter',
    'Health & Wellness',
    'Travel & Tourism'
]);

module.exports = {
    RELEVANCE_CLASSIFICATION,
    ELIGIBILITY_STATUS,
    RANKING_WEIGHTS,
    PURPOSE_SUBCOMPONENT_CAPS,
    PROFILE_CONTEXT_SUBCOMPONENT_CAPS,
    TOTAL_SCORE_MAX,
    OCCUPATION_ALIGNMENT_STATUS,
    AMBIGUOUS_OCCUPATION_TERMS,
    SPECIALIZED_OCCUPATION_GATES,
    INTENT_RULES,
    LOW_SIGNAL_STOPWORDS,
    GENERIC_NON_DOMAIN_CATEGORIES
};
