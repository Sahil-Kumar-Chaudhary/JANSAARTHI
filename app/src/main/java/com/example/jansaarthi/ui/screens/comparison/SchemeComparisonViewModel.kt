package com.example.jansaarthi.ui.screens.comparison

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.jansaarthi.App
import com.example.jansaarthi.data.model.SchemeDataCompleteness
import com.example.jansaarthi.data.model.SchemeRecord
import com.example.jansaarthi.data.repository.SchemeComparisonRepository
import com.example.jansaarthi.data.repository.SchemeRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ComparisonField {
    SCHEME_NAME,
    SCHEME_ID,
    CATEGORY,
    SUBCATEGORY,
    GOVERNMENT_LEVEL,
    MINISTRY,
    DEPARTMENT,
    APPLICABLE_STATES,
    TARGET_BENEFICIARIES,
    TARGET_GROUP_OR_PURPOSE,
    LAUNCH_DATE,
    LIFECYCLE_STATUS,
    APPLICATION_STATUS,
    VERIFICATION_STATUS,
    SOURCE_METADATA,
    DATA_COMPLETENESS
}

enum class ComparisonValueKind {
    NORMAL,
    NOT_AVAILABLE,
    UNKNOWN
}

data class ComparisonCellValue(
    val normalizedKey: String,
    val kind: ComparisonValueKind,
    val displayValue: String? = null,
    val rawList: List<String> = emptyList(),
    val verifiedCount: Int = 0
)

fun countVerifiedCompletenessFlags(completeness: SchemeDataCompleteness?): Int {
    val c = completeness ?: return 0
    return listOf(
        c.hasVerifiedEligibility,
        c.hasVerifiedBenefits,
        c.hasVerifiedDocuments,
        c.hasVerifiedApplicationProcess,
        c.hasOfficialApplicationUrl,
        c.hasVerifiedStatus,
        c.hasTraceableOfficialSource
    ).count { it }
}

/**
 * Extracts actual recorded scheme metadata strictly for comparison.
 * Never invents missing values or treats empty applicableStates as All India.
 */
fun extractComparisonCell(scheme: SchemeRecord, field: ComparisonField): ComparisonCellValue {
    fun textOrNa(raw: String?): ComparisonCellValue {
        val clean = raw?.trim()?.takeIf { it.isNotEmpty() && !it.equals("unknown", ignoreCase = true) }
        return if (clean != null) {
            ComparisonCellValue(normalizedKey = clean.lowercase(), kind = ComparisonValueKind.NORMAL, displayValue = clean)
        } else {
            ComparisonCellValue(normalizedKey = "__NOT_AVAILABLE__", kind = ComparisonValueKind.NOT_AVAILABLE)
        }
    }

    return when (field) {
        ComparisonField.SCHEME_NAME -> ComparisonCellValue(
            normalizedKey = scheme.displayName.lowercase(),
            kind = ComparisonValueKind.NORMAL,
            displayValue = scheme.displayName
        )

        ComparisonField.SCHEME_ID -> ComparisonCellValue(
            normalizedKey = scheme.canonicalId.lowercase(),
            kind = ComparisonValueKind.NORMAL,
            displayValue = scheme.canonicalId.ifBlank { "__NA__" }
        )

        ComparisonField.CATEGORY -> ComparisonCellValue(
            normalizedKey = scheme.displayCategory.lowercase(),
            kind = ComparisonValueKind.NORMAL,
            displayValue = scheme.displayCategory
        )

        ComparisonField.SUBCATEGORY -> textOrNa(scheme.subcategory)

        ComparisonField.GOVERNMENT_LEVEL -> {
            val level = scheme.resolvedGovernmentLevel
            if (level.equals("unknown", ignoreCase = true)) {
                ComparisonCellValue(normalizedKey = "unknown", kind = ComparisonValueKind.UNKNOWN)
            } else {
                ComparisonCellValue(normalizedKey = level.lowercase(), kind = ComparisonValueKind.NORMAL, displayValue = level)
            }
        }

        ComparisonField.MINISTRY -> textOrNa(scheme.ministry)
        ComparisonField.DEPARTMENT -> textOrNa(scheme.department)

        ComparisonField.APPLICABLE_STATES -> {
            val states = scheme.safeApplicableStates
            if (states.isEmpty()) {
                // Critical rule: never confuse empty applicableStates with All India
                ComparisonCellValue(normalizedKey = "__NOT_AVAILABLE__", kind = ComparisonValueKind.NOT_AVAILABLE)
            } else {
                ComparisonCellValue(
                    normalizedKey = states.map { it.lowercase() }.sorted().joinToString("|"),
                    kind = ComparisonValueKind.NORMAL,
                    displayValue = states.joinToString(", "),
                    rawList = states
                )
            }
        }

        ComparisonField.TARGET_BENEFICIARIES -> {
            val beneficiaries = scheme.targetBeneficiaries.orEmpty().map { it.trim() }.filter { it.isNotEmpty() }
            if (beneficiaries.isEmpty()) {
                ComparisonCellValue(normalizedKey = "__NOT_AVAILABLE__", kind = ComparisonValueKind.NOT_AVAILABLE)
            } else {
                val joined = beneficiaries.joinToString(", ")
                ComparisonCellValue(normalizedKey = joined.lowercase(), kind = ComparisonValueKind.NORMAL, displayValue = joined)
            }
        }

        ComparisonField.TARGET_GROUP_OR_PURPOSE -> textOrNa(scheme.resolvedTargetGroup)
        ComparisonField.LAUNCH_DATE -> textOrNa(scheme.schemeLaunchDate)

        ComparisonField.LIFECYCLE_STATUS -> {
            val st = scheme.resolvedSchemeStatus
            if (st.equals("unknown", ignoreCase = true)) {
                ComparisonCellValue(normalizedKey = "unknown", kind = ComparisonValueKind.UNKNOWN)
            } else {
                ComparisonCellValue(normalizedKey = st.lowercase(), kind = ComparisonValueKind.NORMAL, displayValue = st)
            }
        }

        ComparisonField.APPLICATION_STATUS -> {
            val app = scheme.resolvedApplicationStatus
            if (app.equals("unknown", ignoreCase = true)) {
                ComparisonCellValue(normalizedKey = "unknown", kind = ComparisonValueKind.UNKNOWN)
            } else {
                ComparisonCellValue(normalizedKey = app.lowercase(), kind = ComparisonValueKind.NORMAL, displayValue = app)
            }
        }

        ComparisonField.VERIFICATION_STATUS -> {
            val ver = scheme.resolvedVerificationStatus
            ComparisonCellValue(normalizedKey = ver.lowercase(), kind = ComparisonValueKind.NORMAL, displayValue = ver)
        }

        ComparisonField.SOURCE_METADATA -> {
            val officialName = scheme.sourceName?.trim()?.takeIf { it.isNotEmpty() }
            val officialUrl = scheme.sourceUrl?.trim()?.takeIf { it.isNotEmpty() }
            val provenance = scheme.catalogueSource?.trim()?.takeIf { it.isNotEmpty() }
                ?: scheme.sourcePlatform?.trim()?.takeIf { it.isNotEmpty() }

            val parts = listOfNotNull(officialName, officialUrl)
            when {
                parts.isNotEmpty() -> {
                    val text = parts.joinToString(" • ")
                    ComparisonCellValue(normalizedKey = text.lowercase(), kind = ComparisonValueKind.NORMAL, displayValue = text)
                }
                provenance != null -> ComparisonCellValue(
                    normalizedKey = "provenance:${provenance.lowercase()}",
                    kind = ComparisonValueKind.NORMAL,
                    displayValue = provenance,
                    rawList = listOf(provenance)
                )
                else -> ComparisonCellValue(normalizedKey = "__NOT_AVAILABLE__", kind = ComparisonValueKind.NOT_AVAILABLE)
            }
        }

        ComparisonField.DATA_COMPLETENESS -> {
            val verified = countVerifiedCompletenessFlags(scheme.dataCompleteness)
            ComparisonCellValue(
                normalizedKey = "completeness:$verified",
                kind = ComparisonValueKind.NORMAL,
                verifiedCount = verified
            )
        }
    }
}

fun hasMeaningfulDifference(field: ComparisonField, schemes: List<SchemeRecord>): Boolean {
    if (schemes.size < 2) return false
    val keys = schemes.map { extractComparisonCell(it, field).normalizedKey }.distinct()
    return keys.size > 1
}

data class SchemeComparisonUiState(
    val selectedIds: List<String> = emptyList(),
    val comparedSchemes: List<SchemeRecord> = emptyList(),
    val failedIds: List<String> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)

class SchemeComparisonViewModel(
    private val schemeRepository: SchemeRepository = try {
        App.instance.schemeRepository
    } catch (_: Exception) {
        SchemeRepository()
    },
    private val comparisonRepository: SchemeComparisonRepository = try {
        App.instance.comparisonRepository
    } catch (_: Exception) {
        SchemeComparisonRepository()
    },
    autoObserve: Boolean = true
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        SchemeComparisonUiState(selectedIds = comparisonRepository.selectedSchemeIds.value)
    )
    val uiState: StateFlow<SchemeComparisonUiState> = _uiState.asStateFlow()

    private var activeLoadJob: Job? = null

    init {
        if (autoObserve) {
            viewModelScope.launch {
                comparisonRepository.selectedSchemeIds.collectLatest { ids ->
                    loadSchemesForIds(ids)
                }
            }
        }
    }

    fun loadSchemesForIds(ids: List<String> = comparisonRepository.selectedSchemeIds.value) {
        val cleanIds = ids.map { it.trim().uppercase() }.filter { it.isNotEmpty() }.distinct().take(3)
        activeLoadJob?.cancel()

        if (cleanIds.isEmpty()) {
            _uiState.value = SchemeComparisonUiState(
                selectedIds = emptyList(),
                comparedSchemes = emptyList(),
                failedIds = emptyList(),
                isLoading = false,
                errorMessage = null
            )
            return
        }

        activeLoadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    selectedIds = cleanIds,
                    isLoading = true,
                    errorMessage = null,
                    failedIds = emptyList()
                )
            }

            try {
                // Fetch latest live records in parallel from SchemeRepository (single source of truth)
                val fetchedPairs = coroutineScope {
                    cleanIds.map { id ->
                        async { id to schemeRepository.getSchemeById(id) }
                    }.awaitAll()
                }

                val successes = mutableListOf<SchemeRecord>()
                val failures = mutableListOf<String>()
                var firstError: Throwable? = null

                for ((id, res) in fetchedPairs) {
                    res.fold(
                        onSuccess = { successes.add(it) },
                        onFailure = { err ->
                            failures.add(id)
                            if (firstError == null) firstError = err
                        }
                    )
                }

                _uiState.value = SchemeComparisonUiState(
                    selectedIds = cleanIds,
                    comparedSchemes = successes,
                    failedIds = failures,
                    isLoading = false,
                    errorMessage = if (successes.isEmpty()) {
                        firstError?.message ?: "Failed to load selected schemes for comparison."
                    } else null
                )
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    fun removeScheme(schemeId: String) {
        comparisonRepository.removeScheme(schemeId)
        // If autoObserve is disabled (e.g. direct unit test), also refresh directly
        if (_uiState.value.selectedIds != comparisonRepository.selectedSchemeIds.value) {
            loadSchemesForIds(comparisonRepository.selectedSchemeIds.value)
        }
    }

    fun clearAll() {
        comparisonRepository.clearAll()
        _uiState.value = SchemeComparisonUiState()
    }

    fun retry() {
        loadSchemesForIds(comparisonRepository.selectedSchemeIds.value)
    }
}
