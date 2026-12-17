package `in`.zerotax.core.taxengine.compiler.official

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.max
import kotlin.math.roundToLong

/**
 * Filing dates for AY 2026-27 (FY 2025-26).
 *
 * - Original return under 139(1): 31 July 2026 for ITR-1 and ITR-2; 31 August 2026 for ITR-3 and
 *   ITR-4 filers who don't need a tax audit (Budget 2026).
 * - Belated return under 139(4): until 31 December 2026, with the 234F fee.
 * - Revised return under 139(5): until 31 March 2027 (twelve months from the end of the AY, Budget
 *   2026). A revision filed after 31 December 2026 (nine months) pays the 234I fee.
 * - After those dates only an updated return (ITR-U, section 139(8A)) is possible.
 */
object Ay2026FilingCalendar {
    val ITR1_DUE_DATE: LocalDate = LocalDate.of(2026, 7, 31)
    val ITR4_DUE_DATE: LocalDate = LocalDate.of(2026, 8, 31)
    val BELATED_LAST_DATE: LocalDate = LocalDate.of(2026, 12, 31)
    val REVISED_LAST_DATE: LocalDate = LocalDate.of(2027, 3, 31)
    /** A revised return filed after this date pays the 234I fee. */
    val REVISION_FEE_FREE_UNTIL: LocalDate = LocalDate.of(2026, 12, 31)

    /** First day of the assessment year; 234B interest runs from here. */
    val AY_START: LocalDate = LocalDate.of(2026, 4, 1)
    /** Last day of the financial year; advance tax paid after this is not advance tax. */
    val FY_END: LocalDate = LocalDate.of(2026, 3, 31)

    /** Advance tax instalment dates for FY 2025-26 with the share due by each (section 211). */
    val ADVANCE_TAX_INSTALMENTS: List<AdvanceTaxInstalment> = listOf(
        AdvanceTaxInstalment(LocalDate.of(2025, 6, 15), 0.15, 0.12, 3),
        AdvanceTaxInstalment(LocalDate.of(2025, 9, 15), 0.45, 0.36, 3),
        AdvanceTaxInstalment(LocalDate.of(2025, 12, 15), 0.75, 0.75, 3),
        AdvanceTaxInstalment(LocalDate.of(2026, 3, 15), 1.00, 1.00, 1)
    )
}

/**
 * One advance tax date. Interest under 234C is due when the amount paid by [date] is below
 * [safeShare] of the tax; it is charged on the gap up to [dueShare] for [months] months.
 */
data class AdvanceTaxInstalment(val date: LocalDate, val dueShare: Double, val safeShare: Double, val months: Int)

/** The original return a revised return replaces. */
data class OriginalReturn(
    /** 15-digit acknowledgement number of the original return. */
    val acknowledgementNo: String,
    /** Date the original return was filed, yyyy-MM-dd. */
    val filedOn: String
)

/** Which section a return is filed under, and whether it can still be filed at all. */
data class FilingTiming(
    val section: ReturnFiledSection,
    val dueDate: LocalDate,
    val filingDate: LocalDate,
    /** True when the 234F fee applies: a belated return, or a revision of one. */
    val lateFeeApplies: Boolean,
    /** True when the 234I fee applies: a revision filed more than nine months after the AY ended. */
    val revisionFeeApplies: Boolean,
    /** Set when this return can no longer be filed; says what is still possible. */
    val blockedReason: String?
) {
    val canFile: Boolean get() = blockedReason == null
}

object ReturnFilingWindow {

    /**
     * Picks the filing section for a return made on [filingDate]. Pass [original] for a revision.
     * Dates follow [Ay2026FilingCalendar].
     */
    fun decide(dueDate: LocalDate, filingDate: LocalDate, original: OriginalReturn? = null): FilingTiming {
        if (original != null) {
            val originalDate = parseDate(original.filedOn)
            val blocked = when {
                originalDate == null -> null // reported as missing by the compiler
                originalDate.isAfter(filingDate) -> "The original return's date is after today's date. Check the date on its acknowledgement."
                originalDate.isAfter(Ay2026FilingCalendar.BELATED_LAST_DATE) -> "The original return is dated after 31 December 2026, so it can't be revised under 139(5)."
                filingDate.isAfter(Ay2026FilingCalendar.REVISED_LAST_DATE) ->
                    "The window to revise an AY 2026-27 return closed on 31 March 2027. Only an updated return (ITR-U) can change it now."
                else -> null
            }
            return FilingTiming(
                section = ReturnFiledSection.REVISED_139_5,
                dueDate = dueDate,
                filingDate = filingDate,
                lateFeeApplies = originalDate != null && originalDate.isAfter(dueDate),
                revisionFeeApplies = filingDate.isAfter(Ay2026FilingCalendar.REVISION_FEE_FREE_UNTIL),
                blockedReason = blocked
            )
        }
        if (!filingDate.isAfter(dueDate)) {
            return FilingTiming(ReturnFiledSection.ON_OR_BEFORE_DUE_DATE_139_1, dueDate, filingDate, false, false, null)
        }
        val blocked = if (filingDate.isAfter(Ay2026FilingCalendar.BELATED_LAST_DATE)) {
            "The last date for a belated AY 2026-27 return was 31 December 2026. Only an updated return (ITR-U) can be filed now."
        } else null
        return FilingTiming(ReturnFiledSection.BELATED_139_4, dueDate, filingDate, true, false, blocked)
    }

    internal fun parseDate(text: String): LocalDate? = runCatching { LocalDate.parse(text.trim()) }.getOrNull()
}

/** A tax payment with the date it was made. */
data class DatedPayment(val date: LocalDate, val amount: Long)

/** Inputs for interest under sections 234A, 234B and 234C. Amounts are whole rupees. */
data class Section234Input(
    /** Tax on total income after rebate, cess and section 89 relief. */
    val taxLiability: Long,
    /** TDS and TCS credited for the year. */
    val tdsAndTcs: Long,
    val advanceTaxPayments: List<DatedPayment> = emptyList(),
    val selfAssessmentPayments: List<DatedPayment> = emptyList(),
    val dueDate: LocalDate,
    /** Date the return is furnished; 234A runs until here. */
    val returnDate: LocalDate,
    /** Date up to which 234B runs; normally the same as [returnDate]. */
    val interest234BUntil: LocalDate = returnDate,
    /** 44AD or 44ADA income: the whole advance tax was due on 15 March (section 211(1)(b)). */
    val presumptiveIncome: Boolean = false,
    /** Resident aged 60 or more with no business or professional income: no advance tax (section 207(2)). */
    val noAdvanceTaxLiability: Boolean = false
)

data class Section234Interest(val interest234A: Long, val interest234B: Long, val interest234C: Long) {
    val total: Long get() = interest234A + interest234B + interest234C
}

/**
 * Interest for a late return and for short or late advance tax, at 1% for each month or part of a
 * month. Amounts the interest runs on are rounded down to a multiple of ₹100 (rule 119A).
 *
 * Simplifications, stated so a reviewer can check them:
 * - 234A runs on tax less TDS, TCS, advance tax and self-assessment tax paid by the due date.
 *   Self-assessment tax paid after the due date does not reduce it.
 * - 234C doesn't separate out capital gains or dividends that arose after an instalment date.
 */
object Section234Calculator {
    /** Below this, no advance tax was due (section 208), so 234B and 234C don't apply. */
    private const val ADVANCE_TAX_THRESHOLD = 10_000L

    fun compute(input: Section234Input): Section234Interest =
        Section234Interest(interest234A(input), interest234B(input), interest234C(input))

    fun interest234A(input: Section234Input): Long {
        if (!input.returnDate.isAfter(input.dueDate)) return 0L
        val paidByDueDate = input.advanceTaxPayments.sumOf { it.amount } +
            input.selfAssessmentPayments.filter { !it.date.isAfter(input.dueDate) }.sumOf { it.amount }
        val base = roundDown100(input.taxLiability - input.tdsAndTcs - paidByDueDate)
        if (base <= 0L) return 0L
        val months = monthsOrPart(input.dueDate.plusDays(1), input.returnDate)
        return percent(base, months)
    }

    fun interest234B(input: Section234Input): Long {
        if (input.noAdvanceTaxLiability) return 0L
        val assessedTax = input.taxLiability - input.tdsAndTcs
        if (assessedTax < ADVANCE_TAX_THRESHOLD) return 0L
        val advancePaid = input.advanceTaxPayments.filter { !it.date.isAfter(Ay2026FilingCalendar.FY_END) }.sumOf { it.amount }
        if (advancePaid * 10 >= assessedTax * 9) return 0L
        val shortfall = assessedTax - advancePaid
        val payments = input.selfAssessmentPayments.sortedBy { it.date }
        var interest = 0L
        var periodStart = Ay2026FilingCalendar.AY_START
        // Each month or part of a month runs on what was still unpaid when that month began.
        while (!periodStart.isAfter(input.interest234BUntil)) {
            val paidBefore = payments.filter { it.date.isBefore(periodStart) }.sumOf { it.amount }
            val outstanding = roundDown100(shortfall - paidBefore)
            if (outstanding <= 0L) break
            interest += percent(outstanding, 1)
            periodStart = periodStart.plusMonths(1)
        }
        return interest
    }

    fun interest234C(input: Section234Input): Long {
        if (input.noAdvanceTaxLiability) return 0L
        val taxDue = input.taxLiability - input.tdsAndTcs
        if (taxDue < ADVANCE_TAX_THRESHOLD) return 0L
        fun paidBy(date: LocalDate) = input.advanceTaxPayments.filter { !it.date.isAfter(date) }.sumOf { it.amount }
        val instalments = if (input.presumptiveIncome) {
            listOf(Ay2026FilingCalendar.ADVANCE_TAX_INSTALMENTS.last())
        } else {
            Ay2026FilingCalendar.ADVANCE_TAX_INSTALMENTS
        }
        return instalments.sumOf { instalment ->
            val paid = paidBy(instalment.date)
            if (paid >= (taxDue * instalment.safeShare).roundToLong()) 0L
            else percent(roundDown100((taxDue * instalment.dueShare).roundToLong() - paid), instalment.months)
        }
    }

    /** Counts months from [start] to [end], a part month counting as a whole one. */
    fun monthsOrPart(start: LocalDate, end: LocalDate): Int {
        if (end.isBefore(start)) return 0
        return ChronoUnit.MONTHS.between(start, end).toInt() + 1
    }

    private fun roundDown100(amount: Long): Long = max(0L, amount) / 100L * 100L

    private fun percent(amount: Long, months: Int): Long = amount * months / 100L
}

/** Plain-language notes on which kind of return the user would file today, for the filing screen. */
object FilingTimingNotes {

    fun forDate(today: LocalDate, revising: Boolean): String {
        val c = Ay2026FilingCalendar
        if (revising) {
            return when {
                today.isAfter(c.REVISED_LAST_DATE) ->
                    "The last date to revise an AY 2026-27 return was 31 March 2027. Only an updated return (ITR-U) can change it now, and ZeroTax can't build that yet."
                today.isAfter(c.REVISION_FEE_FREE_UNTIL) ->
                    "This is a revised return under section 139(5). A revision filed after 31 December 2026 includes a fee under section 234I: ₹1,000 if your income is up to ₹5 lakh, otherwise ₹5,000. The last date is 31 March 2027."
                else ->
                    "This is a revised return under section 139(5). It replaces the return you filed, and revising is free until 31 December 2026."
            }
        }
        return when {
            !today.isAfter(c.ITR1_DUE_DATE) ->
                "Filed by 31 July 2026, this is an on-time return under section 139(1)."
            !today.isAfter(c.ITR4_DUE_DATE) ->
                "The ITR-1 due date (31 July 2026) has passed, so an ITR-1 now is a belated return with a late fee. ITR-4 with 44ADA income is on time until 31 August 2026."
            !today.isAfter(c.BELATED_LAST_DATE) ->
                "The due date has passed, so this is a belated return under section 139(4). It includes a late fee of ₹1,000 if your income is up to ₹5 lakh, otherwise ₹5,000, plus interest on any tax still unpaid. The last date is 31 December 2026."
            else ->
                "The last date for an AY 2026-27 return was 31 December 2026. Only an updated return (ITR-U) can be filed now, and ZeroTax can't build that yet."
        }
    }
}
