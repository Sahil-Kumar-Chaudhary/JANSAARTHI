package com.example.jansaarthi.ui.screens.schemes

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Rule
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.jansaarthi.R
import com.example.jansaarthi.data.model.SchemeDataCompleteness
import com.example.jansaarthi.data.model.SchemeRecord
import com.example.jansaarthi.data.repository.ComparisonToggleResult
import com.example.jansaarthi.ui.components.ComparisonTrayBar
import com.example.jansaarthi.ui.theme.isAppInDarkTheme
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SchemeDetailsScreen(
    schemeId: String,
    onBack: () -> Unit,
    onOpenComparison: () -> Unit = {},
    viewModel: SchemeDetailsViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val isDark = isAppInDarkTheme()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    LaunchedEffect(schemeId) {
        viewModel.loadSchemeDetails(schemeId)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.scheme_details_title),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        if (schemeId.isNotBlank()) {
                            Text(
                                text = stringResource(R.string.scheme_details_id, schemeId),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.scheme_cd_back),
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                },
                actions = {
                    if (uiState.scheme != null) {
                        IconButton(
                            onClick = {
                                val res = viewModel.toggleCompare()
                                scope.launch {
                                    when (res) {
                                        ComparisonToggleResult.MAX_LIMIT_REACHED ->
                                            snackbarHostState.showSnackbar(context.getString(R.string.compare_max_limit_msg))
                                        ComparisonToggleResult.ADDED ->
                                            snackbarHostState.showSnackbar(context.getString(R.string.compare_selected_action))
                                        else -> {}
                                    }
                                }
                            }
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.CompareArrows,
                                contentDescription = stringResource(
                                    if (uiState.isSelectedForCompare) R.string.compare_selected_action else R.string.compare_select_action
                                ),
                                tint = if (uiState.isSelectedForCompare) {
                                    MaterialTheme.colorScheme.secondary
                                } else {
                                    MaterialTheme.colorScheme.onBackground
                                }
                            )
                        }
                        IconButton(
                            onClick = {
                                viewModel.toggleBookmark { res ->
                                    scope.launch {
                                        val msg = res.fold(
                                            onSuccess = { nowSaved ->
                                                context.getString(
                                                    if (nowSaved) R.string.saved_feedback_added
                                                    else R.string.saved_feedback_removed
                                                )
                                            },
                                            onFailure = { err ->
                                                err.message ?: context.getString(R.string.saved_feedback_failed)
                                            }
                                        )
                                        snackbarHostState.showSnackbar(msg)
                                    }
                                }
                            },
                            enabled = !uiState.isBookmarkInFlight
                        ) {
                            if (uiState.isBookmarkInFlight) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            } else {
                                Icon(
                                    imageVector = if (uiState.isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                    contentDescription = stringResource(
                                        if (uiState.isBookmarked) R.string.schemes_cd_saved else R.string.schemes_cd_save_scheme
                                    ),
                                    tint = if (uiState.isBookmarked) {
                                        MaterialTheme.colorScheme.secondary
                                    } else {
                                        MaterialTheme.colorScheme.onBackground
                                    }
                                )
                            }
                        }
                    }
                    if (!uiState.isLoading && schemeId.isNotBlank()) {
                        IconButton(onClick = { viewModel.retry() }) {
                            Icon(
                                Icons.Default.Refresh,
                                contentDescription = stringResource(R.string.scheme_cd_refresh_details),
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        bottomBar = {
            ComparisonTrayBar(
                selectedIds = uiState.selectedCompareIds,
                onRemoveId = viewModel::removeCompareScheme,
                onClearAll = viewModel::clearCompareSelection,
                onCompareClick = onOpenComparison
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(paddingValues)
        ) {
            when {
                uiState.isLoading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(38.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = stringResource(R.string.scheme_details_loading, schemeId),
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                uiState.isNotFound -> {
                    val notFoundMsg = if (uiState.errorMessage.isNullOrBlank() ||
                        uiState.errorMessage!!.contains("not found", ignoreCase = true)
                    ) {
                        stringResource(R.string.scheme_not_found_message, schemeId)
                    } else {
                        localizedSchemeErrorMessage(uiState.errorMessage)
                    }
                    DetailsStatusFeedback(
                        icon = Icons.Default.SearchOff,
                        iconTint = MaterialTheme.colorScheme.secondary,
                        badgeBg = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f),
                        title = stringResource(R.string.scheme_not_found_title),
                        message = notFoundMsg,
                        primaryLabel = stringResource(R.string.scheme_go_back),
                        onPrimaryClick = onBack
                    )
                }

                uiState.errorMessage != null && uiState.scheme == null -> {
                    DetailsStatusFeedback(
                        icon = Icons.Default.CloudOff,
                        iconTint = MaterialTheme.colorScheme.error,
                        badgeBg = MaterialTheme.colorScheme.errorContainer,
                        title = stringResource(R.string.scheme_unable_to_load_title),
                        message = localizedSchemeErrorMessage(uiState.errorMessage),
                        primaryLabel = stringResource(R.string.schemes_retry),
                        onPrimaryClick = { viewModel.retry() },
                        secondaryLabel = stringResource(R.string.scheme_go_back),
                        onSecondaryClick = onBack
                    )
                }

                uiState.scheme != null -> {
                    SchemeDetailsContent(
                        scheme = uiState.scheme!!,
                        isDark = isDark
                    )
                }
            }
        }
    }
}

@Composable
private fun SchemeDetailsContent(
    scheme: SchemeRecord,
    isDark: Boolean
) {
    val context = LocalContext.current
    val completeness = scheme.dataCompleteness ?: SchemeDataCompleteness()
    val neutralBg = if (isDark) Color(0xFF1E2D42) else Color(0xFFF1F5F9)
    val neutralText = if (isDark) Color(0xFFCBD5E1) else Color(0xFF475569)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Scheme Title & Description
        DetailSectionCard(title = stringResource(R.string.scheme_section_1_overview), icon = Icons.Default.Description) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (scheme.canonicalId.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isDark) Color(0xFF263B59) else Color(0xFFE8EEF7)
                    ) {
                        Text(
                            text = scheme.canonicalId,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isDark) Color(0xFF93C5FD) else Color(0xFF17243A),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                if (!scheme.schemeLaunchDate.isNullOrBlank()) {
                    Surface(shape = RoundedCornerShape(6.dp), color = neutralBg) {
                        Text(
                            text = stringResource(R.string.scheme_launched_prefix, scheme.schemeLaunchDate),
                            fontSize = 11.sp,
                            color = neutralText,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = localizedSchemeDisplayName(scheme.displayName),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                lineHeight = 24.sp
            )

            Spacer(modifier = Modifier.height(8.dp))

            val description = scheme.fullDescription?.takeIf { it.isNotBlank() }
                ?: scheme.shortDescription?.takeIf { it.isNotBlank() }

            if (description != null) {
                Text(
                    text = description,
                    fontSize = 13.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 19.sp
                )
            } else {
                Text(
                    text = stringResource(R.string.scheme_description_unavailable),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                )
            }
        }

        // Honest Neutral Status Banner (if unverified / unknown)
        if (!scheme.resolvedVerificationStatus.equals("Verified", ignoreCase = true) ||
            scheme.resolvedSchemeStatus.equals("unknown", ignoreCase = true)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.10f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        Icons.Default.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier
                            .size(18.dp)
                            .padding(top = 2.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (!scheme.resolvedVerificationStatus.equals("Verified", ignoreCase = true)) {
                            Text(
                                text = stringResource(R.string.scheme_banner_unverified),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (scheme.resolvedSchemeStatus.equals("unknown", ignoreCase = true)) {
                            Text(
                                text = stringResource(R.string.scheme_banner_status_unknown),
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // 2. Government Level & Ministry
        DetailSectionCard(title = stringResource(R.string.scheme_section_2_authority), icon = Icons.Default.AccountBalance) {
            val govLabel = localizedFullGovernmentLevel(scheme.resolvedGovernmentLevel)
            DetailKeyValueRow(stringResource(R.string.scheme_label_gov_level), govLabel)
            DetailKeyValueRow(
                stringResource(R.string.scheme_label_ministry),
                scheme.ministry?.takeIf { it.isNotBlank() } ?: stringResource(R.string.scheme_not_specified)
            )
            if (!scheme.department.isNullOrBlank()) {
                DetailKeyValueRow(stringResource(R.string.scheme_label_department), scheme.department)
            }
            if (!scheme.implementingAgency.isNullOrBlank()) {
                DetailKeyValueRow(stringResource(R.string.scheme_label_implementing_agency), scheme.implementingAgency)
            }
        }

        // 3. Category & Applicable States
        DetailSectionCard(title = stringResource(R.string.scheme_section_3_regions), icon = Icons.Default.Category) {
            DetailKeyValueRow(stringResource(R.string.scheme_label_category), localizedCategoryLabel(scheme.displayCategory))
            if (!scheme.subcategory.isNullOrBlank()) {
                DetailKeyValueRow(stringResource(R.string.scheme_label_subcategory), scheme.subcategory)
            }
            val states = scheme.safeApplicableStates
            DetailKeyValueRow(
                label = stringResource(R.string.scheme_label_applicable_states),
                value = if (states.isNotEmpty()) {
                    localizedStatesList(states)
                } else {
                    stringResource(R.string.scheme_states_not_specified)
                }
            )
            if (!scheme.geographicalCriteria.isNullOrBlank()) {
                DetailKeyValueRow(
                    stringResource(R.string.scheme_label_geo_scope),
                    localizedStateLabel(scheme.geographicalCriteria)
                )
            }
        }

        // 4. Target Beneficiaries & Purpose
        DetailSectionCard(title = stringResource(R.string.scheme_section_4_target), icon = Icons.Default.Groups) {
            val targetText = scheme.resolvedTargetGroup
            if (!targetText.isNullOrBlank()) {
                Text(
                    text = targetText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            } else {
                Text(
                    text = stringResource(R.string.scheme_target_not_specified),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (!scheme.occupation.isNullOrEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                DetailKeyValueRow(stringResource(R.string.scheme_label_occupations), scheme.occupation.joinToString(", "))
            }
            if (!scheme.socialCategoryCriteria.isNullOrEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                DetailKeyValueRow(stringResource(R.string.scheme_label_social_categories), scheme.socialCategoryCriteria.joinToString(", "))
            }
            Spacer(modifier = Modifier.height(8.dp))
            Surface(shape = RoundedCornerShape(8.dp), color = neutralBg, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.scheme_target_disclaimer),
                    fontSize = 11.5.sp,
                    color = neutralText,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        // 5. Benefits
        DetailSectionCard(title = stringResource(R.string.scheme_section_5_benefits), icon = Icons.Default.Payments) {
            if (scheme.hasAnyFinancialBenefit) {
                val formatter = NumberFormat.getNumberInstance(Locale("en", "IN"))
                if (!scheme.benefitType.isNullOrBlank()) {
                    DetailKeyValueRow(stringResource(R.string.scheme_label_benefit_type), scheme.benefitType)
                }
                if (scheme.minimumBenefit != null) {
                    DetailKeyValueRow(stringResource(R.string.scheme_label_min_benefit), "₹${formatter.format(scheme.minimumBenefit)}")
                }
                if (scheme.maximumBenefit != null) {
                    DetailKeyValueRow(stringResource(R.string.scheme_label_max_benefit), "₹${formatter.format(scheme.maximumBenefit)}")
                }
                if (!scheme.subsidyDetails.isNullOrBlank()) {
                    DetailKeyValueRow(stringResource(R.string.scheme_label_subsidy_details), scheme.subsidyDetails)
                }
                if (!scheme.loanDetails.isNullOrBlank()) {
                    DetailKeyValueRow(stringResource(R.string.scheme_label_loan_details), scheme.loanDetails)
                }
                if (!scheme.interestDetails.isNullOrBlank()) {
                    DetailKeyValueRow(stringResource(R.string.scheme_label_interest_details), scheme.interestDetails)
                }
                scheme.otherBenefits.orEmpty().filter { it.isNotBlank() }.forEach { extra ->
                    BulletRow(extra)
                }
            } else {
                UnavailableNoticeText(stringResource(R.string.scheme_benefits_unavailable))
            }
        }

        // 6. Eligibility Criteria
        DetailSectionCard(
            title = stringResource(R.string.scheme_section_6_eligibility),
            icon = Icons.AutoMirrored.Filled.Rule,
            trailingBadge = localizedEligibilityStatus(scheme.resolvedEligibilityStatus)
        ) {
            val rules = scheme.safeEligibilityCriteria
            if (rules.isNotEmpty()) {
                rules.forEach { rule -> BulletRow(rule) }
            } else {
                UnavailableNoticeText(stringResource(R.string.scheme_eligibility_unavailable))
            }

            scheme.ageCriteria?.let { age ->
                if (age.minAge != null || age.maxAge != null || !age.description.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    val ageText = age.description ?: listOfNotNull(
                        age.minAge?.let { stringResource(R.string.scheme_min_age_fmt, it) },
                        age.maxAge?.let { stringResource(R.string.scheme_max_age_fmt, it) }
                    ).joinToString(" • ")
                    DetailKeyValueRow(stringResource(R.string.scheme_label_age_criteria), ageText)
                }
            }
            scheme.incomeCriteria?.let { inc ->
                if (inc.maxIncome != null || !inc.description.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    val incText = inc.description ?: stringResource(
                        R.string.scheme_income_up_to_fmt,
                        inc.currency ?: "INR",
                        inc.maxIncome?.toLong()?.toString() ?: ""
                    )
                    DetailKeyValueRow(stringResource(R.string.scheme_label_income_criteria), incText)
                }
            }
        }

        // 7. Required Documents
        DetailSectionCard(title = stringResource(R.string.scheme_section_7_documents), icon = Icons.Default.FolderShared) {
            val docs = scheme.safeRequiredDocuments
            if (docs.isNotEmpty()) {
                docs.forEach { doc -> BulletRow(doc) }
            } else {
                UnavailableNoticeText(stringResource(R.string.scheme_documents_unavailable))
            }
        }

        // 8. Application Process
        DetailSectionCard(title = stringResource(R.string.scheme_section_8_application), icon = Icons.AutoMirrored.Filled.Assignment) {
            val appStatusLabel = when (scheme.resolvedApplicationStatus.lowercase()) {
                "open" -> stringResource(R.string.scheme_app_status_open)
                "closed" -> stringResource(R.string.scheme_app_status_closed)
                "upcoming" -> stringResource(R.string.scheme_app_status_upcoming)
                else -> stringResource(R.string.scheme_app_status_unknown)
            }
            DetailKeyValueRow(stringResource(R.string.scheme_label_app_status), appStatusLabel)
            Spacer(modifier = Modifier.height(4.dp))
            if (!scheme.applicationProcess.isNullOrBlank()) {
                Text(
                    text = scheme.applicationProcess,
                    fontSize = 13.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 19.sp
                )
            } else {
                UnavailableNoticeText(stringResource(R.string.scheme_app_steps_unavailable))
            }
        }

        // 9. Official Source & Application Links
        DetailSectionCard(title = stringResource(R.string.scheme_section_9_sources), icon = Icons.Default.Public) {
            val catalogue = scheme.catalogueSource?.takeIf { it.isNotBlank() }
                ?: scheme.sourcePlatform?.takeIf { it.isNotBlank() }

            DetailKeyValueRow(
                label = stringResource(R.string.scheme_label_catalogue_provenance),
                value = if (catalogue != null) {
                    stringResource(R.string.scheme_catalogue_index_fmt, catalogue)
                } else {
                    stringResource(R.string.scheme_not_specified)
                }
            )
            DetailKeyValueRow(
                label = stringResource(R.string.scheme_label_official_source),
                value = scheme.sourceName?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.scheme_not_individually_verified)
            )

            Spacer(modifier = Modifier.height(8.dp))

            val specificSourceUrl = scheme.sourceUrl?.takeIf { it.isNotBlank() }
            val appUrl = scheme.officialApplicationUrl?.takeIf { it.isNotBlank() }
            val guidelinesUrl = scheme.officialGuidelinesUrl?.takeIf { it.isNotBlank() }

            if (specificSourceUrl != null) {
                ExternalLinkButton(
                    label = stringResource(R.string.scheme_btn_official_page),
                    onClick = {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(specificSourceUrl)))
                    }
                )
            } else {
                UnavailableNoticeText(stringResource(R.string.scheme_source_url_unavailable))
            }

            if (appUrl != null) {
                Spacer(modifier = Modifier.height(8.dp))
                ExternalLinkButton(
                    label = stringResource(R.string.scheme_btn_application_portal),
                    onClick = {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(appUrl)))
                    }
                )
            } else {
                Spacer(modifier = Modifier.height(4.dp))
                UnavailableNoticeText(stringResource(R.string.scheme_app_url_unavailable))
            }

            if (guidelinesUrl != null) {
                Spacer(modifier = Modifier.height(8.dp))
                ExternalLinkButton(
                    label = stringResource(R.string.scheme_btn_guidelines),
                    onClick = {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(guidelinesUrl)))
                    }
                )
            }
        }

        // 10. Verification & Data Completeness Audit
        DetailSectionCard(title = stringResource(R.string.scheme_section_10_verification), icon = Icons.Default.VerifiedUser) {
            val statusText = when (scheme.resolvedSchemeStatus.lowercase()) {
                "active" -> stringResource(R.string.scheme_status_active)
                "discontinued" -> stringResource(R.string.scheme_status_discontinued)
                "proposed" -> stringResource(R.string.scheme_status_proposed)
                else -> stringResource(R.string.scheme_status_currently_unknown)
            }
            val verText = if (scheme.resolvedVerificationStatus.equals("Verified", ignoreCase = true)) {
                stringResource(R.string.scheme_verified)
            } else {
                stringResource(R.string.scheme_banner_unverified)
            }

            DetailKeyValueRow(stringResource(R.string.scheme_label_lifecycle_status), statusText)
            DetailKeyValueRow(stringResource(R.string.scheme_label_record_verification), verText)
            DetailKeyValueRow(
                stringResource(R.string.scheme_label_last_updated),
                scheme.lastUpdatedAt ?: scheme.updatedAt ?: stringResource(R.string.scheme_unknown)
            )
            DetailKeyValueRow(
                stringResource(R.string.scheme_label_last_verified),
                scheme.lastVerifiedAt ?: stringResource(R.string.scheme_not_yet_verified)
            )

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = stringResource(R.string.scheme_audit_heading),
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))

            CompletenessFlagRow(stringResource(R.string.scheme_audit_eligibility), completeness.hasVerifiedEligibility)
            CompletenessFlagRow(stringResource(R.string.scheme_audit_benefits), completeness.hasVerifiedBenefits)
            CompletenessFlagRow(stringResource(R.string.scheme_audit_documents), completeness.hasVerifiedDocuments)
            CompletenessFlagRow(stringResource(R.string.scheme_audit_process), completeness.hasVerifiedApplicationProcess)
            CompletenessFlagRow(stringResource(R.string.scheme_audit_app_url), completeness.hasOfficialApplicationUrl)
            CompletenessFlagRow(stringResource(R.string.scheme_audit_status), completeness.hasVerifiedStatus)
            CompletenessFlagRow(stringResource(R.string.scheme_audit_source_url), completeness.hasTraceableOfficialSource)
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun DetailSectionCard(
    title: String,
    icon: ImageVector,
    trailingBadge: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = title,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (!trailingBadge.isNullOrBlank()) {
                    val verifiedWord = stringResource(R.string.scheme_verified)
                    val isVerified = trailingBadge.equals("Verified", ignoreCase = true) ||
                        trailingBadge.equals(verifiedWord, ignoreCase = true)
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isVerified) {
                            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f)
                        } else {
                            MaterialTheme.colorScheme.background
                        }
                    ) {
                        Text(
                            text = trailingBadge,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isVerified) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun DetailKeyValueRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            fontSize = 12.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.44f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.56f)
        )
    }
}

@Composable
private fun BulletRow(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = "•",
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.padding(end = 8.dp)
        )
        Text(
            text = text,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurface,
            lineHeight = 18.sp
        )
    }
}

@Composable
private fun UnavailableNoticeText(text: String) {
    Text(
        text = text,
        fontSize = 13.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        lineHeight = 18.sp
    )
}

@Composable
private fun CompletenessFlagRow(label: String, available: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = if (available) Icons.Default.CheckCircle else Icons.Default.RemoveCircleOutline,
                contentDescription = null,
                tint = if (available) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = stringResource(
                    if (available) R.string.scheme_audit_available else R.string.scheme_audit_missing
                ),
                fontSize = 11.5.sp,
                fontWeight = if (available) FontWeight.SemiBold else FontWeight.Normal,
                color = if (available) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ExternalLinkButton(label: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.width(6.dp))
        Icon(
            Icons.AutoMirrored.Filled.OpenInNew,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(15.dp)
        )
    }
}

@Composable
private fun DetailsStatusFeedback(
    icon: ImageVector,
    iconTint: Color,
    badgeBg: Color,
    title: String,
    message: String,
    primaryLabel: String,
    onPrimaryClick: () -> Unit,
    secondaryLabel: String? = null,
    onSecondaryClick: (() -> Unit)? = null
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(
                shape = CircleShape,
                color = badgeBg,
                modifier = Modifier.size(64.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = title,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = message,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                lineHeight = 18.sp
            )
            Spacer(modifier = Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (secondaryLabel != null && onSecondaryClick != null) {
                    OutlinedButton(
                        onClick = onSecondaryClick,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(secondaryLabel)
                    }
                }
                Button(
                    onClick = onPrimaryClick,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Text(primaryLabel, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
