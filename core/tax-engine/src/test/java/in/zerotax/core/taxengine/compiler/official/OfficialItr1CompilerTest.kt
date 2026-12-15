package `in`.zerotax.core.taxengine.compiler.official

import org.json.JSONObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Every return here is a made-up test fixture (fake PAN, TAN, bank and software ID). Each ready
 * file is checked against the official ITR-1 schema for AY 2026-27.
 */
class OfficialItr1CompilerTest {
    private val software = SoftwareIdentity("SW99999999", "0.9.0", "Pune", "2026-12-15")
    private val address = OfficialAddress(
        flatOrDoorNo = "Flat 4", localityOrArea = "Kothrud", cityOrTownOrDistrict = "Pune",
        stateCode = "19", pinCode = 411038, mobileNo = 9876543210L, email = "test.user@example.com"
    )
    private val bank = RefundBankAccount("SBIN0000001", "Test Bank", "12345678901", useForRefund = true)
    private val verification = VerificationInput("TEST USER", "TEST FATHER", "Pune", "ABCDE1234F")

    private fun base(oldRegime: Boolean, dob: String = "1990-05-10") = OfficialItr1Input(
        software = software, pan = "ABCDE1234F", firstName = "Test", surnameOrOrgName = "User",
        dateOfBirth = dob, address = address, employerCategory = EmployerCategory.OTHERS,
        optOutOfNewRegime = oldRegime, bankAccounts = listOf(bank), verification = verification
    )

    private fun assertSchemaValid(result: OfficialReturnResult) {
        assertTrue(result.isReady, "Not ready: missing=${result.missing} notEligible=${result.notEligible}")
        val errors = OfficialSchemaValidator.errors(OfficialItr1Compiler.SCHEMA_FILE, result.json!!)
        assertTrue(errors.isEmpty(), "Schema errors:\n" + errors.joinToString("\n"))
    }

    @Test
    fun `new regime salaried return is schema valid and pays nothing up to 12 lakh`() {
        val input = base(oldRegime = false).copy(
            salaries = listOf(SalaryFromEmployer(salary17_1 = 12_75_000L, basicPlusDa = 6_00_000L)),
            otherSources = listOf(OtherSourceItem("SAV", 0L)),
            tdsOnSalary = listOf(TdsOnSalaryEntry("DELA12345B", "Test Employer Pvt Ltd", 12_75_000L, 15_000L))
        )
        val r = OfficialItr1Compiler.compile(input)
        assertSchemaValid(r)
        val f = r.figures!!
        assertEquals(12_00_000L, f.totalIncome)
        assertEquals(0L, f.netTaxLiability)
        assertEquals(15_000L, f.refundDue)
        val itr1 = JSONObject(r.json).getJSONObject("ITR").getJSONObject("ITR1")
        assertEquals("N", itr1.getJSONObject("FilingStatus").getString("OptOutNewTaxRegime"))
        assertEquals(75_000L, itr1.getJSONObject("ITR1_IncomeDeductions").getLong("DeductionUs16ia"))
    }

    @Test
    fun `new regime drops HRA and 80C and keeps employer NPS within 14 percent`() {
        val input = base(oldRegime = false).copy(
            salaries = listOf(SalaryFromEmployer(salary17_1 = 18_00_000L, basicPlusDa = 9_00_000L)),
            exemptAllowances = listOf(ExemptAllowance("10(13A)", 1_20_000L)),
            deductions = ChapterViaClaims(
                section80CItems = listOf(Section80CItem("PPF-001", 1_50_000L)),
                section80CCD2EmployerNps = 1_50_000L
            )
        )
        val r = OfficialItr1Compiler.compile(input)
        assertSchemaValid(r)
        val f = r.figures!!
        assertEquals(1_26_000L, f.chapterViaDeductions) // 14% of 9 lakh
        assertEquals(15_99_000L, f.totalIncome) // 18L - 75k - 1.26L
        assertTrue(r.warnings.any { it.contains("10(13A)") })
    }

    @Test
    fun `old regime applies 80C 80D 80TTA and home loan limits`() {
        val input = base(oldRegime = true).copy(
            salaries = listOf(SalaryFromEmployer(salary17_1 = 14_00_000L, basicPlusDa = 7_00_000L)),
            exemptAllowances = listOf(ExemptAllowance("10(13A)", 1_00_000L)),
            professionalTax = 2_500L,
            houseProperty = HousePropertyInput(
                type = HousePropertyType.SELF_OCCUPIED, addressLine = "Flat 4 Kothrud", city = "Pune",
                stateCode = "19", pinCode = 411038, homeLoanInterest = 2_60_000L, lenderName = "Test Bank",
                loanAccountNo = "HL0001", loanSanctionDate = "2020-04-01", loanAmount = 40_00_000L, loanOutstanding = 30_00_000L
            ),
            otherSources = listOf(OtherSourceItem("SAV", 14_000L), OtherSourceItem("IFD", 20_000L)),
            deductions = ChapterViaClaims(
                section80CItems = listOf(Section80CItem("PPF-001", 1_00_000L), Section80CItem("LIC-778899", 80_000L)),
                section80CCD1BAdditionalNps = 60_000L,
                healthInsuranceSelf = listOf(HealthPolicy("Test Insurer", "HI-1", 22_000L)),
                preventiveCheckupSelf = 5_000L,
                healthInsuranceParents = listOf(HealthPolicy("Test Insurer", "HI-2", 45_000L)),
                parentsAreSeniorCitizens = true
            ),
            tdsOnSalary = listOf(TdsOnSalaryEntry("DELA12345B", "Test Employer Pvt Ltd", 12_47_500L, 90_000L))
        )
        val r = OfficialItr1Compiler.compile(input)
        assertSchemaValid(r)
        val f = r.figures!!
        assertEquals(12_47_500L, f.incomeFromSalary) // 14L - 1L HRA - 50k - 2.5k
        assertEquals(-2_00_000L, f.incomeFromHouseProperty)
        assertEquals(34_000L, f.incomeFromOtherSources)
        // 80C 1.5L + 80CCD(1B) 50k + 80D (25k + 45k) + 80TTA 10k
        assertEquals(2_80_000L, f.chapterViaDeductions)
        assertEquals(8_01_500L, f.totalIncome)
        assertEquals(72_800L, f.taxOnTotalIncome) // 12.5k + 3,01,500 x 20%
        assertEquals(75_712L, f.netTaxLiability) // plus 4% cess
    }

    @Test
    fun `senior citizen gets 80TTB on deposits instead of 80TTA`() {
        val input = base(oldRegime = true, dob = "1960-03-01").copy(
            salaries = listOf(SalaryFromEmployer(salary17_1 = 6_00_000L)),
            employerCategory = EmployerCategory.PENSIONER_OTHERS,
            otherSources = listOf(OtherSourceItem("SAV", 8_000L), OtherSourceItem("IFD", 60_000L))
        )
        val r = OfficialItr1Compiler.compile(input)
        assertSchemaValid(r)
        val via = JSONObject(r.json).getJSONObject("ITR").getJSONObject("ITR1")
            .getJSONObject("ITR1_IncomeDeductions").getJSONObject("DeductUndChapVIA")
        assertEquals(50_000L, via.getLong("Section80TTB"))
        assertEquals(0L, via.getLong("Section80TTA"))
    }

    @Test
    fun `belated return adds the 234F fee`() {
        val input = base(oldRegime = false).copy(
            returnFiledSection = ReturnFiledSection.BELATED_139_4,
            salaries = listOf(SalaryFromEmployer(salary17_1 = 9_00_000L))
        )
        val r = OfficialItr1Compiler.compile(input)
        assertSchemaValid(r)
        assertEquals(5_000L, r.figures!!.lateFee234F)
    }

    @Test
    fun `missing details give a list and no file`() {
        val input = base(oldRegime = false).copy(
            software = software.copy(softwareId = ""),
            bankAccounts = emptyList(),
            salaries = listOf(SalaryFromEmployer(salary17_1 = 5_00_000L))
        )
        val r = OfficialItr1Compiler.compile(input)
        assertNull(r.json)
        assertTrue(r.missing.any { it.contains("software ID") })
        assertTrue(r.missing.any { it.contains("bank account") })
    }

    @Test
    fun `large 112A gains need ITR-2`() {
        val input = base(oldRegime = false).copy(
            salaries = listOf(SalaryFromEmployer(salary17_1 = 8_00_000L)),
            ltcg112A = Ltcg112AInput(saleConsideration = 5_00_000L, costOfAcquisition = 3_00_000L)
        )
        val r = OfficialItr1Compiler.compile(input)
        assertNull(r.json)
        assertTrue(r.notEligible.any { it.contains("ITR-2") })
    }

    @Test
    fun `small 112A gain stays in ITR-1 and is schema valid`() {
        val input = base(oldRegime = false).copy(
            salaries = listOf(SalaryFromEmployer(salary17_1 = 8_00_000L)),
            ltcg112A = Ltcg112AInput(saleConsideration = 2_00_000L, costOfAcquisition = 1_00_000L)
        )
        val r = OfficialItr1Compiler.compile(input)
        assertSchemaValid(r)
        assertEquals(8_25_000L, r.figures!!.totalIncome)
        assertEquals(0L, r.figures!!.netTaxLiability)
    }

    @Test
    fun `the schema check catches a broken file`() {
        val r = OfficialItr1Compiler.compile(base(oldRegime = false).copy(salaries = listOf(SalaryFromEmployer(salary17_1 = 5_00_000L))))
        val broken = JSONObject(r.json!!)
        broken.getJSONObject("ITR").getJSONObject("ITR1").getJSONObject("PersonalInfo").put("PAN", "BAD")
        broken.getJSONObject("ITR").getJSONObject("ITR1").getJSONObject("ITR1_TaxComputation").put("Rebate87A", 70_000)
        val errors = OfficialSchemaValidator.errors(OfficialItr1Compiler.SCHEMA_FILE, broken.toString())
        assertTrue(errors.size >= 2, errors.toString())
    }
}
