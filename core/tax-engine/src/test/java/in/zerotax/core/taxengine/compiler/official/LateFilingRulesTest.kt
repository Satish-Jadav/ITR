package `in`.zerotax.core.taxengine.compiler.official

import org.json.JSONObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

/** Filing windows, 234A/B/C interest and the 234F/234I fees for AY 2026-27. Made-up fixtures only. */
class LateFilingRulesTest {
    private val itr1Due = Ay2026FilingCalendar.ITR1_DUE_DATE
    private val original = OriginalReturn("123456789012345", "2026-07-20")

    // ---- Filing window ----

    @Test
    fun `a return filed by 31 July is on time`() {
        val t = ReturnFilingWindow.decide(itr1Due, LocalDate.of(2026, 7, 31))
        assertEquals(ReturnFiledSection.ON_OR_BEFORE_DUE_DATE_139_1, t.section)
        assertFalse(t.lateFeeApplies)
        assertTrue(t.canFile)
    }

    @Test
    fun `a return filed in December is belated and pays the late fee`() {
        val t = ReturnFilingWindow.decide(itr1Due, LocalDate.of(2026, 12, 16))
        assertEquals(ReturnFiledSection.BELATED_139_4, t.section)
        assertTrue(t.lateFeeApplies)
        assertTrue(t.canFile)
    }

    @Test
    fun `after 31 December only an updated return is possible`() {
        val t = ReturnFilingWindow.decide(itr1Due, LocalDate.of(2027, 1, 2))
        assertFalse(t.canFile)
        assertTrue(t.blockedReason!!.contains("ITR-U"))
    }

    @Test
    fun `a revision by 31 December pays no 234I fee, one in January does`() {
        val dec = ReturnFilingWindow.decide(itr1Due, LocalDate.of(2026, 12, 20), original)
        assertEquals(ReturnFiledSection.REVISED_139_5, dec.section)
        assertFalse(dec.revisionFeeApplies)
        assertFalse(dec.lateFeeApplies)
        val jan = ReturnFilingWindow.decide(itr1Due, LocalDate.of(2027, 1, 15), original)
        assertTrue(jan.revisionFeeApplies)
        assertTrue(jan.canFile)
    }

    @Test
    fun `revising a belated return keeps the late fee, and revisions stop after 31 March 2027`() {
        val t = ReturnFilingWindow.decide(itr1Due, LocalDate.of(2026, 12, 20), OriginalReturn("123456789012345", "2026-09-10"))
        assertTrue(t.lateFeeApplies)
        val late = ReturnFilingWindow.decide(itr1Due, LocalDate.of(2027, 4, 1), original)
        assertFalse(late.canFile)
    }

    @Test
    fun `the revised return uses schema code 17`() {
        assertEquals(17, ReturnFiledSection.REVISED_139_5.code)
    }

    // ---- Interest ----

    private fun interestInput(
        tax: Long = 50_000L, tds: Long = 20_000L,
        advance: List<DatedPayment> = emptyList(), selfPaid: List<DatedPayment> = emptyList(),
        filed: LocalDate = LocalDate.of(2026, 12, 16), presumptive: Boolean = false, senior: Boolean = false
    ) = Section234Input(tax, tds, advance, selfPaid, itr1Due, filed, filed, presumptive, senior)

    @Test
    fun `234A runs at 1 percent a month from August to the filing month`() {
        // ₹30,000 unpaid, August to December = 5 months.
        assertEquals(1_500L, Section234Calculator.interest234A(interestInput()))
        assertEquals(0L, Section234Calculator.interest234A(interestInput(filed = LocalDate.of(2026, 7, 30))))
    }

    @Test
    fun `234A ignores tax paid by the due date but not tax paid after it`() {
        val paidOnTime = interestInput(selfPaid = listOf(DatedPayment(LocalDate.of(2026, 7, 25), 30_000L)))
        assertEquals(0L, Section234Calculator.interest234A(paidOnTime))
        val paidLate = interestInput(selfPaid = listOf(DatedPayment(LocalDate.of(2026, 12, 10), 30_000L)))
        assertEquals(1_500L, Section234Calculator.interest234A(paidLate))
    }

    @Test
    fun `234B runs from April on unpaid tax and stops in the month after it is paid`() {
        // No advance tax on ₹30,000: April to December = 9 months.
        assertEquals(2_700L, Section234Calculator.interest234B(interestInput()))
        // Paid on 20 November: April to November = 8 months.
        val paidNov = interestInput(selfPaid = listOf(DatedPayment(LocalDate.of(2026, 11, 20), 30_000L)))
        assertEquals(2_400L, Section234Calculator.interest234B(paidNov))
    }

    @Test
    fun `234B does not apply when 90 percent was paid as advance tax`() {
        val advance = listOf(DatedPayment(LocalDate.of(2026, 3, 10), 27_000L))
        assertEquals(0L, Section234Calculator.interest234B(interestInput(advance = advance)))
    }

    @Test
    fun `234C charges each missed instalment`() {
        // ₹30,000 due: June 4,500 x 3% + Sept 13,500 x 3% + Dec 22,500 x 3% + March 30,000 x 1%.
        assertEquals(135L + 405L + 675L + 300L, Section234Calculator.interest234C(interestInput()))
    }

    @Test
    fun `234C for presumptive income only looks at 15 March`() {
        assertEquals(300L, Section234Calculator.interest234C(interestInput(presumptive = true)))
        val paidByMarch = interestInput(presumptive = true, advance = listOf(DatedPayment(LocalDate.of(2026, 3, 14), 30_000L)))
        assertEquals(0L, Section234Calculator.interest234C(paidByMarch))
    }

    @Test
    fun `no 234B or 234C below 10,000 or for a senior without business income`() {
        val small = interestInput(tax = 25_000L, tds = 16_000L)
        assertEquals(0L, Section234Calculator.interest234B(small))
        assertEquals(0L, Section234Calculator.interest234C(small))
        val senior = interestInput(senior = true)
        assertEquals(0L, Section234Calculator.interest234B(senior))
        assertEquals(0L, Section234Calculator.interest234C(senior))
        assertEquals(1_500L, Section234Calculator.interest234A(senior))
    }

    // ---- Compiled returns ----

    private val software = SoftwareIdentity("SW99999999", "0.9.0", "Pune", "2026-12-16")
    private val base = OfficialItr1Input(
        software = software, pan = "ABCDE1234F", firstName = "Test", surnameOrOrgName = "User",
        dateOfBirth = "1990-05-10",
        address = OfficialAddress(
            flatOrDoorNo = "Flat 4", localityOrArea = "Kothrud", cityOrTownOrDistrict = "Pune",
            stateCode = "19", pinCode = 411038, mobileNo = 9876543210L, email = "test.user@example.com"
        ),
        employerCategory = EmployerCategory.OTHERS,
        bankAccounts = listOf(RefundBankAccount("SBIN0000001", "Test Bank", "12345678901", useForRefund = true)),
        verification = VerificationInput("TEST USER", "TEST FATHER", "Pune", "ABCDE1234F")
    )
    private fun salaried(tds: Long) = base.copy(
        salaries = listOf(SalaryFromEmployer(salary17_1 = 15_00_000L)),
        tdsOnSalary = listOf(TdsOnSalaryEntry("DELA12345B", "Test Employer Pvt Ltd", 15_00_000L, tds))
    )

    private fun assertValid(schema: String, r: OfficialReturnResult) {
        assertTrue(r.isReady, "Not ready: missing=${r.missing} notEligible=${r.notEligible}")
        val errors = OfficialSchemaValidator.errors(schema, r.json!!)
        assertTrue(errors.isEmpty(), "Schema errors:\n" + errors.joinToString("\n"))
    }

    @Test
    fun `ITR-1 filed on 16 December is belated with fee and interest`() {
        val r = OfficialItr1Compiler.compile(salaried(tds = 60_000L).copy(filingDate = "2026-12-16"))
        assertValid(OfficialItr1Compiler.SCHEMA_FILE, r)
        val f = r.figures!!
        assertEquals(97_500L, f.netTaxLiability) // 14.25 L under the new regime, with cess
        assertEquals(ReturnFiledSection.BELATED_139_4, f.filingSection)
        assertEquals(5_000L, f.lateFee234F)
        assertEquals(1_875L, f.interest234A) // 37,500 x 5 months
        assertEquals(3_375L, f.interest234B) // 37,500 x 9 months
        assertEquals(168L + 504L + 843L + 375L, f.interest234C)
        assertTrue(r.warnings.any { it.contains("self-assessment tax") })
        val itr1 = JSONObject(r.json).getJSONObject("ITR").getJSONObject("ITR1")
        assertEquals(12, itr1.getJSONObject("FilingStatus").getInt("ReturnFileSec"))
        val pay = itr1.getJSONObject("ITR1_TaxComputation").getJSONObject("IntrstPay")
        assertEquals(1_875L, pay.getLong("IntrstPayUs234A"))
        assertEquals(5_000L, pay.getLong("LateFilingFee234F"))
    }

    @Test
    fun `ITR-1 filed on time keeps 139(1) and no fee`() {
        val r = OfficialItr1Compiler.compile(salaried(tds = 97_500L).copy(filingDate = "2026-07-15"))
        assertValid(OfficialItr1Compiler.SCHEMA_FILE, r)
        assertEquals(ReturnFiledSection.ON_OR_BEFORE_DUE_DATE_139_1, r.figures!!.filingSection)
        assertEquals(0L, r.figures!!.lateFee234F)
        assertEquals(0L, r.figures!!.interest234A + r.figures!!.interest234B + r.figures!!.interest234C)
    }

    @Test
    fun `revised ITR-1 in January carries the original receipt and the 234I fee`() {
        val r = OfficialItr1Compiler.compile(salaried(tds = 97_500L).copy(filingDate = "2027-01-15", originalReturn = original))
        assertValid(OfficialItr1Compiler.SCHEMA_FILE, r)
        val itr1 = JSONObject(r.json).getJSONObject("ITR").getJSONObject("ITR1")
        val status = itr1.getJSONObject("FilingStatus")
        assertEquals(17, status.getInt("ReturnFileSec"))
        assertEquals("123456789012345", status.getString("ReceiptNo"))
        assertEquals("2026-07-20", status.getString("OrigRetFiledDate"))
        val pay = itr1.getJSONObject("ITR1_TaxComputation").getJSONObject("IntrstPay")
        assertEquals(5_000L, pay.getLong("FeeFurnish234I"))
        assertEquals(0L, pay.getLong("LateFilingFee234F"))
        assertEquals(5_000L, r.figures!!.fee234I)
    }

    @Test
    fun `a revision without the original acknowledgement number is not built`() {
        val r = OfficialItr1Compiler.compile(
            salaried(tds = 97_500L).copy(filingDate = "2026-12-20", originalReturn = OriginalReturn("12345", "2026-07-20"))
        )
        assertNull(r.json)
        assertTrue(r.missing.any { it.contains("acknowledgement number") })
    }

    @Test
    fun `an original return after 31 December is refused and points to ITR-U`() {
        val r = OfficialItr1Compiler.compile(salaried(tds = 97_500L).copy(filingDate = "2027-01-05"))
        assertNull(r.json)
        assertTrue(r.notEligible.any { it.contains("ITR-U") })
    }

    @Test
    fun `belated ITR-4 uses the 31 August due date and is schema valid`() {
        val r = OfficialItr4Compiler.compile(OfficialItr4Input(
            base = base.copy(
                filingDate = "2026-12-16",
                tdsOtherThanSalary = listOf(TdsOtherEntry("DELA12345B", "Client Pvt Ltd", "94J-B", 20_00_000L, 2_00_000L))
            ),
            profession44ADA = Presumptive44ADA("Test Studio", "14001", receiptsByBankOrDigital = 40_00_000L, receiptsInCashOrOther = 0L)
        ))
        assertValid(OfficialItr4Compiler.SCHEMA_FILE, r)
        val status = JSONObject(r.json).getJSONObject("ITR").getJSONObject("ITR4").getJSONObject("FilingStatus")
        assertEquals(12, status.getInt("ReturnFileSec"))
        assertEquals("2026-08-31", status.getString("ItrFilingDueDate"))
        assertEquals(5_000L, r.figures!!.lateFee234F)
    }

    @Test
    fun `prefill passes today's date and advance tax challans through`() {
        val p = ReturnProfile(
            software = software, pan = "ABCDE1234F", fullName = "Test User", dateOfBirth = "1990-05-10",
            fatherName = "Test Father", mobile = "9876543210", email = "test.user@example.com",
            flatOrDoorNo = "Flat 4", localityOrArea = "Kothrud", city = "Pune", stateCode = "19", pinCode = "411038",
            verificationPlace = "Pune", grossSalary = 15_00_000L, tdsOnSalary = 60_000L,
            employerName = "Test Employer Pvt Ltd", employerTan = "DELA12345B",
            advanceTaxPaidTotal = 10_000L,
            advanceTaxChallans = listOf(ChallanEntry("0510308", "2026-03-10", 12345, 10_000L)),
            filingDate = "2026-12-16",
            bankIfsc = "SBIN0000001", bankName = "Test Bank", bankAccountNo = "12345678901"
        )
        val r = OfficialReturnPrefill.build(p)
        assertTrue(r.isReady, "missing=${r.result.missing} notEligible=${r.result.notEligible}")
        assertEquals(ReturnFiledSection.BELATED_139_4, r.result.figures!!.filingSection)
        assertEquals(27_500L * 5 / 100, r.result.figures!!.interest234A) // 37,500 - 10,000 advance tax, 5 months
    }
}

class FilingTimingNotesTest {
    @Test
    fun `notes follow the calendar`() {
        assertTrue(FilingTimingNotes.forDate(LocalDate.of(2026, 7, 10), false).contains("139(1)"))
        assertTrue(FilingTimingNotes.forDate(LocalDate.of(2026, 8, 10), false).contains("31 August"))
        assertTrue(FilingTimingNotes.forDate(LocalDate.of(2026, 12, 16), false).contains("139(4)"))
        assertTrue(FilingTimingNotes.forDate(LocalDate.of(2027, 1, 2), false).contains("ITR-U"))
        assertTrue(FilingTimingNotes.forDate(LocalDate.of(2026, 12, 16), true).contains("free until 31 December"))
        assertTrue(FilingTimingNotes.forDate(LocalDate.of(2027, 2, 1), true).contains("234I"))
        assertTrue(FilingTimingNotes.forDate(LocalDate.of(2027, 4, 2), true).contains("ITR-U"))
    }
}
