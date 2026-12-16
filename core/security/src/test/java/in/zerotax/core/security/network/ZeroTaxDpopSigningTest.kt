package `in`.zerotax.core.security.network

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.util.Base64

class ZeroTaxDpopSigningTest {

    private fun newKeyPair() = KeyPairGenerator.getInstance("EC").apply {
        initialize(ECGenParameterSpec("secp256r1"))
    }.generateKeyPair()

    @Test
    fun derSignature_becomesA64ByteJwsSignatureThatVerifies() {
        val kp = newKeyPair()
        repeat(50) { i ->
            val input = "header.claims-$i".toByteArray()
            val der = Signature.getInstance("SHA256withECDSA").run {
                initSign(kp.private); update(input); sign()
            }
            val jose = ZeroTaxHardenedApiClient.derToJoseEs256(der)
            assertEquals(64, jose.size)
            // P1363 is the same R||S layout that JWS ES256 uses.
            val ok = Signature.getInstance("SHA256withECDSAinP1363Format").run {
                initVerify(kp.public); update(input); verify(jose)
            }
            assertTrue(ok, "signature $i did not verify")
        }
    }

    @Test
    fun publicJwk_alwaysHas32ByteCoordinates() {
        val dec = Base64.getUrlDecoder()
        var sawShortCoordinate = false
        repeat(1500) {
            val pub = newKeyPair().public as ECPublicKey
            if (pub.w.affineX.bitLength() <= 248 || pub.w.affineY.bitLength() <= 248) sawShortCoordinate = true
            val jwk = ZeroTaxHardenedApiClient.ecPublicJwk(pub)
            val x = dec.decode(jwk.getValue("x"))
            val y = dec.decode(jwk.getValue("y"))
            assertEquals(32, x.size)
            assertEquals(32, y.size)
            assertEquals(pub.w.affineX, BigInteger(1, x))
            assertEquals(pub.w.affineY, BigInteger(1, y))
            assertEquals("EC", jwk["kty"]); assertEquals("P-256", jwk["crv"])
        }
        assertTrue(sawShortCoordinate, "no key with a leading zero byte came up; the padding case was not exercised")
    }
}
