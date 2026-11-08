package com.example.jansaarthi.ui.screens.requirement

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.jansaarthi.App
import com.example.jansaarthi.R
import com.example.jansaarthi.data.model.RecommendationRequest
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RequirementScreen(
    onBack: () -> Unit,
    onContinue: () -> Unit,
    onUseSavedProfile: () -> Unit = onContinue,
    onAskAiClick: (() -> Unit)? = null
) {
    val currentUser by App.instance.authRepository.currentUser.collectAsState()
    val scope = rememberCoroutineScope()

    var hydratedFromProfile by remember { mutableStateOf(false) }
    var requirementText by remember { mutableStateOf(currentUser?.purpose ?: "") }
    var income by remember { mutableStateOf(currentUser?.annualFamilyIncome?.toString() ?: "") }
    var occupation by remember { mutableStateOf(currentUser?.occupation ?: "") }
    var businessType by remember { mutableStateOf(currentUser?.businessType ?: "") }
    var state by remember { mutableStateOf(currentUser?.state ?: "") }
    var district by remember { mutableStateOf(currentUser?.district ?: "") }
    var showOptionalContext by remember { mutableStateOf(false) }
    var saveToSavedProfile by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (currentUser == null && App.instance.authRepository.isLoggedIn()) {
            App.instance.authRepository.fetchMe()
        }
    }

    LaunchedEffect(currentUser) {
        val u = currentUser ?: return@LaunchedEffect
        if (!hydratedFromProfile) {
            if (requirementText.isBlank() && !u.purpose.isNullOrBlank()) requirementText = u.purpose
            if (income.isBlank() && u.annualFamilyIncome != null) income = u.annualFamilyIncome.toString()
            if (occupation.isBlank() && !u.occupation.isNullOrBlank()) occupation = u.occupation
            if (businessType.isBlank() && !u.businessType.isNullOrBlank()) businessType = u.businessType
            if (state.isBlank() && !u.state.isNullOrBlank()) state = u.state
            if (district.isBlank() && !u.district.isNullOrBlank()) district = u.district
            hydratedFromProfile = true
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.req_title),
                        fontWeight = FontWeight.Bold,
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
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(paddingValues)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(20.dp)
        ) {
            Text(
                text = stringResource(R.string.req_heading),
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.req_example_hint),
                fontSize = 13.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 19.sp
            )

            // Saved Profile Status Snapshot Banner
            Spacer(modifier = Modifier.height(14.dp))
            val savedSummaryParts = remember(currentUser) {
                listOfNotNull(
                    currentUser?.occupation?.takeIf { it.isNotBlank() && !it.equals("Unknown", ignoreCase = true) },
                    currentUser?.businessType?.takeIf { it.isNotBlank() },
                    currentUser?.state?.takeIf { it.isNotBlank() },
                    currentUser?.educationLevel?.takeIf { it.isNotBlank() }
                )
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.PersonOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.req_saved_profile_banner),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (savedSummaryParts.isNotEmpty()) {
                                savedSummaryParts.joinToString(" • ")
                            } else {
                                stringResource(R.string.req_saved_profile_empty)
                            },
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 16.sp
                        )
                    }
                }
            }

            if (onAskAiClick != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onAskAiClick() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.req_ask_ai_banner),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = requirementText,
                onValueChange = { requirementText = it },
                label = { Text(stringResource(R.string.req_input_label)) },
                placeholder = { Text(stringResource(R.string.req_input_placeholder)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp),
                maxLines = 5,
                shape = RoundedCornerShape(12.dp)
            )

            Spacer(modifier = Modifier.height(18.dp))

            // Collapsible Optional Search Context (never forces any field mandatory; never writes to MongoDB by default)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showOptionalContext = !showOptionalContext }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.req_optional_context_title),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.req_optional_context_desc),
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 15.sp
                        )
                    }
                    Icon(
                        imageVector = if (showOptionalContext) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            AnimatedVisibility(visible = showOptionalContext) {
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    OutlinedTextField(
                        value = occupation,
                        onValueChange = { occupation = it },
                        label = { Text(stringResource(R.string.req_label_occupation)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = businessType,
                        onValueChange = { businessType = it },
                        label = { Text(stringResource(R.string.req_label_business_type)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = income,
                        onValueChange = { income = it },
                        label = { Text(stringResource(R.string.req_label_income)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = state,
                            onValueChange = { state = it },
                            label = { Text(stringResource(R.string.req_label_state)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        OutlinedTextField(
                            value = district,
                            onValueChange = { district = it },
                            label = { Text(stringResource(R.string.req_label_district)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { saveToSavedProfile = !saveToSavedProfile }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = saveToSavedProfile,
                            onCheckedChange = { saveToSavedProfile = it }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.req_save_to_profile_toggle),
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Button(
                onClick = {
                    val user = currentUser
                    val reqText = requirementText.trim().takeIf { it.isNotEmpty() }
                    val cleanOcc = occupation.trim().takeIf { it.isNotEmpty() }
                    val cleanBiz = businessType.trim().takeIf { it.isNotEmpty() }
                    val cleanState = state.trim().takeIf { it.isNotEmpty() }
                    val cleanDistrict = district.trim().takeIf { it.isNotEmpty() }
                    val parsedIncome = income.trim().toDoubleOrNull()?.takeIf { it >= 0.0 }

                    // Send overrides only if supplied/modified relative to saved profile; never pass userId or mobile
                    val transientRequest = RecommendationRequest(
                        requirement = reqText,
                        occupation = cleanOcc.takeIf { it != user?.occupation },
                        businessType = cleanBiz.takeIf { it != user?.businessType },
                        state = cleanState.takeIf { it != user?.state },
                        district = cleanDistrict.takeIf { it != user?.district },
                        annualFamilyIncome = parsedIncome.takeIf {
                            it != null && it.toInt() != user?.annualFamilyIncome
                        },
                        limit = 25
                    ).sanitized()

                    if (saveToSavedProfile && user != null) {
                        isSaving = true
                        scope.launch {
                            val updatedUser = user.copy(
                                purpose = reqText ?: user.purpose,
                                annualFamilyIncome = parsedIncome?.toInt() ?: user.annualFamilyIncome,
                                occupation = cleanOcc ?: user.occupation,
                                businessType = cleanBiz ?: user.businessType,
                                state = cleanState ?: user.state,
                                district = cleanDistrict ?: user.district
                            )
                            App.instance.authRepository.updateProfile(updatedUser)
                            App.instance.recommendationRepository.setPendingClarificationSeed(
                                RecommendationRequest(requirement = reqText, limit = 25)
                            )
                            isSaving = false
                            onContinue()
                        }
                    } else {
                        App.instance.recommendationRepository.setPendingClarificationSeed(transientRequest)
                        onContinue()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                enabled = !isSaving,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(22.dp)
                    )
                } else {
                    Text(
                        text = stringResource(R.string.req_btn_get_recommendations),
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedButton(
                onClick = {
                    App.instance.recommendationRepository.clearClarificationSession()
                    App.instance.recommendationRepository.setPendingRequest(
                        RecommendationRequest(limit = 25)
                    )
                    onUseSavedProfile()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                enabled = !isSaving,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f))
            ) {
                Text(
                    text = stringResource(R.string.req_btn_use_saved_profile),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }
    }
}
