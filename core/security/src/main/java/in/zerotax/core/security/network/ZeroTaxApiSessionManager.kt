package `in`.zerotax.core.security.network

import android.content.Context
import android.content.SharedPreferences
import `in`.zerotax.core.security.AesGcmStringSealer
import `in`.zerotax.core.security.AuthRegistryKeystoreKey
import `in`.zerotax.core.security.StringSealer
import `in`.zerotax.core.security.logging.ZeroTaxLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID

/** Asks Google Play Integrity for a token over [nonce]. The app module supplies the real one. */
fun interface IntegrityTokenProvider {
    suspend fun requestToken(nonce: String): String
}

/** One signed-in API session: the server's user id and the rotating refresh token. */
data class StoredApiSession(
    val localUid: String,
    val apiUserId: String,
    val refreshToken: String,
)

interface ApiSessionStorage {
    fun load(): StoredApiSession?
    fun save(session: StoredApiSession)
    fun clear()
    /** A random UUID kept for the life of the install; the server ties refresh tokens to it. */
    fun deviceInstallationId(): String
}

/**
 * Keeps the refresh token sealed with the Keystore AES-GCM key, so it is never
 * readable in the preferences file.
 */
class SealedApiSessionStorage(
    private val prefs: SharedPreferences,
    private val sealer: StringSealer,
) : ApiSessionStorage {

    override fun load(): StoredApiSession? {
        val blob = prefs.getString(KEY_SESSION, null) ?: return null
        val json = sealer.open(blob)?.let { runCatching { Json.parseToJsonElement(it).jsonObject }.getOrNull() }
        if (json == null) {
            prefs.edit().remove(KEY_SESSION).commit()
            return null
        }
        val localUid = json.str("localUid")
        val apiUserId = json.str("apiUserId")
        val refreshToken = json.str("refreshToken")
        if (localUid.isNullOrBlank() || apiUserId.isNullOrBlank() || refreshToken.isNullOrBlank()) return null
        return StoredApiSession(localUid, apiUserId, refreshToken)
    }

    override fun save(session: StoredApiSession) {
        val json = buildJsonObject {
            put("localUid", session.localUid)
            put("apiUserId", session.apiUserId)
            put("refreshToken", session.refreshToken)
        }
        prefs.edit().putString(KEY_SESSION, sealer.seal(json.toString())).commit()
    }

    override fun clear() {
        prefs.edit().remove(KEY_SESSION).commit()
    }

    override fun deviceInstallationId(): String {
        prefs.getString(KEY_DEVICE_ID, null)?.let { existing ->
            if (runCatching { UUID.fromString(existing) }.isSuccess) return existing
        }
        val fresh = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_DEVICE_ID, fresh).commit()
        return fresh
    }

    companion object {
        const val PREFS_FILE = "zt_api_session_vault"
        private const val KEY_SESSION = "api_session_v1"
        private const val KEY_DEVICE_ID = "device_installation_id"
    }
}

/**
 * Real API sign-in, replacing the made-up `zt_access_<uid>` token.
 *
 * The API only issues tokens through Google sign-in: PKCE challenge, Play Integrity,
 * then a DPoP-bound access token (15 minutes) and a rotating refresh token. Accounts
 * that only exist on this phone (email or PAN with a password) have no API account,
 * so they get no token and cloud calls are skipped instead of failing with 401.
 */
object ZeroTaxApiSessionManager {

    private const val TAG = "ZeroTaxApiSession"
    private const val REFRESH_MARGIN_MS = 60_000L
    private const val CONSENT_VERSION = "2026.1"
    private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()

    @Volatile private var storage: ApiSessionStorage? = null
    @Volatile var integrityTokenProvider: IntegrityTokenProvider? = null

    /** HTTP client for the auth calls. It adds the timestamp, request id and DPoP proof headers but never a bearer token. */
    @Volatile var authHttpClientProvider: () -> OkHttpClient = {
        ZeroTaxHardenedApiClient.createHardenedOkHttpClient { null }
    }
    @Volatile var baseUrlProvider: () -> String = { ZeroTaxHardenedApiClient.apiBaseUrl }
    /** Public JWK (kty, crv, x, y) of the key that signs this app's DPoP proofs. */
    @Volatile var dpopPublicJwkProvider: () -> Map<String, String>? = { ZeroTaxHardenedApiClient.currentDpopPublicJwk() }
    @Volatile var clock: () -> Long = { System.currentTimeMillis() }

    private val lock = Any()
    @Volatile private var activeLocalUid: String? = null
    @Volatile private var accessToken: String? = null
    @Volatile private var accessTokenExpiresAtMs: Long = 0L

    fun init(context: Context) {
        if (storage != null) return
        val prefs = context.applicationContext.getSharedPreferences(SealedApiSessionStorage.PREFS_FILE, Context.MODE_PRIVATE)
        storage = SealedApiSessionStorage(prefs, AesGcmStringSealer { AuthRegistryKeystoreKey.getOrCreate() })
    }

    /** For tests, and for callers that build their own storage. */
    fun attachStorage(newStorage: ApiSessionStorage) {
        synchronized(lock) {
            storage = newStorage
            activeLocalUid = null
            accessToken = null
            accessTokenExpiresAtMs = 0L
        }
    }

    /** True when the signed-in local account has a live API session. */
    fun hasActiveSession(): Boolean = activeLocalUid != null

    /**
     * Exchanges a Google ID token for API tokens. [localUid] is the account on this
     * phone that the session belongs to; [consentAcceptedAtEpochMs] is when the user
     * accepted the data-processing terms shown at sign-in.
     */
    suspend fun signInWithGoogle(
        localUid: String,
        googleIdToken: String,
        consentAcceptedAtEpochMs: Long,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val store = storage ?: error("API session storage is not initialised.")
            val integrity = integrityTokenProvider ?: error("Play Integrity is not available on this build.")
            require(googleIdToken.isNotBlank()) { "Google sign-in returned no token." }
            val jwk = dpopPublicJwkProvider() ?: error("This phone could not create its signing key.")

            val verifier = newCodeVerifier()
            val challengeBody = buildJsonObject {
                put("codeChallenge", codeChallengeFor(verifier))
                put("codeChallengeMethod", "S256")
                put("deviceInstallationId", store.deviceInstallationId())
                putJsonObject("dpopPublicKeyJwk") {
                    put("kty", jwk.getValue("kty"))
                    put("crv", jwk.getValue("crv"))
                    put("x", jwk.getValue("x"))
                    put("y", jwk.getValue("y"))
                }
            }
            val challenge = postJson("/api/v1/auth/oauth/challenge", challengeBody)
            val authSessionId = challenge.str("authSessionId") ?: error("The server sent no sign-in session.")
            val nonce = challenge.str("playIntegrityNonce") ?: error("The server sent no integrity nonce.")

            val integrityToken = integrity.requestToken(nonce)

            val exchangeBody = buildJsonObject {
                put("authSessionId", authSessionId)
                put("codeVerifier", verifier)
                put("googleIdToken", googleIdToken)
                put("playIntegrityToken", integrityToken)
                putJsonObject("dpdpSection6Consent") {
                    put("consentVersion", CONSENT_VERSION)
                    put("languageCode", "en-IN")
                    put("acceptedAtEpochMs", consentAcceptedAtEpochMs)
                }
            }
            val tokens = postJson("/api/v1/auth/oauth/google-pkce", exchangeBody)
            val apiUserId = tokens.str("userId") ?: error("The server sent no user id.")
            val newAccess = tokens.str("accessToken") ?: error("The server sent no access token.")
            val newRefresh = tokens.str("refreshToken") ?: error("The server sent no refresh token.")
            val expiresIn = tokens["expiresInSeconds"]?.jsonPrimitive?.longOrNull ?: 900L

            synchronized(lock) {
                store.save(StoredApiSession(localUid, apiUserId, newRefresh))
                activeLocalUid = localUid
                accessToken = newAccess
                accessTokenExpiresAtMs = clock() + expiresIn * 1000L
            }
            ZeroTaxLogger.i(TAG, "API session started")
        }.onFailure { e ->
            ZeroTaxLogger.w(TAG, "API sign-in failed: ${e.message}")
        }
    }

    /**
     * After a password or biometric unlock: picks up the stored session if it belongs
     * to [localUid] and the server still accepts its refresh token.
     */
    suspend fun resume(localUid: String): Boolean = withContext(Dispatchers.IO) {
        val store = storage ?: return@withContext false
        val saved = store.load()
        if (saved == null || saved.localUid != localUid) {
            synchronized(lock) { clearMemoryLocked() }
            return@withContext false
        }
        synchronized(lock) {
            activeLocalUid = localUid
            accessToken = null
            accessTokenExpiresAtMs = 0L
            refreshLocked(store) != null
        }
    }

    /**
     * Token for the Authorization header, refreshed when it is about to expire.
     * Called from OkHttp's interceptor thread, so it may block on the refresh call.
     */
    fun currentAccessToken(): String? {
        val token = accessToken
        if (token != null && clock() < accessTokenExpiresAtMs - REFRESH_MARGIN_MS) return token
        if (activeLocalUid == null) return null
        val store = storage ?: return null
        return synchronized(lock) {
            val again = accessToken
            if (again != null && clock() < accessTokenExpiresAtMs - REFRESH_MARGIN_MS) again
            else if (activeLocalUid == null) null
            else refreshLocked(store)
        }
    }

    /** Ends the session here and, best effort, on the server. */
    suspend fun signOut() = withContext(Dispatchers.IO) {
        val token = accessToken?.takeIf { clock() < accessTokenExpiresAtMs }
        if (token != null) {
            runCatching {
                val request = Request.Builder()
                    .url("${baseUrlProvider()}/api/v1/auth/logout")
                    .post("{}".toRequestBody(JSON_TYPE))
                    .build()
                ZeroTaxHardenedApiClient.createHardenedOkHttpClient { token }.newCall(request).execute().close()
            }
        }
        forgetLocally()
    }

    /** Drops tokens on this phone without calling the server (also used after account erasure). */
    fun forgetLocally() {
        synchronized(lock) {
            storage?.clear()
            clearMemoryLocked()
        }
    }

    private fun clearMemoryLocked() {
        activeLocalUid = null
        accessToken = null
        accessTokenExpiresAtMs = 0L
    }

    /** Must hold [lock]. Returns the new access token, or null when there is none. */
    private fun refreshLocked(store: ApiSessionStorage): String? {
        val saved = store.load()
        if (saved == null || saved.localUid != activeLocalUid) {
            clearMemoryLocked()
            return null
        }
        val body = buildJsonObject {
            put("refreshToken", saved.refreshToken)
            put("deviceInstallationId", store.deviceInstallationId())
        }
        return try {
            val tokens = postJsonBlocking("/api/v1/auth/token/refresh", body)
            val newAccess = tokens.str("accessToken") ?: throw IOException("no access token")
            val newRefresh = tokens.str("refreshToken") ?: throw IOException("no refresh token")
            val expiresIn = tokens["expiresInSeconds"]?.jsonPrimitive?.longOrNull ?: 900L
            store.save(saved.copy(refreshToken = newRefresh))
            accessToken = newAccess
            accessTokenExpiresAtMs = clock() + expiresIn * 1000L
            newAccess
        } catch (e: ApiAuthRejected) {
            // Expired, revoked or reused: the session is over and needs a new Google sign-in.
            ZeroTaxLogger.w(TAG, "Refresh rejected (HTTP ${e.code}); signing out of the API")
            store.clear()
            clearMemoryLocked()
            null
        } catch (e: Exception) {
            // Offline or server error: keep the refresh token and try again later.
            ZeroTaxLogger.w(TAG, "Refresh failed: ${e.message}")
            accessToken = null
            null
        }
    }

    private fun postJson(path: String, body: JsonObject): JsonObject = postJsonBlocking(path, body)

    private fun postJsonBlocking(path: String, body: JsonObject): JsonObject {
        val request = Request.Builder()
            .url("${baseUrlProvider()}$path")
            .post(body.toString().toRequestBody(JSON_TYPE))
            .build()
        authHttpClientProvider().newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (response.code == 400 || response.code == 401 || response.code == 403) {
                throw ApiAuthRejected(response.code, errorCodeOf(text))
            }
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            return Json.parseToJsonElement(text).jsonObject
        }
    }

    private fun errorCodeOf(text: String): String? =
        runCatching { Json.parseToJsonElement(text).jsonObject.str("errorCode") }.getOrNull()

    class ApiAuthRejected(val code: Int, val errorCode: String?) :
        IOException("The server refused sign-in (HTTP $code${errorCode?.let { ", $it" } ?: ""})")

    internal fun newCodeVerifier(): String {
        val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }

    internal fun codeChallengeFor(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }
}

private fun JsonObject.str(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
