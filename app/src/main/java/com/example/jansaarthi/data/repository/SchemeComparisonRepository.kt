package com.example.jansaarthi.data.repository

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class ComparisonToggleResult {
    ADDED,
    REMOVED,
    MAX_LIMIT_REACHED,
    INVALID_ID
}

/**
 * Shared in-memory state holder for Smart Scheme Comparison selection.
 * Enforces:
 * - Maximum of 3 distinct canonical scheme IDs selected at a time
 * - Duplicate prevention
 * - Independence from bookmarking (users can compare any scheme without saving first)
 */
class SchemeComparisonRepository {
    private val _selectedSchemeIds = MutableStateFlow<List<String>>(emptyList())
    val selectedSchemeIds: StateFlow<List<String>> = _selectedSchemeIds.asStateFlow()

    fun isSelected(schemeId: String): Boolean {
        val canonical = schemeId.trim().uppercase()
        return canonical.isNotEmpty() && canonical in _selectedSchemeIds.value
    }

    fun toggleScheme(schemeId: String): ComparisonToggleResult {
        val canonical = schemeId.trim().uppercase()
        if (canonical.isEmpty()) return ComparisonToggleResult.INVALID_ID

        val current = _selectedSchemeIds.value
        if (canonical in current) {
            _selectedSchemeIds.value = current.filterNot { it == canonical }
            return ComparisonToggleResult.REMOVED
        }

        if (current.size >= MAX_COMPARISON_SCHEMES) {
            return ComparisonToggleResult.MAX_LIMIT_REACHED
        }

        _selectedSchemeIds.value = (current + canonical).distinct()
        return ComparisonToggleResult.ADDED
    }

    fun addScheme(schemeId: String): ComparisonToggleResult {
        val canonical = schemeId.trim().uppercase()
        if (canonical.isEmpty()) return ComparisonToggleResult.INVALID_ID
        val current = _selectedSchemeIds.value
        if (canonical in current) return ComparisonToggleResult.ADDED
        if (current.size >= MAX_COMPARISON_SCHEMES) return ComparisonToggleResult.MAX_LIMIT_REACHED
        _selectedSchemeIds.value = (current + canonical).distinct()
        return ComparisonToggleResult.ADDED
    }

    fun removeScheme(schemeId: String) {
        val canonical = schemeId.trim().uppercase()
        if (canonical.isEmpty()) return
        _selectedSchemeIds.update { list -> list.filterNot { it == canonical } }
    }

    fun clearAll() {
        _selectedSchemeIds.value = emptyList()
    }

    companion object {
        const val MAX_COMPARISON_SCHEMES = 3
    }
}
