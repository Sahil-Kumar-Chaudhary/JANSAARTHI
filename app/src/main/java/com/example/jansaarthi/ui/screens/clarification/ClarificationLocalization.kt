package com.example.jansaarthi.ui.screens.clarification

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.example.jansaarthi.R
import com.example.jansaarthi.data.model.ClarificationAnswerRecord
import com.example.jansaarthi.data.model.ClarificationOption
import com.example.jansaarthi.data.model.ClarificationQuestion
import com.example.jansaarthi.ui.screens.recommendations.localizedProfileFieldLabel

@Composable
fun localizedQuestionPrompt(question: ClarificationQuestion): String {
    val resId = when (question.safeQuestionId) {
        "purpose" -> R.string.clarify_q_purpose_prompt
        "occupation" -> R.string.clarify_q_occupation_prompt
        "businessType" -> R.string.clarify_q_business_prompt
        "state" -> R.string.clarify_q_state_prompt
        "areaType" -> R.string.clarify_q_area_prompt
        "educationLevel" -> R.string.clarify_q_education_prompt
        "incomeRange" -> R.string.clarify_q_income_prompt
        else -> null
    }
    return if (resId != null) stringResource(resId) else question.safePrompt
}

@Composable
fun localizedQuestionReason(question: ClarificationQuestion): String {
    // Preserve custom server reasons that explicitly mention the user's saved profile role (e.g. 'Self-employed')
    val raw = question.safeReason
    if (question.safeQuestionId == "occupation" && raw.contains("'", ignoreCase = true)) {
        return raw
    }
    val resId = when (question.safeQuestionId) {
        "purpose" -> R.string.clarify_q_purpose_reason
        "occupation" -> R.string.clarify_q_occupation_reason
        "businessType" -> R.string.clarify_q_business_reason
        "state" -> R.string.clarify_q_state_reason
        "areaType" -> R.string.clarify_q_area_reason
        "educationLevel" -> R.string.clarify_q_education_reason
        "incomeRange" -> R.string.clarify_q_income_reason
        else -> null
    }
    return if (resId != null) stringResource(resId) else raw
}

@Composable
fun localizedQuestionPlaceholder(question: ClarificationQuestion): String {
    val resId = when (question.safeQuestionId) {
        "purpose" -> R.string.clarify_q_purpose_hint
        "occupation" -> R.string.clarify_q_occupation_hint
        "businessType" -> R.string.clarify_q_business_hint
        "state" -> R.string.clarify_q_state_hint
        "educationLevel" -> R.string.clarify_q_education_hint
        else -> null
    }
    return if (resId != null) stringResource(resId) else (question.freeTextPlaceholder ?: stringResource(R.string.clarify_other_input_label))
}

@Composable
fun localizedOptionLabel(option: ClarificationOption): String {
    val resId = optionLabelResId(option.safeId)
    return if (resId != null) stringResource(resId) else option.safeLabel
}

@Composable
fun localizedClarificationAnswerValue(answer: ClarificationAnswerRecord): String {
    if (answer.skipped) return stringResource(R.string.clarify_skipped_label)
    if (!answer.freeText.isNullOrBlank()) return answer.freeText.trim()
    val resId = optionLabelResId(answer.selectedOptionId?.trim().orEmpty())
    return if (resId != null) stringResource(resId) else answer.safeDisplayValue
}

@Composable
fun localizedAnswerFieldLabel(field: String?): String = localizedProfileFieldLabel(field)

private fun optionLabelResId(optionId: String): Int? = when (optionId) {
    "purpose_starting_business" -> R.string.clarify_opt_purpose_starting
    "purpose_business_expansion" -> R.string.clarify_opt_purpose_expansion
    "purpose_working_capital" -> R.string.clarify_opt_purpose_working_capital
    "purpose_equipment" -> R.string.clarify_opt_purpose_equipment
    "purpose_education" -> R.string.clarify_opt_purpose_education
    "purpose_agriculture" -> R.string.clarify_opt_purpose_agriculture
    "purpose_housing" -> R.string.clarify_opt_purpose_housing
    "purpose_healthcare" -> R.string.clarify_opt_purpose_healthcare
    "purpose_other", "occ_other", "biz_other", "edu_other" -> R.string.clarify_opt_other
    "occ_farmer" -> R.string.clarify_opt_occ_farmer
    "occ_student" -> R.string.clarify_opt_occ_student
    "occ_street_vendor" -> R.string.clarify_opt_occ_street_vendor
    "occ_shopkeeper" -> R.string.clarify_opt_occ_shopkeeper
    "occ_artisan" -> R.string.clarify_opt_occ_artisan
    "occ_self_employed" -> R.string.clarify_opt_occ_self_employed
    "occ_not_sure", "area_not_sure", "inc_not_sure" -> R.string.clarify_opt_not_sure
    "biz_retail" -> R.string.clarify_opt_biz_retail
    "biz_kirana" -> R.string.clarify_opt_biz_kirana
    "biz_manufacturing" -> R.string.clarify_opt_biz_manufacturing
    "biz_service" -> R.string.clarify_opt_biz_service
    "biz_street_side" -> R.string.clarify_opt_biz_street_side
    "state_other" -> R.string.clarify_opt_state_other
    "state_not_sure" -> R.string.clarify_opt_state_not_sure
    "area_urban" -> R.string.clarify_opt_area_urban
    "area_rural" -> R.string.clarify_opt_area_rural
    "edu_school" -> R.string.clarify_opt_edu_school
    "edu_ug" -> R.string.clarify_opt_edu_ug
    "edu_pg" -> R.string.clarify_opt_edu_pg
    "inc_low" -> R.string.clarify_opt_inc_low
    "inc_mid_low" -> R.string.clarify_opt_inc_mid_low
    "inc_mid" -> R.string.clarify_opt_inc_mid
    "inc_above" -> R.string.clarify_opt_inc_above
    else -> null
}
