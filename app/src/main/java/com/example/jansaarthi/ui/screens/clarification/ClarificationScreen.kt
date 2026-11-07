package com.example.jansaarthi.ui.screens.clarification

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.jansaarthi.R
import com.example.jansaarthi.data.model.ClarificationAnswerRecord
import com.example.jansaarthi.data.model.ClarificationOption
import com.example.jansaarthi.data.model.ClarificationQuestion
import com.example.jansaarthi.ui.theme.isAppInDarkTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClarificationScreen(
    onBackExit: () -> Unit,
    onNavigateToRecommendations: () -> Unit,
    onRequireLogin: () -> Unit,
    viewModel: ClarificationViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val isDark = isAppInDarkTheme()

    LaunchedEffect(uiState.navigateToRecommendationsEvent) {
        if (uiState.navigateToRecommendationsEvent) {
            viewModel.consumeNavigationEvent()
            onNavigateToRecommendations()
        }
    }

    val handleBackNavigation: () -> Unit = {
        if (!viewModel.navigateToPreviousStep()) {
            onBackExit()
        }
    }

    BackHandler(enabled = !uiState.isStarting && !uiState.isCompleting) {
        handleBackNavigation()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.clarify_screen_title),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = handleBackNavigation,
                        enabled = !uiState.isStarting && !uiState.isCompleting
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.scheme_cd_back),
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                },
                actions = {
                    if (!uiState.isStarting && !uiState.readyReviewScreen && uiState.activeQuestion != null) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f),
                            modifier = Modifier.padding(end = 12.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.clarify_step_fmt, uiState.displayStepNumber),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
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
                .imePadding()
        ) {
            when {
                uiState.isStarting || uiState.isCompleting -> {
                    val statusMsg = if (uiState.isCompleting) {
                        stringResource(R.string.clarify_generating)
                    } else {
                        stringResource(R.string.clarify_starting)
                    }
                    ClarificationLoadingState(message = statusMsg)
                }

                uiState.errorKind != ClarificationErrorKind.NONE && uiState.activeQuestion == null && !uiState.readyReviewScreen -> {
                    ClarificationErrorState(
                        errorKind = uiState.errorKind,
                        errorMessage = uiState.errorMessage,
                        onRetry = { viewModel.retryLastAction() },
                        onStartFresh = { viewModel.startFreshSession() },
                        onLoginAgain = onRequireLogin
                    )
                }

                uiState.readyReviewScreen -> {
                    ClarificationReadyReviewBody(
                        answers = uiState.submittedAnswers,
                        errorMessage = uiState.errorMessage,
                        isDark = isDark,
                        onEditLast = { viewModel.navigateToPreviousStep() },
                        onFindSchemes = { viewModel.completeAndFindSchemes() }
                    )
                }

                uiState.activeQuestion != null -> {
                    val q = uiState.activeQuestion!!
                    ClarificationQuestionBody(
                        question = q,
                        draft = uiState.activeDraft,
                        canGoBack = uiState.canNavigateBackToPreviousQuestion,
                        canCompleteEarly = uiState.sessionSnapshot?.canCompleteEarly == true && uiState.displayStepNumber > 1,
                        isSubmitting = uiState.isSubmitting,
                        validationErrorKey = uiState.validationErrorKey,
                        serverError = uiState.errorMessage,
                        errorKind = uiState.errorKind,
                        isDark = isDark,
                        onSelectOption = { opt ->
                            viewModel.selectOption(opt.safeId, opt.safeValue)
                        },
                        onFreeTextChange = { text -> viewModel.updateFreeText(text) },
                        onPrevious = { viewModel.navigateToPreviousStep() },
                        onSkip = { viewModel.submitCurrentAnswer(skipQuestion = true) },
                        onContinue = { viewModel.submitCurrentAnswer(skipQuestion = false) },
                        onFindNow = { viewModel.completeAndFindSchemes() },
                        onStartFresh = { viewModel.startFreshSession() }
                    )
                }

                else -> {
                    ClarificationLoadingState(message = stringResource(R.string.clarify_starting))
                }
            }
        }
    }
}

@Composable
private fun ClarificationLoadingState(message: String) {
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
                text = message,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun ClarificationErrorState(
    errorKind: ClarificationErrorKind,
    errorMessage: String?,
    onRetry: () -> Unit,
    onStartFresh: () -> Unit,
    onLoginAgain: () -> Unit
) {
    val icon = when (errorKind) {
        ClarificationErrorKind.AUTH -> Icons.Default.Lock
        ClarificationErrorKind.EXPIRED -> Icons.Default.Schedule
        else -> Icons.Default.CloudOff
    }
    val title = when (errorKind) {
        ClarificationErrorKind.AUTH -> stringResource(R.string.rec_error_auth_title)
        ClarificationErrorKind.EXPIRED -> stringResource(R.string.clarify_expired_title)
        else -> stringResource(R.string.clarify_error_title)
    }
    val body = when (errorKind) {
        ClarificationErrorKind.AUTH -> stringResource(R.string.rec_error_auth_msg)
        ClarificationErrorKind.EXPIRED -> stringResource(R.string.clarify_expired_msg)
        else -> errorMessage?.takeIf { it.isNotBlank() } ?: stringResource(R.string.rec_err_network)
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(28.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.size(64.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(30.dp))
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
                text = body,
                fontSize = 13.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                lineHeight = 19.sp
            )
            Spacer(modifier = Modifier.height(20.dp))
            Button(
                onClick = when (errorKind) {
                    ClarificationErrorKind.AUTH -> onLoginAgain
                    ClarificationErrorKind.EXPIRED -> onStartFresh
                    else -> onRetry
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = when (errorKind) {
                        ClarificationErrorKind.AUTH -> stringResource(R.string.rec_login_again)
                        ClarificationErrorKind.EXPIRED -> stringResource(R.string.clarify_start_fresh)
                        else -> stringResource(R.string.schemes_retry)
                    },
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun ClarificationQuestionBody(
    question: ClarificationQuestion,
    draft: ClarificationDraftAnswer,
    canGoBack: Boolean,
    canCompleteEarly: Boolean,
    isSubmitting: Boolean,
    validationErrorKey: String?,
    serverError: String?,
    errorKind: ClarificationErrorKind,
    isDark: Boolean,
    onSelectOption: (ClarificationOption) -> Unit,
    onFreeTextChange: (String) -> Unit,
    onPrevious: () -> Unit,
    onSkip: () -> Unit,
    onContinue: () -> Unit,
    onFindNow: () -> Unit,
    onStartFresh: () -> Unit
) {
    val selectedOption = question.safeOptions.find {
        it.safeId == draft.selectedOptionId || it.safeValue == draft.selectedValue
    }
    val showFreeText = selectedOption?.requiresFreeText == true ||
        question.inputType == "free_text" ||
        question.safeOptions.isEmpty()

    Column(modifier = Modifier.fillMaxSize()) {
        if (isSubmitting) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp),
                color = MaterialTheme.colorScheme.secondary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            Text(
                text = stringResource(R.string.clarify_header_title),
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.clarify_header_subtitle),
                fontSize = 13.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 19.sp
            )

            Spacer(modifier = Modifier.height(16.dp))

        // Main Question Card
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = localizedQuestionPrompt(question),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    lineHeight = 23.sp
                )

                val explanation = localizedQuestionReason(question)
                if (explanation.isNotBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isDark) Color(0xFF1F2B3A) else MaterialTheme.colorScheme.secondary.copy(alpha = 0.09f)
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.HelpOutline,
                                contentDescription = stringResource(R.string.clarify_why_asking),
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(16.dp).padding(top = 2.dp)
                            )
                            Column {
                                Text(
                                    text = stringResource(R.string.clarify_why_asking),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                                Text(
                                    text = explanation,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    lineHeight = 16.sp
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Option Cards
                question.safeOptions.forEach { option ->
                    val isSelected = selectedOption?.safeId == option.safeId && option.safeId.isNotBlank() ||
                        (draft.selectedValue != null && draft.selectedValue == option.safeValue)
                    val label = localizedOptionLabel(option)

                    val cardBg = when {
                        isSelected && isDark -> Color(0xFF282417)
                        isSelected -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.11f)
                        else -> MaterialTheme.colorScheme.background
                    }
                    val borderColor = if (isSelected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = cardBg,
                        border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .semantics {
                                selected = isSelected
                                contentDescription = label
                            }
                            .clickable(enabled = !isSubmitting, role = Role.RadioButton) {
                                onSelectOption(option)
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (isSelected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = label,
                                fontSize = 14.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Free-text Input when "Other" selected or text question
                AnimatedVisibility(visible = showFreeText) {
                    Column(modifier = Modifier.padding(top = 10.dp)) {
                        OutlinedTextField(
                            value = draft.freeText,
                            onValueChange = onFreeTextChange,
                            enabled = !isSubmitting,
                            label = { Text(stringResource(R.string.clarify_other_input_label)) },
                            placeholder = {
                                Text(
                                    localizedQuestionPlaceholder(question),
                                    fontSize = 12.5.sp
                                )
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                }

                // Inline Validation or Network Error Banner
                val displayError = when (validationErrorKey) {
                    "other_text" -> stringResource(R.string.clarify_err_other_text)
                    "select_or_text" -> stringResource(R.string.clarify_err_select_or_text)
                    else -> serverError
                }

                if (!displayError.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = displayError,
                                fontSize = 12.5.sp,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            if (errorKind == ClarificationErrorKind.EXPIRED) {
                                TextButton(onClick = onStartFresh) {
                                    Text(stringResource(R.string.clarify_start_fresh), fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Button(
                onClick = onContinue,
                enabled = !isSubmitting,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.clarify_submitting), fontWeight = FontWeight.Bold)
                } else {
                    Text(stringResource(R.string.clarify_continue), fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }

            if (canGoBack || question.optional) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (canGoBack) {
                        TextButton(
                            onClick = onPrevious,
                            enabled = !isSubmitting
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.clarify_previous_question), fontSize = 13.sp)
                        }
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }

                    if (question.optional) {
                        TextButton(
                            onClick = onSkip,
                            enabled = !isSubmitting
                        ) {
                            Text(
                                text = stringResource(R.string.clarify_skip_optional),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }
            }

            if (canCompleteEarly) {
                Spacer(modifier = Modifier.height(2.dp))
                OutlinedButton(
                    onClick = onFindNow,
                    enabled = !isSubmitting,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f))
                ) {
                    Text(
                        text = stringResource(R.string.clarify_skip_rest_cta),
                        fontSize = 13.sp,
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
private fun ClarificationReadyReviewBody(
    answers: List<ClarificationAnswerRecord>,
    errorMessage: String?,
    isDark: Boolean,
    onEditLast: () -> Unit,
    onFindSchemes: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        Text(
            text = stringResource(R.string.clarify_ready_title),
            fontSize = 21.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.clarify_ready_subtitle),
            fontSize = 13.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            lineHeight = 19.sp
        )

        Spacer(modifier = Modifier.height(16.dp))

        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Default.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.clarify_review_answers),
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (answers.isEmpty()) {
                    Text(
                        text = stringResource(R.string.clarify_no_answers_yet),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    answers.forEach { ans ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isDark) Color(0xFF1F2733) else MaterialTheme.colorScheme.background,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = localizedAnswerFieldLabel(ans.safeField),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = localizedClarificationAnswerValue(ans),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (ans.skipped) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        if (!errorMessage.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = errorMessage,
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        Button(
            onClick = onFindSchemes,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        ) {
            Text(
                text = stringResource(R.string.clarify_find_schemes),
                fontSize = 15.5.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.width(6.dp))
            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
        }

        if (answers.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = onEditLast,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.clarify_previous_question), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
