package com.example.jansaarthi.ui.screens.schemes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.jansaarthi.App
import com.example.jansaarthi.data.model.SchemeFilterConstants
import com.example.jansaarthi.data.model.SchemeRecord
import com.example.jansaarthi.data.repository.ComparisonToggleResult
import com.example.jansaarthi.data.repository.SavedSchemeRepository
import com.example.jansaarthi.data.repository.SchemeComparisonRepository
import com.example.jansaarthi.data.repository.SchemeRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SchemesUiState(
    val schemes: List<SchemeRecord> = emptyList(),
    val totalCount: Int = 0,
    val currentPage: Int = 1,
    val totalPages: Int = 1,
    val pageSize: Int = 15,
    val searchQuery: String = "",
    val selectedCategory: String = SchemeFilterConstants.ALL_CATEGORIES,
    val selectedGovernmentLevel: String = SchemeFilterConstants.ALL_GOVERNMENT_LEVELS,
    val selectedState: String? = null,
    val includeNational: Boolean = false,
    val isInitialLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val errorMessage: String? = null,
    val paginationErrorMessage: String? = null,
    val bookmarkedIds: Set<String> = emptySet(),
    val bookmarkInFlightIds: Set<String> = emptySet(),
    val selectedCompareIds: List<String> = emptyList(),
    val availableStates: List<String> = SchemeFilterConstants.defaultStates
) {
    val hasMorePages: Boolean
        get() = schemes.isNotEmpty() && currentPage < totalPages && schemes.size < totalCount

    val hasActiveFilters: Boolean
        get() = selectedCategory != SchemeFilterConstants.ALL_CATEGORIES ||
            selectedGovernmentLevel != SchemeFilterConstants.ALL_GOVERNMENT_LEVELS ||
            selectedState != null ||
            searchQuery.isNotBlank()
}

class SchemesViewModel(
    private val repository: SchemeRepository = try {
        App.instance.schemeRepository
    } catch (_: Exception) {
        SchemeRepository()
    },
    autoLoad: Boolean = true,
    private val searchDebounceMs: Long = 350L,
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
        SchemesUiState(
            bookmarkedIds = savedRepository.savedIds.value,
            bookmarkInFlightIds = savedRepository.inFlightIds.value,
            selectedCompareIds = comparisonRepository.selectedSchemeIds.value
        )
    )
    val uiState: StateFlow<SchemesUiState> = _uiState.asStateFlow()

    private var searchDebounceJob: Job? = null
    private var activeLoadJob: Job? = null
    private var requestGeneration: Long = 0L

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
            loadFirstPage(isRefresh = false)
            viewModelScope.launch {
                savedRepository.loadSavedSchemesIfNeeded()
            }
        }
    }

    fun onSearchQueryChanged(query: String) {
        if (query == _uiState.value.searchQuery) return
        _uiState.update { it.copy(searchQuery = query) }
        searchDebounceJob?.cancel()
        searchDebounceJob = viewModelScope.launch {
            if (searchDebounceMs > 0L) {
                delay(searchDebounceMs)
            }
            loadFirstPage(isRefresh = false)
        }
    }

    fun clearSearch() {
        if (_uiState.value.searchQuery.isEmpty()) return
        searchDebounceJob?.cancel()
        _uiState.update { it.copy(searchQuery = "") }
        loadFirstPage(isRefresh = false)
    }

    fun onCategorySelected(category: String) {
        if (category == _uiState.value.selectedCategory) return
        searchDebounceJob?.cancel()
        _uiState.update { it.copy(selectedCategory = category) }
        loadFirstPage(isRefresh = false)
    }

    fun onGovernmentLevelSelected(level: String) {
        if (level == _uiState.value.selectedGovernmentLevel) return
        searchDebounceJob?.cancel()
        _uiState.update { state ->
            // Clearing state filter when selecting Central prevents 0-result confusion because Central records omit unverified state lists
            val shouldClearState = level.equals("Central", ignoreCase = true)
            state.copy(
                selectedGovernmentLevel = level,
                selectedState = if (shouldClearState) null else state.selectedState,
                includeNational = if (shouldClearState) false else state.includeNational
            )
        }
        loadFirstPage(isRefresh = false)
    }

    fun onStateSelected(stateName: String?) {
        val normalized = stateName?.trim()?.takeIf {
            it.isNotEmpty() && !it.equals("All", ignoreCase = true) && !it.equals("All States", ignoreCase = true)
        }
        if (normalized == _uiState.value.selectedState) return
        searchDebounceJob?.cancel()
        _uiState.update { state ->
            // If previously filtered to Central only, broaden level to All so selected state schemes actually match
            val updatedLevel = if (normalized != null && state.selectedGovernmentLevel.equals("Central", ignoreCase = true)) {
                SchemeFilterConstants.ALL_GOVERNMENT_LEVELS
            } else {
                state.selectedGovernmentLevel
            }
            state.copy(
                selectedState = normalized,
                selectedGovernmentLevel = updatedLevel,
                includeNational = if (normalized == null) false else state.includeNational
            )
        }
        loadFirstPage(isRefresh = false)
    }

    fun onIncludeNationalChanged(include: Boolean) {
        val current = _uiState.value
        if (current.selectedState == null || include == current.includeNational) return
        searchDebounceJob?.cancel()
        _uiState.update { it.copy(includeNational = include) }
        loadFirstPage(isRefresh = false)
    }

    fun clearAllFilters() {
        if (!_uiState.value.hasActiveFilters) return
        searchDebounceJob?.cancel()
        _uiState.update {
            it.copy(
                searchQuery = "",
                selectedCategory = SchemeFilterConstants.ALL_CATEGORIES,
                selectedGovernmentLevel = SchemeFilterConstants.ALL_GOVERNMENT_LEVELS,
                selectedState = null,
                includeNational = false
            )
        }
        loadFirstPage(isRefresh = false)
    }

    fun refresh() {
        searchDebounceJob?.cancel()
        loadFirstPage(isRefresh = true)
    }

    fun retry() {
        searchDebounceJob?.cancel()
        loadFirstPage(isRefresh = false)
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

    fun loadFirstPage(isRefresh: Boolean = false) {
        activeLoadJob?.cancel()
        val generation = ++requestGeneration
        val snapshot = _uiState.value

        _uiState.update { state ->
            state.copy(
                isInitialLoading = !isRefresh,
                isRefreshing = isRefresh,
                isLoadingMore = false,
                errorMessage = if (isRefresh) state.errorMessage else null,
                paginationErrorMessage = null
            )
        }

        activeLoadJob = viewModelScope.launch {
            try {
                val result = repository.getSchemes(
                    page = 1,
                    limit = snapshot.pageSize,
                    search = snapshot.searchQuery,
                    category = snapshot.selectedCategory,
                    governmentLevel = snapshot.selectedGovernmentLevel,
                    state = snapshot.selectedState,
                    includeNational = snapshot.includeNational,
                    schemeStatus = null, // Never filter out 'unknown' lifecycle statuses by default
                    sort = "id_asc"
                )

                if (generation != requestGeneration) return@launch

                result.fold(
                    onSuccess = { response ->
                        val items = response.data.orEmpty()
                            .distinctBy { it.canonicalId.ifBlank { it.displayName } }

                        // Merge any state names returned from backend with known state list
                        val discoveredStates = (SchemeFilterConstants.defaultStates +
                            items.flatMap { it.safeApplicableStates }
                                .filter { !it.equals("All India", ignoreCase = true) })
                            .distinct()
                            .sorted()

                        _uiState.update { state ->
                            state.copy(
                                schemes = items,
                                totalCount = response.total,
                                currentPage = response.page.coerceAtLeast(1),
                                totalPages = response.totalPages.coerceAtLeast(1),
                                isInitialLoading = false,
                                isRefreshing = false,
                                isLoadingMore = false,
                                errorMessage = null,
                                paginationErrorMessage = null,
                                availableStates = discoveredStates
                            )
                        }
                    },
                    onFailure = { error ->
                        _uiState.update { state ->
                            state.copy(
                                schemes = if (isRefresh) state.schemes else emptyList(),
                                totalCount = if (isRefresh) state.totalCount else 0,
                                isInitialLoading = false,
                                isRefreshing = false,
                                isLoadingMore = false,
                                errorMessage = error.localizedMessage ?: "Failed to load government schemes.",
                                paginationErrorMessage = null
                            )
                        }
                    }
                )
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    fun loadNextPage() {
        val snapshot = _uiState.value
        if (snapshot.isInitialLoading || snapshot.isRefreshing || snapshot.isLoadingMore || !snapshot.hasMorePages) {
            return
        }

        val generation = requestGeneration
        val nextPage = snapshot.currentPage + 1

        _uiState.update {
            it.copy(
                isLoadingMore = true,
                paginationErrorMessage = null
            )
        }

        activeLoadJob = viewModelScope.launch {
            try {
                val result = repository.getSchemes(
                    page = nextPage,
                    limit = snapshot.pageSize,
                    search = snapshot.searchQuery,
                    category = snapshot.selectedCategory,
                    governmentLevel = snapshot.selectedGovernmentLevel,
                    state = snapshot.selectedState,
                    includeNational = snapshot.includeNational,
                    schemeStatus = null,
                    sort = "id_asc"
                )

                if (generation != requestGeneration) return@launch

                result.fold(
                    onSuccess = { response ->
                        val incoming = response.data.orEmpty()
                        _uiState.update { state ->
                            val seen = state.schemes.map { it.canonicalId }.toHashSet()
                            val uniqueIncoming = incoming.filter { record ->
                                val key = record.canonicalId.ifBlank { record.displayName }
                                seen.add(key)
                            }
                            state.copy(
                                schemes = state.schemes + uniqueIncoming,
                                totalCount = response.total,
                                currentPage = response.page.coerceAtLeast(nextPage),
                                totalPages = response.totalPages.coerceAtLeast(state.totalPages),
                                isLoadingMore = false,
                                paginationErrorMessage = null
                            )
                        }
                    },
                    onFailure = { error ->
                        _uiState.update { state ->
                            state.copy(
                                isLoadingMore = false,
                                paginationErrorMessage = error.localizedMessage ?: "Failed to load more schemes."
                            )
                        }
                    }
                )
            } catch (e: CancellationException) {
                throw e
            }
        }
    }
}
