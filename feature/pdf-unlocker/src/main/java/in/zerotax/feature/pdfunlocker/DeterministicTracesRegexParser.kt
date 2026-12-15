package `in`.zerotax.feature.pdfunlocker

import `in`.zerotax.core.model.EmployerSalarySource
import `in`.zerotax.core.model.SourceKind

/**
 * Reads the text of a TRACES Form 16. Each figure is taken from the line that names it: the last
 * amount on that line (Form 16 prints the amount at the end, and for Chapter VI-A the deductible
 * amount comes after the gross one), or the first amount on the next line when the PDF split them.
 * Section and rule numbers such as 17(1), 10(13A) or [2(a)+2(b)] are never read as amounts.
 */
object DeterministicTracesRegexParser {
    private val TAN_REGEX = Regex("""TAN\s+of\s+the\s+Deductor\s*[\r\n:]*\s*([A-Z]{4}[0-9]{5}[A-Z])""", RegexOption.IGNORE_CASE)
    private val EMPLOYER_NAME_LABEL = Regex("""Name\s+and\s+address\s+of\s+the\s+(?:Employer|Deductor)[^\r\n]*""", RegexOption.IGNORE_CASE)

    /** An amount: not glued to letters, brackets or % on either side, so 17(1) and 2(a) don't count. */
    private val AMOUNT = Regex("""(?<![\w(\[./-])((?:\d{1,3}(?:,\d{2,3})+|\d+)(?:\.\d{1,2})?)(?![\w(\[\])%/-])""")

    private val GROSS_17_1 = Regex("""section\s+17\s*\(1\)""", RegexOption.IGNORE_CASE)
    private val PERKS_17_2 = Regex("""section\s+17\s*\(2\)""", RegexOption.IGNORE_CASE)
    private val PROFITS_17_3 = Regex("""section\s+17\s*\(3\)""", RegexOption.IGNORE_CASE)
    private val EXEMPT_10_TOTAL = Regex("""(?:total\s+amount\s+of\s+)?exemption\s+claimed\s+under\s+section\s+10\b""", RegexOption.IGNORE_CASE)
    private val HRA_10_13A = Regex("""10\s*\(13A\)|House\s+rent\s+allowance""", RegexOption.IGNORE_CASE)
    private val STD_DED_16IA = Regex("""16\s*\(ia\)""", RegexOption.IGNORE_CASE)
    private val PROF_TAX_16III = Regex("""16\s*\(iii\)""", RegexOption.IGNORE_CASE)
    private val NET_SALARY = Regex("""chargeable\s+under\s+the\s+head\s+["“']?Salaries""", RegexOption.IGNORE_CASE)
    private val TDS_TOTAL = Regex("""Total\s+Tax\s+Deposited|Total\s+tax\s+deducted""", RegexOption.IGNORE_CASE)
    private val SEC_80C = Regex("""\b80C\b(?!\s*C)""", RegexOption.IGNORE_CASE)
    private val SEC_80CCD1B = Regex("""80CCD\s*\(1B\)""", RegexOption.IGNORE_CASE)
    private val SEC_80CCD2 = Regex("""80CCD\s*\(2\)""", RegexOption.IGNORE_CASE)
    private val SEC_80D = Regex("""\b80D\b""", RegexOption.IGNORE_CASE)

    fun parseStandardTracesForm16(fullText: String): Result<EmployerSalarySource> {
        val tan = TAN_REGEX.find(fullText)?.groupValues?.get(1)?.uppercase()
            ?: return Result.failure(IllegalArgumentException("Not a standard TRACES Form 16: Deductor TAN missing"))
        val lines = fullText.lines()

        val gross = amountFor(lines, GROSS_17_1) + amountFor(lines, PERKS_17_2) + amountFor(lines, PROFITS_17_3)
        val hra = amountFor(lines, HRA_10_13A)
        val sec10 = amountFor(lines, EXEMPT_10_TOTAL).takeIf { it > 0L } ?: hra
        val sec16 = amountFor(lines, STD_DED_16IA) + amountFor(lines, PROF_TAX_16III)

        return Result.success(
            EmployerSalarySource(
                employerTan = tan,
                // Left blank when it can't be read, so the app asks rather than inventing one.
                employerName = employerName(lines),
                source = SourceKind.FORM_16,
                grossSalary = gross,
                sec10Exemptions = sec10,
                sec16DeductionsClaimedInDoc = sec16,
                netTaxableSalaryInDoc = amountFor(lines, NET_SALARY),
                tdsReported = amountFor(lines, TDS_TOTAL),
                sec80C = amountFor(lines, SEC_80C),
                sec80CCD1B = amountFor(lines, SEC_80CCD1B),
                sec80CCD2EmployerNps = amountFor(lines, SEC_80CCD2),
                sec80D = amountFor(lines, SEC_80D),
                exemptHra10_13A = hra
            )
        )
    }

    /** Professional tax under 16(iii) on its own, for the return's deduction line. */
    fun professionalTax(fullText: String): Long = amountFor(fullText.lines(), PROF_TAX_16III)

    internal fun amountFor(lines: List<String>, label: Regex): Long {
        for ((i, line) in lines.withIndex()) {
            val m = label.find(line) ?: continue
            val after = line.substring(m.range.last + 1)
            AMOUNT.findAll(after).lastOrNull()?.let { return toRupees(it.groupValues[1]) }
            val next = lines.drop(i + 1).firstOrNull { it.isNotBlank() } ?: continue
            if (Regex("""^\s*[^A-Za-z]*\d""").containsMatchIn(next)) {
                AMOUNT.find(next)?.let { return toRupees(it.groupValues[1]) }
            }
        }
        return 0L
    }

    private fun employerName(lines: List<String>): String {
        val i = lines.indexOfFirst { EMPLOYER_NAME_LABEL.containsMatchIn(it) }
        if (i < 0) return ""
        val sameLine = EMPLOYER_NAME_LABEL.find(lines[i])!!.let { lines[i].substring(it.range.last + 1) }
            .trim().trimStart(':').trim()
        val candidate = sameLine.ifBlank { lines.drop(i + 1).firstOrNull { it.isNotBlank() }.orEmpty() }
        // Employer and employee columns sit side by side; keep the first column only.
        return candidate.split(Regex("""\s{2,}|\t""")).first().trim().trimEnd(',')
            .takeIf { it.length in 2..100 && !it.contains("Employee", ignoreCase = true) }.orEmpty()
    }

    private fun toRupees(token: String): Long = token.replace(",", "").substringBefore(".").toLongOrNull() ?: 0L
}
