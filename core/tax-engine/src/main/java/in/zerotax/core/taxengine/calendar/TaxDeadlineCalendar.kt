package `in`.zerotax.core.taxengine.calendar

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** What kind of date a deadline is, so the app can pick which ones to show for a user. */
enum class DeadlineKind { ADVANCE_TAX, RETURN_DUE, BELATED_LAST_DAY, REVISED_LAST_DAY }

data class TaxDeadline(
    val date: LocalDate,
    val kind: DeadlineKind,
    val title: String,
    val detail: String,
    val assessmentYear: String
)

/** One reminder: shown on [remindOn] about [deadline]. */
data class DeadlineReminder(val remindOn: LocalDate, val deadline: TaxDeadline)

/**
 * Income-tax dates for individuals, worked out from the rules rather than a fixed list, so
 * the app stays right after the season ends.
 *
 * - Advance tax: 15 June, 15 September, 15 December and 15 March of each financial year
 *   (sections 208 and 211). 44AD/44ADA filers can pay it all by 15 March.
 * - Return due date for ITR-1 and ITR-2: 31 July after the financial year.
 * - Return due date for ITR-3 and ITR-4 without a tax audit: 31 August (Budget 2026, from
 *   AY 2026-27; 31 July before that).
 * - Belated return: 31 December of the assessment year (section 139(4)).
 * - Revised return: 31 March at the end of the assessment year (section 139(5), 12 months
 *   from Budget 2026; a fee under section 234I applies after 31 December).
 *
 * Due dates can be extended by CBDT notification; this calendar doesn't know about extensions.
 */
object TaxDeadlineCalendar {

    /** Assessment year label, such as "2026-27", for the financial year that ends in [fyEndYear]. */
    fun assessmentYearFor(fyEndYear: Int): String =
        "$fyEndYear-${((fyEndYear + 1) % 100).toString().padStart(2, '0')}"

    /** Every deadline that belongs to the financial year ending 31 March [fyEndYear]. */
    fun deadlinesForFinancialYear(fyEndYear: Int): List<TaxDeadline> {
        val start = fyEndYear - 1
        val ay = assessmentYearFor(fyEndYear)
        val fy = "FY ${start}-${(fyEndYear % 100).toString().padStart(2, '0')}"
        val itr34Due = if (fyEndYear >= 2026) LocalDate.of(fyEndYear, 8, 31) else LocalDate.of(fyEndYear, 7, 31)
        return listOf(
            TaxDeadline(LocalDate.of(start, 6, 15), DeadlineKind.ADVANCE_TAX, "First advance tax instalment",
                "At least 15% of your $fy tax is due as advance tax if the tax after TDS is ₹10,000 or more.", ay),
            TaxDeadline(LocalDate.of(start, 9, 15), DeadlineKind.ADVANCE_TAX, "Second advance tax instalment",
                "At least 45% of your $fy tax should be paid as advance tax by today.", ay),
            TaxDeadline(LocalDate.of(start, 12, 15), DeadlineKind.ADVANCE_TAX, "Third advance tax instalment",
                "At least 75% of your $fy tax should be paid as advance tax by today.", ay),
            TaxDeadline(LocalDate.of(fyEndYear, 3, 15), DeadlineKind.ADVANCE_TAX, "Last advance tax instalment",
                "All of your $fy advance tax is due today, including for 44AD and 44ADA income.", ay),
            TaxDeadline(LocalDate.of(fyEndYear, 7, 31), DeadlineKind.RETURN_DUE, "ITR-1 and ITR-2 due",
                "Last day to file an on-time return for AY $ay with ITR-1 or ITR-2.", ay),
            TaxDeadline(itr34Due, DeadlineKind.RETURN_DUE, "ITR-3 and ITR-4 due (no tax audit)",
                "Last day to file an on-time return for AY $ay with ITR-3 or ITR-4 when no tax audit applies.", ay),
            TaxDeadline(LocalDate.of(fyEndYear, 12, 31), DeadlineKind.BELATED_LAST_DAY, "Last day for a late return",
                "Last day to file a belated return for AY $ay. After this only an updated return (ITR-U) is possible.", ay),
            TaxDeadline(LocalDate.of(fyEndYear + 1, 3, 31), DeadlineKind.REVISED_LAST_DAY, "Last day to revise a return",
                "Last day to revise your AY $ay return. A revision after 31 December includes a section 234I fee.", ay)
        ).sortedBy { it.date }
    }

    /** Deadlines on or after [from], soonest first, for the next [count] deadlines. */
    fun upcoming(from: LocalDate, count: Int = 10, kinds: Set<DeadlineKind> = DeadlineKind.values().toSet()): List<TaxDeadline> {
        // A financial year's dates run from June of its first year to March two years later,
        // so look at the years around [from].
        val fyEnd = if (from.monthValue >= 4) from.year + 1 else from.year
        return (fyEnd - 2..fyEnd + 1)
            .flatMap { deadlinesForFinancialYear(it) }
            .filter { !it.date.isBefore(from) && it.kind in kinds }
            .sortedBy { it.date }
            .take(count)
    }

    /** The next deadline on or after [from]. */
    fun next(from: LocalDate, kinds: Set<DeadlineKind> = DeadlineKind.values().toSet()): TaxDeadline? =
        upcoming(from, 1, kinds).firstOrNull()

    fun daysUntil(from: LocalDate, deadline: TaxDeadline): Long = ChronoUnit.DAYS.between(from, deadline.date)

    /**
     * The next reminder strictly after [after]: one [daysBefore] days ahead of each deadline and
     * one on the day. A reminder that would fall on or before [after] is skipped.
     */
    fun nextReminder(
        after: LocalDate,
        daysBefore: Long = 3,
        kinds: Set<DeadlineKind> = DeadlineKind.values().toSet()
    ): DeadlineReminder? =
        upcoming(after, 12, kinds)
            .flatMap { d -> listOf(DeadlineReminder(d.date.minusDays(daysBefore), d), DeadlineReminder(d.date, d)) }
            .filter { it.remindOn.isAfter(after) }
            .minByOrNull { it.remindOn }
}
