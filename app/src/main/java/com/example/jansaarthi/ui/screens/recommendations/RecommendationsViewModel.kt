package com.example.jansaarthi.ui.screens.recommendations

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.jansaarthi.App
import com.example.jansaarthi.data.model.RecommendationRequest
import com.example.jansaarthi.data.model.RecommendationResponse
import com.example.jansaarthi.data.repository.ComparisonToggleResult
import com.example.jansaarthi.data.repository.RecommendationAuthException
import com.example.jansaarthi.data.repository.RecommendationNotFoundException
import com.example.jansaarthi.data.repository.RecommendationRepository
import com.example.jansaarthi.data.repository.RecommendationServiceException
import com.example.jansaarthi.data.repository.RecommendationValidationException
import com.example.jansaarthi.data.repository.SavedSchemeRepository
import com.example.jansaarthi.data.repository.SchemeComparisonRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class RecommendationErrorType {
    NETWORK,
    AUTH,
    VALIDATION,
    NOT_FOUND,
    SERVICE
}

data class RecommendationsUiState(
    val isLoading: Boolean = false,
    val response: RecommendationResponse? = null,
    val activeRequest: RecommendationRequest? = null,
    val errorType: RecommendationErrorType? = null,
    val errorMessage: String? = null,
    val bookmarkedIds: Set<String> = emptySet(),
    val bookmarkInFlightIds: Set<String> = emptySet(),
    val selectedCompareIds: List<String> = emptyList()
) {
    val isEmpty: Boolean
        get() = !isLoading && errorMessage == null && response != null && response.safeRecommendations.isEmpty()
}

class RecommendationsViewModel(
    private val repository: RecommendationRepository = App.instance.recommendationRepository,
    autoLoad: Boolean = true,
    private val savedRepository: SavedSchemeRepository = try {
        App.instance.savedSchemeRepository
    } catch (_: Exception) {
        SavedSchemeRepository()
    },
    private val comparisonRepository: SchemeComparisonRepository = try {
        App.instance.comparisonRepository
    } catch (_: Exception) {
        SchemeComparisonRepository()
    }
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        RecommendationsUiState(
            bookmarkedIds = savedRepository.savedIds.value,
            bookmarkInFlightIds = savedRepository.inFlightIds.value,
            selectedCompareIds = comparisonRepository.selectedSchemeIds.value
        )
    )
    val uiState: StateFlow<RecommendationsUiState> = _uiState.asStateFlow()

    private var activeLoadJob: Job? = null

    init {
        viewModelScope.launch {
            savedRepository.savedIds.collect { ids ->
                _uiState.update { it.copy(bookmarkedIds = ids) }
            }
        }
        viewModelScope.launch {
            savedRepository.inFlightIds.collect { inFlight ->
                _uiState.update { it.copy(bookmarkInFlightIds = inFlight) }
            }
        }
        viewModelScope.launch {
            comparisonRepository.selectedSchemeIds.collect { compareIds ->
                _uiState.update { it.copy(selectedCompareIds = compareIds) }
            }
        }
        if (autoLoad) {
            loadRecommendations(repository.pendingRequest.value)
            viewModelScope.launch {
                savedRepository.loadSavedSchemesIfNeeded()
            }
        }
    }

    fun loadRecommendations(request: RecommendationRequest? = null) {
        activeLoadJob?.cancel()
        activeLoadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    activeRequest = request?.sanitized(),
                    errorType = null,
                    errorMessage = null
                )
            }

            val result = try {
                repository.fetchRecommendations(request)
            } catch (e: CancellationException) {
                throw e
            }

            result.fold(
                onSuccess = { payload ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            response = payload,
                            errorType = null,
                            errorMessage = null
                        )
                    }
                },
                onFailure = { error ->
                    val errType = when (error) {
                        is RecommendationAuthException -> RecommendationErrorType.AUTH
                        is RecommendationValidationException -> RecommendationErrorType.VALIDATION
                        is RecommendationNotFoundException -> RecommendationErrorType.NOT_FOUND
                        is RecommendationServiceException -> RecommendationErrorType.SERVICE
                        else -> RecommendationErrorType.NETWORK
                    }
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorType = errType,
                            errorMessage = error.message ?: "Failed to load recommendations."
                        )
                    }
                }
            )
        }
    }

    fun loadSavedProfileRecommendations() {
        val req = RecommendationRequest(limit = 25)
        repository.setPendingRequest(req)
        loadRecommendations(req)
    }

    fun retry() {
        loadRecommendations(_uiState.value.activeRequest ?: repository.pendingRequest.value)
    }

    fun toggleBookmark(schemeId: String, onComplete: (Result<Boolean>) -> Unit = {}) {
        val cleanId = schemeId.trim().uppercase()
        if (cleanId.isEmpty()) return
        viewModelScope.launch {
            try {
                val res = savedRepository.toggleBookmark(cleanId)
                onComplete(res)
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    fun toggleCompare(schemeId: String): ComparisonToggleResult {
        return comparisonRepository.toggleScheme(schemeId)
    }

    fun removeCompareSelection(schemeId: String) {
        comparisonRepository.removeScheme(schemeId)
    }

    fun clearCompareSelection() {
        comparisonRepository.clearAll()
    }
}
