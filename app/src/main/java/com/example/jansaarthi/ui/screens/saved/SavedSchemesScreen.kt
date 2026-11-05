package com.example.jansaarthi.ui.screens.saved

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.jansaarthi.R
import com.example.jansaarthi.data.model.SavedSchemeRecord
import com.example.jansaarthi.data.repository.ComparisonToggleResult
import com.example.jansaarthi.data.repository.SavedSchemeErrorType
import com.example.jansaarthi.ui.components.ComparisonTrayBar
import com.example.jansaarthi.ui.screens.schemes.localizedCategoryLabel
import com.example.jansaarthi.ui.screens.schemes.localizedEligibilityStatus
import com.example.jansaarthi.ui.screens.schemes.localizedFullGovernmentLevel
import com.example.jansaarthi.ui.screens.schemes.localizedSchemeDisplayName
import com.example.jansaarthi.ui.screens.schemes.localizedShortGovernmentLevel
import com.example.jansaarthi.ui.theme.isAppInDarkTheme
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

internal fun formatSavedDateForDisplay(isoTimestamp: String?): String? {
    val clean = isoTimestamp?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val patterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSSX",
        "yyyy-MM-dd'T'HH:mm:ssX",
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'"
    )
    for (pattern in patterns) {
        try {
            val parser = SimpleDateFormat(pattern, Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val date = parser.parse(clean)
            if (date != null) {
                val outFmt = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
                return outFmt.format(date)
            }
        } catch (_: Exception) {
        }
    }
    return clean.substringBefore("T").takeIf { it.length >= 8 }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedSchemesScreen(
    onBack: () -> Unit,
    onExploreCatalogue: () -> Unit,
    onViewSchemeDetails: (String) -> Unit,
    onOpenComparison: () -> Unit,
    onRequireLogin: () -> Unit,
    viewModel: SavedSchemesViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val isDark = isAppInDarkTheme()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            ComparisonTrayBar(
                selectedIds = uiState.selectedCompareIds,
                onRemoveId = { viewModel.removeCompareSelection(it) },
                onClearAll = { viewModel.clearCompareSelection() },
                onCompareClick = onOpenComparison
            )
        },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.saved_screen_title),
                            fontWeight = FontWeight.Bold,
                            fontSize = 19.sp,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        val count = uiState.savedSchemes.size
                        if (!uiState.isLoading && count > 0) {
                            Text(
                                text = if (count == 1) {
                                    stringResource(R.string.saved_count_one)
                                } else {
                                    stringResource(R.string.saved_count_fmt, count)
                                },
                                fontSize = 12.sp,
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
                    if (!uiState.isLoading) {
                        IconButton(onClick = { viewModel.refresh() }) {
                            Icon(
                                Icons.Default.Refresh,
                                contentDescription = stringResource(R.string.saved_cd_refresh),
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(paddingValues)
        ) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    uiState.isLoading && uiState.savedSchemes.isEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(
                                    color = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(38.dp)
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = stringResource(R.string.saved_loading),
                                    fontSize = 13.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    uiState.errorType != null && uiState.savedSchemes.isEmpty() -> {
                        val isAuth = uiState.errorType == SavedSchemeErrorType.AUTH
                        SavedSchemesFeedback(
                            icon = if (isAuth) Icons.Default.Lock else Icons.Default.CloudOff,
                            iconTint = MaterialTheme.colorScheme.error,
                            badgeBg = MaterialTheme.colorScheme.errorContainer,
                            title = stringResource(if (isAuth) R.string.saved_auth_title else R.string.saved_error_title),
                            message = if (isAuth) {
                                stringResource(R.string.saved_auth_msg)
                            } else {
                                uiState.errorMessage ?: stringResource(R.string.saved_feedback_failed)
                            },
                            primaryLabel = stringResource(if (isAuth) R.string.rec_login_again else R.string.schemes_retry),
                            onPrimaryClick = { if (isAuth) onRequireLogin() else viewModel.refresh() },
                            secondaryLabel = if (isAuth) stringResource(R.string.schemes_retry) else null,
                            onSecondaryClick = if (isAuth) { { viewModel.refresh() } } else null
                        )
                    }

                    uiState.savedSchemes.isEmpty() -> {
                        SavedSchemesFeedback(
                            icon = Icons.Default.BookmarkBorder,
                            iconTint = MaterialTheme.colorScheme.secondary,
                            badgeBg = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f),
                            title = stringResource(R.string.saved_empty_title),
                            message = stringResource(R.string.saved_empty_subtitle),
                            primaryLabel = stringResource(R.string.saved_explore_catalogue),
                            onPrimaryClick = onExploreCatalogue
                        )
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (uiState.errorMessage != null) {
                                item {
                                    Surface(
                                        color = MaterialTheme.colorScheme.errorContainer,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = uiState.errorMessage!!,
                                                color = MaterialTheme.colorScheme.onErrorContainer,
                                                fontSize = 12.sp,
                                                modifier = Modifier.weight(1f)
                                            )
                                            TextButton(onClick = { viewModel.refresh() }) {
                                                Text(stringResource(R.string.schemes_retry), fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }

                            items(
                                items = uiState.savedSchemes,
                                key = { it.canonicalId.ifEmpty { it.hashCode().toString() } }
                            ) { record ->
                                val id = record.canonicalId
                                val isInFlight = id in uiState.inFlightIds
                                val isSelectedForCompare = id in uiState.selectedCompareIds
                                SavedSchemeCard(
                                    record = record,
                                    isDark = isDark,
                                    isMutating = isInFlight,
                                    isSelectedForCompare = isSelectedForCompare,
                                    onViewDetails = {
                                        if (id.isNotBlank()) onViewSchemeDetails(id)
                                    },
                                    onRemoveBookmark = {
                                        viewModel.removeSavedScheme(id) { res ->
                                            scope.launch {
                                                val msg = if (res.isSuccess) {
                                                    context.getString(R.string.saved_feedback_removed)
                                                } else {
                                                    res.exceptionOrNull()?.message
                                                        ?: context.getString(R.string.saved_feedback_failed)
                                                }
                                                snackbarHostState.showSnackbar(msg)
                                            }
                                        }
                                    },
                                    onCompareToggle = {
                                        val result = viewModel.toggleCompare(id)
                                        if (result == ComparisonToggleResult.MAX_LIMIT_REACHED) {
                                            scope.launch {
                                                snackbarHostState.showSnackbar(
                                                    context.getString(R.string.compare_max_limit_msg)
                                                )
                                            }
                                        }
                                    }
                                )
                            }

                            item { Spacer(modifier = Modifier.height(12.dp)) }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SavedSchemeCard(
    record: SavedSchemeRecord,
    isDark: Boolean,
    isMutating: Boolean,
    isSelectedForCompare: Boolean,
    onViewDetails: () -> Unit,
    onRemoveBookmark: () -> Unit,
    onCompareToggle: () -> Unit
) {
    val scheme = record.scheme
    val neutralBadgeBg = if (isDark) Color(0xFF1E2D42) else Color(0xFFF1F5F9)
    val neutralBadgeText = if (isDark) Color(0xFFCBD5E1) else Color(0xFF475569)
    val formattedDate = remember(record.savedAt) { formatSavedDateForDisplay(record.savedAt) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = record.isAvailable && scheme != null) { onViewDetails() },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            width = if (isSelectedForCompare) 1.5.dp else 1.dp,
            color = if (isSelectedForCompare) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (record.canonicalId.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isDark) Color(0xFF263B59) else Color(0xFFE8EEF7)
                        ) {
                            Text(
                                text = record.canonicalId,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) Color(0xFF93C5FD) else Color(0xFF17243A),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    if (scheme != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = localizedShortGovernmentLevel(scheme.resolvedGovernmentLevel),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    } else {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.errorContainer
                        ) {
                            Text(
                                text = stringResource(R.string.saved_unavailable_badge),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                Text(
                    text = if (formattedDate != null) {
                        stringResource(R.string.saved_date_fmt, formattedDate)
                    } else {
                        stringResource(R.string.saved_date_unknown)
                    },
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = localizedSchemeDisplayName(record.displayName),
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                lineHeight = 21.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            if (scheme == null || !record.isAvailable) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = record.unavailableReason ?: stringResource(R.string.saved_unavailable_desc),
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 18.sp
                )
            } else {
                val authority = scheme.ministry?.takeIf { it.isNotBlank() }
                    ?: localizedFullGovernmentLevel(scheme.resolvedGovernmentLevel)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = authority,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = localizedCategoryLabel(scheme.displayCategory),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.secondary
                )

                Spacer(modifier = Modifier.height(8.dp))
                Surface(shape = RoundedCornerShape(6.dp), color = neutralBadgeBg) {
                    Text(
                        text = "${stringResource(R.string.rec_verification_label)}: ${
                            localizedEligibilityStatus(scheme.resolvedVerificationStatus)
                        }",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = neutralBadgeText,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onRemoveBookmark,
                    enabled = !isMutating,
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    if (isMutating) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            Icons.Default.BookmarkRemove,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.saved_remove_action),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                if (record.isAvailable && scheme != null) {
                    OutlinedButton(
                        onClick = onCompareToggle,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(
                            1.dp,
                            if (isSelectedForCompare) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outline
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (isSelectedForCompare) {
                                MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f)
                            } else {
                                Color.Transparent
                            }
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = stringResource(
                                if (isSelectedForCompare) R.string.compare_selected_action else R.string.compare_select_action
                            ),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isSelectedForCompare) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    TextButton(
                        onClick = onViewDetails,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.schemes_details_cta),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedSchemesFeedback(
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
