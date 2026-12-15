package `in`.zerotax.feature.portalbridge

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebChromeClient
import `in`.zerotax.core.model.AisCategory
import `in`.zerotax.core.model.AisTransactionRecord
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

enum class PayloadType { PREFILL_JSON, FORM_26AS_JSON, AIS_TIS_JSON, PORTAL_PROFILE_JSON }

data class PortalAutoFillPayload(
    val pan: String,
    val assessmentYear: String = "2026-27",
    val optOutNewRegime: Boolean = false,
    val grossSalary: Long,
    val sec10Exemptions: Long = 0L,
    val standardDeduction: Long = 75_000L,
    val netSalary: Long,
    val deductions80C: Long = 0L,
    val deductions80D: Long = 0L,
    val deductions80CCD2: Long = 0L,
    val tdsClaimed: Long = 0L,
    val selfAssessmentTaxPaid: Long = 0L,
    val bankAccountNo: String = "",
    val bankIfsc: String = ""
)

sealed interface PortalBridgeState {
    data object Idle : PortalBridgeState
    data object AwaitingUserOtp : PortalBridgeState
    data class CapturingPayloads(val captured: Set<PayloadType>) : PortalBridgeState
    data class CompletedAndSanitized(val payloads: Map<PayloadType, String>) : PortalBridgeState
    data class AutoFillCompleted(val fieldsPopulatedCount: Int) : PortalBridgeState
    data class OfflineFallbackTriggered(val reason: String) : PortalBridgeState
}

class HardenedEphemeralPortalBridge(private val scope: CoroutineScope) {
    private val _state = MutableStateFlow<PortalBridgeState>(PortalBridgeState.Idle)
    val state: StateFlow<PortalBridgeState> = _state
    private val capturedPayloads = mutableMapOf<PayloadType, String>()
    private var watchdogJob: Job? = null
    var activePan: String = ""

    // The JS bridge is visible to every frame in the WebView, including cross-origin
    // iframes. Calls are accepted only with this per-session token, which is put only
    // into the top frame and only while that frame is on an allowed portal origin.
    private val bridgeToken: String = java.security.SecureRandom().let { rnd ->
        ByteArray(32).also { rnd.nextBytes(it) }.joinToString("") { "%02x".format(it) }
    }

    @Volatile
    private var mainFrameTrusted: Boolean = false

    /** Called with each top-frame navigation; only https pages on [ALLOWED_HOSTS] may use the bridge. */
    internal fun onMainFrameStarted(url: String?) {
        mainFrameTrusted = isTrustedPortalUrl(url)
    }

    internal fun isBridgeCallAllowed(token: String?): Boolean {
        if (!mainFrameTrusted || token == null) return false
        return java.security.MessageDigest.isEqual(
            token.toByteArray(Charsets.UTF_8),
            bridgeToken.toByteArray(Charsets.UTF_8)
        )
    }

    internal fun bridgeTokenForTest(): String = bridgeToken

    private fun bridgeTokenScript(): String = """
        (function() {
            try {
                if (window.top !== window.self) return;
                if (!Object.prototype.hasOwnProperty.call(window, '__ztBridgeToken')) {
                    Object.defineProperty(window, '__ztBridgeToken', {
                        value: '$bridgeToken', writable: false, enumerable: false, configurable: false
                    });
                }
            } catch (e) {}
        })();
    """.trimIndent()

    companion object {
        val ALLOWED_HOSTS = setOf(
            "eportal.incometax.gov.in",
            "www.incometax.gov.in",
            "incometax.gov.in",
            "contents.tdscpc.gov.in",
            "ais.insight.gov.in",
            "insight.gov.in"
        )
        const val PORTAL_TIMEOUT_MS = 15_000L

        /** True only for https URLs on an allowed portal host, default port, no user info. */
        fun isTrustedPortalUrl(url: String?): Boolean {
            if (url.isNullOrBlank()) return false
            val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return false
            if (!"https".equals(uri.scheme, ignoreCase = true)) return false
            if (uri.rawUserInfo != null) return false
            if (uri.port != -1 && uri.port != 443) return false
            val host = uri.host?.lowercase() ?: return false
            return ALLOWED_HOSTS.contains(host)
        }
        // VUL-09 FIX: Extend Aadhaar scrub regex to also cover hyphen and dot separators.
        // Original \s? only matched spaces; attackers could bypass with "1234-5678-9012" format.
        val AADHAAR_SCRUB_REGEX = Regex("""\b\d{4}[\s\-.]?\d{4}[\s\-.]?\d{4}\b""")

        private var _isSessionActive = false

        fun isPortalSessionActive(): Boolean = _isSessionActive

        fun setPortalSessionActive(active: Boolean) {
            _isSessionActive = active
        }

        /**
         * Deduplicates transaction records across multiple portal payloads (Prefill, 26AS, AIS, DOM)
         * to prevent double or triple counting of gross salary, interest, and TDS credits.
         */
        fun deduplicateTransactions(transactions: List<AisTransactionRecord>): List<AisTransactionRecord> {
            if (transactions.isEmpty()) return emptyList()

            val deduped = mutableListOf<AisTransactionRecord>()

            // 1. Deduplicate SALARY records by employer identifier (TAN or employer name)
            val salaryRecords = transactions.filter { it.category == AisCategory.SALARY }
            val salaryByEmployer = salaryRecords.groupBy { rec ->
                val tan = rec.accountOrFolioNumber.trim().uppercase()
                if (tan.isNotBlank() && !tan.startsWith("TAN-") && !tan.startsWith("ITD-")) tan
                else rec.reportingEntity.trim().uppercase()
            }
            salaryByEmployer.forEach { (_, records) ->
                val best = records.maxByOrNull { it.grossAmount } ?: records.first()
                val maxTds = records.maxOfOrNull { it.tdsWithheld } ?: best.tdsWithheld
                deduped.add(best.copy(tdsWithheld = maxTds))
            }

            // 2. Deduplicate INTEREST records (SAVINGS_INTEREST, TIME_DEPOSIT_INTEREST)
            val interestRecords = transactions.filter {
                it.category == AisCategory.SAVINGS_INTEREST || it.category == AisCategory.TIME_DEPOSIT_INTEREST
            }
            val interestByAccount = interestRecords.groupBy { rec ->
                val acct = rec.accountOrFolioNumber.trim().uppercase()
                val entity = rec.reportingEntity.trim().uppercase()
                if (acct.isNotBlank() && !acct.startsWith("ITD-") && !acct.startsWith("SB-") && !acct.startsWith("ACCT-")) acct
                else entity
            }
            interestByAccount.forEach { (_, records) ->
                val best = records.maxByOrNull { it.grossAmount } ?: records.first()
                val maxTds = records.maxOfOrNull { it.tdsWithheld } ?: best.tdsWithheld
                deduped.add(best.copy(tdsWithheld = maxTds))
            }

            // 3. Other categories (DIVIDENDS, SALE_OF_SECURITIES, RENT_RECEIVED, etc.)
            val otherRecords = transactions.filter {
                it.category != AisCategory.SALARY &&
                it.category != AisCategory.SAVINGS_INTEREST &&
                it.category != AisCategory.TIME_DEPOSIT_INTEREST
            }
            val otherByEntity = otherRecords.groupBy {
                "${it.category.name}_${it.accountOrFolioNumber}_${it.reportingEntity}"
            }
            otherByEntity.forEach { (_, records) ->
                val best = records.maxByOrNull { it.grossAmount } ?: records.first()
                deduped.add(best)
            }

            return deduped
        }

        var latestCapturedCaMembership: String = ""
        var latestCapturedCaName: String = ""
        var latestCapturedCaFirm: String = ""
        var latestCapturedBankName: String = ""
        var latestCapturedBankAccount: String = ""
        var latestCapturedBankIfsc: String = ""
    }

    var capturedCaMembership: String = ""
    var capturedCaName: String = ""
    var capturedCaFirm: String = ""

    @SuppressLint("SetJavaScriptEnabled")
    fun configureIsolatedWebView(webView: WebView, onProgress: ((Int) -> Unit)? = null) {
        // This WebView holds the user's signed-in Income Tax portal session, so allow
        // chrome://inspect only on debug builds, never on a release install.
        val isDebuggableBuild =
            (webView.context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        WebView.setWebContentsDebuggingEnabled(isDebuggableBuild)
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = false
            saveFormData = false
            allowFileAccess = false
            allowContentAccess = false
            cacheMode = WebSettings.LOAD_NO_CACHE
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                onProgress?.invoke(newProgress)
            }
        }
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return true
                return !isTrustedPortalUrl(url)
            }
            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                onMainFrameStarted(url)
            }
            override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, errorResponse: WebResourceResponse?) {
                val code = errorResponse?.statusCode ?: 0
                if (request?.isForMainFrame == true && code in listOf(500, 502, 503, 504, 429)) {
                    triggerOfflineFallback("Portal HTTP $code Maintenance/Overload")
                }
            }
            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                if (request?.isForMainFrame == true) {
                    triggerOfflineFallback(error?.description?.toString() ?: "Network unreachable")
                }
            }
            override fun onPageFinished(view: WebView?, url: String?) {
                onMainFrameStarted(url)
                if (!isTrustedPortalUrl(url)) return
                view?.evaluateJavascript(bridgeTokenScript(), null)
                view?.evaluateJavascript(getReadOnlyInterceptorScript(), null)
                _state.value = PortalBridgeState.AwaitingUserOtp
                if (activePan.isNotBlank()) {
                    view?.let { injectPanLoginScript(it, activePan) }
                }
                if (url?.contains("dashboard", ignoreCase = true) == true || url?.contains("efile", ignoreCase = true) == true) {
                    view?.let { injectFetchLivePrefillAndAisScript(it, "2026-27") }
                }
            }
        }
        webView.setDownloadListener { url, _, _, mimeType, _ ->
            val downloadUri = runCatching { android.net.Uri.parse(url) }.getOrNull()
            val isPortalDownload = downloadUri?.scheme.equals("https", ignoreCase = true) &&
                ALLOWED_HOSTS.contains(downloadUri?.host?.lowercase())
            if (isPortalDownload && (url.endsWith(".json", ignoreCase = true) || mimeType.contains("json", ignoreCase = true))) {
                scope.launch(Dispatchers.IO) {
                    try {
                        val connection = java.net.URL(url).openConnection()
                        val cookies = CookieManager.getInstance().getCookie(url)
                        if (!cookies.isNullOrBlank()) {
                            connection.setRequestProperty("Cookie", cookies)
                        }
                        val content = connection.getInputStream().bufferedReader().use { it.readText() }
                        withContext(Dispatchers.Default) {
                            handleInterceptedJson(url, content)
                        }
                    } catch (e: Exception) {}
                }
            }
        }
        webView.addJavascriptInterface(PortalJsBridge(), "ZeroTaxClientBridge")
    }

    fun getCapturedPayloads(): Map<PayloadType, String> = synchronized(capturedPayloads) { HashMap(capturedPayloads) }

    fun parsePayloadToTransactions(sanitizedJson: String, type: PayloadType): List<AisTransactionRecord> {
        val results = mutableListOf<AisTransactionRecord>()
        try {
            val root = JSONObject(sanitizedJson)

            // Extract Authorized Chartered Accountant (CA) details if attached to taxpayer account
            val caArray = root.optJSONArray("caDetails")
                ?: root.optJSONArray("authorizedRepresentative")
                ?: root.optJSONArray("myCaList")
                ?: root.optJSONObject("profile")?.optJSONArray("caDetails")
            val caDirect = root.optJSONObject("caDetails")
                ?: root.optJSONObject("authorizedRepresentative")
                ?: root.optJSONObject("myCa")
                ?: root.optJSONObject("profile")?.optJSONObject("caDetails")
                ?: (if (caArray != null && caArray.length() > 0) caArray.optJSONObject(0) else null)

            if (caDirect != null) {
                val mem = caDirect.optString("membershipNo",
                    caDirect.optString("caMembershipNo",
                        caDirect.optString("membershipNum",
                            caDirect.optString("caRegistrationNo", ""))))
                val name = caDirect.optString("caName",
                    caDirect.optString("repName",
                        caDirect.optString("auditorName",
                            caDirect.optString("name", ""))))
                val firm = caDirect.optString("firmName",
                    caDirect.optString("firmRegistrationNo",
                        caDirect.optString("firmRegNum",
                            caDirect.optString("firm", ""))))
                if (mem.isNotBlank()) {
                    capturedCaMembership = mem
                    latestCapturedCaMembership = mem
                    ItdTransactionFetcher.attachedCaMembership = mem
                }
                if (name.isNotBlank()) {
                    capturedCaName = name
                    latestCapturedCaName = name
                    ItdTransactionFetcher.attachedCaName = name
                }
                if (firm.isNotBlank()) {
                    capturedCaFirm = firm
                    latestCapturedCaFirm = firm
                    ItdTransactionFetcher.attachedCaFirm = firm
                }
            }

            // 1. Direct official ITR Filing JSON (ITR-1 / ITR-2 / ITR-4 downloaded from portal)
            val itrObj = root.optJSONObject("ITR") ?: root
            val itrDoc = itrObj.optJSONObject("ITR1")
                ?: itrObj.optJSONObject("ITR2")
                ?: itrObj.optJSONObject("ITR4")
                ?: (if (root.has("ITR1_IncomeDeductions") || root.has("IncomeDeductions") || root.has("GrossSalary") || root.has("grossSalary") || root.has("grossTotalIncome")) root else null)

            // Extract Bank Details from ITR / Prefill if present
            val bankArr = root.optJSONArray("bankAccounts")
                ?: root.optJSONObject("BankAccountDtls")?.optJSONArray("AddtnlBankDetails")
                ?: itrDoc?.optJSONObject("BankAccountDtls")?.optJSONArray("AddtnlBankDetails")
                ?: itrDoc?.optJSONArray("bankAccounts")
                ?: root.optJSONArray("BankAccountDtls")
            if (bankArr != null && bankArr.length() > 0) {
                val bankItem = bankArr.getJSONObject(0)
                val accNo = bankItem.optString("BankAccountNo", bankItem.optString("accountNumber", ""))
                val ifsc = bankItem.optString("IFSC", bankItem.optString("ifscCode", ""))
                val bName = bankItem.optString("BankName", bankItem.optString("bankName", ""))
                if (accNo.isNotBlank()) {
                    latestCapturedBankAccount = accNo
                    latestCapturedBankIfsc = ifsc
                    latestCapturedBankName = bName
                }
            } else {
                val bankObj = root.optJSONObject("bankAccount")
                    ?: root.optJSONObject("BankAccountDtls")
                    ?: itrDoc?.optJSONObject("BankAccountDtls")
                    ?: itrDoc?.optJSONObject("bankAccount")
                if (bankObj != null) {
                    val accNo = bankObj.optString("BankAccountNo", bankObj.optString("accountNumber", ""))
                    val ifsc = bankObj.optString("IFSC", bankObj.optString("ifscCode", ""))
                    val bName = bankObj.optString("BankName", bankObj.optString("bankName", ""))
                    if (accNo.isNotBlank()) {
                        latestCapturedBankAccount = accNo
                        latestCapturedBankIfsc = ifsc
                        latestCapturedBankName = bName
                    }
                }
            }

            if (itrDoc != null) {
                val incDed = itrDoc.optJSONObject("ITR1_IncomeDeductions")
                    ?: itrDoc.optJSONObject("IncomeDeductions")
                    ?: itrDoc.optJSONObject("ScheduleS")
                    ?: itrDoc

                // GrossSalary can be a nested JSONObject or scalar Long
                val grossSalObj = incDed.optJSONObject("GrossSalary") ?: root.optJSONObject("GrossSalary")
                val grossSal = when {
                    grossSalObj != null -> {
                        val sec171 = grossSalObj.optLong("Sec17_1", grossSalObj.optLong("Sec171", 0L))
                        val totalGross = grossSalObj.optLong("TotalGrossSalary", 0L)
                        val sal = grossSalObj.optLong("Salary", 0L)
                        val sec172 = grossSalObj.optLong("Sec17_2", 0L)
                        val sec173 = grossSalObj.optLong("Sec17_3", 0L)
                        maxOf(totalGross, sec171 + sec172 + sec173, sal)
                    }
                    else -> {
                        val gSal = incDed.optLong("GrossSalary", 0L)
                        val sal = incDed.optLong("Salary", 0L)
                        val sec17 = incDed.optLong("Sec17_1", 0L)
                        val incChrgSal = incDed.optLong("IncomeChargeableUnderSalaries", incDed.optLong("IncChrgSal", 0L))
                        val gti = incDed.optLong("GrossTotalIncome", incDed.optLong("GrossTotIncome", 0L))
                        maxOf(gSal, sal, sec17, incChrgSal, gti)
                    }
                }.let { candidate ->
                    if (candidate > 0L) candidate
                    else {
                        val partB = itrDoc.optJSONObject("PartB_TI") ?: itrObj.optJSONObject("PartB_TI") ?: root.optJSONObject("PartB_TI")
                        val partBGti = partB?.optLong("GrossTotalIncome", partB.optLong("GrossTotIncome", partB.optLong("TotalIncome", 0L))) ?: 0L
                        val rootGross = root.optLong("grossSalary", root.optLong("grossTotalIncome", root.optLong("totalGrossSalary", root.optLong("salary", root.optLong("incomeChargeableUnderSalaries", root.optLong("totalIncome", 0L))))))
                        maxOf(partBGti, rootGross)
                    }
                }

                val employerCategory = itrDoc.optJSONObject("PersonalInfo")?.optString("EmployerCategory", "OTH") ?: "OTH"
                val assesseeName = itrDoc.optJSONObject("PersonalInfo")?.optString("AssesseeName", root.optString("taxpayerFullName", root.optString("assesseeName", "Portal Verified Employment"))) ?: "Portal Verified Employment"

                // Extract TDS from TDSonSalaries in ITR1/ITR2/ITR4
                val tdsSalArray = itrDoc.optJSONObject("TDSonSalaries")?.optJSONArray("TDSonSalary")
                    ?: itrDoc.optJSONArray("TDSonSalaries")
                    ?: root.optJSONObject("TDSonSalaries")?.optJSONArray("TDSonSalary")
                    ?: root.optJSONArray("tdsOnSalaries")

                var totalSalTds = 0L
                var firstEmployerTan = root.optString("employerTan", root.optString("tanOfEmployer", "ITD-VERIFIED-SALARY"))
                var firstEmployerName = root.optString("employerName", root.optString("employerOrDeductorOrCollecterName", assesseeName))

                if (tdsSalArray != null && tdsSalArray.length() > 0) {
                    for (i in 0 until tdsSalArray.length()) {
                        val item = tdsSalArray.getJSONObject(i)
                        val salTds = item.optLong("TotalTDSDeducted", item.optLong("totalTDSSal", item.optLong("tdsDeducted", 0L)))
                        totalSalTds += salTds
                        val itemTan = item.optString("EmployerTAN", item.optString("tanOfEmployer", ""))
                        if (itemTan.isNotBlank() && firstEmployerTan == "ITD-VERIFIED-SALARY") {
                            firstEmployerTan = itemTan
                        }
                        val itemEmpName = item.optString("EmployerName", item.optString("employerOrDeductorOrCollecterName", ""))
                        if (itemEmpName.isNotBlank() && firstEmployerName == assesseeName) {
                            firstEmployerName = itemEmpName
                        }
                    }
                }

                if (grossSal > 0L) {
                    results.add(
                        AisTransactionRecord(
                            transactionId = "PORTAL-ITR-SAL-${System.currentTimeMillis()}",
                            category = AisCategory.SALARY,
                            reportingEntity = firstEmployerName,
                            accountOrFolioNumber = firstEmployerTan,
                            grossAmount = grossSal,
                            tdsWithheld = totalSalTds,
                            quarterOrDate = "AY-2026-27",
                            suggestedSchedule = "Salary"
                        )
                    )
                }

                val othersInc = incDed.optJSONObject("OthersInc")
                val otherList = othersInc?.optJSONArray("OthersIncDtlsOthSrc")
                if (otherList != null) {
                    for (i in 0 until otherList.length()) {
                        val item = otherList.getJSONObject(i)
                        val desc = item.optString("OthSrcNatureDesc", "")
                        val amt = item.optLong("OthSrcOthAmount", 0L)
                        if (amt > 0L) {
                            val cat = if (desc == "SAV") AisCategory.SAVINGS_INTEREST else AisCategory.TIME_DEPOSIT_INTEREST
                            val label = if (desc == "SAV") "Savings Bank Interest (ITR-1)" else "Term Deposit Interest (ITR-1)"
                            results.add(
                                AisTransactionRecord(
                                    transactionId = "PORTAL-ITR-INT-$desc-$i",
                                    category = cat,
                                    reportingEntity = label,
                                    accountOrFolioNumber = "ITD-VERIFIED-INT",
                                    grossAmount = amt,
                                    tdsWithheld = 0L,
                                    quarterOrDate = "AY-2026-27",
                                    suggestedSchedule = "OS"
                                )
                            )
                        }
                    }
                } else {
                    val incOthSrc = incDed.optLong("IncomeOthSrc", 0L)
                    if (incOthSrc > 0L) {
                        results.add(
                            AisTransactionRecord(
                                transactionId = "PORTAL-ITR-OTH-${System.currentTimeMillis()}",
                                category = AisCategory.SAVINGS_INTEREST,
                                reportingEntity = "Income from Other Sources (ITR-1)",
                                accountOrFolioNumber = "ITD-VERIFIED-OTH",
                                grossAmount = incOthSrc,
                                tdsWithheld = 0L,
                                quarterOrDate = "AY-2026-27",
                                suggestedSchedule = "OS"
                            )
                        )
                    }
                }

                // Extract other TDS from TDSonOthThanSals
                val tdsOtherArray = itrDoc.optJSONObject("TDSonOthThanSals")?.optJSONArray("TDSonOthThanSal")
                    ?: itrDoc.optJSONArray("TDSonOthThanSals")
                    ?: root.optJSONObject("TDSonOthThanSals")?.optJSONArray("TDSonOthThanSal")
                    ?: root.optJSONArray("tdsOnOthThanSalaries")
                if (tdsOtherArray != null) {
                    for (i in 0 until tdsOtherArray.length()) {
                        val item = tdsOtherArray.getJSONObject(i)
                        val amt = item.optLong("TotGrossAmt", item.optLong("grossAmount", 0L))
                        val tds = item.optLong("TotalTDSDeducted", item.optLong("tdsDeducted", 0L))
                        val deductor = item.optString("EmployerOrDeductorOrCollecterName", item.optString("deductorName", "Financial Institution"))
                        val tan = item.optString("DeductorTAN", item.optString("tanOfDeductor", "TAN-BANK"))
                        if (amt > 0L || tds > 0L) {
                            results.add(
                                AisTransactionRecord(
                                    transactionId = "PORTAL-ITR-TDS-OTH-$i",
                                    category = AisCategory.SAVINGS_INTEREST,
                                    reportingEntity = deductor,
                                    accountOrFolioNumber = tan,
                                    grossAmount = amt,
                                    tdsWithheld = tds,
                                    quarterOrDate = "AY-2026-27",
                                    suggestedSchedule = "OS"
                                )
                            )
                        }
                    }
                }

                if (results.isNotEmpty()) {
                    return deduplicateTransactions(results)
                }
            }

            when (type) {
                PayloadType.PREFILL_JSON -> {
                    val tdsSalArray = root.optJSONArray("tdsOnSalaries")
                        ?: root.optJSONObject("TDSonSalaries")?.optJSONArray("TDSonSalary")
                        ?: root.optJSONArray("TDSonSalaries")
                    if (tdsSalArray != null) {
                        for (i in 0 until tdsSalArray.length()) {
                            val item = tdsSalArray.getJSONObject(i)
                            val salGross = item.optLong("incomeChargeableUnderSalaries",
                                item.optLong("TotalGrossSalary",
                                    item.optLong("grossAmount",
                                        item.optLong("grossSalary",
                                            item.optLong("salary", 0L)))))
                            val salTds = item.optLong("totalTDSSal", item.optLong("TotalTDSDeducted", item.optLong("tdsDeducted", 0L)))
                            if (salGross > 0L || salTds > 0L) {
                                results.add(
                                    AisTransactionRecord(
                                        transactionId = item.optString("id", "PREFILL-SAL-$i"),
                                        category = AisCategory.SALARY,
                                        reportingEntity = item.optString("employerOrDeductorOrCollecterName", item.optString("EmployerName", "Employer")),
                                        accountOrFolioNumber = item.optString("tanOfEmployer", item.optString("EmployerTAN", "TAN-SALARY")),
                                        grossAmount = salGross,
                                        tdsWithheld = salTds,
                                        quarterOrDate = "FY-2025-26",
                                        suggestedSchedule = "Salary"
                                    )
                                )
                            }
                        }
                    }
                    if (results.none { it.category == AisCategory.SALARY }) {
                        val fallbackGrossSal = root.optLong("grossSalary",
                            root.optLong("grossTotalIncome",
                                root.optLong("totalGrossSalary",
                                    root.optLong("salary",
                                        root.optLong("incomeChargeableUnderSalaries",
                                            root.optLong("totalIncome", 0L))))))
                        if (fallbackGrossSal > 0L) {
                            results.add(
                                AisTransactionRecord(
                                    transactionId = "PREFILL-SAL-${System.currentTimeMillis()}",
                                    category = AisCategory.SALARY,
                                    reportingEntity = root.optString("employerName", root.optString("employerOrDeductorOrCollecterName", "Verified Employer")),
                                    accountOrFolioNumber = root.optString("employerTan", root.optString("tanOfEmployer", "TAN-SALARY")),
                                    grossAmount = fallbackGrossSal,
                                    tdsWithheld = root.optLong("tdsWithheld", root.optLong("totalTds", root.optLong("tdsDeposited", 0L))),
                                    quarterOrDate = "FY-2025-26",
                                    suggestedSchedule = "Salary"
                                )
                            )
                        }
                    }
                    val tdsOtherArray = root.optJSONArray("tdsOnOthThanSalaries")
                        ?: root.optJSONObject("TDSonOthThanSals")?.optJSONArray("TDSonOthThanSal")
                        ?: root.optJSONArray("TDSonOthThanSals")
                    if (tdsOtherArray != null) {
                        for (i in 0 until tdsOtherArray.length()) {
                            val item = tdsOtherArray.getJSONObject(i)
                            results.add(
                                AisTransactionRecord(
                                    transactionId = item.optString("id", "PREFILL-OTH-$i"),
                                    category = AisCategory.SAVINGS_INTEREST,
                                    reportingEntity = item.optString("deductorName", item.optString("EmployerOrDeductorOrCollecterName", "Financial Institution")),
                                    accountOrFolioNumber = item.optString("tanOfDeductor", item.optString("DeductorTAN", "TAN-BANK")),
                                    grossAmount = item.optLong("grossAmount", item.optLong("TotGrossAmt", 0L)),
                                    tdsWithheld = item.optLong("tdsDeducted", item.optLong("TotalTDSDeducted", 0L)),
                                    quarterOrDate = "FY-2025-26",
                                    suggestedSchedule = "OS"
                                )
                            )
                        }
                    }
                    if (results.none { it.category == AisCategory.SAVINGS_INTEREST || it.category == AisCategory.TIME_DEPOSIT_INTEREST }) {
                        val fallbackInterest = root.optLong("savingsInterest",
                            root.optLong("interestIncome",
                                root.optLong("incomeOthSrc", 0L)))
                        if (fallbackInterest > 0L) {
                            results.add(
                                AisTransactionRecord(
                                    transactionId = "PREFILL-INT-${System.currentTimeMillis()}",
                                    category = AisCategory.SAVINGS_INTEREST,
                                    reportingEntity = "Interest from Savings/Deposits",
                                    accountOrFolioNumber = "ITD-VERIFIED-INT",
                                    grossAmount = fallbackInterest,
                                    tdsWithheld = 0L,
                                    quarterOrDate = "FY-2025-26",
                                    suggestedSchedule = "OS"
                                )
                            )
                        }
                    }
                }
                PayloadType.AIS_TIS_JSON -> {
                    val txnsArray = root.optJSONArray("transactions")
                        ?: root.optJSONArray("aisDetails")
                        ?: root.optJSONArray("informationDetails")
                    if (txnsArray != null) {
                        for (i in 0 until txnsArray.length()) {
                            val obj = txnsArray.getJSONObject(i)
                            val catStr = obj.optString("category", obj.optString("infoDesc", "SAVINGS_INTEREST")).uppercase()
                            val category = when {
                                catStr.contains("SALARY") -> AisCategory.SALARY
                                catStr.contains("SAVING") -> AisCategory.SAVINGS_INTEREST
                                catStr.contains("DEPOSIT") || catStr.contains("TIME") -> AisCategory.TIME_DEPOSIT_INTEREST
                                catStr.contains("DIVIDEND") -> AisCategory.DIVIDENDS
                                catStr.contains("SECURIT") || catStr.contains("SHARE") || catStr.contains("MUTUAL") -> AisCategory.SALE_OF_SECURITIES
                                catStr.contains("RENT") -> AisCategory.RENT_RECEIVED
                                else -> AisCategory.HIGH_VALUE_CASH
                            }
                            results.add(
                                AisTransactionRecord(
                                    transactionId = obj.optString("id", obj.optString("txnId", "AIS-$i")),
                                    category = category,
                                    reportingEntity = obj.optString("deductorOrIssuerName", obj.optString("sourceName", "Reporting Entity")),
                                    accountOrFolioNumber = obj.optString("deductorTan", obj.optString("accountNo", "ACCT-REF")),
                                    grossAmount = obj.optLong("grossAmount", obj.optLong("amount", 0L)),
                                    tdsWithheld = obj.optLong("tdsWithheld", obj.optLong("taxDeducted", 0L)),
                                    quarterOrDate = obj.optString("transactionDate", "Q4-2026"),
                                    suggestedSchedule = if (category == AisCategory.SALARY) "Salary" else "OS"
                                )
                            )
                        }
                    }
                }
                PayloadType.FORM_26AS_JSON -> {
                    val parts = listOf("partA", "partA1", "partB")
                    parts.forEach { partKey ->
                        val partArray = root.optJSONArray(partKey)
                        if (partArray != null) {
                            for (i in 0 until partArray.length()) {
                                val item = partArray.getJSONObject(i)
                                results.add(
                                    AisTransactionRecord(
                                        transactionId = item.optString("id", "26AS-$partKey-$i"),
                                        category = if (partKey == "partA") AisCategory.SALARY else AisCategory.SAVINGS_INTEREST,
                                        reportingEntity = item.optString("deductorName", "Deductor"),
                                        accountOrFolioNumber = item.optString("tan", "TAN-26AS"),
                                        grossAmount = item.optLong("totalAmountCredited", 0L),
                                        tdsWithheld = item.optLong("totalTdsDeducted", 0L),
                                        quarterOrDate = "FY-2025-26",
                                        suggestedSchedule = if (partKey == "partA") "Salary" else "OS"
                                    )
                                )
                            }
                        }
                    }
                }
                PayloadType.PORTAL_PROFILE_JSON -> {
                    val grossSalary = root.optLong("grossSalary",
                        root.optLong("grossTotalIncome",
                            root.optLong("totalIncome",
                                root.optLong("salary",
                                    root.optLong("incomeChargeableUnderSalaries", 0L)))))
                    val tdsPaid = root.optLong("tdsWithheld",
                        root.optLong("totalTds",
                            root.optLong("totalTaxPaid",
                                root.optLong("tds", 0L))))
                    val interest = root.optLong("savingsInterest",
                        root.optLong("interestIncome", 0L))

                    if (grossSalary > 0L) {
                        results.add(
                            AisTransactionRecord(
                                transactionId = "PORTAL-SAL-${System.currentTimeMillis()}",
                                category = AisCategory.SALARY,
                                reportingEntity = root.optString("employerName", root.optString("employerOrDeductorName", "Portal Verified Employer")),
                                accountOrFolioNumber = root.optString("employerTan", "TAN-SALARY"),
                                grossAmount = grossSalary,
                                tdsWithheld = tdsPaid,
                                quarterOrDate = "FY-2025-26",
                                suggestedSchedule = "Salary"
                            )
                        )
                    }
                    if (interest > 0L) {
                        results.add(
                            AisTransactionRecord(
                                transactionId = "PORTAL-INT-${System.currentTimeMillis()}",
                                category = AisCategory.SAVINGS_INTEREST,
                                reportingEntity = "Savings Bank Interest",
                                accountOrFolioNumber = "SB-PORTAL",
                                grossAmount = interest,
                                tdsWithheld = 0L,
                                quarterOrDate = "FY-2025-26",
                                suggestedSchedule = "OS"
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {}
        return results
    }

    fun parseAllCapturedToTransactions(): List<AisTransactionRecord> {
        val all = mutableListOf<AisTransactionRecord>()
        synchronized(capturedPayloads) {
            // Prioritize official return downloads or structured prefill
            val priorityOrder = listOf(
                PayloadType.PREFILL_JSON,
                PayloadType.FORM_26AS_JSON,
                PayloadType.AIS_TIS_JSON,
                PayloadType.PORTAL_PROFILE_JSON
            )
            for (type in priorityOrder) {
                capturedPayloads[type]?.let { json ->
                    all.addAll(parsePayloadToTransactions(json, type))
                }
            }
        }
        return deduplicateTransactions(all)
    }

    private fun getReadOnlyInterceptorScript(): String = """
        (function() {
            if (window.__zeroTaxHookInstalled) return;
            window.__zeroTaxHookInstalled = true;

            function checkAndForward(url, text) {
                if (!text || typeof text !== 'string') return;
                const lowerUrl = (url || '').toLowerCase();
                const isTarget = lowerUrl.includes('prefill') ||
                                 lowerUrl.includes('ais') ||
                                 lowerUrl.includes('26as') ||
                                 lowerUrl.includes('tis') ||
                                 lowerUrl.includes('foservices') ||
                                 lowerUrl.includes('itr') ||
                                 lowerUrl.includes('filing') ||
                                 lowerUrl.includes('profile') ||
                                 lowerUrl.includes('tax') ||
                                 lowerUrl.includes('salary') ||
                                 lowerUrl.includes('return') ||
                                 lowerUrl.includes('downloadfile') ||
                                 lowerUrl.includes('income');
                const hasItrSignature = text.includes('"ITR"') || text.includes('"ITR1"') || text.includes('"GrossSalary"') || text.includes('"GrossTotIncome"');
                if ((isTarget || hasItrSignature) && window.ZeroTaxClientBridge && window.ZeroTaxClientBridge.onJsonIntercepted) {
                    try {
                        const trimmed = text.trim();
                        if (trimmed.startsWith('{') || trimmed.startsWith('[')) {
                            window.ZeroTaxClientBridge.onJsonIntercepted(window.__ztBridgeToken, url, text);
                        }
                    } catch(e) {}
                }
            }

            // Hook window.fetch
            const origFetch = window.fetch;
            if (origFetch) {
                window.fetch = async function(...args) {
                    const response = await origFetch.apply(this, args);
                    const url = (args[0] && args[0].url) ? args[0].url : String(args[0]);
                    try {
                        const clone = response.clone();
                        clone.text().then(body => checkAndForward(url, body)).catch(() => {});
                    } catch(e) {}
                    return response;
                };
            }

            // Hook XMLHttpRequest (Angular HttpClient)
            const origOpen = XMLHttpRequest.prototype.open;
            const origSend = XMLHttpRequest.prototype.send;
            XMLHttpRequest.prototype.open = function(method, url, ...rest) {
                this.__zeroTaxUrl = url;
                return origOpen.apply(this, [method, url, ...rest]);
            };
            XMLHttpRequest.prototype.send = function(...args) {
                this.addEventListener('load', function() {
                    try {
                        const url = this.__zeroTaxUrl || '';
                        if (this.responseType === 'blob' && this.response instanceof Blob) {
                            this.response.text().then(function(txt) {
                                checkAndForward(url, txt);
                            }).catch(function() {});
                        } else {
                            checkAndForward(url, this.responseText);
                        }
                    } catch(e) {}
                });
                return origSend.apply(this, args);
            };
        })();
    """.trimIndent()

    /**
     * Client-Side Assisted Filing u/s 139(1B):
     * Directly injects verified return numbers into the official e-filing portal DOM fields.
     *
     * VUL-08 FIX: All payload values are passed via a single JSON object encoded by JSONObject.quote().
     * This prevents Kotlin string-template injection of arbitrary JS code if any Long field were
     * somehow manipulated to contain JS-breaking characters. Values are parsed in JS from the JSON object.
     */
    fun autoFillPortalFields(webView: WebView, payload: PortalAutoFillPayload) {
        // Build a JSON object; JSONObject handles all escaping internally.
        val dataJson = JSONObject().apply {
            put("grossSalary", payload.grossSalary)
            put("sec10Exemptions", payload.sec10Exemptions)
            put("standardDeduction", payload.standardDeduction)
            put("netSalary", payload.netSalary)
            put("deductions80C", payload.deductions80C)
            put("deductions80D", payload.deductions80D)
            put("deductions80CCD2", payload.deductions80CCD2)
            put("tdsClaimed", payload.tdsClaimed)
        }.toString()
        // JSONObject.quote wraps the JSON string safely for JS consumption.
        val escapedDataJson = JSONObject.quote(dataJson)
        val script = """
            (function() {
                const data = JSON.parse($escapedDataJson);
                let populated = 0;
                function setInputValue(selectors, val) {
                    for (let sel of selectors) {
                        let el = document.querySelector(sel);
                        if (el) {
                            el.value = val;
                            el.dispatchEvent(new Event('input', { bubbles: true }));
                            el.dispatchEvent(new Event('change', { bubbles: true }));
                            populated++;
                            return true;
                        }
                    }
                    return false;
                }

                // Auto-fill Salary & Allowances
                setInputValue(['input[name*="grossSalary"]', 'input[id*="grossSalary"]', 'input[formcontrolname="grossSalary"]'], String(data.grossSalary));
                setInputValue(['input[name*="sec10"]', 'input[id*="sec10"]', 'input[formcontrolname="sec10"]'], String(data.sec10Exemptions));
                setInputValue(['input[name*="stdDed"]', 'input[id*="stdDed"]', 'input[formcontrolname="stdDed"]', 'input[name*="16ia"]'], String(data.standardDeduction));
                setInputValue(['input[name*="netSalary"]', 'input[id*="netSalary"]'], String(data.netSalary));

                // Auto-fill Deductions
                if (data.deductions80C > 0) {
                    setInputValue(['input[name*="80c"]', 'input[id*="80c"]', 'input[formcontrolname="sec80c"]'], String(data.deductions80C));
                }
                if (data.deductions80D > 0) {
                    setInputValue(['input[name*="80d"]', 'input[id*="80d"]', 'input[formcontrolname="sec80d"]'], String(data.deductions80D));
                }
                if (data.deductions80CCD2 > 0) {
                    setInputValue(['input[name*="80ccd2"]', 'input[id*="80ccd2"]'], String(data.deductions80CCD2));
                }

                // Auto-fill TDS Claimed
                setInputValue(['input[name*="tdsClaimed"]', 'input[id*="tdsClaimed"]', 'input[formcontrolname="tdsClaimed"]'], String(data.tdsClaimed));

                if (window.ZeroTaxClientBridge && window.ZeroTaxClientBridge.onAutoFillComplete) {
                    window.ZeroTaxClientBridge.onAutoFillComplete(window.__ztBridgeToken, populated);
                }
            })();
        """.trimIndent()

        webView.evaluateJavascript(script, null)
    }

    inner class PortalJsBridge {
        @JavascriptInterface
        fun onJsonIntercepted(token: String?, url: String, rawBody: String) {
            if (!isBridgeCallAllowed(token)) return
            handleInterceptedJson(url, rawBody)
        }

        @JavascriptInterface
        fun onAutoFillComplete(token: String?, fieldsCount: Int) {
            if (!isBridgeCallAllowed(token)) return
            scope.launch(Dispatchers.Main) {
                _state.value = PortalBridgeState.AutoFillCompleted(fieldsCount)
            }
        }

        @JavascriptInterface
        fun onCpcStatusPolled(token: String?, ackNo: String, statusText: String, refundAmount: Long) {
            if (!isBridgeCallAllowed(token)) return
            scope.launch(Dispatchers.Main) {
                // Post-filing CPC processing status callback
            }
        }
    }

    private fun handleInterceptedJson(url: String, rawBody: String) {
        scope.launch(Dispatchers.Default) {
            runCatching {
                val sanitized = rawBody.replace(AADHAAR_SCRUB_REGEX, "[Aadhaar Redacted]")
                JSONObject(sanitized)
                val type = when {
                    url.contains("prefill", true) -> PayloadType.PREFILL_JSON
                    url.contains("26as", true) -> PayloadType.FORM_26AS_JSON
                    url.contains("ais", true) || url.contains("tis", true) -> PayloadType.AIS_TIS_JSON
                    url.contains("downloadfile", true) || sanitized.contains("\"ITR\"", true) || sanitized.contains("\"GrossSalary\"", true) -> PayloadType.PREFILL_JSON
                    else -> PayloadType.PORTAL_PROFILE_JSON
                }
                synchronized(capturedPayloads) {
                    capturedPayloads[type] = sanitized
                    setPortalSessionActive(true)
                    _state.value = PortalBridgeState.CapturingPayloads(capturedPayloads.keys.toSet())
                }
                val parsed = parsePayloadToTransactions(sanitized, type)
                if (parsed.isNotEmpty()) {
                    ItdTransactionFetcher.updateLiveTransactions(parsed)
                    if (activePan.isNotBlank()) {
                        ItdTransactionFetcher.updateAndPersistLiveTransactions(activePan, parsed, null)
                    }
                }
                if (capturedPayloads.keys.containsAll(setOf(PayloadType.PREFILL_JSON, PayloadType.FORM_26AS_JSON, PayloadType.AIS_TIS_JSON))) {
                    watchdogJob?.cancel()
                    val snapshot = HashMap(capturedPayloads)
                    sanitizePortalSessionImmediately {
                        _state.value = PortalBridgeState.CompletedAndSanitized(snapshot)
                    }
                }
            }
        }
    }

    fun injectCbdtJsonUploadScript(webView: WebView, cbdtJsonString: String) {
        val escapedJson = JSONObject.quote(cbdtJsonString)
        val script = """
            (function() {
                try {
                    const jsonStr = $escapedJson;
                    const fileInput = document.querySelector('input[type="file"]') || document.querySelector('input[name="file"]');
                    if (fileInput) {
                        const blob = new Blob([jsonStr], { type: 'application/json' });
                        const file = new File([blob], 'ITR_Filing.json', { type: 'application/json' });
                        const dt = new DataTransfer();
                        dt.items.add(file);
                        fileInput.files = dt.files;
                        fileInput.dispatchEvent(new Event('change', { bubbles: true }));
                        window.ZeroTaxClientBridge.onAutoFillComplete(window.__ztBridgeToken, 1);
                    }
                } catch(e) {
                    console.error('CBDT JSON Injection error', e);
                }
            })();
        """.trimIndent()
        webView.evaluateJavascript(script, null)
    }

    fun injectAadhaarOtpVerificationScript(webView: WebView, otp6Digits: String) {
        // VUL-08: Sanitize OTP to strictly 6 digits before injecting; reject any non-numeric input.
        val safeOtp = otp6Digits.filter { it.isDigit() }.take(6)
        if (safeOtp.length != 6) return // Abort injection for malformed OTP
        val escapedOtp = JSONObject.quote(safeOtp)
        val script = """
            (function() {
                try {
                    const otpInput = document.querySelector('input[name*="otp" i]') || document.querySelector('input[id*="otp" i]');
                    if (otpInput) {
                        otpInput.value = $escapedOtp;
                        otpInput.dispatchEvent(new Event('input', { bubbles: true }));
                        otpInput.dispatchEvent(new Event('change', { bubbles: true }));
                        const submitBtn = document.querySelector('button[type="submit"]') || document.querySelector('button.e-verify-btn');
                        if (submitBtn) submitBtn.click();
                    }
                } catch(e) {
                    console.error('OTP verification script error', e);
                }
            })();
        """.trimIndent()
        webView.evaluateJavascript(script, null)
    }

    fun injectAisDiscrepancyFeedbackScript(webView: WebView, feedbackNote: String) {
        val escaped = JSONObject.quote(feedbackNote)
        val script = """
            (function() {
                try {
                    const feedbackArea = document.querySelector('textarea[name*="feedback" i]');
                    if (feedbackArea) {
                        feedbackArea.value = $escaped;
                        feedbackArea.dispatchEvent(new Event('input', { bubbles: true }));
                    }
                } catch(e) {}
            })();
        """.trimIndent()
        webView.evaluateJavascript(script, null)
    }

    fun injectPollCpcProcessingStatusScript(webView: WebView, ackNo: String) {
        // VUL-08: Sanitize ackNo to strictly alphanumeric before injecting into JS selector.
        val safeAckNo = ackNo.filter { it.isLetterOrDigit() || it == '-' }.take(30)
        val escapedAck = JSONObject.quote(safeAckNo)
        val script = """
            (function() {
                try {
                    const ack = $escapedAck;
                    const statusRow = document.querySelector('tr[data-ack="' + ack + '"]') || document.querySelector('.cpc-status-card');
                    if (statusRow) {
                        const text = statusRow.innerText || '';
                        window.ZeroTaxClientBridge.onCpcStatusPolled(window.__ztBridgeToken, ack, text, 0);
                    }
                } catch(e) {}
            })();
        """.trimIndent()
        webView.evaluateJavascript(script, null)
    }

    private fun triggerOfflineFallback(reason: String) {
        watchdogJob?.cancel()
        sanitizePortalSessionImmediately { _state.value = PortalBridgeState.OfflineFallbackTriggered(reason) }
    }

    
    fun injectPanLoginScript(webView: WebView, pan: String) {
        val safePan = pan.trim().uppercase().filter { it.isLetterOrDigit() }.take(10)
        if (safePan.length != 10) return
        val escapedPan = JSONObject.quote(safePan)
        val script = """
            (function() {
                try {
                    const selectors = [
                        'input[name*="pan" i]',
                        'input[id*="pan" i]',
                        'input[formcontrolname="pan" i]',
                        'input[formcontrolname="userId" i]',
                        'input[placeholder*="pan" i]',
                        'input[placeholder*="user id" i]',
                        'input[id="pansearch"]',
                        'input.mat-input-element'
                    ];
                    for (let sel of selectors) {
                        let el = document.querySelector(sel);
                        if (el) {
                            el.value = $escapedPan;
                            el.dispatchEvent(new Event('input', { bubbles: true }));
                            el.dispatchEvent(new Event('change', { bubbles: true }));
                            break;
                        }
                    }
                    const continueBtns = [
                        'button[type="submit"]',
                        'button.continue-btn',
                        'button.mat-flat-button'
                    ];
                    for (let sel of continueBtns) {
                        let btn = document.querySelector(sel);
                        if (btn && !btn.disabled) {
                            btn.click();
                            break;
                        }
                    }
                } catch(e) {}
            })();
        """.trimIndent()
        webView.evaluateJavascript(script, null)
    }

    fun injectPortalUserId(webView: WebView, pan: String) {
        val safePan = pan.trim().uppercase().filter { it.isLetterOrDigit() }.take(10)
        val escapedPan = JSONObject.quote(safePan)
        val script = """
            (function() {
                try {
                    // 1. Fill PAN if User ID input is present
                    const panSelectors = [
                        'input[name*="pan" i]',
                        'input[id*="pan" i]',
                        'input[formcontrolname="pan" i]',
                        'input[formcontrolname="userId" i]',
                        'input[placeholder*="user id" i]',
                        'input[placeholder*="pan" i]',
                        'input[id="pansearch"]'
                    ];
                    for (let sel of panSelectors) {
                        let el = document.querySelector(sel);
                        if (el && !el.disabled) {
                            if (el.value !== $escapedPan) {
                                el.value = $escapedPan;
                                el.dispatchEvent(new Event('input', { bubbles: true }));
                                el.dispatchEvent(new Event('change', { bubbles: true }));
                            }
                            break;
                        }
                    }

                    // 2. Check "Please confirm your secure access message" checkbox if present
                    const chkSelectors = [
                        'input[type="checkbox"]',
                        'mat-checkbox input',
                        'input[id*="terms" i]',
                        'input[id*="secure" i]',
                        '#passwordCheckBox-input'
                    ];
                    for (let sel of chkSelectors) {
                        let chk = document.querySelector(sel);
                        if (chk && !chk.checked && !chk.disabled) {
                            chk.checked = true;
                            chk.dispatchEvent(new Event('change', { bubbles: true }));
                            chk.click();
                        }
                    }

                    // 3. Handle "Dual Login Detected" dialog if present
                    const allButtons = Array.from(document.querySelectorAll('button'));
                    const dualLoginBtn = allButtons.find(b => b.innerText && b.innerText.includes('Login Here') && b.offsetParent !== null);
                    if (dualLoginBtn) {
                        dualLoginBtn.click();
                        return;
                    }

                    // 4. Click Continue / Submit button on PAN screen (only if password field is not shown)
                    const continueBtn = allButtons.find(b => {
                        const txt = (b.innerText || '').toLowerCase().trim();
                        return (txt === 'continue' || txt === 'login' || txt === 'submit') && !b.disabled && b.offsetParent !== null;
                    });
                    if (continueBtn && !document.querySelector('input[type="password"]')) {
                        continueBtn.click();
                    }

                    // 5. When authenticated on dashboard, navigate to view filed returns / itrStatus
                    if (window.location.hash.includes('dashboard') && !window.location.hash.includes('itrStatus')) {
                        const filedBtn = Array.from(document.querySelectorAll('a, span')).find(el => (el.innerText || '').trim() === 'View Filed Returns');
                        if (filedBtn) {
                            filedBtn.click();
                        } else {
                            window.location.hash = '#/dashboard/itrStatus';
                        }
                    }

                    // 6. When on itrStatus, click Download JSON for latest filed return to fetch genuine return data
                    if (window.location.hash.includes('itrStatus')) {
                        const dlBtn = document.querySelector('button.dxmlback') || Array.from(document.querySelectorAll('button')).find(b => (b.innerText || '').trim() === 'Download JSON');
                        if (dlBtn && !window.__downloadTriggered) {
                            window.__downloadTriggered = true;
                            dlBtn.click();
                        }
                    }
                } catch(e) {}
            })();
        """.trimIndent()
        webView.evaluateJavascript(script, null)
    }

    @Deprecated("Zero-Password Architecture: passwords must never be handled or injected by the app.", ReplaceWith("injectPortalUserId(webView, pan)"))
    fun injectPortalLoginCredentials(webView: WebView, pan: String, password: String = "") {
        injectPortalUserId(webView, pan)
    }

    fun injectExtractSessionAndDomDataScript(webView: WebView) {
        val script = """
            (function() {
                try {
                    let extracted = {
                        source: 'DOM_AND_STORAGE',
                        ay: '2026-27'
                    };

                    const storages = [window.sessionStorage, window.localStorage];
                    storages.forEach(store => {
                        if (!store) return;
                        for (let i = 0; i < store.length; i++) {
                            const key = store.key(i);
                            try {
                                const val = store.getItem(key);
                                if (val && (val.startsWith('{') || val.startsWith('['))) {
                                    const parsed = JSON.parse(val);
                                    if (parsed && typeof parsed === 'object') {
                                        if (parsed.grossTotalIncome || parsed.totalIncome || parsed.grossSalary) {
                                            extracted.grossSalary = Number(parsed.grossSalary || parsed.grossTotalIncome || parsed.totalIncome) || 0;
                                        }
                                        if (parsed.tds || parsed.totalTds || parsed.taxPaid) {
                                            extracted.tdsWithheld = Number(parsed.tds || parsed.totalTds || parsed.taxPaid) || 0;
                                        }
                                        if (parsed.fullName || parsed.name || parsed.taxpayerName) {
                                            extracted.fullName = parsed.fullName || parsed.name || parsed.taxpayerName;
                                        }
                                    }
                                }
                            } catch(e) {}
                        }
                    });

                    // Match strictly labeled currency elements only, ignoring descriptive sentences
                    const summaryCells = Array.from(document.querySelectorAll('td, .form-value, .dashboard-card-value, span, div'));
                    for (let cell of summaryCells) {
                        const txt = (cell.innerText || '').trim();
                        // Strictly match numbers formatted as Indian Rupees (e.g., ₹ 12,50,000 or ₹1250000)
                        const match = txt.match(/^₹\s*([\d,]{4,})$/);
                        if (match) {
                            const parentText = (cell.parentElement ? cell.parentElement.innerText : '') || '';
                            const num = parseInt(match[1].replace(/,/g, ''), 10);
                            if (num > 0) {
                                if (/gross\s*(?:total\s*)?income|gross\s*salary/i.test(parentText) && !extracted.grossSalary) {
                                    extracted.grossSalary = num;
                                } else if (/(?:total\s*)?tax\s*paid|tds\s*(?:deposited|deducted)/i.test(parentText) && !extracted.tdsWithheld) {
                                    extracted.tdsWithheld = num;
                                }
                            }
                        }
                    }

                    if (extracted.grossSalary || extracted.tdsWithheld || extracted.fullName) {
                        if (window.ZeroTaxClientBridge && window.ZeroTaxClientBridge.onJsonIntercepted) {
                            window.ZeroTaxClientBridge.onJsonIntercepted(window.__ztBridgeToken, 'https://eportal.incometax.gov.in/iec/foservices/api/dom-summary', JSON.stringify(extracted));
                        }
                    }

                    // Trigger Download JSON for latest return if available
                    const dlBtn = document.querySelector('button.dxmlback') || Array.from(document.querySelectorAll('button')).find(b => (b.innerText || '').trim() === 'Download JSON');
                    if (dlBtn) {
                        dlBtn.click();
                    } else if (window.location.hash.includes('dashboard') && !window.location.hash.includes('itrStatus')) {
                        const filedBtn = Array.from(document.querySelectorAll('a, span')).find(el => (el.innerText || '').trim() === 'View Filed Returns');
                        if (filedBtn) filedBtn.click();
                        else window.location.hash = '#/dashboard/itrStatus';
                    }
                } catch(e) {}
            })();
        """.trimIndent()
        webView.evaluateJavascript(script, null)
    }

    fun injectFetchLivePrefillAndAisScript(webView: WebView, assessmentYear: String = "2026-27") {
        val escapedAy = JSONObject.quote(assessmentYear)
        val script = """
            (function() {
                try {
                    const ay = $escapedAy;
                    const endpoints = [
                        '/iec/foservices/api/prefill?ay=' + ay,
                        '/iec/foservices/api/ais/details?ay=' + ay,
                        '/iec/foservices/api/26as/download?ay=' + ay,
                        '/iec/foservices/api/user-profile',
                        '/iec/foservices/api/filing/details?ay=' + ay,
                        '/iec/foservices/api/authorizedRepresentative/myCa',
                        '/iec/foservices/api/ca/details'
                    ];
                    endpoints.forEach(ep => {
                        window.fetch(ep, {
                            method: 'GET',
                            headers: { 'Accept': 'application/json' }
                        }).then(r => {
                            if (r.ok) return r.text();
                            return null;
                        }).then(body => {
                            if (body && window.ZeroTaxClientBridge) {
                                window.ZeroTaxClientBridge.onJsonIntercepted(window.__ztBridgeToken, ep, body);
                            }
                        }).catch(() => {});
                    });
                } catch(e) {}
            })();
        """.trimIndent()
        webView.evaluateJavascript(script, null)
    }

    fun sanitizePortalSessionImmediately(onComplete: () -> Unit = {}) {
        scope.launch(Dispatchers.Main) {
            delay(500) // Ensure in-flight rendering completes before wiping
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
            WebStorage.getInstance().deleteAllData()
            capturedPayloads.clear()
            onComplete()
        }
    }
}
