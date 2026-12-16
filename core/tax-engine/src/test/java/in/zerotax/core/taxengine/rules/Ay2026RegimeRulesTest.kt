package `in`.zerotax.core.taxengine.rules

import `in`.zerotax.core.model.AssessmentYearProfile
import `in`.zerotax.core.taxengine.calculator.DeterministicIndianTaxEngine
import `in`.zerotax.core.taxengine.calculator.TaxpayerFinancialInput
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Rules for AY 2026-27 (FY 2025-26) that apply in both regimes. */
class Ay2026RegimeRulesTest {
    private val ay = AssessmentYearProfile.AY_2026_27

    @Test
    fun `old regime taxes 111A short-term gains at 20 percent`() {
        // Salary 10.5L - 50k standard = 10L normal income, so the exemption is used up.
        val r = DeterministicIndianTaxEngine.computeOldRegime(
            TaxpayerFinancialInput(grossSalary = 10_50_000L, netTaxableStcg111ARupees = 1_00_000L, assessmentYearProfile = ay)
        )
        assertEquals(20_000L, r.specialRateTax111AAnd112A)
    }

    @Test
    fun `old regime taxes 112A at 12_5 percent above 1_25 lakh`() {
        val r = DeterministicIndianTaxEngine.computeOldRegime(
            TaxpayerFinancialInput(grossSalary = 10_50_000L, netTaxableLtcg112ARupees = 3_25_000L, assessmentYearProfile = ay)
        )
        assertEquals(25_000L, r.specialRateTax111AAnd112A) // 2L x 12.5%
    }

    @Test
    fun `new regime 87A test uses total income including capital gains`() {
        // Normal income 11L (11.75L salary - 75k) + 2L STCG = 13L total income: no rebate.
        val r = DeterministicIndianTaxEngine.computeNewRegime(
            TaxpayerFinancialInput(grossSalary = 11_75_000L, netTaxableStcg111ARupees = 2_00_000L, assessmentYearProfile = ay)
        )
        assertEquals(0L, r.rebate87A)
        // Normal slab tax on 11L is 50,000; the 1L excess over 12L caps nothing here.
        assertEquals(50_000L, r.baseSlabTaxOnNormalIncome)
        assertEquals(40_000L, r.specialRateTax111AAnd112A)
        assertTrue(r.totalTaxLiabilityRounded288B > 0L)
    }

    @Test
    fun `new regime salary only up to 12 lakh still pays nothing`() {
        val r = DeterministicIndianTaxEngine.computeNewRegime(
            TaxpayerFinancialInput(grossSalary = 12_75_000L, assessmentYearProfile = ay)
        )
        assertEquals(0L, r.totalTaxLiabilityRounded288B)
    }

    @Test
    fun `new regime marginal relief just above 12 lakh`() {
        // Normal income 12,10,000: slab tax 61,500, relief caps tax at the 10,000 excess.
        val r = DeterministicIndianTaxEngine.computeNewRegime(
            TaxpayerFinancialInput(grossSalary = 12_85_000L, assessmentYearProfile = ay)
        )
        assertEquals(61_500L, r.baseSlabTaxOnNormalIncome)
        assertEquals(51_500L, r.marginalRelief87A)
        assertEquals(10_400L, r.totalTaxLiabilityRounded288B) // 10,000 + 4% cess
    }

    @Test
    fun `education loan interest 80E has no cap in the old regime and is ignored in the new one`() {
        val input = TaxpayerFinancialInput(
            grossSalary = 10_50_000L,
            section80EEducationLoanInterest = 1_00_000L,
            assessmentYearProfile = ay
        )
        val old = DeterministicIndianTaxEngine.computeOldRegime(input)
        assertEquals(1_00_000L, old.totalChapterVIADeductions)
        assertEquals(9_00_000L, old.netTaxableNormalIncomeRounded288A)

        val new = DeterministicIndianTaxEngine.computeNewRegime(input)
        assertEquals(0L, new.totalChapterVIADeductions)
        assertEquals(9_75_000L, new.netTaxableNormalIncomeRounded288A)
    }

    @Test
    fun `negative 80E input is treated as zero`() {
        val old = DeterministicIndianTaxEngine.computeOldRegime(
            TaxpayerFinancialInput(grossSalary = 10_50_000L, section80EEducationLoanInterest = -5_000L, assessmentYearProfile = ay)
        )
        assertEquals(10_00_000L, old.netTaxableNormalIncomeRounded288A)
    }
}
