package `in`.zerotax.core.taxengine.compiler.official

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/** Outcome of building an official return file. [json] is null when something required is missing. */
data class OfficialReturnResult(
    val json: String?,
    val missing: List<String>,
    val notEligible: List<String>,
    val warnings: List<String>,
    val figures: Itr1Figures?
) {
    val isReady: Boolean get() = json != null
}

data class Itr1Figures(
    val grossSalary: Long,
    val incomeFromSalary: Long,
    val incomeFromHouseProperty: Long,
    val incomeFromOtherSources: Long,
    val grossTotalIncome: Long,
    val chapterViaDeductions: Long,
    val totalIncome: Long,
    val taxOnTotalIncome: Long,
    val rebate87A: Long,
    val cess: Long,
    val netTaxLiability: Long,
    val lateFee234F: Long,
    val totalTaxAndInterest: Long,
    val taxesPaid: Long,
    val balancePayable: Long,
    val refundDue: Long,
    val interest234A: Long = 0L,
    val interest234B: Long = 0L,
    val interest234C: Long = 0L,
    val fee234I: Long = 0L,
    /** The section the return is filed under. */
    val filingSection: ReturnFiledSection = ReturnFiledSection.ON_OR_BEFORE_DUE_DATE_139_1
)

/**
 * Builds ITR-1 (Sahaj) for AY 2026-27 in the official CBDT JSON shape (schema
 * ITR-1_2026_Main_V1.1). It computes every figure itself from [OfficialItr1Input] and applies the
 * legal limits of the chosen regime. It never fills in a value the taxpayer did not give: when a
 * required detail is missing, the result lists it and carries no JSON.
 *
 * The file only becomes uploadable on the e-Filing portal when [SoftwareIdentity.softwareId] is a
 * software ID that the Income Tax Department registered for this app. Filing, e-verification and
 * the declaration stay with the taxpayer.
 */
object OfficialItr1Compiler {
    const val SCHEMA_FILE = "ITR-1_2026_Main_V1.1.json"
    private const val MAX_ITR1_TOTAL_INCOME = 50_00_000L
    private const val LTCG_112A_ITR1_LIMIT = 1_25_000L
    private val PAN = Regex("[A-Z]{5}[0-9]{4}[A-Z]")
    private val DATE = Regex("[12]\\d{3}-(0[1-9]|1[0-2])-(0[1-9]|[12]\\d|3[01])")
    private val SOFTWARE_ID = Regex("SW[0-9]{8}")
    private val IFSC = Regex("[A-Z]{4}0[A-Z0-9]{6}")
    private val ACK_NO = Regex("[0-9]{15}")
    private val EMAIL = Regex("[.a-zA-Z0-9_\\-]+@[a-zA-Z0-9_\\-]+([a-zA-Z0-9_\\-]*\\.[a-zA-Z0-9_\\-]+)+")

    /** HRA, LTA and the other personal allowances are not exempt under the new regime (115BAC). */
    private val NEW_REGIME_ALLOWED_EXEMPTIONS = setOf(
        "10(10)", "10(10A)", "10(10AA)", "10(10B)(i)", "10(10B)(ii)", "10(10C)", "10(10CC)",
        "10(14)(i)(115BAC)", "10(14)(ii)(115BAC)", "10(6)", "10(7)", "EIC", "10(17)"
    )

    fun compile(input: OfficialItr1Input): OfficialReturnResult {
        val core = buildCore(input, businessIncome = 0L, higherForm = "ITR-2", dueDate = Ay2026FilingCalendar.ITR1_DUE_DATE)
        val json = core.form?.let { JSONObject().put("ITR", JSONObject().put("ITR1", it)).toString(2) }
        return core.result.copy(json = json)
    }

    /** The return built in ITR-1's layout. ITR-4 reuses it and adds Schedule BP. */
    internal class CoreBuild(val result: OfficialReturnResult, val form: JSONObject?)

    internal fun buildCore(input: OfficialItr1Input, businessIncome: Long, higherForm: String, dueDate: java.time.LocalDate): CoreBuild {
        val missing = mutableListOf<String>()
        val notEligible = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        checkRequired(input, missing)

        val oldRegime = input.optOutOfNewRegime
        val age = TaxAge.fromDob(input.dateOfBirth)

        // Salary
        val grossSalary = input.salaries.sumOf { it.salary17_1 + it.perquisites17_2 + it.profitsInLieu17_3 }
        val allowedExemptions = input.exemptAllowances.filter { oldRegime || it.natureCode in NEW_REGIME_ALLOWED_EXEMPTIONS }
        input.exemptAllowances.filterNot { it in allowedExemptions }.forEach {
            warnings += "Exemption ${it.natureCode} is not allowed under the new regime, so it was left out."
        }
        val exemptTotal = min(allowedExemptions.sumOf { max(0L, it.amount) }, grossSalary)
        val netSalary = grossSalary - exemptTotal
        val standardDeduction = min(netSalary, if (oldRegime) 50_000L else 75_000L)
        val professionalTax = if (oldRegime) min(max(0L, input.professionalTax), 5_000L) else 0L
        val deduction16 = min(netSalary, standardDeduction + professionalTax)
        val incomeFromSalary = netSalary - deduction16

        // House property
        val hp = input.houseProperty
        val hpComputation = hp?.let { computeHouseProperty(it, oldRegime) }
        val incomeFromHp = hpComputation?.income ?: 0L

        // Other sources
        val familyPensionDeduction = min((input.familyPension / 3.0).roundToLong(), if (oldRegime) 15_000L else 25_000L)
        val otherItems = input.otherSources.filter { it.amount > 0 } +
            (if (input.familyPension > 0) listOf(OtherSourceItem("FAP", input.familyPension)) else emptyList())
        val incomeOthSrc = max(0L, otherItems.sumOf { it.amount } - familyPensionDeduction)

        val grossTotalIncome = incomeFromSalary + incomeFromHp + incomeOthSrc + businessIncome
        val ltcg = input.ltcg112A?.gain ?: 0L
        if (ltcg > LTCG_112A_ITR1_LIMIT) notEligible += "Long-term gains under 112A are above ₹1.25 lakh, so $higherForm is needed."

        // Chapter VI-A
        val via = computeChapterVia(input, oldRegime, age, grossTotalIncome, warnings)

        val totalIncome = roundTo10(max(0L, grossTotalIncome - via.total) + ltcg)
        if (totalIncome > MAX_ITR1_TOTAL_INCOME) notEligible += "Total income is above ₹50 lakh, so $higherForm is needed."

        // Tax: the 112A gain within ₹1.25 lakh is exempt, so slab tax runs on the rest.
        val slabIncome = max(0L, totalIncome - ltcg)
        val slabTax = if (oldRegime) oldRegimeSlabTax(slabIncome, age) else newRegimeSlabTax(slabIncome)
        val rebate = if (oldRegime) {
            if (totalIncome <= 5_00_000L) min(slabTax, 12_500L) else 0L
        } else {
            when {
                totalIncome <= 12_00_000L -> min(slabTax, 60_000L)
                // Marginal relief: tax above ₹12 lakh never exceeds the income above ₹12 lakh.
                slabTax > totalIncome - 12_00_000L -> min(60_000L, slabTax - (totalIncome - 12_00_000L))
                else -> 0L
            }
        }
        val taxAfterRebate = slabTax - rebate
        val cess = (taxAfterRebate * 0.04).roundToLong()
        val grossTaxLiability = taxAfterRebate + cess
        val section89 = min(max(0L, input.section89Relief), grossTaxLiability)
        val netTaxLiability = grossTaxLiability - section89

        val tdsSalary = input.tdsOnSalary.sumOf { it.tds }
        val tdsOther = input.tdsOtherThanSalary.sumOf { it.tdsClaimedThisYear }
        val advanceTax = input.advanceTaxChallans.sumOf { it.amount }
        val selfAssessment = input.selfAssessmentChallans.sumOf { it.amount }
        val taxesPaid = tdsSalary + tdsOther + input.tcsTotal + advanceTax + selfAssessment

        // Filing section, fees and interest. With a filing date the compiler decides them itself.
        val filingDate = input.filingDate?.let { ReturnFilingWindow.parseDate(it) }
        if (input.filingDate != null && filingDate == null) missing += "The date you are filing on"
        val timing = filingDate?.let { ReturnFilingWindow.decide(dueDate, it, input.originalReturn) }
        timing?.blockedReason?.let { notEligible += it }
        val section = timing?.section
            ?: if (input.originalReturn != null) ReturnFiledSection.REVISED_139_5 else input.returnFiledSection
        val originalDate = input.originalReturn?.let { ReturnFilingWindow.parseDate(it.filedOn) }
        if (section == ReturnFiledSection.REVISED_139_5) {
            val original = input.originalReturn
            if (original == null || !ACK_NO.matches(original.acknowledgementNo.trim())) {
                missing += "The 15-digit acknowledgement number of the return you are revising"
            }
            if (original == null || originalDate == null) missing += "The date the return you are revising was filed"
        }
        val lateFeeApplies = timing?.lateFeeApplies ?: (section == ReturnFiledSection.BELATED_139_4)
        val lateFee = lateFee234F(lateFeeApplies, totalIncome, oldRegime, age)
        val fee234I = if (timing?.revisionFeeApplies == true) (if (totalIncome <= 5_00_000L) 1_000L else 5_000L) else 0L
        val interest = if (timing != null) {
            val advance = datedPayments(input.advanceTaxChallans, missing)
            val selfPaid = datedPayments(input.selfAssessmentChallans, missing)
            Section234Calculator.compute(Section234Input(
                taxLiability = netTaxLiability,
                tdsAndTcs = tdsSalary + tdsOther + input.tcsTotal,
                advanceTaxPayments = advance,
                selfAssessmentPayments = selfPaid,
                dueDate = dueDate,
                // A revision replaces a return already furnished, so 234A stops at the original's date.
                returnDate = if (section == ReturnFiledSection.REVISED_139_5 && originalDate != null) originalDate else timing.filingDate,
                interest234BUntil = timing.filingDate,
                presumptiveIncome = businessIncome > 0L,
                noAdvanceTaxLiability = age.isSenior && businessIncome == 0L
            ))
        } else {
            Section234Interest(input.interest234A, input.interest234B, input.interest234C)
        }
        val interestTotal = interest.total + lateFee + fee234I
        val totalTaxAndInterest = netTaxLiability + interestTotal

        val balancePayable = roundTo10(max(0L, totalTaxAndInterest - taxesPaid))
        val refundDue = roundTo10(max(0L, taxesPaid - totalTaxAndInterest))
        if (timing != null && balancePayable > 0L) {
            warnings += "₹$balancePayable is still payable. Pay it as self-assessment tax (challan 280) before you upload, then add the challan here so the return shows it paid."
        }
        if (timing != null && lateFee > 0L) {
            warnings += "Filed after the due date, so the return includes the ₹$lateFee late filing fee under section 234F."
        }

        val figures = Itr1Figures(
            grossSalary, incomeFromSalary, incomeFromHp, incomeOthSrc, grossTotalIncome, via.total, totalIncome,
            slabTax, rebate, cess, netTaxLiability, lateFee, totalTaxAndInterest, taxesPaid, balancePayable, refundDue,
            interest.interest234A, interest.interest234B, interest.interest234C, fee234I, section
        )
        if (missing.isNotEmpty() || notEligible.isNotEmpty()) {
            return CoreBuild(OfficialReturnResult(null, missing, notEligible, warnings, figures), null)
        }

        val itr1 = JSONObject()
        itr1.put("CreationInfo", creationInfo(input.software))
        itr1.put("Form_ITR1", JSONObject()
            .put("FormName", "ITR-1")
            .put("Description", "For Indls having Income from Salary, Pension, family pension and Interest")
            .put("AssessmentYear", "2026")
            .put("SchemaVer", "Ver1.0")
            .put("FormVer", "Ver1.0"))
        itr1.put("PersonalInfo", personalInfo(input))
        val filingStatus = JSONObject()
            .put("ReturnFileSec", section.code)
            .put("OptOutNewTaxRegime", if (oldRegime) "Y" else "N")
        if (section == ReturnFiledSection.REVISED_139_5 && input.originalReturn != null && originalDate != null) {
            filingStatus.put("ReceiptNo", input.originalReturn.acknowledgementNo.trim())
                .put("OrigRetFiledDate", originalDate.toString())
        }
        filingStatus.put("AsseseeRepFlg", "N").put("ItrFilingDueDate", dueDate.toString())
        itr1.put("FilingStatus", filingStatus)

        val incomeDed = JSONObject()
            .put("GrossSalary", grossSalary)
            .put("Salary", input.salaries.sumOf { it.salary17_1 })
            .put("PerquisitesValue", input.salaries.sumOf { it.perquisites17_2 })
            .put("ProfitsInSalary", input.salaries.sumOf { it.profitsInLieu17_3 })
            .put("AllwncExemptUs10", JSONObject()
                .put("AllwncExemptUs10Dtls", JSONArray(allowedExemptions.filter { it.amount > 0 }.map {
                    JSONObject().put("SalNatureDesc", it.natureCode).put("SalOthAmount", it.amount)
                }))
                .put("TotalAllwncExemptUs10", exemptTotal))
            .put("NetSalary", netSalary)
            .put("DeductionUs16", deduction16)
            .put("DeductionUs16ia", standardDeduction)
            .put("EntertainmentAlw16ii", 0)
            .put("ProfessionalTaxUs16iii", professionalTax)
            .put("IncomeFromSal", incomeFromSalary)
        if (hp != null && hpComputation != null) {
            incomeDed.put("PropertyDetails", JSONArray().put(propertyDetails(hp, hpComputation)))
            incomeDed.put("TotalIncomeChargeableUnHP", incomeFromHp)
        }
        incomeDed.put("IncomeOthSrc", incomeOthSrc)
        if (otherItems.isNotEmpty()) {
            incomeDed.put("OthersInc", JSONObject().put("OthersIncDtlsOthSrc", JSONArray(otherItems.map { item ->
                JSONObject().put("OthSrcNatureDesc", item.natureCode).put("OthSrcOthAmount", item.amount).also { o ->
                    if (item.natureCode == "OTH") o.put("OthSrcOthNatOfInc", item.description ?: "Other income")
                }
            })))
        }
        incomeDed.put("DeductionUs57iia", familyPensionDeduction)
        incomeDed.put("GrossTotIncome", grossTotalIncome)
        incomeDed.put("GrossTotIncomeIncLTCG112A", grossTotalIncome + ltcg)
        incomeDed.put("UsrDeductUndChapVIA", via.claimedJson(includeEeaEeb = false))
        incomeDed.put("DeductUndChapVIA", via.allowedJson())
        incomeDed.put("TotalIncome", totalIncome)
        incomeDed.put("ExemptIncAgriOthUs10", JSONObject().put("ExemptIncAgriOthUs10Total", 0))
        itr1.put("ITR1_IncomeDeductions", incomeDed)

        itr1.put("ITR1_TaxComputation", JSONObject()
            .put("TotalTaxPayable", slabTax)
            .put("Rebate87A", rebate)
            .put("TaxPayableOnRebate", taxAfterRebate)
            .put("EducationCess", cess)
            .put("GrossTaxLiability", grossTaxLiability)
            .put("Section89", section89)
            .put("NetTaxLiability", netTaxLiability)
            .put("TotalIntrstPay", interestTotal)
            .put("IntrstPay", JSONObject()
                .put("IntrstPayUs234A", interest.interest234A)
                .put("IntrstPayUs234B", interest.interest234B)
                .put("IntrstPayUs234C", interest.interest234C)
                .put("LateFilingFee234F", lateFee)
                .also { if (fee234I > 0L) it.put("FeeFurnish234I", fee234I) })
            .put("TotTaxPlusIntrstPay", totalTaxAndInterest))

        itr1.put("TaxPaid", JSONObject()
            .put("TaxesPaid", JSONObject()
                .put("AdvanceTax", advanceTax)
                .put("TDS", tdsSalary + tdsOther)
                .put("TCS", input.tcsTotal)
                .put("SelfAssessmentTax", selfAssessment)
                .put("TotalTaxesPaid", taxesPaid))
            .put("BalTaxPayable", balancePayable))

        itr1.put("Refund", JSONObject()
            .put("RefundDue", refundDue)
            .put("BankAccountDtls", JSONObject().put("AddtnlBankDetails", JSONArray(input.bankAccounts.map {
                JSONObject()
                    .put("IFSCCode", it.ifsc)
                    .put("BankName", it.bankName)
                    .put("BankAccountNo", it.accountNo)
                    .put("AccountType", it.accountType)
                    .put("UseForRefund", it.useForRefund.toString())
            }))))

        via.schedules(input, age).forEach { (key, value) -> itr1.put(key, value) }

        if (input.tdsOnSalary.isNotEmpty()) {
            itr1.put("TDSonSalaries", JSONObject()
                .put("TDSonSalary", JSONArray(input.tdsOnSalary.map {
                    JSONObject()
                        .put("EmployerOrDeductorOrCollectDetl", JSONObject()
                            .put("TAN", it.employerTan).put("EmployerOrDeductorOrCollecterName", it.employerName))
                        .put("IncChrgSal", it.incomeChargeable)
                        .put("TotalTDSSal", it.tds)
                }))
                .put("TotalTDSonSalaries", tdsSalary))
        }
        if (input.tdsOtherThanSalary.isNotEmpty()) {
            itr1.put("TDSonOthThanSals", JSONObject()
                .put("TDSonOthThanSal", JSONArray(input.tdsOtherThanSalary.map {
                    JSONObject()
                        .put("EmployerOrDeductorOrCollectDetl", JSONObject()
                            .put("TAN", it.deductorTan).put("EmployerOrDeductorOrCollecterName", it.deductorName))
                        .put("TDSSection", it.sectionCode)
                        .put("AmtForTaxDeduct", it.amountPaid)
                        .put("DeductedYr", it.deductedYear)
                        .put("TotTDSOnAmtPaid", it.tdsDeducted)
                        .put("ClaimOutOfTotTDSOnAmtPaid", it.tdsClaimedThisYear)
                }))
                .put("TotalTDSonOthThanSals", tdsOther))
        }
        val challans = input.advanceTaxChallans + input.selfAssessmentChallans
        if (challans.isNotEmpty()) {
            itr1.put("TaxPayments", JSONObject()
                .put("TaxPayment", JSONArray(challans.map {
                    JSONObject().put("BSRCode", it.bsrCode).put("DateDep", it.dateDeposited)
                        .put("SrlNoOfChaln", it.challanSerialNo).put("Amt", it.amount)
                }))
                .put("TotalTaxPayments", challans.sumOf { it.amount }))
        }
        input.ltcg112A?.let {
            itr1.put("LTCG112A", JSONObject()
                .put("TotSaleCnsdrn", it.saleConsideration)
                .put("TotCstAcqisn", it.costOfAcquisition)
                .put("LongCap112A", it.gain))
        }
        itr1.put("Verification", JSONObject()
            .put("Declaration", JSONObject()
                .put("AssesseeVerName", input.verification.name)
                .put("FatherName", input.verification.fatherName)
                .put("AssesseeVerPAN", input.verification.pan))
            .put("Capacity", if (input.verification.capacitySelf) "S" else "R")
            .put("Place", input.verification.place))

        return CoreBuild(OfficialReturnResult(null, missing, notEligible, warnings, figures), itr1)
    }

    private fun checkRequired(input: OfficialItr1Input, missing: MutableList<String>) {
        if (!SOFTWARE_ID.matches(input.software.softwareId)) {
            missing += "A software ID registered with the Income Tax Department (SW followed by 8 digits)"
        }
        if (!DATE.matches(input.software.jsonCreationDate)) missing += "File creation date"
        if (!PAN.matches(input.pan)) missing += "PAN"
        if (input.surnameOrOrgName.isBlank()) missing += "Surname"
        if (!DATE.matches(input.dateOfBirth)) missing += "Date of birth"
        if (input.aadhaar != null && !Regex("[0-9]{12}").matches(input.aadhaar)) missing += "A 12-digit Aadhaar number"
        with(input.address) {
            if (flatOrDoorNo.isBlank()) missing += "Flat or door number"
            if (localityOrArea.isBlank()) missing += "Locality or area"
            if (cityOrTownOrDistrict.isBlank()) missing += "City or district"
            if (!Regex("[0-9]{2}").matches(stateCode)) missing += "State"
            if (pinCode !in 100000..999999) missing += "PIN code"
            if (mobileNo.toString().length != 10) missing += "Mobile number"
            if (!EMAIL.matches(email)) missing += "Email address"
        }
        if (input.bankAccounts.none { it.useForRefund }) missing += "A bank account chosen for the refund"
        input.bankAccounts.forEach { if (!IFSC.matches(it.ifsc)) missing += "A valid IFSC for ${it.bankName}" }
        with(input.verification) {
            if (name.isBlank()) missing += "Name for the verification"
            if (fatherName.isBlank()) missing += "Father's name"
            if (place.isBlank()) missing += "Place of verification"
            if (pan != input.pan) missing += "The verification PAN must match the return PAN"
        }
        input.houseProperty?.let {
            if (it.homeLoanInterest > 0 && (it.lenderName.isNullOrBlank() || it.loanAccountNo.isNullOrBlank() ||
                    it.loanSanctionDate?.let(DATE::matches) != true)) {
                missing += "Home loan lender, account number and sanction date"
            }
        }
    }

    private fun creationInfo(sw: SoftwareIdentity) = JSONObject()
        .put("SWVersionNo", sw.softwareVersion.take(10))
        .put("SWCreatedBy", sw.softwareId)
        .put("JSONCreatedBy", sw.softwareId)
        .put("JSONCreationDate", sw.jsonCreationDate)
        .put("IntermediaryCity", sw.intermediaryCity.take(25))
        .put("Digest", "-")

    private fun personalInfo(input: OfficialItr1Input): JSONObject {
        val name = JSONObject().put("SurNameOrOrgName", input.surnameOrOrgName.take(75))
        input.firstName?.takeIf { it.isNotBlank() }?.let { name.put("FirstName", it.take(25)) }
        input.middleName?.takeIf { it.isNotBlank() }?.let { name.put("MiddleName", it.take(25)) }
        val a = input.address
        val address = JSONObject()
            .put("ResidenceNo", a.flatOrDoorNo.take(50))
            .put("LocalityOrArea", a.localityOrArea.take(50))
            .put("CityOrTownOrDistrict", a.cityOrTownOrDistrict.take(50))
            .put("StateCode", a.stateCode)
            .put("CountryCode", a.countryCode)
            .put("PinCode", a.pinCode)
            .put("CountryCodeMobile", a.mobileCountryCode)
            .put("MobileNo", a.mobileNo)
            .put("EmailAddress", a.email)
        a.premisesName?.takeIf { it.isNotBlank() }?.let { address.put("ResidenceName", it.take(50)) }
        a.roadOrStreet?.takeIf { it.isNotBlank() }?.let { address.put("RoadOrStreet", it.take(50)) }
        val info = JSONObject()
            .put("AssesseeName", name)
            .put("PAN", input.pan)
            .put("Address", address)
            .put("SecondaryAdd", "N")
            .put("DOB", input.dateOfBirth)
            .put("EmployerCategory", input.employerCategory.code)
        input.aadhaar?.let { info.put("AadhaarCardNo", it) }
        return info
    }

    private data class HpComputation(
        val annualValue: Long, val municipalTax: Long, val netAnnualValue: Long,
        val standardDeduction30: Long, val interestAllowed: Long, val income: Long
    )

    private fun computeHouseProperty(hp: HousePropertyInput, oldRegime: Boolean): HpComputation {
        val selfOccupied = hp.type == HousePropertyType.SELF_OCCUPIED
        val annualValue = if (selfOccupied) 0L else max(0L, hp.annualRentReceived)
        val municipalTax = if (selfOccupied) 0L else min(max(0L, hp.municipalTaxesPaid), annualValue)
        val nav = annualValue - municipalTax
        val thirtyPercent = (nav * 0.30).roundToLong()
        val interest = when {
            selfOccupied && !oldRegime -> 0L // no self-occupied interest under 115BAC
            selfOccupied -> min(max(0L, hp.homeLoanInterest), 2_00_000L)
            else -> max(0L, hp.homeLoanInterest)
        }
        val raw = nav - thirtyPercent - interest
        // Old regime: a house property loss is set off up to ₹2 lakh. New regime: no set-off at all.
        val income = if (oldRegime) max(raw, -2_00_000L) else max(raw, 0L)
        return HpComputation(annualValue, municipalTax, nav, thirtyPercent, interest, income)
    }

    private fun propertyDetails(hp: HousePropertyInput, c: HpComputation): JSONObject {
        val rent = JSONObject()
            .put("AnnualLetableValue", c.annualValue)
            .put("LocalTaxes", c.municipalTax)
            .put("TotalUnrealizedAndTax", c.municipalTax)
            .put("BalanceALV", c.netAnnualValue)
            .put("AnnualOfPropOwned", c.netAnnualValue)
            .put("ThirtyPercentOfBalance", c.standardDeduction30)
            .put("IntOnBorwCap", c.interestAllowed)
            .put("TotalDeduct", c.standardDeduction30 + c.interestAllowed)
            .put("IncomeOfHP", c.netAnnualValue - c.standardDeduction30 - c.interestAllowed)
        if (c.interestAllowed > 0) {
            rent.put("Section24B", JSONObject()
                .put("Section24BDtls", JSONArray().put(JSONObject()
                    .put("LoanTknFrom", if (hp.lenderIsBank) "B" else "I")
                    .put("BankOrInstnName", hp.lenderName)
                    .put("LoanAccNoOfBankOrInstnRefNo", hp.loanAccountNo)
                    .put("DateofLoan", hp.loanSanctionDate)
                    .put("TotalLoanAmt", hp.loanAmount)
                    .put("LoanOutstndngAmt", hp.loanOutstanding)
                    .put("InterestUs24B", c.interestAllowed)))
                .put("TotalInterestUs24B", c.interestAllowed))
        }
        val details = JSONObject()
            .put("HPSNo", 1)
            .put("AddressDetailWithZipCode", JSONObject()
                .put("AddrDetail", hp.addressLine.take(50))
                .put("CityOrTownOrDistrict", hp.city.take(50))
                .put("StateCode", hp.stateCode)
                .put("CountryCode", "91")
                .put("PinCode", hp.pinCode))
            .put("PropertyOwner", "SE")
            .put("PropCoOwnedFlg", "NO")
            .put("ifLetOut", hp.type.code)
            .put("Rentdetails", rent)
        if (hp.type == HousePropertyType.LET_OUT && !hp.tenantName.isNullOrBlank()) {
            val tenant = JSONObject().put("TenantSNo", 1).put("NameofTenant", hp.tenantName.take(125))
            hp.tenantPan?.let { tenant.put("PANofTenant", it) }
            details.put("TenantDetails", JSONArray().put(tenant))
        }
        return details
    }

    private fun computeChapterVia(
        input: OfficialItr1Input, oldRegime: Boolean, age: TaxAge, gti: Long, warnings: MutableList<String>
    ): ChapterViaComputation {
        val d = input.deductions
        val basicPlusDa = input.salaries.sumOf { it.basicPlusDa }
        val govt = input.salaries.any { it.isGovernmentEmployer }
        val npsEmployerCapRate = if (!oldRegime || govt) 0.14 else 0.10
        val claimed80CCD2 = max(0L, d.section80CCD2EmployerNps)
        val allowed80CCD2 = min(claimed80CCD2, (basicPlusDa * npsEmployerCapRate).roundToLong())
        if (claimed80CCD2 > allowed80CCD2) {
            warnings += "Employer NPS under 80CCD(2) is limited to ${(npsEmployerCapRate * 100).toInt()}% of basic pay and DA."
        }
        val allowed80CCH = max(0L, d.agniveerCorpus80CCH)

        val claimed80C = d.section80CItems.sumOf { max(0L, it.amount) }
        val claimed80CCC = max(0L, d.section80CCC)
        val claimed80CCD1 = max(0L, d.section80CCD1EmployeeNps)
        val claimed80CCD1B = max(0L, d.section80CCD1BAdditionalNps)
        val savings = input.otherSources.filter { it.natureCode == "SAV" }.sumOf { it.amount }
        val deposits = input.otherSources.filter { it.natureCode == "IFD" }.sumOf { it.amount }
        val claimed80E = d.educationLoanInterest80E.sumOf { max(0L, it.interestPaid) }

        if (!oldRegime) {
            val any = claimed80C + claimed80CCC + claimed80CCD1 + claimed80CCD1B + claimed80E +
                d.healthInsuranceSelf.sumOf { it.premium } + d.healthInsuranceParents.sumOf { it.premium }
            if (any > 0) warnings += "Under the new regime only employer NPS (80CCD(2)) and Agniveer (80CCH) deductions apply."
            val total = min(allowed80CCD2 + allowed80CCH, max(0L, gti))
            return ChapterViaComputation(
                claimed = mapOf("Section80CCDEmployer" to claimed80CCD2, "AnyOthSec80CCH" to allowed80CCH),
                allowed = mapOf("Section80CCDEmployer" to allowed80CCD2, "AnyOthSec80CCH" to allowed80CCH),
                total = total, health = null, input80C = emptyList(), loans80E = emptyList()
            )
        }

        // 80CCE: 80C + 80CCC + 80CCD(1) together are limited to ₹1.5 lakh; 80CCD(1) alone to 10% of salary.
        val cap80CCD1 = if (basicPlusDa > 0) (basicPlusDa * (if (govt) 0.14 else 0.10)).roundToLong() else claimed80CCD1
        var room = 1_50_000L
        val allowed80C = min(claimed80C, room).also { room -= it }
        val allowed80CCC = min(claimed80CCC, room).also { room -= it }
        val allowed80CCD1 = min(min(claimed80CCD1, cap80CCD1), room).also { room -= it }
        if (claimed80C + claimed80CCC + claimed80CCD1 > 1_50_000L) {
            warnings += "80C, 80CCC and 80CCD(1) together are limited to ₹1.5 lakh."
        }
        val allowed80CCD1B = min(claimed80CCD1B, 50_000L)

        val health = HealthComputation.of(d, age.isSenior)
        val allowed80TTA = if (age.isSenior) 0L else min(savings, 10_000L)
        val allowed80TTB = if (age.isSenior) min(savings + deposits, 50_000L) else 0L

        val allowed = linkedMapOf(
            "Section80C" to allowed80C, "Section80CCC" to allowed80CCC,
            "Section80CCDEmployeeOrSE" to allowed80CCD1, "Section80CCD1B" to allowed80CCD1B,
            "Section80CCDEmployer" to allowed80CCD2, "Section80D" to health.eligible,
            "Section80E" to claimed80E, "Section80TTA" to allowed80TTA, "Section80TTB" to allowed80TTB,
            "AnyOthSec80CCH" to allowed80CCH
        )
        val claimed = linkedMapOf(
            "Section80C" to claimed80C, "Section80CCC" to claimed80CCC,
            "Section80CCDEmployeeOrSE" to claimed80CCD1, "Section80CCD1B" to claimed80CCD1B,
            "Section80CCDEmployer" to claimed80CCD2, "Section80D" to health.claimed,
            "Section80E" to claimed80E, "Section80TTA" to (if (age.isSenior) 0L else savings),
            "Section80TTB" to (if (age.isSenior) savings + deposits else 0L), "AnyOthSec80CCH" to allowed80CCH
        )
        val sum = allowed.values.sum()
        val total = min(sum, max(0L, gti))
        if (sum > total) warnings += "Deductions are more than gross total income, so they are limited to it."
        return ChapterViaComputation(claimed, allowed, total, health, d.section80CItems, d.educationLoanInterest80E)
    }

    private fun newRegimeSlabTax(income: Long): Long = slab(
        income, listOf(4_00_000L to 0.0, 8_00_000L to 0.05, 12_00_000L to 0.10, 16_00_000L to 0.15,
            20_00_000L to 0.20, 24_00_000L to 0.25, Long.MAX_VALUE to 0.30)
    )

    private fun oldRegimeSlabTax(income: Long, age: TaxAge): Long {
        val exemption = when {
            age.isSuperSenior -> 5_00_000L
            age.isSenior -> 3_00_000L
            else -> 2_50_000L
        }
        return slab(income, listOf(exemption to 0.0, 5_00_000L to 0.05, 10_00_000L to 0.20, Long.MAX_VALUE to 0.30))
    }

    private fun slab(income: Long, brackets: List<Pair<Long, Double>>): Long {
        var tax = 0.0
        var previous = 0L
        for ((limit, rate) in brackets) {
            if (income <= previous) break
            if (limit > previous) tax += (min(income, limit) - previous) * rate
            previous = max(previous, limit)
        }
        return tax.roundToLong()
    }

    /** Challans as dated payments; a challan whose date can't be read is reported as missing. */
    private fun datedPayments(challans: List<ChallanEntry>, missing: MutableList<String>): List<DatedPayment> =
        challans.mapNotNull { c ->
            val date = ReturnFilingWindow.parseDate(c.dateDeposited)
            if (date == null) missing += "The payment date of challan ${c.challanSerialNo} (BSR ${c.bsrCode})"
            date?.let { DatedPayment(it, c.amount) }
        }

    private fun lateFee234F(applies: Boolean, totalIncome: Long, oldRegime: Boolean, age: TaxAge): Long {
        if (!applies) return 0L
        val basicExemption = if (!oldRegime) 4_00_000L else when {
            age.isSuperSenior -> 5_00_000L
            age.isSenior -> 3_00_000L
            else -> 2_50_000L
        }
        return when {
            totalIncome <= basicExemption -> 0L
            totalIncome <= 5_00_000L -> 1_000L
            else -> 5_000L
        }
    }

    internal fun roundTo10(amount: Long): Long {
        val r = amount % 10
        return if (r >= 5) amount + (10 - r) else amount - r
    }
}

/** Age bands for FY 2025-26. Someone born on 1 April is treated as a year older on 31 March. */
data class TaxAge(val isSenior: Boolean, val isSuperSenior: Boolean) {
    companion object {
        fun fromDob(dob: String): TaxAge {
            val parts = dob.split("-")
            if (parts.size != 3) return TaxAge(false, false)
            val key = parts[0].toIntOrNull()?.let { y -> y * 10_000 + (parts[1].toIntOrNull() ?: 1) * 100 + (parts[2].toIntOrNull() ?: 1) }
                ?: return TaxAge(false, false)
            return TaxAge(isSenior = key <= 1966_04_01, isSuperSenior = key <= 1946_04_01)
        }
    }
}

internal data class HealthComputation(
    val selfFlag: String, val parentsFlag: String,
    val selfPremium: Long, val selfPreventive: Long, val selfMedical: Long, val selfEligible: Long,
    val parentsPremium: Long, val parentsPreventive: Long, val parentsMedical: Long, val parentsEligible: Long,
    val selfPolicies: List<HealthPolicy>, val parentsPolicies: List<HealthPolicy>, val claimed: Long
) {
    val eligible: Long get() = selfEligible + parentsEligible

    companion object {
        fun of(d: ChapterViaClaims, selfSenior: Boolean): HealthComputation {
            val selfPremium = d.healthInsuranceSelf.sumOf { max(0L, it.premium) }
            val parentsPremium = d.healthInsuranceParents.sumOf { max(0L, it.premium) }
            // Preventive check-ups share one ₹5,000 limit across self, family and parents.
            var preventiveRoom = 5_000L
            val selfPreventive = min(max(0L, d.preventiveCheckupSelf), preventiveRoom).also { preventiveRoom -= it }
            val parentsPreventive = min(max(0L, d.preventiveCheckupParents), preventiveRoom)
            // Medical bills count only for a senior citizen with no health insurance.
            val selfMedical = if (selfSenior && selfPremium == 0L) max(0L, d.medicalExpenseSelfSeniorUninsured) else 0L
            val parentsMedical = if (d.parentsAreSeniorCitizens && parentsPremium == 0L) max(0L, d.medicalExpenseParentsSeniorUninsured) else 0L
            val selfCap = if (selfSenior) 50_000L else 25_000L
            val parentsCap = if (d.parentsAreSeniorCitizens) 50_000L else 25_000L
            val selfClaim = selfPremium + selfPreventive + selfMedical
            val parentsClaim = parentsPremium + parentsPreventive + parentsMedical
            return HealthComputation(
                selfFlag = if (selfClaim == 0L) "S" else if (selfSenior) "Y" else "N",
                parentsFlag = if (parentsClaim == 0L) "P" else if (d.parentsAreSeniorCitizens) "Y" else "N",
                selfPremium, selfPreventive, selfMedical, min(selfClaim, selfCap),
                parentsPremium, parentsPreventive, parentsMedical, min(parentsClaim, parentsCap),
                d.healthInsuranceSelf, d.healthInsuranceParents,
                claimed = d.healthInsuranceSelf.sumOf { it.premium } + d.healthInsuranceParents.sumOf { it.premium } +
                    d.preventiveCheckupSelf + d.preventiveCheckupParents + selfMedical + parentsMedical
            )
        }
    }
}

internal class ChapterViaComputation(
    private val claimed: Map<String, Long>,
    private val allowed: Map<String, Long>,
    val total: Long,
    private val health: HealthComputation?,
    private val input80C: List<Section80CItem>,
    private val loans80E: List<EducationLoan>
) {
    private val usrFields = listOf(
        "Section80C", "Section80CCC", "Section80CCDEmployeeOrSE", "Section80CCD1B", "Section80CCDEmployer",
        "Section80D", "Section80DD", "Section80DDB", "Section80E", "Section80EE", "Section80G", "Section80GG",
        "Section80GGA", "Section80GGC", "Section80U", "Section80TTA", "Section80TTB", "AnyOthSec80CCH"
    )
    private val allowedFields = usrFields + listOf("Section80EEA", "Section80EEB")

    fun claimedJson(includeEeaEeb: Boolean): JSONObject {
        val o = JSONObject()
        (if (includeEeaEeb) allowedFields else usrFields).forEach { o.put(it, claimed[it] ?: 0L) }
        o.put("TotalChapVIADeductions", usrFields.sumOf { claimed[it] ?: 0L })
        return o
    }

    fun allowedJson(): JSONObject {
        val o = JSONObject()
        allowedFields.forEach { o.put(it, allowed[it] ?: 0L) }
        o.put("TotalChapVIADeductions", total)
        return o
    }

    fun schedules(input: OfficialItr1Input, age: TaxAge): List<Pair<String, JSONObject>> {
        val out = mutableListOf<Pair<String, JSONObject>>()
        if ((allowed["Section80C"] ?: 0L) > 0L) {
            out += "Schedule80C" to JSONObject()
                .put("Schedule80CDtls", JSONArray(input80C.filter { it.amount > 0 }.map {
                    JSONObject().put("IdentificationNo", it.identificationNo.take(50)).put("Amount", it.amount)
                }))
                .put("TotalAmt", input80C.sumOf { max(0L, it.amount) })
        }
        val h = health
        if (h != null && h.eligible > 0L) {
            val s = JSONObject().put("SeniorCitizenFlag", h.selfFlag).put("ParentsSeniorCitizenFlag", h.parentsFlag)
            fun policies(list: List<HealthPolicy>) = JSONObject()
                .put("Sch80DInsDtls", JSONArray(list.filter { it.premium > 0 }.map {
                    JSONObject().put("InsurerName", it.insurerName.take(125)).put("PolicyNo", it.policyNo.take(75)).put("HealthInsAmt", it.premium)
                }))
                .put("TotalPayments", list.sumOf { max(0L, it.premium) })
            when (h.selfFlag) {
                "N" -> {
                    s.put("SelfAndFamily", h.selfEligible).put("HealthInsPremSlfFam", h.selfPremium).put("PrevHlthChckUpSlfFam", h.selfPreventive)
                    if (h.selfPremium > 0) s.put("Sec80DSelfFamHIDtls", policies(h.selfPolicies))
                }
                "Y" -> {
                    s.put("SelfAndFamilySeniorCitizen", h.selfEligible).put("HlthInsPremSlfFamSrCtzn", h.selfPremium)
                        .put("PrevHlthChckUpSlfFamSrCtzn", h.selfPreventive).put("MedicalExpSlfFamSrCtzn", h.selfMedical)
                    if (h.selfPremium > 0) s.put("Sec80DSelfFamSrCtznHIDtls", policies(h.selfPolicies))
                }
            }
            when (h.parentsFlag) {
                "N" -> {
                    s.put("Parents", h.parentsEligible).put("HlthInsPremParents", h.parentsPremium).put("PrevHlthChckUpParents", h.parentsPreventive)
                    if (h.parentsPremium > 0) s.put("Sec80DParentsHIDtls", policies(h.parentsPolicies))
                }
                "Y" -> {
                    s.put("ParentsSeniorCitizen", h.parentsEligible).put("HlthInsPremParentsSrCtzn", h.parentsPremium)
                        .put("PrevHlthChckUpParentsSrCtzn", h.parentsPreventive).put("MedicalExpParentsSrCtzn", h.parentsMedical)
                    if (h.parentsPremium > 0) s.put("Sec80DParentsSrCtznHIDtls", policies(h.parentsPolicies))
                }
            }
            s.put("EligibleAmountOfDedn", h.eligible)
            out += "Schedule80D" to JSONObject().put("Sec80DSelfFamSrCtznHealth", s)
        }
        if ((allowed["Section80E"] ?: 0L) > 0L) {
            out += "Schedule80E" to JSONObject()
                .put("Schedule80EDtls", JSONArray(loans80E.filter { it.interestPaid > 0 }.map {
                    JSONObject()
                        .put("LoanTknFrom", if (it.lenderIsBank) "B" else "I")
                        .put("BankOrInstnName", it.lenderName.take(125))
                        .put("LoanAccNoOfBankOrInstnRefNo", it.loanAccountNo)
                        .put("DateofLoan", it.sanctionDate)
                        .put("TotalLoanAmt", it.loanAmount)
                        .put("LoanOutstndngAmt", it.outstanding)
                        .put("Interest80E", it.interestPaid)
                }))
                .put("TotalInterest80E", loans80E.sumOf { max(0L, it.interestPaid) })
        }
        return out
    }
}
