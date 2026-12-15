package `in`.zerotax.core.database

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object SqlCipherHardwareVaultBuilder {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val MASTER_KEY_ALIAS = "zero_tax_sqlcipher_master_key_v1"
    private const val BIOMETRIC_KEY_ALIAS = "zero_tax_biometric_unlock_key_v1"
    private const val PREFS_FILE = "zero_tax_wrapped_passphrase_prefs"
    private const val KEY_CIPHERTEXT = "ct"
    private const val KEY_IV = "iv"
    private const val GCM_TAG_LENGTH_BITS = 128
    private const val PASSPHRASE_BYTE_COUNT = 32

    fun build(context: Context): ZeroTaxVaultDatabase {
        runCatching { System.loadLibrary("sqlcipher") }
        val passphrase = getOrCreateWrappedPassphrase(context)
        val factory = SupportOpenHelperFactory(passphrase.copyOf(), null, true)
        // Memory hardening: Immediately wipe local passphrase byte array
        passphrase.fill(0)

        return Room.databaseBuilder(
            context.applicationContext,
            ZeroTaxVaultDatabase::class.java,
            "zero_tax_vault.db"
        )
            .openHelperFactory(factory)
            .addCallback(object : RoomDatabase.Callback() {
                override fun onOpen(db: SupportSQLiteDatabase) {
                    super.onOpen(db)
                    runCatching { db.query("PRAGMA cipher_memory_security = ON;").close() }
                    runCatching { db.query("PRAGMA secure_delete = ON;").close() }
                    runCatching { db.query("PRAGMA foreign_keys = ON;").close() }
                }
            })
            .build()
    }

    /**
     * Cipher for BiometricPrompt.CryptoObject. It uses its own Keystore key that
     * works only right after a strong biometric match, so a cipher that can
     * encrypt is proof the user passed the prompt. (The database master key has
     * no such rule, so it can't be used for this.)
     */
    fun createCipherForBiometricAuth(): Cipher {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        try {
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateBiometricKey())
        } catch (e: android.security.keystore.KeyPermanentlyInvalidatedException) {
            // A fingerprint or face was added or removed: the old key is gone for
            // good. Make a new one; the next prompt confirms the current biometrics.
            KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }.deleteEntry(BIOMETRIC_KEY_ALIAS)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateBiometricKey())
        }
        return cipher
    }

    private fun getOrCreateBiometricKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        keyStore.getKey(BIOMETRIC_KEY_ALIAS, null)?.let { return it as SecretKey }

        val builder = KeyGenParameterSpec.Builder(
            BIOMETRIC_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            // 0 seconds: every single use needs its own biometric match.
            builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        } else {
            @Suppress("DEPRECATION")
            builder.setUserAuthenticationValidityDurationSeconds(-1)
        }
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        keyGenerator.init(builder.build())
        return keyGenerator.generateKey()
    }

    @Synchronized
    private fun getOrCreateWrappedPassphrase(context: Context): ByteArray {
        val prefs = context.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)
        val hardwareKey = getOrCreateHardwareKey()
        
        val hexCipher = prefs.getString(KEY_CIPHERTEXT, null)
        val hexIv = prefs.getString(KEY_IV, null)

        if (hexCipher != null && hexIv != null) {
            // VUL-07 FIX: Handle AndroidKeyStore eviction or hardware key recreation.
            // On device backup/restore or screen lock reset, Keystore keys are invalidated
            // while SharedPreferences persist. Attempting to decrypt with a regenerated key
            // throws AEADBadTagException / GeneralSecurityException, causing a permanent crash loop.
            val decrypted = runCatching {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                val spec = GCMParameterSpec(GCM_TAG_LENGTH_BITS, hexToBytes(hexIv))
                cipher.init(Cipher.DECRYPT_MODE, hardwareKey, spec)
                cipher.doFinal(hexToBytes(hexCipher))
            }.getOrNull()

            if (decrypted != null) {
                return decrypted
            }
            // Decryption failed: Keystore key was evicted or invalidated.
            // Purge corrupted ciphertext/IV and unreadable orphaned database files to prevent unrecoverable SQLiteDatabaseCorruptException crash loops
            prefs.edit().remove(KEY_CIPHERTEXT).remove(KEY_IV).apply()
            try {
                context.getDatabasePath("zero_tax_vault.db")?.delete()
                context.getDatabasePath("zero_tax_vault.db-shm")?.delete()
                context.getDatabasePath("zero_tax_vault.db-wal")?.delete()
            } catch (_: Exception) {}
        }

        val rawPassphrase = ByteArray(PASSPHRASE_BYTE_COUNT).also {
            SecureRandom().nextBytes(it)
        }

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, hardwareKey)
        val encryptedPassphrase = cipher.doFinal(rawPassphrase)
        val iv = cipher.iv

        prefs.edit()
            .putString(KEY_CIPHERTEXT, bytesToHex(encryptedPassphrase))
            .putString(KEY_IV, bytesToHex(iv))
            .apply()

        return rawPassphrase
    }

    private fun getOrCreateHardwareKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        
        keyStore.getKey(MASTER_KEY_ALIAS, null)?.let {
            return it as SecretKey
        }

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            KEYSTORE_PROVIDER
        )

        val specBuilder = KeyGenParameterSpec.Builder(
            MASTER_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)

        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
            specBuilder.setUnlockedDeviceRequired(true)
        }

        // Prefer StrongBox Keymaster; fallback gracefully to standard hardware TEE
        return runCatching {
            keyGenerator.init(specBuilder.setIsStrongBoxBacked(true).build())
            keyGenerator.generateKey()
        }.getOrElse {
            keyGenerator.init(specBuilder.setIsStrongBoxBacked(false).build())
            keyGenerator.generateKey()
        }
    }

    private fun bytesToHex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }

    private fun hexToBytes(hex: String): ByteArray =
        hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    // TODO(Phase-2): Add BiometricPrompt CryptoObject binding for optional user-authenticated vault unlock.
    // TODO(Phase-2): Add memory zeroing/scrubbing hook for rawPassphrase byte arrays immediately following DB open.
}
