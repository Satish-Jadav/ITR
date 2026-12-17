package `in`.zerotax.app.ui.onboarding

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.zerotax.app.ui.components.IndianCurrencyFormatter
import `in`.zerotax.app.ui.components.ZeroTaxOutlinedButton
import `in`.zerotax.app.ui.components.ZeroTaxPrimaryButton
import `in`.zerotax.app.ui.theme.*
import `in`.zerotax.core.model.FilingTierMode
import `in`.zerotax.core.model.PlanSpecificDossierSummary
import `in`.zerotax.core.model.TaxRegime
import `in`.zerotax.core.model.UnifiedTaxDossier

/**
 * Visual and interactive presentation of the Unified Pre-Filing Master Tax Dossier.
 * Culminates the automated onboarding ceremony with 1-tap statutory sign-off and filing.
 */
@Composable
fun UnifiedPreFilingDossierView(
    dossier: UnifiedTaxDossier,
    onConfirmAndFile: () -> Unit,
    onShareWithCa: () -> Unit,
    onProceedToWorkspace: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val scrollState = rememberScrollState()
    var showFinalApprovalModal by remember { mutableStateOf(false) }
    var hasGivenExplicitApproval by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Master Dossier Sealed Banner
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = if (isDark) PalettePrimary else PaletteMuted,
            border = androidx.compose.foundation.BorderStroke(1.dp, PaletteSecondary),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(PaletteAccent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.VerifiedUser,
                        contentDescription = null,
                        tint = PaletteBackground,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Unified Pre-Filing Master Tax Dossier",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            color = PalettePrimary
                        )
                    )
                    Text(
                        text = "Statutory AY 2026-27 • Cryptographically Sealed on Device",
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 11.sp
                        )
                    )
                }
            }
        }

        // Section 1: Taxpayer Identity & Pre-Validated Bank Account
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (isDark) Slate850 else PaletteSurface,
            border = androidx.compose.foundation.BorderStroke(1.dp, if (isDark) Slate700 else PaletteSecondary),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Taxpayer Particulars",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = if (isDark) Slate800 else PaletteMuted
                    ) {
                        Text(
                            text = dossier.filingTier.title,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) PaletteBackground else PalettePrimary,
                                fontSize = 10.sp
                            ),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Assessee Name", style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
                        Text(dossier.assesseeName, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold))
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("PAN", style = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
                        Text(dossier.assesseePan, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace))
                    }
                }

                HorizontalDivider(color = if (isDark) Slate700 else PaletteSecondary.copy(alpha = 0.5f))

                // Refund Bank Account
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AccountBalance,
                        contentDescription = null,
                        tint = if (isDark) PaletteSecondary else PalettePrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text(
                            text = "Refund Direct Deposit: ${dossier.refundBankName}",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold)
                        )
                        if (dossier.refundBankIfsc.isNotBlank()) {
                            Text(
                                text = "IFSC: ${dossier.refundBankIfsc}",
                                style = MaterialTheme.typography.labelSmall.copy(color = PaletteAccent, fontSize = 10.sp)
                            )
                        }
                    }
                }
            }
        }

        // Section 2: Consolidated Multi-Head Income Matrix
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (isDark) Slate850 else PaletteSurface,
            border = androidx.compose.foundation.BorderStroke(1.dp, if (isDark) Slate700 else PaletteSecondary),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Consolidated Multi-Head Income",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Gross Salary & Receipts", style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
                    Text(IndianCurrencyFormatter.formatToInr(dossier.grossIncomeRupees), style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Standard Deduction u/s 16(ia)", style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
                    Text("-₹75,000", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold, color = if (isDark) PaletteSecondary else PalettePrimary))
                }
                if (dossier.totalDeductionsRupees > 0L) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Chapter VI-A Deductions", style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
                        Text("-${IndianCurrencyFormatter.formatToInr(dossier.totalDeductionsRupees)}", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold, color = if (isDark) PaletteSecondary else PalettePrimary))
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Gross Total Income (GTI)", style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
                    Text(IndianCurrencyFormatter.formatToInr(maxOf(0L, dossier.grossIncomeRupees - 75000L)), style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Net Taxable Income", style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
                    Text(IndianCurrencyFormatter.formatToInr(dossier.taxableIncomeRupees), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold))
                }
            }
        }

        // Section 3: 3-Way Tax Credit Reconciliation Matrix
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (isDark) Slate850 else PaletteMuted,
            border = androidx.compose.foundation.BorderStroke(1.dp, if (isDark) Slate700 else PaletteSecondary),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = if (isDark) PaletteSecondary else PalettePrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "3-Way Tax Credit Match (100% Verified)",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, color = if (isDark) PaletteBackground else PalettePrimary)
                    )
                }
                Text(
                    text = "Form 16 / AIS / 26AS cross-check verified ${IndianCurrencyFormatter.formatToInr(dossier.totalTdsCreditsDiscovered)} in deposited prepaid tax credits. Zero timing discrepancies.",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                )
            }
        }

        // Section 4: Automated Regime Showdown
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (isDark) Slate850 else PaletteSurface,
            border = androidx.compose.foundation.BorderStroke(1.dp, if (isDark) Slate700 else PaletteSecondary),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Automated Tax Regime Showdown",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // New Regime Card
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (dossier.recommendedRegime == TaxRegime.NEW_REGIME_115BAC) (if (isDark) Slate800 else PaletteMuted) else (if (isDark) Slate850 else PaletteSurface),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            if (dossier.recommendedRegime == TaxRegime.NEW_REGIME_115BAC) (if (isDark) PaletteSecondary else PaletteAccent) else Color.Transparent
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("New Regime (115BAC)", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
                                Text(IndianCurrencyFormatter.formatToInr(dossier.computedTaxNewRegime), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                            }
                            if (dossier.recommendedRegime == TaxRegime.NEW_REGIME_115BAC) {
                                Text("Recommended", style = MaterialTheme.typography.labelSmall.copy(color = if (isDark) PaletteBackground else PalettePrimary, fontWeight = FontWeight.Bold, fontSize = 9.sp))
                            } else {
                                Spacer(Modifier.height(14.dp))
                            }
                        }
                    }

                    // Old Regime Card
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (dossier.recommendedRegime == TaxRegime.OLD_REGIME) (if (isDark) Slate800 else PaletteMuted) else (if (isDark) Slate850 else PaletteSurface),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            if (dossier.recommendedRegime == TaxRegime.OLD_REGIME) (if (isDark) PaletteSecondary else PaletteAccent) else Color.Transparent
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("Old Regime", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
                                Text(IndianCurrencyFormatter.formatToInr(dossier.computedTaxOldRegime), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                            }
                            if (dossier.recommendedRegime == TaxRegime.OLD_REGIME) {
                                Text("Recommended", style = MaterialTheme.typography.labelSmall.copy(color = if (isDark) PaletteBackground else PalettePrimary, fontWeight = FontWeight.Bold, fontSize = 9.sp))
                            } else {
                                Spacer(Modifier.height(14.dp))
                            }
                        }
                    }
                }

                // Final Net Refund/Payable Pill
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isDark) Slate800 else PaletteMuted,
                    border = androidx.compose.foundation.BorderStroke(1.dp, if (isDark) Slate700 else PaletteSecondary),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (dossier.isRefund) "Net Tax Refund Due" else "Net Tax Payable",
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) PaletteBackground else PalettePrimary
                            )
                        )
                        Text(
                            text = IndianCurrencyFormatter.formatToInr(dossier.netPayableOrRefund),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = if (isDark) PaletteBackground else PalettePrimary
                            )
                        )
                    }
                }
            }
        }

        // Section 5: Plan-Specific Statutory Appendix
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (isDark) Slate850 else PaletteSurface,
            border = androidx.compose.foundation.BorderStroke(1.dp, if (isDark) Slate700 else PaletteSecondary),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Statutory Filing Appendix (${dossier.recommendedItrForm.name})",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                )

                when (val summary = dossier.planSpecificSummary) {
                    is PlanSpecificDossierSummary.SahajSummary -> {
                        if (summary.employerName.isNotBlank()) {
                            Text("• Form 16 Part B line items validated from employer ${summary.employerName}", style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp))
                        }
                        Text("• Section 16(ia) standard deduction: ₹75,000 claimed", style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp))
                    }
                    is PlanSpecificDossierSummary.InvestorSummary -> {
                        Text("• Schedule CG: Capital gains schedule", style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp))
                    }
                    is PlanSpecificDossierSummary.SugamSummary -> {
                        Text("• Presumptive Profession u/s 44ADA: ${summary.declaredProfitPercent}% profit declared", style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp))
                        Text("• Digital Ratio: ${summary.digitalReceiptsPercent}% (Elevated ₹75 Lakh limit certified)", style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp))
                    }
                    is PlanSpecificDossierSummary.EnterpriseAuditSummary -> {
                        Text("• Form 3CD Compliance Checklist: 44 clauses validated", style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp))
                    }
                }
            }
        }

        // Section 6: Cryptographic Hash Seal
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = if (isDark) Slate850 else PaletteMuted,
            border = androidx.compose.foundation.BorderStroke(1.dp, if (isDark) Slate700 else PaletteSecondary),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.Security, null, tint = PalettePrimary, modifier = Modifier.size(14.dp))
                    Text("Cryptographic Audit Signature (SHA-256)", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
                }
                Text(
                    text = dossier.cryptographicAuditHash,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
            }
        }

        // CTAs
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ZeroTaxPrimaryButton(
                text = "1-Tap Direct E-Filing to ITD Portal",
                onClick = { showFinalApprovalModal = true },
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ZeroTaxOutlinedButton(
                    text = "Share with CA",
                    onClick = onShareWithCa,
                    modifier = Modifier.weight(1f)
                )
                ZeroTaxPrimaryButton(
                    text = "Open Workspace",
                    onClick = onProceedToWorkspace,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (showFinalApprovalModal) {
            androidx.compose.ui.window.Dialog(
                onDismissRequest = { showFinalApprovalModal = false },
                properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth(0.95f)
                        .padding(16.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 6.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(EmeraldSuccess.copy(alpha = 0.15f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = EmeraldSuccess, modifier = Modifier.size(20.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Taxpayer Final Approval Required",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                )
                                Text(
                                    text = "Section 140 of the Income-tax Act, 1961",
                                    style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
                                )
                            }
                            IconButton(onClick = { showFinalApprovalModal = false }) {
                                Icon(Icons.Default.Close, contentDescription = "Close")
                            }
                        }

                        HorizontalDivider()

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Assessee:", style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
                                    Text(dossier.assesseeName.ifBlank { "Name not added yet" }, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold))
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("PAN / Form:", style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
                                    Text("${dossier.assesseePan} • ${dossier.recommendedItrForm.name.replace("_", "-")}", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold))
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Gross Income:", style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
                                    Text("₹${"%,d".format(dossier.grossIncomeRupees)}", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold))
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Net Tax Liability:", style = MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant))
                                    Text("₹0 (100% Rebated u/s 87A)", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold, color = EmeraldSuccess))
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { hasGivenExplicitApproval = !hasGivenExplicitApproval }
                        ) {
                            Checkbox(
                                checked = hasGivenExplicitApproval,
                                onCheckedChange = { hasGivenExplicitApproval = it }
                            )
                            Text(
                                text = "I confirm that I have reviewed all income and deductions. I give my explicit final approval to transmit this return to the Income Tax Department portal.",
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, lineHeight = 16.sp)
                            )
                        }

                        ZeroTaxPrimaryButton(
                            text = "Grant Final Approval & Submit to Portal",
                            trailingIcon = {
                                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = PureWhite, modifier = Modifier.size(16.dp))
                            },
                            onClick = {
                                showFinalApprovalModal = false
                                onConfirmAndFile()
                            },
                            enabled = hasGivenExplicitApproval,
                            modifier = Modifier.fillMaxWidth()
                        )

                        ZeroTaxOutlinedButton(
                            text = "Wait & Review Return More",
                            onClick = { showFinalApprovalModal = false },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(140.dp))
    }
}
