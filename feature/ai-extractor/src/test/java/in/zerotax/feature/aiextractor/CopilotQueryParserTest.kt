package `in`.zerotax.feature.aiextractor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CopilotQueryParserTest {

    @Test
    fun sectionNumbersAreNeverReadAsMoney() {
        assertEquals(50_000L, CopilotQueryParser.parseAmount("80CCD(1B) 50000"))
        assertEquals(1_00_000L, CopilotQueryParser.parseAmount("Section 80CCD(2) 1 lakh from employer"))
        assertEquals(25_000L, CopilotQueryParser.parseAmount("80D 25,000 for parents"))
        assertEquals(2_00_000L, CopilotQueryParser.parseAmount("24(b) interest 2L"))
        assertEquals(0L, CopilotQueryParser.parseAmount("I got a notice u/s 143(1)"))
        assertEquals(0L, CopilotQueryParser.parseAmount("download form 16 and 12BB for FY 2025-26"))
        assertEquals(40_000L, CopilotQueryParser.parseAmount("HRA u/s 10(13A), rent 40k"))
    }

    @Test
    fun smallRoundAmountsAreKept() {
        // These were dropped before because 10, 12, 15, 16, 24 and 80 were treated as section numbers.
        assertEquals(15_000L, CopilotQueryParser.parseAmount("rent 15k monthly"))
        assertEquals(10_000L, CopilotQueryParser.parseAmount("10k in PPF"))
        assertEquals(12_00_000L, CopilotQueryParser.parseAmount("salary 12 lakh"))
        assertEquals(80_000L, CopilotQueryParser.parseAmount("80k in NPS"))
        assertEquals(1_50_000L, CopilotQueryParser.parseAmount("150k in 80C"))
    }

    @Test
    fun indianUnitsAndSymbols() {
        assertEquals(9_36_000L, CopilotQueryParser.parseAmount("9.36lpa"))
        assertEquals(1_50_00_000L, CopilotQueryParser.parseAmount("1.5 crore"))
        assertEquals(15_00_000L, CopilotQueryParser.parseAmount("₹15,00,000"))
        assertEquals(38_000L, CopilotQueryParser.parseAmount("Yes, EMI Rs. 38,000/mo"))
        assertEquals(0L, CopilotQueryParser.parseAmount("Yes"))
    }

    @Test
    fun noAnswersUseWholeWords() {
        assertTrue(CopilotQueryParser.isNegative("No Home Loan"))
        assertTrue(CopilotQueryParser.isNegative("I don't pay rent"))
        assertTrue(CopilotQueryParser.isNegative("nil"))
        // "Noida", "now" and "know" contain "no" but are not a no.
        assertFalse(CopilotQueryParser.isNegative("Yes, rent in Noida 20000"))
        assertFalse(CopilotQueryParser.isNegative("I know my 80C is 1.5L now"))
    }

    @Test
    fun annualRentBecomesMonthly() {
        assertEquals(20_000L, CopilotQueryParser.monthlyRent("rent 2.4 lakh per year"))
        assertEquals(20_000L, CopilotQueryParser.monthlyRent("2,40,000 annually"))
        assertEquals(25_000L, CopilotQueryParser.monthlyRent("Yes, Rent ₹25,000/mo"))
        assertEquals(25_000L, CopilotQueryParser.monthlyRent("25000"))
    }
}
