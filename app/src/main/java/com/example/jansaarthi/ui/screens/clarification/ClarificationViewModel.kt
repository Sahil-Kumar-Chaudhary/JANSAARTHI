package com.example.jansaarthi.ui.screens.clarification

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.jansaarthi.App
import com.example.jansaarthi.data.model.ClarificationAnswerRecord
import com.example.jansaarthi.data.model.ClarificationQuestion
import com.example.jansaarthi.data.model.ClarificationSessionResponse
import com.example.jansaarthi.data.model.ClarifyAnswerRequest
import com.example.jansaarthi.data.model.RecommendationRequest
import com.example.jansaarthi.data.repository.ClarificationSessionExpiredException
import com.example.jansaarthi.data.repository.RecommendationAuthException
import com.example.jansaarthi.data.repository.RecommendationRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ClarificationDraftAnswer(
    val selectedOptionId: String? = null,
    val selectedValue: String? = null,
    val freeText: String = "",
    val skipped: Boolean = false
)

enum class ClarificationErrorKind {
    NONE,
    AUTH,
    EXPIRED,
    NETWORK_OR_SERVICE,
    VALIDATION
}

data class ClarificationUiState(
    val sessionId: String? = null,
    val isStarting: Boolean = true,
    val isSubmitting: Boolean = false,
    val isCompleting: Boolean = false,
    val questionStack: List<ClarificationQuestion> = emptyList(),
    val currentStepIndex: Int = 0,
    val readyReviewScreen: Boolean = false,
    val sessionSnapshot: ClarificationSessionResponse? = null,
    val draftsByQuestionId: Map<String, ClarificationDraftAnswer> = emptyMap(),
    val submittedAnswers: List<ClarificationAnswerRecord> = emptyList(),
    val validationErrorKey: String? = null,
    val errorKind: ClarificationErrorKind = ClarificationErrorKind.NONE,
    val errorMessage: String? = null,
    val navigateToRecommendationsEvent: Boolean = false
) {
    val activeQuestion: ClarificationQuestion?
        get() = if (readyReviewScreen) null else questionStack.getOrNull(currentStepIndex)

    val activeDraft: ClarificationDraftAnswer
        get() {
            val qId = activeQuestion?.safeQuestionId ?: return ClarificationDraftAnswer()
            return draftsByQuestionId[qId] ?: ClarificationDraftAnswer()
        }

    val canNavigateBackToPreviousQuestion: Boolean
        get() = readyReviewScreen && questionStack.isNotEmpty() || currentStepIndex > 0

    val displayStepNumber: Int
        get() = currentStepIndex + 1

    val isBusy: Boolean
        get() = isStarting || isSubmitting || isCompleting
}

class ClarificationViewModel(
    private val repository: RecommendationRepository = try {
        App.instance.recommendationRepository
    } catch (_: Exception) {
        RecommendationRepository()
    },
    autoInitialize: Boolean = true
) : ViewModel() {

    private val _uiState = MutableStateFlow(ClarificationUiState())
    val uiState: StateFlow<ClarificationUiState> = _uiState.asStateFlow()

    init {
        if (autoInitialize) {
            initializeFlow()
        }
    }

    fun initializeFlow() {
        val editSessionId = repository.editClarificationSessionId.value
        val seed = repository.pendingClarificationSeed.value ?: repository.pendingRequest.value ?: RecommendationRequest()
        if (!editSessionId.isNullOrBlank()) {
            loadSessionForEditing(editSessionId)
        } else {
            startFreshSession(seed)
        }
    }

    fun startFreshSession(seed: RecommendationRequest = repository.pendingClarificationSeed.value ?: RecommendationRequest()) {
        if (_uiState.value.isSubmitting || _uiState.value.isCompleting) return

        viewModelScope.launch {
            _uiState.update {
                ClarificationUiState(
                    isStarting = true,
                    errorKind = ClarificationErrorKind.NONE,
                    errorMessage = null
                )
            }

            try {
                val res = repository.startClarification(seed)
                res.fold(
                    onSuccess = { session ->
                        val q = session.currentQuestion
                        if (!session.clarificationNeeded || q == null) {
                            // Profile & stated need already clear -> generate & jump directly to Recommendations
                            val sid = session.sessionId.orEmpty()
                            if (sid.isNotBlank()) {
                                completeAndNavigateInternal(sid, seed)
                            } else {
                                repository.setPendingRequest(seed)
                                _uiState.update {
                                    it.copy(isStarting = false, navigateToRecommendationsEvent = true)
                                }
                            }
                        } else {
                            _uiState.update {
                                it.copy(
                                    sessionId = session.sessionId,
                                    isStarting = false,
                                    questionStack = listOf(q),
                                    currentStepIndex = 0,
                                    readyReviewScreen = false,
                                    sessionSnapshot = session,
                                    submittedAnswers = session.safeAnswers
                                )
                            }
                        }
                    },
                    onFailure = { err -> handleRepositoryError(err) }
                )
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    fun loadSessionForEditing(sessionId: String) {
        viewModelScope.launch {
            _uiState.update {
                ClarificationUiState(isStarting = true)
            }
            try {
                val res = repository.getClarificationSession(sessionId)
                res.fold(
                    onSuccess = { session ->
                        val answers = session.safeAnswers
                        val reconstructedStack = mutableListOf<ClarificationQuestion>()
                        val drafts = linkedMapOf<String, ClarificationDraftAnswer>()

                        for (ans in answers) {
                            val qId = ans.safeQuestionId
                            if (qId.isNotEmpty()) {
                                reconstructedStack.add(syntheticQuestionPlaceholder(qId, ans.safeField))
                                drafts[qId] = ClarificationDraftAnswer(
                                    selectedOptionId = ans.selectedOptionId,
                                    selectedValue = ans.selectedValue,
                                    freeText = ans.freeText.orEmpty(),
                                    skipped = ans.skipped
                                )
                            }
                        }

                        session.currentQuestion?.let { activeQ ->
                            if (reconstructedStack.none { it.safeQuestionId == activeQ.safeQuestionId }) {
                                reconstructedStack.add(activeQ)
                            } else {
                                val idx = reconstructedStack.indexOfFirst { it.safeQuestionId == activeQ.safeQuestionId }
                                if (idx >= 0) {
                                    reconstructedStack[idx] = activeQ
                                }
                                Unit
                            }
                        }

                        // Refresh full options for step 0 if only answers exist via start? No, backend snapshot already has currentQuestion
                        val targetIdx = (reconstructedStack.size - 1).coerceAtLeast(0)
                        _uiState.update {
                            it.copy(
                                sessionId = session.sessionId,
                                isStarting = false,
                                questionStack = reconstructedStack,
                                currentStepIndex = targetIdx,
                                readyReviewScreen = session.currentQuestion == null && reconstructedStack.isNotEmpty(),
                                sessionSnapshot = session,
                                draftsByQuestionId = drafts,
                                submittedAnswers = answers
                            )
                        }
                    },
                    onFailure = { err -> handleRepositoryError(err) }
                )
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    fun selectOption(optionId: String?, value: String?) {
        val q = _uiState.value.activeQuestion ?: return
        val qId = q.safeQuestionId
        val existing = _uiState.value.draftsByQuestionId[qId] ?: ClarificationDraftAnswer()
        val updated = existing.copy(
            selectedOptionId = optionId,
            selectedValue = value,
            skipped = false
        )
        _uiState.update {
            it.copy(
                draftsByQuestionId = it.draftsByQuestionId + (qId to updated),
                validationErrorKey = null,
                errorMessage = null,
                errorKind = ClarificationErrorKind.NONE
            )
        }
    }

    fun updateFreeText(text: String) {
        val q = _uiState.value.activeQuestion ?: return
        val qId = q.safeQuestionId
        val existing = _uiState.value.draftsByQuestionId[qId] ?: ClarificationDraftAnswer()
        val updated = existing.copy(
            freeText = text,
            skipped = false
        )
        _uiState.update {
            it.copy(
                draftsByQuestionId = it.draftsByQuestionId + (qId to updated),
                validationErrorKey = null,
                errorMessage = null,
                errorKind = ClarificationErrorKind.NONE
            )
        }
    }

    fun submitCurrentAnswer(skipQuestion: Boolean = false) {
        val state = _uiState.value
        if (state.isBusy) return
        val q = state.activeQuestion ?: return
        val sid = state.sessionId ?: return

        val qId = q.safeQuestionId
        val draft = state.draftsByQuestionId[qId] ?: ClarificationDraftAnswer()

        if (!skipQuestion) {
            val selectedOpt = q.safeOptions.find {
                it.safeId == draft.selectedOptionId || it.safeValue == draft.selectedValue
            }
            val needsText = selectedOpt?.requiresFreeText == true || q.inputType == "free_text"
            val hasOption = selectedOpt != null || !draft.selectedValue.isNullOrBlank()
            val hasText = draft.freeText.trim().isNotEmpty()

            if (!hasOption && !hasText) {
                _uiState.update { it.copy(validationErrorKey = "select_or_text") }
                return
            }
            if (needsText && !hasText) {
                _uiState.update { it.copy(validationErrorKey = "other_text") }
                return
            }
        }

        val request = ClarifyAnswerRequest(
            sessionId = sid,
            questionId = qId,
            selectedOptionId = if (skipQuestion) null else draft.selectedOptionId,
            selectedValue = if (skipQuestion) null else draft.selectedValue,
            freeText = if (skipQuestion) null else draft.freeText.trim().takeIf { it.isNotEmpty() },
            skipped = skipQuestion,
            allowEdit = true
        )

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSubmitting = true,
                    validationErrorKey = null,
                    errorMessage = null,
                    errorKind = ClarificationErrorKind.NONE
                )
            }

            try {
                val res = repository.submitClarificationAnswer(request)
                res.fold(
                    onSuccess = { updatedSession ->
                        val nextQ = updatedSession.currentQuestion
                        val prefixStack = state.questionStack.take(state.currentStepIndex + 1)
                        if (nextQ != null) {
                            val cleanNext = if (prefixStack.any { it.safeQuestionId == nextQ.safeQuestionId }) {
                                prefixStack
                            } else {
                                prefixStack + nextQ
                            }
                            val nextIdx = cleanNext.indexOfFirst { it.safeQuestionId == nextQ.safeQuestionId }
                                .takeIf { it >= 0 } ?: (cleanNext.size - 1)
                            _uiState.update {
                                it.copy(
                                    isSubmitting = false,
                                    questionStack = cleanNext,
                                    currentStepIndex = nextIdx,
                                    readyReviewScreen = false,
                                    sessionSnapshot = updatedSession,
                                    submittedAnswers = updatedSession.safeAnswers
                                )
                            }
                        } else {
                            _uiState.update {
                                it.copy(
                                    isSubmitting = false,
                                    questionStack = prefixStack,
                                    readyReviewScreen = true,
                                    sessionSnapshot = updatedSession,
                                    submittedAnswers = updatedSession.safeAnswers
                                )
                            }
                        }
                    },
                    onFailure = { err -> handleRepositoryError(err) }
                )
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    fun navigateToPreviousStep(): Boolean {
        val state = _uiState.value
        if (state.isBusy) return true

        if (state.readyReviewScreen && state.questionStack.isNotEmpty()) {
            _uiState.update {
                it.copy(
                    readyReviewScreen = false,
                    currentStepIndex = state.questionStack.lastIndex,
                    validationErrorKey = null,
                    errorMessage = null,
                    errorKind = ClarificationErrorKind.NONE
                )
            }
            return true
        }

        if (state.currentStepIndex > 0) {
            _uiState.update {
                it.copy(
                    currentStepIndex = state.currentStepIndex - 1,
                    validationErrorKey = null,
                    errorMessage = null,
                    errorKind = ClarificationErrorKind.NONE
                )
            }
            return true
        }
        return false
    }

    fun completeAndFindSchemes() {
        val state = _uiState.value
        if (state.isBusy) return
        val sid = state.sessionId ?: return

        viewModelScope.launch {
            completeAndNavigateInternal(
                sessionId = sid,
                fallbackSeed = repository.pendingClarificationSeed.value ?: RecommendationRequest()
            )
        }
    }

    private suspend fun completeAndNavigateInternal(
        sessionId: String,
        fallbackSeed: RecommendationRequest
    ) {
        _uiState.update {
            it.copy(
                isCompleting = true,
                errorKind = ClarificationErrorKind.NONE,
                errorMessage = null
            )
        }
        try {
            val completeRes = repository.completeClarification(sessionId = sessionId, limit = 25, useRag = true)
            completeRes.fold(
                onSuccess = {
                    repository.setEditClarificationSessionId(null)
                    _uiState.update {
                        it.copy(
                            isStarting = false,
                            isCompleting = false,
                            navigateToRecommendationsEvent = true
                        )
                    }
                },
                onFailure = { err ->
                    repository.setPendingRequest(fallbackSeed)
                    handleRepositoryError(err)
                }
            )
        } catch (e: CancellationException) {
            throw e
        }
    }

    fun consumeNavigationEvent() {
        _uiState.update { it.copy(navigateToRecommendationsEvent = false) }
    }

    fun retryLastAction() {
        val state = _uiState.value
        if (state.sessionId == null || state.errorKind == ClarificationErrorKind.EXPIRED) {
            startFreshSession()
        } else if (state.readyReviewScreen) {
            completeAndFindSchemes()
        } else if (state.activeQuestion != null) {
            _uiState.update {
                it.copy(
                    errorKind = ClarificationErrorKind.NONE,
                    errorMessage = null
                )
            }
        } else {
            initializeFlow()
        }
    }

    private fun handleRepositoryError(err: Throwable) {
        val kind = when (err) {
            is RecommendationAuthException -> ClarificationErrorKind.AUTH
            is ClarificationSessionExpiredException -> ClarificationErrorKind.EXPIRED
            else -> ClarificationErrorKind.NETWORK_OR_SERVICE
        }
        _uiState.update {
            it.copy(
                isStarting = false,
                isSubmitting = false,
                isCompleting = false,
                errorKind = kind,
                errorMessage = err.message ?: "Unable to continue clarification right now."
            )
        }
    }

    private fun syntheticQuestionPlaceholder(questionId: String, field: String): ClarificationQuestion {
        val options = when (questionId) {
            "purpose" -> listOf(
                com.example.jansaarthi.data.model.ClarificationOption("purpose_starting_business", "Starting a business", "Starting a new business"),
                com.example.jansaarthi.data.model.ClarificationOption("purpose_business_expansion", "Business expansion", "Business expansion"),
                com.example.jansaarthi.data.model.ClarificationOption("purpose_working_capital", "Working capital", "Working capital for business"),
                com.example.jansaarthi.data.model.ClarificationOption("purpose_equipment", "Equipment purchase", "Equipment and machinery purchase"),
                com.example.jansaarthi.data.model.ClarificationOption("purpose_education", "Education assistance", "Education scholarship assistance"),
                com.example.jansaarthi.data.model.ClarificationOption("purpose_agriculture", "Agriculture assistance", "Agriculture and farmer support"),
                com.example.jansaarthi.data.model.ClarificationOption("purpose_housing", "Housing", "Housing and shelter assistance"),
                com.example.jansaarthi.data.model.ClarificationOption("purpose_healthcare", "Healthcare", "Healthcare and medical assistance"),
                com.example.jansaarthi.data.model.ClarificationOption("purpose_other", "Other", "__OTHER__", requiresFreeText = true)
            )
            "occupation" -> listOf(
                com.example.jansaarthi.data.model.ClarificationOption("occ_farmer", "Farmer", "Farmer"),
                com.example.jansaarthi.data.model.ClarificationOption("occ_student", "Student", "Student"),
                com.example.jansaarthi.data.model.ClarificationOption("occ_street_vendor", "Street vendor", "Street vendor"),
                com.example.jansaarthi.data.model.ClarificationOption("occ_shopkeeper", "Permanent shopkeeper", "Permanent shopkeeper"),
                com.example.jansaarthi.data.model.ClarificationOption("occ_artisan", "Artisan", "Artisan"),
                com.example.jansaarthi.data.model.ClarificationOption("occ_self_employed", "Self-employed", "Self-employed"),
                com.example.jansaarthi.data.model.ClarificationOption("occ_other", "Other", "__OTHER__", requiresFreeText = true),
                com.example.jansaarthi.data.model.ClarificationOption("occ_not_sure", "Not sure", "__NOT_SURE__", isUncertain = true)
            )
            "businessType" -> listOf(
                com.example.jansaarthi.data.model.ClarificationOption("biz_retail", "Retail shop", "Retail shop"),
                com.example.jansaarthi.data.model.ClarificationOption("biz_kirana", "Kirana store", "Kirana store"),
                com.example.jansaarthi.data.model.ClarificationOption("biz_manufacturing", "Manufacturing", "Manufacturing enterprise"),
                com.example.jansaarthi.data.model.ClarificationOption("biz_service", "Service business", "Service business"),
                com.example.jansaarthi.data.model.ClarificationOption("biz_street_side", "Street-side business", "Street-side vendor"),
                com.example.jansaarthi.data.model.ClarificationOption("biz_other", "Other", "__OTHER__", requiresFreeText = true)
            )
            "state" -> listOf(
                com.example.jansaarthi.data.model.ClarificationOption("state_maharashtra", "Maharashtra", "Maharashtra"),
                com.example.jansaarthi.data.model.ClarificationOption("state_gujarat", "Gujarat", "Gujarat"),
                com.example.jansaarthi.data.model.ClarificationOption("state_up", "Uttar Pradesh", "Uttar Pradesh"),
                com.example.jansaarthi.data.model.ClarificationOption("state_mp", "Madhya Pradesh", "Madhya Pradesh"),
                com.example.jansaarthi.data.model.ClarificationOption("state_kerala", "Kerala", "Kerala"),
                com.example.jansaarthi.data.model.ClarificationOption("state_haryana", "Haryana", "Haryana"),
                com.example.jansaarthi.data.model.ClarificationOption("state_tn", "Tamil Nadu", "Tamil Nadu"),
                com.example.jansaarthi.data.model.ClarificationOption("state_assam", "Assam", "Assam"),
                com.example.jansaarthi.data.model.ClarificationOption("state_jharkhand", "Jharkhand", "Jharkhand"),
                com.example.jansaarthi.data.model.ClarificationOption("state_other", "Enter another state", "__OTHER__", requiresFreeText = true),
                com.example.jansaarthi.data.model.ClarificationOption("state_not_sure", "Not sure / Prefer not to say", "__NOT_SURE__", isUncertain = true)
            )
            "areaType" -> listOf(
                com.example.jansaarthi.data.model.ClarificationOption("area_urban", "Urban / City", "Urban"),
                com.example.jansaarthi.data.model.ClarificationOption("area_rural", "Rural / Village", "Rural"),
                com.example.jansaarthi.data.model.ClarificationOption("area_not_sure", "Not sure", "__NOT_SURE__", isUncertain = true)
            )
            "educationLevel" -> listOf(
                com.example.jansaarthi.data.model.ClarificationOption("edu_school", "School / Pre-Matric / 10th-12th", "School (Pre-Matric / 12th)"),
                com.example.jansaarthi.data.model.ClarificationOption("edu_ug", "Undergraduate / Diploma", "Undergraduate / Graduate"),
                com.example.jansaarthi.data.model.ClarificationOption("edu_pg", "Postgraduate / Master's", "Postgraduate"),
                com.example.jansaarthi.data.model.ClarificationOption("edu_other", "Other", "__OTHER__", requiresFreeText = true)
            )
            "incomeRange" -> listOf(
                com.example.jansaarthi.data.model.ClarificationOption("inc_low", "Below Rs. 1,00,000 / year", "90000"),
                com.example.jansaarthi.data.model.ClarificationOption("inc_mid_low", "Rs. 1,00,000 - Rs. 3,00,000 / year", "200000"),
                com.example.jansaarthi.data.model.ClarificationOption("inc_mid", "Rs. 3,00,000 - Rs. 8,00,000 / year", "500000"),
                com.example.jansaarthi.data.model.ClarificationOption("inc_above", "Above Rs. 8,00,000 / year", "900000"),
                com.example.jansaarthi.data.model.ClarificationOption("inc_not_sure", "Not sure", "__NOT_SURE__", isUncertain = true)
            )
            else -> emptyList()
        }
        return ClarificationQuestion(
            questionId = questionId,
            field = field,
            inputType = if (options.isEmpty()) "free_text" else "single_choice_with_text",
            optional = true,
            options = options
        )
    }
}
