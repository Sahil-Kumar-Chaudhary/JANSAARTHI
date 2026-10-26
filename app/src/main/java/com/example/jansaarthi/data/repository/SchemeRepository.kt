package com.example.jansaarthi.data.repository

import com.example.jansaarthi.App
import com.example.jansaarthi.data.model.Scheme
import com.example.jansaarthi.data.model.SchemeDetailResponse
import com.example.jansaarthi.data.model.SchemeFilterConstants
import com.example.jansaarthi.data.model.SchemeListResponse
import com.example.jansaarthi.data.model.SchemeRecord
import com.example.jansaarthi.data.network.RetrofitClient
import com.example.jansaarthi.data.network.SchemeApi
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

class SchemeNotFoundException(message: String) : Exception(message)

class SchemeRepository(
    private val api: SchemeApi? = null,
    private val gson: Gson = Gson(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val activeApi: SchemeApi
        get() = api ?: RetrofitClient.schemeApi

    /**
     * Fetches paginated, filtered, and searchable schemes from GET /api/schemes.
     * Never injects an Active-only status filter or All-India fallback by default.
     */
    suspend fun getSchemes(
        page: Int = 1,
        limit: Int = 15,
        search: String? = null,
        category: String? = null,
        governmentLevel: String? = null,
        state: String? = null,
        includeNational: Boolean = false,
        schemeStatus: String? = null,
        sort: String? = "id_asc"
    ): Result<SchemeListResponse> = withContext(ioDispatcher) {
        val cleanPage = page.coerceAtLeast(1)
        val cleanLimit = limit.coerceIn(1, 100)
        val cleanSearch = search?.trim()?.takeIf { it.isNotEmpty() }
        val cleanCategory = category?.trim()?.takeIf {
            it.isNotEmpty() && !it.equals(SchemeFilterConstants.ALL_CATEGORIES, ignoreCase = true)
        }
        val cleanGovLevel = governmentLevel?.trim()?.takeIf {
            it.isNotEmpty() && !it.equals(SchemeFilterConstants.ALL_GOVERNMENT_LEVELS, ignoreCase = true)
        }
        val cleanState = state?.trim()?.takeIf {
            it.isNotEmpty() &&
                !it.equals("All", ignoreCase = true) &&
                !it.equals("All States", ignoreCase = true)
        }
        // Preserve backend includeNational semantics: only send when an explicit state filter is active
        val cleanIncludeNational = if (cleanState != null && includeNational) true else null
        val cleanStatus = schemeStatus?.trim()?.takeIf {
            it.isNotEmpty() && !it.equals("All", ignoreCase = true)
        }

        try {
            val response = activeApi.getSchemes(
                page = cleanPage,
                limit = cleanLimit,
                search = cleanSearch,
                category = cleanCategory,
                governmentLevel = cleanGovLevel,
                state = cleanState,
                includeNational = cleanIncludeNational,
                schemeStatus = cleanStatus,
                sort = sort
            )

            if (response.isSuccessful) {
                val body = response.body()
                if (body != null) {
                    Result.success(body)
                } else {
                    Result.failure(IllegalStateException("Received empty response from schemes service."))
                }
            } else {
                val code = response.code()
                val errorBodyStr = response.errorBody()?.string()
                val parsed = try {
                    if (!errorBodyStr.isNullOrEmpty()) gson.fromJson(errorBodyStr, SchemeListResponse::class.java) else null
                } catch (_: Exception) {
                    null
                }

                val message = when (code) {
                    503 -> parsed?.message ?: "Scheme database is currently unavailable. Please retry in a moment."
                    400 -> parsed?.message ?: "Invalid filter or query parameters."
                    else -> parsed?.message ?: "Failed to load schemes (HTTP $code). Please try again."
                }
                Result.failure(IOException(message))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Result.failure(IOException("Unable to reach JANSAARTHI server. Please verify your internet connection.", e))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Fetches single scheme details using canonical schemeId (e.g. SCH001) via GET /api/schemes/{id}.
     */
    suspend fun getSchemeById(schemeId: String): Result<SchemeRecord> = withContext(ioDispatcher) {
        val trimmedId = schemeId.trim()
        if (trimmedId.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Scheme identifier cannot be empty."))
        }

        try {
            val response = activeApi.getSchemeById(trimmedId)
            if (response.isSuccessful) {
                val scheme = response.body()?.data
                if (scheme != null) {
                    Result.success(scheme)
                } else {
                    Result.failure(SchemeNotFoundException("Scheme '$trimmedId' details were unavailable."))
                }
            } else {
                val code = response.code()
                val errorBodyStr = response.errorBody()?.string()
                val parsed = try {
                    if (!errorBodyStr.isNullOrEmpty()) gson.fromJson(errorBodyStr, SchemeDetailResponse::class.java) else null
                } catch (_: Exception) {
                    null
                }

                when (code) {
                    404 -> Result.failure(
                        SchemeNotFoundException(
                            parsed?.message ?: "Government scheme '$trimmedId' was not found in the database."
                        )
                    )
                    400 -> Result.failure(
                        IllegalArgumentException(parsed?.message ?: "Invalid scheme identifier '$trimmedId'.")
                    )
                    503 -> Result.failure(
                        IOException(parsed?.message ?: "Scheme database is currently unavailable. Please retry shortly.")
                    )
                    else -> Result.failure(
                        IOException(parsed?.message ?: "Failed to load scheme details (HTTP $code).")
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Result.failure(IOException("Network error connecting to JANSAARTHI server. Please try again.", e))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Retained solely for legacy recommendations API compatibility without impacting Scheme Catalogue.
     */
    suspend fun getRecommendedSchemes(): List<Scheme> = withContext(ioDispatcher) {
        try {
            val tokenString = com.example.jansaarthi.data.local.TokenManager(App.instance).getToken()
            if (tokenString != null) {
                val response = RetrofitClient.instance.getRecommendations("Bearer $tokenString")
                if (response.isSuccessful && response.body() != null) {
                    return@withContext response.body()!!
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
        }
        emptyList()
    }
}
