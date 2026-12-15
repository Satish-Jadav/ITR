package `in`.zerotax.core.taxengine.importer

/**
 * Reads Part A (TDS) of the Form 26AS text file that TRACES exports, where fields are separated
 * by "^". A deductor row is any row with a valid TAN followed by three amounts (paid or credited,
 * tax deducted, TDS deposited). The section comes from that deductor's transaction rows, such as
 * 192 for salary or 194A for bank interest. Rows that don't fit are skipped, never guessed.
 */
object Form26AsTextParser {
    private val TAN = Regex("[A-Z]{4}[0-9]{5}[A-Z]")
    private val AMOUNT = Regex("-?[0-9][0-9,]*(\\.[0-9]{1,2})?")
    private val SECTION = Regex("19[0-9][A-Z]{0,3}(\\([a-zA-Z]+\\))?(-[A-Z0-9]+)?|206C[A-Z]*")
    /** A part header such as "PART-I" or "PART-B". Only Part I (Part A in older files) holds TDS. */
    private val PART_HEADER = Regex("""^\s*\^?\s*PART[\s-]*([A-Z0-9]+)\b""", RegexOption.IGNORE_CASE)
    private val ASSESSMENT_YEAR = Regex("""Assessment\s+Year\s*\^?\s*(\d{4}-\d{2})""", RegexOption.IGNORE_CASE)

    data class DeductorTds(
        val deductorName: String,
        val tan: String,
        /** Section code as 26AS prints it, for example "192" or "194A"; blank when no row named one. */
        val section: String,
        val amountPaidOrCredited: Long,
        val taxDeducted: Long,
        val tdsDeposited: Long
    ) {
        val isSalary: Boolean get() = section == "192" || section.startsWith("192")
    }

    data class Form26AsTds(val assessmentYear: String?, val deductors: List<DeductorTds>) {
        val salaryTds: Long get() = deductors.filter { it.isSalary }.sumOf { it.tdsDeposited }
        val otherTds: List<DeductorTds> get() = deductors.filterNot { it.isSalary }
    }

    /** True when the text looks like a TRACES 26AS text export. */
    fun looksLike26As(text: String): Boolean =
        text.contains('^') && text.contains("26AS", ignoreCase = true) && TAN.containsMatchIn(text)

    fun parse(text: String): Form26AsTds {
        val ay = ASSESSMENT_YEAR.find(text)?.groupValues?.get(1)
        val deductors = mutableListOf<DeductorTds>()
        var current: DeductorTds? = null
        for (raw in text.lines()) {
            // Parts after Part I (15G/15H, TCS, refunds, SFT) are not TDS; stop at the first one.
            PART_HEADER.find(raw)?.let { if (it.groupValues[1].uppercase() !in setOf("I", "A")) return finish(ay, deductors, current) }
            val fields = raw.split('^').map { it.trim() }
            if (fields.size < 4) continue
            val tanIndex = fields.indexOfFirst { TAN.matches(it) }
            if (tanIndex > 0) {
                val amounts = fields.drop(tanIndex + 1).filter { it.isNotEmpty() }.take(3)
                if (amounts.size == 3 && amounts.all { AMOUNT.matches(it) }) {
                    current?.let(deductors::add)
                    current = DeductorTds(
                        deductorName = fields[tanIndex - 1],
                        tan = fields[tanIndex],
                        section = "",
                        amountPaidOrCredited = rupees(amounts[0]),
                        taxDeducted = rupees(amounts[1]),
                        tdsDeposited = rupees(amounts[2])
                    )
                    continue
                }
            }
            // A transaction row under the current deductor: pick up its section once.
            val c = current
            if (c != null && c.section.isEmpty()) {
                fields.firstOrNull { SECTION.matches(it) }?.let { current = c.copy(section = it) }
            }
        }
        return finish(ay, deductors, current)
    }

    private fun finish(ay: String?, deductors: List<DeductorTds>, last: DeductorTds?) =
        Form26AsTds(ay, deductors + listOfNotNull(last))

    private fun rupees(token: String): Long =
        token.replace(",", "").toBigDecimalOrNull()?.setScale(0, java.math.RoundingMode.HALF_UP)?.toLong() ?: 0L
}
