package `in`.zerotax.core.security.network

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.TimeUnit

class ZeroTaxApiSessionManagerTest {

    private class MemoryStorage : ApiSessionStorage {
        var session: StoredApiSession? = null
        val deviceId = "3f1c2b8e-6c1d-4c84-9a57-0d7b9d1f3e21"
        override fun load() = session
        override fun save(session: StoredApiSession) { this.session = session }
        override fun clear() { session = null }
        override fun deviceInstallationId() = deviceId
    }

    private lateinit var server: MockWebServer
    private lateinit var storage: MemoryStorage
    private var now = 1_800_000_000_000L
    private val integrityNonces = mutableListOf<String>()

    private val testJwk = mapOf(
        "kty" to "EC",
        "crv" to "P-256",
        "x" to "f83OJ3D2xF1Bg8vub9tLe1gHMzV76e8Tus9uPHvRVEU",
        "y" to "x_FEzRu9m36HLN_tue659LNpXW6pCyStikYjKIWI5a0",
    )

    @BeforeEach
    fun setUp() {
        server = MockWebServer().also { it.start() }
        storage = MemoryStorage()
        integrityNonces.clear()
        ZeroTaxApiSessionManager.attachStorage(storage)
        ZeroTaxApiSessionManager.authHttpClientProvider = { OkHttpClient() }
        ZeroTaxApiSessionManager.baseUrlProvider = { server.url("/").toString().trimEnd('/') }
        ZeroTaxApiSessionManager.dpopPublicJwkProvider = { testJwk }
        ZeroTaxApiSessionManager.clock = { now }
        ZeroTaxApiSessionManager.integrityTokenProvider = IntegrityTokenProvider { nonce ->
            integrityNonces += nonce
            "integrity-for-$nonce"
        }
    }

    @AfterEach
    fun tearDown() {
        ZeroTaxApiSessionManager.forgetLocally()
        server.shutdown()
    }

    private fun json(body: String) = MockResponse().setResponseCode(200)
        .setHeader("Content-Type", "application/json").setBody(body)

    private fun enqueueGoogleSignIn(refresh: String = "zt_rt_first_refresh_token_value_000000") {
        server.enqueue(json("""{"authSessionId":"sess-1","playIntegrityNonce":"nonce-abc","expiresInSeconds":300}"""))
        server.enqueue(json("""{"userId":"api-user-1","tokenType":"DPoP","accessToken":"access-1","expiresInSeconds":900,"refreshToken":"$refresh","refreshExpiresInSeconds":2592000}"""))
    }

    private fun takeJson() = server.takeRequest(2, TimeUnit.SECONDS)!!.let { req ->
        req.path to Json.parseToJsonElement(req.body.readUtf8()).jsonObject
    }

    @Test
    fun googleSignIn_runsChallengeThenExchange_andStoresSession() = runBlocking {
        enqueueGoogleSignIn()

        val result = ZeroTaxApiSessionManager.signInWithGoogle("local-1", "google-id-token", 1_799_999_999_000L)
        assertTrue(result.isSuccess, result.exceptionOrNull()?.toString())

        val (challengePath, challenge) = takeJson()
        assertEquals("/api/v1/auth/oauth/challenge", challengePath)
        assertEquals("S256", challenge["codeChallengeMethod"]!!.jsonPrimitive.content)
        assertEquals(storage.deviceId, challenge["deviceInstallationId"]!!.jsonPrimitive.content)
        val sentJwk = challenge["dpopPublicKeyJwk"]!!.jsonObject
        assertEquals(testJwk["x"], sentJwk["x"]!!.jsonPrimitive.content)
        assertEquals(setOf("kty", "crv", "x", "y"), sentJwk.keys)

        val (exchangePath, exchange) = takeJson()
        assertEquals("/api/v1/auth/oauth/google-pkce", exchangePath)
        assertEquals("sess-1", exchange["authSessionId"]!!.jsonPrimitive.content)
        assertEquals("google-id-token", exchange["googleIdToken"]!!.jsonPrimitive.content)
        assertEquals("integrity-for-nonce-abc", exchange["playIntegrityToken"]!!.jsonPrimitive.content)
        assertEquals(listOf("nonce-abc"), integrityNonces)
        // The verifier sent in step two must hash to the challenge sent in step one.
        val verifier = exchange["codeVerifier"]!!.jsonPrimitive.content
        assertEquals(challenge["codeChallenge"]!!.jsonPrimitive.content, ZeroTaxApiSessionManager.codeChallengeFor(verifier))
        val consent = exchange["dpdpSection6Consent"]!!.jsonObject
        assertEquals(1_799_999_999_000L, consent["acceptedAtEpochMs"]!!.jsonPrimitive.long)

        assertTrue(ZeroTaxApiSessionManager.hasActiveSession())
        assertEquals("access-1", ZeroTaxApiSessionManager.currentAccessToken())
        assertEquals(StoredApiSession("local-1", "api-user-1", "zt_rt_first_refresh_token_value_000000"), storage.session)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun noMadeUpToken_withoutASession() {
        assertFalse(ZeroTaxApiSessionManager.hasActiveSession())
        assertNull(ZeroTaxApiSessionManager.currentAccessToken())
        assertEquals(0, server.requestCount)
    }

    @Test
    fun expiringToken_isRefreshed_andRefreshTokenRotates() = runBlocking {
        enqueueGoogleSignIn()
        assertTrue(ZeroTaxApiSessionManager.signInWithGoogle("local-1", "google-id-token", now).isSuccess)
        takeJson(); takeJson()

        now += 850_000L // inside the 60 s margin of the 900 s token
        server.enqueue(json("""{"accessToken":"access-2","expiresInSeconds":900,"refreshToken":"zt_rt_second_refresh_token_value_00000"}"""))
        assertEquals("access-2", ZeroTaxApiSessionManager.currentAccessToken())

        val (path, body) = takeJson()
        assertEquals("/api/v1/auth/token/refresh", path)
        assertEquals("zt_rt_first_refresh_token_value_000000", body["refreshToken"]!!.jsonPrimitive.content)
        assertEquals(storage.deviceId, body["deviceInstallationId"]!!.jsonPrimitive.content)
        assertEquals("zt_rt_second_refresh_token_value_00000", storage.session!!.refreshToken)

        // A fresh token is reused without another call.
        assertEquals("access-2", ZeroTaxApiSessionManager.currentAccessToken())
        assertEquals(3, server.requestCount)
    }

    @Test
    fun rejectedRefresh_endsTheSession() = runBlocking {
        enqueueGoogleSignIn()
        assertTrue(ZeroTaxApiSessionManager.signInWithGoogle("local-1", "google-id-token", now).isSuccess)
        now += 900_000L
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"errorCode":"REFRESH_TOKEN_REUSED"}"""))

        assertNull(ZeroTaxApiSessionManager.currentAccessToken())
        assertFalse(ZeroTaxApiSessionManager.hasActiveSession())
        assertNull(storage.session)
    }

    @Test
    fun serverErrorOnRefresh_keepsTheRefreshToken() = runBlocking {
        enqueueGoogleSignIn()
        assertTrue(ZeroTaxApiSessionManager.signInWithGoogle("local-1", "google-id-token", now).isSuccess)
        now += 900_000L
        server.enqueue(MockResponse().setResponseCode(503))

        assertNull(ZeroTaxApiSessionManager.currentAccessToken())
        assertTrue(ZeroTaxApiSessionManager.hasActiveSession())
        assertNotNull(storage.session)

        server.enqueue(json("""{"accessToken":"access-3","expiresInSeconds":900,"refreshToken":"zt_rt_third_refresh_token_value_000000"}"""))
        assertEquals("access-3", ZeroTaxApiSessionManager.currentAccessToken())
    }

    @Test
    fun resume_onlyForTheAccountThatOwnsTheSession() = runBlocking {
        storage.session = StoredApiSession("local-1", "api-user-1", "zt_rt_saved_refresh_token_value_000000")

        assertFalse(ZeroTaxApiSessionManager.resume("someone-else"))
        assertFalse(ZeroTaxApiSessionManager.hasActiveSession())
        assertEquals(0, server.requestCount)

        server.enqueue(json("""{"accessToken":"access-r","expiresInSeconds":900,"refreshToken":"zt_rt_resumed_refresh_token_value_0000"}"""))
        assertTrue(ZeroTaxApiSessionManager.resume("local-1"))
        assertEquals("access-r", ZeroTaxApiSessionManager.currentAccessToken())
    }

    @Test
    fun failedGoogleExchange_storesNothing() = runBlocking {
        server.enqueue(json("""{"authSessionId":"sess-1","playIntegrityNonce":"nonce-abc","expiresInSeconds":300}"""))
        server.enqueue(MockResponse().setResponseCode(403).setBody("""{"errorCode":"PLAY_INTEGRITY_FAILED"}"""))

        val result = ZeroTaxApiSessionManager.signInWithGoogle("local-1", "google-id-token", now)
        assertTrue(result.isFailure)
        assertFalse(ZeroTaxApiSessionManager.hasActiveSession())
        assertNull(storage.session)
    }

    @Test
    fun forgetLocally_clearsStoredAndInMemoryTokens() = runBlocking {
        enqueueGoogleSignIn()
        assertTrue(ZeroTaxApiSessionManager.signInWithGoogle("local-1", "google-id-token", now).isSuccess)
        ZeroTaxApiSessionManager.forgetLocally()
        assertNull(storage.session)
        assertNull(ZeroTaxApiSessionManager.currentAccessToken())
    }

    @Test
    fun pkceChallenge_matchesRfc7636Example() {
        // RFC 7636 appendix B.
        assertEquals(
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            ZeroTaxApiSessionManager.codeChallengeFor("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"),
        )
        val verifier = ZeroTaxApiSessionManager.newCodeVerifier()
        assertEquals(43, verifier.length)
        assertTrue(verifier.matches(Regex("[A-Za-z0-9_-]+")))
        assertEquals(43, ZeroTaxApiSessionManager.codeChallengeFor(verifier).length)
        assertNotNull(MessageDigest.getInstance("SHA-256"))
        assertNotNull(Base64.getUrlEncoder())
    }
}
