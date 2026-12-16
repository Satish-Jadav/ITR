package `in`.zerotax.feature.aiextractor

import `in`.zerotax.core.model.AssessmentYearProfile
import `in`.zerotax.core.model.CitizenCategory
import `in`.zerotax.core.model.CopilotActionCardData
import `in`.zerotax.core.model.DonationCategory
import `in`.zerotax.core.model.RegimeComputationResult
import `in`.zerotax.core.model.Section80GDonationInput
import `in`.zerotax.core.taxengine.advanced.HomeLoanAndDeductionCalculator
import `in`.zerotax.core.taxengine.advanced.HraAndInterestEngine
import `in`.zerotax.core.taxengine.advanced.HraComputationInput
import `in`.zerotax.core.taxengine.calculator.DeterministicIndianTaxEngine
import `in`.zerotax.core.taxengine.calculator.TaxpayerFinancialInput
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class ChatSender { BOT, USER }

enum class ChatStep {
    WELCOME,
    ASK_SALARY,
    ASK_HRA_RENT,
    ASK_HOME_LOAN,
    ASK_80C_INVESTMENTS,
    ASK_HEALTH_INSURANCE_80D,
    ASK_NPS_INVESTMENT,
    ASK_EDUCATION_LOAN_80E,
    ASK_DONATIONS_80G,
    ASK_SAVINGS_INTEREST,
    ASK_CAPITAL_GAINS,
    ASK_BANK_DETAILS,
    COMPLETED_AWAITING_REVIEW
}

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val sender: ChatSender,
    val text: String,
    val timestamp: String = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")),
    val quickReplies: List<String> = emptyList(),
    val attachedDataSummary: String? = null,
    val isAdvisorTip: Boolean = false,
    val actionCard: CopilotActionCardData? = null,
    val citations: List<String> = emptyList()
)

/**
 * Live figures for the chat. Every tax number here comes from [DeterministicIndianTaxEngine]
 * for AY 2026-27; nothing is assumed on the user's behalf.
 */
data class LiveTaxComputationSnapshot(
    val grossSalary: Long = 0L,
    val standardDeduction: Long = 75_000L,
    val hraExemption: Long = 0L,
    /** True when the HRA figure is the chat's estimate rather than the Form 16 figure. */
    val hraIsEstimate: Boolean = false,
    val homeLoanInterest24b: Long = 0L,
    /** True when 24(b) interest was worked out from the EMI rather than the lender's certificate. */
    val homeLoanIsEstimate: Boolean = false,
    val sec80cTotal: Long = 0L,
    /** Section 80D total (self and family plus parents), kept for older screens. */
    val healthInsurance80d: Long = 0L,
    val healthInsurance80dParents: Long = 0L,
    val nps80ccd1b: Long = 0L,
    val educationLoan80e: Long = 0L,
    /** The 80G deduction the old regime allows, after the 50% and 10%-of-income rules. */
    val donations80g: Long = 0L,
    /** Savings bank interest earned. It is income first; 80TTA/80TTB then deducts part of it. */
    val savingsInterestIncome: Long = 0L,
    /** The 80TTA/80TTB deduction the old regime allows on that interest. */
    val savingsExemption80tta: Long = 0L,
    val totalDeductionsClaimed: Long = 75_000L,
    val netTaxableIncome: Long = 0L,
    val estimatedTaxLiability: Long = 0L,
    val oldRegimeTaxLiability: Long = 0L,
    val newRegimeTaxLiability: Long = 0L,
    val rebate87A: Long = 0L,
    val recommendedRegime: String = "New Regime (Default u/s 115BAC)",
    val taxSavedByRecommendedRegime: Long = 0L,
    /** TDS and taxes already paid, from Form 16, 26AS or AIS. Zero means not known yet. */
    val estimatedTdsCredit: Long = 0L,
    val estimatedRefundDue: Long = 0L,
    val estimatedBalancePayable: Long = 0L,
    val hasCapitalGains: Boolean = false,
    /** True when what the user said about capital gains means ITR-1 cannot be used. */
    val needsItr2: Boolean = false,
    val proactiveTaxTips: List<String> = emptyList()
)

/**
 * What the user told the chat in their own words, so the app can copy it into the return.
 * A null field means the user did not say anything about it in the chat.
 */
data class ChatCollectedReturnData(
    val grossSalary: Long? = null,
    val hraExemption: Long? = null,
    val homeLoanInterest24b: Long? = null,
    val sec80c: Long? = null,
    val sec80dSelf: Long? = null,
    val sec80dParents: Long? = null,
    val nps80ccd1b: Long? = null,
    val educationLoan80e: Long? = null,
    val donations80g: Long? = null,
    val savingsInterest: Long? = null,
    val hasCapitalGains: Boolean? = null
)

class ConversationalTaxFilingBot {

    var currentStep = ChatStep.WELCOME
        private set

    var snapshot = LiveTaxComputationSnapshot()
        private set

    private var employerCount: Int = 1
    private var refundBankAsTold: String? = null
    private var citizenCategory: CitizenCategory = CitizenCategory.REGULAR_BELOW_60
    private var homeLoanPrincipal80c: Long = 0L
    private var other80cInvestments: Long = 0L
    private var sec80dSelf: Long = 0L
    private var donations: List<Section80GDonationInput> = emptyList()

    /** Fields the user has given in this chat. Profile syncs never overwrite these. */
    private val statedInChat = mutableSetOf<String>()

    /**
     * Brings in figures the app already has (Form 16, AIS/26AS sync, manual entry).
     * Anything the user has already told the chat is kept as they said it.
     */
    fun syncWithTaxpayerProfile(
        grossSalary: Long,
        hraExemption: Long = 0L,
        homeLoan24b: Long = 0L,
        sec80c: Long = 0L,
        sec80d: Long = 0L,
        nps80ccd1b: Long = 0L,
        savingsInterest: Long = 0L,
        taxpayerName: String = "",
        pan: String = "",
        tdsCredit: Long = 0L,
        citizenCategory: CitizenCategory = CitizenCategory.REGULAR_BELOW_60,
        sec80dParents: Long = 0L
    ) {
        this.citizenCategory = citizenCategory
        if (grossSalary <= 0L) return
        var s = snapshot
        if (SALARY !in statedInChat) s = s.copy(grossSalary = grossSalary)
        if (HRA !in statedInChat) s = s.copy(hraExemption = hraExemption, hraIsEstimate = false)
        if (HOME_LOAN !in statedInChat) {
            s = s.copy(homeLoanInterest24b = homeLoan24b, homeLoanIsEstimate = false)
        }
        if (SEC_80C !in statedInChat && HOME_LOAN !in statedInChat) {
            other80cInvestments = sec80c
            homeLoanPrincipal80c = 0L
        }
        if (SEC_80D !in statedInChat) {
            sec80dSelf = sec80d
            s = s.copy(healthInsurance80dParents = sec80dParents)
        }
        if (NPS !in statedInChat) s = s.copy(nps80ccd1b = nps80ccd1b)
        if (SAVINGS !in statedInChat) s = s.copy(savingsInterestIncome = savingsInterest)
        if (tdsCredit > 0L) s = s.copy(estimatedTdsCredit = tdsCredit)
        snapshot = s
        recalculateSnapshot()
        if (currentStep == ChatStep.WELCOME || currentStep == ChatStep.ASK_SALARY) {
            currentStep = if (sec80c > 0L || sec80d > 0L || nps80ccd1b > 0L || homeLoan24b > 0L) {
                ChatStep.COMPLETED_AWAITING_REVIEW
            } else {
                ChatStep.ASK_HRA_RENT
            }
        }
    }

    /** What the user has told the chat, for the app to copy into the return. */
    fun userStatedValues(): ChatCollectedReturnData = ChatCollectedReturnData(
        grossSalary = snapshot.grossSalary.takeIf { SALARY in statedInChat },
        hraExemption = snapshot.hraExemption.takeIf { HRA in statedInChat },
        homeLoanInterest24b = snapshot.homeLoanInterest24b.takeIf { HOME_LOAN in statedInChat },
        sec80c = snapshot.sec80cTotal.takeIf { SEC_80C in statedInChat || HOME_LOAN in statedInChat },
        sec80dSelf = sec80dSelf.takeIf { SEC_80D in statedInChat },
        sec80dParents = snapshot.healthInsurance80dParents.takeIf { SEC_80D in statedInChat },
        nps80ccd1b = snapshot.nps80ccd1b.takeIf { NPS in statedInChat },
        educationLoan80e = snapshot.educationLoan80e.takeIf { SEC_80E in statedInChat },
        donations80g = snapshot.donations80g.takeIf { SEC_80G in statedInChat },
        savingsInterest = snapshot.savingsInterestIncome.takeIf { SAVINGS in statedInChat },
        hasCapitalGains = snapshot.hasCapitalGains.takeIf { CAPITAL_GAINS in statedInChat }
    )

    fun getInitialGreeting(): List<ChatMessage> {
        val hasSalary = snapshot.grossSalary > 0L
        val greetingText = if (hasSalary) {
            "Namaste! I'm your ZeroTax copilot for AY 2026-27.\n\n" +
                "Your gross salary of ₹${formatInr(snapshot.grossSalary)} is already on file from your Form 16 or AIS sync, so you won't need to type it again. " +
                "I can compare the old and new regimes for you, look for deductions you haven't claimed, or walk through your return step by step."
        } else {
            "Namaste! I'm your ZeroTax copilot for AY 2026-27. Every figure I show comes from the tax engine on your phone.\n\n" +
                "Chat with me in plain words and I'll build your return, compare both regimes and point out deductions you can claim."
        }
        val replies = if (hasSalary) {
            listOf("What is my gross total income?", "Which regime is better for me?", "How can I save more tax?")
        } else {
            listOf("Start Filing Return", "Which regime is better for me?", "Can I claim HRA and home loan both?")
        }
        return listOf(ChatMessage(sender = ChatSender.BOT, text = greetingText, quickReplies = replies))
    }

    fun processUserMessage(userText: String): List<ChatMessage> {
        val clean = userText.trim()
        val lower = clean.lowercase()
        val botResponses = mutableListOf<ChatMessage>()
        val isQuestion = looksLikeQuestion(lower)

        // 1. Answer a question when the message is one. Step answers ("₹25,000 (Self & Family)")
        //    are not questions, so they don't trigger an explanation of the same topic.
        val queryResponse = if (isQuestion || currentStep == ChatStep.WELCOME || currentStep == ChatStep.COMPLETED_AWAITING_REVIEW) {
            answerTaxQueryIfPresent(lower)
        } else null
        if (queryResponse != null) {
            botResponses.add(queryResponse)
            if (currentStep == ChatStep.WELCOME) {
                if (snapshot.grossSalary > 0L) {
                    currentStep = ChatStep.ASK_HRA_RENT
                    botResponses.add(ChatMessage(sender = ChatSender.BOT, text = "When you're ready, let's go through your deductions.\n\n$HRA_QUESTION", quickReplies = HRA_REPLIES))
                    return botResponses
                }
                botResponses.add(
                    ChatMessage(
                        sender = ChatSender.BOT,
                        text = "Ready to build your return? We'll start with your salary.",
                        quickReplies = listOf("Start Filing Return", "Switched Jobs This Year (2 Form 16s)")
                    )
                )
                return botResponses
            }
            // A question in the middle of the flow doesn't answer the current step.
            return botResponses
        }

        val amount = CopilotQueryParser.parseAmount(clean)
        val saidNo = CopilotQueryParser.isNegative(clean)

        when (currentStep) {
            ChatStep.WELCOME -> {
                if (snapshot.grossSalary > 0L) {
                    currentStep = ChatStep.ASK_HRA_RENT
                    botResponses.add(
                        ChatMessage(
                            sender = ChatSender.BOT,
                            text = "Your gross salary of ₹${formatInr(snapshot.grossSalary)} is on file from your synced data.\n\n$HRA_QUESTION",
                            quickReplies = HRA_REPLIES
                        )
                    )
                } else {
                    currentStep = ChatStep.ASK_SALARY
                    botResponses.add(
                        ChatMessage(
                            sender = ChatSender.BOT,
                            text = "Let's start with your income for FY 2025-26 (AY 2026-27).\n\nWhat was your gross salary as per Form 16? Tell me if you changed jobs during the year.",
                            quickReplies = listOf("₹12,75,000", "₹15,00,000", "₹18,50,000", "Switched Jobs (2 Form 16s)")
                        )
                    )
                }
            }

            ChatStep.ASK_SALARY -> {
                if (lower.contains("switch") || lower.contains("2 form") || Regex("""\btwo\b""").containsMatchIn(lower)) {
                    employerCount = 2
                }
                if (amount <= 0L) {
                    if (snapshot.grossSalary > 0L) {
                        currentStep = ChatStep.ASK_HRA_RENT
                        botResponses.add(
                            ChatMessage(
                                sender = ChatSender.BOT,
                                text = "I'll use your gross salary of ₹${formatInr(snapshot.grossSalary)} from your synced data.\n\n$HRA_QUESTION",
                                quickReplies = HRA_REPLIES
                            )
                        )
                    } else {
                        botResponses.add(
                            ChatMessage(
                                sender = ChatSender.BOT,
                                text = if (employerCount > 1) {
                                    "Please add up the gross salary from both Form 16s and tell me the total (for example, ₹15,00,000)."
                                } else {
                                    "How much was your gross salary for the year? You can type it like ₹15,00,000 or 15 lakh."
                                }
                            )
                        )
                    }
                } else {
                    snapshot = snapshot.copy(grossSalary = amount)
                    statedInChat += SALARY
                    recalculateSnapshot()
                    currentStep = ChatStep.ASK_HRA_RENT
                    val jobNote = if (employerCount > 1) {
                        " from 2 employers. The standard deduction is allowed only once, so I've applied it once on the total."
                    } else "."
                    botResponses.add(
                        ChatMessage(
                            sender = ChatSender.BOT,
                            text = "Recorded gross salary: ₹${formatInr(amount)}$jobNote\n\n$HRA_QUESTION",
                            quickReplies = HRA_REPLIES
                        )
                    )
                }
            }

            ChatStep.ASK_HRA_RENT -> {
                if (saidNo) {
                    advanceTo(ChatStep.ASK_HOME_LOAN, botResponses)
                } else {
                    val monthlyRent = CopilotQueryParser.monthlyRent(clean)
                    if (monthlyRent <= 0L) {
                        botResponses.add(ChatMessage(sender = ChatSender.BOT, text = "How much rent do you pay each month?"))
                    } else {
                        val annualRent = monthlyRent * 12
                        // Only Delhi, Mumbai, Kolkata and Chennai get the 50% limit under Rule 2A.
                        val isMetro = METRO_CITIES.containsMatchIn(lower) || Regex("""\bmetro\b""").containsMatchIn(lower)
                        val hraExempt = HraAndInterestEngine.computeHraExemptionRule2A(
                            HraComputationInput(
                                actualHraReceived = snapshot.grossSalary / 4,
                                rentPaidTotal = annualRent,
                                salaryBasicPlusDa = snapshot.grossSalary / 2,
                                isMetroCity = isMetro
                            )
                        )
                        snapshot = snapshot.copy(hraExemption = hraExempt, hraIsEstimate = true)
                        statedInChat += HRA
                        recalculateSnapshot()
                        val landlordNote = if (annualRent > 1_00_000L) {
                            "\nYour rent is ₹${formatInr(annualRent)} a year, so your employer needs your landlord's PAN."
                        } else ""
                        botResponses.add(
                            ChatMessage(
                                sender = ChatSender.BOT,
                                text = "Estimated HRA exemption u/s 10(13A): ₹${formatInr(hraExempt)} (old regime only).\n" +
                                    "This estimate assumes your basic pay is half your salary and your HRA is a quarter of it. " +
                                    "Your Form 16 figures will replace it." + landlordNote,
                                attachedDataSummary = "HRA exemption (estimate): ₹${formatInr(hraExempt)}"
                            )
                        )
                        advanceTo(ChatStep.ASK_HOME_LOAN, botResponses)
                    }
                }
            }

            ChatStep.ASK_HOME_LOAN -> {
                if (saidNo) {
                    advanceTo(ChatStep.ASK_80C_INVESTMENTS, botResponses)
                } else if (amount <= 0L) {
                    botResponses.add(
                        ChatMessage(
                            sender = ChatSender.BOT,
                            text = "How much is your monthly EMI? If you have the lender's interest certificate, you can give the year's interest instead (for example, \"interest 1.8 lakh a year\")."
                        )
                    )
                } else {
                    if (lower.contains("interest")) {
                        val monthly = Regex("""/\s*mo|\bmonth""").containsMatchIn(lower)
                        val annualInterest = if (monthly) amount * 12 else amount
                        homeLoanPrincipal80c = 0L
                        snapshot = snapshot.copy(homeLoanInterest24b = min(annualInterest, 2_00_000L), homeLoanIsEstimate = false)
                        statedInChat += HOME_LOAN
                        recalculateSnapshot()
                        botResponses.add(
                            ChatMessage(
                                sender = ChatSender.BOT,
                                text = "Home loan interest u/s 24(b): ₹${formatInr(snapshot.homeLoanInterest24b)} (limit ₹2,00,000 for a self-occupied home, old regime only).\n" +
                                    "Include the principal you repaid in your 80C amount next.",
                                attachedDataSummary = "Sec 24(b): ₹${formatInr(snapshot.homeLoanInterest24b)}"
                            )
                        )
                    } else {
                        val impact = HomeLoanAndDeductionCalculator.calculateHomeLoanDeduction(amount)
                        homeLoanPrincipal80c = impact.sec80cPrincipalDeductionAllowed
                        snapshot = snapshot.copy(homeLoanInterest24b = impact.sec24bInterestDeductionAllowed, homeLoanIsEstimate = true)
                        statedInChat += HOME_LOAN
                        recalculateSnapshot()
                        botResponses.add(
                            ChatMessage(
                                sender = ChatSender.BOT,
                                text = "Estimated home loan benefit for an EMI of ₹${formatInr(amount)} a month (old regime only):\n" +
                                    "• Interest u/s 24(b): ₹${formatInr(impact.sec24bInterestDeductionAllowed)}\n" +
                                    "• Principal under 80C: ₹${formatInr(impact.sec80cPrincipalDeductionAllowed)}\n\n" +
                                    "This splits your EMI as a typical 20-year loan at 8.5%. Your lender's interest certificate has the exact figures.",
                                attachedDataSummary = "Home loan (estimate): ₹${formatInr(impact.totalHomeLoanDeduction)}"
                            )
                        )
                    }
                    advanceTo(ChatStep.ASK_80C_INVESTMENTS, botResponses)
                }
            }

            ChatStep.ASK_80C_INVESTMENTS -> {
                if (saidNo) {
                    advanceTo(ChatStep.ASK_HEALTH_INSURANCE_80D, botResponses)
                } else if (amount <= 0L) {
                    if (other80cInvestments > 0L) {
                        botResponses.add(ChatMessage(sender = ChatSender.BOT, text = "I'll keep the 80C amount from your synced data: ₹${formatInr(other80cInvestments)}."))
                        advanceTo(ChatStep.ASK_HEALTH_INSURANCE_80D, botResponses)
                    } else if (lower.contains("form 16") || lower.contains("auto")) {
                        botResponses.add(ChatMessage(sender = ChatSender.BOT, text = "I don't have an 80C figure from Form 16 yet. Tell me the amount, or sync Form 16 and I'll pick it up."))
                    } else {
                        botResponses.add(ChatMessage(sender = ChatSender.BOT, text = "How much did you put into 80C investments this year (PPF, ELSS, EPF, life insurance, tuition fees)?"))
                    }
                } else {
                    other80cInvestments = amount
                    statedInChat += SEC_80C
                    recalculateSnapshot()
                    val capNote = if (snapshot.sec80cTotal >= 1_50_000L) " You've reached the ₹1,50,000 limit." else ""
                    val principalNote = if (homeLoanPrincipal80c > 0L) " This includes ₹${formatInr(homeLoanPrincipal80c)} of home loan principal." else ""
                    botResponses.add(
                        ChatMessage(
                            sender = ChatSender.BOT,
                            text = "Section 80C claimed: ₹${formatInr(snapshot.sec80cTotal)} of ₹1,50,000 (old regime only).$principalNote$capNote"
                        )
                    )
                    advanceTo(ChatStep.ASK_HEALTH_INSURANCE_80D, botResponses)
                }
            }

            ChatStep.ASK_HEALTH_INSURANCE_80D -> {
                if (saidNo) {
                    advanceTo(ChatStep.ASK_NPS_INVESTMENT, botResponses)
                } else if (amount <= 0L) {
                    botResponses.add(ChatMessage(sender = ChatSender.BOT, text = "How much health insurance premium did you pay, and was it for you and your family, your parents, or both?"))
                } else {
                    val mentionsParents = Regex("""\b(parents?|mother|father|mom|dad|mummy|papa)\b""").containsMatchIn(lower)
                    val mentionsSelf = Regex("""\b(self|family|spouse|me|myself|both)\b""").containsMatchIn(lower)
                    val selfCap = if (citizenCategory == CitizenCategory.REGULAR_BELOW_60) 25_000L else 50_000L
                    val parentsCap = if (lower.contains("senior") || lower.contains("60+")) 50_000L else 25_000L
                    val (self, parents) = when {
                        mentionsParents && !mentionsSelf -> 0L to min(amount, parentsCap)
                        mentionsParents && mentionsSelf -> {
                            val s = min(amount, selfCap)
                            s to min(amount - s, parentsCap)
                        }
                        else -> min(amount, selfCap) to 0L
                    }
                    sec80dSelf = self
                    snapshot = snapshot.copy(healthInsurance80dParents = parents)
                    statedInChat += SEC_80D
                    recalculateSnapshot()
                    val overLimit = if (amount > self + parents) {
                        " The rest is above the limits (₹${formatInr(selfCap)} for you; ₹25,000 for parents, or ₹50,000 if either is 60 or older)."
                    } else ""
                    botResponses.add(
                        ChatMessage(
                            sender = ChatSender.BOT,
                            text = "Section 80D (old regime only): self and family ₹${formatInr(self)}, parents ₹${formatInr(parents)}.$overLimit"
                        )
                    )
                    advanceTo(ChatStep.ASK_NPS_INVESTMENT, botResponses)
                }
            }

            ChatStep.ASK_NPS_INVESTMENT -> {
                if (saidNo) {
                    advanceTo(ChatStep.ASK_EDUCATION_LOAN_80E, botResponses)
                } else if (amount <= 0L) {
                    botResponses.add(ChatMessage(sender = ChatSender.BOT, text = "How much did you put into NPS Tier-1 yourself this year?"))
                } else {
                    snapshot = snapshot.copy(nps80ccd1b = min(amount, 50_000L))
                    statedInChat += NPS
                    recalculateSnapshot()
                    botResponses.add(
                        ChatMessage(
                            sender = ChatSender.BOT,
                            text = "Claimed ₹${formatInr(snapshot.nps80ccd1b)} under 80CCD(1B) (limit ₹50,000, old regime only)."
                        )
                    )
                    advanceTo(ChatStep.ASK_EDUCATION_LOAN_80E, botResponses)
                }
            }

            ChatStep.ASK_EDUCATION_LOAN_80E -> {
                if (saidNo) {
                    advanceTo(ChatStep.ASK_DONATIONS_80G, botResponses)
                } else if (amount <= 0L) {
                    botResponses.add(ChatMessage(sender = ChatSender.BOT, text = "How much interest did you pay on the education loan this year? The bank's interest certificate shows it."))
                } else {
                    snapshot = snapshot.copy(educationLoan80e = amount)
                    statedInChat += SEC_80E
                    recalculateSnapshot()
                    botResponses.add(
                        ChatMessage(
                            sender = ChatSender.BOT,
                            text = "Claimed ₹${formatInr(amount)} of education loan interest under 80E (old regime only, no upper limit, for up to 8 years)."
                        )
                    )
                    advanceTo(ChatStep.ASK_DONATIONS_80G, botResponses)
                }
            }

            ChatStep.ASK_DONATIONS_80G -> {
                if (saidNo) {
                    advanceTo(ChatStep.ASK_SAVINGS_INTEREST, botResponses)
                } else if (amount <= 0L) {
                    botResponses.add(ChatMessage(sender = ChatSender.BOT, text = "How much did you donate, and to which fund or trust?"))
                } else {
                    val isCash = Regex("""\bcash\b""").containsMatchIn(lower)
                    val fullNoLimit = Regex("""pm\s*cares|pmnrf|prime\s+minister|national\s+(relief|defence|defense)""").containsMatchIn(lower)
                    val category = if (fullNoLimit) DonationCategory.HUNDRED_PERCENT_NO_LIMIT else DonationCategory.FIFTY_PERCENT_WITH_10PCT_CAP
                    donations = listOf(
                        Section80GDonationInput(
                            doneePan = "",
                            donationInCashRupees = if (isCash) amount else 0L,
                            donationOtherModeRupees = if (isCash) 0L else amount,
                            category = category
                        )
                    )
                    statedInChat += SEC_80G
                    recalculateSnapshot()
                    val note = when {
                        isCash && amount > 2_000L -> "Cash donations above ₹2,000 can't be claimed under 80G, so this one is not counted."
                        fullNoLimit -> "PM CARES and the national relief funds qualify at 100% with no limit."
                        else -> "I've counted it at 50% within the 10%-of-income limit, which covers most registered trusts. The trust's Form 10BE says which rule applies."
                    }
                    botResponses.add(
                        ChatMessage(
                            sender = ChatSender.BOT,
                            text = "Section 80G deduction: ₹${formatInr(snapshot.donations80g)} on a donation of ₹${formatInr(amount)} (old regime only). $note"
                        )
                    )
                    advanceTo(ChatStep.ASK_SAVINGS_INTEREST, botResponses)
                }
            }

            ChatStep.ASK_SAVINGS_INTEREST -> {
                val ttaName = if (citizenCategory == CitizenCategory.REGULAR_BELOW_60) "80TTA (limit ₹10,000)" else "80TTB (limit ₹50,000)"
                if (saidNo) {
                    snapshot = snapshot.copy(savingsInterestIncome = 0L)
                    statedInChat += SAVINGS
                    recalculateSnapshot()
                    advanceTo(ChatStep.ASK_CAPITAL_GAINS, botResponses)
                } else if (amount <= 0L) {
                    if (snapshot.savingsInterestIncome > 0L) {
                        botResponses.add(
                            ChatMessage(
                                sender = ChatSender.BOT,
                                text = "Your synced AIS shows ₹${formatInr(snapshot.savingsInterestIncome)} of savings interest. " +
                                    "It's added to your income, and the old regime deducts ₹${formatInr(snapshot.savingsExemption80tta)} of it under $ttaName."
                            )
                        )
                        advanceTo(ChatStep.ASK_CAPITAL_GAINS, botResponses)
                    } else {
                        botResponses.add(
                            ChatMessage(
                                sender = ChatSender.BOT,
                                text = "I don't have savings interest from AIS yet. How much interest did your savings accounts earn? Your bank's interest certificate or passbook shows it."
                            )
                        )
                    }
                } else {
                    snapshot = snapshot.copy(savingsInterestIncome = amount)
                    statedInChat += SAVINGS
                    recalculateSnapshot()
                    botResponses.add(
                        ChatMessage(
                            sender = ChatSender.BOT,
                            text = "Added ₹${formatInr(amount)} of savings interest to your income. The old regime deducts ₹${formatInr(snapshot.savingsExemption80tta)} of it under $ttaName."
                        )
                    )
                    advanceTo(ChatStep.ASK_CAPITAL_GAINS, botResponses)
                }
            }

            ChatStep.ASK_CAPITAL_GAINS -> {
                statedInChat += CAPITAL_GAINS
                val reply = if (saidNo) {
                    snapshot = snapshot.copy(hasCapitalGains = false, needsItr2 = false)
                    "Noted: no sales of shares, mutual funds or property this year."
                } else {
                    val smallEquityLtcg = lower.contains("under") &&
                        (lower.contains("1,25,000") || lower.contains("1.25") || lower.contains("125000"))
                    snapshot = snapshot.copy(hasCapitalGains = true, needsItr2 = !smallEquityLtcg)
                    if (smallEquityLtcg) {
                        "Noted: long-term gains on listed shares or equity funds under ₹1,25,000. These are tax-free under 112A and can still go in ITR-1. Keep your broker's capital gains statement handy."
                    } else {
                        "Noted: you have capital gains. Short-term gains, or long-term gains above ₹1,25,000, need ITR-2 instead of ITR-1. " +
                            "Upload your broker's or CAMS capital gains statement in Documents and the figures will be added from it."
                    }
                }
                botResponses.add(ChatMessage(sender = ChatSender.BOT, text = reply))
                advanceTo(ChatStep.ASK_BANK_DETAILS, botResponses)
            }

            ChatStep.ASK_BANK_DETAILS -> {
                refundBankAsTold = clean
                currentStep = ChatStep.COMPLETED_AWAITING_REVIEW
                recalculateSnapshot()
                botResponses.add(ChatMessage(sender = ChatSender.BOT, text = buildSummary(), quickReplies = listOf(REVIEW_REPLY)))
            }

            ChatStep.COMPLETED_AWAITING_REVIEW -> {
                botResponses.add(
                    ChatMessage(
                        sender = ChatSender.BOT,
                        text = "Your details are in. Open the Review screen to check every figure before you file. You can also ask me anything about your return here.",
                        quickReplies = listOf(REVIEW_REPLY, "Which regime is better for me?", "How can I save more tax?")
                    )
                )
            }
        }
        return botResponses
    }

    private fun buildSummary(): String {
        val s = snapshot
        val taxLine = if (s.estimatedTaxLiability == 0L && s.rebate87A > 0L) {
            "₹0 (rebate u/s 87A of ₹${formatInr(s.rebate87A)} applied)"
        } else {
            "₹${formatInr(s.estimatedTaxLiability)}"
        }
        val settlement = when {
            s.estimatedTdsCredit <= 0L -> "• TDS and taxes paid: not on file yet. Sync 26AS or add your Form 16 to see your refund or balance."
            s.estimatedRefundDue > 0L -> "• Refund due: ₹${formatInr(s.estimatedRefundDue)} (TDS on file ₹${formatInr(s.estimatedTdsCredit)})"
            s.estimatedBalancePayable > 0L -> "• Tax still to pay: ₹${formatInr(s.estimatedBalancePayable)} (TDS on file ₹${formatInr(s.estimatedTdsCredit)})"
            else -> "• The TDS on file covers your tax exactly."
        }
        val estimates = buildList {
            if (s.hraIsEstimate) add("HRA")
            if (s.homeLoanIsEstimate) add("home loan interest")
        }
        val isNew = s.recommendedRegime.startsWith("New")
        return buildString {
            append("Here's your return so far (AY 2026-27).\n\n")
            append("• Gross salary: ₹${formatInr(s.grossSalary)}\n")
            if (s.savingsInterestIncome > 0L) append("• Savings interest: ₹${formatInr(s.savingsInterestIncome)}\n")
            append("• Standard deduction u/s 16(ia): ₹${formatInr(s.standardDeduction)}\n")
            append("• Total deductions in the ${if (isNew) "new" else "old"} regime: ₹${formatInr(s.totalDeductionsClaimed)}\n")
            append("• Taxable income u/s 288A: ₹${formatInr(s.netTaxableIncome)}\n")
            append("• Tax: $taxLine\n")
            append(settlement).append('\n')
            refundBankAsTold?.let { append("• Refund bank you gave: $it. It must be pre-validated on the e-filing portal.\n") }
            append("\nNew regime tax ₹${formatInr(s.newRegimeTaxLiability)}, old regime tax ₹${formatInr(s.oldRegimeTaxLiability)}. ")
            append(if (isNew) "The new regime" else "The old regime")
            append(if (s.taxSavedByRecommendedRegime > 0L) " saves you ₹${formatInr(s.taxSavedByRecommendedRegime)}." else " is the default and costs the same.")
            if (estimates.isNotEmpty()) {
                append("\n\n")
                append(estimates.joinToString(" and ").replaceFirstChar { it.uppercase() })
                append(if (estimates.size > 1) " are estimates" else " is an estimate")
                append("; your Form 16 and certificates will replace them.")
            }
            if (s.needsItr2) append("\n\nBecause of your capital gains, this return needs ITR-2, not ITR-1.")
            append("\n\nPlease check every point on the Pre-Filing Review screen before final submission.")
        }
    }

    private fun advanceTo(step: ChatStep, out: MutableList<ChatMessage>) {
        currentStep = step
        val (text, replies) = when (step) {
            ChatStep.ASK_HOME_LOAN -> "Do you have a home loan on a house you own, where you pay EMIs?" to
                listOf("Yes, EMI ₹38,000/mo", "Yes, interest ₹1,80,000 a year", "No Home Loan")
            ChatStep.ASK_80C_INVESTMENTS -> "Did you make other 80C investments this year, such as PPF, ELSS, EPF, life insurance or children's tuition fees (limit ₹1,50,000)?" to
                listOf("Yes, ₹1,50,000", "Yes, ₹75,000", "EPF from Form 16", "No Other 80C")
            ChatStep.ASK_HEALTH_INSURANCE_80D -> "Do you pay health insurance premiums (80D) for yourself, your family or your parents?" to
                listOf("₹25,000 (Self & Family)", "₹50,000 (Senior Parents)", "₹75,000 (Self ₹25k + Senior Parents ₹50k)", "No Health Insurance")
            ChatStep.ASK_NPS_INVESTMENT -> "Do you put money into NPS Tier-1 yourself (80CCD(1B))? It gives up to ₹50,000 on top of the 80C limit in the old regime." to
                listOf("Yes, ₹50,000", "Yes, ₹25,000", "No NPS")
            ChatStep.ASK_EDUCATION_LOAN_80E -> "Did you pay interest on a higher-education loan for yourself, your spouse or your child (80E)?" to
                listOf("Yes, ₹40,000 interest", "Yes, ₹80,000 interest", "No Education Loan")
            ChatStep.ASK_DONATIONS_80G -> "Did you donate to PM CARES, a national relief fund or a registered charity (80G)?" to
                listOf("Yes, ₹10,000 to PM CARES", "Yes, ₹25,000 to a trust", "No Donations")
            ChatStep.ASK_SAVINGS_INTEREST -> "How much interest did your savings accounts earn? It counts as income, and the old regime lets you deduct up to ₹10,000 (₹50,000 for seniors)." to
                listOf("₹10,000", "Use AIS figure", "No Bank Interest")
            ChatStep.ASK_CAPITAL_GAINS -> "Did you sell any shares, mutual funds or property in FY 2025-26?" to
                listOf("No Stock Sales", "Yes, equity LTCG under ₹1,25,000", "Yes, other gains")
            ChatStep.ASK_BANK_DETAILS -> "Which bank account should your refund go to? It needs to be pre-validated on the e-filing portal." to
                listOf("My pre-validated bank on the portal", "Enter Bank Account Details")
            else -> return
        }
        out.add(ChatMessage(sender = ChatSender.BOT, text = text, quickReplies = replies))
    }

    private fun looksLikeQuestion(lower: String): Boolean =
        lower.contains('?') || QUESTION_START.containsMatchIn(lower)

    /** Answers common tax questions, using the engine's own figures where it can. */
    private fun answerTaxQueryIfPresent(query: String): ChatMessage? {
        return when {
            query.contains("gross") || query.contains("total income") || query.contains("my salary") || query.contains("my income") || query.contains("salary income") -> {
                val text = if (snapshot.grossSalary > 0L) {
                    val newResult = DeterministicIndianTaxEngine.computeNewRegime(engineInput())
                    "Your income on record:\n" +
                        "• Gross salary u/s 17(1): ₹${formatInr(snapshot.grossSalary)}\n" +
                        (if (snapshot.savingsInterestIncome > 0L) "• Savings interest: ₹${formatInr(snapshot.savingsInterestIncome)}\n" else "") +
                        "• Gross total income in the new regime, after the ₹75,000 standard deduction: ₹${formatInr(newResult.grossTotalIncome)}\n\n" +
                        "Would you like to review your deductions or compare the two regimes?"
                } else {
                    "I don't have your salary yet. Tell me the amount (for example, \"My salary is ₹15,00,000\") or sync Form 16."
                }
                ChatMessage(sender = ChatSender.BOT, text = text, isAdvisorTip = true, quickReplies = listOf("Which regime is better for me?", "How can I save more tax?"))
            }
            query.contains("which regime") || query.contains("compare regime") || query.contains("old vs new") || query.contains("regime is better") -> {
                val personal = if (snapshot.grossSalary > 0L) {
                    val winner = if (snapshot.recommendedRegime.startsWith("New")) "the new regime" else "the old regime"
                    "\n\nFor you, with what I have so far: new regime ₹${formatInr(snapshot.newRegimeTaxLiability)}, old regime ₹${formatInr(snapshot.oldRegimeTaxLiability)}, so $winner is better" +
                        (if (snapshot.taxSavedByRecommendedRegime > 0L) " by ₹${formatInr(snapshot.taxSavedByRecommendedRegime)}." else " (Sec 115BAC default).")
                } else ""
                ChatMessage(
                    sender = ChatSender.BOT,
                    text = "Old vs new regime for AY 2026-27:\n" +
                        "• New regime (Sec 115BAC): lower slab rates and no tax on salary up to ₹12,75,000 (₹75,000 standard deduction plus the 87A rebate). 80C, 80D, HRA and home loan interest are not allowed; employer NPS under 80CCD(2) still is.\n" +
                        "• Old regime: higher rates, but HRA, home loan interest, 80C, 80D, NPS 80CCD(1B), 80E and 80G all count. It usually wins only when these add up to a large amount." +
                        personal,
                    isAdvisorTip = true
                )
            }
            query.contains("both hra and home loan") || (query.contains("hra") && query.contains("home loan")) -> {
                ChatMessage(
                    sender = ChatSender.BOT,
                    text = "Can you claim BOTH HRA and Home Loan? Yes, in the old regime, when the facts support it, for example when your own house is in another city or too far from work and you rent near your job.\n" +
                        "1. HRA exemption u/s 10(13A) for the rent you pay.\n" +
                        "2. Home loan interest u/s 24(b) up to ₹2,00,000 and principal under 80C (within ₹1,50,000).\n" +
                        "Claiming both while living in your own house in the same city is likely to be questioned.",
                    isAdvisorTip = true
                )
            }
            query.contains("80d") || query.contains("health insurance") || query.contains("medical") -> {
                ChatMessage(
                    sender = ChatSender.BOT,
                    text = "Section 80D limits (old regime only):\n" +
                        "• You, your spouse and children: ₹25,000 a year (₹50,000 if you are 60 or older).\n" +
                        "• Parents: ₹25,000 a year, or ₹50,000 if either parent is 60 or older.\n" +
                        "• Preventive health check-ups: up to ₹5,000, inside those limits.\n" +
                        "The most you can claim is ₹1,00,000 a year.",
                    isAdvisorTip = true
                )
            }
            query.contains("80ccd") || query.contains("nps") -> {
                ChatMessage(
                    sender = ChatSender.BOT,
                    text = "NPS deductions:\n" +
                        "• 80CCD(1B): up to ₹50,000 for your own Tier-1 contributions, on top of the ₹1,50,000 80C limit. Old regime only. At the 30% rate this saves up to ₹15,600.\n" +
                        "• 80CCD(2): your employer's contribution, up to 14% of basic plus DA in the new regime (10% in the old regime for private employers). This works in both regimes.",
                    isAdvisorTip = true
                )
            }
            query.contains("80e") || query.contains("education loan") -> {
                ChatMessage(
                    sender = ChatSender.BOT,
                    text = "Section 80E: all the interest you pay on a higher-education loan for yourself, your spouse or your children is deductible, with no upper limit, for up to 8 years. Old regime only, and the loan must be from a bank or approved institution.",
                    isAdvisorTip = true
                )
            }
            query.contains("switched job") || query.contains("2 form 16") || query.contains("two form 16") -> {
                ChatMessage(
                    sender = ChatSender.BOT,
                    text = "When you change jobs mid-year, each employer may give you the ₹75,000 standard deduction and the lower slabs, so too little TDS is often cut. " +
                        "Add both Form 16s and ZeroTax combines them, applies the standard deduction once and shows any tax still due, so you can pay it before filing and avoid a 143(1) demand.",
                    isAdvisorTip = true
                )
            }
            query.contains("save more") || query.contains("tips") || query.contains("reduce tax") || query.contains("save tax") -> {
                val tips = mutableListOf("• Ask your employer about NPS under 80CCD(2). It cuts tax in both regimes.")
                if (snapshot.nps80ccd1b < 50_000L) tips.add("• Old regime: put up to ₹${formatInr(50_000L - snapshot.nps80ccd1b)} more into NPS Tier-1 under 80CCD(1B).")
                if (snapshot.sec80cTotal < 1_50_000L) tips.add("• Old regime: ₹${formatInr(1_50_000L - snapshot.sec80cTotal)} of the 80C limit is still unused.")
                if (snapshot.healthInsurance80d < 25_000L) tips.add("• Old regime: health insurance under 80D, up to ₹25,000 for your family and up to ₹50,000 for senior parents.")
                if (snapshot.grossSalary > 0L) {
                    tips.add("• With what I have now, the ${if (snapshot.recommendedRegime.startsWith("New")) "new" else "old"} regime gives you the lower tax.")
                }
                ChatMessage(sender = ChatSender.BOT, text = "Ways to save tax:\n" + tips.joinToString("\n"), isAdvisorTip = true)
            }
            else -> null
        }
    }

    private fun engineInput(): TaxpayerFinancialInput = TaxpayerFinancialInput(
        citizenCategory = citizenCategory,
        grossSalary = snapshot.grossSalary,
        exemptHraAndAllowancesSec10 = snapshot.hraExemption,
        selfOccupiedHomeLoanInterestSec24b = snapshot.homeLoanInterest24b,
        savingsBankInterest = snapshot.savingsInterestIncome,
        section80CInvestments = min(1_50_000L, homeLoanPrincipal80c + other80cInvestments),
        section80DSelfAndFamily = sec80dSelf,
        section80DParentsSenior = snapshot.healthInsurance80dParents,
        section80CCD1BSelfNps = snapshot.nps80ccd1b,
        section80EEducationLoanInterest = snapshot.educationLoan80e,
        donations80G = donations,
        assessmentYearProfile = AssessmentYearProfile.AY_2026_27
    )

    private fun recalculateSnapshot() {
        val input = engineInput()
        val newResult = DeterministicIndianTaxEngine.computeNewRegime(input)
        val oldResult = DeterministicIndianTaxEngine.computeOldRegime(input)
        val isNewBetter = newResult.totalTaxLiabilityRounded288B <= oldResult.totalTaxLiabilityRounded288B
        val active: RegimeComputationResult = if (isNewBetter) newResult else oldResult
        val tax = active.totalTaxLiabilityRounded288B
        val tds = snapshot.estimatedTdsCredit
        val interest = snapshot.savingsInterestIncome
        val tta = if (citizenCategory == CitizenCategory.REGULAR_BELOW_60) min(interest, 10_000L) else min(interest, 50_000L)
        val sec80g = if (donations.isEmpty()) 0L else {
            val withoutDonations = DeterministicIndianTaxEngine.computeOldRegime(input.copy(donations80G = emptyList()))
            oldResult.totalChapterVIADeductions - withoutDonations.totalChapterVIADeductions
        }

        val tips = mutableListOf<String>()
        if (snapshot.nps80ccd1b == 0L) tips.add("Old regime: NPS up to ₹50,000 under 80CCD(1B)")
        if (sec80dSelf == 0L && snapshot.healthInsurance80dParents == 0L) tips.add("Old regime: health insurance under 80D")
        tips.add("Both regimes: employer NPS under 80CCD(2)")

        snapshot = snapshot.copy(
            standardDeduction = active.standardDeduction,
            sec80cTotal = input.section80CInvestments,
            healthInsurance80d = sec80dSelf + snapshot.healthInsurance80dParents,
            savingsExemption80tta = tta,
            donations80g = sec80g,
            totalDeductionsClaimed = max(0L, snapshot.grossSalary + interest - active.netTaxableNormalIncomeRounded288A),
            netTaxableIncome = active.netTaxableNormalIncomeRounded288A,
            estimatedTaxLiability = tax,
            oldRegimeTaxLiability = oldResult.totalTaxLiabilityRounded288B,
            newRegimeTaxLiability = newResult.totalTaxLiabilityRounded288B,
            rebate87A = active.rebate87A,
            recommendedRegime = if (isNewBetter) "New Regime (Default u/s 115BAC)" else "Old Regime (With Exemptions)",
            taxSavedByRecommendedRegime = abs(oldResult.totalTaxLiabilityRounded288B - newResult.totalTaxLiabilityRounded288B),
            estimatedRefundDue = if (tds > 0L) max(0L, tds - tax) else 0L,
            estimatedBalancePayable = if (tds > 0L) max(0L, tax - tds) else 0L,
            proactiveTaxTips = tips
        )
    }

    companion object {
        private const val SALARY = "salary"
        private const val HRA = "hra"
        private const val HOME_LOAN = "homeLoan"
        private const val SEC_80C = "80c"
        private const val SEC_80D = "80d"
        private const val NPS = "nps"
        private const val SEC_80E = "80e"
        private const val SEC_80G = "80g"
        private const val SAVINGS = "savings"
        private const val CAPITAL_GAINS = "capitalGains"

        const val REVIEW_REPLY = "Review my return"
        private const val HRA_QUESTION = "Do you live in a rented home and pay rent? HRA is exempt u/s 10(13A) in the old regime."
        private val HRA_REPLIES = listOf("Yes, Rent ₹25,000/mo", "Yes, Rent ₹35,000/mo in Mumbai", "Yes, Rent ₹15,000/mo", "No Rented Home / Own House")
        private val METRO_CITIES = Regex("""\b(mumbai|bombay|delhi|kolkata|calcutta|chennai|madras)\b""")
        private val QUESTION_START = Regex("""^(what|which|how|why|can|could|should|is|are|does|explain|tell me|when|where)\b""")

        /** Indian digit grouping: 15,00,000 rather than 1,500,000. */
        fun formatInr(amount: Long): String {
            val negative = amount < 0
            val digits = abs(amount).toString()
            if (digits.length <= 3) return (if (negative) "-" else "") + digits
            val last3 = digits.takeLast(3)
            val rest = digits.dropLast(3).reversed().chunked(2).joinToString(",").reversed()
            return (if (negative) "-" else "") + "$rest,$last3"
        }
    }
}
