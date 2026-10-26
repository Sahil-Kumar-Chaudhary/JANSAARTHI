package com.example.jansaarthi.data.network

import com.example.jansaarthi.data.model.SchemeDetailResponse
import com.example.jansaarthi.data.model.SchemeListResponse
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * Retrofit API interface for JANSAARTHI centralized government scheme endpoints.
 * Backed by MongoDB Atlas via Node.js/Express GET /api/schemes & GET /api/schemes/:id.
 */
interface SchemeApi {

    @GET("/api/schemes")
    suspend fun getSchemes(
        @Query("page") page: Int = 1,
        @Query("limit") limit: Int = 15,
        @Query("search") search: String? = null,
        @Query("category") category: String? = null,
        @Query("governmentLevel") governmentLevel: String? = null,
        @Query("state") state: String? = null,
        @Query("includeNational") includeNational: Boolean? = null,
        @Query("schemeStatus") schemeStatus: String? = null,
        @Query("sort") sort: String? = "id_asc"
    ): Response<SchemeListResponse>

    @GET("/api/schemes/{id}")
    suspend fun getSchemeById(
        @Path("id") id: String
    ): Response<SchemeDetailResponse>
}
