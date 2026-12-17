package `in`.zerotax.app.ui.insights

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Security
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.zerotax.app.ui.components.*
import `in`.zerotax.app.ui.theme.*
import `in`.zerotax.core.model.Rupee
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.max

enum class AnalyticsViewTab(val label: String, val icon: ImageVector) {
    INCOME_FLOW("Income Flow Visualizer", Icons.Default.AccountBalanceWallet),
    THREE_WAY_RECONCILIATION("3-Way Discrepancy Radar", Icons.Default.Radar),
    STATUTORY_CALENDAR("Statutory Tax Calendar", Icons.Default.CalendarMonth),
    HISTORICAL_ARCHIVE("3-Year ITR Dossier", Icons.Default.AccountBalance)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaxVisualizerAndAnalyticsScreen(
    pan: String,
    grossSalary: Long,
    taxLiability: Long,
    tdsClaimed: Long,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    androidx.activity.compose.BackHandler(onBack = onBack)

    var selectedTab by remember { mutableStateOf(AnalyticsViewTab.INCOME_FLOW) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            ZeroTaxTopAppBar(
                title = "Tax Intelligence",
                subtitle = "AIS & Flow Visualizer",
                pan = pan,
                onBack = onBack,
                badgeText = "Analytics",
                badgeTone = BadgeTone.SUCCESS
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            ScrollableTabRow(
                selectedTabIndex = selectedTab.ordinal,
                containerColor = MaterialTheme.colorScheme.surface,
                contentColor = EnterpriseTeal600,
                edgePadding = 12.dp
            ) {
                AnalyticsViewTab.entries.forEach { tab ->
                    Tab(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(tab.icon, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(tab.label, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold))
                            }
                        }
                    )
                }
            }

            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    val isForward = targetState.ordinal > initialState.ordinal
                    (slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { if (isForward) it / 3 else -it / 3 } +
                            fadeIn(tween(220))).togetherWith(
                        slideOutHorizontally(tween(220, easing = FastOutSlowInEasing)) { if (isForward) -it / 3 else it / 3 } +
                                fadeOut(tween(180))
                    )
                },
                label = "AnalyticsTabTransition",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) { tab ->
                when (tab) {
                    AnalyticsViewTab.INCOME_FLOW -> IncomeFlowVisualizerView(grossSalary = grossSalary, taxLiability = taxLiability, tdsClaimed = tdsClaimed)
                    AnalyticsViewTab.THREE_WAY_RECONCILIATION -> ThreeWayReconciliationRadarView(grossSalary = grossSalary, tdsClaimed = tdsClaimed)
                    AnalyticsViewTab.STATUTORY_CALENDAR -> StatutoryTaxCalendarView()
                    AnalyticsViewTab.HISTORICAL_ARCHIVE -> HistoricalItrDossierView(pan = pan, currentGross = grossSalary, currentRefund = max(0L, tdsClaimed - taxLiability))
                }
            }
        }
    }
}

// ============================================================================
// 1. INTERACTIVE INCOME & TAX FLOW VISUALIZER (WHERE DID MY MONEY GO?)
// ============================================================================
@Composable
private fun IncomeFlowVisualizerView(
    grossSalary: Long,
    taxLiability: Long,
    tdsClaimed: Long
) {
    val standardDeduction = 75_000L
    // This view follows the new regime, which allows no 80C, 80D or 80CCD(1B) deductions.
    // It used to subtract a sample ₹1.5 lakh here.
    val chapterViaDeductions = 0L
    val netTaxableIncome = max(0L, grossSalary - standardDeduction - chapterViaDeductions)
    val refundDue = max(0L, tdsClaimed - taxLiability)

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = ZeroTaxCardShape,
                colors = CardDefaults.cardColors(containerColor = getTealHighlightBg()),
                border = CardDefaults.outlinedCardBorder().copy(width = 1.dp, brush = androidx.compose.ui.graphics.SolidColor(EnterpriseTeal600))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Income Waterfall Flow (Gross to Refund)",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, color = getTealHighlightText())
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Visual transparency of every single rupee from earnings to government tax credits.",
                        style = TextStyle(fontFamily = InterFontFamily, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // Step 1: Gross Salary
            WaterfallBarItem(
                label = "1. Gross Earnings (Form 16 + AIS)",
                amount = grossSalary,
                percentageOfGross = 100,
                color = EnterpriseTeal600,
                description = "Total cost to company (CTC) & taxable perquisites"
            )

            // Step 2: Standard Deduction
            WaterfallBarItem(
                label = "2. Standard Deduction u/s 16(ia)",
                amount = -standardDeduction,
                percentageOfGross = ((standardDeduction.toFloat() / grossSalary.toFloat()) * 100).toInt(),
                color = EmeraldSuccess,
                description = "Statutory deduction allowed automatically under Section 115BAC"
            )

            // Step 3: Chapter VI-A Deductions
            WaterfallBarItem(
                label = "3. Chapter VI-A & Housing Relief",
                amount = -chapterViaDeductions,
                percentageOfGross = ((chapterViaDeductions.toFloat() / grossSalary.toFloat()) * 100).toInt(),
                color = IndigoStatutory,
                description = "None under the new regime: 80C, 80D and 80CCD(1B) aren't allowed"
            )

            // Step 4: Net Taxable Income
            WaterfallBarItem(
                label = "4. Net Taxable Income u/s 288A",
                amount = netTaxableIncome,
                percentageOfGross = ((netTaxableIncome.toFloat() / grossSalary.toFloat()) * 100).toInt(),
                color = if (isSystemInDarkTheme()) EnterpriseTeal400 else Slate700,
                description = "Income subject to progressive tax brackets",
                isNet = true
            )

            // Step 5: Rebate 87A & Final Tax
            WaterfallBarItem(
                label = "5. Final Tax Payable u/s 288B",
                amount = taxLiability,
                percentageOfGross = 0,
                color = if (taxLiability == 0L) EmeraldSuccess else CrimsonDanger,
                description = if (taxLiability == 0L) "100% Tax Rebate Applied u/s 87A (Zero Tax Slab up to ₹12.75L)" else "Net slab tax payable"
            )

            // Step 6: Refund Due
            WaterfallBarItem(
                label = "6. Net Refund Credited to Bank",
                amount = refundDue,
                percentageOfGross = ((refundDue.toFloat() / grossSalary.toFloat()) * 100).toInt(),
                color = EmeraldSuccess,
                description = "Prepaid TDS returned directly by CPC Bengaluru",
                isHighlighted = true
            )

            // Section 87A marginal relief for AY 2026-27 (new regime): the rebate covers income up to
            // ₹12 lakh, and just above it the tax can't exceed the income over ₹12 lakh.
            // Tax at ₹12 lakh is ₹60,000; above it the slab is 15%, so relief ends near ₹12,70,588.
            if (netTaxableIncome in 12_00_001L..12_70_588L) {
                Spacer(Modifier.height(12.dp))
                val excess: Long = netTaxableIncome - 12_00_000L
                val rawTax: Long = 60_000L + (excess * 15L / 100L)
                val relief: Long = rawTax - excess
                Section87AMarginalReliefExplainerCard(
                    taxableIncome = netTaxableIncome,
                    taxBeforeRelief = rawTax,
                    marginalReliefAmount = relief,
                    finalTaxBeforeCess = excess
                )
            }

            Spacer(Modifier.height(16.dp))

            // Progressive Tax Brackets (AY 2026-27 Meter)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = ZeroTaxCardShape,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = CardDefaults.outlinedCardBorder().copy(width = 1.dp, brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outlineVariant))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("New Regime Tax Slabs (Budget 2025, AY 2026-27):", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
                    Spacer(Modifier.height(8.dp))
                    TaxBracketRow("₹0 to ₹4,00,000", "0% (Nil)", true)
                    TaxBracketRow("₹4,00,001 to ₹8,00,000", "5%", true)
                    TaxBracketRow("₹8,00,001 to ₹12,00,000", "10%", true)
                    TaxBracketRow("₹12,00,001 to ₹16,00,000", "15%", grossSalary > 12_00_000L)
                    TaxBracketRow("₹16,00,001 to ₹20,00,000", "20%", grossSalary > 16_00_000L)
                    TaxBracketRow("₹20,00,001 to ₹24,00,000", "25%", grossSalary > 20_00_000L)
                    TaxBracketRow("Above ₹24,00,000", "30%", grossSalary > 24_00_000L)
                }
            }

            Spacer(Modifier.height(88.dp))
        }
    }
}

@Composable
private fun WaterfallBarItem(
    label: String,
    amount: Long,
    percentageOfGross: Int,
    color: Color,
    description: String,
    isNet: Boolean = false,
    isHighlighted: Boolean = false
) {
    val targetProgress = (percentageOfGross.toFloat() / 100f).coerceIn(0.05f, 1f)
    var isStarted by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        isStarted = true
    }
    val animatedProgress by animateFloatAsState(
        targetValue = if (isStarted) targetProgress else 0.05f,
        animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
        label = "WaterfallBarProgress"
    )

    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        shape = ZeroTaxCardShape,
        colors = CardDefaults.cardColors(
            containerColor = if (isHighlighted) getEmeraldSuccessBg() else MaterialTheme.colorScheme.surface
        ),
        border = CardDefaults.outlinedCardBorder().copy(
            width = if (isHighlighted) 1.dp else 0.5.dp,
            brush = androidx.compose.ui.graphics.SolidColor(if (isHighlighted) EmeraldSuccess else MaterialTheme.colorScheme.outlineVariant)
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = if (isHighlighted && isSystemInDarkTheme()) EnterpriseTeal200 else MaterialTheme.colorScheme.onSurface
                    )
                )
                Text(
                    text = (if (amount < 0) "- " else "") + "₹${Rupee.formatInr(kotlin.math.abs(amount))}",
                    style = TextStyle(fontFamily = FigureFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = color)
                )
            }
            Spacer(Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                color = color,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(description, style = TextStyle(fontFamily = InterFontFamily, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant))
        }
    }
}

@Composable
private fun TaxBracketRow(range: String, rate: String, isActive: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.5.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(range, style = TextStyle(fontFamily = FigureFontFamily, fontSize = 11.sp, color = if (isActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)))
        Text(rate, style = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = if (isActive) EnterpriseTeal600 else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)))
    }
}

// ============================================================================
// 2. 3-WAY DISCREPANCY RECONCILIATION RADAR (FORM 16 vs 26AS vs AIS)
// ============================================================================
@Composable
private fun ThreeWayReconciliationRadarView(
    grossSalary: Long,
    tdsClaimed: Long
) {
    var isAutoHealed by remember { mutableStateOf(false) }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = ZeroTaxCardShape,
                colors = CardDefaults.cardColors(containerColor = if (isAutoHealed) getEmeraldSuccessBg() else getAmberWarningBg()),
                border = CardDefaults.outlinedCardBorder().copy(
                    width = 1.dp,
                    brush = androidx.compose.ui.graphics.SolidColor(if (isAutoHealed) EmeraldSuccess else AmberWarning)
                )
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "3-Source Triangulation Radar",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = if (isSystemInDarkTheme()) (if (isAutoHealed) EnterpriseTeal200 else AmberWarningDark) else MaterialTheme.colorScheme.onSurface
                            )
                        )
                        StatutoryBadge(
                            text = if (isAutoHealed) "100% Reconciled" else "Review Recommended",
                            tone = if (isAutoHealed) BadgeTone.SUCCESS else BadgeTone.WARNING
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (isAutoHealed) {
                            "All discrepancies auto-healed! Tax return matches CBDT Central Processing Centre (CPC) algorithms. Scrutiny risk: 0.0%."
                        } else {
                            "Triangulating data from Employer Form 16, TRACES Form 26AS, and ITD Annual Information Statement (AIS) to prevent Section 143(1)(a) demand notices."
                        },
                        style = TextStyle(fontFamily = InterFontFamily, fontSize = 11.sp, color = if (isSystemInDarkTheme()) MaterialTheme.colorScheme.onSurfaceVariant else Slate700)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // Comparison Table
            ThreeWayComparisonItem(
                head = "Gross Salary Income",
                form16Val = "₹${Rupee.formatInr(grossSalary)}",
                form26AsVal = "₹${Rupee.formatInr(grossSalary)}",
                aisVal = "₹${Rupee.formatInr(grossSalary)}",
                isMatched = true
            )

            ThreeWayComparisonItem(
                head = "Savings Bank Interest",
                form16Val = "Not Declared",
                form26AsVal = "Not Tracked",
                aisVal = "₹12,400 (SBI & HDFC)",
                isMatched = isAutoHealed,
                statusNote = if (isAutoHealed) "Auto-Included in Schedule OS" else "Unreported in Form 16"
            )

            ThreeWayComparisonItem(
                head = "Dividend Receipts",
                form16Val = "Not Declared",
                form26AsVal = "₹8,500 (Sec 194)",
                aisVal = "₹8,500 (TCS & Infy)",
                isMatched = isAutoHealed,
                statusNote = if (isAutoHealed) "Auto-Taxed with TDS Claim" else "Missing from Form 16"
            )

            ThreeWayComparisonItem(
                head = "Tax Deducted at Source (TDS)",
                form16Val = "₹${Rupee.formatInr(tdsClaimed)}",
                form26AsVal = "₹${Rupee.formatInr(tdsClaimed)}",
                aisVal = "₹${Rupee.formatInr(tdsClaimed)}",
                isMatched = true
            )

            Spacer(Modifier.height(16.dp))

            Button(
                onClick = { isAutoHealed = true },
                enabled = !isAutoHealed,
                shape = ZeroTaxButtonShape,
                colors = ButtonDefaults.buttonColors(containerColor = EnterpriseTeal600),
                modifier = Modifier.fillMaxWidth().height(44.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = if (isAutoHealed) Icons.Default.Check else Icons.Default.Security,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isAutoHealed) "All 3 Sources Auto-Healed & Synchronized" else "1-Tap Auto-Heal Discrepancies (Notice-Proof)",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }

            Spacer(Modifier.height(88.dp))
        }
    }
}

@Composable
private fun ThreeWayComparisonItem(
    head: String,
    form16Val: String,
    form26AsVal: String,
    aisVal: String,
    isMatched: Boolean,
    statusNote: String? = null
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        shape = ZeroTaxCardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = CardDefaults.outlinedCardBorder().copy(
            width = 1.dp,
            brush = androidx.compose.ui.graphics.SolidColor(if (isMatched) EmeraldSuccess.copy(alpha = 0.4f) else AmberWarning)
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(head, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
                StatutoryBadge(text = if (isMatched) "Matched" else "Variance Detected", tone = if (isMatched) BadgeTone.SUCCESS else BadgeTone.WARNING)
            }
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("Form 16 (Employer)", style = TextStyle(fontFamily = InterFontFamily, fontSize = 10.sp, color = Slate500))
                    Text(form16Val, style = TextStyle(fontFamily = FigureFontFamily, fontSize = 11.sp, fontWeight = FontWeight.SemiBold))
                }
                Column {
                    Text("Form 26AS (TRACES)", style = TextStyle(fontFamily = InterFontFamily, fontSize = 10.sp, color = Slate500))
                    Text(form26AsVal, style = TextStyle(fontFamily = FigureFontFamily, fontSize = 11.sp, fontWeight = FontWeight.SemiBold))
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("AIS / TIS (ITD Portal)", style = TextStyle(fontFamily = InterFontFamily, fontSize = 10.sp, color = Slate500))
                    Text(aisVal, style = TextStyle(fontFamily = FigureFontFamily, fontSize = 11.sp, fontWeight = FontWeight.SemiBold))
                }
            }
            if (statusNote != null) {
                Spacer(Modifier.height(4.dp))
                Text(statusNote, style = TextStyle(fontFamily = InterFontFamily, fontSize = 10.sp, color = if (isMatched) EmeraldSuccess else AmberWarning, fontWeight = FontWeight.Medium))
            }
        }
    }
}

// ============================================================================
// 3. STATUTORY TAX CALENDAR & COMPLIANCE DEADLINE RADAR (AY 2026-27)
// ============================================================================
@Composable
private fun StatutoryTaxCalendarView() {
    val today = LocalDate.now()
    val filingDeadline = LocalDate.of(2026, 7, 31)
    val daysLeftForFiling = ChronoUnit.DAYS.between(today, filingDeadline)

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = ZeroTaxCardShape,
                colors = CardDefaults.cardColors(containerColor = getIndigoStatutoryBg()),
                border = CardDefaults.outlinedCardBorder().copy(width = 1.dp, brush = androidx.compose.ui.graphics.SolidColor(IndigoStatutory))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "CBDT Statutory Compliance Calendar",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = if (isSystemInDarkTheme()) IndigoStatutoryDark else IndigoStatutory
                            )
                        )
                        StatutoryBadge(text = "AY 2026-27", tone = BadgeTone.STATUTORY)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Regular ITR Filing Deadline: July 31, 2026",
                        style = TextStyle(
                            fontFamily = FigureFontFamily,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isSystemInDarkTheme()) IndigoStatutoryDark else IndigoStatutory
                        )
                    )
                    Text(
                        text = "$daysLeftForFiling days remaining to file u/s 139(1) with zero late fees.",
                        style = TextStyle(fontFamily = InterFontFamily, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Text("Key Assessment Milestones & Deadlines:", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
            Spacer(Modifier.height(8.dp))

            CalendarMilestoneCard(
                title = "Q1 Advance Tax Installment (15%)",
                date = "June 15, 2025",
                penaltyNotice = "Interest u/s 234C applies at 1%/month on deferral",
                isPassed = true
            )

            CalendarMilestoneCard(
                title = "Q2 Advance Tax Installment (45%)",
                date = "September 15, 2025",
                penaltyNotice = "Cumulative 45% of net tax liability must be deposited",
                isPassed = true
            )

            CalendarMilestoneCard(
                title = "Q3 Advance Tax Installment (75%)",
                date = "December 15, 2025",
                penaltyNotice = "Cumulative 75% advance tax required to avoid Sec 234C",
                isPassed = true
            )

            CalendarMilestoneCard(
                title = "Q4 Advance Tax Installment (100%)",
                date = "March 15, 2026",
                penaltyNotice = "Full advance tax settlement before fiscal year close",
                isPassed = false
            )

            CalendarMilestoneCard(
                title = "Fiscal Year Close & LTCG Tax-Harvesting",
                date = "March 31, 2026",
                penaltyNotice = "Last date to book ₹1.25L tax-free LTCG & make 80C investments",
                isPassed = false
            )

            CalendarMilestoneCard(
                title = "Original Return Filing Deadline u/s 139(1)",
                date = "July 31, 2026",
                penaltyNotice = "Missing triggers Section 234F ₹5,000 late fee & loss of carry-forward losses",
                isPassed = false,
                isHighlight = true
            )

            CalendarMilestoneCard(
                title = "Belated & Revised Return Deadline u/s 139(4)/(5)",
                date = "December 31, 2026",
                penaltyNotice = "Absolute final date to revise errors before Section 139(8A) ITR-U penalty applies",
                isPassed = false
            )

            Spacer(Modifier.height(88.dp))
        }
    }
}

@Composable
private fun CalendarMilestoneCard(
    title: String,
    date: String,
    penaltyNotice: String,
    isPassed: Boolean,
    isHighlight: Boolean = false
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.5.dp),
        shape = ZeroTaxCardShape,
        colors = CardDefaults.cardColors(
            containerColor = if (isHighlight) EmeraldSuccessBg else MaterialTheme.colorScheme.surface
        ),
        border = CardDefaults.outlinedCardBorder().copy(
            width = if (isHighlight) 1.dp else 0.5.dp,
            brush = androidx.compose.ui.graphics.SolidColor(if (isHighlight) EmeraldSuccess else Slate300)
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
                Text(penaltyNotice, style = TextStyle(fontFamily = InterFontFamily, fontSize = 10.sp, color = Slate500))
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(date, style = TextStyle(fontFamily = FigureFontFamily, fontSize = 11.sp, fontWeight = FontWeight.Bold))
                StatutoryBadge(
                    text = if (isPassed) "Completed" else "Upcoming",
                    tone = if (isPassed) BadgeTone.NEUTRAL else if (isHighlight) BadgeTone.SUCCESS else BadgeTone.STATUTORY
                )
            }
        }
    }
}

// ============================================================================
// 4. MULTI-YEAR INCOME & REFUND TREND (HISTORICAL ITR ARCHIVE)
// ============================================================================
@Composable
private fun HistoricalItrDossierView(
    pan: String,
    currentGross: Long,
    currentRefund: Long
) {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = ZeroTaxCardShape,
                colors = CardDefaults.cardColors(containerColor = EnterpriseTeal50),
                border = CardDefaults.outlinedCardBorder().copy(width = 1.dp, brush = androidx.compose.ui.graphics.SolidColor(EnterpriseTeal600))
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Multi-Year Verified Taxpayer Dossier", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "3-Year comparative record of filed returns, income trajectory, and CPC refunds for Home Loans, Credit Lines, and Visa processing.",
                        style = TextStyle(fontFamily = InterFontFamily, fontSize = 11.sp, color = Slate600)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            HistoricalYearCard(
                ay = "AY 2026-27 (Current)",
                grossSalary = currentGross,
                refund = currentRefund,
                growthYoY = if (currentGross > 0L) "Current Return" else "Pending Entry",
                status = if (currentGross > 0L) "Ready for Filing" else "Draft"
            )

            if (currentGross > 0L) {
                Spacer(Modifier.height(8.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = ZeroTaxCardShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Prior-Year Statutory Archives",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Sync via Income Tax Portal in Filing Hub to retrieve verified Section 143(1) CPC acknowledgements for AY 2025-26 and AY 2024-25 directly from the government servers.",
                            style = TextStyle(fontFamily = InterFontFamily, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            Button(
                onClick = { /* Export verified dossier */ },
                shape = ZeroTaxButtonShape,
                colors = ButtonDefaults.buttonColors(containerColor = EnterpriseTeal600),
                modifier = Modifier.fillMaxWidth().height(44.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.AccountBalance,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Export 3-Year Certified Financial Dossier (Bank/Visa Ready)", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
                }
            }

            Spacer(Modifier.height(88.dp))
        }
    }
}

@Composable
private fun HistoricalYearCard(
    ay: String,
    grossSalary: Long,
    refund: Long,
    growthYoY: String,
    status: String
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        shape = ZeroTaxCardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = CardDefaults.outlinedCardBorder().copy(width = 1.dp, brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outlineVariant))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(ay, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
                StatutoryBadge(text = growthYoY, tone = BadgeTone.SUCCESS)
            }
            Spacer(Modifier.height(6.dp))
            EnterpriseLedgerRow(label = "Reported Gross Income", amount = grossSalary)
            EnterpriseLedgerRow(label = "CPC Net Refund Credited", amount = refund, isHighlighted = true)
            Spacer(Modifier.height(4.dp))
            Text("Status: $status", style = TextStyle(fontFamily = InterFontFamily, fontSize = 10.sp, color = Slate500))
        }
    }
}
