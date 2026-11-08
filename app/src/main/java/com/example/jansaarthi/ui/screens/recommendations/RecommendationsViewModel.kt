package com.example.jansaarthi.ui.screens.recommendations

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.jansaarthi.App
import com.example.jansaarthi.data.model.RecommendationRequest
import com.example.jansaarthi.data.model.RecommendationResponse
import com.example.jansaarthi.data.model.mergeClarificationCandidatesIntoUser
import com.example.jansaarthi.data.repository.AuthRepository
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
    val selectedCompareIds: List<String> = emptyList(),
    val selectedSaveFields: Set<String> = emptySet(),
    val isSavingToProfile: Boolean = false,
    val profileSaveDismissed: Boolean = false,
    val profileSavedSuccess: Boolean = false,
    val profileSaveError: String? = null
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
            val preloaded = repository.preloadedRecommendationResponse.value
            if (preloaded != null) {
                repository.setPreloadedRecommendationResponse(null)
                applyLoadedResponse(preloaded, request = repository.pendingClarificationSeed.value)
            } else {
                loadRecommendations(repository.pendingRequest.value)
            }
            viewModelScope.launch {
                savedRepository.loadSavedSchemesIfNeeded()
            }
        }
    }

    private fun applyLoadedResponse(payload: RecommendationResponse, request: RecommendationRequest? = null) {
        val candidateFields = payload.clarificationSession
            ?.safeSaveCandidates
            ?.mapNotNull { it.safeField.takeIf { f -> f.isNotEmpty() } }
            ?.toSet()
            ?: emptySet()

        _uiState.update {
            it.copy(
                isLoading = false,
                activeRequest = request ?: it.activeRequest,
                response = payload,
                errorType = null,
                errorMessage = null,
                selectedSaveFields = candidateFields,
                isSavingToProfile = false,
                profileSaveDismissed = false,
                profileSavedSuccess = false,
                profileSaveError = null
            )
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
                    applyLoadedResponse(payload, request = request?.sanitized())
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
        repository.clearClarificationSession()
        val req = RecommendationRequest(limit = 25)
        repository.setPendingRequest(req)
        loadRecommendations(req)
    }

    fun retry() {
        val currentSessionId = _uiState.value.response?.clarificationSession?.sessionId
        if (!currentSessionId.isNullOrBlank()) {
            activeLoadJob?.cancel()
            activeLoadJob = viewModelScope.launch {
                _uiState.update { it.copy(isLoading = true, errorType = null, errorMessage = null) }
                val res = repository.completeClarification(currentSessionId, limit = 25, useRag = true)
                res.fold(
                    onSuccess = { payload -> applyLoadedResponse(payload) },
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
                                errorMessage = error.message ?: "Failed to reload recommendations."
                            )
                        }
                    }
                )
            }
        } else {
            loadRecommendations(_uiState.value.activeRequest ?: repository.pendingRequest.value)
        }
    }

    fun toggleSaveCandidateField(field: String) {
        val clean = field.trim()
        if (clean.isEmpty()) return
        _uiState.update { state ->
            val current = state.selectedSaveFields
            val next = if (clean in current) current - clean else current + clean
            state.copy(selectedSaveFields = next, profileSaveError = null)
        }
    }

    fun dismissProfileSaveOffer() {
        _uiState.update { it.copy(profileSaveDismissed = true, profileSaveError = null) }
    }

    fun confirmSaveClarifiedDetailsToProfile(
        authRepo: AuthRepository = App.instance.authRepository
    ) {
        val state = _uiState.value
        if (state.isSavingToProfile) return
        val candidates = state.response?.clarificationSession?.safeSaveCandidates.orEmpty()
        val selected = candidates.filter { it.safeField in state.selectedSaveFields }
        val currentUser = authRepo.currentUser.value

        if (currentUser == null || selected.isEmpty()) {
            _uiState.update { it.copy(profileSaveDismissed = true) }
            return
        }

        val updatedUser = mergeClarificationCandidatesIntoUser(currentUser, selected)
        if (updatedUser == null) {
            _uiState.update { it.copy(profileSavedSuccess = true) }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSavingToProfile = true, profileSaveError = null) }
            try {
                val res = authRepo.updateProfile(updatedUser)
                res.fold(
                    onSuccess = {
                        _uiState.update {
                            it.copy(
                                isSavingToProfile = false,
                                profileSavedSuccess = true,
                                profileSaveError = null
                            )
                        }
                    },
                    onFailure = { err ->
                        _uiState.update {
                            it.copy(
                                isSavingToProfile = false,
                                profileSaveError = err.message ?: "Failed to update profile."
                            )
                        }
                    }
                )
            } catch (e: CancellationException) {
                throw e
            }
        }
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
