package `in`.zerotax.feature.aiextractor

import `in`.zerotax.core.model.CitizenCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationalTaxFilingBotTest {

    private fun botAt(step: ChatStep, salary: String = "15,00,000"): ConversationalTaxFilingBot {
        val bot = ConversationalTaxFilingBot()
        bot.processUserMessage("Start Filing Return")
        bot.processUserMessage(salary)
        val answers = linkedMapOf(
            ChatStep.ASK_HRA_RENT to "No Rented Home / Own House",
            ChatStep.ASK_HOME_LOAN to "No Home Loan",
            ChatStep.ASK_80C_INVESTMENTS to "No Other 80C",
            ChatStep.ASK_HEALTH_INSURANCE_80D to "No Health Insurance",
            ChatStep.ASK_NPS_INVESTMENT to "No NPS",
            ChatStep.ASK_EDUCATION_LOAN_80E to "No Education Loan",
            ChatStep.ASK_DONATIONS_80G to "No Donations",
            ChatStep.ASK_SAVINGS_INTEREST to "No Bank Interest",
            ChatStep.ASK_CAPITAL_GAINS to "No Stock Sales"
        )
        for ((s, answer) in answers) {
            if (bot.currentStep == step) break
            assertEquals(s, bot.currentStep)
            bot.processUserMessage(answer)
        }
        assertEquals(step, bot.currentStep)
        return bot
    }

    @Test
    fun completeFilingConversation() {
        val bot = ConversationalTaxFilingBot()
        assertEquals(ChatStep.WELCOME, bot.currentStep)

        val faq = bot.processUserMessage("Can I claim both HRA and Home Loan?")
        assertTrue(faq.any { it.text.contains("Can you claim BOTH HRA and Home Loan?") && it.isAdvisorTip })
        assertEquals(ChatStep.WELCOME, bot.currentStep)

        val res1 = bot.processUserMessage("Start Filing Return")
        assertEquals(ChatStep.ASK_SALARY, bot.currentStep)
        assertTrue(res1.first().text.contains("gross salary"))

        bot.processUserMessage("Switched Jobs, total 15,00,000 across two employers")
        assertEquals(ChatStep.ASK_HRA_RENT, bot.currentStep)
        assertEquals(15_00_000L, bot.snapshot.grossSalary)

        bot.processUserMessage("Yes, Rent ₹25,000/mo in Mumbai")
        assertEquals(ChatStep.ASK_HOME_LOAN, bot.currentStep)
        // Rule 2A on the stated assumption: basic 7.5L, HRA 3.75L, rent 3L - 75k = 2.25L, 50% cap 3.75L.
        assertEquals(2_25_000L, bot.snapshot.hraExemption)
        assertTrue(bot.snapshot.hraIsEstimate)

        bot.processUserMessage("Yes, interest ₹1,80,000 a year")
        assertEquals(ChatStep.ASK_80C_INVESTMENTS, bot.currentStep)
        assertEquals(1_80_000L, bot.snapshot.homeLoanInterest24b)
        assertFalse(bot.snapshot.homeLoanIsEstimate)

        bot.processUserMessage("Yes, ₹1,50,000")
        assertEquals(1_50_000L, bot.snapshot.sec80cTotal)

        bot.processUserMessage("₹75,000 (Self ₹25k + Senior Parents ₹50k)")
        assertEquals(75_000L, bot.snapshot.healthInsurance80d)
        assertEquals(50_000L, bot.snapshot.healthInsurance80dParents)

        bot.processUserMessage("Yes, ₹50,000")
        assertEquals(50_000L, bot.snapshot.nps80ccd1b)

        bot.processUserMessage("No Education Loan")
        bot.processUserMessage("No Donations")
        bot.processUserMessage("₹10,000")
        assertEquals(10_000L, bot.snapshot.savingsInterestIncome)
        assertEquals(10_000L, bot.snapshot.savingsExemption80tta)

        bot.processUserMessage("No Stock Sales")
        assertEquals(ChatStep.ASK_BANK_DETAILS, bot.currentStep)

        val done = bot.processUserMessage("State Bank of India (••••1234)")
        assertEquals(ChatStep.COMPLETED_AWAITING_REVIEW, bot.currentStep)
        val summary = done.first().text
        assertTrue(summary.contains("Pre-Filing Review screen before final submission"))
        assertTrue(summary.contains("HRA is an estimate"))
        // No TDS was given, so no refund is made up.
        assertEquals(0L, bot.snapshot.estimatedRefundDue)
        assertTrue(summary.contains("not on file yet"))

        // Old regime: salary 15L + 10k interest - 50k SD - 2.25L HRA = 12.35L; - 1.8L 24(b) = 10.55L;
        // VI-A 1.5L + 75k + 50k + 10k = 2.85L; taxable 7.70L. Tax 12,500 + 54,000 = 66,500 + 4% = 69,160.
        assertEquals(69_160L, bot.snapshot.oldRegimeTaxLiability)
        assertEquals("Old Regime (With Exemptions)", bot.snapshot.recommendedRegime)
        assertEquals(7_70_000L, bot.snapshot.netTaxableIncome)
    }

    @Test
    fun noDeductionsReturnUsesNewRegimeAndRebate() {
        val bot = botAt(ChatStep.ASK_BANK_DETAILS, salary = "12,00,000")
        val done = bot.processUserMessage("HDFC Bank (••••8819)")
        assertEquals(75_000L, bot.snapshot.standardDeduction)
        assertEquals(11_25_000L, bot.snapshot.netTaxableIncome)
        assertEquals(0L, bot.snapshot.estimatedTaxLiability)
        assertTrue(bot.snapshot.rebate87A > 0L)
        assertEquals("New Regime (Default u/s 115BAC)", bot.snapshot.recommendedRegime)
        assertTrue(done.first().text.contains("rebate u/s 87A"))
    }

    @Test
    fun taxDueIsNeverCalledRebated() {
        val bot = botAt(ChatStep.ASK_BANK_DETAILS, salary = "20 lakh")
        val text = bot.processUserMessage("SBI").first().text
        assertTrue(bot.snapshot.estimatedTaxLiability > 0L)
        assertFalse(text.contains("87A"))
    }

    @Test
    fun yesWithoutAmountAsksInsteadOfInventingOne() {
        val bot = botAt(ChatStep.ASK_80C_INVESTMENTS)
        val reply = bot.processUserMessage("Yes")
        assertEquals(ChatStep.ASK_80C_INVESTMENTS, bot.currentStep)
        assertEquals(0L, bot.snapshot.sec80cTotal)
        assertTrue(reply.first().text.startsWith("How much"))

        val bot2 = botAt(ChatStep.ASK_HRA_RENT)
        bot2.processUserMessage("yes I pay rent")
        assertEquals(ChatStep.ASK_HRA_RENT, bot2.currentStep)
        assertEquals(0L, bot2.snapshot.hraExemption)

        val bot3 = botAt(ChatStep.ASK_SAVINGS_INTEREST)
        bot3.processUserMessage("Use AIS figure")
        assertEquals(ChatStep.ASK_SAVINGS_INTEREST, bot3.currentStep)
        assertEquals(0L, bot3.snapshot.savingsExemption80tta)
    }

    @Test
    fun wordsContainingNoAreNotANo() {
        val bot = botAt(ChatStep.ASK_HRA_RENT)
        bot.processUserMessage("Yes, rent in Noida 20000")
        assertEquals(ChatStep.ASK_HOME_LOAN, bot.currentStep)
        // Noida is not one of the four metro cities, so the 40% limit applies:
        // basic 7.5L; rent 2.4L - 75k = 1.65L; HRA 3.75L; 40% 3L -> 1.65L.
        assertEquals(1_65_000L, bot.snapshot.hraExemption)
    }

    @Test
    fun bangaloreIsNotAMetroForHra() {
        val bot = botAt(ChatStep.ASK_HRA_RENT, salary = "10 lakh")
        bot.processUserMessage("Rent 40k per month in Bangalore")
        // basic 5L: rent 4.8L - 50k = 4.3L, HRA 2.5L, 40% = 2L -> 2L (50% would give 2.5L).
        assertEquals(2_00_000L, bot.snapshot.hraExemption)
    }

    @Test
    fun syncedDataFlowsInButNeverOverwritesWhatTheUserSaid() {
        val bot = ConversationalTaxFilingBot()
        bot.syncWithTaxpayerProfile(grossSalary = 18_00_000L, savingsInterest = 12_000L, tdsCredit = 2_00_000L)
        assertEquals(ChatStep.ASK_HRA_RENT, bot.currentStep)
        assertTrue(bot.getInitialGreeting().first().text.contains("18,00,000"))
        assertEquals(12_000L, bot.snapshot.savingsInterestIncome)
        // New regime on 18.12L: taxable 17.37L -> 20k + 40k + 60k + 27,400 = 1,47,400; with 4% cess 1,53,300.
        // TDS 2L on file -> refund 46,700.
        assertEquals(1_53_300L, bot.snapshot.newRegimeTaxLiability)
        assertEquals(46_700L, bot.snapshot.estimatedRefundDue)

        bot.processUserMessage("No Rented Home / Own House")
        bot.processUserMessage("No Home Loan")
        bot.processUserMessage("Yes, ₹1,00,000")
        assertEquals(1_00_000L, bot.snapshot.sec80cTotal)

        // The app syncs its own figures before every message; the chat's 80C must survive.
        bot.syncWithTaxpayerProfile(grossSalary = 18_00_000L, sec80c = 0L, savingsInterest = 12_000L, tdsCredit = 2_00_000L)
        assertEquals(1_00_000L, bot.snapshot.sec80cTotal)

        val stated = bot.userStatedValues()
        assertEquals(1_00_000L, stated.sec80c)
        assertNull(stated.grossSalary)
        assertNull(stated.savingsInterest)
    }

    @Test
    fun savingsInterestIsIncomeAndSeniorsGet80ttb() {
        val bot = ConversationalTaxFilingBot()
        bot.syncWithTaxpayerProfile(grossSalary = 9_00_000L, citizenCategory = CitizenCategory.SENIOR_60_TO_79)
        repeat(7) { bot.processUserMessage("No") }
        assertEquals(ChatStep.ASK_SAVINGS_INTEREST, bot.currentStep)
        val reply = bot.processUserMessage("₹60,000")
        assertEquals(50_000L, bot.snapshot.savingsExemption80tta)
        assertTrue(reply.first().text.contains("80TTB"))
    }

    @Test
    fun educationLoanAndDonationsReachTheTaxEngine() {
        val bot = botAt(ChatStep.ASK_EDUCATION_LOAN_80E, salary = "20 lakh")
        val before = bot.snapshot.oldRegimeTaxLiability
        bot.processUserMessage("Yes, ₹80,000 interest")
        assertTrue(bot.snapshot.oldRegimeTaxLiability < before)
        // 80,000 at the 30% rate plus 4% cess.
        assertEquals(24_960L, before - bot.snapshot.oldRegimeTaxLiability)

        bot.processUserMessage("Yes, ₹10,000 to PM CARES")
        assertEquals(10_000L, bot.snapshot.donations80g)

        val bot2 = botAt(ChatStep.ASK_DONATIONS_80G, salary = "20 lakh")
        bot2.processUserMessage("Yes, ₹25,000 to a trust")
        assertEquals(12_500L, bot2.snapshot.donations80g)

        val bot3 = botAt(ChatStep.ASK_DONATIONS_80G, salary = "20 lakh")
        bot3.processUserMessage("5000 in cash to a temple trust")
        assertEquals(0L, bot3.snapshot.donations80g)
    }

    @Test
    fun capitalGainsAreRecordedHonestly() {
        val bot = botAt(ChatStep.ASK_CAPITAL_GAINS)
        val reply = bot.processUserMessage("Yes, other gains")
        assertTrue(bot.snapshot.needsItr2)
        assertTrue(reply.first().text.contains("ITR-2"))
        assertFalse(reply.joinToString { it.text }.contains("cross-verified"))

        val bot2 = botAt(ChatStep.ASK_CAPITAL_GAINS)
        bot2.processUserMessage("Yes, equity LTCG under ₹1,25,000")
        assertFalse(bot2.snapshot.needsItr2)
        assertTrue(bot2.snapshot.hasCapitalGains)
    }

    @Test
    fun aQuestionMidFlowDoesNotAnswerTheStep() {
        val bot = botAt(ChatStep.ASK_HEALTH_INSURANCE_80D)
        val reply = bot.processUserMessage("What are the 80D limits?")
        assertEquals(ChatStep.ASK_HEALTH_INSURANCE_80D, bot.currentStep)
        assertEquals(0L, bot.snapshot.healthInsurance80d)
        assertTrue(reply.first().text.contains("Section 80D"))
        // The answer to the step is not mistaken for a question.
        val step = bot.processUserMessage("₹25,000 (Self & Family)")
        assertEquals(ChatStep.ASK_NPS_INVESTMENT, bot.currentStep)
        assertFalse(step.any { it.isAdvisorTip })
    }

    @Test
    fun regimeQuestionUsesTheUsersOwnFigures() {
        val bot = ConversationalTaxFilingBot()
        bot.syncWithTaxpayerProfile(grossSalary = 15_00_000L)
        val reply = bot.processUserMessage("Which regime is better?").first().text
        assertTrue(reply.contains("new regime ₹" + ConversationalTaxFilingBot.formatInr(bot.snapshot.newRegimeTaxLiability)))
    }

    @Test
    fun salaryNotations() {
        mapOf("9.36lpa" to 9_36_000L, "9.36 lakh" to 9_36_000L, "12.5 LPA" to 12_50_000L, "1.5cr" to 1_50_00_000L)
            .forEach { (typed, expected) ->
                val bot = ConversationalTaxFilingBot()
                bot.processUserMessage("Start Filing Return")
                bot.processUserMessage(typed)
                assertEquals(typed, expected, bot.snapshot.grossSalary)
            }
    }

    @Test
    fun indianNumberFormat() {
        assertEquals("15,00,000", ConversationalTaxFilingBot.formatInr(15_00_000L))
        assertEquals("1,25,000", ConversationalTaxFilingBot.formatInr(1_25_000L))
        assertEquals("999", ConversationalTaxFilingBot.formatInr(999L))
        assertEquals("1,50,00,000", ConversationalTaxFilingBot.formatInr(1_50_00_000L))
    }
}
