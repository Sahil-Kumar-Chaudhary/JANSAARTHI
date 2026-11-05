package com.example.jansaarthi.ui.screens.saved

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.jansaarthi.App
import com.example.jansaarthi.data.model.SavedSchemeRecord
import com.example.jansaarthi.data.repository.ComparisonToggleResult
import com.example.jansaarthi.data.repository.SavedSchemeErrorType
import com.example.jansaarthi.data.repository.SavedSchemeRepository
import com.example.jansaarthi.data.repository.SchemeComparisonRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SavedSchemesUiState(
    val savedSchemes: List<SavedSchemeRecord> = emptyList(),
    val inFlightIds: Set<String> = emptySet(),
    val selectedCompareIds: List<String> = emptyList(),
    val isLoading: Boolean = false,
    val errorType: SavedSchemeErrorType? = null,
    val errorMessage: String? = null
)

class SavedSchemesViewModel(
    private val savedRepository: SavedSchemeRepository = try {
        App.instance.savedSchemeRepository
    } catch (_: Exception) {
        SavedSchemeRepository()
    },
    private val comparisonRepository: SchemeComparisonRepository = try {
        App.instance.comparisonRepository
    } catch (_: Exception) {
        SchemeComparisonRepository()
    },
    autoLoad: Boolean = true
) : ViewModel() {

    private val actionFeedback = MutableStateFlow<String?>(null)

    val uiState: StateFlow<SavedSchemesUiState> = combine(
        savedRepository.savedSchemes,
        savedRepository.inFlightIds,
        comparisonRepository.selectedSchemeIds,
        savedRepository.isLoading,
        combine(savedRepository.errorType, savedRepository.errorMessage) { type, msg -> type to msg }
    ) { schemes, inFlight, compareIds, loading, errPair ->
        SavedSchemesUiState(
            savedSchemes = schemes,
            inFlightIds = inFlight,
            selectedCompareIds = compareIds,
            isLoading = loading,
            errorType = errPair.first,
            errorMessage = errPair.second
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SavedSchemesUiState(
            savedSchemes = savedRepository.savedSchemes.value,
            inFlightIds = savedRepository.inFlightIds.value,
            selectedCompareIds = comparisonRepository.selectedSchemeIds.value,
            isLoading = savedRepository.isLoading.value,
            errorType = savedRepository.errorType.value,
            errorMessage = savedRepository.errorMessage.value
        )
    )

    init {
        if (autoLoad) {
            refresh()
        }
    }

    fun refresh() {
        viewModelScope.launch {
            try {
                savedRepository.loadSavedSchemes(forceRefresh = true)
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    fun removeSavedScheme(schemeId: String, onResult: (Result<Unit>) -> Unit = {}) {
        viewModelScope.launch {
            try {
                val res = savedRepository.removeSavedScheme(schemeId)
                onResult(res)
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
