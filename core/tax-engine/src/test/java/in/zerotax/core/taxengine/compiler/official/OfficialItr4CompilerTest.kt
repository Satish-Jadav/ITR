package `in`.zerotax.core.taxengine.compiler.official

import org.json.JSONObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Made-up fixtures only. Every ready file is checked against the official ITR-4 schema. */
class OfficialItr4CompilerTest {
    private val base = OfficialItr1Input(
        software = SoftwareIdentity("SW99999999", "0.9.0", "Pune", "2026-12-15"),
        pan = "ABCDE1234F", firstName = "Test", surnameOrOrgName = "User", dateOfBirth = "1988-01-20",
        address = OfficialAddress(
            flatOrDoorNo = "Flat 4", localityOrArea = "Kothrud", cityOrTownOrDistrict = "Pune",
            stateCode = "19", pinCode = 411038, mobileNo = 9876543210L, email = "test.user@example.com"
        ),
        bankAccounts = listOf(RefundBankAccount("SBIN0000001", "Test Bank", "12345678901", useForRefund = true)),
        verification = VerificationInput("TEST USER", "TEST FATHER", "Pune", "ABCDE1234F")
    )

    private fun assertSchemaValid(r: OfficialReturnResult) {
        assertTrue(r.isReady, "Not ready: missing=${r.missing} notEligible=${r.notEligible}")
        val errors = OfficialSchemaValidator.errors(OfficialItr4Compiler.SCHEMA_FILE, r.json!!)
        assertTrue(errors.isEmpty(), "Schema errors:\n" + errors.joinToString("\n"))
    }

    @Test
    fun `freelancer under 44ADA at 50 percent is schema valid`() {
        val r = OfficialItr4Compiler.compile(OfficialItr4Input(
            base = base.copy(
                otherSources = listOf(OtherSourceItem("SAV", 6_000L)),
                tdsOtherThanSalary = listOf(TdsOtherEntry("DELA12345B", "Client Pvt Ltd", "94J-B", 20_00_000L, 2_00_000L))
            ),
            profession44ADA = Presumptive44ADA("Test Studio", "14001", receiptsByBankOrDigital = 40_00_000L, receiptsInCashOrOther = 0L)
        ))
        assertSchemaValid(r)
        val f = r.figures!!
        assertEquals(20_06_000L, f.grossTotalIncome)
        assertEquals(20_06_000L, f.totalIncome)
        val bp = JSONObject(r.json).getJSONObject("ITR").getJSONObject("ITR4").getJSONObject("ScheduleBP")
        assertEquals(20_00_000L, bp.getJSONObject("PersumptiveInc44ADA").getLong("TotPersumptiveInc44ADA"))
    }

    @Test
    fun `shop under 44AD uses 6 and 8 percent and stays schema valid`() {
        val r = OfficialItr4Compiler.compile(OfficialItr4Input(
            base = base,
            business44AD = Presumptive44AD("Test Store", "09028", receiptsByBankOrDigital = 80_00_000L, receiptsInCashOrOther = 5_00_000L),
            financials = BusinessFinancials(ownCapital = 5_00_000L, inventories = 3_00_000L, bankBalance = 1_50_000L, cashInHand = 50_000L)
        ))
        assertSchemaValid(r)
        assertEquals(5_20_000L, r.figures!!.grossTotalIncome) // 4.8L + 40k
        assertEquals(0L, r.figures!!.netTaxLiability) // within the 12 lakh rebate
    }

    @Test
    fun `old regime with business income needs Form 10-IEA`() {
        val r = OfficialItr4Compiler.compile(OfficialItr4Input(
            base = base.copy(optOutOfNewRegime = true),
            profession44ADA = Presumptive44ADA("Test Studio", "14001", 30_00_000L, 0L)
        ))
        assertNull(r.json)
        assertTrue(r.missing.any { it.contains("10-IEA") })

        val withForm = OfficialItr4Compiler.compile(OfficialItr4Input(
            base = base.copy(optOutOfNewRegime = true, deductions = ChapterViaClaims(section80CItems = listOf(Section80CItem("PPF-1", 1_50_000L)))),
            profession44ADA = Presumptive44ADA("Test Studio", "14001", 30_00_000L, 0L),
            form10IeaThisYear = Form10IeaFiling("2026-07-10", 123456789012345L)
        ))
        assertSchemaValid(withForm)
        assertEquals(1_50_000L, withForm.figures!!.chapterViaDeductions)
    }

    @Test
    fun `receipts above the 44ADA limit or profit below 50 percent need ITR-3`() {
        val big = OfficialItr4Compiler.compile(OfficialItr4Input(base = base,
            profession44ADA = Presumptive44ADA("Test Studio", "14001", 80_00_000L, 0L)))
        assertTrue(big.notEligible.any { it.contains("ITR-3") })
        val cashHeavy = OfficialItr4Compiler.compile(OfficialItr4Input(base = base,
            profession44ADA = Presumptive44ADA("Test Studio", "14001", 50_00_000L, 10_00_000L)))
        assertTrue(cashHeavy.notEligible.any { it.contains("50 lakh") })
        val low = OfficialItr4Compiler.compile(OfficialItr4Input(base = base,
            profession44ADA = Presumptive44ADA("Test Studio", "14001", 40_00_000L, 0L, declaredProfit = 15_00_000L)))
        assertTrue(low.notEligible.any { it.contains("50%") })
    }
}
