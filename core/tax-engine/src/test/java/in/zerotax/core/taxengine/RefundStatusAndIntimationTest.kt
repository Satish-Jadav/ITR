package `in`.zerotax.core.taxengine

import `in`.zerotax.core.taxengine.lifecycle.IntimationColumnValues
import `in`.zerotax.core.taxengine.lifecycle.IntimationDiscrepancyVerdict
import `in`.zerotax.core.taxengine.lifecycle.PortalRefundStatus
import `in`.zerotax.core.taxengine.lifecycle.RefundStatusGuide
import `in`.zerotax.core.taxengine.lifecycle.Section143_1IntimationDiffAnalyzer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RefundStatusAndIntimationTest {

    private val filed = IntimationColumnValues(
        grossTotalIncomeRupees = 14_00_000L,
        tdsClaimedRupees = 1_20_000L,
        netTaxPayableBeforeCreditsRupees = 1_00_000L,
        netPayableOrRefundableRupees = -20_000L
    )

    private fun analyze(computed: IntimationColumnValues) =
        Section143_1IntimationDiffAnalyzer.analyzeIntimation("ABCDE1234F", "2026-27", "123456789012345", filed, computed)

    @Test
    fun `matching intimation confirms the refund`() {
        val r = analyze(filed)
        assertEquals(IntimationDiscrepancyVerdict.REFUND_DETERMINED_WITH_244A_INTEREST, r.verdict)
        assertTrue(r.diffItems.isEmpty())
        assertFalse(r.actionSummaryMarkdown.contains("credited/dispatched"))
    }

    @Test
    fun `dropped tds points to a 154 rectification`() {
        val r = analyze(filed.copy(tdsClaimedRupees = 1_00_000L, netPayableOrRefundableRupees = 0L))
        assertEquals(IntimationDiscrepancyVerdict.TAX_CREDIT_MISMATCH_SECTION_154, r.verdict)
        assertTrue(r.actionSummaryMarkdown.contains("Tax Credit Mismatch Correction"))
    }

    @Test
    fun `added income points to a revised return with the new last date`() {
        val r = analyze(filed.copy(grossTotalIncomeRupees = 14_50_000L, netPayableOrRefundableRupees = -5_000L))
        assertEquals(IntimationDiscrepancyVerdict.INCOME_OMISSION_SECTION_139_5, r.verdict)
        assertTrue(r.actionSummaryMarkdown.contains("31 March 2027"))
        assertFalse(r.actionSummaryMarkdown.contains("December 31 statutory cut-off"))
    }

    @Test
    fun `every portal status has advice`() {
        PortalRefundStatus.values().forEach {
            val a = RefundStatusGuide.advise(it)
            assertTrue(a.meaning.isNotBlank() && a.nextStep.isNotBlank())
        }
        assertTrue(RefundStatusGuide.advise(PortalRefundStatus.REFUND_FAILED).urgent)
        assertTrue(RefundStatusGuide.advise(PortalRefundStatus.REFUND_FAILED).nextStep.contains("Refund Reissue"))
    }
}
