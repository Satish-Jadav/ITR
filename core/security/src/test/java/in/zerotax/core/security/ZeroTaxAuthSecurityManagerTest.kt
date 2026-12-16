package `in`.zerotax.core.security

import `in`.zerotax.core.model.AuthProvider
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class ZeroTaxAuthSecurityManagerTest {

    @BeforeEach
    fun setUp() {
        ZeroTaxAuthSecurityManager.signOut()
    }

    @Test
    fun testSignUpAndSignInWithEmail_Success() = runBlocking {
        val email = "taxpayer@zerotax.in"
        val password = "StrongPassword123!"
        val name = "Vikram Sharma"

        // 1. Sign up new account
        val signUpResult = ZeroTaxAuthSecurityManager.signUpWithEmail(email, password, name)
        assertTrue(signUpResult.isSuccess)
        val profile = signUpResult.getOrThrow()
        assertEquals(email, profile.email)
        assertEquals(name, profile.displayName)
        assertEquals(AuthProvider.EMAIL_PASSWORD, profile.authProvider)
        assertTrue(ZeroTaxAuthSecurityManager.isAuthenticated())

        // 2. Sign out
        ZeroTaxAuthSecurityManager.signOut()
        assertFalse(ZeroTaxAuthSecurityManager.isAuthenticated())

        // 3. Sign in with same credentials
        val signInResult = ZeroTaxAuthSecurityManager.signInWithEmail(email, password)
        assertTrue(signInResult.isSuccess)
        val loggedIn = signInResult.getOrThrow()
        assertEquals(email, loggedIn.email)
        assertEquals(name, loggedIn.displayName)
    }

    @Test
    fun testSignInWithEmail_InvalidEmailOrPassword_FailsGracefully() = runBlocking {
        val invalidEmailResult = ZeroTaxAuthSecurityManager.signInWithEmail("invalid-email", "secret123")
        assertTrue(invalidEmailResult.isFailure)
        assertTrue(invalidEmailResult.exceptionOrNull()?.message?.contains("valid Login ID") == true)

        val shortPasswordResult = ZeroTaxAuthSecurityManager.signInWithEmail("valid@test.com", "123")
        assertTrue(shortPasswordResult.isFailure)
        assertTrue(shortPasswordResult.exceptionOrNull()?.message?.contains("at least 6 characters") == true)
    }

    @Test
    fun testSignInWithGoogle_CreatesGoogleAuthProfile() = runBlocking {
        val googleEmail = "vikram.google@gmail.com"
        val displayName = "Vikram Google"
        val idToken = "eyJhbGciOiJSUzI1NiIs..."

        val result = ZeroTaxAuthSecurityManager.signInWithGoogle(idToken, googleEmail, displayName)
        assertTrue(result.isSuccess)
        val profile = result.getOrThrow()

        assertEquals(googleEmail, profile.email)
        assertEquals(displayName, profile.displayName)
        assertEquals(AuthProvider.GOOGLE, profile.authProvider)
        assertTrue(profile.uid.startsWith("goog_"))
        assertTrue(ZeroTaxAuthSecurityManager.isAuthenticated())
    }

    @Test
    fun testSignInAsGuestOffline_CreatesLocalEncryptedVaultProfile() = runBlocking {
        val guest = ZeroTaxAuthSecurityManager.signInAsGuestOffline()

        assertEquals(AuthProvider.GUEST_LOCAL, guest.authProvider)
        assertEquals("Local Vault User", guest.displayName)
        assertTrue(guest.uid.startsWith("guest_"))
        assertTrue(ZeroTaxAuthSecurityManager.isAuthenticated())
    }

    @Test
    fun testSignInWithBiometrics_WithoutDeviceCipher_Fails() = runBlocking {
        // A call with no cipher (for example after a prompt error or a hooked
        // callback) must not sign anyone in.
        val bioResult = ZeroTaxAuthSecurityManager.signInWithBiometrics(null)
        assertTrue(bioResult.isFailure)
        assertFalse(ZeroTaxAuthSecurityManager.isAuthenticated())
    }

    @Test
    fun testSignInWithGoogle_DoesNotTakeOverPasswordAccount() = runBlocking {
        val email = "password.owner@zerotax.in"
        assertTrue(ZeroTaxAuthSecurityManager.signUpWithEmail(email, "StrongPassword123!", "Owner").isSuccess)
        ZeroTaxAuthSecurityManager.signOut()

        val google = ZeroTaxAuthSecurityManager.signInWithGoogle("eyJhbGciOiJSUzI1NiIs...", email, "Someone Else")
        assertTrue(google.isFailure)
        assertFalse(ZeroTaxAuthSecurityManager.isAuthenticated())

        // The password account still works.
        assertTrue(ZeroTaxAuthSecurityManager.signInWithEmail(email, "StrongPassword123!").isSuccess)
    }

    @Test
    fun testSignInWithEmail_UnregisteredAccount_FailsExplicitly() = runBlocking {
        // VUL-03 FIX: Sign-in must NEVER auto-register unknown accounts
        val unregisteredEmail = "ghost.unregistered@zerotax.local"
        val result = ZeroTaxAuthSecurityManager.signInWithEmail(unregisteredEmail, "SomePassword123")
        assertTrue(result.isFailure)
        val message = result.exceptionOrNull()?.message ?: ""
        assertTrue(message.contains("No account found", ignoreCase = true))
    }

    @Test
    fun testSignInWithUnknownPan_FailsAndCreatesNoAccount() = runBlocking {
        // Test fixture PAN, not a real one.
        val unknownPan = "ZZZPZ0001Z"
        val result = ZeroTaxAuthSecurityManager.signInWithLoginId(unknownPan, "AnyPassword123")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("No account on this phone uses that PAN"))
        assertFalse(ZeroTaxAuthSecurityManager.isAuthenticated())

        // Trying again with another password must still fail: nothing was created the first time.
        assertTrue(ZeroTaxAuthSecurityManager.signInWithLoginId(unknownPan, "AnyPassword123").isFailure)
        assertTrue(ZeroTaxAuthSecurityManager.signInWithLoginId(unknownPan.lowercase(), "OtherPassword456").isFailure)
        assertFalse(ZeroTaxAuthSecurityManager.isAuthenticated())
    }

    @Test
    fun testSignInWithRegisteredPan_NeedsTheRightPassword() = runBlocking {
        val email = "pan.owner.${java.util.UUID.randomUUID()}@zerotax.in"
        val pan = "ZZZPZ0002Z"
        assertTrue(ZeroTaxAuthSecurityManager.signUpWithEmail(email, "StrongPassword123!", "Pan Owner", pan).isSuccess)
        ZeroTaxAuthSecurityManager.signOut()

        assertTrue(ZeroTaxAuthSecurityManager.signInWithLoginId(pan, "WrongPassword999").isFailure)
        assertFalse(ZeroTaxAuthSecurityManager.isAuthenticated())

        val ok = ZeroTaxAuthSecurityManager.signInWithLoginId(pan, "StrongPassword123!")
        assertTrue(ok.isSuccess)
        assertEquals(email, ok.getOrNull()?.email)
    }

    @Test
    fun testSignUpAgain_CannotOverwriteAccountOrClaimPan() = runBlocking {
        val email = "first.owner.${java.util.UUID.randomUUID()}@zerotax.in"
        val pan = "ZZZPZ0003Z"
        assertTrue(ZeroTaxAuthSecurityManager.signUpWithEmail(email, "StrongPassword123!", "First Owner", pan).isSuccess)
        ZeroTaxAuthSecurityManager.signOut()

        // Same email, new password: refused, and the old password still works.
        val again = ZeroTaxAuthSecurityManager.signUpWithEmail(email, "AttackerPassword1!", "Attacker")
        assertTrue(again.isFailure)
        assertFalse(ZeroTaxAuthSecurityManager.isAuthenticated())
        assertTrue(ZeroTaxAuthSecurityManager.signInWithEmail(email, "AttackerPassword1!").isFailure)
        ZeroTaxAuthSecurityManager.signOut()

        // A different email cannot take the same PAN.
        val otherEmail = "second.owner.${java.util.UUID.randomUUID()}@zerotax.in"
        val claim = ZeroTaxAuthSecurityManager.signUpWithEmail(otherEmail, "AttackerPassword1!", "Attacker", pan)
        assertTrue(claim.isFailure)
        assertTrue(ZeroTaxAuthSecurityManager.signInWithLoginId(pan, "AttackerPassword1!").isFailure)
        assertEquals(email, ZeroTaxAuthSecurityManager.signInWithLoginId(pan, "StrongPassword123!").getOrNull()?.email)
    }

    @Test
    fun testLinkPan_DoesNotMovePanFromAnotherAccount() = runBlocking {
        val ownerEmail = "link.owner.${java.util.UUID.randomUUID()}@zerotax.in"
        val pan = "ZZZPZ0004Z"
        assertTrue(ZeroTaxAuthSecurityManager.signUpWithEmail(ownerEmail, "StrongPassword123!", "Owner", pan).isSuccess)
        ZeroTaxAuthSecurityManager.signOut()

        val otherEmail = "link.other.${java.util.UUID.randomUUID()}@zerotax.in"
        assertTrue(ZeroTaxAuthSecurityManager.signUpWithEmail(otherEmail, "OtherPassword123!", "Other").isSuccess)
        ZeroTaxAuthSecurityManager.linkPanToActiveUser(pan)
        ZeroTaxAuthSecurityManager.signOut()

        assertEquals(ownerEmail, ZeroTaxAuthSecurityManager.signInWithLoginId(pan, "StrongPassword123!").getOrNull()?.email)
        ZeroTaxAuthSecurityManager.signOut()
        assertTrue(ZeroTaxAuthSecurityManager.signInWithLoginId(pan, "OtherPassword123!").isFailure)
    }

    @Test
    fun testPasswordLoginOnGoogleAccount_IsRefused() = runBlocking {
        val email = "google.only.${java.util.UUID.randomUUID()}@zerotax.in"
        assertTrue(ZeroTaxAuthSecurityManager.signInWithGoogle("eyJhbGciOiJSUzI1NiIs...", email, "Google User").isSuccess)
        ZeroTaxAuthSecurityManager.signOut()

        val result = ZeroTaxAuthSecurityManager.signInWithEmail(email, "WhateverPassword1")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("Continue with Google"))
        assertFalse(ZeroTaxAuthSecurityManager.isAuthenticated())
    }
}
