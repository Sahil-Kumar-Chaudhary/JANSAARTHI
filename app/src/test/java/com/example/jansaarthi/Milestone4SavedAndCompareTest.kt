package com.example.jansaarthi

import com.example.jansaarthi.data.model.ClarificationSessionResponse
import com.example.jansaarthi.data.model.ClarifyAnswerRequest
import com.example.jansaarthi.data.model.ClarifyCompleteRequest
import com.example.jansaarthi.data.model.DeleteSavedSchemeData
import com.example.jansaarthi.data.model.DeleteSavedSchemeResponse
import com.example.jansaarthi.data.model.RecommendationRequest
import com.example.jansaarthi.data.model.RecommendationResponse
import com.example.jansaarthi.data.model.SaveSchemeMutationResponse
import com.example.jansaarthi.data.model.SaveSchemeRequest
import com.example.jansaarthi.data.model.SavedSchemeRecord
import com.example.jansaarthi.data.model.SavedSchemesListResponse
import com.example.jansaarthi.data.model.SchemeDataCompleteness
import com.example.jansaarthi.data.model.SchemeDetailResponse
import com.example.jansaarthi.data.model.SchemeListResponse
import com.example.jansaarthi.data.model.SchemeRecord
import com.example.jansaarthi.data.network.RecommendationApi
import com.example.jansaarthi.data.network.SavedSchemeApi
import com.example.jansaarthi.data.network.SchemeApi
import com.example.jansaarthi.data.repository.ComparisonToggleResult
import com.example.jansaarthi.data.repository.RecommendationRepository
import com.example.jansaarthi.data.repository.SavedSchemeAuthException
import com.example.jansaarthi.data.repository.SavedSchemeErrorType
import com.example.jansaarthi.data.repository.SavedSchemeRepository
import com.example.jansaarthi.data.repository.SchemeComparisonRepository
import com.example.jansaarthi.data.repository.SchemeRepository
import com.example.jansaarthi.ui.navigation.Routes
import com.example.jansaarthi.ui.screens.comparison.ComparisonField
import com.example.jansaarthi.ui.screens.comparison.ComparisonValueKind
import com.example.jansaarthi.ui.screens.comparison.SchemeComparisonViewModel
import com.example.jansaarthi.ui.screens.comparison.countVerifiedCompletenessFlags
import com.example.jansaarthi.ui.screens.comparison.extractComparisonCell
import com.example.jansaarthi.ui.screens.comparison.hasMeaningfulDifference
import com.example.jansaarthi.ui.screens.recommendations.RecommendationsViewModel
import com.example.jansaarthi.ui.screens.saved.SavedSchemesViewModel
import com.example.jansaarthi.ui.screens.saved.formatSavedDateForDisplay
import com.example.jansaarthi.ui.screens.schemes.SchemeDetailsViewModel
import com.example.jansaarthi.ui.screens.schemes.SchemesViewModel
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
class Milestone4SavedAndCompareTest {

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

    private fun makeScheme(
        id: String,
        name: String,
        category: String = "Business & Entrepreneurship",
        subcategory: String? = null,
        govLevel: String? = "Central",
        ministry: String? = "Ministry of Finance",
        department: String? = null,
        states: List<String>? = emptyList(),
        beneficiaries: List<String>? = emptyList(),
        targetGroup: String? = "Financial inclusion",
        launchDate: String? = null,
        schemeStatus: String? = "unknown",
        applicationStatus: String? = "unknown",
        verificationStatus: String? = "Unverified",
        sourceName: String? = null,
        sourceUrl: String? = null,
        catalogueSource: String? = "India.gov / MyScheme Catalogue",
        verifiedFlags: SchemeDataCompleteness? = SchemeDataCompleteness(
            hasVerifiedEligibility = false,
            hasVerifiedBenefits = false,
            hasVerifiedDocuments = false,
            hasVerifiedApplicationProcess = false,
            hasOfficialApplicationUrl = false,
            hasVerifiedStatus = false,
            hasTraceableOfficialSource = false
        )
    ): SchemeRecord = SchemeRecord(
        schemeId = id,
        schemeName = name,
        category = category,
        subcategory = subcategory,
        governmentLevel = govLevel,
        ministry = ministry,
        department = department,
        applicableStates = states,
        targetBeneficiaries = beneficiaries,
        targetGroupOrPurpose = targetGroup,
        schemeLaunchDate = launchDate,
        schemeStatus = schemeStatus,
        applicationStatus = applicationStatus,
        verificationStatus = verificationStatus,
        sourceName = sourceName,
        sourceUrl = sourceUrl,
        catalogueSource = catalogueSource,
        sourcePlatform = "JANSAARTHI",
        dataCompleteness = verifiedFlags
    )

    private class FakeSavedSchemeApi : SavedSchemeApi {
        val backingStore = linkedMapOf<String, SavedSchemeRecord>()
        var failNextSaveWithIo = false
        var failNextRemoveWithIo = false
        var force401 = false
        var return409OnSaveForIds = mutableSetOf<String>()
        var lastAuthHeader: String? = null

        override suspend fun getSavedSchemes(
            token: String,
            page: Int,
            limit: Int
        ): Response<SavedSchemesListResponse> {
            lastAuthHeader = token
            if (force401) {
                val errJson = """{"status":"error","code":"UNAUTHORIZED","message":"Session expired."}"""
                return Response.error(401, errJson.toResponseBody("application/json".toMediaTypeOrNull()))
            }
            val list = backingStore.values.toList()
            return Response.success(
                SavedSchemesListResponse(
                    status = "success",
                    total = list.size,
                    page = page,
                    limit = limit,
                    totalPages = 1,
                    data = list
                )
            )
        }

        override suspend fun saveScheme(
            token: String,
            request: SaveSchemeRequest
        ): Response<SaveSchemeMutationResponse> {
            lastAuthHeader = token
            if (force401) {
                val errJson = """{"status":"error","code":"UNAUTHORIZED","message":"Session expired."}"""
                return Response.error(401, errJson.toResponseBody("application/json".toMediaTypeOrNull()))
            }
            if (failNextSaveWithIo) {
                failNextSaveWithIo = false
                throw IOException("Network timeout")
            }
            val cleanId = request.schemeId.trim().uppercase()
            if (cleanId in return409OnSaveForIds) {
                val existing = backingStore[cleanId] ?: SavedSchemeRecord(
                    schemeId = cleanId,
                    savedAt = "2026-10-26T09:00:00.000Z",
                    isAvailable = true
                )
                backingStore[cleanId] = existing
                val errJson = Gson().toJson(
                    SaveSchemeMutationResponse(
                        status = "error",
                        code = "ALREADY_SAVED",
                        message = "Scheme '$cleanId' is already saved.",
                        data = existing
                    )
                )
                return Response.error(409, errJson.toResponseBody("application/json".toMediaTypeOrNull()))
            }
            val rec = SavedSchemeRecord(
                schemeId = cleanId,
                savedAt = "2026-10-26T10:30:00.000Z",
                isAvailable = true,
                scheme = SchemeRecord(
                    schemeId = cleanId,
                    schemeName = "Scheme $cleanId",
                    category = "Social Welfare",
                    governmentLevel = "Central",
                    verificationStatus = "Unverified",
                    schemeStatus = "unknown",
                    applicationStatus = "unknown"
                )
            )
            backingStore[cleanId] = rec
            return Response.success(
                201,
                SaveSchemeMutationResponse(
                    status = "success",
                    message = "Scheme saved",
                    data = rec
                )
            )
        }

        override suspend fun removeSavedScheme(
            token: String,
            schemeId: String
        ): Response<DeleteSavedSchemeResponse> {
            lastAuthHeader = token
            if (failNextRemoveWithIo) {
                failNextRemoveWithIo = false
                throw IOException("Offline")
            }
            val cleanId = schemeId.trim().uppercase()
            if (backingStore.remove(cleanId) == null) {
                val errJson = """{"status":"error","code":"SAVED_SCHEME_NOT_FOUND","message":"Not found"}"""
                return Response.error(404, errJson.toResponseBody("application/json".toMediaTypeOrNull()))
            }
            return Response.success(
                DeleteSavedSchemeResponse(
                    status = "success",
                    message = "Removed",
                    data = DeleteSavedSchemeData(schemeId = cleanId)
                )
            )
        }
    }

    private class FakeSchemeCatalogueApi(
        private val schemesById: Map<String, SchemeRecord>,
        private val failIds: Set<String> = emptySet()
    ) : SchemeApi {
        override suspend fun getSchemes(
            page: Int,
            limit: Int,
            search: String?,
            category: String?,
            governmentLevel: String?,
            state: String?,
            includeNational: Boolean?,
            schemeStatus: String?,
            sort: String?
        ): Response<SchemeListResponse> {
            val all = schemesById.values.toList()
            return Response.success(
                SchemeListResponse(
                    status = "success",
                    total = all.size,
                    page = page,
                    limit = limit,
                    totalPages = 1,
                    data = all
                )
            )
        }

        override suspend fun getSchemeById(id: String): Response<SchemeDetailResponse> {
            val key = id.trim().uppercase()
            if (key in failIds) {
                throw IOException("Temporary network error loading $key")
            }
            val found = schemesById[key]
                ?: return Response.error(
                    404,
                    """{"status":"error","code":"SCHEME_NOT_FOUND","message":"Scheme not found"}"""
                        .toResponseBody("application/json".toMediaTypeOrNull())
                )
            return Response.success(
                SchemeDetailResponse(
                    status = "success",
                    data = found
                )
            )
        }
    }

    private class FakeRecommendationApi : RecommendationApi {
        override suspend fun getRecommendations(
            token: String,
            requirement: String?,
            purpose: String?,
            category: String?,
            limit: Int?,
            useRag: Boolean?
        ): Response<RecommendationResponse> = Response.success(RecommendationResponse(status = "success"))

        override suspend fun postRecommendations(
            token: String,
            request: RecommendationRequest
        ): Response<RecommendationResponse> = Response.success(RecommendationResponse(status = "success"))

        override suspend fun startClarification(
            token: String,
            request: RecommendationRequest
        ): Response<ClarificationSessionResponse> = Response.success(ClarificationSessionResponse(status = "success"))

        override suspend fun submitClarificationAnswer(
            token: String,
            request: ClarifyAnswerRequest
        ): Response<ClarificationSessionResponse> = Response.success(ClarificationSessionResponse(status = "success"))

        override suspend fun completeClarification(
            token: String,
            request: ClarifyCompleteRequest
        ): Response<RecommendationResponse> = Response.success(RecommendationResponse(status = "success"))

        override suspend fun getClarificationSession(
            token: String,
            sessionId: String
        ): Response<ClarificationSessionResponse> = Response.success(ClarificationSessionResponse(status = "success"))
    }

    @Test
    fun savedSchemeListJsonParsing_parsesAvailableAndUnavailableRecordsCleanly() {
        val rawJson = """
            {
              "status": "success",
              "total": 2,
              "page": 1,
              "limit": 50,
              "totalPages": 1,
              "data": [
                {
                  "schemeId": "SCH001",
                  "savedAt": "2026-10-26T10:30:00.000Z",
                  "isAvailable": true,
                  "unavailableReason": null,
                  "scheme": {
                    "schemeId": "SCH001",
                    "schemeName": "Pradhan Mantri Jan Dhan Yojana",
                    "category": "Financial Services",
                    "subcategory": null,
                    "governmentLevel": "Central",
                    "applicableStates": [],
                    "schemeStatus": "unknown",
                    "applicationStatus": "unknown",
                    "verificationStatus": "Unverified"
                  }
                },
                {
                  "schemeId": "SCH999",
                  "savedAt": "2026-10-25T08:00:00.000Z",
                  "isAvailable": false,
                  "unavailableReason": "This scheme record is no longer available in the catalogue.",
                  "scheme": null
                }
              ]
            }
        """.trimIndent()

        val parsed = gson.fromJson(rawJson, SavedSchemesListResponse::class.java)
        assertEquals(2, parsed.total)
        assertEquals(2, parsed.safeData.size)

        val first = parsed.safeData[0]
        assertEquals("SCH001", first.canonicalId)
        assertTrue(first.isAvailable)
        assertEquals("Pradhan Mantri Jan Dhan Yojana", first.displayName)
        assertEquals("unknown", first.scheme?.resolvedSchemeStatus)
        assertEquals("Unverified", first.scheme?.resolvedVerificationStatus)

        val second = parsed.safeData[1]
        assertEquals("SCH999", second.canonicalId)
        assertFalse(second.isAvailable)
        assertNull(second.scheme)
        assertNotNull(second.unavailableReason)
    }

    @Test
    fun saveAndRemoveScheme_syncsStateOnSuccess_andNeverFalselySavesOnNetworkFailure() = runTest {
        val fakeApi = FakeSavedSchemeApi()
        val repo = SavedSchemeRepository(
            api = fakeApi,
            tokenProvider = { "valid-jwt" },
            ioDispatcher = testDispatcher
        )

        // Failed save due to IOException must NOT mark scheme saved
        fakeApi.failNextSaveWithIo = true
        val offlineRes = repo.saveScheme("sch001")
        assertTrue(offlineRes.isFailure)
        assertFalse(repo.isSaved("SCH001"))
        assertTrue(repo.savedIds.value.isEmpty())

        // Successful save -> adds canonical uppercase ID and bearer token
        val saveRes = repo.saveScheme("sch001")
        assertTrue(saveRes.isSuccess)
        assertEquals("Bearer valid-jwt", fakeApi.lastAuthHeader)
        assertTrue(repo.isSaved("SCH001"))
        assertEquals(1, repo.totalSavedCount.value)

        // Duplicate 409 from server -> syncs record cleanly without duplicating
        fakeApi.return409OnSaveForIds.add("SCH002")
        val dupRes = repo.saveScheme("SCH002")
        assertTrue(dupRes.isSuccess)
        assertTrue(repo.isSaved("SCH002"))
        assertEquals(2, repo.totalSavedCount.value)

        // Failed removal due to IOException must keep scheme saved
        fakeApi.failNextRemoveWithIo = true
        val offlineRemove = repo.removeSavedScheme("SCH001")
        assertTrue(offlineRemove.isFailure)
        assertTrue(repo.isSaved("SCH001"))

        // Confirmed removal removes scheme
        val removeRes = repo.removeSavedScheme("SCH001")
        assertTrue(removeRes.isSuccess)
        assertFalse(repo.isSaved("SCH001"))
        assertEquals(1, repo.totalSavedCount.value)

        // clearLocalState wipes everything on logout
        repo.clearLocalState()
        assertTrue(repo.savedIds.value.isEmpty())
        assertTrue(repo.savedSchemes.value.isEmpty())
        assertEquals(0, repo.totalSavedCount.value)
    }

    @Test
    fun loadSavedSchemes_401Unauthorized_setsAuthErrorAndClearsLocalState() = runTest {
        val fakeApi = FakeSavedSchemeApi().apply { force401 = true }
        val repo = SavedSchemeRepository(
            api = fakeApi,
            tokenProvider = { "expired-jwt" },
            ioDispatcher = testDispatcher
        )

        val result = repo.loadSavedSchemes(forceRefresh = true)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is SavedSchemeAuthException)
        assertEquals(SavedSchemeErrorType.AUTH, repo.errorType.value)
        assertTrue(repo.savedIds.value.isEmpty())
    }

    @Test
    fun savedStateConsistency_syncsLiveAcrossCatalogueDetailsRecommendationsAndSavedScreens() = runTest {
        val fakeSavedApi = FakeSavedSchemeApi()
        val sharedSavedRepo = SavedSchemeRepository(
            api = fakeSavedApi,
            tokenProvider = { "jwt-token" },
            ioDispatcher = testDispatcher
        )
        val sharedComparisonRepo = SchemeComparisonRepository()

        val s1 = makeScheme("SCH001", "PM Jan Dhan")
        val schemeRepo = SchemeRepository(api = FakeSchemeCatalogueApi(mapOf("SCH001" to s1)), ioDispatcher = testDispatcher)
        val recRepo = RecommendationRepository(api = FakeRecommendationApi(), tokenProvider = { "jwt-token" }, ioDispatcher = testDispatcher)

        val catalogueVm = SchemesViewModel(
            repository = schemeRepo,
            autoLoad = false,
            searchDebounceMs = 0L,
            savedRepository = sharedSavedRepo,
            comparisonRepository = sharedComparisonRepo
        )
        val detailsVm = SchemeDetailsViewModel(
            repository = schemeRepo,
            savedRepository = sharedSavedRepo,
            comparisonRepository = sharedComparisonRepo
        )
        val recsVm = RecommendationsViewModel(
            repository = recRepo,
            autoLoad = false,
            savedRepository = sharedSavedRepo,
            comparisonRepository = sharedComparisonRepo
        )
        val savedVm = SavedSchemesViewModel(
            savedRepository = sharedSavedRepo,
            comparisonRepository = sharedComparisonRepo,
            autoLoad = false
        )
        val savedCollectorJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            savedVm.uiState.collect {}
        }

        detailsVm.loadSchemeDetails("SCH001")
        advanceUntilIdle()
        assertFalse(detailsVm.uiState.value.isBookmarked)

        // Toggle save from Catalogue -> synced in Details, Recommendations & Saved screen
        var savedCallbackResult: Result<Boolean>? = null
        catalogueVm.toggleBookmark("SCH001") { savedCallbackResult = it }
        advanceUntilIdle()

        assertEquals(Result.success(true), savedCallbackResult)
        assertTrue("SCH001" in catalogueVm.uiState.value.bookmarkedIds)
        assertTrue(detailsVm.uiState.value.isBookmarked)
        assertTrue("SCH001" in recsVm.uiState.value.bookmarkedIds)
        assertEquals(listOf("SCH001"), savedVm.uiState.value.savedSchemes.map { it.canonicalId })

        // Remove from Saved screen -> un-bookmarked everywhere
        var removeRes: Result<Unit>? = null
        savedVm.removeSavedScheme("SCH001") { removeRes = it }
        advanceUntilIdle()

        assertTrue(removeRes?.isSuccess == true)
        assertFalse("SCH001" in catalogueVm.uiState.value.bookmarkedIds)
        assertFalse(detailsVm.uiState.value.isBookmarked)
        assertFalse("SCH001" in recsVm.uiState.value.bookmarkedIds)
        assertTrue(savedVm.uiState.value.savedSchemes.isEmpty())

        savedCollectorJob.cancel()
    }

    @Test
    fun comparisonSelection_allowsUpToThreeDistinctSchemesWithoutSavingFirst_andRejectsFourth() {
        val repo = SchemeComparisonRepository()

        assertEquals(ComparisonToggleResult.INVALID_ID, repo.toggleScheme("   "))
        assertEquals(ComparisonToggleResult.ADDED, repo.toggleScheme("sch001"))
        assertEquals(ComparisonToggleResult.ADDED, repo.toggleScheme("SCH002"))
        assertEquals(ComparisonToggleResult.ADDED, repo.toggleScheme("SCH005"))
        assertEquals(listOf("SCH001", "SCH002", "SCH005"), repo.selectedSchemeIds.value)
        assertEquals(3, SchemeComparisonRepository.MAX_COMPARISON_SCHEMES)

        // 4th distinct scheme blocked cleanly
        assertEquals(ComparisonToggleResult.MAX_LIMIT_REACHED, repo.toggleScheme("SCH010"))
        assertEquals(listOf("SCH001", "SCH002", "SCH005"), repo.selectedSchemeIds.value)

        // Toggling existing removes it (case-insensitive) and opens slot for SCH010
        assertEquals(ComparisonToggleResult.REMOVED, repo.toggleScheme("sch002"))
        assertEquals(listOf("SCH001", "SCH005"), repo.selectedSchemeIds.value)
        assertEquals(ComparisonToggleResult.ADDED, repo.toggleScheme("SCH010"))
        assertEquals(listOf("SCH001", "SCH005", "SCH010"), repo.selectedSchemeIds.value)

        repo.clearAll()
        assertTrue(repo.selectedSchemeIds.value.isEmpty())
    }

    @Test
    fun comparisonFields_respectDatasetTruthfulnessAndDifferenceDetection() = runTest {
        val s1 = makeScheme(
            id = "SCH001",
            name = "PM Jan Dhan Yojana",
            category = "Financial Services",
            govLevel = "Central",
            ministry = "Ministry of Finance",
            states = emptyList(),
            targetGroup = "Financial inclusion",
            schemeStatus = "unknown",
            applicationStatus = "unknown",
            verificationStatus = "Unverified"
        )
        val s2 = makeScheme(
            id = "SCH002",
            name = "PM-KISAN",
            category = "Agriculture",
            govLevel = "State",
            ministry = "Ministry of Agriculture",
            states = listOf("Maharashtra", "Karnataka"),
            beneficiaries = listOf("Small Farmers", "Marginal Farmers"),
            targetGroup = "Income support for farmers",
            schemeStatus = "unknown",
            applicationStatus = "unknown",
            verificationStatus = "Unverified"
        )

        // Verify all 16 documented comparison fields exist
        assertEquals(16, ComparisonField.values().size)

        // Empty applicableStates MUST produce NOT_AVAILABLE, never "All India"
        val s1States = extractComparisonCell(s1, ComparisonField.APPLICABLE_STATES)
        assertEquals(ComparisonValueKind.NOT_AVAILABLE, s1States.kind)
        assertNull(s1States.displayValue)

        // Populated applicableStates shows states verbatim
        val s2States = extractComparisonCell(s2, ComparisonField.APPLICABLE_STATES)
        assertEquals(ComparisonValueKind.NORMAL, s2States.kind)
        assertEquals("Maharashtra, Karnataka", s2States.displayValue)

        // Unknown lifecycle/application statuses remain UNKNOWN
        assertEquals(ComparisonValueKind.UNKNOWN, extractComparisonCell(s1, ComparisonField.LIFECYCLE_STATUS).kind)
        assertEquals(ComparisonValueKind.UNKNOWN, extractComparisonCell(s1, ComparisonField.APPLICATION_STATUS).kind)

        // Missing optional fields remain NOT_AVAILABLE
        assertEquals(ComparisonValueKind.NOT_AVAILABLE, extractComparisonCell(s1, ComparisonField.SUBCATEGORY).kind)
        assertEquals(ComparisonValueKind.NOT_AVAILABLE, extractComparisonCell(s1, ComparisonField.DEPARTMENT).kind)
        assertEquals(ComparisonValueKind.NOT_AVAILABLE, extractComparisonCell(s1, ComparisonField.LAUNCH_DATE).kind)

        // Completeness count tracks strictly verified flags (0 of 7 here)
        val compCell = extractComparisonCell(s1, ComparisonField.DATA_COMPLETENESS)
        assertEquals(0, compCell.verifiedCount)
        assertEquals(0, countVerifiedCompletenessFlags(s1.dataCompleteness))

        // Difference highlighting works strictly for genuinely differing fields and ignores matching unknowns
        val pair = listOf(s1, s2)
        assertTrue(hasMeaningfulDifference(ComparisonField.SCHEME_NAME, pair))
        assertTrue(hasMeaningfulDifference(ComparisonField.CATEGORY, pair))
        assertTrue(hasMeaningfulDifference(ComparisonField.GOVERNMENT_LEVEL, pair))
        assertTrue(hasMeaningfulDifference(ComparisonField.MINISTRY, pair))
        assertTrue(hasMeaningfulDifference(ComparisonField.APPLICABLE_STATES, pair))
        assertFalse(hasMeaningfulDifference(ComparisonField.LIFECYCLE_STATUS, pair))
        assertFalse(hasMeaningfulDifference(ComparisonField.APPLICATION_STATUS, pair))
        assertFalse(hasMeaningfulDifference(ComparisonField.VERIFICATION_STATUS, pair))
        assertFalse(hasMeaningfulDifference(ComparisonField.SUBCATEGORY, pair))

        // ViewModel fetches latest schemes and handles removal cleanly
        val comparisonRepo = SchemeComparisonRepository().apply {
            addScheme("SCH001")
            addScheme("SCH002")
        }
        val schemeRepo = SchemeRepository(
            api = FakeSchemeCatalogueApi(mapOf("SCH001" to s1, "SCH002" to s2)),
            ioDispatcher = testDispatcher
        )
        val vm = SchemeComparisonViewModel(
            schemeRepository = schemeRepo,
            comparisonRepository = comparisonRepo,
            autoObserve = false
        )

        vm.loadSchemesForIds()
        advanceUntilIdle()

        assertFalse(vm.uiState.value.isLoading)
        assertEquals(listOf("SCH001", "SCH002"), vm.uiState.value.comparedSchemes.map { it.canonicalId })
        assertTrue(vm.uiState.value.failedIds.isEmpty())

        // Removing one scheme leaves single scheme state cleanly (no crash)
        vm.removeScheme("SCH001")
        advanceUntilIdle()
        assertEquals(listOf("SCH002"), vm.uiState.value.comparedSchemes.map { it.canonicalId })

        // Clearing all results in empty comparison state
        vm.clearAll()
        assertTrue(vm.uiState.value.selectedIds.isEmpty())
        assertTrue(vm.uiState.value.comparedSchemes.isEmpty())
    }

    @Test
    fun savedDateFormatting_routesAndLocalizedStringsParity_areCompleteAndAccurate() {
        assertNotNull(formatSavedDateForDisplay("2026-10-26T10:30:00.000Z"))
        assertEquals("2026-10-26", formatSavedDateForDisplay("2026-10-26"))
        assertNull(formatSavedDateForDisplay("   "))
        assertNull(formatSavedDateForDisplay(null))

        assertEquals("saved_schemes", Routes.SAVED_SCHEMES)
        assertEquals("scheme_comparison", Routes.SCHEME_COMPARISON)
        assertEquals("scheme_details/SCH005", Routes.schemeDetailsRoute("SCH005"))

        val enFile = listOf(File("src/main/res/values/strings.xml"), File("app/src/main/res/values/strings.xml")).firstOrNull { it.exists() }
        val hiFile = listOf(File("src/main/res/values-hi/strings.xml"), File("app/src/main/res/values-hi/strings.xml")).firstOrNull { it.exists() }
        assertNotNull("English strings.xml should exist", enFile)
        assertNotNull("Hindi values-hi/strings.xml should exist", hiFile)

        fun parseStringKeys(file: File): Map<String, String> {
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            val nodes = doc.getElementsByTagName("string")
            val result = linkedMapOf<String, String>()
            for (i in 0 until nodes.length) {
                val elem = nodes.item(i)
                val name = elem.attributes?.getNamedItem("name")?.nodeValue ?: continue
                result[name] = elem.textContent.orEmpty()
            }
            return result
        }

        val enMap = parseStringKeys(enFile!!)
        val hiMap = parseStringKeys(hiFile!!)

        val m4Keys = enMap.keys.filter { it.startsWith("saved_") || it.startsWith("compare_") }
        assertTrue("Expected Milestone 4 string keys to exist", m4Keys.size >= 40)

        for (key in m4Keys) {
            val enVal = enMap[key].orEmpty().trim()
            val hiVal = hiMap[key].orEmpty().trim()
            assertTrue("Missing or empty EN string for $key", enVal.isNotEmpty())
            assertTrue("Missing or empty HI translation for $key", hiVal.isNotEmpty())
        }

        // Exact empty state wording & dataset disclaimer checks
        assertEquals("Your saved schemes will appear here.", enMap["saved_empty_title"])
        val disclaimer = enMap["compare_disclaimer"].orEmpty()
        assertTrue(disclaimer.contains("not confirmed", ignoreCase = true))
        assertEquals("Not available in current dataset", enMap["compare_not_available"])
    }
}
