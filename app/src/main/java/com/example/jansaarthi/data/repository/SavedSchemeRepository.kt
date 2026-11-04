package com.example.jansaarthi.data.repository

import com.example.jansaarthi.App
import com.example.jansaarthi.data.model.SaveSchemeRequest
import com.example.jansaarthi.data.model.SavedSchemeRecord
import com.example.jansaarthi.data.model.SavedSchemesListResponse
import com.example.jansaarthi.data.network.RetrofitClient
import com.example.jansaarthi.data.network.SavedSchemeApi
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.IOException

enum class SavedSchemeErrorType {
    AUTH,
    NETWORK,
    SERVICE,
    VALIDATION,
    NOT_FOUND
}

class SavedSchemeAuthException(message: String) : Exception(message)
class SavedSchemeValidationException(message: String) : Exception(message)
class SavedSchemeNotFoundException(message: String) : Exception(message)
class SavedSchemeDuplicateException(val existingRecord: SavedSchemeRecord?, message: String) : Exception(message)
class SavedSchemeServiceException(val httpCode: Int, message: String) : Exception(message)
class SavedSchemeInFlightException(message: String) : Exception(message)

/**
 * Single shared source of truth for user-scoped bookmarked government schemes across
 * Catalogue, Details, Recommendations, and My Saved Schemes screens.
 *
 * Strictly syncs local StateFlow only after confirmed server responses; offline or failed
 * mutations never falsely mark a scheme as saved.
 */
class SavedSchemeRepository(
    private val api: SavedSchemeApi? = null,
    private val tokenProvider: () -> String? = { App.instance.tokenManager.getToken() },
    private val gson: Gson = Gson(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val activeApi: SavedSchemeApi
        get() = api ?: RetrofitClient.savedSchemeApi

    private val _savedSchemes = MutableStateFlow<List<SavedSchemeRecord>>(emptyList())
    val savedSchemes: StateFlow<List<SavedSchemeRecord>> = _savedSchemes.asStateFlow()

    private val _savedIds = MutableStateFlow<Set<String>>(emptySet())
    val savedIds: StateFlow<Set<String>> = _savedIds.asStateFlow()

    private val _inFlightIds = MutableStateFlow<Set<String>>(emptySet())
    val inFlightIds: StateFlow<Set<String>> = _inFlightIds.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _totalSavedCount = MutableStateFlow(0)
    val totalSavedCount: StateFlow<Int> = _totalSavedCount.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _errorType = MutableStateFlow<SavedSchemeErrorType?>(null)
    val errorType: StateFlow<SavedSchemeErrorType?> = _errorType.asStateFlow()

    private val _hasLoadedInitially = MutableStateFlow(false)
    val hasLoadedInitially: StateFlow<Boolean> = _hasLoadedInitially.asStateFlow()

    fun isSaved(schemeId: String): Boolean {
        val clean = schemeId.trim().uppercase()
        return clean.isNotEmpty() && clean in _savedIds.value
    }

    fun clearLocalState() {
        _savedSchemes.value = emptyList()
        _savedIds.value = emptySet()
        _inFlightIds.value = emptySet()
        _totalSavedCount.value = 0
        _isLoading.value = false
        _errorMessage.value = null
        _errorType.value = null
        _hasLoadedInitially.value = false
    }

    suspend fun loadSavedSchemesIfNeeded() {
        if (!_hasLoadedInitially.value && !_isLoading.value) {
            loadSavedSchemes(forceRefresh = false)
        }
    }

    suspend fun loadSavedSchemes(forceRefresh: Boolean = true): Result<List<SavedSchemeRecord>> =
        withContext(ioDispatcher) {
            if (!forceRefresh && _hasLoadedInitially.value && _errorMessage.value == null) {
                return@withContext Result.success(_savedSchemes.value)
            }

            val rawToken = safeGetToken()
            if (rawToken == null) {
                clearLocalState()
                val authErr = SavedSchemeAuthException("Authentication required to view saved schemes.")
                _errorType.value = SavedSchemeErrorType.AUTH
                _errorMessage.value = authErr.message
                return@withContext Result.failure(authErr)
            }

            _isLoading.value = true
            _errorMessage.value = null
            _errorType.value = null

            try {
                val allRecords = mutableListOf<SavedSchemeRecord>()
                var currentPage = 1
                var totalPages: Int
                var totalCount: Int

                do {
                    val response = activeApi.getSavedSchemes(
                        token = "Bearer $rawToken",
                        page = currentPage,
                        limit = 100
                    )

                    if (!response.isSuccessful) {
                        val err = mapHttpException(response.code(), response.errorBody()?.string(), "Failed to load saved schemes.")
                        _isLoading.value = false
                        _errorType.value = classifyError(err)
                        _errorMessage.value = err.message
                        if (err is SavedSchemeAuthException) {
                            _savedSchemes.value = emptyList()
                            _savedIds.value = emptySet()
                            _totalSavedCount.value = 0
                        }
                        return@withContext Result.failure(err)
                    }

                    val body = response.body()
                        ?: throw SavedSchemeServiceException(response.code(), "Received empty response from saved schemes service.")

                    allRecords.addAll(body.safeData)
                    totalPages = body.totalPages.coerceAtLeast(1)
                    totalCount = body.total
                    currentPage++
                } while (currentPage <= totalPages && currentPage <= 10)

                val distinct = allRecords.distinctBy { it.canonicalId.ifEmpty { it.hashCode().toString() } }
                _savedSchemes.value = distinct
                _savedIds.value = distinct.mapNotNull { it.canonicalId.takeIf { id -> id.isNotEmpty() } }.toSet()
                _totalSavedCount.value = maxOf(totalCount, distinct.size)
                _hasLoadedInitially.value = true
                _isLoading.value = false
                _errorMessage.value = null
                _errorType.value = null
                Result.success(distinct)
            } catch (e: CancellationException) {
                _isLoading.value = false
                throw e
            } catch (e: IOException) {
                val netErr = IOException("Unable to reach JANSAARTHI server. Please check your internet connection.", e)
                _isLoading.value = false
                _errorType.value = SavedSchemeErrorType.NETWORK
                _errorMessage.value = netErr.message
                Result.failure(netErr)
            } catch (e: Exception) {
                _isLoading.value = false
                _errorType.value = classifyError(e)
                _errorMessage.value = e.message ?: "Failed to load saved schemes."
                Result.failure(e)
            }
        }

    suspend fun saveScheme(schemeId: String): Result<SavedSchemeRecord> = withContext(ioDispatcher) {
        val canonical = schemeId.trim().uppercase()
        if (canonical.isEmpty()) {
            return@withContext Result.failure(SavedSchemeValidationException("Scheme identifier cannot be empty."))
        }

        if (canonical in _inFlightIds.value) {
            return@withContext Result.failure(SavedSchemeInFlightException("Save request already in progress."))
        }

        val existing = _savedSchemes.value.find { it.canonicalId == canonical }
        if (canonical in _savedIds.value && existing != null) {
            return@withContext Result.success(existing)
        }

        val rawToken = safeGetToken()
            ?: return@withContext Result.failure(
                SavedSchemeAuthException("Please log in to save schemes.")
            )

        _inFlightIds.update { it + canonical }
        try {
            val response = activeApi.saveScheme(
                token = "Bearer $rawToken",
                request = SaveSchemeRequest(schemeId = canonical)
            )

            if (response.isSuccessful) {
                val record = response.body()?.data
                    ?: SavedSchemeRecord(schemeId = canonical, isAvailable = true)
                upsertLocalRecord(record)
                return@withContext Result.success(record)
            }

            val code = response.code()
            val errorBody = response.errorBody()?.string()
            if (code == 409) {
                val parsed = parseMutationResponse(errorBody)
                val synced = parsed?.data ?: SavedSchemeRecord(schemeId = canonical, isAvailable = true)
                upsertLocalRecord(synced)
                return@withContext Result.success(synced)
            }

            Result.failure(mapHttpException(code, errorBody, "Failed to save scheme '$canonical'."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Result.failure(IOException("Unable to save scheme while offline. Please check your connection.", e))
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            _inFlightIds.update { it - canonical }
        }
    }

    suspend fun removeSavedScheme(schemeId: String): Result<Unit> = withContext(ioDispatcher) {
        val canonical = schemeId.trim().uppercase()
        if (canonical.isEmpty()) {
            return@withContext Result.failure(SavedSchemeValidationException("Scheme identifier cannot be empty."))
        }

        if (canonical in _inFlightIds.value) {
            return@withContext Result.failure(SavedSchemeInFlightException("Remove request already in progress."))
        }

        val rawToken = safeGetToken()
            ?: return@withContext Result.failure(
                SavedSchemeAuthException("Please log in to manage saved schemes.")
            )

        _inFlightIds.update { it + canonical }
        try {
            val response = activeApi.removeSavedScheme(
                token = "Bearer $rawToken",
                schemeId = canonical
            )

            if (response.isSuccessful) {
                removeLocalRecord(canonical)
                return@withContext Result.success(Unit)
            }

            val code = response.code()
            val errBody = response.errorBody()?.string()
            if (code == 404) {
                // Already absent on server -> keep local state consistent with server
                removeLocalRecord(canonical)
                return@withContext Result.failure(
                    SavedSchemeNotFoundException("Saved scheme '$canonical' was not found.")
                )
            }

            Result.failure(mapHttpException(code, errBody, "Failed to remove saved scheme '$canonical'."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Result.failure(IOException("Unable to remove bookmark while offline. Please check your connection.", e))
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            _inFlightIds.update { it - canonical }
        }
    }

    /**
     * Toggles save state cleanly. Returns Result.success(true) when now saved,
     * Result.success(false) when removed, or Result.failure on error without mutating state.
     */
    suspend fun toggleBookmark(schemeId: String): Result<Boolean> {
        val canonical = schemeId.trim().uppercase()
        return if (isSaved(canonical)) {
            removeSavedScheme(canonical).map { false }
        } else {
            saveScheme(canonical).map { true }
        }
    }

    private fun upsertLocalRecord(record: SavedSchemeRecord) {
        val id = record.canonicalId
        if (id.isEmpty()) return
        _savedSchemes.update { current ->
            val filtered = current.filterNot { it.canonicalId == id }
            listOf(record) + filtered
        }
        _savedIds.update { it + id }
        _totalSavedCount.value = _savedSchemes.value.size
        _hasLoadedInitially.value = true
    }

    private fun removeLocalRecord(canonicalId: String) {
        _savedSchemes.update { current -> current.filterNot { it.canonicalId == canonicalId } }
        _savedIds.update { it - canonicalId }
        _totalSavedCount.value = _savedSchemes.value.size
    }

    private fun safeGetToken(): String? {
        return try {
            tokenProvider()?.trim()?.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }

    private fun parseMutationResponse(raw: String?) = try {
        if (!raw.isNullOrBlank()) gson.fromJson(raw, com.example.jansaarthi.data.model.SaveSchemeMutationResponse::class.java) else null
    } catch (_: Exception) {
        null
    }

    private fun mapHttpException(code: Int, errorBody: String?, fallback: String): Exception {
        val serverMessage = try {
            if (!errorBody.isNullOrBlank()) {
                gson.fromJson(errorBody, SavedSchemesListResponse::class.java)?.message?.trim()?.takeIf { it.isNotEmpty() }
            } else null
        } catch (_: Exception) {
            null
        }

        return when (code) {
            400 -> SavedSchemeValidationException(serverMessage ?: "Invalid scheme identifier.")
            401 -> SavedSchemeAuthException(serverMessage ?: "Your session has expired. Please log in again.")
            404 -> SavedSchemeNotFoundException(serverMessage ?: "Scheme was not found.")
            503 -> SavedSchemeServiceException(503, serverMessage ?: "Database is currently unavailable. Please retry shortly.")
            in 500..599 -> SavedSchemeServiceException(code, serverMessage ?: fallback)
            else -> SavedSchemeServiceException(code, serverMessage ?: "$fallback (HTTP $code)")
        }
    }

    private fun classifyError(err: Throwable): SavedSchemeErrorType {
        return when (err) {
            is SavedSchemeAuthException -> SavedSchemeErrorType.AUTH
            is SavedSchemeValidationException -> SavedSchemeErrorType.VALIDATION
            is SavedSchemeNotFoundException -> SavedSchemeErrorType.NOT_FOUND
            is SavedSchemeServiceException -> SavedSchemeErrorType.SERVICE
            is IOException -> SavedSchemeErrorType.NETWORK
            else -> SavedSchemeErrorType.SERVICE
        }
    }
}
