package `in`.zerotax.feature.aiextractor

/**
 * Pure-Kotlin helpers that read rupee amounts and yes/no answers out of a chat message.
 *
 * Both the guided filing chat and the copilot's fast path use these, so a message like
 * "put 50k in 80CCD(1B)" or "rent is 2.4 lakh a year" is read the same way everywhere.
 * Section and form numbers (80C, 80CCD(2), 24(b), 143(1), Form 16, 12BB ...) are removed
 * before any amount is read, so they are never mistaken for money.
 */
object CopilotQueryParser {

    // Section, rule and form references that contain digits but are never amounts.
    // A bare number after "u/s", "sec" or "section" is always a section ("section 143").
    private val NAMED_SECTION = Regex("""(?i)\b(?:u/s\.?|sec\.?|section)\s*\d+[a-z]{0,4}(?:\s*\(\s*[0-9a-z]{1,3}\s*\))*(?![0-9a-z])""")

    // Section references written without the word "section". The letter lists leave out
    // "k" and "l" on purpose, so "80k" or "150k" stay amounts.
    private val SECTION_REFERENCE = Regex(
        """(?ix)
        \b(?:
            80\s*(?:c{1,2}[cdh]?|dd?b?|e{1,2}[ab]?|g{1,2}[ac]?|i[a-z]{0,2}|jjaa|m|p|qqb|rrb|tt[ab]|u)(?:\s*\(\s*[0-9a-z]{1,3}\s*\))*
          | 24\s*\(\s*b\s*\) | 24b
          | 10\s*\(\s*\d{1,2}[a-z]?\s*\)
          | 1[0-9]{2}(?:[a-jm-z][a-z]{0,2}|\s*\(\s*[0-9a-z]{1,3}\s*\))(?:\s*\(\s*[0-9a-z]{1,3}\s*\))*
          | 23[4-9][a-f] | 244a | 270a | 271[a-z]{0,2}
          | 87\s*a | 44\s*ad[a]? | 44\s*ab | 16\s*\(\s*i+a?\s*\)
        )(?![0-9a-z])
        """
    )
    private val FORM_REFERENCE = Regex(
        """(?i)\b(?:form\s*(?:no\.?\s*)?\d{1,3}[a-z]{0,3}|itr\s*-?\s*[1-7u]|12\s*bba?|15\s*[gh]|26\s*as|10\s*-?\s*ie[a]?|10\s*be|3c[abd]|rule\s*\d+[a-z]?)\b"""
    )
    private val YEAR_REFERENCE = Regex("""(?i)\b(?:fy|ay)\s*\d{4}\s*-\s*\d{2,4}\b|\b20\d{2}\s*-\s*\d{2}\b""")

    private val AMOUNT = Regex(
        """(?i)(?:₹|rs\.?|inr)?\s*(\d+(?:\.\d+)?)\s*(crores?|cr|lakhs?|lacs?|lpa|l\b|thousand|k\b)?"""
    )

    private val NEGATIVE = Regex(
        """(?i)\b(?:no|nope|none|nil|nothing|not\s+applicable|n/?a|don'?t|do\s+not|didn'?t|did\s+not|haven'?t|never|zero|skip)\b"""
    )
    private val ANNUAL = Regex("""(?i)\b(?:per\s+(?:year|annum)|a\s+year|yearly|annual(?:ly)?|p\.?\s*a\.?|/\s*(?:yr|year))\b|/\s*(?:yr|year)""")
    private val MONTHLY = Regex("""(?i)\b(?:per\s+month|a\s+month|monthly|p\.?\s*m\.?)\b|/\s*(?:mo|month)""")

    /** Removes section, form and year references so that only real amounts remain. */
    fun stripReferences(text: String): String =
        YEAR_REFERENCE.replace(FORM_REFERENCE.replace(SECTION_REFERENCE.replace(NAMED_SECTION.replace(text, " "), " "), " "), " ")

    /** The first rupee amount in the message, or 0 when there is none. */
    fun parseAmount(text: String): Long {
        val clean = stripReferences(text.replace(",", ""))
        for (match in AMOUNT.findAll(clean)) {
            val base = match.groupValues[1].toDoubleOrNull() ?: continue
            val unit = match.groupValues[2].lowercase()
            val multiplier = when {
                unit.startsWith("cr") -> 1_00_00_000.0
                unit.startsWith("lakh") || unit.startsWith("lac") || unit == "lpa" || unit == "l" -> 1_00_000.0
                unit == "k" || unit == "thousand" -> 1_000.0
                else -> 1.0
            }
            val value = Math.round(base * multiplier)
            if (value > 0L) return value
        }
        return 0L
    }

    /** True when the message is a no ("No home loan", "nil", "I don't pay rent"). */
    fun isNegative(text: String): Boolean = NEGATIVE.containsMatchIn(text)

    /** True when the amount is said to be per year rather than per month. */
    fun saysAnnual(text: String): Boolean = ANNUAL.containsMatchIn(text) && !MONTHLY.containsMatchIn(text)

    /** Monthly rent from a message that may give it per month or per year. */
    fun monthlyRent(text: String): Long {
        val amount = parseAmount(text)
        return if (saysAnnual(text)) Math.round(amount / 12.0) else amount
    }
}
