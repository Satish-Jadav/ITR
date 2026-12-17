package `in`.zerotax.feature.portalbridge

import android.content.Context
import android.os.Environment
import `in`.zerotax.core.model.AisCategory
import `in`.zerotax.core.model.AisTransactionRecord
import `in`.zerotax.core.security.logging.ZeroTaxLogger
import `in`.zerotax.core.security.network.ZeroTaxCloudApiBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Result bundle returned by the ParallelOnboardingPrefetcher in < 6 seconds.
 */
data class PrefetchedOnboardingBundle(
    val pan: String,
    val prefillPersonalJson: JSONObject?,
    val form26AsTdsRecords: List<AisTransactionRecord>,
    val aisTisRecords: List<AisTransactionRecord>,
    val priorYearItrSummary: JSONObject?,
    val discoveredLocalPdfs: List<File>,
    /** True when the e-Filing portal answered as healthy. Not an Account Aggregator check. */
    val portalReachable: Boolean,
    val elapsedMs: Long
)

/**
 * Architectural Accelerator: Fires 5 concurrent coroutine tasks in parallel
 * immediately upon taxpayer authentication:
 * 1. ITD Pre-fill JSON (Personal profile, bank accounts, employer TAN)
 * 2. Form 26AS TDS & TCS Credits
 * 3. AIS / TIS Annual Information Statement
 * 4. Prior-Year ITR JSON (Brought-forward losses, regime history)
 * 5. Local Downloads/ scan for Form 16 and CAS PDFs
 */
class ParallelOnboardingPrefetcher(
    private val context: Context? = null
) {
    companion object {
        private const val TAG = "ZeroTaxPrefetcher"
    }

    suspend fun prefetchEverythingConcurrently(
        pan: String,
        txnId: String? = null,
        verificationToken: String? = null,
        assessmentYear: String = "2026-27"
    ): PrefetchedOnboardingBundle = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val cleanPan = pan.trim().uppercase()
        val maskedPan = "${cleanPan.take(2)}***${cleanPan.takeLast(2)}"
        ZeroTaxLogger.i(TAG, "Starting 5-way parallel onboarding prefetch for PAN $maskedPan")

        coroutineScope {
            // Task 1: Pull ITD Pre-fill / Profile JSON
            val prefillDeferred = async {
                try {
                    ZeroTaxCloudApiBridge.fetchStatutoryManifest(ay = assessmentYear).getOrNull()
                } catch (e: Exception) {
                    ZeroTaxLogger.w(TAG, "Prefetch Task 1 (Prefill) warning: ${e.message}")
                    null
                }
            }

            // Task 2: Pull Form 26AS & AIS / TIS concurrently via verified portal sync
            val portalSyncDeferred = async {
                try {
                    if (!txnId.isNullOrBlank() && !verificationToken.isNullOrBlank()) {
                        ZeroTaxCloudApiBridge.syncPortalRecords(cleanPan, txnId, verificationToken, assessmentYear).getOrNull()
                    } else {
                        null
                    }
                } catch (e: Exception) {
                    ZeroTaxLogger.w(TAG, "Prefetch Task 2 (Portal Sync) warning: ${e.message}")
                    null
                }
            }

            // Task 3: Pull Prior-Year ITR JSON (Brought-forward losses & regime history)
            val priorYearDeferred = async {
                try {
                    ZeroTaxCloudApiBridge.fetchStatutoryTimeline().getOrNull()
                } catch (e: Exception) {
                    ZeroTaxLogger.w(TAG, "Prefetch Task 3 (Prior Year) warning: ${e.message}")
                    null
                }
            }

            // Task 4: Scan local Downloads/ for Form 16 / CAS PDFs
            val localPdfDeferred = async {
                try {
                    val foundFiles = mutableListOf<File>()
                    val downloadDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                    if (downloadDir != null && downloadDir.exists() && downloadDir.isDirectory) {
                        downloadDir.listFiles { file ->
                            file.isFile && file.extension.equals("pdf", ignoreCase = true) &&
                                (file.name.contains("form16", ignoreCase = true) ||
                                 file.name.contains("form-16", ignoreCase = true) ||
                                 file.name.contains("cams", ignoreCase = true) ||
                                 file.name.contains("cas", ignoreCase = true) ||
                                 file.name.contains("itr", ignoreCase = true) ||
                                 file.name.contains("tax", ignoreCase = true))
                        }?.let { foundFiles.addAll(it) }
                    }
                    foundFiles
                } catch (e: Exception) {
                    ZeroTaxLogger.w(TAG, "Prefetch Task 4 (Local PDF scan) warning: ${e.message}")
                    emptyList<File>()
                }
            }

            // Task 5: Check that the e-Filing portal is reachable (no Account Aggregator; it is paid)
            val portalHealthDeferred = async {
                try {
                    val portalHealth = ZeroTaxCloudApiBridge.checkPortalHealth().getOrNull()
                    portalHealth?.optString("eportalStatus") == "HEALTHY"
                } catch (e: Exception) {
                    false
                }
            }

            // Await all 5 parallel tasks concurrently
            val prefillResult = prefillDeferred.await()
            val portalSyncResult = portalSyncDeferred.await()
            val priorYearResult = priorYearDeferred.await()
            val localPdfs = localPdfDeferred.await()
            val portalReachable = portalHealthDeferred.await()

            // Parse returned transactions into typed AisTransactionRecord objects
            val parsed26As = mutableListOf<AisTransactionRecord>()
            val parsedAis = mutableListOf<AisTransactionRecord>()

            portalSyncResult?.optJSONArray("transactions")?.let { txns ->
                for (i in 0 until txns.length()) {
                    val obj = txns.optJSONObject(i) ?: continue
                    val categoryStr = obj.optString("category", "SALARY")
                    val cat = when {
                        categoryStr.contains("SALARY") -> AisCategory.SALARY
                        categoryStr.contains("SAVINGS") -> AisCategory.SAVINGS_INTEREST
                        categoryStr.contains("TIME_DEPOSIT") -> AisCategory.TIME_DEPOSIT_INTEREST
                        categoryStr.contains("DIVIDEND") -> AisCategory.DIVIDENDS
                        categoryStr.contains("SECURITIES") -> AisCategory.SALE_OF_SECURITIES
                        else -> AisCategory.SALARY
                    }

                    val record = AisTransactionRecord(
                        transactionId = obj.optString("id", "TXN-$i"),
                        category = cat,
                        reportingEntity = obj.optString("deductorOrIssuerName", "Deductor"),
                        accountOrFolioNumber = obj.optString("deductorTan", "XXXX00000X"),
                        grossAmount = obj.optLong("grossAmount", 0L),
                        tdsWithheld = obj.optLong("tdsWithheld", 0L),
                        quarterOrDate = obj.optString("transactionDate", "2026-03-31"),
                        suggestedSchedule = obj.optString("statutoryScheduleHint", "Schedule Salary"),
                        isAccepted = true
                    )

                    if (cat == AisCategory.SALARY || cat == AisCategory.TIME_DEPOSIT_INTEREST) {
                        parsed26As.add(record)
                    } else {
                        parsedAis.add(record)
                    }
                }
            }

            // Incorporate any locally captured portal records from live session
            val localTxns = ItdTransactionFetcher().fetchAisTransactions(cleanPan).getOrDefault(emptyList())
            localTxns.forEach { rec ->
                if (rec.category == AisCategory.SALARY || rec.category == AisCategory.TIME_DEPOSIT_INTEREST) {
                    if (parsed26As.none { it.transactionId == rec.transactionId }) parsed26As.add(rec)
                } else {
                    if (parsedAis.none { it.transactionId == rec.transactionId }) parsedAis.add(rec)
                }
            }

            val elapsed = System.currentTimeMillis() - start
            ZeroTaxLogger.i(TAG, "5-way parallel onboarding prefetch completed in ${elapsed}ms")

            PrefetchedOnboardingBundle(
                pan = cleanPan,
                prefillPersonalJson = prefillResult,
                form26AsTdsRecords = HardenedEphemeralPortalBridge.deduplicateTransactions(parsed26As),
                aisTisRecords = HardenedEphemeralPortalBridge.deduplicateTransactions(parsedAis),
                priorYearItrSummary = priorYearResult,
                discoveredLocalPdfs = localPdfs,
                portalReachable = portalReachable,
                elapsedMs = elapsed
            )
        }
    }
}
