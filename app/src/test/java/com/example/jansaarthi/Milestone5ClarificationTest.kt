package com.example.jansaarthi

import com.example.jansaarthi.data.model.ClarificationAnswerRecord
import com.example.jansaarthi.data.model.ClarificationOption
import com.example.jansaarthi.data.model.ClarificationQuestion
import com.example.jansaarthi.data.model.ClarificationSessionResponse
import com.example.jansaarthi.data.model.ClarifyAnswerRequest
import com.example.jansaarthi.data.model.ClarifyCompleteRequest
import com.example.jansaarthi.data.model.CompletedClarificationMeta
import com.example.jansaarthi.data.model.ProfileSaveCandidate
import com.example.jansaarthi.data.model.RecommendationItem
import com.example.jansaarthi.data.model.RecommendationRequest
import com.example.jansaarthi.data.model.RecommendationResponse
import com.example.jansaarthi.data.model.User
import com.example.jansaarthi.data.model.mergeClarificationCandidatesIntoUser
import com.example.jansaarthi.data.network.RecommendationApi
import com.example.jansaarthi.data.repository.RecommendationRepository
import com.example.jansaarthi.data.repository.SavedSchemeRepository
import com.example.jansaarthi.data.repository.SchemeComparisonRepository
import com.example.jansaarthi.ui.navigation.Routes
import com.example.jansaarthi.ui.screens.clarification.ClarificationErrorKind
import com.example.jansaarthi.ui.screens.clarification.ClarificationViewModel
import com.example.jansaarthi.ui.screens.recommendations.RecommendationsViewModel
import com.google.gson.Gson
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import retrofit2.Response
import java.io.File
import java.io.IOException
import javax.xml.parsers.DocumentBuilderFactory

@OptIn(ExperimentalCoroutinesApi::class)
class Milestone5ClarificationTest {

    private val gson = Gson()
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun qOccupation(): ClarificationQuestion = ClarificationQuestion(
        questionId = "occupation",
        field = "occupation",
        prompt = "Which best describes your current occupation or work role?",
        reason = "Helps separate shopkeeper and street vendor programs.",
        inputType = "single_choice_with_text",
        optional = true,
        options = listOf(
            ClarificationOption("occ_shopkeeper", "Permanent shopkeeper", "Permanent shopkeeper"),
            ClarificationOption("occ_street_vendor", "Street vendor", "Street vendor"),
            ClarificationOption("occ_farmer", "Farmer", "Farmer"),
            ClarificationOption("occ_other", "Other", "__OTHER__", requiresFreeText = true),
            ClarificationOption("occ_not_sure", "Not sure", "__NOT_SURE__", isUncertain = true)
        )
    )

    private fun qBusinessType(): ClarificationQuestion = ClarificationQuestion(
        questionId = "businessType",
        field = "businessType",
        prompt = "What type of business or shop activity do you run?",
        reason = "Keeps kirana/retail shops separate from street vendors.",
        inputType = "single_choice_with_text",
        optional = true,
        options = listOf(
            ClarificationOption("biz_kirana", "Kirana store", "Kirana store"),
            ClarificationOption("biz_retail", "Retail shop", "Retail shop"),
            ClarificationOption("biz_other", "Other", "__OTHER__", requiresFreeText = true)
        )
    )

    private fun qState(): ClarificationQuestion = ClarificationQuestion(
        questionId = "state",
        field = "state",
        prompt = "Which state or union territory are you located in?",
        reason = "Helps surface state-specific schemes.",
        inputType = "single_choice_with_text",
        optional = true,
        options = listOf(
            ClarificationOption("state_gujarat", "Gujarat", "Gujarat"),
            ClarificationOption("state_maharashtra", "Maharashtra", "Maharashtra"),
            ClarificationOption("state_other", "Enter another state", "__OTHER__", requiresFreeText = true)
        )
    )

    private class FakeClarifyApi : RecommendationApi {
        var autoCompleteOnStart = false
        var failNextAnswerWithIo = false
        var answerDelayGate: CompletableDeferred<Unit>? = null
        var return410OnAnswer = false
        var startCalls = 0
        var answerCalls = 0
        var completeCalls = 0
        val receivedAnswers = mutableListOf<ClarifyAnswerRequest>()

        override suspend fun getRecommendations(
            token: String, requirement: String?, purpose: String?, category: String?, limit: Int?, useRag: Boolean?
        ): Response<RecommendationResponse> = Response.success(RecommendationResponse(status = "success"))

        override suspend fun postRecommendations(
            token: String, request: RecommendationRequest
        ): Response<RecommendationResponse> = Response.success(RecommendationResponse(status = "success"))

        override suspend fun startClarification(
            token: String, request: RecommendationRequest
        ): Response<ClarificationSessionResponse> {
            startCalls++
            if (autoCompleteOnStart) {
                return Response.success(
                    ClarificationSessionResponse(
                        status = "success",
                        sessionId = "cs_complete_ready_001",
                        sessionStatus = "not_needed",
                        clarificationNeeded = false,
                        readyForRecommendations = true,
                        currentQuestion = null
                    )
                )
            }
            return Response.success(
                ClarificationSessionResponse(
                    status = "success",
                    sessionId = "cs_test_session_001",
                    sessionStatus = "active",
                    clarificationNeeded = true,
                    readyForRecommendations = false,
                    canCompleteEarly = true,
                    stepNumber = 1,
                    currentQuestion = ClarificationQuestion(
                        questionId = "occupation",
                        field = "occupation",
                        prompt = "Which best describes your current occupation?",
                        reason = "Distinguishes street vendors from permanent shopkeepers.",
                        inputType = "single_choice_with_text",
                        optional = true,
                        options = listOf(
                            ClarificationOption("occ_shopkeeper", "Permanent shopkeeper", "Permanent shopkeeper"),
                            ClarificationOption("occ_farmer", "Farmer", "Farmer"),
                            ClarificationOption("occ_other", "Other", "__OTHER__", requiresFreeText = true)
                        )
                    ),
                    answers = emptyList()
                )
            )
        }

        override suspend fun submitClarificationAnswer(
            token: String, request: ClarifyAnswerRequest
        ): Response<ClarificationSessionResponse> {
            answerCalls++
            answerDelayGate?.await()
            if (failNextAnswerWithIo) {
                failNextAnswerWithIo = false
                throw IOException("Network dropped")
            }
            if (return410OnAnswer) {
                return Response.error(
                    410,
                    """{"status":"error","code":"CLARIFICATION_SESSION_EXPIRED","message":"Session expired."}"""
                        .toResponseBody("application/json".toMediaTypeOrNull())
                )
            }

            // Simulate rewinding if already answered
            val existingIdx = receivedAnswers.indexOfFirst { it.questionId == request.questionId }
            if (existingIdx >= 0) {
                while (receivedAnswers.size > existingIdx) {
                    receivedAnswers.removeAt(receivedAnswers.lastIndex)
                }
            }
            receivedAnswers.add(request)

            val answerRecords = receivedAnswers.map { req ->
                ClarificationAnswerRecord(
                    questionId = req.questionId,
                    field = req.questionId,
                    selectedOptionId = req.selectedOptionId,
                    selectedValue = req.selectedValue,
                    freeText = req.freeText,
                    resolvedValue = if (req.skipped) null else (req.freeText ?: req.selectedValue),
                    displayLabel = if (req.skipped) "Skipped" else (req.freeText ?: req.selectedValue),
                    skipped = req.skipped
                )
            }

            // Adaptive branching: Permanent shopkeeper asks businessType -> Farmer skips businessType & asks state
            val nextQuestion = when (request.questionId) {
                "occupation" -> if (request.selectedValue == "Farmer") {
                    ClarificationQuestion(
                        questionId = "state",
                        field = "state",
                        prompt = "Which state are you located in?",
                        inputType = "single_choice_with_text",
                        optional = true,
                        options = listOf(ClarificationOption("state_gujarat", "Gujarat", "Gujarat"))
                    )
                } else {
                    ClarificationQuestion(
                        questionId = "businessType",
                        field = "businessType",
                        prompt = "What type of business do you run?",
                        inputType = "single_choice_with_text",
                        optional = true,
                        options = listOf(
                            ClarificationOption("biz_kirana", "Kirana store", "Kirana store"),
                            ClarificationOption("biz_other", "Other", "__OTHER__", requiresFreeText = true)
                        )
                    )
                }
                else -> null
            }

            return Response.success(
                ClarificationSessionResponse(
                    status = "success",
                    sessionId = request.sessionId,
                    sessionStatus = "active",
                    clarificationNeeded = nextQuestion != null,
                    readyForRecommendations = nextQuestion == null,
                    canCompleteEarly = true,
                    stepNumber = answerRecords.size + if (nextQuestion != null) 1 else 0,
                    currentQuestion = nextQuestion,
                    answers = answerRecords
                )
            )
        }

        override suspend fun completeClarification(
            token: String, request: ClarifyCompleteRequest
        ): Response<RecommendationResponse> {
            completeCalls++
            return Response.success(
                RecommendationResponse(
                    status = "success",
                    totalRecommendations = 1,
                    recommendations = listOf(
                        RecommendationItem(
                            schemeId = "SCH002",
                            schemeName = "Pradhan Mantri Mudra Yojana",
                            category = "Business & Entrepreneurship",
                            relevanceClassification = "Relevant to the stated goal",
                            eligibilityStatus = "Not yet assessed",
                            verificationStatus = "Unverified"
                        )
                    ),
                    clarificationSession = CompletedClarificationMeta(
                        sessionId = request.sessionId,
                        originalRequirement = "Expand my shop",
                        answers = listOf(
                            ClarificationAnswerRecord(
                                questionId = "occupation",
                                field = "occupation",
                                selectedOptionId = "occ_shopkeeper",
                                resolvedValue = "Permanent shopkeeper",
                                displayLabel = "Permanent shopkeeper"
                            ),
                            ClarificationAnswerRecord(
                                questionId = "businessType",
                                field = "businessType",
                                skipped = true,
                                displayLabel = "Skipped"
                            )
                        ),
                        profileSaveCandidates = listOf(
                            ProfileSaveCandidate(
                                field = "occupation",
                                label = "Occupation",
                                currentSavedValue = "Unknown",
                                newValue = "Permanent shopkeeper",
                                displayNewValue = "Permanent shopkeeper"
                            )
                        )
                    )
                )
            )
        }

        override suspend fun getClarificationSession(
            token: String, sessionId: String
        ): Response<ClarificationSessionResponse> = Response.success(
            ClarificationSessionResponse(
                status = "success",
                sessionId = sessionId,
                sessionStatus = "completed",
                clarificationNeeded = false,
                readyForRecommendations = true,
                answers = listOf(
                    ClarificationAnswerRecord(
                        questionId = "occupation",
                        field = "occupation",
                        selectedOptionId = "occ_shopkeeper",
                        selectedValue = "Permanent shopkeeper",
                        resolvedValue = "Permanent shopkeeper"
                    )
                )
            )
        )
    }

    @Test
    fun clarificationJsonParsing_parsesQuestionsAnswersAndProfileSaveCandidates() {
        val rawJson = """
            {
              "status": "success",
              "sessionId": "cs_abc12345",
              "clarificationNeeded": true,
              "readyForRecommendations": false,
              "stepNumber": 1,
              "currentQuestion": {
                "questionId": "occupation",
                "field": "occupation",
                "prompt": "What is your occupation?",
                "reason": "Clarifies vendor vs fixed shop",
                "inputType": "single_choice_with_text",
                "optional": true,
                "options": [
                  { "id": "occ_other", "label": "Other", "value": "__OTHER__", "requiresFreeText": true }
                ]
              },
              "profileSaveCandidates": [
                { "field": "state", "label": "State", "currentSavedValue": null, "newValue": "Gujarat", "displayNewValue": "Gujarat" }
              ]
            }
        """.trimIndent()

        val parsed = gson.fromJson(rawJson, ClarificationSessionResponse::class.java)
        assertEquals("cs_abc12345", parsed.sessionId)
        assertTrue(parsed.clarificationNeeded)
        assertEquals("occupation", parsed.currentQuestion?.safeQuestionId)
        assertTrue(parsed.currentQuestion?.safeOptions?.first()?.requiresFreeText == true)
        assertEquals("Gujarat", parsed.safeSaveCandidates.first().safeNewValueString)
    }

    @Test
    fun interactiveClarificationFlow_supportsSelectionOtherFreeTextSkipBackEditAndFindSchemes() = runTest {
        val fakeApi = FakeClarifyApi()
        val repo = RecommendationRepository(api = fakeApi, tokenProvider = { "valid-jwt" }, ioDispatcher = testDispatcher)
        repo.setPendingClarificationSeed(RecommendationRequest(requirement = "I need financial assistance to expand my shop"))

        val vm = ClarificationViewModel(repository = repo, autoInitialize = true)
        advanceUntilIdle()

        // Step 1: Occupation question loaded
        assertFalse(vm.uiState.value.isStarting)
        assertEquals("occupation", vm.uiState.value.activeQuestion?.safeQuestionId)

        // Cannot submit blank answer
        vm.submitCurrentAnswer(skipQuestion = false)
        assertEquals("select_or_text", vm.uiState.value.validationErrorKey)

        // Choose Permanent shopkeeper -> moves to Step 2 (businessType)
        vm.selectOption("occ_shopkeeper", "Permanent shopkeeper")
        vm.submitCurrentAnswer(skipQuestion = false)
        advanceUntilIdle()

        assertEquals(2, vm.uiState.value.displayStepNumber)
        assertEquals("businessType", vm.uiState.value.activeQuestion?.safeQuestionId)

        // Select "Other" -> requires non-empty freeText
        vm.selectOption("biz_other", "__OTHER__")
        vm.submitCurrentAnswer(skipQuestion = false)
        assertEquals("other_text", vm.uiState.value.validationErrorKey)

        vm.updateFreeText("Hardware retail shop")
        assertEquals("Hardware retail shop", vm.uiState.value.activeDraft.freeText)

        // Navigate back to Step 1 -> restores Permanent shopkeeper draft cleanly
        assertTrue(vm.navigateToPreviousStep())
        assertEquals(1, vm.uiState.value.displayStepNumber)
        assertEquals("occ_shopkeeper", vm.uiState.value.activeDraft.selectedOptionId)

        // Edit Step 1 to Farmer -> adaptive Step 2 switches from businessType to state!
        vm.selectOption("occ_farmer", "Farmer")
        vm.submitCurrentAnswer(skipQuestion = false)
        advanceUntilIdle()
        assertEquals("state", vm.uiState.value.activeQuestion?.safeQuestionId)

        // Skip optional state question -> moves to Ready review screen without crash
        vm.submitCurrentAnswer(skipQuestion = true)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.readyReviewScreen)
        assertTrue(vm.uiState.value.submittedAnswers.last().skipped)

        // Final action: Find My Schemes completes and emits navigation event with preloaded backend response
        vm.completeAndFindSchemes()
        advanceUntilIdle()
        assertEquals(1, fakeApi.completeCalls)
        assertTrue(vm.uiState.value.navigateToRecommendationsEvent)
        assertNotNull(repo.preloadedRecommendationResponse.value)
    }

    @Test
    fun completeProfile_autoAdvancesDirectlyToRecommendationsWithoutShowingQuestions() = runTest {
        val fakeApi = FakeClarifyApi().apply { autoCompleteOnStart = true }
        val repo = RecommendationRepository(api = fakeApi, tokenProvider = { "valid-jwt" }, ioDispatcher = testDispatcher)
        val vm = ClarificationViewModel(repository = repo, autoInitialize = true)
        advanceUntilIdle()

        assertEquals(1, fakeApi.startCalls)
        assertEquals(1, fakeApi.completeCalls)
        assertTrue(vm.uiState.value.navigateToRecommendationsEvent)
        assertNotNull(repo.preloadedRecommendationResponse.value)
    }

    @Test
    fun clarificationSubmission_guardsDuplicates_retriesNetworkErrors_andHandlesExpired410() = runTest {
        val fakeApi = FakeClarifyApi()
        val repo = RecommendationRepository(api = fakeApi, tokenProvider = { "valid-jwt" }, ioDispatcher = testDispatcher)
        val vm = ClarificationViewModel(repository = repo, autoInitialize = true)
        advanceUntilIdle()

        // Duplicate submit prevention while in-flight
        val gate = CompletableDeferred<Unit>()
        fakeApi.answerDelayGate = gate
        vm.selectOption("occ_shopkeeper", "Permanent shopkeeper")
        vm.submitCurrentAnswer()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.isSubmitting)

        vm.submitCurrentAnswer() // Ignored while busy
        assertEquals(1, fakeApi.answerCalls)

        gate.complete(Unit)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isSubmitting)

        // Network failure -> keeps draft & question so retry works cleanly
        fakeApi.failNextAnswerWithIo = true
        vm.selectOption("biz_kirana", "Kirana store")
        vm.submitCurrentAnswer()
        advanceUntilIdle()
        assertEquals(ClarificationErrorKind.NETWORK_OR_SERVICE, vm.uiState.value.errorKind)
        assertEquals("businessType", vm.uiState.value.activeQuestion?.safeQuestionId)

        vm.submitCurrentAnswer()
        advanceUntilIdle()
        assertEquals(ClarificationErrorKind.NONE, vm.uiState.value.errorKind)

        // Expired session 410 handled explicitly
        vm.navigateToPreviousStep()
        fakeApi.return410OnAnswer = true
        vm.submitCurrentAnswer()
        advanceUntilIdle()
        assertEquals(ClarificationErrorKind.EXPIRED, vm.uiState.value.errorKind)
    }

    @Test
    fun recommendationsPreloadedResponse_andExplicitProfileSaveNeverWritesSkippedOrBlankValues() = runTest {
        val fakeApi = FakeClarifyApi()
        val repo = RecommendationRepository(api = fakeApi, tokenProvider = { "valid-jwt" }, ioDispatcher = testDispatcher)
        repo.completeClarification("cs_test_session_001")
        advanceUntilIdle()

        val recsVm = RecommendationsViewModel(
            repository = repo,
            autoLoad = true,
            savedRepository = SavedSchemeRepository(tokenProvider = { "valid-jwt" }, ioDispatcher = testDispatcher),
            comparisonRepository = SchemeComparisonRepository()
        )
        advanceUntilIdle()

        // Preloaded response populates RecommendationsViewModel immediately
        assertEquals("SCH002", recsVm.uiState.value.response?.safeRecommendations?.first()?.canonicalId)
        assertEquals(setOf("occupation"), recsVm.uiState.value.selectedSaveFields)

        // Test safe profile merging rules (skipped / uncertain / blank never overwrite)
        val existingUser = User(
            id = "u1",
            name = "Test User",
            mobile = "9999000001",
            occupation = "Unknown",
            state = "Maharashtra",
            businessType = "Existing Retail"
        )
        val unsafeCandidates = listOf(
            ProfileSaveCandidate("occupation", "Occupation", "Unknown", "Not sure", "Not sure"),
            ProfileSaveCandidate("businessType", "Business Type", "Existing Retail", "", "Skipped"),
            ProfileSaveCandidate("state", "State", "Maharashtra", "__NOT_SURE__", "Not sure")
        )
        assertNull(mergeClarificationCandidatesIntoUser(existingUser, unsafeCandidates))

        val validCandidates = listOf(
            ProfileSaveCandidate("occupation", "Occupation", "Unknown", "Permanent shopkeeper", "Permanent shopkeeper"),
            ProfileSaveCandidate("annualFamilyIncome", "Annual Family Income", null, 200000.0, "Rs. 2,00,000")
        )
        val merged = mergeClarificationCandidatesIntoUser(existingUser, validCandidates)
        assertNotNull(merged)
        assertEquals("Permanent shopkeeper", merged?.occupation)
        assertEquals(200000, merged?.annualFamilyIncome)
        assertEquals("Maharashtra", merged?.state)
        assertEquals("Existing Retail", merged?.businessType)
    }

    @Test
    fun milestone5RoutesAndEnglishHindiLocalizationStrings_haveFullKeyParityAndRequiredCopy() {
        assertEquals("clarify", Routes.CLARIFY)

        val enFile = listOf(File("src/main/res/values/strings.xml"), File("app/src/main/res/values/strings.xml")).firstOrNull { it.exists() }
        val hiFile = listOf(File("src/main/res/values-hi/strings.xml"), File("app/src/main/res/values-hi/strings.xml")).firstOrNull { it.exists() }
        assertNotNull(enFile)
        assertNotNull(hiFile)

        fun parseStringKeys(file: File): Map<String, String> {
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            val nodes = doc.getElementsByTagName("string")
            val out = linkedMapOf<String, String>()
            for (i in 0 until nodes.length) {
                val item = nodes.item(i)
                val name = item.attributes?.getNamedItem("name")?.nodeValue ?: continue
                out[name] = item.textContent.orEmpty().replace("\\'", "'").replace("\\\"", "\"")
            }
            return out
        }

        val enMap = parseStringKeys(enFile!!)
        val hiMap = parseStringKeys(hiFile!!)

        val m5Keys = enMap.keys.filter {
            it.startsWith("clarify_") || it.startsWith("rec_clarify_") || it.startsWith("rec_save_profile_")
        }
        assertTrue("Expected comprehensive Milestone 5 string keys", m5Keys.size >= 45)

        for (key in m5Keys) {
            assertTrue("Empty EN string for $key", enMap[key].orEmpty().trim().isNotEmpty())
            assertTrue("Missing/empty HI string for $key", hiMap[key].orEmpty().trim().isNotEmpty())
        }

        // Exact UI text requirements check
        assertEquals("Let's understand your needs", enMap["clarify_header_title"])
        assertEquals("Answer a few questions so we can find more relevant government schemes.", enMap["clarify_header_subtitle"])
        assertEquals("Find My Schemes", enMap["clarify_find_schemes"])
        assertEquals("Edit Answers", enMap["rec_clarify_edit_answers"])
        assertEquals("Would you like to save these details to your profile?", enMap["rec_save_profile_offer_title"])
    }
}
