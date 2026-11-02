package com.example.jansaarthi.ui.screens.schemes

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.example.jansaarthi.R

/**
 * Shared Compose localization mappers for scheme taxonomy, states, statuses, and repository errors.
 * Keeps underlying API/ViewModel filter values in canonical English while rendering localized labels.
 */
@Composable
fun localizedCategoryLabel(category: String): String {
    val resId = when (category.trim()) {
        "All" -> R.string.scheme_cat_all
        "Business & Entrepreneurship" -> R.string.scheme_cat_business
        "Agriculture, Rural & Environment" -> R.string.scheme_cat_agriculture
        "Education & Learning" -> R.string.scheme_cat_education
        "Skills & Employment" -> R.string.scheme_cat_skills
        "Social Welfare & Empowerment" -> R.string.scheme_cat_social
        "Banking, Financial Services and Insurance" -> R.string.scheme_cat_banking
        "Utility & Sanitation" -> R.string.scheme_cat_utility
        "Women and Child" -> R.string.scheme_cat_women_child
        "Housing & Shelter" -> R.string.scheme_cat_housing
        "Health & Wellness" -> R.string.scheme_cat_health
        "Travel & Tourism" -> R.string.scheme_cat_travel
        "Uncategorized" -> R.string.scheme_cat_uncategorized
        else -> null
    }
    return if (resId != null) stringResource(resId) else category
}

@Composable
fun localizedStateLabel(stateName: String): String {
    val resId = when (stateName.trim().lowercase()) {
        "assam" -> R.string.scheme_state_assam
        "gujarat" -> R.string.scheme_state_gujarat
        "haryana" -> R.string.scheme_state_haryana
        "jharkhand" -> R.string.scheme_state_jharkhand
        "kerala" -> R.string.scheme_state_kerala
        "madhya pradesh" -> R.string.scheme_state_mp
        "sikkim" -> R.string.scheme_state_sikkim
        "tamil nadu" -> R.string.scheme_state_tn
        "all india" -> R.string.scheme_state_all_india
        else -> null
    }
    return if (resId != null) stringResource(resId) else stateName
}

@Composable
fun localizedStatesList(states: List<String>): String {
    return states.map { localizedStateLabel(it) }.joinToString(", ")
}

@Composable
fun localizedShortGovernmentLevel(level: String): String {
    val resId = when (level.trim().lowercase()) {
        "central" -> R.string.scheme_level_central
        "state" -> R.string.scheme_level_state
        "union territory" -> R.string.scheme_level_ut_short
        else -> R.string.scheme_level_unknown_short
    }
    return stringResource(resId)
}

@Composable
fun localizedFullGovernmentLevel(level: String): String {
    val resId = when (level.trim().lowercase()) {
        "central" -> R.string.scheme_gov_central
        "state" -> R.string.scheme_gov_state
        "union territory" -> R.string.scheme_gov_ut
        else -> R.string.scheme_unknown
    }
    return stringResource(resId)
}

@Composable
fun localizedSchemeStatusBadge(status: String): String {
    val resId = when (status.trim().lowercase()) {
        "active" -> R.string.scheme_status_active
        "discontinued" -> R.string.scheme_status_discontinued
        "proposed" -> R.string.scheme_status_proposed
        else -> R.string.scheme_status_unknown
    }
    return stringResource(resId)
}

@Composable
fun localizedEligibilityStatus(status: String): String {
    return when {
        status.equals("Verified", ignoreCase = true) -> stringResource(R.string.scheme_verified)
        status.equals("Unverified", ignoreCase = true) -> stringResource(R.string.scheme_unverified)
        else -> status
    }
}

@Composable
fun localizedSchemeDisplayName(displayName: String): String {
    return if (displayName == "Unnamed Scheme") {
        stringResource(R.string.scheme_unnamed)
    } else {
        displayName
    }
}

@Composable
fun localizedSchemeErrorMessage(rawMessage: String?): String {
    val msg = rawMessage?.trim().orEmpty()
    return when {
        msg.isEmpty() || msg == "Failed to load government schemes." ->
            stringResource(R.string.scheme_err_load_failed)
        msg == "Failed to load scheme details." ->
            stringResource(R.string.scheme_err_load_details_failed)
        msg == "Failed to load more schemes." ->
            stringResource(R.string.scheme_err_load_more_failed)
        msg.contains("Unable to reach JANSAARTHI server", ignoreCase = true) ->
            stringResource(R.string.scheme_err_unreachable)
        msg.contains("Network error connecting to JANSAARTHI server", ignoreCase = true) ->
            stringResource(R.string.scheme_err_network)
        msg.contains("Scheme database is currently unavailable", ignoreCase = true) ->
            stringResource(R.string.scheme_err_db_unavailable)
        msg.contains("Invalid filter or query parameters", ignoreCase = true) ->
            stringResource(R.string.scheme_err_invalid_query)
        msg.contains("No valid scheme identifier was provided", ignoreCase = true) ->
            stringResource(R.string.scheme_err_invalid_id)
        else -> msg
    }
}
