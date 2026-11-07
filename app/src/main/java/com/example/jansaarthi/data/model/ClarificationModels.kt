package com.example.jansaarthi.data.model

import com.google.gson.annotations.SerializedName

data class ClarificationOption(
    @SerializedName("id")
    val id: String? = null,

    @SerializedName("label")
    val label: String? = null,

    @SerializedName("value")
    val value: String? = null,

    @SerializedName("requiresFreeText")
    val requiresFreeText: Boolean = false,

    @SerializedName("isUncertain")
    val isUncertain: Boolean = false
) {
    val safeId: String get() = id?.trim().orEmpty()
    val safeLabel: String get() = label?.trim()?.takeIf { it.isNotEmpty() } ?: value?.trim().orEmpty()
    val safeValue: String get() = value?.trim()?.takeIf { it.isNotEmpty() } ?: safeLabel
}

data class ClarificationQuestion(
    @SerializedName("questionId")
    val questionId: String? = null,

    @SerializedName("field")
    val field: String? = null,

    @SerializedName("prompt")
    val prompt: String? = null,

    @SerializedName("reason")
    val reason: String? = null,

    @SerializedName("inputType")
    val inputType: String? = null,

    @SerializedName("optional")
    val optional: Boolean = true,

    @SerializedName("freeTextPlaceholder")
    val freeTextPlaceholder: String? = null,

    @SerializedName("options")
    val options: List<ClarificationOption>? = null
) {
    val safeQuestionId: String get() = questionId?.trim().orEmpty()
    val safeField: String get() = this.field?.trim().orEmpty()
    val safePrompt: String get() = prompt?.trim().orEmpty()
    val safeReason: String get() = reason?.trim().orEmpty()
    val safeOptions: List<ClarificationOption> get() = options ?: emptyList()
}

data class ClarificationAnswerRecord(
    @SerializedName("questionId")
    val questionId: String? = null,

    @SerializedName("field")
    val field: String? = null,

    @SerializedName("selectedOptionId")
    val selectedOptionId: String? = null,

    @SerializedName("selectedValue")
    val selectedValue: String? = null,

    @SerializedName("freeText")
    val freeText: String? = null,

    @SerializedName("resolvedValue")
    val resolvedValue: Any? = null,

    @SerializedName("displayLabel")
    val displayLabel: String? = null,

    @SerializedName("skipped")
    val skipped: Boolean = false,

    @SerializedName("answeredAt")
    val answeredAt: String? = null
) {
    val safeQuestionId: String get() = questionId?.trim().orEmpty()
    val safeField: String get() = this.field?.trim().orEmpty()
    val safeDisplayValue: String
        get() = when {
            skipped -> "Skipped"
            !displayLabel.isNullOrBlank() -> displayLabel.trim()
            resolvedValue != null -> resolvedValue.toString().trim()
            !freeText.isNullOrBlank() -> freeText.trim()
            else -> selectedValue?.trim().orEmpty()
        }
}

data class ProfileSaveCandidate(
    @SerializedName("field")
    val field: String? = null,

    @SerializedName("label")
    val label: String? = null,

    @SerializedName("currentSavedValue")
    val currentSavedValue: String? = null,

    @SerializedName("newValue")
    val newValue: Any? = null,

    @SerializedName("displayNewValue")
    val displayNewValue: String? = null
) {
    val safeField: String get() = this.field?.trim().orEmpty()
    val safeLabel: String get() = label?.trim()?.takeIf { it.isNotEmpty() } ?: safeField
    val safeNewValueString: String
        get() = when (val raw = newValue) {
            is Number -> {
                val d = raw.toDouble()
                if (d % 1.0 == 0.0) d.toLong().toString() else d.toString()
            }
            null -> ""
            else -> raw.toString().trim()
        }
    val safeDisplayValue: String
        get() = displayNewValue?.trim()?.takeIf { it.isNotEmpty() } ?: safeNewValueString
}

data class ClarificationSessionResponse(
    @SerializedName("status")
    val status: String? = null,

    @SerializedName("sessionId")
    val sessionId: String? = null,

    @SerializedName("sessionStatus")
    val sessionStatus: String? = null,

    @SerializedName("clarificationNeeded")
    val clarificationNeeded: Boolean = false,

    @SerializedName("readyForRecommendations")
    val readyForRecommendations: Boolean = false,

    @SerializedName("canCompleteEarly")
    val canCompleteEarly: Boolean = false,

    @SerializedName("stepNumber")
    val stepNumber: Int = 1,

    @SerializedName("maxQuestionsCap")
    val maxQuestionsCap: Int = 4,

    @SerializedName("expiresAt")
    val expiresAt: String? = null,

    @SerializedName("originalRequirement")
    val originalRequirement: String? = null,

    @SerializedName("interpretedRequirement")
    val interpretedRequirement: InterpretedRequirement? = null,

    @SerializedName("profileSummary")
    val profileSummary: RecommendationProfileSummary? = null,

    @SerializedName("currentQuestion")
    val currentQuestion: ClarificationQuestion? = null,

    @SerializedName("answers")
    val answers: List<ClarificationAnswerRecord>? = null,

    @SerializedName("temporaryOverrides")
    val temporaryOverrides: Map<String, Any>? = null,

    @SerializedName("profileSaveCandidates")
    val profileSaveCandidates: List<ProfileSaveCandidate>? = null,

    @SerializedName("code")
    val code: String? = null,

    @SerializedName("message")
    val message: String? = null
) {
    val safeAnswers: List<ClarificationAnswerRecord> get() = answers ?: emptyList()
    val safeSaveCandidates: List<ProfileSaveCandidate> get() = profileSaveCandidates ?: emptyList()
}

data class CompletedClarificationMeta(
    @SerializedName("sessionId")
    val sessionId: String? = null,

    @SerializedName("originalRequirement")
    val originalRequirement: String? = null,

    @SerializedName("answers")
    val answers: List<ClarificationAnswerRecord>? = null,

    @SerializedName("profileSaveCandidates")
    val profileSaveCandidates: List<ProfileSaveCandidate>? = null
) {
    val safeAnswers: List<ClarificationAnswerRecord> get() = answers ?: emptyList()
    val safeSaveCandidates: List<ProfileSaveCandidate> get() = profileSaveCandidates ?: emptyList()
}

data class ClarifyAnswerRequest(
    @SerializedName("sessionId")
    val sessionId: String,

    @SerializedName("questionId")
    val questionId: String,

    @SerializedName("selectedOptionId")
    val selectedOptionId: String? = null,

    @SerializedName("selectedValue")
    val selectedValue: String? = null,

    @SerializedName("freeText")
    val freeText: String? = null,

    @SerializedName("skipped")
    val skipped: Boolean = false,

    @SerializedName("allowEdit")
    val allowEdit: Boolean = true
)

data class ClarifyCompleteRequest(
    @SerializedName("sessionId")
    val sessionId: String,

    @SerializedName("limit")
    val limit: Int? = 25,

    @SerializedName("useRag")
    val useRag: Boolean? = true
)

/**
 * Pure helper applying confirmed non-blank clarification answers onto an existing User object
 * without ever writing skipped, uncertain ("Not sure", "Unknown"), or blank values over saved profile data.
 */
fun mergeClarificationCandidatesIntoUser(
    currentUser: User,
    candidates: List<ProfileSaveCandidate>
): User? {
    var updated = currentUser
    var changed = false

    fun isSafeNonBlank(raw: String?): Boolean {
        val clean = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        return !clean.equals("unknown", ignoreCase = true) &&
            !clean.equals("not sure", ignoreCase = true) &&
            !clean.equals("skipped", ignoreCase = true) &&
            !clean.equals("__NOT_SURE__", ignoreCase = true) &&
            !clean.equals("__OTHER__", ignoreCase = true)
    }

    for (candidate in candidates) {
        val valStr = candidate.safeNewValueString
        when (candidate.safeField) {
            "occupation" -> if (isSafeNonBlank(valStr) && valStr != updated.occupation) {
                updated = updated.copy(occupation = valStr)
                changed = true
            }
            "businessType" -> if (isSafeNonBlank(valStr) && valStr != updated.businessType) {
                updated = updated.copy(businessType = valStr)
                changed = true
            }
            "purpose" -> if (isSafeNonBlank(valStr) && valStr != updated.purpose) {
                updated = updated.copy(purpose = valStr)
                changed = true
            }
            "state" -> if (isSafeNonBlank(valStr) && valStr != updated.state) {
                updated = updated.copy(state = valStr)
                changed = true
            }
            "areaType" -> if (isSafeNonBlank(valStr) && valStr != updated.areaType) {
                updated = updated.copy(areaType = valStr)
                changed = true
            }
            "educationLevel" -> if (isSafeNonBlank(valStr) && valStr != updated.educationLevel) {
                updated = updated.copy(educationLevel = valStr)
                changed = true
            }
            "annualFamilyIncome" -> {
                val parsed = valStr.toDoubleOrNull()?.toInt()?.takeIf { it >= 0 }
                if (parsed != null && parsed != updated.annualFamilyIncome) {
                    updated = updated.copy(annualFamilyIncome = parsed)
                    changed = true
                }
            }
        }
    }

    return if (changed) updated else null
}
