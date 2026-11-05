package com.example.jansaarthi.ui.screens.schemes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.jansaarthi.App
import com.example.jansaarthi.data.model.SchemeRecord
import com.example.jansaarthi.data.repository.ComparisonToggleResult
import com.example.jansaarthi.data.repository.SavedSchemeRepository
import com.example.jansaarthi.data.repository.SchemeComparisonRepository
import com.example.jansaarthi.data.repository.SchemeNotFoundException
import com.example.jansaarthi.data.repository.SchemeRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SchemeDetailsUiState(
    val schemeId: String = "",
    val scheme: SchemeRecord? = null,
    val isLoading: Boolean = true,
    val isNotFound: Boolean = false,
    val errorMessage: String? = null,
    val isBookmarked: Boolean = false,
    val isBookmarkInFlight: Boolean = false,
    val isSelectedForCompare: Boolean = false,
    val selectedCompareIds: List<String> = emptyList()
)

class SchemeDetailsViewModel(
    private val repository: SchemeRepository = try {
        App.instance.schemeRepository
    } catch (_: Exception) {
        SchemeRepository()
    },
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

    private val _uiState = MutableStateFlow(SchemeDetailsUiState())
    val uiState: StateFlow<SchemeDetailsUiState> = _uiState.asStateFlow()

    private var activeLoadJob: Job? = null

    init {
        viewModelScope.launch {
            savedRepository.savedIds.collect { ids ->
                _uiState.update { state ->
                    val key = state.schemeId.trim().uppercase()
                    state.copy(isBookmarked = key.isNotEmpty() && key in ids)
                }
            }
        }
        viewModelScope.launch {
            savedRepository.inFlightIds.collect { inFlight ->
                _uiState.update { state ->
                    val key = state.schemeId.trim().uppercase()
                    state.copy(isBookmarkInFlight = key.isNotEmpty() && key in inFlight)
                }
            }
        }
        viewModelScope.launch {
            comparisonRepository.selectedSchemeIds.collect { compareIds ->
                _uiState.update { state ->
                    val key = state.schemeId.trim().uppercase()
                    state.copy(
                        isSelectedForCompare = key.isNotEmpty() && key in compareIds,
                        selectedCompareIds = compareIds
                    )
                }
            }
        }
    }

    fun loadSchemeDetails(schemeId: String, forceRefresh: Boolean = false) {
        val cleanId = schemeId.trim()
        val keyUpper = cleanId.uppercase()
        val current = _uiState.value

        if (!forceRefresh &&
            current.schemeId.equals(cleanId, ignoreCase = true) &&
            current.scheme != null &&
            current.errorMessage == null
        ) {
            return
        }

        viewModelScope.launch {
            savedRepository.loadSavedSchemesIfNeeded()
        }

        if (cleanId.isEmpty()) {
            _uiState.update {
                SchemeDetailsUiState(
                    schemeId = "",
                    scheme = null,
                    isLoading = false,
                    isNotFound = true,
                    errorMessage = "No valid scheme identifier was provided."
                )
            }
            return
        }

        activeLoadJob?.cancel()
        _uiState.update {
            it.copy(
                schemeId = cleanId,
                isLoading = true,
                isNotFound = false,
                errorMessage = null,
                isBookmarked = keyUpper in savedRepository.savedIds.value,
                isBookmarkInFlight = keyUpper in savedRepository.inFlightIds.value,
                isSelectedForCompare = keyUpper in comparisonRepository.selectedSchemeIds.value,
                selectedCompareIds = comparisonRepository.selectedSchemeIds.value
            )
        }

        activeLoadJob = viewModelScope.launch {
            try {
                val result = repository.getSchemeById(cleanId)
                result.fold(
                    onSuccess = { record ->
                        val resolvedId = record.canonicalId.ifBlank { cleanId }
                        val resolvedKey = resolvedId.trim().uppercase()
                        _uiState.update {
                            it.copy(
                                schemeId = resolvedId,
                                scheme = record,
                                isLoading = false,
                                isNotFound = false,
                                errorMessage = null,
                                isBookmarked = resolvedKey in savedRepository.savedIds.value,
                                isBookmarkInFlight = resolvedKey in savedRepository.inFlightIds.value,
                                isSelectedForCompare = resolvedKey in comparisonRepository.selectedSchemeIds.value,
                                selectedCompareIds = comparisonRepository.selectedSchemeIds.value
                            )
                        }
                    },
                    onFailure = { error ->
                        val notFound = error is SchemeNotFoundException
                        _uiState.update {
                            it.copy(
                                scheme = null,
                                isLoading = false,
                                isNotFound = notFound,
                                errorMessage = error.localizedMessage ?: "Failed to load scheme details."
                            )
                        }
                    }
                )
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    fun toggleBookmark(onComplete: (Result<Boolean>) -> Unit = {}) {
        val targetId = _uiState.value.scheme?.canonicalId?.ifBlank { _uiState.value.schemeId }
            ?: _uiState.value.schemeId
        if (targetId.isBlank()) return
        viewModelScope.launch {
            try {
                val res = savedRepository.toggleBookmark(targetId)
                onComplete(res)
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    fun toggleCompare(): ComparisonToggleResult {
        val targetId = _uiState.value.scheme?.canonicalId?.ifBlank { _uiState.value.schemeId }
            ?: _uiState.value.schemeId
        return comparisonRepository.toggleScheme(targetId)
    }

    fun removeCompareScheme(id: String) {
        comparisonRepository.removeScheme(id)
    }

    fun clearCompareSelection() {
        comparisonRepository.clearAll()
    }

    fun retry() {
        val currentId = _uiState.value.schemeId
        if (currentId.isNotBlank()) {
            loadSchemeDetails(currentId, forceRefresh = true)
        }
    }
}
