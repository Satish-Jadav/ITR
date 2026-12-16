package `in`.zerotax.feature.portalbridge

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class HardenedEphemeralPortalBridgeTest {

    private val testScope = CoroutineScope(Dispatchers.Default)
    private lateinit var bridge: HardenedEphemeralPortalBridge

    @Before
    fun setUp() {
        bridge = HardenedEphemeralPortalBridge(testScope)
        bridge.activePan = "ABCDE1234F"
    }

    @Test
    fun testParsePrefillJsonExtractsSalaryAndOtherIncome() {
        val prefillJson = """
            {
                "tdsOnSalaries": [
                    {
                        "id": "SAL-01",
                        "employerOrDeductorOrCollecterName": "Tech Corp India Ltd",
                        "tanOfEmployer": "MUMB12345E",
                        "incomeChargeableUnderSalaries": 1250000,
                        "totalTDSSal": 112000
                    }
                ],
                "tdsOnOthThanSalaries": [
                    {
                        "id": "BANK-01",
                        "deductorName": "State Bank of India",
                        "tanOfDeductor": "DELH09876F",
                        "grossAmount": 45000,
                        "tdsDeducted": 4500
                    }
                ]
            }
        """.trimIndent()

        val parsed = bridge.parsePayloadToTransactions(prefillJson, PayloadType.PREFILL_JSON)
        assertEquals(2, parsed.size)

        val sal = parsed.first { it.category == `in`.zerotax.core.model.AisCategory.SALARY }
        assertEquals("Tech Corp India Ltd", sal.reportingEntity)
        assertEquals(1250000L, sal.grossAmount)
        assertEquals(112000L, sal.tdsWithheld)

        val bank = parsed.first { it.category == `in`.zerotax.core.model.AisCategory.SAVINGS_INTEREST }
        assertEquals("State Bank of India", bank.reportingEntity)
        assertEquals(45000L, bank.grossAmount)
        assertEquals(4500L, bank.tdsWithheld)
    }

    @Test
    fun testParseAisTisJsonExtractsDividendAndSecurities() {
        val aisJson = """
            {
                "transactions": [
                    {
                        "id": "AIS-DIV-1",
                        "category": "DIVIDENDS",
                        "deductorOrIssuerName": "TCS Ltd",
                        "deductorTan": "MUMT00001A",
                        "grossAmount": 15000,
                        "tdsWithheld": 1500,
                        "transactionDate": "2026-01-15"
                    },
                    {
                        "id": "AIS-SEC-1",
                        "category": "SALE_OF_SECURITIES",
                        "deductorOrIssuerName": "Zerodha Broking",
                        "deductorTan": "BLRZ00002B",
                        "grossAmount": 85000,
                        "tdsWithheld": 0,
                        "transactionDate": "2026-02-20"
                    }
                ]
            }
        """.trimIndent()

        val parsed = bridge.parsePayloadToTransactions(aisJson, PayloadType.AIS_TIS_JSON)
        assertEquals(2, parsed.size)
        assertEquals(`in`.zerotax.core.model.AisCategory.DIVIDENDS, parsed[0].category)
        assertEquals(15000L, parsed[0].grossAmount)
        assertEquals(`in`.zerotax.core.model.AisCategory.SALE_OF_SECURITIES, parsed[1].category)
        assertEquals(85000L, parsed[1].grossAmount)
    }

    @Test
    fun testParseForm26asExtractsPartA() {
        val form26asJson = """
            {
                "partA": [
                    {
                        "id": "26AS-A1",
                        "deductorName": "Infosys Ltd",
                        "tan": "BLRI12345C",
                        "totalAmountCredited": 950000,
                        "totalTdsDeducted": 75000
                    }
                ]
            }
        """.trimIndent()

        val parsed = bridge.parsePayloadToTransactions(form26asJson, PayloadType.FORM_26AS_JSON)
        assertEquals(1, parsed.size)
        assertEquals("Infosys Ltd", parsed[0].reportingEntity)
        assertEquals(950000L, parsed[0].grossAmount)
        assertEquals(75000L, parsed[0].tdsWithheld)
    }

    @Test
    fun testActivePanIsConfiguredProperly() {
        assertEquals("ABCDE1234F", bridge.activePan)
    }

    @Test
    fun testParsePrefillJsonWithZeroTdsAndGrossSalaryFallback() {
        val zeroTdsPrefill = """
            {
                "pan": "ABCPE1234F",
                "grossSalary": 896645,
                "employerName": "Private Enterprise Ltd",
                "employerTan": "PUNE09988G",
                "tdsOnSalaries": []
            }
        """.trimIndent()

        val parsed = bridge.parsePayloadToTransactions(zeroTdsPrefill, PayloadType.PREFILL_JSON)
        assertEquals(1, parsed.size)
        val sal = parsed[0]
        assertEquals(`in`.zerotax.core.model.AisCategory.SALARY, sal.category)
        assertEquals(896645L, sal.grossAmount)
        assertEquals(0L, sal.tdsWithheld)
        assertEquals("Private Enterprise Ltd", sal.reportingEntity)
    }

    @Test
    fun testParseItr1JsonWithSec17_1AndBankDetails() {
        val itr1Json = """
            {
                "ITR": {
                    "ITR1": {
                        "PersonalInfo": {
                            "AssesseeName": "SATISH JADAV",
                            "EmployerCategory": "OTH"
                        },
                        "ITR1_IncomeDeductions": {
                            "GrossSalary": {
                                "Sec17_1": 896645,
                                "Sec17_2": 0,
                                "Sec17_3": 0
                            },
                            "IncomeChargeableUnderSalaries": 821645
                        },
                        "BankAccountDtls": {
                            "AddtnlBankDetails": [
                                {
                                    "BankAccountNo": "123456789012",
                                    "IFSC": "SBIN0001234",
                                    "BankName": "State Bank of India"
                                }
                            ]
                        }
                    }
                }
            }
        """.trimIndent()

        val parsed = bridge.parsePayloadToTransactions(itr1Json, PayloadType.PREFILL_JSON)
        assertEquals(1, parsed.size)
        val sal = parsed[0]
        assertEquals(`in`.zerotax.core.model.AisCategory.SALARY, sal.category)
        assertEquals(896645L, sal.grossAmount)
        assertEquals("SATISH JADAV", sal.reportingEntity)
        assertEquals("123456789012", HardenedEphemeralPortalBridge.latestCapturedBankAccount)
        assertEquals("SBIN0001234", HardenedEphemeralPortalBridge.latestCapturedBankIfsc)
        assertEquals("State Bank of India", HardenedEphemeralPortalBridge.latestCapturedBankName)
    }

    @Test
    fun testTrustedPortalUrlNeedsHttpsAndAllowedHost() {
        assertTrue(HardenedEphemeralPortalBridge.isTrustedPortalUrl("https://eportal.incometax.gov.in/iec/foservices/#/dashboard"))
        assertFalse(HardenedEphemeralPortalBridge.isTrustedPortalUrl("http://eportal.incometax.gov.in/"))
        assertFalse(HardenedEphemeralPortalBridge.isTrustedPortalUrl("https://eportal.incometax.gov.in.evil.example/"))
        assertFalse(HardenedEphemeralPortalBridge.isTrustedPortalUrl("https://evil.example/?x=eportal.incometax.gov.in"))
        assertFalse(HardenedEphemeralPortalBridge.isTrustedPortalUrl("https://eportal.incometax.gov.in@evil.example/"))
        assertFalse(HardenedEphemeralPortalBridge.isTrustedPortalUrl("https://eportal.incometax.gov.in:8443/"))
        assertFalse(HardenedEphemeralPortalBridge.isTrustedPortalUrl("javascript:alert(1)"))
        assertFalse(HardenedEphemeralPortalBridge.isTrustedPortalUrl(null))
    }

    @Test
    fun testBridgeRejectsCallsWithoutTokenOrOffPortal() {
        val token = bridge.bridgeTokenForTest()
        // No trusted top frame yet.
        assertFalse(bridge.isBridgeCallAllowed(token))

        bridge.onMainFrameStarted("https://eportal.incometax.gov.in/iec/foservices/")
        assertTrue(bridge.isBridgeCallAllowed(token))
        // An iframe without the token, or with a guess, is refused.
        assertFalse(bridge.isBridgeCallAllowed(null))
        assertFalse(bridge.isBridgeCallAllowed(""))
        assertFalse(bridge.isBridgeCallAllowed("0".repeat(64)))

        // Once the top frame leaves the portal, even the real token stops working.
        bridge.onMainFrameStarted("https://evil.example/")
        assertFalse(bridge.isBridgeCallAllowed(token))
    }
}
