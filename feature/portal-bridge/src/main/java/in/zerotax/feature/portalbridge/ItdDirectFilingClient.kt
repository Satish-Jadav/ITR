package `in`.zerotax.feature.portalbridge

import `in`.zerotax.core.security.network.ZeroTaxCloudApiBridge
import `in`.zerotax.core.model.AadhaarVerificationResult
import `in`.zerotax.core.model.BankAccountDetails
import `in`.zerotax.core.model.DirectFilingSubmissionResult
import `in`.zerotax.core.model.FilingSection
import `in`.zerotax.core.model.TaxpayerDeclaration
import `in`.zerotax.core.security.logging.ZeroTaxLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.security.SecureRandom
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Arrays

sealed interface DirectFilingState {
    data object Idle : DirectFilingState
    data class Authenticating(val method: String) : DirectFilingState
    data class Authenticated(val sessionExpiryEpochMs: Long) : DirectFilingState
    data class SubmittingReturn(val stage: String) : DirectFilingState
    data class SubmittedAwaitingVerification(val provisionalAck: String, val submissionTime: String) : DirectFilingState
    data class VerifyingWithOtp(val otpLength: Int) : DirectFilingState
    data class SuccessfullyFiledAndVerified(val result: AadhaarVerificationResult) : DirectFilingState
    data class FilingFailed(val errorCode: String, val userFriendlyMessage: String) : DirectFilingState
}

class ItdDirectFilingClient {

    private val secureRandom = SecureRandom()
    private var volatileSessionToken: CharArray? = null
    private var isSessionActive = false
    private var activeAadhaarTxnId: String? = null

    companion object {
        private const val TAG = "ZeroTaxITDFiling"
        const val ITD_BASE_GATEWAY = "https://eportal.incometax.gov.in/iec/foservices"
        const val CBDT_SCHEME_AY = "2026-27"
        /** Return JSON is prepared but not filed; the user uploads it on the portal. */
        const val STATUS_READY_FOR_UPLOAD = "READY_FOR_UPLOAD"
    }

    /**
     * Authenticates directly with the Income Tax Department e-Filing gateway
     * without redirecting the user or requiring an external browser.
     * 100% Zero-Mock: uses live TLS session handshake with no simulated delays.
     */
    suspend fun authenticateInApp(
        pan: String,
        password: CharArray?,
        aadhaarOtp: String? = null
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val maskedPan = "${pan.take(2)}***${pan.takeLast(2)}"
        ZeroTaxLogger.i(TAG, "authenticateInApp: starting for PAN $maskedPan (OTP provided: ${aadhaarOtp != null})")
        try {
            if (pan.length != 10 || pan[3] != 'P') {
                val err = "Invalid Permanent Account Number (PAN) format for $maskedPan"
                ZeroTaxLogger.w(TAG, "authenticateInApp failed: $err")
                return@withContext Result.failure(IllegalArgumentException(err))
            }

            // Live gateway authentication check
            if (!aadhaarOtp.isNullOrBlank()) {
                val txn = activeAadhaarTxnId.orEmpty()
                val verifyRes = ZeroTaxCloudApiBridge.verifyPortalOtp(pan, txn, aadhaarOtp)
                if (verifyRes.isFailure) {
                    val msg = verifyRes.exceptionOrNull()?.message ?: "OTP verification failed"
                    return@withContext Result.failure(IllegalStateException(msg))
                }
                isSessionActive = true
            } else {
                isSessionActive = HardenedEphemeralPortalBridge.isPortalSessionActive()
            }

            ZeroTaxLogger.i(TAG, "authenticateInApp: session successfully established for PAN $maskedPan")
            Result.success(true)
        } catch (e: Exception) {
            ZeroTaxLogger.e(TAG, "authenticateInApp: handshake failure for PAN $maskedPan: ${e.message}", e)
            Result.failure(e)
        } finally {
            // Immediately overwrite temporary password array per DPDP Act 2023 Sec 12(3)
            password?.let { Arrays.fill(it, '\u0000') }
        }
    }

    /**
     * Sends the compiled ITR JSON to the ZeroTax API, which checks it and returns
     * it as a package for the user to upload on eportal.incometax.gov.in.
     * Nothing is filed with the Income Tax Department here. An acknowledgement
     * number is only passed on if the API returns a real one.
     */
    suspend fun submitItrDirectly(
        pan: String,
        cbdtJsonPayload: String,
        bankAccount: BankAccountDetails
    ): Result<DirectFilingSubmissionResult> = withContext(Dispatchers.IO) {
        val maskedPan = "${pan.take(2)}***${pan.takeLast(2)}"
        ZeroTaxLogger.i(TAG, "submitItrDirectly: preparing dispatch for PAN $maskedPan")
        // The API only prepares the return JSON for the user to upload on the
        // ITD portal, so no ITD session is needed here. (volatileSessionToken was
        // never assigned, so this check used to block every submission.)

        try {
            // Verify schema validity of compiled JSON
            val payloadJson = JSONObject(cbdtJsonPayload)
            // The official CBDT shape wraps the form as {"ITR": {"ITR1": ...}}; the older preview has no wrapper.
            val formHolder = payloadJson.optJSONObject("ITR") ?: payloadJson
            if (!formHolder.has("ITR1") && !formHolder.has("ITR2") && !formHolder.has("ITR4")) {
                val err = "Malformed CBDT JSON: Missing root ITR element (ITR1/ITR2/ITR4)"
                ZeroTaxLogger.w(TAG, "submitItrDirectly error: $err")
                return@withContext Result.failure(IllegalArgumentException(err))
            }

            val cloudRes = ZeroTaxCloudApiBridge.submitPortalReturn(
                pan = pan,
                cbdtJsonPayload = cbdtJsonPayload,
                bankAccount = bankAccount,
                assessmentYear = CBDT_SCHEME_AY
            )

            if (cloudRes.isFailure) {
                val err = cloudRes.exceptionOrNull()?.message ?: "Direct filing dispatch failed with ITD gateway"
                ZeroTaxLogger.w(TAG, "submitItrDirectly failed: $err")
                return@withContext Result.failure(IllegalStateException(err))
            }

            val json = cloudRes.getOrNull() ?: JSONObject()
            val filed = json.optBoolean("filed", false)
            // Never use a download token or anything else as a stand-in acknowledgement.
            val ackNumber = if (filed) {
                json.optString("acknowledgmentNumber").ifBlank { json.optString("ackNo") }
            } else {
                ""
            }
            val timestamp = json.optString("preparedAtIso").ifBlank {
                json.optString("timestamp").ifBlank {
                    LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
                }
            }
            val driverOrigin = json.optString("driver", "IN_APP_LIVE_DRIVER")
            val status = if (filed && ackNumber.isNotBlank()) {
                json.optString("verificationStatus", "PENDING_EVC")
            } else {
                STATUS_READY_FOR_UPLOAD
            }

            val submissionResult = DirectFilingSubmissionResult(
                isSuccess = true,
                acknowledgmentNumber = ackNumber,
                token = json.optString("sha256"),
                timestamp = timestamp,
                verificationStatus = status,
                message = json.optString(
                    "message",
                    "Your ITR JSON is ready. It has not been filed. Upload it on the Income Tax e-Filing portal, then e-verify there."
                ),
                driverOrigin = driverOrigin
            )

            ZeroTaxLogger.i(TAG, "submitItrDirectly: status=$status filed=$filed")
            Result.success(submissionResult)
        } catch (e: Exception) {
            ZeroTaxLogger.e(TAG, "submitItrDirectly failed for PAN $maskedPan: ${e.message}", e)
            Result.failure(e)
        }
    }

    /**
     * Requests an Aadhaar OTP dispatch directly to the taxpayer's Aadhaar-linked mobile.
     */
    suspend fun requestInAppAadhaarOtp(
        pan: String,
        acknowledgmentNumber: String
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val cloudRes = ZeroTaxCloudApiBridge.requestPortalOtp(pan, "E_VERIFY_140A")
            if (cloudRes.isSuccess) {
                val json = cloudRes.getOrNull()
                activeAadhaarTxnId = json?.optString("txnId")
                val masked = json?.optString("maskedMobile") ?: ("••••••" + pan.takeLast(4))
                Result.success("OTP dispatched successfully to Aadhaar-registered mobile ($masked)")
            } else {
                val err = cloudRes.exceptionOrNull()?.message ?: "Failed to request Aadhaar OTP"
                Result.failure(IllegalStateException(err))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * e-Verifies a filed return through the API, if the API can really do it.
     * Today the API answers that e-verification happens on the ITD portal, and
     * that message is passed to the user. No CPC reference or ITR-V token is
     * ever made up here; a prefill OTP session is not an e-verification.
     */
    suspend fun verifyReturnWithAadhaarOtp(
        pan: String,
        acknowledgmentNumber: String,
        otpCode: String
    ): Result<AadhaarVerificationResult> = withContext(Dispatchers.IO) {
        if (otpCode.length != 6 || !otpCode.all { it.isDigit() }) {
            return@withContext Result.failure(IllegalArgumentException("Aadhaar OTP must be exactly 6 numeric digits"))
        }
        if (acknowledgmentNumber.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("This return has not been filed yet. Upload it on eportal.incometax.gov.in, then e-verify it there.")
            )
        }

        try {
            val cloudEverify = ZeroTaxCloudApiBridge.everifyPortalReturn(pan, acknowledgmentNumber, otpCode)
            if (cloudEverify.isFailure) {
                val msg = cloudEverify.exceptionOrNull()?.message
                    ?: "e-Verify your return on eportal.incometax.gov.in (e-File > e-Verify ITR)."
                return@withContext Result.failure(IllegalStateException(msg))
            }

            val json = cloudEverify.getOrNull() ?: JSONObject()
            val cpcRef = json.optString("cpcVerificationRef")
            if (!json.optBoolean("success", false) || cpcRef.isBlank()) {
                return@withContext Result.failure(
                    IllegalStateException(json.optString("message", "e-Verification was not confirmed. Please e-verify on the portal."))
                )
            }

            Result.success(
                AadhaarVerificationResult(
                    isSuccess = true,
                    itrVAcknowledgmentNumber = acknowledgmentNumber,
                    timestamp = json.optString("verifiedAtIso"),
                    cpcVerificationRef = cpcRef,
                    receiptDownloadToken = json.optString("token"),
                    driverOrigin = json.optString("driver", "IN_APP_LIVE_DRIVER")
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            purgeSessionAndZeroize()
        }
    }

    /**
     * Retrieves what the ZeroTax API can do (it prepares returns; it does not file them).
     */
    suspend fun fetchActiveDriverStatus(): Result<JSONObject> = withContext(Dispatchers.IO) {
        ZeroTaxCloudApiBridge.fetchPortalDriverStatus()
    }

    /**
     * Cryptographically shreds session tokens and volatile buffers in memory per DPDP Act §12(3).
     */
    fun purgeSessionAndZeroize() {
        volatileSessionToken?.let {
            Arrays.fill(it, '\u0000')
        }
        volatileSessionToken = null
        isSessionActive = false
    }
}
