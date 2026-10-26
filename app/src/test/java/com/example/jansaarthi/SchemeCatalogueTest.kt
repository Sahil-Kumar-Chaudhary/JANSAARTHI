package com.example.jansaarthi

import com.example.jansaarthi.data.model.RagSource
import com.example.jansaarthi.data.model.SchemeDetailResponse
import com.example.jansaarthi.data.model.SchemeFilterConstants
import com.example.jansaarthi.data.model.SchemeListResponse
import com.example.jansaarthi.data.model.SchemeRecord
import com.example.jansaarthi.data.network.SchemeApi
import com.example.jansaarthi.data.repository.SchemeNotFoundException
import com.example.jansaarthi.data.repository.SchemeRepository
import com.example.jansaarthi.ui.navigation.Routes
import com.example.jansaarthi.ui.screens.schemes.SchemeDetailsViewModel
import com.example.jansaarthi.ui.screens.schemes.SchemesViewModel
import com.google.gson.Gson
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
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
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class SchemeCatalogueTest {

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

    private fun sampleScheme(
        schemeId: String = "SCH001",
        name: String = "Pradhan Mantri Jan Dhan Yojana",
        category: String = "Banking, Financial Services and Insurance",
        governmentLevel: String? = "Central",
        states: List<String>? = emptyList(),
        schemeStatus: String? = "unknown",
        applicationStatus: String? = "unknown",
        verificationStatus: String? = "Unverified"
    ): SchemeRecord = SchemeRecord(
        schemeId = schemeId,
        schemeName = name,
        category = category,
        governmentLevel = governmentLevel,
        ministry = "Ministry of Finance",
        applicableStates = states,
        targetGroupOrPurpose = "Financial inclusion",
        eligibilityCriteria = emptyList(),
        eligibilityVerificationStatus = "Unverified",
        requiredDocuments = emptyList(),
        schemeStatus = schemeStatus,
        applicationStatus = applicationStatus,
        verificationStatus = verificationStatus,
        sourcePlatform = "myScheme.gov.in",
        catalogueSource = "myScheme.gov.in",
        sourceName = null,
        sourceUrl = null,
        officialApplicationUrl = null
    )

    // 1. Scheme API response parsing (real Milestone 1.1 JSON format)
    @Test
    fun testSchemeListAndDetailJsonParsing() {
        val listJson = """
        {
          "status": "success",
          "total": 100,
          "page": 1,
          "limit": 10,
          "totalPages": 10,
          "data": [
            {
              "schemeId": "SCH001",
              "schemeName": "Pradhan Mantri Jan Dhan Yojana",
              "shortDescription": null,
              "fullDescription": null,
              "category": "Banking, Financial Services and Insurance",
              "governmentLevel": "Central",
              "ministry": "Ministry of Finance",
              "applicableStates": [],
              "targetGroupOrPurpose": "Financial inclusion",
              "eligibilityCriteria": [],
              "eligibilityVerificationStatus": "Unverified",
              "requiredDocuments": [],
              "schemeStatus": "unknown",
              "applicationStatus": "unknown",
              "verificationStatus": "Unverified",
              "sourcePlatform": "myScheme.gov.in",
              "catalogueSource": "myScheme.gov.in",
              "sourceName": null,
              "sourceUrl": null,
              "officialApplicationUrl": null,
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
          ]
        }
        """.trimIndent()

        val parsed = gson.fromJson(listJson, SchemeListResponse::class.java)
        assertEquals("success", parsed.status)
        assertEquals(100, parsed.total)
        assertEquals(1, parsed.page)
        assertEquals(10, parsed.limit)
        assertEquals(10, parsed.totalPages)
        assertEquals(1, parsed.data?.size)

        val item = parsed.data!!.first()
        assertEquals("SCH001", item.canonicalId)
        assertEquals("Pradhan Mantri Jan Dhan Yojana", item.displayName)
        assertEquals("Financial inclusion", item.resolvedTargetGroup)
        assertTrue(item.safeApplicableStates.isEmpty())
        assertTrue(item.safeEligibilityCriteria.isEmpty())
        assertTrue(item.safeRequiredDocuments.isEmpty())
        assertEquals("unknown", item.resolvedSchemeStatus)
        assertEquals("unknown", item.resolvedApplicationStatus)
        assertEquals("Unverified", item.resolvedVerificationStatus)
        assertNull(item.sourceUrl)
        assertFalse(item.dataCompleteness?.hasVerifiedEligibility ?: true)
    }

    // 2. Nullable and missing JSON fields safety
    @Test
    fun testNullableAndPartialSchemeFieldsSafety() {
        val sparseJson = """
        {
          "status": "success",
          "data": {
            "schemeId": "SCH099",
            "applicableStates": null,
            "eligibilityCriteria": null,
            "requiredDocuments": null,
            "otherBenefits": null,
            "dataCompleteness": null
          }
        }
        """.trimIndent()

        val detail = gson.fromJson(sparseJson, SchemeDetailResponse::class.java)
        val record = detail.data!!
        assertEquals("SCH099", record.canonicalId)
        assertEquals("Unnamed Scheme", record.displayName)
        assertEquals("Uncategorized", record.displayCategory)
        assertEquals("unknown", record.resolvedGovernmentLevel)
        assertEquals("unknown", record.resolvedSchemeStatus)
        assertEquals("unknown", record.resolvedApplicationStatus)
        assertEquals("Unverified", record.resolvedVerificationStatus)
        assertTrue(record.safeApplicableStates.isEmpty())
        assertTrue(record.safeEligibilityCriteria.isEmpty())
        assertTrue(record.safeRequiredDocuments.isEmpty())
        assertFalse(record.hasAnyFinancialBenefit)
    }

    // 3. Unknown statuses & missing eligibility/documents handling
    @Test
    fun testUnknownStatusesAndMissingEligibilityDocumentsSafety() {
        val record = SchemeRecord(
            schemeId = "SCH050",
            schemeName = "One Stop Centre Scheme",
            eligibilityCriteria = listOf("Target: Women affected by violence", "", "   "),
            requiredDocuments = listOf("", " "),
            schemeStatus = null,
            applicationStatus = null,
            verificationStatus = null,
            governmentLevel = null
        )

        assertEquals("unknown", record.resolvedSchemeStatus)
        assertEquals("unknown", record.resolvedApplicationStatus)
        assertEquals("Unverified", record.resolvedVerificationStatus)
        assertEquals("unknown", record.resolvedGovernmentLevel)
        // Legacy "Target:" entries and blank items are excluded from eligibility criteria
        assertTrue(record.safeEligibilityCriteria.isEmpty())
        assertTrue(record.safeRequiredDocuments.isEmpty())
        assertTrue(record.safeApplicableStates.isEmpty())
    }

    // 4. Repository parameter normalization (no Active-only default, proper includeNational handling)
    @Test
    fun testRepositoryOmitsActiveDefaultAndHandlesIncludeNationalSafely() = runTest {
        var capturedGovLevel: String? = "SENTINEL"
        var capturedState: String? = "SENTINEL"
        var capturedIncludeNational: Boolean? = true
        var capturedStatus: String? = "SENTINEL"
        var capturedCategory: String? = "SENTINEL"

        val mockApi = object : SchemeApi {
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
                capturedCategory = category
                capturedGovLevel = governmentLevel
                capturedState = state
                capturedIncludeNational = includeNational
                capturedStatus = schemeStatus
                return Response.success(SchemeListResponse(status = "success", total = 1, page = 1, limit = limit, totalPages = 1, data = listOf(sampleScheme())))
            }

            override suspend fun getSchemeById(id: String) = throw UnsupportedOperationException()
        }

        val repo = SchemeRepository(api = mockApi, gson = gson, ioDispatcher = testDispatcher)

        // Default call: All filters -> all filter query params omitted (null), NO Active filter
        repo.getSchemes(category = "All", governmentLevel = "All", state = null, includeNational = true)
        assertNull(capturedCategory)
        assertNull(capturedGovLevel)
        assertNull(capturedState)
        assertNull(capturedIncludeNational) // Omitted when no state selected!
        assertNull(capturedStatus) // Unknown statuses NEVER filtered out by default!

        // Explicit state call with includeNational = true
        repo.getSchemes(state = "Gujarat", includeNational = true)
        assertEquals("Gujarat", capturedState)
        assertEquals(true, capturedIncludeNational)
    }

    // 5. Scheme list loading, pagination, and duplicate prevention
    @Test
    fun testSchemesViewModelLoadingPaginationAndDuplicatePrevention() = runTest {
        val mockApi = object : SchemeApi {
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
                val items = when (page) {
                    1 -> listOf(sampleScheme("SCH001", "Scheme 1"), sampleScheme("SCH002", "Scheme 2"))
                    // Page 2 overlaps SCH002 intentionally to assert deduplication!
                    2 -> listOf(sampleScheme("SCH002", "Scheme 2"), sampleScheme("SCH003", "Scheme 3"))
                    else -> emptyList()
                }
                return Response.success(
                    SchemeListResponse(
                        status = "success",
                        total = 3,
                        page = page,
                        limit = 2,
                        totalPages = 2,
                        data = items
                    )
                )
            }

            override suspend fun getSchemeById(id: String) = throw UnsupportedOperationException()
        }

        val repo = SchemeRepository(api = mockApi, gson = gson, ioDispatcher = testDispatcher)
        val viewModel = SchemesViewModel(repository = repo, autoLoad = true, searchDebounceMs = 50L)

        advanceUntilIdle()

        var state = viewModel.uiState.value
        assertFalse(state.isInitialLoading)
        assertEquals(2, state.schemes.size)
        assertEquals(3, state.totalCount)
        assertTrue(state.hasMorePages)

        viewModel.loadNextPage()
        advanceUntilIdle()

        state = viewModel.uiState.value
        assertFalse(state.isLoadingMore)
        assertEquals(2, state.currentPage)
        // SCH002 duplicate skipped -> only SCH001, SCH002, SCH003 exist
        assertEquals(listOf("SCH001", "SCH002", "SCH003"), state.schemes.map { it.canonicalId })
        assertFalse(state.hasMorePages)
    }

    // 6. Search debounce and stale request cancellation
    @Test
    fun testSearchDebounceAndOutdatedRequestCancellation() = runTest {
        val calls = mutableListOf<String?>()
        val firstRequestGate = CompletableDeferred<Unit>()

        val mockApi = object : SchemeApi {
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
                calls.add(search)
                if (search == "M") {
                    firstRequestGate.await()
                }
                val resultItem = sampleScheme(schemeId = "SCH002", name = "Result for ${search ?: "ALL"}")
                return Response.success(SchemeListResponse(status = "success", total = 1, page = 1, limit = limit, totalPages = 1, data = listOf(resultItem)))
            }

            override suspend fun getSchemeById(id: String) = throw UnsupportedOperationException()
        }

        val repo = SchemeRepository(api = mockApi, gson = gson, ioDispatcher = testDispatcher)
        val viewModel = SchemesViewModel(repository = repo, autoLoad = false, searchDebounceMs = 300L)

        // Rapid typing: "M" -> wait past debounce -> start request -> then type "Mudra" before first finishes!
        viewModel.onSearchQueryChanged("M")
        advanceTimeBy(310L)
        assertEquals(listOf("M"), calls)

        // Type "Mudra" immediately while "M" is still pending
        viewModel.onSearchQueryChanged("Mudra")
        advanceTimeBy(310L)
        firstRequestGate.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("M", "Mudra"), calls)
        assertEquals("Result for Mudra", viewModel.uiState.value.schemes.first().displayName)
    }

    // 7. Filters correctness (Categories, Central/State reset behavior, Clear All)
    @Test
    fun testFiltersStateAndClearBehavior() = runTest {
        val recordedCalls = mutableListOf<Triple<String?, String?, String?>>()

        val mockApi = object : SchemeApi {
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
                recordedCalls.add(Triple(category, governmentLevel, state))
                return Response.success(SchemeListResponse(status = "success", total = 1, page = 1, limit = limit, totalPages = 1, data = listOf(sampleScheme("SCH092", "Biofloc Gujarat", "Agriculture, Rural & Environment", "State", listOf("Gujarat")))))
            }

            override suspend fun getSchemeById(id: String) = throw UnsupportedOperationException()
        }

        val repo = SchemeRepository(api = mockApi, gson = gson, ioDispatcher = testDispatcher)
        val viewModel = SchemesViewModel(repository = repo, autoLoad = false, searchDebounceMs = 10L)

        viewModel.onCategorySelected("Agriculture, Rural & Environment")
        advanceUntilIdle()

        viewModel.onStateSelected("Gujarat")
        advanceUntilIdle()
        assertEquals("Gujarat", viewModel.uiState.value.selectedState)

        // Switching governmentLevel to Central automatically clears incompatible state filter
        viewModel.onGovernmentLevelSelected("Central")
        advanceUntilIdle()
        assertEquals("Central", viewModel.uiState.value.selectedGovernmentLevel)
        assertNull(viewModel.uiState.value.selectedState)
        assertFalse(viewModel.uiState.value.includeNational)

        // Verify genuine categories list includes real DB categories
        assertTrue(SchemeFilterConstants.categories.contains("Business & Entrepreneurship"))
        assertTrue(SchemeFilterConstants.categories.contains("Banking, Financial Services and Insurance"))
    }

    // 8. Network failures handling without returning fabricated schemes
    @Test
    fun testNetworkFailureShowsErrorAndKeepsNoFakeSchemes() = runTest {
        val mockApi = object : SchemeApi {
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
                throw IOException("Simulated timeout")
            }

            override suspend fun getSchemeById(id: String) = throw IOException("Simulated timeout")
        }

        val repo = SchemeRepository(api = mockApi, gson = gson, ioDispatcher = testDispatcher)
        val viewModel = SchemesViewModel(repository = repo, autoLoad = true)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isInitialLoading)
        assertTrue(state.schemes.isEmpty()) // Never returns fake fallback schemes!
        assertNotNull(state.errorMessage)
        assertTrue(state.errorMessage!!.contains("JANSAARTHI server", ignoreCase = true))
    }

    // 9. Scheme Details retrieval, HTTP 404 Not Found, and blank/invalid ID handling
    @Test
    fun testSchemeDetailsRetrievalAndInvalidIdHandling() = runTest {
        val mockApi = object : SchemeApi {
            override suspend fun getSchemes(
                page: Int, limit: Int, search: String?, category: String?, governmentLevel: String?,
                state: String?, includeNational: Boolean?, schemeStatus: String?, sort: String?
            ) = throw UnsupportedOperationException()

            override suspend fun getSchemeById(id: String): Response<SchemeDetailResponse> {
                return if (id.equals("SCH001", ignoreCase = true)) {
                    Response.success(
                        SchemeDetailResponse(
                            status = "success",
                            data = sampleScheme("SCH001", "Pradhan Mantri Jan Dhan Yojana")
                        )
                    )
                } else {
                    val err = """{"status":"error","code":"SCHEME_NOT_FOUND","message":"Government scheme with identifier '$id' was not found."}"""
                    Response.error(404, err.toResponseBody("application/json".toMediaTypeOrNull()))
                }
            }
        }

        val repo = SchemeRepository(api = mockApi, gson = gson, ioDispatcher = testDispatcher)

        // Repository rejects blank ID cleanly
        val blankResult = repo.getSchemeById("   ")
        assertTrue(blankResult.isFailure)

        // ViewModel loads valid scheme
        val detailsVm = SchemeDetailsViewModel(repository = repo)
        detailsVm.loadSchemeDetails("SCH001")
        advanceUntilIdle()

        var detailsState = detailsVm.uiState.value
        assertFalse(detailsState.isLoading)
        assertFalse(detailsState.isNotFound)
        assertNull(detailsState.errorMessage)
        assertEquals("SCH001", detailsState.scheme?.canonicalId)

        // Non-existent scheme -> clean 404 not-found state
        detailsVm.loadSchemeDetails("SCH9999", forceRefresh = true)
        advanceUntilIdle()

        detailsState = detailsVm.uiState.value
        assertFalse(detailsState.isLoading)
        assertTrue(detailsState.isNotFound)
        assertNull(detailsState.scheme)
        assertTrue(detailsState.errorMessage?.contains("not found", ignoreCase = true) == true)

        // Repository maps HTTP 404 to SchemeNotFoundException
        val notFoundRepoResult = repo.getSchemeById("SCH9999")
        assertTrue(notFoundRepoResult.exceptionOrNull() is SchemeNotFoundException)
    }

    // 10. RAG source citation canonical schemeId navigation route building
    @Test
    fun testRagSourceNavigationBuildsCanonicalDetailsRoute() {
        val ragSource = RagSource(
            schemeId = "SCH002",
            schemeName = "Pradhan Mantri Mudra Yojana",
            category = "Business & Entrepreneurship",
            sourcePlatform = "myScheme.gov.in",
            snippet = "Micro-enterprise credit"
        )

        assertTrue(ragSource.schemeId.isNotBlank())
        val route = Routes.schemeDetailsRoute(ragSource.schemeId)
        assertEquals("scheme_details/SCH002", route)
    }
}
