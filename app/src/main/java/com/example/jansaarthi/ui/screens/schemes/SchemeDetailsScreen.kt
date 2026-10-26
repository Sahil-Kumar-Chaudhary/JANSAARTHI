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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.jansaarthi.data.model.SchemeDataCompleteness
import com.example.jansaarthi.data.model.SchemeRecord
import com.example.jansaarthi.ui.theme.isAppInDarkTheme
import java.text.NumberFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SchemeDetailsScreen(
    schemeId: String,
    onBack: () -> Unit,
    viewModel: SchemeDetailsViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val isDark = isAppInDarkTheme()

    LaunchedEffect(schemeId) {
        viewModel.loadSchemeDetails(schemeId)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Scheme Details",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        if (schemeId.isNotBlank()) {
                            Text(
                                text = "ID: $schemeId",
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
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                },
                actions = {
                    if (!uiState.isLoading && schemeId.isNotBlank()) {
                        IconButton(onClick = { viewModel.retry() }) {
                            Icon(
                                Icons.Default.Refresh,
                                contentDescription = "Refresh details",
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
                uiState.isLoading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(38.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "Loading details for $schemeId...",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                uiState.isNotFound -> {
                    DetailsStatusFeedback(
                        icon = Icons.Default.SearchOff,
                        iconTint = MaterialTheme.colorScheme.secondary,
                        badgeBg = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f),
                        title = "Scheme Not Found",
                        message = uiState.errorMessage ?: "The requested scheme record '$schemeId' could not be found in the database.",
                        primaryLabel = "Go Back",
                        onPrimaryClick = onBack
                    )
                }

                uiState.errorMessage != null && uiState.scheme == null -> {
                    DetailsStatusFeedback(
                        icon = Icons.Default.CloudOff,
                        iconTint = MaterialTheme.colorScheme.error,
                        badgeBg = MaterialTheme.colorScheme.errorContainer,
                        title = "Unable to Load Scheme",
                        message = uiState.errorMessage!!,
                        primaryLabel = "Retry",
                        onPrimaryClick = { viewModel.retry() },
                        secondaryLabel = "Go Back",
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
        DetailSectionCard(title = "1. Overview & Description", icon = Icons.Default.Description) {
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
                            text = "Launched: ${scheme.schemeLaunchDate}",
                            fontSize = 11.sp,
                            color = neutralText,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = scheme.displayName,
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
                    text = "Detailed narrative description is not currently populated in the catalogue dataset.",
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
                                text = "Information not verified.",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (scheme.resolvedSchemeStatus.equals("unknown", ignoreCase = true)) {
                            Text(
                                text = "Status currently unknown — official active/discontinued status requires verification.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // 2. Government Level & Ministry
        DetailSectionCard(title = "2. Government Level & Authority", icon = Icons.Default.AccountBalance) {
            val govLabel = when (scheme.resolvedGovernmentLevel.lowercase()) {
                "central" -> "Central Government"
                "state" -> "State Government"
                "union territory" -> "Union Territory"
                else -> "Unknown"
            }
            DetailKeyValueRow("Government Level", govLabel)
            DetailKeyValueRow("Ministry", scheme.ministry?.takeIf { it.isNotBlank() } ?: "Not specified")
            if (!scheme.department.isNullOrBlank()) {
                DetailKeyValueRow("Department", scheme.department)
            }
            if (!scheme.implementingAgency.isNullOrBlank()) {
                DetailKeyValueRow("Implementing Agency", scheme.implementingAgency)
            }
        }

        // 3. Category & Applicable States
        DetailSectionCard(title = "3. Category & Applicable Regions", icon = Icons.Default.Category) {
            DetailKeyValueRow("Category", scheme.displayCategory)
            if (!scheme.subcategory.isNullOrBlank()) {
                DetailKeyValueRow("Subcategory", scheme.subcategory)
            }
            val states = scheme.safeApplicableStates
            DetailKeyValueRow(
                label = "Applicable States",
                value = if (states.isNotEmpty()) {
                    states.joinToString(", ")
                } else {
                    "Not specified in source metadata"
                }
            )
            if (!scheme.geographicalCriteria.isNullOrBlank()) {
                DetailKeyValueRow("Geographical Scope", scheme.geographicalCriteria)
            }
        }

        // 4. Target Beneficiaries & Purpose
        DetailSectionCard(title = "4. Target Beneficiaries & Purpose", icon = Icons.Default.Groups) {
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
                    text = "Target beneficiary group is not specified.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (!scheme.occupation.isNullOrEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                DetailKeyValueRow("Occupations", scheme.occupation.joinToString(", "))
            }
            if (!scheme.socialCategoryCriteria.isNullOrEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                DetailKeyValueRow("Social Categories", scheme.socialCategoryCriteria.joinToString(", "))
            }
            Spacer(modifier = Modifier.height(8.dp))
            Surface(shape = RoundedCornerShape(8.dp), color = neutralBg, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Note: Target group categorization indicates intended policy scope and does not constitute individual eligibility confirmation.",
                    fontSize = 11.5.sp,
                    color = neutralText,
                    lineHeight = 16.sp,
                    modifier = Modifier.padding(10.dp)
                )
            }
        }

        // 5. Benefits
        DetailSectionCard(title = "5. Benefits & Assistance", icon = Icons.Default.Payments) {
            if (scheme.hasAnyFinancialBenefit) {
                val formatter = NumberFormat.getNumberInstance(Locale("en", "IN"))
                if (!scheme.benefitType.isNullOrBlank()) {
                    DetailKeyValueRow("Benefit Type", scheme.benefitType)
                }
                if (scheme.minimumBenefit != null) {
                    DetailKeyValueRow("Minimum Benefit", "₹${formatter.format(scheme.minimumBenefit)}")
                }
                if (scheme.maximumBenefit != null) {
                    DetailKeyValueRow("Maximum Benefit", "₹${formatter.format(scheme.maximumBenefit)}")
                }
                if (!scheme.subsidyDetails.isNullOrBlank()) {
                    DetailKeyValueRow("Subsidy Details", scheme.subsidyDetails)
                }
                if (!scheme.loanDetails.isNullOrBlank()) {
                    DetailKeyValueRow("Loan Details", scheme.loanDetails)
                }
                if (!scheme.interestDetails.isNullOrBlank()) {
                    DetailKeyValueRow("Interest Details", scheme.interestDetails)
                }
                scheme.otherBenefits.orEmpty().filter { it.isNotBlank() }.forEach { extra ->
                    BulletRow(extra)
                }
            } else {
                UnavailableNoticeText("Verified benefit figures and assistance amounts are not currently available for this record.")
            }
        }

        // 6. Eligibility Criteria
        DetailSectionCard(
            title = "6. Eligibility Criteria",
            icon = Icons.AutoMirrored.Filled.Rule,
            trailingBadge = scheme.resolvedEligibilityStatus
        ) {
            val rules = scheme.safeEligibilityCriteria
            if (rules.isNotEmpty()) {
                rules.forEach { rule -> BulletRow(rule) }
            } else {
                UnavailableNoticeText("Eligibility details have not yet been verified.")
            }

            scheme.ageCriteria?.let { age ->
                if (age.minAge != null || age.maxAge != null || !age.description.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    val ageText = age.description ?: listOfNotNull(
                        age.minAge?.let { "Min $it yrs" },
                        age.maxAge?.let { "Max $it yrs" }
                    ).joinToString(" • ")
                    DetailKeyValueRow("Age Criteria", ageText)
                }
            }
            scheme.incomeCriteria?.let { inc ->
                if (inc.maxIncome != null || !inc.description.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    val incText = inc.description ?: "Up to ${inc.currency ?: "INR"} ${inc.maxIncome?.toLong()}"
                    DetailKeyValueRow("Income Criteria", incText)
                }
            }
        }

        // 7. Required Documents
        DetailSectionCard(title = "7. Required Documents", icon = Icons.Default.FolderShared) {
            val docs = scheme.safeRequiredDocuments
            if (docs.isNotEmpty()) {
                docs.forEach { doc -> BulletRow(doc) }
            } else {
                UnavailableNoticeText("Document requirements are not currently available.")
            }
        }

        // 8. Application Process
        DetailSectionCard(title = "8. Application Process", icon = Icons.AutoMirrored.Filled.Assignment) {
            val appStatusLabel = when (scheme.resolvedApplicationStatus.lowercase()) {
                "open" -> "Open"
                "closed" -> "Closed"
                "upcoming" -> "Upcoming"
                else -> "Application availability not confirmed."
            }
            DetailKeyValueRow("Application Status", appStatusLabel)
            Spacer(modifier = Modifier.height(4.dp))
            if (!scheme.applicationProcess.isNullOrBlank()) {
                Text(
                    text = scheme.applicationProcess,
                    fontSize = 13.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 19.sp
                )
            } else {
                UnavailableNoticeText("Step-by-step application instructions are not currently available.")
            }
        }

        // 9. Official Source & Application Links
        DetailSectionCard(title = "9. Official Source & Application Links", icon = Icons.Default.Public) {
            val catalogue = scheme.catalogueSource?.takeIf { it.isNotBlank() }
                ?: scheme.sourcePlatform?.takeIf { it.isNotBlank() }

            DetailKeyValueRow(
                label = "Catalogue Provenance",
                value = if (catalogue != null) "$catalogue (index reference only)" else "Not specified"
            )
            DetailKeyValueRow(
                label = "Official Government Source",
                value = scheme.sourceName?.takeIf { it.isNotBlank() } ?: "Not individually verified"
            )

            Spacer(modifier = Modifier.height(8.dp))

            val specificSourceUrl = scheme.sourceUrl?.takeIf { it.isNotBlank() }
            val appUrl = scheme.officialApplicationUrl?.takeIf { it.isNotBlank() }
            val guidelinesUrl = scheme.officialGuidelinesUrl?.takeIf { it.isNotBlank() }

            if (specificSourceUrl != null) {
                ExternalLinkButton(
                    label = "Open Official Scheme Page",
                    onClick = {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(specificSourceUrl)))
                    }
                )
            } else {
                UnavailableNoticeText("Individual official scheme webpage URL is currently unavailable.")
            }

            if (appUrl != null) {
                Spacer(modifier = Modifier.height(8.dp))
                ExternalLinkButton(
                    label = "Open Official Application Portal",
                    onClick = {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(appUrl)))
                    }
                )
            } else {
                Spacer(modifier = Modifier.height(4.dp))
                UnavailableNoticeText("Official application link is not available.")
            }

            if (guidelinesUrl != null) {
                Spacer(modifier = Modifier.height(8.dp))
                ExternalLinkButton(
                    label = "View Official Guidelines",
                    onClick = {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(guidelinesUrl)))
                    }
                )
            }
        }

        // 10. Verification & Data Completeness Audit
        DetailSectionCard(title = "10. Verification & Update Information", icon = Icons.Default.VerifiedUser) {
            val statusText = when (scheme.resolvedSchemeStatus.lowercase()) {
                "active" -> "Active"
                "discontinued" -> "Discontinued"
                "proposed" -> "Proposed"
                else -> "Status currently unknown."
            }
            val verText = if (scheme.resolvedVerificationStatus.equals("Verified", ignoreCase = true)) {
                "Verified"
            } else {
                "Information not verified."
            }

            DetailKeyValueRow("Lifecycle Status", statusText)
            DetailKeyValueRow("Record Verification", verText)
            DetailKeyValueRow("Last Updated", scheme.lastUpdatedAt ?: scheme.updatedAt ?: "Unknown")
            DetailKeyValueRow("Last Verified", scheme.lastVerifiedAt ?: "Not yet verified")

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Data Completeness Audit",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))

            CompletenessFlagRow("Verified Eligibility Criteria", completeness.hasVerifiedEligibility)
            CompletenessFlagRow("Verified Financial Benefits", completeness.hasVerifiedBenefits)
            CompletenessFlagRow("Verified Required Documents", completeness.hasVerifiedDocuments)
            CompletenessFlagRow("Verified Application Process", completeness.hasVerifiedApplicationProcess)
            CompletenessFlagRow("Official Application URL", completeness.hasOfficialApplicationUrl)
            CompletenessFlagRow("Verified Lifecycle Status", completeness.hasVerifiedStatus)
            CompletenessFlagRow("Traceable Official Source URL", completeness.hasTraceableOfficialSource)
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
                    val isVerified = trailingBadge.equals("Verified", ignoreCase = true)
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
            color = MaterialTheme.colorScheme.onSurfaceVariant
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
                text = if (available) "Available" else "Missing / Unverified",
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
