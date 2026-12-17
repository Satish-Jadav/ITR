package `in`.zerotax.core.taxengine.calendar

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class TaxDeadlineCalendarTest {

    @Test
    fun `ay 2026-27 dates`() {
        val d = TaxDeadlineCalendar.deadlinesForFinancialYear(2026).map { it.date.toString() }
        assertEquals(
            listOf("2025-06-15", "2025-09-15", "2025-12-15", "2026-03-15", "2026-07-31", "2026-08-31", "2026-12-31", "2027-03-31"),
            d
        )
        assertEquals("2026-27", TaxDeadlineCalendar.assessmentYearFor(2026))
        assertEquals("2099-00", TaxDeadlineCalendar.assessmentYearFor(2099))
    }

    @Test
    fun `before 2026 the itr-4 date is 31 july`() {
        val d = TaxDeadlineCalendar.deadlinesForFinancialYear(2025).filter { it.kind == DeadlineKind.RETURN_DUE }
        assertTrue(d.all { it.date == LocalDate.of(2025, 7, 31) })
    }

    @Test
    fun `upcoming from today mixes years in order`() {
        val up = TaxDeadlineCalendar.upcoming(LocalDate.of(2026, 12, 16), count = 4)
        assertEquals(
            listOf("2026-12-31" to DeadlineKind.BELATED_LAST_DAY, "2027-03-15" to DeadlineKind.ADVANCE_TAX,
                "2027-03-31" to DeadlineKind.REVISED_LAST_DAY, "2027-06-15" to DeadlineKind.ADVANCE_TAX),
            up.map { it.date.toString() to it.kind }
        )
        assertEquals("2026-27", up[0].assessmentYear)
        assertEquals("2027-28", up[1].assessmentYear)
        assertEquals(15, TaxDeadlineCalendar.daysUntil(LocalDate.of(2026, 12, 16), up[0]))
    }

    @Test
    fun `the deadline day itself counts as upcoming`() {
        assertEquals(LocalDate.of(2026, 12, 15), TaxDeadlineCalendar.next(LocalDate.of(2026, 12, 15))?.date)
    }

    @Test
    fun `next reminder is three days before, then on the day`() {
        val r1 = TaxDeadlineCalendar.nextReminder(LocalDate.of(2026, 12, 16))!!
        assertEquals(LocalDate.of(2026, 12, 28), r1.remindOn)
        assertEquals(DeadlineKind.BELATED_LAST_DAY, r1.deadline.kind)
        val r2 = TaxDeadlineCalendar.nextReminder(r1.remindOn)!!
        assertEquals(LocalDate.of(2026, 12, 31), r2.remindOn)
        val r3 = TaxDeadlineCalendar.nextReminder(r2.remindOn)!!
        assertEquals(LocalDate.of(2027, 3, 12), r3.remindOn)
    }

    @Test
    fun `filtering by kind`() {
        val r = TaxDeadlineCalendar.nextReminder(LocalDate.of(2026, 12, 16), kinds = setOf(DeadlineKind.ADVANCE_TAX))!!
        assertEquals(LocalDate.of(2027, 3, 12), r.remindOn)
    }
}
