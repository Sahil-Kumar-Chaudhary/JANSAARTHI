package com.example.jansaarthi.data.model

import com.google.gson.annotations.SerializedName

/**
 * Request body for POST /api/saved-schemes.
 * Identifies only the canonical scheme ID; ownership is derived server-side from JWT.
 */
data class SaveSchemeRequest(
    @SerializedName("schemeId")
    val schemeId: String
)

data class SavedSchemeRecord(
    @SerializedName("schemeId")
    val schemeId: String? = null,

    @SerializedName("savedAt")
    val savedAt: String? = null,

    @SerializedName("isAvailable")
    val isAvailable: Boolean = true,

    @SerializedName("unavailableReason")
    val unavailableReason: String? = null,

    @SerializedName("scheme")
    val scheme: SchemeRecord? = null
) {
    val canonicalId: String
        get() = schemeId?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
            ?: scheme?.canonicalId?.trim()?.uppercase().orEmpty()

    val displayName: String
        get() = scheme?.displayName ?: canonicalId.ifBlank { "Unnamed Scheme" }
}

data class SavedSchemesListResponse(
    @SerializedName("status")
    val status: String? = null,

    @SerializedName("total")
    val total: Int = 0,

    @SerializedName("page")
    val page: Int = 1,

    @SerializedName("limit")
    val limit: Int = 50,

    @SerializedName("totalPages")
    val totalPages: Int = 1,

    @SerializedName("data")
    val data: List<SavedSchemeRecord>? = null,

    @SerializedName("code")
    val code: String? = null,

    @SerializedName("message")
    val message: String? = null
) {
    val safeData: List<SavedSchemeRecord>
        get() = data ?: emptyList()
}

data class SaveSchemeMutationResponse(
    @SerializedName("status")
    val status: String? = null,

    @SerializedName("message")
    val message: String? = null,

    @SerializedName("code")
    val code: String? = null,

    @SerializedName("data")
    val data: SavedSchemeRecord? = null
)

data class DeleteSavedSchemeData(
    @SerializedName("schemeId")
    val schemeId: String? = null
)

data class DeleteSavedSchemeResponse(
    @SerializedName("status")
    val status: String? = null,

    @SerializedName("message")
    val message: String? = null,

    @SerializedName("code")
    val code: String? = null,

    @SerializedName("data")
    val data: DeleteSavedSchemeData? = null
)
