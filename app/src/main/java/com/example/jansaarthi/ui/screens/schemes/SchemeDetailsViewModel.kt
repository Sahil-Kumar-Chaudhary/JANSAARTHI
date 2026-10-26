package com.example.jansaarthi.ui.screens.schemes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.jansaarthi.App
import com.example.jansaarthi.data.model.SchemeRecord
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
    val errorMessage: String? = null
)

class SchemeDetailsViewModel(
    private val repository: SchemeRepository = try {
        App.instance.schemeRepository
    } catch (_: Exception) {
        SchemeRepository()
    }
) : ViewModel() {

    private val _uiState = MutableStateFlow(SchemeDetailsUiState())
    val uiState: StateFlow<SchemeDetailsUiState> = _uiState.asStateFlow()

    private var activeLoadJob: Job? = null

    fun loadSchemeDetails(schemeId: String, forceRefresh: Boolean = false) {
        val cleanId = schemeId.trim()
        val current = _uiState.value

        if (!forceRefresh &&
            current.schemeId.equals(cleanId, ignoreCase = true) &&
            current.scheme != null &&
            current.errorMessage == null
        ) {
            return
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
                errorMessage = null
            )
        }

        activeLoadJob = viewModelScope.launch {
            try {
                val result = repository.getSchemeById(cleanId)
                result.fold(
                    onSuccess = { record ->
                        _uiState.update {
                            it.copy(
                                schemeId = record.canonicalId.ifBlank { cleanId },
                                scheme = record,
                                isLoading = false,
                                isNotFound = false,
                                errorMessage = null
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

    fun retry() {
        val currentId = _uiState.value.schemeId
        if (currentId.isNotBlank()) {
            loadSchemeDetails(currentId, forceRefresh = true)
        }
    }
}
