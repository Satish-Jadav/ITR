package `in`.zerotax.app.ui.toolkit

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import `in`.zerotax.app.ui.theme.ZeroTaxCardShape
import `in`.zerotax.core.taxengine.lifecycle.IntimationColumnValues
import `in`.zerotax.core.taxengine.lifecycle.PortalRefundStatus
import `in`.zerotax.core.taxengine.lifecycle.RefundStatusGuide
import `in`.zerotax.core.taxengine.lifecycle.Section143_1IntimationDiffAnalyzer

/** Figures from the user's return, used to prefill the "As filed" side of the 143(1) check. */
data class FiledReturnFigures(
    val grossTotalIncome: Long = 0L,
    val deductions: Long = 0L,
    val taxPayable: Long = 0L,
    val tds: Long = 0L,
    val tcs: Long = 0L,
    val challanTax: Long = 0L
)

private enum class IntimationRow(val label: String) {
    GROSS_TOTAL_INCOME("Gross total income"),
    DEDUCTIONS("Chapter VI-A deductions"),
    TAX_PAYABLE("Tax payable before credits"),
    TDS("TDS"),
    TCS("TCS"),
    CHALLAN("Advance and self-assessment tax")
}

/**
 * After filing: compare the 143(1) intimation with the return, and explain the refund status
 * the portal shows. The user types the intimation's "As computed" figures; nothing is fetched.
 */
@Composable
fun AfterFilingView(pan: String, filed: FiledReturnFigures) {
    val asFiled = remember(filed) {
        mutableStateMapOf(
            IntimationRow.GROSS_TOTAL_INCOME to filed.grossTotalIncome.toString(),
            IntimationRow.DEDUCTIONS to filed.deductions.toString(),
            IntimationRow.TAX_PAYABLE to filed.taxPayable.toString(),
            IntimationRow.TDS to filed.tds.toString(),
            IntimationRow.TCS to filed.tcs.toString(),
            IntimationRow.CHALLAN to filed.challanTax.toString()
        )
    }
    val asComputed = remember { mutableStateMapOf<IntimationRow, String>() }
    var ackNo by remember { mutableStateOf("") }
    var status by remember { mutableStateOf<PortalRefundStatus?>(null) }

    fun columns(values: Map<IntimationRow, String>, fallback: Map<IntimationRow, String>? = null): IntimationColumnValues {
        fun v(r: IntimationRow): Long =
            values[r]?.filter { it.isDigit() }?.toLongOrNull()
                ?: fallback?.get(r)?.filter { it.isDigit() }?.toLongOrNull() ?: 0L
        val credits = v(IntimationRow.TDS) + v(IntimationRow.TCS) + v(IntimationRow.CHALLAN)
        return IntimationColumnValues(
            grossTotalIncomeRupees = v(IntimationRow.GROSS_TOTAL_INCOME),
            chapterViaDeductionsRupees = v(IntimationRow.DEDUCTIONS),
            netTaxPayableBeforeCreditsRupees = v(IntimationRow.TAX_PAYABLE),
            tdsClaimedRupees = v(IntimationRow.TDS),
            tcsClaimedRupees = v(IntimationRow.TCS),
            advanceTaxAndSelfAssessmentPaidRupees = v(IntimationRow.CHALLAN),
            totalTaxCreditsAllowedRupees = credits,
            netPayableOrRefundableRupees = v(IntimationRow.TAX_PAYABLE) - credits
        )
    }

    // A blank "As computed" box means the intimation shows the same figure as the return.
    val report = if (asComputed.values.any { it.isNotBlank() }) {
        Section143_1IntimationDiffAnalyzer.analyzeIntimation(
            pan = pan,
            assessmentYear = "2026-27",
            acknowledgmentNumber = ackNo,
            columnAAsFiled = columns(asFiled),
            columnBAsComputed = columns(asComputed.filterValues { it.isNotBlank() }, asFiled)
        )
    } else null

    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Text("Check your 143(1) intimation", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            Spacer(Modifier.height(4.dp))
            Text(
                "After CPC processes your return it emails an intimation under section 143(1), with your figures and its own side by side. " +
                    "Type the \"As computed under section 143(1)\" figures that differ; leave the rest blank.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        item {
            OutlinedTextField(
                value = ackNo,
                onValueChange = { ackNo = it.filter(Char::isDigit).take(15) },
                label = { Text("Acknowledgement number (optional)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )
        }
        IntimationRow.values().forEach { row ->
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = asFiled[row].orEmpty(),
                        onValueChange = { asFiled[row] = it.filter(Char::isDigit) },
                        label = { Text("${row.label}: as filed") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = asComputed[row].orEmpty(),
                        onValueChange = { asComputed[row] = it.filter(Char::isDigit) },
                        label = { Text("As computed") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        if (report != null) {
            item {
                Card(
                    shape = ZeroTaxCardShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(report.headlineMessage, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                        report.diffItems.forEach { d ->
                            Text("• ${d.fieldName}: ${d.plainLanguageExplanation}", style = MaterialTheme.typography.bodySmall)
                        }
                        Text(report.actionSummaryMarkdown, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        item {
            HorizontalDivider()
            Spacer(Modifier.height(8.dp))
            Text("What your refund status means", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            Spacer(Modifier.height(4.dp))
            Text(
                "On the e-Filing portal, open e-File > Income Tax Returns > View Filed Returns, then pick the status it shows.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        PortalRefundStatus.values().forEach { s ->
            item {
                FilterChip(
                    selected = status == s,
                    onClick = { status = s },
                    label = { Text(s.portalLabel) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        status?.let { s ->
            item {
                val advice = RefundStatusGuide.advise(s)
                Card(
                    shape = ZeroTaxCardShape,
                    colors = CardDefaults.cardColors(
                        containerColor = if (advice.urgent) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(advice.meaning, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold))
                        Text(advice.nextStep, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(88.dp)) }
    }
}
