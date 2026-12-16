package `in`.zerotax.core.security

import android.content.SharedPreferences
import `in`.zerotax.core.model.AuthProvider
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class EncryptedAuthRegistryStoreTest {

    private val key: SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val sealer = AesGcmStringSealer { key }

    // Fake test PAN, not a real one.
    private val testPan = "ABCDE1234F"

    @Test
    fun sealer_RoundTripsAndRejectsTamperingOrWrongKey() {
        val sealed = sealer.seal("hello $testPan")
        assertFalse(sealed.contains(testPan))
        assertEquals("hello $testPan", sealer.open(sealed))
        assertNotEquals(sealed, sealer.seal("hello $testPan"), "IV must be fresh per value")

        val chars = sealed.toCharArray()
        val i = chars.size - 3
        chars[i] = if (chars[i] == 'A') 'B' else 'A'
        assertNull(sealer.open(String(chars)))

        val otherKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        assertNull(AesGcmStringSealer { otherKey }.open(sealed))
        assertNull(sealer.open("not sealed"))
    }

    @Test
    fun load_MovesPlaintextEntriesIntoEncryptedValue() {
        val prefs = FakePrefs()
        prefs.data["taxpayer@zerotax.in"] =
            """{"uid":"usr_1","email":"taxpayer@zerotax.in","displayName":"Test User","passwordHash":"deadbeefhash","salt":"saltsalt","authProvider":"EMAIL_PASSWORD","isVerified":true,"pan":"$testPan"}"""
        prefs.data["has_completed_first_login"] = true
        prefs.data["last_enrolled_user_email"] = "taxpayer@zerotax.in"
        prefs.data["last_enrolled_pan"] = testPan
        prefs.data["last_enrolled_name"] = "Test User"

        val snapshot = EncryptedAuthRegistryStore(prefs, sealer).load()

        assertEquals(testPan, snapshot.users["taxpayer@zerotax.in"]?.pan)
        assertEquals("taxpayer@zerotax.in", snapshot.lastEnrolledEmail)
        assertTrue(snapshot.firstLoginCompleted)
        assertEquals(setOf(EncryptedAuthRegistryStore.KEY_BLOB), prefs.data.keys)
        val stored = prefs.data[EncryptedAuthRegistryStore.KEY_BLOB] as String
        assertFalse(stored.contains(testPan))
        assertFalse(stored.contains("deadbeefhash"))
        assertFalse(stored.contains("taxpayer@zerotax.in"))

        // A second load reads the encrypted value back.
        val again = EncryptedAuthRegistryStore(prefs, sealer).load()
        assertEquals(snapshot, again)
    }

    @Test
    fun load_UnreadableValueStartsCleanInsteadOfCrashing() {
        val prefs = FakePrefs()
        prefs.data[EncryptedAuthRegistryStore.KEY_BLOB] = "v1:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
        val snapshot = EncryptedAuthRegistryStore(prefs, sealer).load()
        assertTrue(snapshot.users.isEmpty())
        assertFalse(prefs.data.containsKey(EncryptedAuthRegistryStore.KEY_BLOB))
    }

    @Test
    fun authManager_StoresNothingReadableAndReloadsAccounts() = runBlocking {
        val prefs = FakePrefs()
        try {
            ZeroTaxAuthSecurityManager.attachStore(EncryptedAuthRegistryStore(prefs, sealer))
            ZeroTaxAuthSecurityManager.signOut()
            val email = "store.test@zerotax.in"
            assertTrue(ZeroTaxAuthSecurityManager.signUpWithEmail(email, "StrongPassword123!", "Store Test", testPan).isSuccess)

            assertEquals(setOf(EncryptedAuthRegistryStore.KEY_BLOB), prefs.data.keys)
            val stored = prefs.data[EncryptedAuthRegistryStore.KEY_BLOB] as String
            assertFalse(stored.contains(testPan))
            assertFalse(stored.contains(email))

            // Simulate an app restart.
            ZeroTaxAuthSecurityManager.signOut()
            ZeroTaxAuthSecurityManager.attachStore(EncryptedAuthRegistryStore(prefs, sealer))
            assertEquals(email, ZeroTaxAuthSecurityManager.getLastEnrolledUser()?.email)
            assertEquals(AuthProvider.EMAIL_PASSWORD, ZeroTaxAuthSecurityManager.getLastEnrolledUser()?.authProvider)
            assertTrue(ZeroTaxAuthSecurityManager.signInWithEmail(email, "StrongPassword123!").isSuccess)
            assertTrue(ZeroTaxAuthSecurityManager.signInWithEmail(email, "WrongPassword123!").isFailure)
        } finally {
            ZeroTaxAuthSecurityManager.signOut()
            ZeroTaxAuthSecurityManager.attachStore(EncryptedAuthRegistryStore(FakePrefs(), sealer))
        }
    }

    /** In-memory SharedPreferences for JVM tests. */
    private class FakePrefs : SharedPreferences {
        val data = linkedMapOf<String, Any?>()

        override fun getAll(): MutableMap<String, *> = LinkedHashMap(data)
        override fun getString(key: String?, defValue: String?) = data[key] as? String ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?) = defValues
        override fun getInt(key: String?, defValue: Int) = data[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long) = data[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float) = data[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean) = data[key] as? Boolean ?: defValue
        override fun contains(key: String?) = data.containsKey(key)
        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val puts = linkedMapOf<String, Any?>()
            private val removes = mutableSetOf<String>()
            private var clear = false
            override fun putString(key: String, value: String?) = apply { puts[key] = value }
            override fun putStringSet(key: String, values: MutableSet<String>?) = apply { puts[key] = values }
            override fun putInt(key: String, value: Int) = apply { puts[key] = value }
            override fun putLong(key: String, value: Long) = apply { puts[key] = value }
            override fun putFloat(key: String, value: Float) = apply { puts[key] = value }
            override fun putBoolean(key: String, value: Boolean) = apply { puts[key] = value }
            override fun remove(key: String) = apply { removes += key }
            override fun clear() = apply { clear = true }
            override fun commit(): Boolean {
                if (clear) data.clear()
                removes.forEach { data.remove(it) }
                data.putAll(puts)
                return true
            }
            override fun apply() { commit() }
        }
    }
}
