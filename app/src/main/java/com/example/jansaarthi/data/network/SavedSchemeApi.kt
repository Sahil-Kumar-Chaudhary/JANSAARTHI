package com.example.jansaarthi.data.network

import com.example.jansaarthi.data.model.DeleteSavedSchemeResponse
import com.example.jansaarthi.data.model.SaveSchemeMutationResponse
import com.example.jansaarthi.data.model.SaveSchemeRequest
import com.example.jansaarthi.data.model.SavedSchemesListResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Retrofit endpoints for user-specific Saved Schemes persistence.
 */
interface SavedSchemeApi {

    @GET("/api/saved-schemes")
    suspend fun getSavedSchemes(
        @Header("Authorization") token: String,
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 100
    ): Response<SavedSchemesListResponse>

    @POST("/api/saved-schemes")
    suspend fun saveScheme(
        @Header("Authorization") token: String,
        @Body request: SaveSchemeRequest
    ): Response<SaveSchemeMutationResponse>

    @DELETE("/api/saved-schemes/{schemeId}")
    suspend fun removeSavedScheme(
        @Header("Authorization") token: String,
        @Path("schemeId") schemeId: String
    ): Response<DeleteSavedSchemeResponse>
}
