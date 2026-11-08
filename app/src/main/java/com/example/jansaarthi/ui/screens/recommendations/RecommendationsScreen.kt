package com.example.jansaarthi.ui.screens.recommendations

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.jansaarthi.R
import com.example.jansaarthi.data.model.CompletedClarificationMeta
import com.example.jansaarthi.data.model.ProfileSaveCandidate
import com.example.jansaarthi.data.model.RecommendationItem
import com.example.jansaarthi.data.model.RecommendationProfileSummary
import com.example.jansaarthi.data.model.RecommendationResponse
import com.example.jansaarthi.data.repository.ComparisonToggleResult
import com.example.jansaarthi.ui.components.ComparisonTrayBar
import com.example.jansaarthi.ui.screens.clarification.localizedAnswerFieldLabel
import com.example.jansaarthi.ui.screens.clarification.localizedClarificationAnswerValue
import com.example.jansaarthi.ui.screens.schemes.localizedCategoryLabel
import com.example.jansaarthi.ui.screens.schemes.localizedEligibilityStatus
import com.example.jansaarthi.ui.screens.schemes.localizedFullGovernmentLevel
import com.example.jansaarthi.ui.screens.schemes.localizedSchemeDisplayName
import com.example.jansaarthi.ui.screens.schemes.localizedSchemeStatusBadge
import com.example.jansaarthi.ui.screens.schemes.localizedShortGovernmentLevel
import com.example.jansaarthi.ui.screens.schemes.localizedStatesList
import com.example.jansaarthi.ui.theme.isAppInDarkTheme
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecommendationsScreen(
    onBack: () -> Unit,
    onEditRequirement: () -> Unit,
    onNavigateToProfile: () -> Unit,
    onViewSchemeDetails: (String) -> Unit,
    onRequireLogin: () -> Unit,
    onOpenComparison: () -> Unit = {},
    onEditClarificationAnswers: (String) -> Unit = {},
    viewModel: RecommendationsViewModel = viewModel()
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
                    Text(
                        text = stringResource(R.string.rec_screen_title),
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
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
                    TextButton(onClick = onEditRequirement) {
                        Text(
                            text = stringResource(R.string.rec_edit_requirement),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    if (!uiState.isLoading) {
                        IconButton(onClick = { viewModel.retry() }) {
                            Icon(
                                Icons.Default.Refresh,
                                contentDescription = stringResource(R.string.rec_cd_refresh),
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
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when {
                    uiState.isLoading -> {
                        RecommendationsLoadingView()
                    }

                    uiState.errorType != null -> {
                        val isAuth = uiState.errorType == RecommendationErrorType.AUTH
                        RecommendationsFeedbackView(
                            icon = if (isAuth) Icons.Default.Lock else Icons.Default.CloudOff,
                            iconTint = MaterialTheme.colorScheme.error,
                            badgeBg = MaterialTheme.colorScheme.errorContainer,
                            title = stringResource(
                                if (isAuth) R.string.rec_error_auth_title else R.string.rec_error_title
                            ),
                            message = localizedRecommendationErrorMessage(uiState.errorType, uiState.errorMessage),
                            primaryLabel = stringResource(
                                if (isAuth) R.string.rec_login_again else R.string.schemes_retry
                            ),
                            onPrimaryClick = {
                                if (isAuth) onRequireLogin() else viewModel.retry()
                            },
                            secondaryLabel = stringResource(
                                if (isAuth) R.string.schemes_retry else R.string.rec_edit_requirement
                            ),
                            onSecondaryClick = {
                                if (isAuth) viewModel.retry() else onEditRequirement()
                            }
                        )
                    }

                    uiState.response != null -> {
                        val payload = uiState.response!!
                        RecommendationsContentList(
                            response = payload,
                            uiState = uiState,
                            isDark = isDark,
                            bookmarkedIds = uiState.bookmarkedIds,
                            bookmarkInFlightIds = uiState.bookmarkInFlightIds,
                            selectedCompareIds = uiState.selectedCompareIds,
                            onEditRequirement = onEditRequirement,
                            onEditClarificationAnswers = onEditClarificationAnswers,
                            onToggleSaveField = { viewModel.toggleSaveCandidateField(it) },
                            onConfirmSaveProfile = { viewModel.confirmSaveClarifiedDetailsToProfile() },
                            onDismissSaveProfile = { viewModel.dismissProfileSaveOffer() },
                            onUseSavedProfile = { viewModel.loadSavedProfileRecommendations() },
                            onNavigateToProfile = onNavigateToProfile,
                            onViewSchemeDetails = onViewSchemeDetails,
                            onBookmarkToggle = { id ->
                                viewModel.toggleBookmark(id) { res ->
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
                            onCompareToggle = { id ->
                                if (viewModel.toggleCompare(id) == ComparisonToggleResult.MAX_LIMIT_REACHED) {
                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            context.getString(R.string.compare_max_limit_msg)
                                        )
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecommendationsLoadingView() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(28.dp)
        ) {
            CircularProgressIndicator(
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(40.dp)
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = stringResource(R.string.rec_loading_title),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.rec_loading_subtitle),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun RecommendationsFeedbackView(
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
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(28.dp)
        ) {
            Surface(shape = CircleShape, color = badgeBg, modifier = Modifier.size(64.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(30.dp))
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = title,
                fontSize = 18.sp,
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
                OutlinedButton(
                    onClick = onSecondaryClick,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(secondaryLabel)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecommendationsContentList(
    response: RecommendationResponse,
    uiState: RecommendationsUiState,
    isDark: Boolean,
    bookmarkedIds: Set<String>,
    bookmarkInFlightIds: Set<String>,
    selectedCompareIds: List<String>,
    onEditRequirement: () -> Unit,
    onEditClarificationAnswers: (String) -> Unit,
    onToggleSaveField: (String) -> Unit,
    onConfirmSaveProfile: () -> Unit,
    onDismissSaveProfile: () -> Unit,
    onUseSavedProfile: () -> Unit,
    onNavigateToProfile: () -> Unit,
    onViewSchemeDetails: (String) -> Unit,
    onBookmarkToggle: (String) -> Unit,
    onCompareToggle: (String) -> Unit
) {
    val itemsList = response.safeRecommendations
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            RecommendationHeaderCard(
                response = response,
                onEditRequirement = onEditRequirement,
                onUseSavedProfile = onUseSavedProfile
            )
        }

        response.clarificationSession?.let { clarifyMeta ->
            val sid = clarifyMeta.sessionId.orEmpty()
            if (clarifyMeta.safeAnswers.isNotEmpty() || sid.isNotBlank()) {
                item {
                    ClarificationSummaryCard(
                        meta = clarifyMeta,
                        isDark = isDark,
                        onEditAnswers = {
                            if (sid.isNotBlank()) onEditClarificationAnswers(sid) else onEditRequirement()
                        }
                    )
                }
            }

            if (clarifyMeta.safeSaveCandidates.isNotEmpty() && !uiState.profileSaveDismissed) {
                item {
                    ProfileSaveOfferCard(
                        candidates = clarifyMeta.safeSaveCandidates,
                        selectedFields = uiState.selectedSaveFields,
                        isSaving = uiState.isSavingToProfile,
                        savedSuccess = uiState.profileSavedSuccess,
                        saveError = uiState.profileSaveError,
                        isDark = isDark,
                        onToggleField = onToggleSaveField,
                        onConfirmSave = onConfirmSaveProfile,
                        onDismiss = onDismissSaveProfile
                    )
                }
            }
        }

        response.profileSummary?.let { profileSummary ->
            item {
                RecommendationProfileSummaryCard(
                    summary = profileSummary,
                    onNavigateToProfile = onNavigateToProfile
                )
            }
        }

        if (itemsList.isEmpty()) {
            item {
                RecommendationEmptyCard(
                    emptyReason = response.emptyReason,
                    onEditRequirement = onEditRequirement,
                    onNavigateToProfile = onNavigateToProfile
                )
            }
        } else {
            item {
                Text(
                    text = stringResource(R.string.rec_count_summary, response.resolvedTotal),
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            items(
                items = itemsList,
                key = { item -> item.canonicalId.ifEmpty { item.displayName } }
            ) { item ->
                val idKey = item.canonicalId.trim().uppercase()
                RecommendationSchemeCard(
                    item = item,
                    isDark = isDark,
                    isBookmarked = idKey in bookmarkedIds,
                    isBookmarkInFlight = idKey in bookmarkInFlightIds,
                    isSelectedForCompare = idKey in selectedCompareIds,
                    onBookmarkToggle = { onBookmarkToggle(item.canonicalId) },
                    onCompareToggle = { onCompareToggle(item.canonicalId) },
                    onViewSchemeDetails = onViewSchemeDetails
                )
            }
        }

        item {
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecommendationHeaderCard(
    response: RecommendationResponse,
    onEditRequirement: () -> Unit,
    onUseSavedProfile: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = stringResource(R.string.rec_header_title),
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.rec_header_subtitle),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 18.sp
            )

            val query = response.interpretedRequirement?.effectiveQuery?.takeIf { it.isNotBlank() }
            if (query != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f)
                ) {
                    Text(
                        text = stringResource(R.string.rec_query_interpreted_fmt, query),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            response.disclaimer?.takeIf { it.isNotBlank() }?.let { disclaimerText ->
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = disclaimerText,
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 16.sp,
                    fontStyle = FontStyle.Italic
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onEditRequirement,
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.rec_edit_requirement), fontSize = 12.5.sp)
                }
                TextButton(
                    onClick = onUseSavedProfile,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.rec_use_saved_profile),
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClarificationSummaryCard(
    meta: CompletedClarificationMeta,
    isDark: Boolean,
    onEditAnswers: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isDark) Color(0xFF1A2332) else MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.28f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        Icons.Default.QuestionAnswer,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.rec_clarify_summary_title),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                TextButton(
                    onClick = onEditAnswers,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.rec_clarify_edit_answers),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }

            Text(
                text = stringResource(R.string.rec_clarify_summary_note),
                fontSize = 11.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 15.sp
            )

            if (meta.safeAnswers.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    meta.safeAnswers.forEach { ans ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Text(
                                text = "${localizedAnswerFieldLabel(ans.safeField)}: ${localizedClarificationAnswerValue(ans)}",
                                fontSize = 11.5.sp,
                                color = if (ans.skipped) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                fontWeight = if (ans.skipped) FontWeight.Normal else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileSaveOfferCard(
    candidates: List<ProfileSaveCandidate>,
    selectedFields: Set<String>,
    isSaving: Boolean,
    savedSuccess: Boolean,
    saveError: String?,
    isDark: Boolean,
    onToggleField: (String) -> Unit,
    onConfirmSave: () -> Unit,
    onDismiss: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (savedSuccess) {
                if (isDark) Color(0xFF122C1D) else Color(0xFFEBF7EF)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            1.dp,
            if (savedSuccess) Color(0xFF2E7D32).copy(alpha = 0.5f) else MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            if (savedSuccess) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = if (isDark) Color(0xFF66BB6A) else Color(0xFF2E7D32),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.rec_save_profile_success),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Default.PersonAddAlt,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.rec_save_profile_offer_title),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.rec_save_profile_offer_desc),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 16.sp
                )
                Spacer(modifier = Modifier.height(8.dp))

                candidates.forEach { cand ->
                    val checked = cand.safeField in selectedFields
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.background,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 3.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = !isSaving) { onToggleField(cand.safeField) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { if (!isSaving) onToggleField(cand.safeField) }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = localizedAnswerFieldLabel(cand.safeField),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (!cand.currentSavedValue.isNullOrBlank()) {
                                        Text(
                                            text = stringResource(R.string.rec_save_profile_current_fmt, cand.currentSavedValue),
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = stringResource(R.string.rec_save_profile_new_fmt, cand.safeDisplayValue),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                }
                            }
                        }
                    }
                }

                if (!saveError.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = saveError,
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onConfirmSave,
                        enabled = !isSaving && selectedFields.isNotEmpty(),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.rec_save_profile_saving), fontSize = 12.sp)
                        } else {
                            Text(stringResource(R.string.rec_save_profile_confirm), fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    TextButton(
                        onClick = onDismiss,
                        enabled = !isSaving
                    ) {
                        Text(
                            text = stringResource(R.string.rec_save_profile_dismiss),
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecommendationProfileSummaryCard(
    summary: RecommendationProfileSummary,
    onNavigateToProfile: () -> Unit
) {
    val availableBadges = remember(summary) {
        buildList {
            summary.occupation?.takeIf { it.isNotBlank() && !it.equals("Unknown", ignoreCase = true) }?.let { add(it) }
            summary.businessType?.takeIf { it.isNotBlank() }?.let { add(it) }
            val location = listOfNotNull(
                summary.district?.takeIf { it.isNotBlank() },
                summary.state?.takeIf { it.isNotBlank() }
            ).joinToString(", ")
            if (location.isNotBlank()) add(location)
            summary.areaType?.takeIf { it.isNotBlank() }?.let { add(it) }
            summary.educationLevel?.takeIf { it.isNotBlank() }?.let { add(it) }
        }
    }
    val missingFields = summary.safeMissingFields

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Default.AccountCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.rec_profile_summary_title),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            if (availableBadges.isNotEmpty() || summary.ageProvided == true || summary.incomeProvided == true) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.rec_profile_available_label),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    availableBadges.forEach { badge ->
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = badge,
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    if (summary.ageProvided == true) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = stringResource(R.string.rec_field_age),
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    if (summary.incomeProvided == true) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = stringResource(R.string.rec_field_income),
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            if (missingFields.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.rec_profile_missing_label),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    missingFields.take(6).forEach { field ->
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.background,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Text(
                                text = localizedProfileFieldLabel(field),
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.rec_profile_missing_banner),
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onNavigateToProfile,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.rec_update_profile),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RecommendationEmptyCard(
    emptyReason: String?,
    onEditRequirement: () -> Unit,
    onNavigateToProfile: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f),
                modifier = Modifier.size(56.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Default.SearchOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.rec_empty_title),
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = emptyReason?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.rec_empty_default_reason),
                fontSize = 13.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                lineHeight = 19.sp
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = onEditRequirement,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(stringResource(R.string.rec_empty_describe_need), fontWeight = FontWeight.SemiBold)
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = onNavigateToProfile,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(stringResource(R.string.rec_update_profile))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecommendationSchemeCard(
    item: RecommendationItem,
    isDark: Boolean,
    isBookmarked: Boolean = false,
    isBookmarkInFlight: Boolean = false,
    isSelectedForCompare: Boolean = false,
    onBookmarkToggle: () -> Unit = {},
    onCompareToggle: () -> Unit = {},
    onViewSchemeDetails: (String) -> Unit
) {
    var showWhyExpanded by rememberSaveable(item.canonicalId) { mutableStateOf(false) }
    var showMissingExpanded by rememberSaveable(item.canonicalId) { mutableStateOf(false) }

    val relevanceTier = classifyRelevanceTier(item.relevanceClassification)
    val eligibilityTier = classifyEligibilityTier(item.resolvedEligibilityStatus)

    val relBg = when (relevanceTier) {
        RelevanceTier.RELEVANT -> MaterialTheme.colorScheme.tertiaryContainer
        RelevanceTier.POTENTIALLY_RELEVANT -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f)
        RelevanceTier.INSUFFICIENT_INFO -> if (isDark) Color(0xFF1E2D42) else Color(0xFFF1F5F9)
    }
    val relText = when (relevanceTier) {
        RelevanceTier.RELEVANT -> MaterialTheme.colorScheme.tertiary
        RelevanceTier.POTENTIALLY_RELEVANT -> MaterialTheme.colorScheme.secondary
        RelevanceTier.INSUFFICIENT_INFO -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val eligBg = when (eligibilityTier) {
        EligibilityTier.VERIFIED_ELIGIBLE -> MaterialTheme.colorScheme.tertiaryContainer
        EligibilityTier.VERIFIED_INELIGIBLE -> MaterialTheme.colorScheme.errorContainer
        EligibilityTier.UNABLE_TO_DETERMINE, EligibilityTier.NOT_YET_ASSESSED ->
            if (isDark) Color(0xFF1E2D42) else Color(0xFFF8F6F0)
    }
    val eligText = when (eligibilityTier) {
        EligibilityTier.VERIFIED_ELIGIBLE -> MaterialTheme.colorScheme.tertiary
        EligibilityTier.VERIFIED_INELIGIBLE -> MaterialTheme.colorScheme.error
        EligibilityTier.UNABLE_TO_DETERMINE, EligibilityTier.NOT_YET_ASSESSED ->
            MaterialTheme.colorScheme.onSurfaceVariant
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // 1. Canonical ID, Category & Government Level chips + Bookmark
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    if (item.canonicalId.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isDark) Color(0xFF263B59) else Color(0xFFE8EEF7)
                        ) {
                            Text(
                                text = item.canonicalId,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) Color(0xFF93C5FD) else Color(0xFF17243A),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = localizedCategoryLabel(item.resolvedCategory),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.background,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Text(
                            text = localizedShortGovernmentLevel(item.resolvedGovernmentLevel),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onBookmarkToggle,
                    enabled = !isBookmarkInFlight && item.canonicalId.isNotBlank(),
                    modifier = Modifier.size(30.dp)
                ) {
                    if (isBookmarkInFlight) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    } else {
                        Icon(
                            imageVector = if (isBookmarked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                            contentDescription = stringResource(
                                if (isBookmarked) R.string.schemes_cd_saved else R.string.schemes_cd_save_scheme
                            ),
                            tint = if (isBookmarked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 2. Scheme Name
            Text(
                text = localizedSchemeDisplayName(item.displayName),
                fontSize = 16.5.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                lineHeight = 22.sp
            )

            // Ministry & State line when available
            val authorityLine = listOfNotNull(
                item.ministry?.takeIf { it.isNotBlank() },
                item.safeApplicableStates.takeIf { it.isNotEmpty() }?.let { localizedStatesList(it) }
            ).joinToString(" • ")
            if (authorityLine.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = authorityLine,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = localizedFullGovernmentLevel(item.resolvedGovernmentLevel),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 3. Topical Relevance Classification Badge (strictly separated from eligibility)
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = relBg
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = when (relevanceTier) {
                            RelevanceTier.RELEVANT -> Icons.Default.CheckCircleOutline
                            RelevanceTier.POTENTIALLY_RELEVANT -> Icons.Default.Lightbulb
                            RelevanceTier.INSUFFICIENT_INFO -> Icons.Default.Info
                        },
                        contentDescription = null,
                        tint = relText,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = localizedRelevanceLabel(item.relevanceClassification),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = relText
                    )
                }
            }

            // 4. Short Relevant Description / Recorded Target Group
            val desc = item.relevantDescription?.takeIf { it.isNotBlank() }
                ?: item.targetGroupOrPurpose?.takeIf { it.isNotBlank() }
            if (desc != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = desc,
                    fontSize = 13.5.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    lineHeight = 19.sp
                )
            }
            if (!item.targetGroupOrPurpose.isNullOrBlank() && item.targetGroupOrPurpose != desc) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.rec_recorded_target_fmt, item.targetGroupOrPurpose),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // 5. Occupation Clarification Callout when clarificationRequired or mismatch is reported by backend
            val occ = item.occupationAssessment
            if (occ != null && (occ.needsClarification || occ.status.equals("Different occupation", ignoreCase = true))) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Default.WarningAmber,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = stringResource(
                                    if (occ.needsClarification) R.string.rec_occ_clarification_title
                                    else R.string.rec_occ_mismatch_title
                                ),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                        if (!occ.schemeRecordedTarget.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "${stringResource(R.string.rec_occ_recorded_target_label)}: ${occ.schemeRecordedTarget}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (!occ.summary.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = occ.summary,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 16.5.sp
                            )
                        }
                    }
                }
            }

            // 6. Matching Profile Factors (strictly backend-reported; never fabricates occupation badges)
            val factors = item.safeMatchingProfileFactors
            if (factors.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.rec_matching_factors_label),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(5.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    factors.forEach { factor ->
                        val label = localizedProfileFieldLabel(factor.field)
                        val text = if (!factor.value.isNullOrBlank()) "$label: ${factor.value}" else label
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.background,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Text(
                                text = text,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            // 7. Separate Eligibility, Verification & Lifecycle Box (never shows eligibility %, never claims Eligible)
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = eligBg,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.FactCheck,
                                contentDescription = null,
                                tint = eligText,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "${stringResource(R.string.rec_eligibility_label)}: ${
                                    localizedRecommendationEligibilityLabel(item.resolvedEligibilityStatus)
                                }",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = eligText
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(5.dp),
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Text(
                                text = "${stringResource(R.string.rec_verification_label)}: ${
                                    localizedEligibilityStatus(item.resolvedVerificationStatus)
                                }",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }

                    val eligSummary = item.eligibilityAssessment?.summary?.takeIf { it.isNotBlank() }
                    if (eligSummary != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = eligSummary,
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 16.sp
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${stringResource(R.string.scheme_label_lifecycle_status)}: ${
                            localizedSchemeStatusBadge(item.resolvedSchemeStatus)
                        }",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Concise explanation preview + Expandable "Why this scheme?"
            val reasons = item.safeReasons
            if (reasons.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showWhyExpanded = !showWhyExpanded }
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.rec_why_this_scheme),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Icon(
                        imageVector = if (showWhyExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }

                if (!showWhyExpanded) {
                    Text(
                        text = "• ${reasons.first()}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 17.sp,
                        maxLines = 2
                    )
                }

                AnimatedVisibility(visible = showWhyExpanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        reasons.forEach { reason ->
                            Text(
                                text = "• $reason",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 17.sp
                            )
                        }
                    }
                }
            }

            // Expandable "Information still needed"
            val missing = (item.safeMissingInformation +
                (item.eligibilityAssessment?.safePendingCriteria ?: emptyList())).distinct()
            if (missing.isNotEmpty()) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                    modifier = Modifier.padding(top = 4.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showMissingExpanded = !showMissingExpanded }
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.rec_info_needed_count_fmt, missing.size),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Icon(
                        imageVector = if (showMissingExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }

                AnimatedVisibility(visible = showMissingExpanded) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(bottom = 4.dp)
                    ) {
                        missing.forEach { infoItem ->
                            Text(
                                text = "• $infoItem",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 17.sp
                            )
                        }
                    }
                }
            }

            // Bottom Actions: Compare + View Scheme Details (using canonical schemeId)
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onCompareToggle,
                    enabled = item.canonicalId.isNotBlank(),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isSelectedForCompare) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant
                    ),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = if (isSelectedForCompare) {
                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f)
                        } else {
                            Color.Transparent
                        }
                    ),
                    modifier = Modifier.height(44.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp)
                ) {
                    Text(
                        text = stringResource(
                            if (isSelectedForCompare) R.string.compare_selected_action else R.string.compare_select_action
                        ),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isSelectedForCompare) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }

                Button(
                    onClick = { onViewSchemeDetails(item.canonicalId) },
                    enabled = item.canonicalId.isNotBlank(),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.rec_view_scheme_details),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}
