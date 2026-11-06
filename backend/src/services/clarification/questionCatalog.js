/**
 * Deterministic clarification question catalog aligned with JANSAARTHI's recommendation domains
 * and occupation matcher rules. Avoids asking unnecessary questions or inventing eligibility rules.
 */

const QUESTION_IDS = Object.freeze({
    PURPOSE: 'purpose',
    OCCUPATION: 'occupation',
    BUSINESS_TYPE: 'businessType',
    STATE: 'state',
    AREA_TYPE: 'areaType',
    EDUCATION_LEVEL: 'educationLevel',
    INCOME_RANGE: 'incomeRange'
});

const SPECIAL_VALUES = Object.freeze({
    OTHER: '__OTHER__',
    NOT_SURE: '__NOT_SURE__'
});

const INDIAN_STATE_SUGGESTIONS = [
    'Maharashtra',
    'Gujarat',
    'Karnataka',
    'Tamil Nadu',
    'Kerala',
    'Uttar Pradesh',
    'Madhya Pradesh',
    'Haryana',
    'Assam',
    'Jharkhand',
    'Rajasthan',
    'Bihar',
    'West Bengal',
    'Delhi',
    'Sikkim'
];

const PURPOSE_OPTIONS = [
    { id: 'purpose_starting_business', label: 'Starting a business', value: 'Starting a new business' },
    { id: 'purpose_business_expansion', label: 'Business expansion', value: 'Business expansion' },
    { id: 'purpose_working_capital', label: 'Working capital', value: 'Working capital for business' },
    { id: 'purpose_equipment', label: 'Equipment purchase', value: 'Equipment and machinery purchase' },
    { id: 'purpose_education', label: 'Education assistance', value: 'Education scholarship assistance' },
    { id: 'purpose_agriculture', label: 'Agriculture assistance', value: 'Agriculture and farmer support' },
    { id: 'purpose_housing', label: 'Housing', value: 'Housing and shelter assistance' },
    { id: 'purpose_healthcare', label: 'Healthcare', value: 'Healthcare and medical assistance' },
    { id: 'purpose_other', label: 'Other', value: SPECIAL_VALUES.OTHER, requiresFreeText: true }
];

const OCCUPATION_OPTIONS = [
    { id: 'occ_farmer', label: 'Farmer', value: 'Farmer' },
    { id: 'occ_student', label: 'Student', value: 'Student' },
    { id: 'occ_street_vendor', label: 'Street vendor', value: 'Street vendor' },
    { id: 'occ_shopkeeper', label: 'Permanent shopkeeper', value: 'Permanent shopkeeper' },
    { id: 'occ_artisan', label: 'Artisan', value: 'Artisan' },
    { id: 'occ_self_employed', label: 'Self-employed', value: 'Self-employed' },
    { id: 'occ_other', label: 'Other', value: SPECIAL_VALUES.OTHER, requiresFreeText: true },
    { id: 'occ_not_sure', label: 'Not sure', value: SPECIAL_VALUES.NOT_SURE, isUncertain: true }
];

const BUSINESS_TYPE_OPTIONS = [
    { id: 'biz_retail', label: 'Retail shop', value: 'Retail shop' },
    { id: 'biz_kirana', label: 'Kirana store', value: 'Kirana store' },
    { id: 'biz_manufacturing', label: 'Manufacturing', value: 'Manufacturing enterprise' },
    { id: 'biz_service', label: 'Service business', value: 'Service business' },
    { id: 'biz_street_side', label: 'Street-side business', value: 'Street-side vendor' },
    { id: 'biz_other', label: 'Other', value: SPECIAL_VALUES.OTHER, requiresFreeText: true }
];

const STATE_OPTIONS = [
    { id: 'state_maharashtra', label: 'Maharashtra', value: 'Maharashtra' },
    { id: 'state_gujarat', label: 'Gujarat', value: 'Gujarat' },
    { id: 'state_up', label: 'Uttar Pradesh', value: 'Uttar Pradesh' },
    { id: 'state_mp', label: 'Madhya Pradesh', value: 'Madhya Pradesh' },
    { id: 'state_kerala', label: 'Kerala', value: 'Kerala' },
    { id: 'state_haryana', label: 'Haryana', value: 'Haryana' },
    { id: 'state_tn', label: 'Tamil Nadu', value: 'Tamil Nadu' },
    { id: 'state_assam', label: 'Assam', value: 'Assam' },
    { id: 'state_jharkhand', label: 'Jharkhand', value: 'Jharkhand' },
    { id: 'state_other', label: 'Enter another state', value: SPECIAL_VALUES.OTHER, requiresFreeText: true },
    { id: 'state_not_sure', label: 'Not sure / Prefer not to say', value: SPECIAL_VALUES.NOT_SURE, isUncertain: true }
];

const AREA_TYPE_OPTIONS = [
    { id: 'area_urban', label: 'Urban / City', value: 'Urban' },
    { id: 'area_rural', label: 'Rural / Village', value: 'Rural' },
    { id: 'area_not_sure', label: 'Not sure', value: SPECIAL_VALUES.NOT_SURE, isUncertain: true }
];

const EDUCATION_LEVEL_OPTIONS = [
    { id: 'edu_school', label: 'School / Pre-Matric / 10th-12th', value: 'School (Pre-Matric / 12th)' },
    { id: 'edu_ug', label: 'Undergraduate / Diploma', value: 'Undergraduate / Graduate' },
    { id: 'edu_pg', label: 'Postgraduate / Master’s', value: 'Postgraduate' },
    { id: 'edu_other', label: 'Other', value: SPECIAL_VALUES.OTHER, requiresFreeText: true }
];

const INCOME_RANGE_OPTIONS = [
    { id: 'inc_low', label: 'Below Rs. 1,00,000 / year', value: '90000' },
    { id: 'inc_mid_low', label: 'Rs. 1,00,000 – Rs. 3,00,000 / year', value: '200000' },
    { id: 'inc_mid', label: 'Rs. 3,00,000 – Rs. 8,00,000 / year', value: '500000' },
    { id: 'inc_above', label: 'Above Rs. 8,00,000 / year', value: '900000' },
    { id: 'inc_not_sure', label: 'Not sure', value: SPECIAL_VALUES.NOT_SURE, isUncertain: true }
];

function buildQuestionPayload(questionId, reasonOverride = null) {
    switch (questionId) {
        case QUESTION_IDS.PURPOSE:
            return {
                questionId: QUESTION_IDS.PURPOSE,
                field: 'purpose',
                prompt: 'What is the main purpose of your financial assistance request?',
                reason: reasonOverride || 'Understanding whether you need capital for a business, working funds, education, or farming helps match the right category of schemes.',
                inputType: 'single_choice_with_text',
                optional: true,
                freeTextPlaceholder: 'Describe your specific goal (e.g., buy tailoring machine)',
                options: PURPOSE_OPTIONS
            };
        case QUESTION_IDS.OCCUPATION:
            return {
                questionId: QUESTION_IDS.OCCUPATION,
                field: 'occupation',
                prompt: 'Which best describes your current occupation or work role?',
                reason: reasonOverride || 'Several government schemes are intended for specific work roles (such as farmers, students, artisans, or street vendors) rather than general retail.',
                inputType: 'single_choice_with_text',
                optional: true,
                freeTextPlaceholder: 'Enter your occupation (e.g., dairy farmer, tailor)',
                options: OCCUPATION_OPTIONS
            };
        case QUESTION_IDS.BUSINESS_TYPE:
            return {
                questionId: QUESTION_IDS.BUSINESS_TYPE,
                field: 'businessType',
                prompt: 'What type of business or shop activity do you run?',
                reason: reasonOverride || 'Distinguishing a permanent retail or kirana shop from a street-side vendor or manufacturing setup ensures we never assume the wrong scheme group.',
                inputType: 'single_choice_with_text',
                optional: true,
                freeTextPlaceholder: 'Specify business type (e.g., kirana store, bakery, repair shop)',
                options: BUSINESS_TYPE_OPTIONS
            };
        case QUESTION_IDS.STATE:
            return {
                questionId: QUESTION_IDS.STATE,
                field: 'state',
                prompt: 'Which state or union territory are you located in?',
                reason: reasonOverride || 'State location helps identify state-specific schemes without wrongly assuming every scheme applies across all states.',
                inputType: 'single_choice_with_text',
                optional: true,
                freeTextPlaceholder: 'Type your state or UT name (e.g., Odisha, Punjab)',
                options: STATE_OPTIONS
            };
        case QUESTION_IDS.AREA_TYPE:
            return {
                questionId: QUESTION_IDS.AREA_TYPE,
                field: 'areaType',
                prompt: 'Is your home or work location in an urban or rural area?',
                reason: reasonOverride || 'Some schemes focus specifically on rural agriculture/housing or urban livelihoods.',
                inputType: 'single_choice',
                optional: true,
                freeTextPlaceholder: null,
                options: AREA_TYPE_OPTIONS
            };
        case QUESTION_IDS.EDUCATION_LEVEL:
            return {
                questionId: QUESTION_IDS.EDUCATION_LEVEL,
                field: 'educationLevel',
                prompt: 'What education level are you seeking assistance for?',
                reason: reasonOverride || 'Knowing whether the support is for school, undergraduate, or postgraduate study helps surface closer scholarship schemes.',
                inputType: 'single_choice_with_text',
                optional: true,
                freeTextPlaceholder: 'Specify level or course (e.g., ITI, Diploma, B.Tech)',
                options: EDUCATION_LEVEL_OPTIONS
            };
        case QUESTION_IDS.INCOME_RANGE:
            return {
                questionId: QUESTION_IDS.INCOME_RANGE,
                field: 'annualFamilyIncome',
                prompt: 'What is your approximate annual family income range? (Optional)',
                reason: reasonOverride || 'Optional income context helps note missing details transparently; official income thresholds remain unverified until scheme rules are confirmed.',
                inputType: 'single_choice',
                optional: true,
                freeTextPlaceholder: null,
                options: INCOME_RANGE_OPTIONS
            };
        default:
            return null;
    }
}

module.exports = {
    QUESTION_IDS,
    SPECIAL_VALUES,
    INDIAN_STATE_SUGGESTIONS,
    PURPOSE_OPTIONS,
    OCCUPATION_OPTIONS,
    BUSINESS_TYPE_OPTIONS,
    STATE_OPTIONS,
    AREA_TYPE_OPTIONS,
    EDUCATION_LEVEL_OPTIONS,
    INCOME_RANGE_OPTIONS,
    buildQuestionPayload
};
