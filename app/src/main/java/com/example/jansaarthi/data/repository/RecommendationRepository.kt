package com.example.jansaarthi.data.repository

import com.example.jansaarthi.App
import com.example.jansaarthi.data.model.RecommendationRequest
import com.example.jansaarthi.data.model.RecommendationResponse
import com.example.jansaarthi.data.network.RecommendationApi
import com.example.jansaarthi.data.network.RetrofitClient
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import retrofit2.Response
import java.io.IOException

class RecommendationAuthException(message: String) : Exception(message)
class RecommendationValidationException(message: String) : Exception(message)
class RecommendationNotFoundException(message: String) : Exception(message)
class RecommendationServiceException(val httpCode: Int, message: String) : Exception(message)

/**
 * Coordinates authenticated recommendation queries against GET and POST /api/recommendations
 * and holds transient navigation-scoped request overrides in memory without mutating MongoDB profile state.
 */
class RecommendationRepository(
    private val api: RecommendationApi? = null,
    private val tokenProvider: () -> String? = { App.instance.tokenManager.getToken() },
    private val gson: Gson = Gson(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val activeApi: RecommendationApi
        get() = api ?: RetrofitClient.recommendationApi

    private val _pendingRequest = MutableStateFlow<RecommendationRequest?>(null)
    val pendingRequest: StateFlow<RecommendationRequest?> = _pendingRequest.asStateFlow()

    fun setPendingRequest(request: RecommendationRequest?) {
        _pendingRequest.value = request?.sanitized()
    }

    fun clearPendingRequest() {
        _pendingRequest.value = null
    }

    suspend fun getRecommendations(
        requirement: String? = null,
        purpose: String? = null,
        category: String? = null,
        limit: Int? = null,
        useRag: Boolean? = null
    ): Result<RecommendationResponse> = executeAuthenticatedCall { bearerToken ->
        activeApi.getRecommendations(
            token = bearerToken,
            requirement = requirement?.trim()?.takeIf { it.isNotEmpty() },
            purpose = purpose?.trim()?.takeIf { it.isNotEmpty() },
            category = category?.trim()?.takeIf { it.isNotEmpty() },
            limit = limit?.coerceIn(1, 25),
            useRag = useRag
        )
    }

    suspend fun postRecommendations(
        request: RecommendationRequest
    ): Result<RecommendationResponse> = executeAuthenticatedCall { bearerToken ->
        activeApi.postRecommendations(
            token = bearerToken,
            request = request.sanitized()
        )
    }

    /**
     * Fetches recommendations using the saved profile when no transient overrides are supplied (GET),
     * or sends explicit transient requirement/context fields cleanly via POST /api/recommendations.
     */
    suspend fun fetchRecommendations(
        request: RecommendationRequest? = null
    ): Result<RecommendationResponse> {
        val clean = request?.sanitized()
        return if (clean == null || !clean.hasPostOnlyOverrides()) {
            getRecommendations(
                requirement = clean?.requirement,
                purpose = clean?.purpose,
                category = clean?.category,
                limit = clean?.limit,
                useRag = clean?.useRag
            )
        } else {
            postRecommendations(clean)
        }
    }

    private suspend fun executeAuthenticatedCall(
        block: suspend (bearerToken: String) -> Response<RecommendationResponse>
    ): Result<RecommendationResponse> = withContext(ioDispatcher) {
        val rawToken = try {
            tokenProvider()?.trim()
        } catch (_: Exception) {
            null
        }

        if (rawToken.isNullOrEmpty()) {
            return@withContext Result.failure(
                RecommendationAuthException("Authentication required. Please log in to view personalized recommendations.")
            )
        }

        try {
            val response = block("Bearer $rawToken")
            if (response.isSuccessful) {
                val body = response.body()
                if (body != null) {
                    Result.success(body)
                } else {
                    Result.failure(
                        RecommendationServiceException(
                            response.code(),
                            "Received an empty recommendation response from server."
                        )
                    )
                }
            } else {
                val code = response.code()
                val errorBodyStr = response.errorBody()?.string()
                val parsed = try {
                    if (!errorBodyStr.isNullOrBlank()) {
                        gson.fromJson(errorBodyStr, RecommendationResponse::class.java)
                    } else null
                } catch (_: Exception) {
                    null
                }
                val serverMessage = parsed?.message?.trim()?.takeIf { it.isNotEmpty() }

                val exception: Exception = when (code) {
                    400 -> RecommendationValidationException(
                        serverMessage ?: "Invalid recommendation query or profile inputs."
                    )
                    401 -> RecommendationAuthException(
                        serverMessage ?: "Your session has expired. Please log in again."
                    )
                    404 -> RecommendationNotFoundException(
                        serverMessage ?: "Authenticated user profile could not be found."
                    )
                    503 -> RecommendationServiceException(
                        503,
                        serverMessage ?: "Recommendation service database is temporarily unavailable. Please retry shortly."
                    )
                    in 500..599 -> RecommendationServiceException(
                        code,
                        serverMessage ?: "Failed to generate scheme recommendations (HTTP $code). Please retry."
                    )
                    else -> RecommendationServiceException(
                        code,
                        serverMessage ?: "Unexpected error loading recommendations (HTTP $code)."
                    )
                }
                Result.failure(exception)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Result.failure(
                IOException("Unable to reach JANSAARTHI server. Please check your internet connection.", e)
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
