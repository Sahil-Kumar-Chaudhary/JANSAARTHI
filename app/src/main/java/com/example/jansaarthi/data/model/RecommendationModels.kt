package com.example.jansaarthi.data.model

import com.google.gson.annotations.SerializedName

/**
 * Request payload for POST /api/recommendations.
 * Represents transient query & context overrides for the current recommendation request only;
 * must NEVER carry caller-supplied `userId` or `mobile` identifiers (enforced server-side via JWT).
 */
data class RecommendationRequest(
    @SerializedName("requirement")
    val requirement: String? = null,

    @SerializedName("purpose")
    val purpose: String? = null,

    @SerializedName("occupation")
    val occupation: String? = null,

    @SerializedName("businessType")
    val businessType: String? = null,

    @SerializedName("businessRegistrationStatus")
    val businessRegistrationStatus: String? = null,

    @SerializedName("state")
    val state: String? = null,

    @SerializedName("district")
    val district: String? = null,

    @SerializedName("category")
    val category: String? = null,

    @SerializedName("educationLevel")
    val educationLevel: String? = null,

    @SerializedName("areaType")
    val areaType: String? = null,

    @SerializedName("scCategory")
    val scCategory: String? = null,

    @SerializedName("gender")
    val gender: String? = null,

    @SerializedName("age")
    val age: Int? = null,

    @SerializedName("annualFamilyIncome")
    val annualFamilyIncome: Double? = null,

    @SerializedName("requestedAmount")
    val requestedAmount: Double? = null,

    @SerializedName("projectCost")
    val projectCost: Double? = null,

    @SerializedName("limit")
    val limit: Int? = null,

    @SerializedName("useRag")
    val useRag: Boolean? = null
) {
    fun hasPostOnlyOverrides(): Boolean {
        return !occupation.isNullOrBlank() ||
            !businessType.isNullOrBlank() ||
            !businessRegistrationStatus.isNullOrBlank() ||
            !state.isNullOrBlank() ||
            !district.isNullOrBlank() ||
            !educationLevel.isNullOrBlank() ||
            !areaType.isNullOrBlank() ||
            !scCategory.isNullOrBlank() ||
            !gender.isNullOrBlank() ||
            age != null ||
            annualFamilyIncome != null ||
            requestedAmount != null ||
            projectCost != null
    }

    fun sanitized(): RecommendationRequest {
        fun cleanStr(v: String?): String? = v?.trim()?.takeIf { it.isNotEmpty() }
        fun cleanInt(v: Int?): Int? = v?.takeIf { it >= 0 }
        fun cleanDouble(v: Double?): Double? = v?.takeIf { it.isFinite() && it >= 0.0 }

        return copy(
            requirement = cleanStr(requirement),
            purpose = cleanStr(purpose),
            occupation = cleanStr(occupation),
            businessType = cleanStr(businessType),
            businessRegistrationStatus = cleanStr(businessRegistrationStatus),
            state = cleanStr(state),
            district = cleanStr(district),
            category = cleanStr(category),
            educationLevel = cleanStr(educationLevel),
            areaType = cleanStr(areaType),
            scCategory = cleanStr(scCategory),
            gender = cleanStr(gender),
            age = cleanInt(age),
            annualFamilyIncome = cleanDouble(annualFamilyIncome),
            requestedAmount = cleanDouble(requestedAmount),
            projectCost = cleanDouble(projectCost),
            limit = limit?.coerceIn(1, 25)
        )
    }
}

data class RecommendationResponse(
    @SerializedName("status")
    val status: String? = null,

    @SerializedName("generatedAt")
    val generatedAt: String? = null,

    @SerializedName("disclaimer")
    val disclaimer: String? = null,

    @SerializedName("profileSummary")
    val profileSummary: RecommendationProfileSummary? = null,

    @SerializedName("interpretedRequirement")
    val interpretedRequirement: InterpretedRequirement? = null,

    @SerializedName("totalRecommendations")
    val totalRecommendations: Int? = null,

    @SerializedName("emptyReason")
    val emptyReason: String? = null,

    @SerializedName("recommendations")
    val recommendations: List<RecommendationItem>? = null,

    @SerializedName("clarificationSession")
    val clarificationSession: CompletedClarificationMeta? = null,

    // Optional error payload fields
    @SerializedName("code")
    val code: String? = null,

    @SerializedName("message")
    val message: String? = null
) {
    val safeRecommendations: List<RecommendationItem>
        get() = recommendations ?: emptyList()

    val resolvedTotal: Int
        get() = totalRecommendations ?: safeRecommendations.size
}

data class RecommendationProfileSummary(
    @SerializedName("availableFields")
    val availableFields: List<String>? = null,

    @SerializedName("missingFields")
    val missingFields: List<String>? = null,

    @SerializedName("state")
    val state: String? = null,

    @SerializedName("district")
    val district: String? = null,

    @SerializedName("occupation")
    val occupation: String? = null,

    @SerializedName("businessType")
    val businessType: String? = null,

    @SerializedName("purpose")
    val purpose: String? = null,

    @SerializedName("educationLevel")
    val educationLevel: String? = null,

    @SerializedName("areaType")
    val areaType: String? = null,

    @SerializedName("socialCategoryProvided")
    val socialCategoryProvided: Boolean? = null,

    @SerializedName("incomeProvided")
    val incomeProvided: Boolean? = null,

    @SerializedName("ageProvided")
    val ageProvided: Boolean? = null
) {
    val safeAvailableFields: List<String>
        get() = availableFields?.filter { it.isNotBlank() } ?: emptyList()

    val safeMissingFields: List<String>
        get() = missingFields?.filter { it.isNotBlank() } ?: emptyList()
}

data class InterpretedRequirement(
    @SerializedName("effectiveQuery")
    val effectiveQuery: String? = null,

    @SerializedName("source")
    val source: String? = null,

    @SerializedName("detectedIntents")
    val detectedIntents: List<String>? = null,

    @SerializedName("targetCategories")
    val targetCategories: List<String>? = null,

    @SerializedName("ragStatus")
    val ragStatus: String? = null
) {
    val safeDetectedIntents: List<String>
        get() = detectedIntents?.filter { it.isNotBlank() } ?: emptyList()

    val safeTargetCategories: List<String>
        get() = targetCategories?.filter { it.isNotBlank() } ?: emptyList()
}

data class RecommendationItem(
    @SerializedName("schemeId")
    val schemeId: String? = null,

    @SerializedName("schemeName")
    val schemeName: String? = null,

    @SerializedName("category")
    val category: String? = null,

    @SerializedName("subcategory")
    val subcategory: String? = null,

    @SerializedName("ministry")
    val ministry: String? = null,

    @SerializedName("department")
    val department: String? = null,

    @SerializedName("governmentLevel")
    val governmentLevel: String? = null,

    @SerializedName("applicableStates")
    val applicableStates: List<String>? = null,

    @SerializedName("relevantDescription")
    val relevantDescription: String? = null,

    @SerializedName("targetGroupOrPurpose")
    val targetGroupOrPurpose: String? = null,

    @SerializedName("relevanceClassification")
    val relevanceClassification: String? = null,

    @SerializedName("reasons")
    val reasons: List<String>? = null,

    @SerializedName("matchingProfileFactors")
    val matchingProfileFactors: List<MatchingProfileFactor>? = null,

    @SerializedName("missingInformation")
    val missingInformation: List<String>? = null,

    @SerializedName("occupationAssessment")
    val occupationAssessment: OccupationAssessment? = null,

    @SerializedName("eligibilityStatus")
    val eligibilityStatus: String? = null,

    @SerializedName("eligibilityAssessment")
    val eligibilityAssessment: EligibilityAssessment? = null,

    @SerializedName("verificationStatus")
    val verificationStatus: String? = null,

    @SerializedName("schemeStatus")
    val schemeStatus: String? = null,

    @SerializedName("applicationStatus")
    val applicationStatus: String? = null,

    @SerializedName("sourceMetadata")
    val sourceMetadata: RecommendationSourceMetadata? = null
) {
    val canonicalId: String
        get() = schemeId?.trim().orEmpty()

    val displayName: String
        get() = schemeName?.trim()?.takeIf { it.isNotEmpty() } ?: "Unnamed Scheme"

    val resolvedCategory: String
        get() = category?.trim()?.takeIf { it.isNotEmpty() } ?: "Uncategorized"

    val resolvedGovernmentLevel: String
        get() = governmentLevel?.trim()?.takeIf { it.isNotEmpty() } ?: "unknown"

    val resolvedRelevanceClassification: String
        get() = relevanceClassification?.trim()?.takeIf { it.isNotEmpty() } ?: "Insufficient information"

    val resolvedEligibilityStatus: String
        get() = eligibilityAssessment?.status?.trim()?.takeIf { it.isNotEmpty() }
            ?: eligibilityStatus?.trim()?.takeIf { it.isNotEmpty() }
            ?: "Not yet assessed"

    val resolvedVerificationStatus: String
        get() = verificationStatus?.trim()?.takeIf { it.isNotEmpty() } ?: "Unverified"

    val resolvedSchemeStatus: String
        get() = schemeStatus?.trim()?.takeIf { it.isNotEmpty() } ?: "unknown"

    val resolvedApplicationStatus: String
        get() = applicationStatus?.trim()?.takeIf { it.isNotEmpty() } ?: "unknown"

    val safeApplicableStates: List<String>
        get() = applicableStates?.filter { it.isNotBlank() } ?: emptyList()

    val safeReasons: List<String>
        get() = reasons?.filter { it.isNotBlank() } ?: emptyList()

    val safeMatchingProfileFactors: List<MatchingProfileFactor>
        get() = matchingProfileFactors ?: emptyList()

    val safeMissingInformation: List<String>
        get() = missingInformation?.filter { it.isNotBlank() } ?: emptyList()
}

data class MatchingProfileFactor(
    @SerializedName("field")
    val field: String? = null,

    @SerializedName("value")
    val value: String? = null,

    @SerializedName("detail")
    val detail: String? = null
)

data class OccupationAssessment(
    @SerializedName("status")
    val status: String? = null,

    @SerializedName("clarificationRequired")
    val clarificationRequired: Boolean? = null,

    @SerializedName("userOccupation")
    val userOccupation: String? = null,

    @SerializedName("userBusinessType")
    val userBusinessType: String? = null,

    @SerializedName("schemeRecordedTarget")
    val schemeRecordedTarget: String? = null,

    @SerializedName("summary")
    val summary: String? = null
) {
    val needsClarification: Boolean
        get() = clarificationRequired == true ||
            status.equals("Clarification required", ignoreCase = true) ||
            status.equals("Ambiguous occupation", ignoreCase = true)
}

data class EligibilityAssessment(
    @SerializedName("status")
    val status: String? = null,

    @SerializedName("isVerified")
    val isVerified: Boolean? = null,

    @SerializedName("summary")
    val summary: String? = null,

    @SerializedName("evaluatedCriteria")
    val evaluatedCriteria: List<String>? = null,

    @SerializedName("pendingCriteria")
    val pendingCriteria: List<String>? = null
) {
    val safeEvaluatedCriteria: List<String>
        get() = evaluatedCriteria?.filter { it.isNotBlank() } ?: emptyList()

    val safePendingCriteria: List<String>
        get() = pendingCriteria?.filter { it.isNotBlank() } ?: emptyList()

    val isOfficiallyVerified: Boolean
        get() = isVerified == true
}

data class RecommendationSourceMetadata(
    @SerializedName("catalogueSource")
    val catalogueSource: String? = null,

    @SerializedName("sourcePlatform")
    val sourcePlatform: String? = null,

    @SerializedName("sourceName")
    val sourceName: String? = null,

    @SerializedName("sourceUrl")
    val sourceUrl: String? = null,

    @SerializedName("officialApplicationUrl")
    val officialApplicationUrl: String? = null,

    @SerializedName("officialGuidelinesUrl")
    val officialGuidelinesUrl: String? = null,

    @SerializedName("dataCompleteness")
    val dataCompleteness: SchemeDataCompleteness? = null
)
