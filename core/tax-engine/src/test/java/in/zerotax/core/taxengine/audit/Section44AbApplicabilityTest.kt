package `in`.zerotax.core.taxengine.audit

import `in`.zerotax.core.taxengine.advanced.SmallBusinessAuditAndPresumptiveEngine as Engine
import `in`.zerotax.core.taxengine.advanced.SmallBusinessAuditAndPresumptiveEngine.AuditVerdict
import `in`.zerotax.core.taxengine.advanced.SmallBusinessAuditAndPresumptiveEngine.BusinessType
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Section 44AB tax audit applicability for AY 2026-27, with test fixtures only.
 * The app only decides whether an audit applies and prepares data for the CA;
 * the CA signs and files Form 3CA/3CB/3CD.
 */
class Section44AbApplicabilityTest {

    private val digital44ad = Engine.BusinessFinancialsInput(
        businessType = BusinessType.ELIGIBLE_BUSINESS_44AD,
        totalTurnoverRupees = 1_80_00_000L,
        digitalTurnoverRupees = 1_80_00_000L,
        cashTurnoverRupees = 0L,
        declaredNetProfitRupees = 6_00_000L
    )

    @Test
    fun lowProfit44ad_aboveNewRegimeExemption_needsAudit44abE() {
        val r = Engine.evaluateBusinessAudit(digital44ad)
        assertEquals(AuditVerdict.MANDATORY_TAX_AUDIT_44AB, r.verdict)
        assertTrue(r.isTaxAuditMandatory)
    }

    @Test
    fun lowProfit44ad_withinFourLakhNewRegimeExemption_noAudit() {
        // ₹3.5 lakh is above the old ₹3 lakh figure but within the AY 2026-27 ₹4 lakh limit.
        val r = Engine.evaluateBusinessAudit(digital44ad.copy(declaredNetProfitRupees = 3_50_000L))
        assertFalse(r.isTaxAuditMandatory)
        assertEquals(AuditVerdict.EXEMPT_BELOW_TURNOVER_THRESHOLD, r.verdict)
    }

    @Test
    fun lowProfit44ad_otherIncomePushesTotalIncomeOverExemption_needsAudit() {
        val r = Engine.evaluateBusinessAudit(
            digital44ad.copy(declaredNetProfitRupees = 3_50_000L, otherIncomeRupees = 1_00_000L)
        )
        assertTrue(r.isTaxAuditMandatory)
    }

    @Test
    fun lowProfit44ad_oldRegimeExemptionOfTwoPointFiveLakh_needsAudit() {
        val r = Engine.evaluateBusinessAudit(
            digital44ad.copy(declaredNetProfitRupees = 3_50_000L, maxAmountNotChargeableRupees = 2_50_000L)
        )
        assertTrue(r.isTaxAuditMandatory)
    }

    @Test
    fun presumptiveTest_usesDeclaredProfit_notForm3cdAddBacks() {
        // 6% of ₹1.8 crore is ₹10.8 lakh. Declared ₹9 lakh is short even though
        // a ₹3 lakh 40A(3) add-back would lift "adjusted" profit to ₹12 lakh.
        val r = Engine.evaluateBusinessAudit(
            digital44ad.copy(declaredNetProfitRupees = 9_00_000L, cashExpensesOver10k40A3 = 3_00_000L)
        )
        assertEquals(AuditVerdict.MANDATORY_TAX_AUDIT_44AB, r.verdict)
    }

    @Test
    fun presumptive44ad_atDeemedRate_noAudit_itr4() {
        val r = Engine.evaluateBusinessAudit(digital44ad.copy(declaredNetProfitRupees = 10_80_000L))
        assertEquals(AuditVerdict.EXEMPT_PRESUMPTIVE_44AD, r.verdict)
        assertEquals("ITR-4 (Sugam)", r.applicableItrForm)
    }

    @Test
    fun insideLockIn_cannotBeShownAsPresumptive44ad() {
        val r = Engine.evaluateBusinessAudit(
            digital44ad.copy(
                totalTurnoverRupees = 50_00_000L, digitalTurnoverRupees = 50_00_000L,
                declaredNetProfitRupees = 3_50_000L, optedOut44ADInPast5Years = true
            )
        )
        assertTrue(r.verdict != AuditVerdict.EXEMPT_PRESUMPTIVE_44AD)
        assertFalse(r.isTaxAuditMandatory) // income within ₹4 lakh, turnover under ₹10 crore
    }

    @Test
    fun insideLockIn_incomeAboveExemption_needsAudit() {
        val r = Engine.evaluateBusinessAudit(digital44ad.copy(optedOut44ADInPast5Years = true, declaredNetProfitRupees = 20_00_000L))
        assertTrue(r.isTaxAuditMandatory)
    }

    @Test
    fun profession44ada_digitalUnder75Lakh_halfProfit_noAudit() {
        val r = Engine.evaluateBusinessAudit(
            Engine.BusinessFinancialsInput(
                businessType = BusinessType.SPECIFIED_PROFESSION_44ADA,
                totalTurnoverRupees = 60_00_000L, digitalTurnoverRupees = 60_00_000L,
                cashTurnoverRupees = 0L, declaredNetProfitRupees = 35_00_000L
            )
        )
        assertEquals(AuditVerdict.EXEMPT_PRESUMPTIVE_44ADA, r.verdict)
    }

    @Test
    fun profession_over75Lakh_needsAudit44abB() {
        val r = Engine.evaluateBusinessAudit(
            Engine.BusinessFinancialsInput(
                businessType = BusinessType.SPECIFIED_PROFESSION_44ADA,
                totalTurnoverRupees = 80_00_000L, digitalTurnoverRupees = 80_00_000L,
                cashTurnoverRupees = 0L, declaredNetProfitRupees = 50_00_000L
            )
        )
        assertTrue(r.isTaxAuditMandatory)
        assertEquals("ITR-3 + Form 3CB-3CD", r.applicableItrForm)
    }

    @Test
    fun regularBusiness_cashOverFivePercent_oneCroreLimitApplies() {
        val r = Engine.evaluateBusinessAudit(
            Engine.BusinessFinancialsInput(
                businessType = BusinessType.OTHER_REGULAR_BUSINESS,
                totalTurnoverRupees = 5_00_00_000L, digitalTurnoverRupees = 4_50_00_000L,
                cashTurnoverRupees = 50_00_000L, totalPaymentsRupees = 4_00_00_000L,
                cashPaymentsRupees = 0L, declaredNetProfitRupees = 40_00_000L
            )
        )
        assertTrue(r.isTaxAuditMandatory)
        assertEquals(1_50_000L, r.potentialSection271BPenalty) // 0.5% of ₹5 crore, capped at ₹1.5 lakh
    }

    @Test
    fun regularBusiness_bothCashTestsWithinFivePercent_tenCroreLimitApplies() {
        val r = Engine.evaluateBusinessAudit(
            Engine.BusinessFinancialsInput(
                businessType = BusinessType.OTHER_REGULAR_BUSINESS,
                totalTurnoverRupees = 9_00_00_000L, digitalTurnoverRupees = 8_70_00_000L,
                cashTurnoverRupees = 30_00_000L, totalPaymentsRupees = 8_00_00_000L,
                cashPaymentsRupees = 20_00_000L, declaredNetProfitRupees = 60_00_000L
            )
        )
        assertFalse(r.isTaxAuditMandatory)
    }

    @Test
    fun regularBusiness_cashPaymentsOverFivePercent_losesTenCroreLimit() {
        val r = Engine.evaluateBusinessAudit(
            Engine.BusinessFinancialsInput(
                businessType = BusinessType.OTHER_REGULAR_BUSINESS,
                totalTurnoverRupees = 9_00_00_000L, digitalTurnoverRupees = 9_00_00_000L,
                cashTurnoverRupees = 0L, totalPaymentsRupees = 8_00_00_000L,
                cashPaymentsRupees = 60_00_000L, declaredNetProfitRupees = 60_00_000L
            )
        )
        assertTrue(r.isTaxAuditMandatory)
    }
}
