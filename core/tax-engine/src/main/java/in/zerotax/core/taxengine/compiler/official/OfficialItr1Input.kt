package `in`.zerotax.core.taxengine.compiler.official

/**
 * Everything ITR-1 (Sahaj) needs for AY 2026-27, in the shape of the official CBDT schema
 * ITR-1_2026_Main_V1.1.json. Amounts are whole rupees. Nothing here is guessed: a value the
 * taxpayer has not given stays empty and [OfficialItr1Compiler] reports it as missing.
 */
data class OfficialItr1Input(
    val software: SoftwareIdentity,
    val pan: String,
    val firstName: String? = null,
    val middleName: String? = null,
    val surnameOrOrgName: String,
    val dateOfBirth: String,
    val aadhaar: String? = null,
    val address: OfficialAddress,
    val employerCategory: EmployerCategory = EmployerCategory.NOT_APPLICABLE,
    val optOutOfNewRegime: Boolean = false,
    /**
     * Used only when [filingDate] is null. With a filing date the compiler picks the section itself
     * from [ReturnFilingWindow].
     */
    val returnFiledSection: ReturnFiledSection = ReturnFiledSection.ON_OR_BEFORE_DUE_DATE_139_1,
    /**
     * The date the return will be filed, yyyy-MM-dd. When set, the compiler picks 139(1), 139(4) or
     * 139(5), adds the 234F and 234I fees and works out 234A, 234B and 234C interest itself.
     */
    val filingDate: String? = null,
    /** Set for a revised return: the return it replaces. */
    val originalReturn: OriginalReturn? = null,
    val salaries: List<SalaryFromEmployer> = emptyList(),
    val exemptAllowances: List<ExemptAllowance> = emptyList(),
    val professionalTax: Long = 0L,
    val houseProperty: HousePropertyInput? = null,
    val otherSources: List<OtherSourceItem> = emptyList(),
    val familyPension: Long = 0L,
    val ltcg112A: Ltcg112AInput? = null,
    val deductions: ChapterViaClaims = ChapterViaClaims(),
    val section89Relief: Long = 0L,
    /** Used only when [filingDate] is null; otherwise the compiler works the interest out. */
    val interest234A: Long = 0L,
    val interest234B: Long = 0L,
    val interest234C: Long = 0L,
    val tdsOnSalary: List<TdsOnSalaryEntry> = emptyList(),
    val tdsOtherThanSalary: List<TdsOtherEntry> = emptyList(),
    val tcsTotal: Long = 0L,
    val advanceTaxChallans: List<ChallanEntry> = emptyList(),
    val selfAssessmentChallans: List<ChallanEntry> = emptyList(),
    val bankAccounts: List<RefundBankAccount> = emptyList(),
    val verification: VerificationInput
)

/** The registered software ID (SW + 8 digits) the Income Tax Department issues to an e-return intermediary. */
data class SoftwareIdentity(
    val softwareId: String,
    val softwareVersion: String,
    val intermediaryCity: String,
    val jsonCreationDate: String
)

data class OfficialAddress(
    val flatOrDoorNo: String,
    val premisesName: String? = null,
    val roadOrStreet: String? = null,
    val localityOrArea: String,
    val cityOrTownOrDistrict: String,
    /** Two-digit state code from the schema, for example "19" for Maharashtra. */
    val stateCode: String,
    val pinCode: Int,
    val countryCode: String = "91",
    val mobileCountryCode: Int = 91,
    val mobileNo: Long,
    val email: String
)

enum class EmployerCategory(val code: String) {
    CENTRAL_GOVT("CGOV"), STATE_GOVT("SGOV"), PSU("PSU"), PENSIONER_CENTRAL_GOVT("PE"),
    PENSIONER_STATE_GOVT("PESG"), PENSIONER_PSU("PEPS"), PENSIONER_OTHERS("PEO"), OTHERS("OTH"), NOT_APPLICABLE("NA")
}

enum class ReturnFiledSection(val code: Int) {
    // Codes from the schema's ReturnFileSec list: 11 = 139(1), 12 = 139(4), 17 = 139(5).
    ON_OR_BEFORE_DUE_DATE_139_1(11), BELATED_139_4(12), REVISED_139_5(17)
}

data class SalaryFromEmployer(
    val salary17_1: Long,
    val perquisites17_2: Long = 0L,
    val profitsInLieu17_3: Long = 0L,
    /** Basic pay plus dearness allowance, used for the 80CCD(2) employer NPS limit. */
    val basicPlusDa: Long = 0L,
    val isGovernmentEmployer: Boolean = false
)

/** A salary exemption under section 10; [natureCode] is the schema code such as "10(13A)". */
data class ExemptAllowance(val natureCode: String, val amount: Long)

data class HousePropertyInput(
    val type: HousePropertyType,
    val addressLine: String,
    val city: String,
    val stateCode: String,
    val pinCode: Int,
    val annualRentReceived: Long = 0L,
    val municipalTaxesPaid: Long = 0L,
    val homeLoanInterest: Long = 0L,
    val lenderName: String? = null,
    val loanAccountNo: String? = null,
    val loanSanctionDate: String? = null,
    val loanAmount: Long = 0L,
    val loanOutstanding: Long = 0L,
    val lenderIsBank: Boolean = true,
    val tenantName: String? = null,
    val tenantPan: String? = null
)

enum class HousePropertyType(val code: String) { SELF_OCCUPIED("S"), LET_OUT("L"), DEEMED_LET_OUT("D") }

/** Other-source income; [natureCode] is one of SAV, IFD, TAX, DIV, OTH, and so on. */
data class OtherSourceItem(val natureCode: String, val amount: Long, val description: String? = null)

data class Ltcg112AInput(val saleConsideration: Long, val costOfAcquisition: Long) {
    val gain: Long get() = (saleConsideration - costOfAcquisition).coerceAtLeast(0L)
}

/** What the taxpayer paid or invested. The compiler applies every legal limit itself. */
data class ChapterViaClaims(
    val section80CItems: List<Section80CItem> = emptyList(),
    val section80CCC: Long = 0L,
    val section80CCD1EmployeeNps: Long = 0L,
    val section80CCD1BAdditionalNps: Long = 0L,
    val section80CCD2EmployerNps: Long = 0L,
    val healthInsuranceSelf: List<HealthPolicy> = emptyList(),
    val preventiveCheckupSelf: Long = 0L,
    val medicalExpenseSelfSeniorUninsured: Long = 0L,
    val healthInsuranceParents: List<HealthPolicy> = emptyList(),
    val preventiveCheckupParents: Long = 0L,
    val medicalExpenseParentsSeniorUninsured: Long = 0L,
    val parentsAreSeniorCitizens: Boolean = false,
    val educationLoanInterest80E: List<EducationLoan> = emptyList(),
    val agniveerCorpus80CCH: Long = 0L
)

/** One 80C payment, with the policy, PPF or ELSS folio number the schedule asks for. */
data class Section80CItem(val identificationNo: String, val amount: Long)

data class HealthPolicy(val insurerName: String, val policyNo: String, val premium: Long)

data class EducationLoan(
    val lenderName: String,
    val loanAccountNo: String,
    val sanctionDate: String,
    val loanAmount: Long,
    val outstanding: Long,
    val interestPaid: Long,
    val lenderIsBank: Boolean = true
)

data class TdsOnSalaryEntry(val employerTan: String, val employerName: String, val incomeChargeable: Long, val tds: Long)

data class TdsOtherEntry(
    val deductorTan: String,
    val deductorName: String,
    /** Section code as the schema spells it, for example "94A" for 194A interest or "94J-B" for 194J(b) fees. */
    val sectionCode: String,
    val amountPaid: Long,
    val tdsDeducted: Long,
    val tdsClaimedThisYear: Long = tdsDeducted,
    val deductedYear: String = "2025"
)

data class ChallanEntry(val bsrCode: String, val dateDeposited: String, val challanSerialNo: Int, val amount: Long)

data class RefundBankAccount(
    val ifsc: String,
    val bankName: String,
    val accountNo: String,
    val accountType: String = "SB",
    val useForRefund: Boolean
)

data class VerificationInput(val name: String, val fatherName: String, val place: String, val pan: String, val capacitySelf: Boolean = true)
