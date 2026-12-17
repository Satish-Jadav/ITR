package `in`.zerotax.core.taxengine.compiler.official

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.roundToLong

/** ITR-4 (Sugam): everything ITR-1 holds plus presumptive business or professional income. */
data class OfficialItr4Input(
    val base: OfficialItr1Input,
    val business44AD: Presumptive44AD? = null,
    val profession44ADA: Presumptive44ADA? = null,
    /** Old regime for business income needs Form 10-IEA filed for this year. */
    val form10IeaThisYear: Form10IeaFiling? = null,
    /** True when Form 10-IEA was filed for an earlier year. That history is not handled here yet. */
    val filedForm10IeaInEarlierYear: Boolean = false,
    val gstTurnover: List<GstinTurnover> = emptyList(),
    val financials: BusinessFinancials? = null
)

data class Presumptive44AD(
    val businessName: String,
    /** Nature-of-business code from the schema's 44AD list, for example "09028". */
    val businessCode: String,
    val receiptsByBankOrDigital: Long,
    val receiptsInCashOrOther: Long,
    /** Profit the taxpayer declares; it cannot be below 6% of bank receipts plus 8% of the rest. */
    val declaredProfit: Long? = null
)

data class Presumptive44ADA(
    val professionName: String,
    /** Nature-of-profession code from the schema's 44ADA list, for example "14001" (software development). */
    val professionCode: String,
    val receiptsByBankOrDigital: Long,
    val receiptsInCashOrOther: Long,
    /** Profit the taxpayer declares; it cannot be below 50% of gross receipts. */
    val declaredProfit: Long? = null
)

data class Form10IeaFiling(val filingDate: String, val acknowledgementNo: Long)

data class GstinTurnover(val gstin: String, val turnover: Long)

data class BusinessFinancials(
    val ownCapital: Long = 0L,
    val securedLoans: Long = 0L,
    val unsecuredLoans: Long = 0L,
    val advances: Long = 0L,
    val sundryCreditors: Long = 0L,
    val otherCurrentLiabilities: Long = 0L,
    val fixedAssets: Long = 0L,
    val inventories: Long = 0L,
    val sundryDebtors: Long = 0L,
    val bankBalance: Long = 0L,
    val cashInHand: Long = 0L,
    val loansAndAdvances: Long = 0L,
    val otherAssets: Long = 0L
)

/**
 * Builds ITR-4 for AY 2026-27 in the official CBDT JSON shape (schema ITR-4_2026_Main_V1.1).
 * Salary, house property, other sources, deductions and tax follow [OfficialItr1Compiler];
 * this adds the presumptive income under 44AD and 44ADA with their legal minimums and limits.
 */
object OfficialItr4Compiler {
    const val SCHEMA_FILE = "ITR-4_2026_Main_V1.1.json"
    private val DATE = Regex("[12]\\d{3}-(0[1-9]|1[0-2])-(0[1-9]|[12]\\d|3[01])")

    fun compile(input: OfficialItr4Input): OfficialReturnResult {
        val extraMissing = mutableListOf<String>()
        val extraNotEligible = mutableListOf<String>()
        val extraWarnings = mutableListOf<String>()

        val ad = input.business44AD?.let { compute44AD(it, extraNotEligible, extraWarnings) }
        val ada = input.profession44ADA?.let { compute44ADA(it, extraNotEligible, extraWarnings) }
        if (ad == null && ada == null) extraNotEligible += "No presumptive business or professional income, so ITR-1 fits better."
        val businessIncome = (ad?.income ?: 0L) + (ada?.income ?: 0L)

        val oldRegime = input.base.optOutOfNewRegime
        if (input.filedForm10IeaInEarlierYear) {
            extraNotEligible += "Form 10-IEA was filed for an earlier year; that choice needs to be entered on the portal."
        }
        if (oldRegime && input.form10IeaThisYear?.let { DATE.matches(it.filingDate) && it.acknowledgementNo in 100000000000000L..999999999999999L } != true) {
            extraMissing += "Form 10-IEA filing date and 15-digit acknowledgement number (needed for the old regime with business income)"
        }

        val core = OfficialItr1Compiler.buildCore(input.base, businessIncome, higherForm = "ITR-3", dueDate = Ay2026FilingCalendar.ITR4_DUE_DATE)
        val missing = core.result.missing + extraMissing
        val notEligible = core.result.notEligible + extraNotEligible
        val warnings = core.result.warnings + extraWarnings
        val itr1 = core.form
        if (itr1 == null || missing.isNotEmpty() || notEligible.isNotEmpty()) {
            return OfficialReturnResult(null, missing, notEligible, warnings, core.result.figures)
        }

        val itr4 = JSONObject()
        itr4.put("CreationInfo", itr1.getJSONObject("CreationInfo"))
        itr4.put("Form_ITR4", JSONObject()
            .put("FormName", "ITR-4")
            .put("Description", "For Individuals, HUFs and Firms having presumptive business income")
            .put("AssessmentYear", "2026")
            .put("SchemaVer", "Ver1.0")
            .put("FormVer", "Ver1.0"))
        itr4.put("PersonalInfo", itr1.getJSONObject("PersonalInfo").put("Status", "I"))

        // Filing section, revision details and due date come from the ITR-1 build.
        val core1Filing = itr1.getJSONObject("FilingStatus")
        val filing = JSONObject()
            .put("ReturnFileSec", core1Filing.getInt("ReturnFileSec"))
            .put("Form10IEAEarlierAYOldRegime", "N")
        if (core1Filing.has("ReceiptNo")) {
            filing.put("ReceiptNo", core1Filing.getString("ReceiptNo"))
                .put("OrigRetFiledDate", core1Filing.getString("OrigRetFiledDate"))
        }
        filing.put("AsseseeRepFlg", "N")
            .put("ItrFilingDueDate", core1Filing.getString("ItrFilingDueDate"))
        if (oldRegime) {
            val f = input.form10IeaThisYear!!
            filing.put("F10IEACurrAYOldRegime", "Y")
                .put("F10IEADateCurrAYOldTax", f.filingDate)
                .put("F10IEAAckNoCurrAYOldTax", f.acknowledgementNo)
        }
        itr4.put("FilingStatus", filing)

        val incomeDed = itr1.getJSONObject("ITR1_IncomeDeductions")
        val deductions = JSONObject().put("IncomeFromBusinessProf", businessIncome)
        incomeDed.keys().forEach { key ->
            when (key) {
                "ExemptIncAgriOthUs10" -> Unit // not part of ITR-4
                "EntertainmentAlw16ii" -> deductions.put("EntertainmntalwncUs16ii", incomeDed.get(key))
                else -> deductions.put(key, incomeDed.get(key))
            }
        }
        if (!deductions.has("TotalIncomeChargeableUnHP")) deductions.put("TotalIncomeChargeableUnHP", 0)
        // ITR-4 has no 80GGA row.
        deductions.getJSONObject("UsrDeductUndChapVIA").remove("Section80GGA")
        deductions.getJSONObject("DeductUndChapVIA").remove("Section80GGA")
        itr4.put("IncomeDeductions", deductions)
        // ITR-4's tax computation has no TotalIntrstPay row.
        itr4.put("TaxComputation", itr1.getJSONObject("ITR1_TaxComputation").also { it.remove("TotalIntrstPay") })
        itr4.put("TaxPaid", itr1.getJSONObject("TaxPaid"))
        itr4.put("Refund", itr1.getJSONObject("Refund"))
        listOf("Schedule80C", "Schedule80D", "Schedule80E", "TDSonSalaries", "LTCG112A").forEach { key ->
            if (itr1.has(key)) itr4.put(key, itr1.getJSONObject(key))
        }
        if (itr1.has("TaxPayments")) {
            val p = itr1.getJSONObject("TaxPayments")
            itr4.put("ScheduleIT", JSONObject().put("TaxPayment", p.getJSONArray("TaxPayment")).put("TotalTaxPayments", p.getLong("TotalTaxPayments")))
        }
        if (input.base.tdsOtherThanSalary.isNotEmpty()) {
            itr4.put("TDSonOthThanSals", JSONObject()
                .put("TDSonOthThanSalDtls", JSONArray(input.base.tdsOtherThanSalary.map {
                    JSONObject()
                        .put("TANOfDeductor", it.deductorTan)
                        .put("TDSDeducted", it.tdsDeducted)
                        .put("TDSSection", it.sectionCode)
                        .put("TDSClaimed", it.tdsClaimedThisYear)
                        .put("GrossAmount", it.amountPaid)
                        .put("HeadOfIncome", if (it.sectionCode in setOf("94J-A", "94J-B", "94C", "4H", "94O", "94M")) "BP" else "OS")
                        .put("TDSCreditCarriedFwd", max(0L, it.tdsDeducted - it.tdsClaimedThisYear))
                }))
                .put("TotalTDSonOthThanSals", input.base.tdsOtherThanSalary.sumOf { it.tdsClaimedThisYear }))
        }
        itr4.put("ScheduleBP", scheduleBp(input, ad, ada))
        itr4.put("Verification", itr1.getJSONObject("Verification"))

        val json = JSONObject().put("ITR", JSONObject().put("ITR4", itr4)).toString(2)
        return OfficialReturnResult(json, missing, notEligible, warnings, core.result.figures)
    }

    internal data class ADComputation(val src: Presumptive44AD, val turnover: Long, val sixPercent: Long, val eightPercent: Long, val income: Long)
    internal data class ADAComputation(val src: Presumptive44ADA, val receipts: Long, val income: Long)

    private fun compute44AD(b: Presumptive44AD, notEligible: MutableList<String>, warnings: MutableList<String>): ADComputation {
        val bank = max(0L, b.receiptsByBankOrDigital)
        val cash = max(0L, b.receiptsInCashOrOther)
        val turnover = bank + cash
        // ₹3 crore when cash receipts are at most 5% of turnover; ₹2 crore otherwise.
        val limit = if (cash * 20 <= turnover) 3_00_00_000L else 2_00_00_000L
        if (turnover > limit) notEligible += "Turnover is above the ₹${limit / 1_00_00_000} crore limit for 44AD, so ITR-3 is needed."
        val six = (bank * 0.06).roundToLong()
        val eight = (cash * 0.08).roundToLong()
        val minimum = six + eight
        val declared = b.declaredProfit ?: minimum
        if (declared < minimum) {
            notEligible += "Declared profit is below 6% or 8% of turnover; that needs ITR-3 with books and a tax audit."
        }
        return ADComputation(b, turnover, six, eight, max(declared, minimum))
    }

    private fun compute44ADA(p: Presumptive44ADA, notEligible: MutableList<String>, warnings: MutableList<String>): ADAComputation {
        val bank = max(0L, p.receiptsByBankOrDigital)
        val cash = max(0L, p.receiptsInCashOrOther)
        val receipts = bank + cash
        val limit = if (cash * 20 <= receipts) 75_00_000L else 50_00_000L
        if (receipts > limit) notEligible += "Gross receipts are above the ₹${limit / 1_00_000} lakh limit for 44ADA, so ITR-3 is needed."
        val minimum = (receipts * 0.50).roundToLong()
        val declared = p.declaredProfit ?: minimum
        if (declared < minimum) notEligible += "Declared profit is below 50% of receipts; that needs ITR-3 with books and a tax audit."
        return ADAComputation(p, receipts, max(declared, minimum))
    }

    private fun scheduleBp(input: OfficialItr4Input, ad: ADComputation?, ada: ADAComputation?): JSONObject {
        val bp = JSONObject()
        if (ad != null) {
            bp.put("NatOfBus44AD", JSONArray().put(JSONObject().put("NameOfBusiness", ad.src.businessName.take(75)).put("CodeAD", ad.src.businessCode)))
            bp.put("PersumptiveInc44AD", JSONObject()
                .put("GrsTotalTrnOver", ad.turnover)
                .put("GrsTrnOverBank", ad.src.receiptsByBankOrDigital)
                .put("GrsTrnOverAnyOthMode", ad.src.receiptsInCashOrOther)
                .put("PersumptiveInc44AD6Per", ad.sixPercent)
                .put("PersumptiveInc44AD8Per", ad.eightPercent)
                .put("TotPersumptiveInc44AD", ad.income))
        }
        if (ada != null) {
            bp.put("NatOfBus44ADA", JSONArray().put(JSONObject().put("NameOfBusiness", ada.src.professionName.take(75)).put("CodeADA", ada.src.professionCode)))
            bp.put("PersumptiveInc44ADA", JSONObject()
                .put("GrsReceipt", ada.receipts)
                .put("GrsTrnOverBank44ADA", ada.src.receiptsByBankOrDigital)
                .put("GrsTrnOverAnyOthMode44ADA", ada.src.receiptsInCashOrOther)
                .put("TotPersumptiveInc44ADA", ada.income))
        }
        if (input.gstTurnover.isNotEmpty()) {
            bp.put("TurnoverGrsRcptForGSTIN", JSONArray(input.gstTurnover.map {
                JSONObject().put("GSTINNo", it.gstin).put("AmtTurnGrossRcptGSTIN", it.turnover)
            }))
            bp.put("TotalTurnoverGrsRcptGSTIN", input.gstTurnover.sumOf { it.turnover })
        }
        input.financials?.let { f ->
            val liabilities = f.ownCapital + f.securedLoans + f.unsecuredLoans + f.advances + f.sundryCreditors + f.otherCurrentLiabilities
            val assets = f.fixedAssets + f.inventories + f.sundryDebtors + f.bankBalance + f.cashInHand + f.loansAndAdvances + f.otherAssets
            bp.put("FinanclPartclrOfBusiness", JSONObject()
                .put("PartnerMemberOwnCapital", f.ownCapital).put("SecuredLoans", f.securedLoans)
                .put("UnSecuredLoans", f.unsecuredLoans).put("Advances", f.advances)
                .put("SundryCreditors", f.sundryCreditors).put("OthrCurrLiab", f.otherCurrentLiabilities)
                .put("TotCapLiabilities", liabilities).put("FixedAssets", f.fixedAssets)
                .put("Inventories", f.inventories).put("SundryDebtors", f.sundryDebtors)
                .put("BalWithBanks", f.bankBalance).put("CashInHand", f.cashInHand)
                .put("LoansAndAdvances", f.loansAndAdvances).put("OtherAssets", f.otherAssets)
                .put("TotalAssets", assets))
        }
        return bp
    }
}
