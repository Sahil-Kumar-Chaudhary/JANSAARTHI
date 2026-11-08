package com.example.jansaarthi

import com.example.jansaarthi.data.model.ClarificationSessionResponse
import com.example.jansaarthi.data.model.ClarifyAnswerRequest
import com.example.jansaarthi.data.model.ClarifyCompleteRequest
import com.example.jansaarthi.data.model.RecommendationRequest
import com.example.jansaarthi.data.model.RecommendationResponse
import com.example.jansaarthi.data.network.RecommendationApi
import com.example.jansaarthi.data.repository.RecommendationAuthException
import com.example.jansaarthi.data.repository.RecommendationNotFoundException
import com.example.jansaarthi.data.repository.RecommendationRepository
import com.example.jansaarthi.data.repository.RecommendationServiceException
import com.example.jansaarthi.data.repository.RecommendationValidationException
import com.example.jansaarthi.ui.navigation.Routes
import com.example.jansaarthi.ui.screens.recommendations.EligibilityTier
import com.example.jansaarthi.ui.screens.recommendations.RecommendationErrorType
import com.example.jansaarthi.ui.screens.recommendations.RecommendationsViewModel
import com.example.jansaarthi.ui.screens.recommendations.RelevanceTier
import com.example.jansaarthi.ui.screens.recommendations.classifyEligibilityTier
import com.example.jansaarthi.ui.screens.recommendations.classifyRelevanceTier
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class RecommendationIntegrationTest {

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

    private fun sampleBackendJson(includeClarificationItem: Boolean = true): String {
        val svanidhiBlock = if (includeClarificationItem) """
            ,{
              "schemeId": "SCH005",
              "schemeName": "PM SVANidhi",
              "category": "Business & Entrepreneurship",
              "subcategory": null,
              "ministry": "Ministry of Housing & Urban Affairs",
              "department": null,
              "governmentLevel": "Central",
              "applicableStates": [],
              "relevantDescription": "Street vendor working capital",
              "targetGroupOrPurpose": "Street vendor working capital",
              "relevanceClassification": "Potentially relevant",
              "reasons": [
                "Recorded scheme purpose is 'Street vendor working capital', which overlaps with your stated goal ('Working capital for business expansion'), subject to occupational clarification.",
                "Recorded scheme target is 'Street vendor working capital'. Your profile occupation ('Shopkeeper', business type: 'Retail Kirana Store') does not confirm street vendor / hawker status — clarification is required and no occupation match is claimed."
              ],
              "matchingProfileFactors": [
                { "field": "category", "value": "Business & Entrepreneurship", "detail": "Matches interpreted goal domain category" },
                { "field": "purpose", "value": "Working capital for business expansion", "detail": "Matched terms: working, capital" }
              ],
              "missingInformation": [
                "Clarification required on whether applicant meets recorded target 'Street vendor working capital' (street vendor / hawker); current profile occupation is 'Shopkeeper', business type: 'Retail Kirana Store'",
                "Verified scheme eligibility rules and applicant conditions"
              ],
              "occupationAssessment": {
                "status": "Clarification required",
                "clarificationRequired": true,
                "userOccupation": "Shopkeeper",
                "userBusinessType": "Retail Kirana Store",
                "schemeRecordedTarget": "Street vendor working capital",
                "summary": "Recorded scheme target is 'Street vendor working capital'. Clarification is required and no occupation match is claimed."
              },
              "eligibilityStatus": "Not yet assessed",
              "eligibilityAssessment": {
                "status": "Not yet assessed",
                "isVerified": false,
                "summary": "Official scheme eligibility rules have not been verified in the database. Target group categorization is not proof of eligibility.",
                "evaluatedCriteria": [],
                "pendingCriteria": ["Verified scheme eligibility rules"]
              },
              "verificationStatus": "Unverified",
              "schemeStatus": "unknown",
              "applicationStatus": "unknown",
              "sourceMetadata": {
                "catalogueSource": "myScheme.gov.in",
                "sourcePlatform": "myScheme.gov.in",
                "sourceName": null,
                "sourceUrl": null,
                "officialApplicationUrl": null,
                "officialGuidelinesUrl": null,
                "dataCompleteness": {
                  "hasVerifiedEligibility": false,
                  "hasVerifiedBenefits": false,
                  "hasVerifiedDocuments": false,
                  "hasVerifiedApplicationProcess": false,
                  "hasOfficialApplicationUrl": false,
                  "hasVerifiedStatus": false,
                  "hasTraceableOfficialSource": false
                }
              }
            }
        """.trimIndent() else ""

        return """
        {
          "status": "success",
          "generatedAt": "2026-11-29T12:00:00.000Z",
          "disclaimer": "Recommendations reflect topical relevance to your profile and stated goal. They do not confirm scheme eligibility.",
          "profileSummary": {
            "availableFields": ["age", "state", "occupation", "businessType", "purpose"],
            "missingFields": ["scCategory", "annualFamilyIncome"],
            "state": "Maharashtra",
            "district": "Pune",
            "occupation": "Shopkeeper",
            "businessType": "Retail Kirana Store",
            "purpose": "Working capital for business expansion",
            "educationLevel": null,
            "areaType": "Urban",
            "socialCategoryProvided": false,
            "incomeProvided": false,
            "ageProvided": true
          },
          "interpretedRequirement": {
            "effectiveQuery": "Working capital for business expansion Retail Kirana Store Shopkeeper",
            "source": "request",
            "detectedIntents": ["business_expansion"],
            "targetCategories": ["Business & Entrepreneurship"],
            "ragStatus": "applied"
          },
          "totalRecommendations": ${if (includeClarificationItem) 2 else 1},
          "recommendations": [
            {
              "schemeId": "SCH002",
              "schemeName": "Pradhan Mantri Mudra Yojana",
              "category": "Business & Entrepreneurship",
              "subcategory": null,
              "ministry": "Ministry of Finance",
              "department": null,
              "governmentLevel": "Central",
              "applicableStates": [],
              "relevantDescription": "Micro-enterprise credit",
              "targetGroupOrPurpose": "Micro-enterprise credit",
              "relevanceClassification": "Relevant to the stated goal",
              "reasons": [
                "Recorded scheme purpose is 'Micro-enterprise credit', which relates to your stated goal."
              ],
              "matchingProfileFactors": [
                { "field": "category", "value": "Business & Entrepreneurship", "detail": "Matches interpreted goal domain category" },
                { "field": "occupation", "value": "Shopkeeper", "detail": "Business/occupation profile aligns with Micro-enterprise credit" }
              ],
              "missingInformation": [
                "Verified scheme eligibility rules and applicant conditions",
                "Verified benefit amounts, loan limits, or subsidy details"
              ],
              "occupationAssessment": {
                "status": "Domain aligned",
                "clarificationRequired": false,
                "userOccupation": "Shopkeeper",
                "userBusinessType": "Retail Kirana Store",
                "schemeRecordedTarget": "Micro-enterprise credit",
                "summary": "Your business occupation ('Shopkeeper') aligns with general enterprise scheme target 'Micro-enterprise credit'."
              },
              "eligibilityStatus": "Not yet assessed",
              "eligibilityAssessment": {
                "status": "Not yet assessed",
                "isVerified": false,
                "summary": "Official scheme eligibility rules have not been verified in the database.",
                "evaluatedCriteria": [],
                "pendingCriteria": ["Verified scheme eligibility rules"]
              },
              "verificationStatus": "Unverified",
              "schemeStatus": "unknown",
              "applicationStatus": "unknown",
              "sourceMetadata": {
                "catalogueSource": "myScheme.gov.in",
                "sourcePlatform": "myScheme.gov.in",
                "sourceName": null,
                "sourceUrl": null,
                "officialApplicationUrl": null,
                "officialGuidelinesUrl": null,
                "dataCompleteness": {
                  "hasVerifiedEligibility": false,
                  "hasVerifiedBenefits": false,
                  "hasVerifiedDocuments": false,
                  "hasVerifiedApplicationProcess": false,
                  "hasOfficialApplicationUrl": false,
                  "hasVerifiedStatus": false,
                  "hasTraceableOfficialSource": false
                }
              }
            }
            $svanidhiBlock
          ]
        }
        """.trimIndent()
    }

    // 1. Recommendation response JSON parsing + no score leakage
    @Test
    fun testRecommendationResponseJsonParsing() {
        val parsed = gson.fromJson(sampleBackendJson(includeClarificationItem = true), RecommendationResponse::class.java)

        assertEquals("success", parsed.status)
        assertEquals(2, parsed.resolvedTotal)
        assertEquals(2, parsed.safeRecommendations.size)
        assertEquals("Shopkeeper", parsed.profileSummary?.occupation)
        assertEquals(listOf("scCategory", "annualFamilyIncome"), parsed.profileSummary?.safeMissingFields)
        assertEquals("applied", parsed.interpretedRequirement?.ragStatus)

        val first = parsed.safeRecommendations[0]
        assertEquals("SCH002", first.canonicalId)
        assertEquals("Pradhan Mantri Mudra Yojana", first.displayName)
        assertEquals("Relevant to the stated goal", first.resolvedRelevanceClassification)
        assertEquals("Not yet assessed", first.resolvedEligibilityStatus)
        assertEquals("Unverified", first.resolvedVerificationStatus)
        assertFalse(first.occupationAssessment?.needsClarification ?: true)

        val second = parsed.safeRecommendations[1]
        assertEquals("SCH005", second.canonicalId)
        assertEquals("Potentially relevant", second.resolvedRelevanceClassification)
        assertTrue(second.occupationAssessment?.needsClarification == true)
        assertEquals("Street vendor working capital", second.occupationAssessment?.schemeRecordedTarget)
        assertFalse(second.safeMatchingProfileFactors.any { it.field == "occupation" })

        // Verify no DTO field holds or serializes matchPercentage / internalScore / mobile
        val reSerialized = gson.toJson(parsed)
        assertFalse(reSerialized.contains("matchPercentage"))
        assertFalse(reSerialized.contains("internalScore"))
        assertFalse(reSerialized.contains("\"mobile\""))
    }

    // 2. Nullable & sparse JSON fields safety
    @Test
    fun testNullableAndSparseFieldsSafety() {
        val sparseJson = """
        {
          "status": "success",
          "profileSummary": { "availableFields": null, "missingFields": null, "state": null },
          "recommendations": [
            {
              "schemeId": null,
              "schemeName": "",
              "category": null,
              "applicableStates": null,
              "reasons": null,
              "matchingProfileFactors": null,
              "missingInformation": null,
              "occupationAssessment": null,
              "eligibilityAssessment": null,
              "sourceMetadata": null
            }
          ]
        }
        """.trimIndent()

        val parsed = gson.fromJson(sparseJson, RecommendationResponse::class.java)
        assertEquals(1, parsed.resolvedTotal)
        val item = parsed.safeRecommendations.first()
        assertEquals("", item.canonicalId)
        assertEquals("Unnamed Scheme", item.displayName)
        assertEquals("Uncategorized", item.resolvedCategory)
        assertEquals("Insufficient information", item.resolvedRelevanceClassification)
        assertEquals("Not yet assessed", item.resolvedEligibilityStatus)
        assertEquals("Unverified", item.resolvedVerificationStatus)
        assertEquals("unknown", item.resolvedSchemeStatus)
        assertTrue(item.safeReasons.isEmpty())
        assertTrue(item.safeMatchingProfileFactors.isEmpty())
        assertTrue(item.safeMissingInformation.isEmpty())
        assertTrue(item.safeApplicableStates.isEmpty())
    }

    // 3. GET and POST Retrofit wire request construction + JWT header + zero cross-user PII
    @Test
    fun testRetrofitGetAndPostRequestConstructionAndJwtHeader() = runTest {
        val capturedRequests = mutableListOf<Pair<Request, String?>>()
        val responseJson = sampleBackendJson(includeClarificationItem = false)

        val interceptor = Interceptor { chain ->
            val req = chain.request()
            val bodyString = req.body?.let { body ->
                val buf = Buffer()
                body.writeTo(buf)
                buf.readUtf8()
            }
            capturedRequests.add(req to bodyString)
            okhttp3.Response.Builder()
                .request(req)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(responseJson.toResponseBody("application/json".toMediaTypeOrNull()))
                .build()
        }

        val okHttp = OkHttpClient.Builder().addInterceptor(interceptor).build()
        val api = Retrofit.Builder()
            .baseUrl("http://10.0.2.2:3000/")
            .client(okHttp)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(RecommendationApi::class.java)

        val repo = RecommendationRepository(
            api = api,
            tokenProvider = { "jwt.header.token" },
            ioDispatcher = testDispatcher
        )

        // GET saved profile + query param
        val getResult = repo.fetchRecommendations(RecommendationRequest(requirement = "crop insurance", limit = 5))
        assertTrue(getResult.isSuccess)
        val (getReq, getBody) = capturedRequests[0]
        assertEquals("GET", getReq.method)
        assertEquals("Bearer jwt.header.token", getReq.header("Authorization"))
        assertEquals("crop insurance", getReq.url.queryParameter("requirement"))
        assertEquals("5", getReq.url.queryParameter("limit"))
        assertNull(getBody)

        // POST with transient overrides -> serialized JSON must never contain userId or mobile
        val postResult = repo.fetchRecommendations(
            RecommendationRequest(
                requirement = "  working capital  ",
                occupation = "Kirana shop owner",
                state = "Gujarat",
                annualFamilyIncome = 150000.0
            )
        )
        assertTrue(postResult.isSuccess)
        val (postReq, postBody) = capturedRequests[1]
        assertEquals("POST", postReq.method)
        assertEquals("Bearer jwt.header.token", postReq.header("Authorization"))
        assertNotNull(postBody)
        assertTrue(postBody!!.contains("\"requirement\":\"working capital\""))
        assertTrue(postBody.contains("\"occupation\":\"Kirana shop owner\""))
        assertTrue(postBody.contains("\"state\":\"Gujarat\""))
        assertFalse(postBody.contains("userId"))
        assertFalse(postBody.contains("mobile"))
    }

    // 4. Repository error handling: missing token, 400, 401, 404, 500, 503, network failure, cancellation
    @Test
    fun testRepositoryHttpAndNetworkErrorsAndCancellation() = runTest {
        fun apiWithHttpError(code: Int, json: String): RecommendationApi = object : RecommendationApi {
            override suspend fun getRecommendations(
                token: String, requirement: String?, purpose: String?, category: String?, limit: Int?, useRag: Boolean?
            ): Response<RecommendationResponse> = Response.error(
                code, json.toResponseBody("application/json".toMediaTypeOrNull())
            )
            override suspend fun postRecommendations(
                token: String, request: RecommendationRequest
            ): Response<RecommendationResponse> = Response.error(
                code, json.toResponseBody("application/json".toMediaTypeOrNull())
            )
            override suspend fun startClarification(
                token: String, request: RecommendationRequest
            ): Response<ClarificationSessionResponse> = throw UnsupportedOperationException()
            override suspend fun submitClarificationAnswer(
                token: String, request: ClarifyAnswerRequest
            ): Response<ClarificationSessionResponse> = throw UnsupportedOperationException()
            override suspend fun completeClarification(
                token: String, request: ClarifyCompleteRequest
            ): Response<RecommendationResponse> = throw UnsupportedOperationException()
            override suspend fun getClarificationSession(
                token: String, sessionId: String
            ): Response<ClarificationSessionResponse> = throw UnsupportedOperationException()
        }

        // Missing JWT token
        val noTokenRepo = RecommendationRepository(api = apiWithHttpError(200, "{}"), tokenProvider = { null }, ioDispatcher = testDispatcher)
        val noTokenRes = noTokenRepo.getRecommendations()
        assertTrue(noTokenRes.exceptionOrNull() is RecommendationAuthException)

        // 400 Validation Error
        val repo400 = RecommendationRepository(
            api = apiWithHttpError(400, """{"status":"error","code":"INVALID_RECOMMENDATION_INPUT","message":"Parameter 'limit' must be a positive integer."}"""),
            tokenProvider = { "valid" },
            ioDispatcher = testDispatcher
        )
        val res400 = repo400.getRecommendations()
        assertTrue(res400.exceptionOrNull() is RecommendationValidationException)
        assertTrue(res400.exceptionOrNull()?.message?.contains("limit") == true)

        // 401 Unauthorized
        val repo401 = RecommendationRepository(
            api = apiWithHttpError(401, """{"status":"error","code":"UNAUTHORIZED","message":"Token expired"}"""),
            tokenProvider = { "expired" },
            ioDispatcher = testDispatcher
        )
        assertTrue(repo401.getRecommendations().exceptionOrNull() is RecommendationAuthException)

        // 404 User not found
        val repo404 = RecommendationRepository(
            api = apiWithHttpError(404, """{"status":"error","code":"USER_NOT_FOUND","message":"Profile missing"}"""),
            tokenProvider = { "valid" },
            ioDispatcher = testDispatcher
        )
        assertTrue(repo404.getRecommendations().exceptionOrNull() is RecommendationNotFoundException)

        // 500 & 503 Server / DB errors
        val repo500 = RecommendationRepository(
            api = apiWithHttpError(500, """{"status":"error","code":"RECOMMENDATION_FAILED","message":"Internal error"}"""),
            tokenProvider = { "valid" },
            ioDispatcher = testDispatcher
        )
        val err500 = repo500.getRecommendations().exceptionOrNull() as? RecommendationServiceException
        assertEquals(500, err500?.httpCode)

        val repo503 = RecommendationRepository(
            api = apiWithHttpError(503, """{"status":"error","code":"DATABASE_UNAVAILABLE","message":"Database disconnected"}"""),
            tokenProvider = { "valid" },
            ioDispatcher = testDispatcher
        )
        val err503 = repo503.getRecommendations().exceptionOrNull() as? RecommendationServiceException
        assertEquals(503, err503?.httpCode)

        // Network IOException
        val ioApi = object : RecommendationApi {
            override suspend fun getRecommendations(
                token: String, requirement: String?, purpose: String?, category: String?, limit: Int?, useRag: Boolean?
            ): Response<RecommendationResponse> = throw IOException("Connection refused")
            override suspend fun postRecommendations(
                token: String, request: RecommendationRequest
            ): Response<RecommendationResponse> = throw IOException("Connection refused")
            override suspend fun startClarification(
                token: String, request: RecommendationRequest
            ): Response<ClarificationSessionResponse> = throw IOException("Connection refused")
            override suspend fun submitClarificationAnswer(
                token: String, request: ClarifyAnswerRequest
            ): Response<ClarificationSessionResponse> = throw IOException("Connection refused")
            override suspend fun completeClarification(
                token: String, request: ClarifyCompleteRequest
            ): Response<RecommendationResponse> = throw IOException("Connection refused")
            override suspend fun getClarificationSession(
                token: String, sessionId: String
            ): Response<ClarificationSessionResponse> = throw IOException("Connection refused")
        }
        val repoIo = RecommendationRepository(api = ioApi, tokenProvider = { "valid" }, ioDispatcher = testDispatcher)
        assertTrue(repoIo.getRecommendations().exceptionOrNull() is IOException)

        // Coroutine CancellationException propagation
        val blockingApi = object : RecommendationApi {
            override suspend fun getRecommendations(
                token: String, requirement: String?, purpose: String?, category: String?, limit: Int?, useRag: Boolean?
            ): Response<RecommendationResponse> {
                CompletableDeferred<Unit>().await()
                throw AssertionError("Should be cancelled")
            }
            override suspend fun postRecommendations(
                token: String, request: RecommendationRequest
            ): Response<RecommendationResponse> = throw UnsupportedOperationException()
            override suspend fun startClarification(
                token: String, request: RecommendationRequest
            ): Response<ClarificationSessionResponse> = throw UnsupportedOperationException()
            override suspend fun submitClarificationAnswer(
                token: String, request: ClarifyAnswerRequest
            ): Response<ClarificationSessionResponse> = throw UnsupportedOperationException()
            override suspend fun completeClarification(
                token: String, request: ClarifyCompleteRequest
            ): Response<RecommendationResponse> = throw UnsupportedOperationException()
            override suspend fun getClarificationSession(
                token: String, sessionId: String
            ): Response<ClarificationSessionResponse> = throw UnsupportedOperationException()
        }
        val cancelRepo = RecommendationRepository(api = blockingApi, tokenProvider = { "valid" }, ioDispatcher = testDispatcher)
        var cancelledProperly = false
        val job = launch {
            try {
                cancelRepo.getRecommendations()
            } catch (_: CancellationException) {
                cancelledProperly = true
            }
        }
        advanceUntilIdle()
        job.cancel()
        advanceUntilIdle()
        assertTrue(cancelledProperly)
    }

    // 5. ViewModel loading, empty response, error & retry, and saved-profile reset
    @Test
    fun testViewModelStatesEmptyAndRetry() = runTest {
        var callCount = 0
        val emptyJson = """
        {
          "status": "success",
          "totalRecommendations": 0,
          "emptyReason": "No stated requirement, purpose, occupation, or business goal is available yet.",
          "profileSummary": { "availableFields": [], "missingFields": ["state", "occupation"] },
          "recommendations": []
        }
        """.trimIndent()
        val deferredGate = CompletableDeferred<Response<RecommendationResponse>>()

        val stagedApi = object : RecommendationApi {
            override suspend fun getRecommendations(
                token: String, requirement: String?, purpose: String?, category: String?, limit: Int?, useRag: Boolean?
            ): Response<RecommendationResponse> {
                callCount++
                return when (callCount) {
                    1 -> deferredGate.await()
                    2 -> Response.success(gson.fromJson(emptyJson, RecommendationResponse::class.java))
                    else -> Response.success(gson.fromJson(sampleBackendJson(), RecommendationResponse::class.java))
                }
            }
            override suspend fun postRecommendations(
                token: String, request: RecommendationRequest
            ): Response<RecommendationResponse> = Response.success(
                gson.fromJson(sampleBackendJson(), RecommendationResponse::class.java)
            )
            override suspend fun startClarification(
                token: String, request: RecommendationRequest
            ): Response<ClarificationSessionResponse> = throw UnsupportedOperationException()
            override suspend fun submitClarificationAnswer(
                token: String, request: ClarifyAnswerRequest
            ): Response<ClarificationSessionResponse> = throw UnsupportedOperationException()
            override suspend fun completeClarification(
                token: String, request: ClarifyCompleteRequest
            ): Response<RecommendationResponse> = throw UnsupportedOperationException()
            override suspend fun getClarificationSession(
                token: String, sessionId: String
            ): Response<ClarificationSessionResponse> = throw UnsupportedOperationException()
        }

        val repo = RecommendationRepository(api = stagedApi, tokenProvider = { "valid-jwt" }, ioDispatcher = testDispatcher)
        val vm = RecommendationsViewModel(repository = repo, autoLoad = false)

        // Loading state check
        vm.loadRecommendations()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.isLoading)

        // Network failure -> retry -> empty response -> reload full
        deferredGate.completeExceptionally(IOException("Timeout"))
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isLoading)
        assertEquals(RecommendationErrorType.NETWORK, vm.uiState.value.errorType)

        vm.retry()
        advanceUntilIdle()
        assertNull(vm.uiState.value.errorType)
        assertTrue(vm.uiState.value.isEmpty)
        assertTrue(vm.uiState.value.response?.safeRecommendations?.isEmpty() == true)
        assertEquals(
            "No stated requirement, purpose, occupation, or business goal is available yet.",
            vm.uiState.value.response?.emptyReason
        )

        vm.loadSavedProfileRecommendations()
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isEmpty)
        assertEquals(2, vm.uiState.value.response?.safeRecommendations?.size)
    }

    // 6. Relevance classification, eligibility separation, occupation clarification & canonical Scheme Details route
    @Test
    fun testRelevanceEligibilityOccupationAndCanonicalNavigation() {
        assertEquals(RelevanceTier.RELEVANT, classifyRelevanceTier("Relevant to the stated goal"))
        assertEquals(RelevanceTier.POTENTIALLY_RELEVANT, classifyRelevanceTier("Potentially relevant"))
        assertEquals(RelevanceTier.INSUFFICIENT_INFO, classifyRelevanceTier("Insufficient information"))

        assertEquals(EligibilityTier.NOT_YET_ASSESSED, classifyEligibilityTier("Not yet assessed"))
        assertEquals(EligibilityTier.NOT_YET_ASSESSED, classifyEligibilityTier(null))
        assertEquals(EligibilityTier.VERIFIED_ELIGIBLE, classifyEligibilityTier("Verified eligible"))
        assertEquals(EligibilityTier.VERIFIED_INELIGIBLE, classifyEligibilityTier("Verified ineligible"))
        assertEquals(EligibilityTier.UNABLE_TO_DETERMINE, classifyEligibilityTier("Unable to determine"))

        // Canonical scheme details navigation route check
        assertEquals("scheme_details/SCH002", Routes.schemeDetailsRoute(" SCH002 "))
        assertEquals("scheme_details/SCH005", Routes.schemeDetailsRoute("SCH005"))
    }
}
