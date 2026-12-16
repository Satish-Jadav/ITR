package `in`.zerotax.core.taxengine.importer

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Made-up 26AS text in the TRACES "^" layout: fake names, TANs and amounts. */
class Form26AsTextParserTest {
    private val sample = """
        Annual Tax Statement under Section 203AA of the Income Tax Act, 1961 (Form 26AS)
        Permanent Account Number (PAN)^ABCDE1234F^Current Status of PAN^Active^Financial Year^2025-26^Assessment Year^2026-27
        PART-I - Details of Tax Deducted at Source
        Sr. No.^Name of Deductor^TAN of Deductor^Total Amount Paid / Credited^Total Tax Deducted^Total TDS Deposited
        1^TEST EMPLOYER PVT LTD^PNET01234D^1200000.00^72000.00^72000.00
        ^Sr. No.^Section^Transaction Date^Status of Booking^Date of Booking^Remarks^Amount Paid / Credited^Tax Deducted^TDS Deposited
        ^1^192^31-Mar-2026^F^15-Apr-2026^-^100000.00^6000.00^6000.00
        ^2^192^28-Feb-2026^F^15-Mar-2026^-^100000.00^6000.00^6000.00
        2^TEST BANK LTD^MUMT05678E^45000.00^4500.00^4500.00
        ^Sr. No.^Section^Transaction Date^Status of Booking^Date of Booking^Remarks^Amount Paid / Credited^Tax Deducted^TDS Deposited
        ^1^194A^31-Mar-2026^F^30-Apr-2026^-^45000.00^4500.00^4500.00
        PART-II - Details of Tax Deducted at Source for 15G / 15H
        1^TEST SENIOR BANK^MUMT01111A^30000.00^0.00^0.00
        PART-B - Details of Tax Collected at Source
        1^TEST CAR DEALER^DELT09999F^900000.00^9000.00^9000.00
    """.trimIndent()

    @Test
    fun `reads each deductor with its section and keeps salary TDS apart`() {
        assertTrue(Form26AsTextParser.looksLike26As(sample))
        val r = Form26AsTextParser.parse(sample)
        assertEquals("2026-27", r.assessmentYear)
        assertEquals(2, r.deductors.size)
        val salary = r.deductors[0]
        assertEquals("TEST EMPLOYER PVT LTD", salary.deductorName)
        assertEquals("PNET01234D", salary.tan)
        assertEquals("192", salary.section)
        assertEquals(1_200_000L, salary.amountPaidOrCredited)
        assertEquals(72_000L, r.salaryTds)
        val bank = r.otherTds.single()
        assertEquals("194A", bank.section)
        assertEquals(4_500L, bank.tdsDeposited)
    }

    @Test
    fun `tax collected at source under Part B is not counted as TDS`() {
        val r = Form26AsTextParser.parse(sample)
        assertFalse(r.deductors.any { it.tan == "DELT09999F" })
    }

    @Test
    fun `text that is not 26AS gives nothing`() {
        assertFalse(Form26AsTextParser.looksLike26As("Just a note about my salary of 12,00,000"))
        assertTrue(Form26AsTextParser.parse("hello^world").deductors.isEmpty())
    }

    @Test
    fun `a section with a clause such as 194J(b) is kept whole`() {
        val text = """
            Form 26AS
            1^TEST CLIENT LTD^PNET01234D^500000.00^50000.00^50000.00
            ^1^194J(b)^31-Mar-2026^F^15-Apr-2026^-^500000.00^50000.00^50000.00
        """.trimIndent()
        assertEquals("194J(b)", Form26AsTextParser.parse(text).deductors.single().section)
    }
}
