package `in`.zerotax.app.ui.nri

import `in`.zerotax.app.ui.components.ZeroTaxPrimaryButton
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.zerotax.app.ui.components.*
import `in`.zerotax.app.ui.theme.*
import `in`.zerotax.core.taxengine.advanced.Form10IeaBusinessRegimeEngine
import `in`.zerotax.core.taxengine.advanced.NonResidentTaxAndResidencyEngine
import `in`.zerotax.core.taxengine.advanced.NonResidentTaxAndResidencyEngine.ResidencyEvaluationInput
import `in`.zerotax.core.taxengine.advanced.NonResidentTaxAndResidencyEngine.ResidencyStatus
import `in`.zerotax.core.taxengine.advanced.NonResidentTaxAndResidencyEngine.NriTaxPortfolioInput

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DualRegionNriComplianceScreen(
    pan: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    androidx.activity.compose.BackHandler(onBack = onBack)
    // Section 6 Residency Inputs
    var daysCurrentFyText by remember { mutableStateOf("") }
    var daysPast4FysText by remember { mutableStateOf("") }
    var daysPast7FysText by remember { mutableStateOf("") }
    var isCitizenVisiting by remember { mutableStateOf(true) }
    var isLeavingForJob by remember { mutableStateOf(false) }
    var indianIncomeOver15L by remember { mutableStateOf(false) }

    // NRI Portfolio Inputs
    var nreInterestText by remember { mutableStateOf("") }
    var fcnrInterestText by remember { mutableStateOf("") }
    var nroInterestText by remember { mutableStateOf("") }
    var foreignIncomeText by remember { mutableStateOf("") }
    var selectedCountry by remember { mutableStateOf("United States") }
    var treatyRateText by remember { mutableStateOf("15.0") }

    var copyStatusMessage by remember { mutableStateOf<String?>(null) }
    val clipboardManager = LocalClipboardManager.current

    val residencyInput = remember(
        daysCurrentFyText, daysPast4FysText, daysPast7FysText,
        isCitizenVisiting, isLeavingForJob, indianIncomeOver15L
    ) {
        ResidencyEvaluationInput(
            daysInIndiaCurrentFy = daysCurrentFyText.toIntOrNull() ?: 0,
            daysInIndiaPast4Fys = daysPast4FysText.toIntOrNull() ?: 0,
            daysInIndiaPast7Fys = daysPast7FysText.toIntOrNull() ?: 0,
            isIndianCitizenOrPersonOfIndianOrigin = isCitizenVisiting,
            isVisitingIndia = isCitizenVisiting,
            isLeavingIndiaForEmploymentOrCrew = isLeavingForJob,
            totalIndianIncomeExcludingForeignRupees = if (indianIncomeOver15L) 1500001L else 0L
        )
    }

    val residencyDecision = remember(residencyInput) {
        NonResidentTaxAndResidencyEngine.evaluateResidency(residencyInput)
    }

    val portfolioInput = remember(
        residencyDecision, nreInterestText, fcnrInterestText, nroInterestText,
        foreignIncomeText, selectedCountry, treatyRateText
    ) {
        NriTaxPortfolioInput(
            residencyStatus = residencyDecision.status,
            nreAccountInterestRupees = nreInterestText.toLongOrNull() ?: 0L,
            fcnrDepositInterestRupees = fcnrInterestText.toLongOrNull() ?: 0L,
            nroAccountInterestRupees = nroInterestText.toLongOrNull() ?: 0L,
            foreignSourcedIncomeRupees = foreignIncomeText.toLongOrNull() ?: 0L,
            dtaaCountry = selectedCountry,
            dtaaTreatyRatePercent = treatyRateText.toDoubleOrNull() ?: 15.0
        )
    }

    val taxResult = remember(portfolioInput) {
        NonResidentTaxAndResidencyEngine.computeNriTax(portfolioInput, pan)
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            ZeroTaxTopAppBar(
                title = "NRI Tax Suite",
                subtitle = "Sec 6 Residency & DTAA Form 10F",
                pan = pan,
                onBack = onBack,
                badgeText = residencyDecision.status.shortCode,
                badgeTone = BadgeTone.SUCCESS
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Section 6 Residency Verdict Hero Card
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow)),
                    colors = CardDefaults.cardColors(
                        containerColor = if (residencyDecision.status == ResidencyStatus.NON_RESIDENT_INDIAN) {
                            if (isSystemInDarkTheme()) EnterpriseTeal900.copy(alpha = 0.35f) else EnterpriseTeal50
                        } else getIndigoStatutoryBg()
                    ),
                    border = CardDefaults.outlinedCardBorder().copy(
                        width = 1.dp,
                        brush = androidx.compose.ui.graphics.SolidColor(
                            if (residencyDecision.status == ResidencyStatus.NON_RESIDENT_INDIAN) EnterpriseTeal600 else IndigoStatutory
                        )
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Section 6 Residential Status:", style = MaterialTheme.typography.labelSmall, color = Slate600)
                                Text(
                                    text = residencyDecision.status.title,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                            StatutoryBadge(
                                text = residencyDecision.statutoryClause,
                                tone = BadgeTone.STATUTORY
                            )
                        }

                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = residencyDecision.explanation,
                            style = MaterialTheme.typography.bodySmall,
                            color = Slate700
                        )

                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(color = Slate200, thickness = 0.5.dp)
                        Spacer(Modifier.height(8.dp))

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Global Income Taxable?", style = TextStyle(fontFamily = InterFontFamily, fontSize = 11.sp, color = Slate600))
                                Text(
                                    if (residencyDecision.isGlobalIncomeTaxableInIndia) "YES (All Worldwide)" else "NO (India Only)",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = if (residencyDecision.isGlobalIncomeTaxableInIndia) CrimsonDanger else EmeraldSuccess
                                    )
                                )
                            }
                            HorizontalDivider(color = Slate200.copy(alpha = 0.5f), thickness = 0.5.dp)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("NRE 100% Tax Exemption?", style = TextStyle(fontFamily = InterFontFamily, fontSize = 11.sp, color = Slate600))
                                Text(
                                    if (residencyDecision.isEligibleForNreTaxExemption) "YES (Sec 10(4))" else "NO (Resident NRO/SB)",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = if (residencyDecision.isEligibleForNreTaxExemption) EmeraldSuccess else CrimsonDanger
                                    )
                                )
                            }
                            HorizontalDivider(color = Slate200.copy(alpha = 0.5f), thickness = 0.5.dp)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Sec 44AD Presumptive?", style = TextStyle(fontFamily = InterFontFamily, fontSize = 11.sp, color = Slate600))
                                Text(
                                    if (residencyDecision.isEligibleForSection44AD) "ELIGIBLE" else "BARRED (Resident Only)",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        color = if (residencyDecision.isEligibleForSection44AD) EmeraldSuccess else AmberWarning
                                    )
                                )
                            }
                        }
                    }
                }
            }

            // Section 6 Physical Presence Calculator Inputs
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow)),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = CardDefaults.outlinedCardBorder().copy(
                        width = 1.dp,
                        brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outlineVariant)
                    )
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "Section 6 Physical Stay Calculator (FY 2025-26)",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                        Spacer(Modifier.height(10.dp))

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = daysCurrentFyText,
                                onValueChange = { daysCurrentFyText = it },
                                label = { Text("Days in India (Current FY)") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                textStyle = TextStyle(fontFamily = FigureFontFamily, fontSize = 13.sp)
                            )
                            OutlinedTextField(
                                value = daysPast4FysText,
                                onValueChange = { daysPast4FysText = it },
                                label = { Text("Days in Preceding 4 FYs") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                textStyle = TextStyle(fontFamily = FigureFontFamily, fontSize = 13.sp)
                            )
                        }

                        Spacer(Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Indian Citizen / PIO Visiting India:", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
                                Text("Relaxed 120-day or 182-day threshold", style = TextStyle(fontFamily = InterFontFamily, fontSize = 10.sp, color = Slate600))
                            }
                            Switch(
                                checked = isCitizenVisiting,
                                onCheckedChange = { isCitizenVisiting = it },
                                colors = SwitchDefaults.colors(checkedThumbColor = EnterpriseTeal600)
                            )
                        }

                        Spacer(Modifier.height(6.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Indian Sourced Income > ₹15 Lakhs:", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
                                Text("Triggers 120-day rule u/s 6(1)(c) / 6(1A)", style = TextStyle(fontFamily = InterFontFamily, fontSize = 10.sp, color = Slate600))
                            }
                            Switch(
                                checked = indianIncomeOver15L,
                                onCheckedChange = { indianIncomeOver15L = it },
                                colors = SwitchDefaults.colors(checkedThumbColor = AmberWarning)
                            )
                        }
                    }
                }
            }

            // NRE / FCNR Tax-Free Vault & NRO 30% TDS Reclaimer
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow)),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = CardDefaults.outlinedCardBorder().copy(
                        width = 1.dp,
                        brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outlineVariant)
                    )
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "NRE, FCNR & NRO Bank Portfolios",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            StatutoryBadge(
                                text = "NRE 100% Tax-Free",
                                tone = BadgeTone.SUCCESS
                            )
                        }
                        Spacer(Modifier.height(10.dp))

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = nreInterestText,
                                onValueChange = { nreInterestText = it },
                                label = { Text("NRE Savings Interest (₹)") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                textStyle = TextStyle(fontFamily = FigureFontFamily, fontSize = 13.sp)
                            )
                            OutlinedTextField(
                                value = fcnrInterestText,
                                onValueChange = { fcnrInterestText = it },
                                label = { Text("FCNR Deposit Interest (₹)") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                textStyle = TextStyle(fontFamily = FigureFontFamily, fontSize = 13.sp)
                            )
                            OutlinedTextField(
                                value = nroInterestText,
                                onValueChange = { nroInterestText = it },
                                label = { Text("NRO Interest (30% TDS ₹)") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                textStyle = TextStyle(fontFamily = FigureFontFamily, fontSize = 13.sp)
                            )
                            OutlinedTextField(
                                value = foreignIncomeText,
                                onValueChange = { foreignIncomeText = it },
                                label = { Text("Foreign Sourced Salary (₹)") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                textStyle = TextStyle(fontFamily = FigureFontFamily, fontSize = 13.sp)
                            )
                        }

                        Spacer(Modifier.height(10.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSystemInDarkTheme()) MaterialTheme.colorScheme.surfaceVariant else Slate100)
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Sec 10(4) Exempted", style = MaterialTheme.typography.bodySmall.copy(color = EmeraldSuccess, fontWeight = FontWeight.Medium))
                                Text("₹${"%,d".format(taxResult.nreInterestExemptUnderSec10_4 + taxResult.fcnrInterestExemptUnderSec10_4)}", style = TextStyle(fontFamily = InterFontFamily, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = EmeraldSuccess))
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), thickness = 0.5.dp)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("NRO TDS Withheld (30%)", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium))
                                Text("₹${"%,d".format(taxResult.nroTdsDeductedAt30Percent)}", style = TextStyle(fontFamily = InterFontFamily, fontSize = 13.sp, fontWeight = FontWeight.Bold))
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), thickness = 0.5.dp)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(if (taxResult.estimatedRefundOrBalancePayable >= 0) "Estimated Refund" else "Balance Payable", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold))
                                Text("₹${"%,d".format(kotlin.math.abs(taxResult.estimatedRefundOrBalancePayable))}", style = TextStyle(fontFamily = InterFontFamily, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = if (taxResult.estimatedRefundOrBalancePayable >= 0) EmeraldSuccess else AmberWarning))
                            }
                        }
                    }
                }
            }

            // DTAA Relief Section 90 & Electronic Form 10F Generator
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .animateContentSize(animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow)),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
                    border = CardDefaults.outlinedCardBorder().copy(
                        width = 1.dp,
                        brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outlineVariant)
                    )
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "DTAA Section 90 & Form 10F",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            Button(
                                onClick = {
                                    clipboardManager.setText(AnnotatedString(taxResult.form10FMarkdown))
                                    copyStatusMessage = "Form 10F copied to clipboard!"
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = EnterpriseTeal600),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = null,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("Copy Form 10F", style = TextStyle(fontFamily = InterFontFamily, fontSize = 11.sp, fontWeight = FontWeight.Bold))
                                }
                            }
                        }

                        if (copyStatusMessage != null) {
                            Spacer(Modifier.height(6.dp))
                            StatutoryBadge(text = copyStatusMessage!!, tone = BadgeTone.SUCCESS)
                        }

                        Spacer(Modifier.height(10.dp))

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = selectedCountry,
                                onValueChange = { selectedCountry = it },
                                label = { Text("Country of Residence") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                textStyle = TextStyle(fontFamily = InterFontFamily, fontSize = 13.sp)
                            )
                            OutlinedTextField(
                                value = treatyRateText,
                                onValueChange = { treatyRateText = it },
                                label = { Text("DTAA Rate (%)") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                textStyle = TextStyle(fontFamily = FigureFontFamily, fontSize = 13.sp)
                            )
                        }

                        Spacer(Modifier.height(10.dp))

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(4.dp))
                                .background(MaterialTheme.colorScheme.surface)
                                .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(4.dp))
                                .padding(12.dp)
                        ) {
                            Text(
                                text = taxResult.form10FMarkdown,
                                style = TextStyle(
                                    fontFamily = FigureFontFamily,
                                    fontSize = 11.sp,
                                    lineHeight = 16.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            )
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(88.dp))
            }
        }
    }
}

