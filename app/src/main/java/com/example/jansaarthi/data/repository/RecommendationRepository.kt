package com.example.jansaarthi.data.repository

import com.example.jansaarthi.App
import com.example.jansaarthi.data.model.ClarificationSessionResponse
import com.example.jansaarthi.data.model.ClarifyAnswerRequest
import com.example.jansaarthi.data.model.ClarifyCompleteRequest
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
class ClarificationSessionExpiredException(message: String) : Exception(message)
class ClarificationForbiddenException(message: String) : Exception(message)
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

    private val _pendingClarificationSeed = MutableStateFlow<RecommendationRequest?>(null)
    val pendingClarificationSeed: StateFlow<RecommendationRequest?> = _pendingClarificationSeed.asStateFlow()

    private val _activeClarificationSession = MutableStateFlow<ClarificationSessionResponse?>(null)
    val activeClarificationSession: StateFlow<ClarificationSessionResponse?> = _activeClarificationSession.asStateFlow()

    private val _preloadedRecommendationResponse = MutableStateFlow<RecommendationResponse?>(null)
    val preloadedRecommendationResponse: StateFlow<RecommendationResponse?> = _preloadedRecommendationResponse.asStateFlow()

    private val _editClarificationSessionId = MutableStateFlow<String?>(null)
    val editClarificationSessionId: StateFlow<String?> = _editClarificationSessionId.asStateFlow()

    fun setPendingRequest(request: RecommendationRequest?) {
        _pendingRequest.value = request?.sanitized()
    }

    fun clearPendingRequest() {
        _pendingRequest.value = null
    }

    fun setPendingClarificationSeed(request: RecommendationRequest?) {
        _pendingClarificationSeed.value = (request ?: RecommendationRequest()).sanitized()
        _editClarificationSessionId.value = null
        _preloadedRecommendationResponse.value = null
    }

    fun setEditClarificationSessionId(sessionId: String?) {
        _editClarificationSessionId.value = sessionId?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun setPreloadedRecommendationResponse(response: RecommendationResponse?) {
        _preloadedRecommendationResponse.value = response
    }

    fun clearClarificationSession() {
        _activeClarificationSession.value = null
        _pendingClarificationSeed.value = null
        _preloadedRecommendationResponse.value = null
        _editClarificationSessionId.value = null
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
     * Starts a server-backed adaptive clarification session using the authenticated user's profile
     * merged temporarily with optional request seeds.
     */
    suspend fun startClarification(
        request: RecommendationRequest = RecommendationRequest()
    ): Result<ClarificationSessionResponse> = executeApiCall { bearerToken ->
        activeApi.startClarification(
            token = bearerToken,
            request = request.sanitized()
        )
    }.onSuccess { session ->
        _activeClarificationSession.value = session
    }

    suspend fun submitClarificationAnswer(
        request: ClarifyAnswerRequest
    ): Result<ClarificationSessionResponse> = executeApiCall { bearerToken ->
        activeApi.submitClarificationAnswer(
            token = bearerToken,
            request = request
        )
    }.onSuccess { session ->
        _activeClarificationSession.value = session
    }

    suspend fun getClarificationSession(
        sessionId: String
    ): Result<ClarificationSessionResponse> = executeApiCall { bearerToken ->
        activeApi.getClarificationSession(
            token = bearerToken,
            sessionId = sessionId.trim()
        )
    }.onSuccess { session ->
        _activeClarificationSession.value = session
    }

    suspend fun completeClarification(
        sessionId: String,
        limit: Int = 25,
        useRag: Boolean = true
    ): Result<RecommendationResponse> = executeApiCall { bearerToken ->
        activeApi.completeClarification(
            token = bearerToken,
            request = ClarifyCompleteRequest(
                sessionId = sessionId.trim(),
                limit = limit.coerceIn(1, 25),
                useRag = useRag
            )
        )
    }.onSuccess { recResponse ->
        _preloadedRecommendationResponse.value = recResponse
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
    ): Result<RecommendationResponse> = executeApiCall(block)

    private suspend fun <T> executeApiCall(
        block: suspend (bearerToken: String) -> Response<T>
    ): Result<T> = withContext(ioDispatcher) {
        val rawToken = try {
            tokenProvider()?.trim()
        } catch (_: Exception) {
            null
        }

        if (rawToken.isNullOrEmpty()) {
            return@withContext Result.failure(
                RecommendationAuthException("Authentication required. Please log in to continue.")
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
                            "Received an empty response from JANSAARTHI server."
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
                        serverMessage ?: "Invalid recommendation or clarification input."
                    )
                    401 -> RecommendationAuthException(
                        serverMessage ?: "Your session has expired. Please log in again."
                    )
                    403 -> ClarificationForbiddenException(
                        serverMessage ?: "You do not have permission to access this clarification session."
                    )
                    404 -> RecommendationNotFoundException(
                        serverMessage ?: "Requested session or user profile could not be found."
                    )
                    410 -> ClarificationSessionExpiredException(
                        serverMessage ?: "Clarification session expired. Please start a new clarification."
                    )
                    503 -> RecommendationServiceException(
                        503,
                        serverMessage ?: "Recommendation service database is temporarily unavailable. Please retry shortly."
                    )
                    in 500..599 -> RecommendationServiceException(
                        code,
                        serverMessage ?: "Server error (HTTP $code). Please retry shortly."
                    )
                    else -> RecommendationServiceException(
                        code,
                        serverMessage ?: "Unexpected server error (HTTP $code)."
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
