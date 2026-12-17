package `in`.zerotax.core.taxengine.compiler.official

/**
 * What the app knows about a taxpayer, in the app's own terms. [OfficialReturnPrefill] turns it into
 * an official ITR-1 or ITR-4 input, picks the form and lists every detail that is still missing,
 * so the app can ask for exactly those. Nothing is filled in with a placeholder.
 */
data class ReturnProfile(
    val software: SoftwareIdentity,
    val pan: String,
    val fullName: String,
    val dateOfBirth: String = "",
    val fatherName: String = "",
    val mobile: String = "",
    val email: String = "",
    val flatOrDoorNo: String = "",
    val localityOrArea: String = "",
    val city: String = "",
    /** Two-digit state code from the schema, for example "19" for Maharashtra. */
    val stateCode: String = "",
    val pinCode: String = "",
    val verificationPlace: String = "",
    val optOutOfNewRegime: Boolean = false,

    val employerName: String = "",
    val employerTan: String = "",
    val employerCategory: EmployerCategory = EmployerCategory.OTHERS,
    val grossSalary: Long = 0L,
    val basicPlusDa: Long = 0L,
    val tdsOnSalary: Long = 0L,
    val hraExemption: Long = 0L,
    val professionalTax: Long = 0L,

    val homeLoanInterest: Long = 0L,
    val homeLoan: HomeLoanDetails? = null,
    val savingsInterest: Long = 0L,
    val depositInterest: Long = 0L,

    /** 80C total the user gave; [section80CItems] are the policy, PPF or ELSS lines behind it. */
    val section80CTotal: Long = 0L,
    val section80CItems: List<Section80CItem> = emptyList(),
    val healthInsuranceSelfTotal: Long = 0L,
    val healthPoliciesSelf: List<HealthPolicy> = emptyList(),
    val healthInsuranceParentsTotal: Long = 0L,
    val healthPoliciesParents: List<HealthPolicy> = emptyList(),
    val parentsAreSeniorCitizens: Boolean = false,
    val nps80CCD1B: Long = 0L,
    val employerNps80CCD2: Long = 0L,
    val educationLoanInterestTotal: Long = 0L,
    val educationLoans: List<EducationLoan> = emptyList(),

    /** Gross receipts from a profession taxed under 44ADA. */
    val professionalReceipts44ADA: Long = 0L,
    val professionName: String = "",
    val professionCode: String = "",
    val professionalReceiptsInCash: Long = 0L,

    /** TDS other than salary, from Form 26AS. */
    val otherTds: List<ReturnTdsCredit> = emptyList(),

    val selfAssessmentTaxPaidTotal: Long = 0L,
    val selfAssessmentChallans: List<ChallanEntry> = emptyList(),
    /** Advance tax paid during FY 2025-26, and its challans with dates. */
    val advanceTaxPaidTotal: Long = 0L,
    val advanceTaxChallans: List<ChallanEntry> = emptyList(),
    /**
     * Date the return will be filed, yyyy-MM-dd (normally today). It decides between an on-time,
     * belated or revised return and the fees and interest that go with it. Blank leaves the
     * return marked as filed on time with no interest.
     */
    val filingDate: String = "",
    /** Set when the user is revising a return they already filed. */
    val originalReturn: OriginalReturn? = null,

    val bankIfsc: String = "",
    val bankName: String = "",
    val bankAccountNo: String = "",

    /** Things ITR-1 and ITR-4 can't carry. */
    val hasOtherCapitalGains: Boolean = false,
    val hasForeignAssets: Boolean = false
)

/** One non-salary TDS line from Form 26AS; [section] as 26AS prints it, for example "194A". */
data class ReturnTdsCredit(
    val deductorName: String,
    val tan: String,
    val section: String,
    val amountPaid: Long,
    val tds: Long
)

data class HomeLoanDetails(
    val lenderName: String,
    val loanAccountNo: String,
    val sanctionDate: String,
    val loanAmount: Long,
    val outstanding: Long,
    val propertyAddress: String,
    val lenderIsBank: Boolean = true
)

enum class OfficialForm(val label: String) { ITR1("ITR-1"), ITR4("ITR-4"), NOT_SUPPORTED("ITR-2 or ITR-3") }

data class PrefilledReturn(
    val form: OfficialForm,
    val result: OfficialReturnResult,
    /** File name to save the JSON as. */
    val fileName: String
) {
    val isReady: Boolean get() = result.isReady
    /** Everything the user still has to give or fix, in the order to ask for it. */
    val toAsk: List<String> get() = (result.notEligible + result.missing).distinct()
}

object OfficialReturnPrefill {

    /** 26AS section to the code the ITR schema's TDSSection list uses. */
    private val TDS_SECTION_CODES = mapOf(
        "192A" to "192A", "193" to "193", "194" to "194", "194A" to "94A", "194B" to "94B", "194BA" to "94BA",
        "194BB" to "4BB", "194C" to "94C", "194D" to "94D", "194DA" to "4DA", "194E" to "94E", "194EE" to "4EE",
        "194F" to "4F", "194G" to "4G", "194H" to "4H", "194I(A)" to "4-IA", "194I(B)" to "4-IB", "194IA" to "4IA",
        "194IB" to "4IB", "194IC" to "4IC", "194J(A)" to "94J-A", "194J(B)" to "94J-B", "194K" to "94K",
        "194LA" to "4LA", "194LB" to "4LB", "194LBC" to "LBC", "194LD" to "4LD", "194M" to "94M", "194N" to "94N",
        "194O" to "94O", "194P" to "94P", "194Q" to "94Q", "194R" to "94R", "194S" to "94S", "195" to "195"
    )

    /** The schema code for a 26AS section, or null when 26AS doesn't say which clause it is. */
    fun tdsSectionCode(section26As: String): String? = TDS_SECTION_CODES[section26As.trim().uppercase().replace(" ", "")]

    fun formFor(p: ReturnProfile): OfficialForm = when {
        p.hasOtherCapitalGains || p.hasForeignAssets -> OfficialForm.NOT_SUPPORTED
        p.professionalReceipts44ADA > 0L -> OfficialForm.ITR4
        else -> OfficialForm.ITR1
    }

    fun build(p: ReturnProfile): PrefilledReturn {
        val form = formFor(p)
        val pan = p.pan.trim().uppercase()
        val fileName = "${form.label.replace("-", "")}_AY2026-27_$pan.json"
        if (form == OfficialForm.NOT_SUPPORTED) {
            val reason = if (p.hasForeignAssets) "Foreign assets need ITR-2 or ITR-3." else "Capital gains other than listed equity under ₹1.25 lakh need ITR-2 or ITR-3."
            return PrefilledReturn(form, OfficialReturnResult(null, emptyList(), listOf("$reason ZeroTax can't build that form yet."), emptyList(), null), fileName)
        }

        val extraMissing = mutableListOf<String>()
        val base = itr1Input(p, pan, extraMissing)
        val result = if (form == OfficialForm.ITR4) {
            val receipts = p.professionalReceipts44ADA
            val cash = p.professionalReceiptsInCash.coerceIn(0L, receipts)
            if (p.professionName.isBlank() || p.professionCode.isBlank()) extraMissing += "Your profession and its 44ADA code"
            OfficialItr4Compiler.compile(
                OfficialItr4Input(
                    base = base,
                    profession44ADA = Presumptive44ADA(
                        professionName = p.professionName,
                        professionCode = p.professionCode,
                        receiptsByBankOrDigital = receipts - cash,
                        receiptsInCashOrOther = cash
                    )
                )
            )
        } else {
            OfficialItr1Compiler.compile(base)
        }
        val merged = if (extraMissing.isEmpty()) result else
            result.copy(json = null, missing = (extraMissing + result.missing).distinct())
        return PrefilledReturn(form, merged, fileName)
    }

    private fun itr1Input(p: ReturnProfile, pan: String, missing: MutableList<String>): OfficialItr1Input {
        val names = p.fullName.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        val surname = names.lastOrNull().orEmpty()
        val firstName = names.dropLast(1).joinToString(" ").ifBlank { null }
        val old = p.optOutOfNewRegime

        // Details the official schedules need. They matter only where the deduction counts.
        if (old && p.section80CTotal > 0L && p.section80CItems.isEmpty()) {
            missing += "Policy, PPF or ELSS numbers for your 80C payments"
        }
        if (old && p.healthInsuranceSelfTotal > 0L && p.healthPoliciesSelf.isEmpty()) {
            missing += "Insurer and policy number for your own health insurance"
        }
        if (old && p.healthInsuranceParentsTotal > 0L && p.healthPoliciesParents.isEmpty()) {
            missing += "Insurer and policy number for your parents' health insurance"
        }
        if (old && p.educationLoanInterestTotal > 0L && p.educationLoans.isEmpty()) {
            missing += "Lender, account number and sanction date of your education loan"
        }
        if (p.grossSalary > 0L && p.tdsOnSalary > 0L && (p.employerTan.isBlank() || p.employerName.isBlank())) {
            missing += "Employer name and TAN from Form 16"
        }
        p.otherTds.filter { tdsSectionCode(it.section) == null }.forEach {
            missing += "Which part of section ${it.section.ifBlank { "194" }} applies to the TDS from ${it.deductorName.ifBlank { it.tan }} (Form 26AS lists it)"
        }
        if (p.selfAssessmentTaxPaidTotal > 0L && p.selfAssessmentChallans.isEmpty()) {
            missing += "BSR code, date and serial number of your tax payment challan"
        }
        if (p.advanceTaxPaidTotal > 0L && p.advanceTaxChallans.isEmpty()) {
            missing += "BSR code, date and serial number of each advance tax challan"
        }
        if (old && p.homeLoanInterest > 0L && p.homeLoan == null) {
            missing += "Home loan lender, account number and sanction date"
        }

        val otherSources = buildList {
            if (p.savingsInterest > 0L) add(OtherSourceItem("SAV", p.savingsInterest))
            if (p.depositInterest > 0L) add(OtherSourceItem("IFD", p.depositInterest))
        }
        val houseProperty = if (p.homeLoanInterest > 0L && p.homeLoan != null) {
            val hl = p.homeLoan
            HousePropertyInput(
                type = HousePropertyType.SELF_OCCUPIED,
                addressLine = hl.propertyAddress.ifBlank { listOf(p.flatOrDoorNo, p.localityOrArea).filter { it.isNotBlank() }.joinToString(", ") },
                city = p.city, stateCode = p.stateCode, pinCode = p.pinCode.toIntOrNull() ?: 0,
                homeLoanInterest = p.homeLoanInterest, lenderName = hl.lenderName, loanAccountNo = hl.loanAccountNo,
                loanSanctionDate = hl.sanctionDate, loanAmount = hl.loanAmount, loanOutstanding = hl.outstanding,
                lenderIsBank = hl.lenderIsBank
            )
        } else null

        return OfficialItr1Input(
            software = p.software,
            pan = pan,
            firstName = firstName,
            surnameOrOrgName = surname,
            dateOfBirth = p.dateOfBirth.trim(),
            address = OfficialAddress(
                flatOrDoorNo = p.flatOrDoorNo.trim(),
                localityOrArea = p.localityOrArea.trim(),
                cityOrTownOrDistrict = p.city.trim(),
                stateCode = p.stateCode.trim(),
                pinCode = p.pinCode.trim().toIntOrNull() ?: 0,
                mobileNo = p.mobile.filter { it.isDigit() }.takeLast(10).toLongOrNull() ?: 0L,
                email = p.email.trim()
            ),
            employerCategory = if (p.grossSalary > 0L) p.employerCategory else EmployerCategory.NOT_APPLICABLE,
            optOutOfNewRegime = old,
            salaries = if (p.grossSalary > 0L) listOf(SalaryFromEmployer(salary17_1 = p.grossSalary, basicPlusDa = p.basicPlusDa)) else emptyList(),
            exemptAllowances = if (p.hraExemption > 0L) listOf(ExemptAllowance("10(13A)", p.hraExemption)) else emptyList(),
            professionalTax = p.professionalTax,
            houseProperty = houseProperty,
            otherSources = otherSources,
            deductions = ChapterViaClaims(
                section80CItems = p.section80CItems,
                section80CCD1BAdditionalNps = p.nps80CCD1B,
                section80CCD2EmployerNps = p.employerNps80CCD2,
                healthInsuranceSelf = p.healthPoliciesSelf,
                healthInsuranceParents = p.healthPoliciesParents,
                parentsAreSeniorCitizens = p.parentsAreSeniorCitizens,
                educationLoanInterest80E = p.educationLoans
            ),
            tdsOnSalary = if (p.tdsOnSalary > 0L && p.employerTan.isNotBlank()) {
                listOf(TdsOnSalaryEntry(p.employerTan.trim().uppercase(), p.employerName.trim(), p.grossSalary, p.tdsOnSalary))
            } else emptyList(),
            tdsOtherThanSalary = p.otherTds.mapNotNull { t ->
                tdsSectionCode(t.section)?.let { code ->
                    TdsOtherEntry(t.tan.trim().uppercase(), t.deductorName.trim(), code, t.amountPaid, t.tds)
                }
            },
            selfAssessmentChallans = p.selfAssessmentChallans,
            advanceTaxChallans = p.advanceTaxChallans,
            filingDate = p.filingDate.trim().ifBlank { null },
            originalReturn = p.originalReturn,
            bankAccounts = if (p.bankIfsc.isNotBlank() && p.bankAccountNo.isNotBlank()) {
                listOf(RefundBankAccount(p.bankIfsc.trim().uppercase(), p.bankName.trim(), p.bankAccountNo.trim(), useForRefund = true))
            } else emptyList(),
            verification = VerificationInput(
                name = p.fullName.trim().uppercase(),
                fatherName = p.fatherName.trim().uppercase(),
                place = p.verificationPlace.trim(),
                pan = pan
            )
        )
    }
}
