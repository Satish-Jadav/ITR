package `in`.zerotax.core.security

import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import `in`.zerotax.core.model.AuthProvider
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Turns a string into ciphertext and back. [open] returns null when it can't decrypt. */
interface StringSealer {
    fun seal(plain: String): String
    fun open(sealed: String): String?
}

/**
 * AES-256-GCM with a fresh random IV per value. Output is "v1:" + base64(iv || ciphertext+tag).
 * On a device the key comes from the Android Keystore, so it never leaves secure hardware.
 */
class AesGcmStringSealer(private val keyProvider: () -> SecretKey) : StringSealer {

    override fun seal(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, keyProvider())
        val iv = cipher.iv
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return PREFIX + Base64.getEncoder().encodeToString(iv + ct)
    }

    override fun open(sealed: String): String? = runCatching {
        if (!sealed.startsWith(PREFIX)) return null
        val raw = Base64.getDecoder().decode(sealed.removePrefix(PREFIX))
        if (raw.size <= IV_BYTES) return null
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, keyProvider(), GCMParameterSpec(TAG_BITS, raw, 0, IV_BYTES))
        String(cipher.doFinal(raw, IV_BYTES, raw.size - IV_BYTES), Charsets.UTF_8)
    }.getOrNull()

    companion object {
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val PREFIX = "v1:"
        private const val IV_BYTES = 12
        private const val TAG_BITS = 128
    }
}

/** Keystore key for the account registry. No user auth: the app must read who is enrolled before unlock. */
object AuthRegistryKeystoreKey {
    private const val KEYSTORE = "AndroidKeyStore"
    private const val ALIAS = "zt_auth_registry_key_v1"

    @Synchronized
    fun getOrCreate(): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(
            ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(spec)
        return generator.generateKey()
    }
}

/**
 * Keeps the on-device account list (emails, PANs, password hashes and salts) as one
 * encrypted value instead of readable JSON in SharedPreferences. On first load it moves
 * any old plaintext entries into the encrypted value and deletes them.
 */
class EncryptedAuthRegistryStore(
    private val prefs: SharedPreferences,
    private val sealer: StringSealer
) {
    data class Snapshot(
        val users: Map<String, ZeroTaxAuthSecurityManager.StoredUserRecord> = emptyMap(),
        val lastEnrolledEmail: String? = null,
        val firstLoginCompleted: Boolean = false
    )

    fun load(): Snapshot {
        val sealed = prefs.getString(KEY_BLOB, null)
        if (sealed != null) {
            val json = sealer.open(sealed)
            if (json != null) {
                parseSnapshot(json)?.let { return it }
            }
            // The Keystore key is gone (reinstall, restore, lock-screen reset) or the value is
            // damaged. The accounts can't be read back, so start clean rather than crash.
            prefs.edit().remove(KEY_BLOB).commit()
            return Snapshot()
        }
        val legacy = readLegacy()
        if (legacy.users.isNotEmpty() || legacy.firstLoginCompleted || legacy.lastEnrolledEmail != null) {
            save(legacy)
        }
        removeLegacyKeys()
        return legacy
    }

    /** Throws if the value can't be encrypted; nothing is ever written in plaintext. */
    fun save(snapshot: Snapshot) {
        val sealed = sealer.seal(encodeSnapshot(snapshot))
        prefs.edit().putString(KEY_BLOB, sealed).commit()
    }

    private fun readLegacy(): Snapshot {
        val users = mutableMapOf<String, ZeroTaxAuthSecurityManager.StoredUserRecord>()
        for ((key, value) in prefs.all) {
            if (key == KEY_BLOB || key in LEGACY_FLAG_KEYS || value !is String) continue
            val obj = runCatching { Json.parseToJsonElement(value).jsonObject }.getOrNull() ?: continue
            decodeRecord(obj)?.let { users[key] = it }
        }
        return Snapshot(
            users = users,
            lastEnrolledEmail = prefs.getString(LEGACY_LAST_EMAIL, null)?.takeIf { it.isNotBlank() },
            firstLoginCompleted = prefs.getBoolean(LEGACY_FIRST_LOGIN, false)
        )
    }

    private fun removeLegacyKeys() {
        val editor = prefs.edit()
        var changed = false
        for (key in prefs.all.keys) {
            if (key != KEY_BLOB) {
                editor.remove(key)
                changed = true
            }
        }
        if (changed) editor.commit()
    }

    companion object {
        const val PREFS_FILE = "zt_auth_users_vault"
        const val KEY_BLOB = "registry_v2"
        private const val LEGACY_FIRST_LOGIN = "has_completed_first_login"
        private const val LEGACY_LAST_EMAIL = "last_enrolled_user_email"
        private val LEGACY_FLAG_KEYS = setOf(
            LEGACY_FIRST_LOGIN, LEGACY_LAST_EMAIL, "last_enrolled_pan", "last_enrolled_name"
        )

        fun encodeSnapshot(s: Snapshot): String = buildJsonObject {
            s.lastEnrolledEmail?.let { put("lastEnrolledEmail", it) }
            put("firstLoginCompleted", s.firstLoginCompleted)
            put("users", buildJsonArray { s.users.values.forEach { add(encodeRecord(it)) } })
        }.toString()

        fun parseSnapshot(json: String): Snapshot? = runCatching {
            val root = Json.parseToJsonElement(json).jsonObject
            val users = (root["users"] as? JsonArray).orEmpty()
                .mapNotNull { decodeRecord(it.jsonObject) }
                .associateBy { it.email }
            Snapshot(
                users = users,
                lastEnrolledEmail = (root["lastEnrolledEmail"] as? JsonPrimitive)?.contentOrNull,
                firstLoginCompleted = (root["firstLoginCompleted"] as? JsonPrimitive)?.booleanOrNull ?: false
            )
        }.getOrNull()

        private fun encodeRecord(r: ZeroTaxAuthSecurityManager.StoredUserRecord): JsonObject = buildJsonObject {
            put("uid", r.uid)
            put("email", r.email)
            put("displayName", r.displayName)
            put("passwordHash", r.passwordHash)
            put("salt", r.salt)
            put("authProvider", r.authProvider.name)
            put("isVerified", r.isVerified)
            if (!r.pan.isNullOrBlank()) put("pan", r.pan)
        }

        private fun decodeRecord(o: JsonObject): ZeroTaxAuthSecurityManager.StoredUserRecord? = runCatching {
            fun str(k: String) = o[k]!!.jsonPrimitive.content
            ZeroTaxAuthSecurityManager.StoredUserRecord(
                uid = str("uid"),
                email = str("email"),
                displayName = str("displayName"),
                passwordHash = str("passwordHash"),
                salt = str("salt"),
                authProvider = AuthProvider.valueOf(str("authProvider")),
                isVerified = o["isVerified"]?.jsonPrimitive?.booleanOrNull ?: false,
                pan = (o["pan"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
            )
        }.getOrNull()
    }
}
