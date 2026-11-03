package com.example.jansaarthi.data.network

import com.example.jansaarthi.data.model.RecommendationRequest
import com.example.jansaarthi.data.model.RecommendationResponse
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query

/**
 * Retrofit API contract for JANSAARTHI's Milestone 3A explainable recommendation endpoints.
 * Strictly authenticated via JWT Bearer token; never sends userId or mobile identifiers.
 */
interface RecommendationApi {

    @GET("/api/recommendations")
    suspend fun getRecommendations(
        @Header("Authorization") token: String,
        @Query("requirement") requirement: String? = null,
        @Query("purpose") purpose: String? = null,
        @Query("category") category: String? = null,
        @Query("limit") limit: Int? = null,
        @Query("useRag") useRag: Boolean? = null
    ): Response<RecommendationResponse>

    @POST("/api/recommendations")
    suspend fun postRecommendations(
        @Header("Authorization") token: String,
        @Body request: RecommendationRequest
    ): Response<RecommendationResponse>
}
