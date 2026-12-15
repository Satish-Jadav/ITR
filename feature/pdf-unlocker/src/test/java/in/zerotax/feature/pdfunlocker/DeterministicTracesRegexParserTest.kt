package `in`.zerotax.feature.pdfunlocker

import `in`.zerotax.core.model.SourceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeterministicTracesRegexParserTest {

    @Test
    fun testParseStandardTracesForm16_ExtractsAllStatutorySalaryFields() {
        val sampleTracesText = """
            FORM NO. 16
            Certificate under section 203 of the Income-tax Act, 1961
            TAN of the Deductor: BLRM01234D
            PAN of the Employee: ABCDE1234F
            
            PART B (Annexure)
            1. Gross Salary
            (a) Salary as per provisions contained in section 17(1): 12,50,000.00
            (b) Value of perquisites under section 17(2): 50,000.00
            
            Total amount of exemption claimed under section 10: 60,000.00
            
            Standard deduction under section 16(ia): 75,000.00
            Tax on employment under section 16(iii): 2,400.00
            
            Income chargeable under the head "Salaries": 11,62,600.00
            
            PART A (Summary of Tax Deducted)
            Total Tax Deposited: 85,000.00
        """.trimIndent()

        val result = DeterministicTracesRegexParser.parseStandardTracesForm16(sampleTracesText)
        assertTrue(result.isSuccess)

        val salarySource = result.getOrThrow()
        assertEquals("BLRM01234D", salarySource.employerTan)
        assertEquals(SourceKind.FORM_16, salarySource.source)
        // Gross = 12,50,000 + 50,000 = 13,00,000
        assertEquals(1300000L, salarySource.grossSalary)
        assertEquals(60000L, salarySource.sec10Exemptions)
        // Sec 16 deductions = 75,000 + 2,400 = 77,400
        assertEquals(77400L, salarySource.sec16DeductionsClaimedInDoc)
        assertEquals(1162600L, salarySource.netTaxableSalaryInDoc)
        assertEquals(85000L, salarySource.tdsReported)
    }

    @Test
    fun testParseStandardTracesForm16_FailsGracefullyWhenTanMissing() {
        val invalidText = "Random non-Form 16 document with no TAN details."
        val result = DeterministicTracesRegexParser.parseStandardTracesForm16(invalidText)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("TAN missing") == true)
    }

    @Test
    fun testSectionNumbersAreNotReadAsAmounts() {
        val text = """
            FORM NO. 16
            Name and address of the Employer/Specified Bank     Name and address of the Employee
            Test Employer Pvt Ltd, Pune     Test User, Pune
            TAN of the Deductor: PNET01234D
            (a) Salary as per provisions contained in section 17(1) 12,00,000.00
            (b) Value of perquisites under section 17(2) (as per Form No. 12BA wherever applicable) 0.00
            (e) House rent allowance under section 10(13A) 1,20,000.00
            (i) Total amount of exemption claimed under section 10 [2(a)+2(b)+2(c)+2(d)+2(e)] 1,20,000.00
            (a) Standard deduction under section 16(ia) 50,000.00
            (c) Tax on employment under section 16(iii) 2,500.00
            6. Income chargeable under the head "Salaries" [(3+1(e)-5] 10,27,500.00
            (a) Deduction in respect of life insurance premia, contributions to provident fund etc. under section 80C 1,80,000.00 1,50,000.00
            (e) Deduction in respect of contribution by taxpayer to notified pension scheme under section 80CCD (1B) 50,000.00 50,000.00
            (g) Deduction in respect of health insurance premia under section 80D 25,000.00 25,000.00
            Total Tax Deposited 72,000.00
        """.trimIndent()
        val s = DeterministicTracesRegexParser.parseStandardTracesForm16(text).getOrThrow()
        assertEquals("Test Employer Pvt Ltd, Pune", s.employerName)
        assertEquals(1200000L, s.grossSalary)
        assertEquals(120000L, s.exemptHra10_13A)
        assertEquals(120000L, s.sec10Exemptions)
        assertEquals(52500L, s.sec16DeductionsClaimedInDoc)
        assertEquals(1027500L, s.netTaxableSalaryInDoc)
        assertEquals(150000L, s.sec80C) // the deductible amount, not the gross 1,80,000
        assertEquals(50000L, s.sec80CCD1B)
        assertEquals(25000L, s.sec80D)
        assertEquals(72000L, s.tdsReported)
        assertEquals(2500L, DeterministicTracesRegexParser.professionalTax(text))
    }

    @Test
    fun testAmountOnTheNextLineAndUnknownEmployerName() {
        val text = """
            TAN of the Deductor: PNET01234D
            Salary as per provisions contained in section 17(1)
            9,00,000.00
        """.trimIndent()
        val s = DeterministicTracesRegexParser.parseStandardTracesForm16(text).getOrThrow()
        assertEquals(900000L, s.grossSalary)
        assertEquals("", s.employerName)
        assertEquals(0L, s.sec80C)
    }
}
