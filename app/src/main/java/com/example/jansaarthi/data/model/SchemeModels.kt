package com.example.jansaarthi.data.model

import com.google.gson.annotations.SerializedName

/**
 * Genuine categories and state filters verified against the JANSAARTHI scheme database.
 */
object SchemeFilterConstants {
    const val ALL_CATEGORIES = "All"
    const val ALL_GOVERNMENT_LEVELS = "All"

    val categories: List<String> = listOf(
        ALL_CATEGORIES,
        "Business & Entrepreneurship",
        "Agriculture, Rural & Environment",
        "Education & Learning",
        "Skills & Employment",
        "Social Welfare & Empowerment",
        "Banking, Financial Services and Insurance",
        "Utility & Sanitation",
        "Women and Child",
        "Housing & Shelter",
        "Health & Wellness",
        "Travel & Tourism"
    )

    val governmentLevels: List<String> = listOf(
        ALL_GOVERNMENT_LEVELS,
        "Central",
        "State"
    )

    // States currently represented in the 100-scheme database
    val defaultStates: List<String> = listOf(
        "Assam",
        "Gujarat",
        "Haryana",
        "Jharkhand",
        "Kerala",
        "Madhya Pradesh",
        "Sikkim",
        "Tamil Nadu"
    )
}

data class SchemeDataCompleteness(
    @SerializedName("hasVerifiedEligibility")
    val hasVerifiedEligibility: Boolean = false,

    @SerializedName("hasVerifiedBenefits")
    val hasVerifiedBenefits: Boolean = false,

    @SerializedName("hasVerifiedDocuments")
    val hasVerifiedDocuments: Boolean = false,

    @SerializedName("hasVerifiedApplicationProcess")
    val hasVerifiedApplicationProcess: Boolean = false,

    @SerializedName("hasOfficialApplicationUrl")
    val hasOfficialApplicationUrl: Boolean = false,

    @SerializedName("hasVerifiedStatus")
    val hasVerifiedStatus: Boolean = false,

    @SerializedName("hasTraceableOfficialSource")
    val hasTraceableOfficialSource: Boolean = false
)

data class SchemeAgeCriteria(
    @SerializedName("minAge")
    val minAge: Int? = null,

    @SerializedName("maxAge")
    val maxAge: Int? = null,

    @SerializedName("description")
    val description: String? = null
)

data class SchemeIncomeCriteria(
    @SerializedName("maxIncome")
    val maxIncome: Double? = null,

    @SerializedName("currency")
    val currency: String? = "INR",

    @SerializedName("description")
    val description: String? = null
)

/**
 * Full Scheme model matching MongoDB-backed GET /api/schemes and GET /api/schemes/:id responses.
 * Uses nullable properties safely so partial JSON records never trigger null-safety runtime crashes.
 */
data class SchemeRecord(
    @SerializedName("_id")
    val mongoId: String? = null,

    @SerializedName("schemeId")
    val schemeId: String? = null,

    @SerializedName("id")
    val idAlias: String? = null,

    @SerializedName("schemeName")
    val schemeName: String? = null,

    @SerializedName("name")
    val nameAlias: String? = null,

    @SerializedName("shortDescription")
    val shortDescription: String? = null,

    @SerializedName("fullDescription")
    val fullDescription: String? = null,

    @SerializedName("category")
    val category: String? = null,

    @SerializedName("subcategory")
    val subcategory: String? = null,

    // Government Information
    @SerializedName("governmentLevel")
    val governmentLevel: String? = null,

    @SerializedName("ministry")
    val ministry: String? = null,

    @SerializedName("department")
    val department: String? = null,

    @SerializedName("applicableStates")
    val applicableStates: List<String>? = null,

    @SerializedName("implementingAgency")
    val implementingAgency: String? = null,

    // Beneficiary & Target Group Information (Separated from Eligibility)
    @SerializedName("targetGroupOrPurpose")
    val targetGroupOrPurpose: String? = null,

    @SerializedName("purpose")
    val purposeAlias: String? = null,

    @SerializedName("targetBeneficiaries")
    val targetBeneficiaries: List<String>? = null,

    @SerializedName("targetGroups")
    val targetGroups: List<String>? = null,

    @SerializedName("occupation")
    val occupation: List<String>? = null,

    @SerializedName("ageCriteria")
    val ageCriteria: SchemeAgeCriteria? = null,

    @SerializedName("incomeCriteria")
    val incomeCriteria: SchemeIncomeCriteria? = null,

    @SerializedName("socialCategoryCriteria")
    val socialCategoryCriteria: List<String>? = null,

    @SerializedName("geographicalCriteria")
    val geographicalCriteria: String? = null,

    // Benefits
    @SerializedName("benefitType")
    val benefitType: String? = null,

    @SerializedName("minimumBenefit")
    val minimumBenefit: Double? = null,

    @SerializedName("maximumBenefit")
    val maximumBenefit: Double? = null,

    @SerializedName("subsidyDetails")
    val subsidyDetails: String? = null,

    @SerializedName("loanDetails")
    val loanDetails: String? = null,

    @SerializedName("interestDetails")
    val interestDetails: String? = null,

    @SerializedName("otherBenefits")
    val otherBenefits: List<String>? = null,

    // Application & Official Eligibility Information
    @SerializedName("requiredDocuments")
    val requiredDocuments: List<String>? = null,

    @SerializedName("eligibilityCriteria")
    val eligibilityCriteria: List<String>? = null,

    @SerializedName("eligibilityVerificationStatus")
    val eligibilityVerificationStatus: String? = null,

    @SerializedName("applicationProcess")
    val applicationProcess: String? = null,

    @SerializedName("officialApplicationUrl")
    val officialApplicationUrl: String? = null,

    @SerializedName("officialGuidelinesUrl")
    val officialGuidelinesUrl: String? = null,

    // Verification, Lifecycle & Source Traceability
    @SerializedName("schemeStatus")
    val schemeStatus: String? = null,

    @SerializedName("applicationStatus")
    val applicationStatus: String? = null,

    @SerializedName("verificationStatus")
    val verificationStatus: String? = null,

    @SerializedName("sourcePlatform")
    val sourcePlatform: String? = null,

    @SerializedName("catalogueSource")
    val catalogueSource: String? = null,

    @SerializedName("sourceName")
    val sourceName: String? = null,

    @SerializedName("sourceUrl")
    val sourceUrl: String? = null,

    @SerializedName("lastUpdatedAt")
    val lastUpdatedAt: String? = null,

    @SerializedName("lastVerifiedAt")
    val lastVerifiedAt: String? = null,

    @SerializedName("updatedAt")
    val updatedAt: String? = null,

    @SerializedName("dataCompleteness")
    val dataCompleteness: SchemeDataCompleteness? = null,

    @SerializedName("schemeLaunchDate")
    val schemeLaunchDate: String? = null,

    @SerializedName("dataStatus")
    val dataStatus: String? = null,

    @SerializedName("embeddingId")
    val embeddingId: String? = null
) {
    /** Canonical Scheme ID such as SCH001, preferred over internal Mongo ObjectId. */
    val canonicalId: String
        get() = schemeId?.takeIf { it.isNotBlank() }
            ?: idAlias?.takeIf { it.isNotBlank() }
            ?: mongoId.orEmpty()

    val displayName: String
        get() = schemeName?.takeIf { it.isNotBlank() }
            ?: nameAlias?.takeIf { it.isNotBlank() }
            ?: "Unnamed Scheme"

    val displayCategory: String
        get() = category?.takeIf { it.isNotBlank() } ?: "Uncategorized"

    val resolvedGovernmentLevel: String
        get() = governmentLevel?.takeIf { it.isNotBlank() } ?: "unknown"

    val resolvedSchemeStatus: String
        get() = schemeStatus?.takeIf { it.isNotBlank() } ?: "unknown"

    val resolvedApplicationStatus: String
        get() = applicationStatus?.takeIf { it.isNotBlank() } ?: "unknown"

    val resolvedVerificationStatus: String
        get() = verificationStatus?.takeIf { it.isNotBlank() } ?: "Unverified"

    val resolvedEligibilityStatus: String
        get() = eligibilityVerificationStatus?.takeIf { it.isNotBlank() } ?: "Unverified"

    val resolvedTargetGroup: String?
        get() = targetGroupOrPurpose?.takeIf { it.isNotBlank() }
            ?: targetGroups?.firstOrNull { it.isNotBlank() }
            ?: targetBeneficiaries?.firstOrNull { it.isNotBlank() }
            ?: purposeAlias?.takeIf { it.isNotBlank() }

    val safeApplicableStates: List<String>
        get() = applicableStates.orEmpty().filter { it.isNotBlank() }

    val safeEligibilityCriteria: List<String>
        get() = eligibilityCriteria.orEmpty()
            .filter { it.isNotBlank() && !it.trim().startsWith("Target:", ignoreCase = true) }

    val safeRequiredDocuments: List<String>
        get() = requiredDocuments.orEmpty().filter { it.isNotBlank() }

    val hasAnyFinancialBenefit: Boolean
        get() = !benefitType.isNullOrBlank() ||
            minimumBenefit != null ||
            maximumBenefit != null ||
            !subsidyDetails.isNullOrBlank() ||
            !loanDetails.isNullOrBlank() ||
            !interestDetails.isNullOrBlank() ||
            otherBenefits.orEmpty().any { it.isNotBlank() }
}

data class SchemeListResponse(
    @SerializedName("status")
    val status: String? = null,

    @SerializedName("total")
    val total: Int = 0,

    @SerializedName("page")
    val page: Int = 1,

    @SerializedName("limit")
    val limit: Int = 10,

    @SerializedName("totalPages")
    val totalPages: Int = 1,

    @SerializedName("data")
    val data: List<SchemeRecord>? = null,

    @SerializedName("code")
    val code: String? = null,

    @SerializedName("message")
    val message: String? = null
)

data class SchemeDetailResponse(
    @SerializedName("status")
    val status: String? = null,

    @SerializedName("data")
    val data: SchemeRecord? = null,

    @SerializedName("code")
    val code: String? = null,

    @SerializedName("message")
    val message: String? = null
)
