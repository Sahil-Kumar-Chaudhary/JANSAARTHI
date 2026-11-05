package com.example.jansaarthi.ui.screens.comparison

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.jansaarthi.R
import com.example.jansaarthi.data.model.SchemeRecord
import com.example.jansaarthi.ui.screens.schemes.localizedCategoryLabel
import com.example.jansaarthi.ui.screens.schemes.localizedEligibilityStatus
import com.example.jansaarthi.ui.screens.schemes.localizedFullGovernmentLevel
import com.example.jansaarthi.ui.screens.schemes.localizedSchemeDisplayName
import com.example.jansaarthi.ui.screens.schemes.localizedSchemeErrorMessage
import com.example.jansaarthi.ui.screens.schemes.localizedSchemeStatusBadge
import com.example.jansaarthi.ui.screens.schemes.localizedStatesList
import com.example.jansaarthi.ui.theme.isAppInDarkTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SchemeComparisonScreen(
    onBack: () -> Unit,
    onBrowseCatalogue: () -> Unit,
    onViewSchemeDetails: (String) -> Unit,
    viewModel: SchemeComparisonViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val isDark = isAppInDarkTheme()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.compare_screen_title),
                        fontWeight = FontWeight.Bold,
                        fontSize = 19.sp,
                        color = MaterialTheme.colorScheme.onBackground
                    )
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
                    if (uiState.selectedIds.isNotEmpty() && !uiState.isLoading) {
                        TextButton(onClick = { viewModel.clearAll() }) {
                            Text(
                                text = stringResource(R.string.compare_clear_all),
                                fontSize = 12.5.sp,
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        IconButton(onClick = { viewModel.retry() }) {
                            Icon(
                                Icons.Default.Refresh,
                                contentDescription = stringResource(R.string.schemes_refresh),
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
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
                uiState.selectedIds.isEmpty() -> {
                    ComparisonStatusFeedback(
                        icon = Icons.AutoMirrored.Filled.CompareArrows,
                        iconTint = MaterialTheme.colorScheme.secondary,
                        badgeBg = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f),
                        title = stringResource(R.string.compare_empty_title),
                        message = stringResource(R.string.compare_empty_subtitle),
                        primaryLabel = stringResource(R.string.compare_browse_catalogue),
                        onPrimaryClick = onBrowseCatalogue
                    )
                }

                uiState.isLoading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(38.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = stringResource(R.string.compare_loading),
                                fontSize = 13.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                uiState.errorMessage != null && uiState.comparedSchemes.isEmpty() -> {
                    ComparisonStatusFeedback(
                        icon = Icons.Default.CloudOff,
                        iconTint = MaterialTheme.colorScheme.error,
                        badgeBg = MaterialTheme.colorScheme.errorContainer,
                        title = stringResource(R.string.compare_error_title),
                        message = localizedSchemeErrorMessage(uiState.errorMessage),
                        primaryLabel = stringResource(R.string.schemes_retry),
                        onPrimaryClick = { viewModel.retry() },
                        secondaryLabel = stringResource(R.string.compare_browse_catalogue),
                        onSecondaryClick = onBrowseCatalogue
                    )
                }

                else -> {
                    ComparisonMatrixContent(
                        schemes = uiState.comparedSchemes,
                        failedIds = uiState.failedIds,
                        isDark = isDark,
                        onRemoveScheme = { viewModel.removeScheme(it) },
                        onViewSchemeDetails = onViewSchemeDetails,
                        onBrowseCatalogue = onBrowseCatalogue
                    )
                }
            }
        }
    }
}

@Composable
private fun ComparisonMatrixContent(
    schemes: List<SchemeRecord>,
    failedIds: List<String>,
    isDark: Boolean,
    onRemoveScheme: (String) -> Unit,
    onViewSchemeDetails: (String) -> Unit,
    onBrowseCatalogue: () -> Unit
) {
    val labelColumnWidth = 128.dp
    val schemeColumnWidth = if (schemes.size <= 2) 196.dp else 184.dp
    val hScroll = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Critical Dataset Accuracy Disclaimer Banner
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(18.dp).padding(top = 2.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.compare_disclaimer),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    lineHeight = 17.sp
                )
            }
        }

        if (failedIds.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Text(
                    text = stringResource(R.string.compare_partial_failed_fmt, failedIds.joinToString(", ")),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        if (schemes.size == 1) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.compare_min_two_hint),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(onClick = onBrowseCatalogue) {
                        Text(
                            text = stringResource(R.string.compare_add_another),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }
        }

        // Synchronized Horizontally Scrollable Side-by-Side Comparison Table
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(hScroll)
            ) {
                // Header Row (Consistent Scheme Columns)
                Row(
                    modifier = Modifier
                        .height(IntrinsicSize.Max)
                        .background(
                            if (isDark) Color(0xFF17243A) else Color(0xFFF6F3EC)
                        )
                ) {
                    Box(
                        modifier = Modifier
                            .width(labelColumnWidth)
                            .fillMaxHeight()
                            .padding(12.dp),
                        contentAlignment = Alignment.BottomStart
                    ) {
                        Text(
                            text = stringResource(R.string.compare_screen_title),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    schemes.forEach { scheme ->
                        ComparisonSchemeHeaderCell(
                            scheme = scheme,
                            isDark = isDark,
                            modifier = Modifier
                                .width(schemeColumnWidth)
                                .fillMaxHeight(),
                            onRemove = { onRemoveScheme(scheme.canonicalId) },
                            onViewDetails = { onViewSchemeDetails(scheme.canonicalId) }
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // All 16 Recorded Metadata Comparison Rows
                ComparisonField.values().forEachIndexed { index, field ->
                    val differs = hasMeaningfulDifference(field, schemes)
                    val rowBg = when {
                        differs -> MaterialTheme.colorScheme.secondary.copy(alpha = if (isDark) 0.12f else 0.08f)
                        index % 2 == 1 -> MaterialTheme.colorScheme.background.copy(alpha = 0.5f)
                        else -> Color.Transparent
                    }

                    Row(
                        modifier = Modifier
                            .height(IntrinsicSize.Max)
                            .background(rowBg)
                    ) {
                        // Field Label Cell
                        Column(
                            modifier = Modifier
                                .width(labelColumnWidth)
                                .fillMaxHeight()
                                .padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.Top
                        ) {
                            Text(
                                text = localizedComparisonFieldLabel(field),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                lineHeight = 16.sp
                            )
                            if (differs) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Surface(
                                    shape = RoundedCornerShape(4.dp),
                                    color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.18f)
                                ) {
                                    Text(
                                        text = stringResource(R.string.compare_differs_badge),
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                        }

                        // Scheme Value Columns
                        schemes.forEach { scheme ->
                            val cell = extractComparisonCell(scheme, field)
                            val formattedText = formatComparisonCellForUi(field, cell)
                            val isMissingOrUnknown = cell.kind != ComparisonValueKind.NORMAL

                            Box(
                                modifier = Modifier
                                    .width(schemeColumnWidth)
                                    .fillMaxHeight()
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                contentAlignment = Alignment.TopStart
                            ) {
                                Text(
                                    text = formattedText,
                                    fontSize = 12.sp,
                                    fontWeight = if (field == ComparisonField.SCHEME_NAME || field == ComparisonField.SCHEME_ID) {
                                        FontWeight.SemiBold
                                    } else {
                                        FontWeight.Normal
                                    },
                                    fontStyle = if (isMissingOrUnknown) FontStyle.Italic else FontStyle.Normal,
                                    color = if (isMissingOrUnknown) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    lineHeight = 17.sp
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                }
            }
        }

        // Section 9: Explicit Missing & Unverified Information Summary Card
        ComparisonMissingInfoCard(
            schemes = schemes,
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun ComparisonSchemeHeaderCell(
    scheme: SchemeRecord,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    onRemove: () -> Unit,
    onViewDetails: () -> Unit
) {
    Column(
        modifier = modifier
            .padding(10.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (isDark) Color(0xFF263B59) else Color(0xFFE8EEF7)
                ) {
                    Text(
                        text = scheme.canonicalId,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isDark) Color(0xFF93C5FD) else Color(0xFF17243A),
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }

                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = stringResource(R.string.compare_remove_scheme),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = localizedSchemeDisplayName(scheme.displayName),
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 18.sp
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(
            onClick = onViewDetails,
            shape = RoundedCornerShape(8.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = stringResource(R.string.compare_view_details),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(13.dp)
            )
        }
    }
}

@Composable
private fun ComparisonMissingInfoCard(
    schemes: List<SchemeRecord>,
    modifier: Modifier = Modifier
) {
    val anyUnverifiedElig = schemes.any { it.dataCompleteness?.hasVerifiedEligibility != true }
    val anyMissingBenefits = schemes.any { it.dataCompleteness?.hasVerifiedBenefits != true }
    val anyMissingDocs = schemes.any { it.dataCompleteness?.hasVerifiedDocuments != true }
    val anyMissingProcess = schemes.any { it.dataCompleteness?.hasVerifiedApplicationProcess != true }
    val anyMissingUrl = schemes.any { it.dataCompleteness?.hasTraceableOfficialSource != true }
    val anyUnknownStatus = schemes.any { it.resolvedSchemeStatus.equals("unknown", ignoreCase = true) }

    val items = buildList {
        if (anyUnverifiedElig) add(stringResource(R.string.compare_missing_elig))
        if (anyMissingBenefits) add(stringResource(R.string.compare_missing_benefits))
        if (anyMissingDocs) add(stringResource(R.string.compare_missing_docs))
        if (anyMissingProcess) add(stringResource(R.string.compare_missing_process))
        if (anyMissingUrl) add(stringResource(R.string.compare_missing_url))
        if (anyUnknownStatus) add(stringResource(R.string.compare_missing_status))
    }

    if (items.isEmpty()) return

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.VerifiedUser,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.compare_missing_section_title),
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Spacer(modifier = Modifier.height(2.dp))
            items.forEach { bullet ->
                Text(
                    text = "• $bullet",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 17.sp
                )
            }
        }
    }
}

@Composable
private fun localizedComparisonFieldLabel(field: ComparisonField): String {
    val resId = when (field) {
        ComparisonField.SCHEME_NAME -> R.string.compare_row_name
        ComparisonField.SCHEME_ID -> R.string.compare_row_id
        ComparisonField.CATEGORY -> R.string.compare_row_category
        ComparisonField.SUBCATEGORY -> R.string.compare_row_subcategory
        ComparisonField.GOVERNMENT_LEVEL -> R.string.compare_row_gov_level
        ComparisonField.MINISTRY -> R.string.compare_row_ministry
        ComparisonField.DEPARTMENT -> R.string.compare_row_department
        ComparisonField.APPLICABLE_STATES -> R.string.compare_row_states
        ComparisonField.TARGET_BENEFICIARIES -> R.string.compare_row_beneficiaries
        ComparisonField.TARGET_GROUP_OR_PURPOSE -> R.string.compare_row_target_purpose
        ComparisonField.LAUNCH_DATE -> R.string.compare_row_launch_date
        ComparisonField.LIFECYCLE_STATUS -> R.string.compare_row_lifecycle_status
        ComparisonField.APPLICATION_STATUS -> R.string.compare_row_app_status
        ComparisonField.VERIFICATION_STATUS -> R.string.compare_row_verification
        ComparisonField.SOURCE_METADATA -> R.string.compare_row_source
        ComparisonField.DATA_COMPLETENESS -> R.string.compare_row_completeness
    }
    return stringResource(resId)
}

@Composable
private fun formatComparisonCellForUi(field: ComparisonField, cell: ComparisonCellValue): String {
    if (cell.kind == ComparisonValueKind.NOT_AVAILABLE) {
        return stringResource(R.string.compare_not_available)
    }
    if (cell.kind == ComparisonValueKind.UNKNOWN) {
        return stringResource(R.string.compare_status_unknown)
    }

    return when (field) {
        ComparisonField.SCHEME_NAME -> localizedSchemeDisplayName(cell.displayValue ?: "")
        ComparisonField.CATEGORY -> localizedCategoryLabel(cell.displayValue ?: "")
        ComparisonField.GOVERNMENT_LEVEL -> localizedFullGovernmentLevel(cell.displayValue ?: "unknown")
        ComparisonField.APPLICABLE_STATES -> localizedStatesList(cell.rawList)
        ComparisonField.LIFECYCLE_STATUS -> localizedSchemeStatusBadge(cell.displayValue ?: "unknown")
        ComparisonField.APPLICATION_STATUS -> when (cell.displayValue?.lowercase()) {
            "open" -> stringResource(R.string.scheme_app_status_open)
            "closed" -> stringResource(R.string.scheme_app_status_closed)
            "upcoming" -> stringResource(R.string.scheme_app_status_upcoming)
            else -> stringResource(R.string.compare_status_unknown)
        }
        ComparisonField.VERIFICATION_STATUS -> localizedEligibilityStatus(cell.displayValue ?: "Unverified")
        ComparisonField.SOURCE_METADATA -> if (cell.normalizedKey.startsWith("provenance:")) {
            stringResource(R.string.compare_source_provenance_fmt, cell.displayValue ?: "")
        } else {
            cell.displayValue ?: stringResource(R.string.compare_not_available)
        }
        ComparisonField.DATA_COMPLETENESS -> stringResource(R.string.compare_completeness_fmt, cell.verifiedCount)
        else -> cell.displayValue ?: stringResource(R.string.compare_not_available)
    }
}

@Composable
private fun ComparisonStatusFeedback(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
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
        modifier = Modifier.fillMaxSize().padding(28.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(shape = CircleShape, color = badgeBg, modifier = Modifier.size(64.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(30.dp))
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = title,
                fontSize = 17.5.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = message,
                fontSize = 13.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                lineHeight = 19.sp
            )
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = onPrimaryClick,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(primaryLabel, fontWeight = FontWeight.SemiBold)
            }
            if (secondaryLabel != null && onSecondaryClick != null) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(onClick = onSecondaryClick, shape = RoundedCornerShape(10.dp)) {
                    Text(secondaryLabel)
                }
            }
        }
    }
}
