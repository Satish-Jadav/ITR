package `in`.zerotax.core.taxengine.compiler.official

import org.json.JSONObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Made-up fixtures only: fake PAN, TAN, bank and software ID. */
class OfficialReturnPrefillTest {
    private val software = SoftwareIdentity("SW99999999", "0.9.0", "Pune", "2026-12-15")

    private val complete = ReturnProfile(
        software = software, pan = "abcde1234f", fullName = "Test Kumar User", dateOfBirth = "1990-05-10",
        fatherName = "Test Father", mobile = "+91 98765 43210", email = "test.user@example.com",
        flatOrDoorNo = "Flat 4", localityOrArea = "Kothrud", city = "Pune", stateCode = "19", pinCode = "411038",
        verificationPlace = "Pune", employerName = "Test Employer Pvt Ltd", employerTan = "DELA12345B",
        grossSalary = 12_75_000L, tdsOnSalary = 15_000L, savingsInterest = 8_000L, depositInterest = 20_000L,
        bankIfsc = "SBIN0000001", bankName = "Test Bank", bankAccountNo = "12345678901"
    )

    private fun assertValid(p: PrefilledReturn, schema: String) {
        assertTrue(p.isReady, "Not ready: ${p.toAsk}")
        val errors = OfficialSchemaValidator.errors(schema, p.result.json!!)
        assertTrue(errors.isEmpty(), "Schema errors:\n" + errors.joinToString("\n"))
    }

    @Test
    fun `a complete salaried profile becomes a valid ITR-1 with savings and deposit interest apart`() {
        val p = OfficialReturnPrefill.build(complete)
        assertEquals(OfficialForm.ITR1, p.form)
        assertEquals("ITR1_AY2026-27_ABCDE1234F.json", p.fileName)
        assertValid(p, OfficialItr1Compiler.SCHEMA_FILE)
        val itr1 = JSONObject(p.result.json).getJSONObject("ITR").getJSONObject("ITR1")
        assertEquals("USER", itr1.getJSONObject("PersonalInfo").getJSONObject("AssesseeName").getString("SurNameOrOrgName").uppercase())
        assertEquals(28_000L, p.result.figures!!.incomeFromOtherSources)
    }

    @Test
    fun `a new user is asked for each personal detail, with no placeholders`() {
        val p = OfficialReturnPrefill.build(
            ReturnProfile(software = software, pan = "ABCDE1234F", fullName = "Test User", grossSalary = 9_00_000L)
        )
        assertFalse(p.isReady)
        listOf("Date of birth", "Flat or door number", "PIN code", "Mobile number", "Email address",
            "A bank account chosen for the refund", "Father's name", "Place of verification").forEach {
            assertTrue(it in p.toAsk, "Expected to ask for $it, got ${p.toAsk}")
        }
    }

    @Test
    fun `old regime deductions ask for the policy and loan details the schedules need`() {
        val p = OfficialReturnPrefill.build(
            complete.copy(optOutOfNewRegime = true, section80CTotal = 1_50_000L, healthInsuranceSelfTotal = 20_000L,
                educationLoanInterestTotal = 40_000L, homeLoanInterest = 2_00_000L)
        )
        assertFalse(p.isReady)
        assertTrue(p.toAsk.any { it.startsWith("Policy, PPF or ELSS") })
        assertTrue(p.toAsk.any { it.startsWith("Insurer and policy number for your own") })
        assertTrue(p.toAsk.any { it.startsWith("Lender, account number and sanction date of your education loan") })
        assertTrue(p.toAsk.any { it.startsWith("Home loan lender") })
    }

    @Test
    fun `the new regime does not ask for details of deductions it ignores`() {
        val p = OfficialReturnPrefill.build(complete.copy(section80CTotal = 1_50_000L, healthInsuranceSelfTotal = 20_000L))
        assertValid(p, OfficialItr1Compiler.SCHEMA_FILE)
    }

    @Test
    fun `old regime with full details is a valid ITR-1`() {
        val p = OfficialReturnPrefill.build(
            complete.copy(
                optOutOfNewRegime = true, hraExemption = 1_00_000L,
                section80CTotal = 1_50_000L, section80CItems = listOf(Section80CItem("PPF-001", 1_50_000L)),
                healthInsuranceSelfTotal = 20_000L, healthPoliciesSelf = listOf(HealthPolicy("Test Insurer", "POL001", 20_000L)),
                homeLoanInterest = 2_00_000L,
                homeLoan = HomeLoanDetails("Test Bank", "HL0001", "2020-04-01", 40_00_000L, 30_00_000L, "Flat 4, Kothrud")
            )
        )
        assertValid(p, OfficialItr1Compiler.SCHEMA_FILE)
    }

    @Test
    fun `professional receipts route to ITR-4 under 44ADA`() {
        val p = OfficialReturnPrefill.build(
            complete.copy(grossSalary = 0L, tdsOnSalary = 0L, professionalReceipts44ADA = 30_00_000L,
                professionName = "Test Studio", professionCode = "14001")
        )
        assertEquals(OfficialForm.ITR4, p.form)
        assertEquals("ITR4_AY2026-27_ABCDE1234F.json", p.fileName)
        assertValid(p, OfficialItr4Compiler.SCHEMA_FILE)
    }

    @Test
    fun `ITR-4 asks for the profession code when it is missing`() {
        val p = OfficialReturnPrefill.build(complete.copy(professionalReceipts44ADA = 10_00_000L))
        assertFalse(p.isReady)
        assertTrue("Your profession and its 44ADA code" in p.toAsk)
    }

    @Test
    fun `capital gains beyond ITR-1 and ITR-4 are named, not built`() {
        val p = OfficialReturnPrefill.build(complete.copy(hasOtherCapitalGains = true))
        assertEquals(OfficialForm.NOT_SUPPORTED, p.form)
        assertFalse(p.isReady)
        assertTrue(p.toAsk.single().contains("ITR-2 or ITR-3"))
    }

    @Test
    fun `salary TDS without the employer TAN is asked for`() {
        val p = OfficialReturnPrefill.build(complete.copy(employerTan = ""))
        assertTrue("Employer name and TAN from Form 16" in p.toAsk)
    }

    @Test
    fun `bank interest TDS from 26AS goes into the return and unclear sections are asked about`() {
        val p = OfficialReturnPrefill.build(
            complete.copy(otherTds = listOf(ReturnTdsCredit("TEST BANK LTD", "MUMT05678E", "194A", 20_000L, 2_000L)))
        )
        assertValid(p, OfficialItr1Compiler.SCHEMA_FILE)
        assertEquals(17_000L, p.result.figures!!.taxesPaid)
        val unclear = OfficialReturnPrefill.build(
            complete.copy(otherTds = listOf(ReturnTdsCredit("TEST CLIENT", "MUMT05678E", "194J", 50_000L, 5_000L)))
        )
        assertTrue(unclear.toAsk.any { it.startsWith("Which part of section 194J") })
        assertEquals("94J-B", OfficialReturnPrefill.tdsSectionCode("194J(b)"))
    }
}
