package com.example.jansaarthi.ui.screens.recommendations

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.example.jansaarthi.R

/**
 * Pure presentation classifiers & Compose string-resource mappers for Recommendations.
 * Keeps canonical backend labels authoritative while supporting full English & Hindi localization.
 */
enum class RelevanceTier {
    RELEVANT,
    POTENTIALLY_RELEVANT,
    INSUFFICIENT_INFO
}

enum class EligibilityTier {
    NOT_YET_ASSESSED,
    VERIFIED_ELIGIBLE,
    VERIFIED_INELIGIBLE,
    UNABLE_TO_DETERMINE
}

fun classifyRelevanceTier(raw: String?): RelevanceTier {
    return when (raw?.trim()?.lowercase()) {
        "relevant to the stated goal" -> RelevanceTier.RELEVANT
        "potentially relevant" -> RelevanceTier.POTENTIALLY_RELEVANT
        else -> RelevanceTier.INSUFFICIENT_INFO
    }
}

fun classifyEligibilityTier(raw: String?): EligibilityTier {
    return when (raw?.trim()?.lowercase()) {
        "verified eligible" -> EligibilityTier.VERIFIED_ELIGIBLE
        "verified ineligible" -> EligibilityTier.VERIFIED_INELIGIBLE
        "unable to determine" -> EligibilityTier.UNABLE_TO_DETERMINE
        else -> EligibilityTier.NOT_YET_ASSESSED
    }
}

@Composable
fun localizedRelevanceLabel(raw: String?): String {
    return when (classifyRelevanceTier(raw)) {
        RelevanceTier.RELEVANT -> stringResource(R.string.rec_rel_relevant)
        RelevanceTier.POTENTIALLY_RELEVANT -> stringResource(R.string.rec_rel_potentially)
        RelevanceTier.INSUFFICIENT_INFO -> stringResource(R.string.rec_rel_insufficient)
    }
}

@Composable
fun localizedRecommendationEligibilityLabel(raw: String?): String {
    return when (classifyEligibilityTier(raw)) {
        EligibilityTier.VERIFIED_ELIGIBLE -> stringResource(R.string.rec_elig_verified_eligible)
        EligibilityTier.VERIFIED_INELIGIBLE -> stringResource(R.string.rec_elig_verified_ineligible)
        EligibilityTier.UNABLE_TO_DETERMINE -> stringResource(R.string.rec_elig_unable_to_determine)
        EligibilityTier.NOT_YET_ASSESSED -> stringResource(R.string.rec_elig_not_assessed)
    }
}

@Composable
fun localizedOccupationStatusLabel(raw: String?): String {
    val resId = when (raw?.trim()?.lowercase()) {
        "matched" -> R.string.rec_occ_matched
        "domain aligned" -> R.string.rec_occ_domain_aligned
        "clarification required" -> R.string.rec_occ_clarification_required
        "ambiguous occupation" -> R.string.rec_occ_ambiguous
        "different occupation" -> R.string.rec_occ_different
        "not occupation-restricted" -> R.string.rec_occ_general
        else -> R.string.rec_occ_unknown
    }
    return stringResource(resId)
}

@Composable
fun localizedProfileFieldLabel(field: String?): String {
    val resId = when (field?.trim()) {
        "age" -> R.string.rec_field_age
        "gender" -> R.string.rec_field_gender
        "state" -> R.string.rec_field_state
        "district" -> R.string.rec_field_district
        "occupation" -> R.string.rec_field_occupation
        "scCategory" -> R.string.rec_field_sc_category
        "annualFamilyIncome" -> R.string.rec_field_income
        "educationLevel" -> R.string.rec_field_education
        "areaType" -> R.string.rec_field_area_type
        "businessType" -> R.string.rec_field_business_type
        "purpose" -> R.string.rec_field_purpose
        "requestedAmount" -> R.string.rec_field_requested_amount
        "projectCost" -> R.string.rec_field_project_cost
        "category" -> R.string.rec_field_category
        "requirementContext" -> R.string.rec_field_requirement_context
        else -> null
    }
    return if (resId != null) stringResource(resId) else (field ?: "")
}

@Composable
fun localizedRecommendationErrorMessage(
    errorType: RecommendationErrorType?,
    rawMessage: String?
): String {
    val msg = rawMessage?.trim().orEmpty()
    return when (errorType) {
        RecommendationErrorType.AUTH -> stringResource(R.string.rec_error_auth_msg)
        RecommendationErrorType.NETWORK -> {
            if (msg.contains("Unable to reach", ignoreCase = true) || msg.isBlank()) {
                stringResource(R.string.rec_err_network)
            } else {
                msg
            }
        }
        RecommendationErrorType.VALIDATION -> msg.ifBlank { stringResource(R.string.rec_err_validation) }
        RecommendationErrorType.NOT_FOUND -> stringResource(R.string.rec_err_profile_not_found)
        RecommendationErrorType.SERVICE -> {
            if (msg.contains("database", ignoreCase = true) || msg.contains("unavailable", ignoreCase = true)) {
                stringResource(R.string.rec_err_db_unavailable)
            } else {
                msg.ifBlank { stringResource(R.string.rec_err_generic) }
            }
        }
        null -> msg.ifBlank { stringResource(R.string.rec_err_generic) }
    }
}
