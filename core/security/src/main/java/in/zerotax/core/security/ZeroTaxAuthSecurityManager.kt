package `in`.zerotax.core.security

import `in`.zerotax.core.model.AuthProvider
import `in`.zerotax.core.model.AuthSessionState
import `in`.zerotax.core.model.UserAuthProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID

/**
 * Production Authentication & Security Session Manager.
 * Operates in full compliance with the Digital Personal Data Protection (DPDP) Act, 2023.
 * Supports Email/Password, Google Sign-In, Device Biometrics, and Encrypted Guest Vault.
 */
object ZeroTaxAuthSecurityManager {

    private val EMAIL_REGEX = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,64}$")

    // In-memory active session cache
    @Volatile
    private var activeUserSession: UserAuthProfile? = null

    // Local secure user repository (local persistent state)
    private val localUserRegistry = java.util.concurrent.ConcurrentHashMap<String, StoredUserRecord>()

    // Encrypted on-device account list. Null until init() and in JVM unit tests,
    // where accounts live in memory only.
    @Volatile
    private var registryStore: EncryptedAuthRegistryStore? = null

    @Volatile
    private var lastEnrolledEmail: String? = null

    @Volatile
    private var firstLoginCompleted: Boolean = false

    fun init(context: android.content.Context) {
        val prefs = context.applicationContext.getSharedPreferences(
            EncryptedAuthRegistryStore.PREFS_FILE, android.content.Context.MODE_PRIVATE
        )
        attachStore(EncryptedAuthRegistryStore(prefs, AesGcmStringSealer { AuthRegistryKeystoreKey.getOrCreate() }))
    }

    /** Loads accounts from [store]. Public for tests; the app calls [init]. */
    @Synchronized
    fun attachStore(store: EncryptedAuthRegistryStore) {
        val snapshot = runCatching { store.load() }.getOrElse { EncryptedAuthRegistryStore.Snapshot() }
        registryStore = store
        localUserRegistry.clear()
        localUserRegistry.putAll(snapshot.users)
        lastEnrolledEmail = snapshot.lastEnrolledEmail
        firstLoginCompleted = snapshot.firstLoginCompleted
    }

    @Synchronized
    private fun saveRegistry() {
        val store = registryStore ?: return
        // If the Keystore can't encrypt, keep the account in memory for this run
        // rather than write PAN or password hashes in plaintext.
        runCatching {
            store.save(
                EncryptedAuthRegistryStore.Snapshot(
                    users = localUserRegistry.toMap(),
                    lastEnrolledEmail = lastEnrolledEmail,
                    firstLoginCompleted = firstLoginCompleted
                )
            )
        }
    }

    private fun persistUser(record: StoredUserRecord) {
        localUserRegistry[record.email] = record
        saveRegistry()
    }

    fun markFirstLoginCompleted(record: StoredUserRecord) {
        firstLoginCompleted = true
        lastEnrolledEmail = record.email
        saveRegistry()
    }

    fun hasCompletedFirstLogin(): Boolean = firstLoginCompleted || localUserRegistry.isNotEmpty()

    data class StoredUserRecord(
        val uid: String,
        val email: String,
        val displayName: String,
        val passwordHash: String,
        val salt: String,
        val authProvider: AuthProvider,
        val isVerified: Boolean,
        val pan: String? = null
    )

    fun getLastEnrolledUser(): StoredUserRecord? {
        val email = lastEnrolledEmail
        if (!email.isNullOrBlank()) {
            localUserRegistry[email]?.let { return it }
        }
        return localUserRegistry.values.firstOrNull()
    }

    fun getActiveSession(): UserAuthProfile? = activeUserSession

    fun isAuthenticated(): Boolean = activeUserSession != null

    fun restoreSession(profile: UserAuthProfile) {
        activeUserSession = profile
    }

    fun linkPanToActiveUser(pan: String) {
        val cleanPan = pan.trim().uppercase()
        val current = activeUserSession ?: return
        // A PAN signs in only one account on this phone.
        if (localUserRegistry.values.any { it.uid != current.uid && it.pan.equals(cleanPan, ignoreCase = true) }) return
        val existing = localUserRegistry[current.email]
        if (existing != null) {
            val updated = existing.copy(pan = cleanPan)
            persistUser(updated)
        }
        activeUserSession = current.copy(primaryPanLinked = cleanPan)
    }

    suspend fun signInWithEmail(emailRaw: String, passwordRaw: String): Result<UserAuthProfile> =
        signInWithLoginId(emailRaw, passwordRaw)

    suspend fun signInWithLoginId(loginIdRaw: String, passwordRaw: String): Result<UserAuthProfile> = withContext(Dispatchers.Default) {
        val loginId = loginIdRaw.trim()
        val isPan = loginId.matches(Regex("^[A-Za-z]{5}[0-9]{4}[A-Za-z]$"))
        val isEmail = EMAIL_REGEX.matches(loginId.lowercase())

        if (!isPan && !isEmail) {
            return@withContext Result.failure(IllegalArgumentException("Please enter a valid Login ID (10-character PAN or Email)."))
        }
        if (passwordRaw.length < 6) {
            return@withContext Result.failure(IllegalArgumentException("Password must be at least 6 characters."))
        }

        // Look up by Email key or by PAN field across records. An unknown PAN or email
        // never creates an account here: that used to let anyone type any PAN with any
        // password and be signed in as that taxpayer.
        val existing = localUserRegistry[loginId.lowercase()]
            ?: localUserRegistry.values.find { it.pan.equals(loginId, ignoreCase = true) }
            ?: return@withContext Result.failure(
                IllegalArgumentException(
                    if (isPan) "No account on this phone uses that PAN. Please sign up first."
                    else "No account found for that email. Please sign up first."
                )
            )
        if (existing.authProvider != AuthProvider.EMAIL_PASSWORD || existing.passwordHash.isBlank()) {
            return@withContext Result.failure(
                IllegalArgumentException("This account signs in with Google. Please use Continue with Google.")
            )
        }

        val computedHash = hashPassword(passwordRaw, existing.salt)
        if (computedHash != existing.passwordHash) {
            return@withContext Result.failure(IllegalArgumentException("Invalid password. Please try again."))
        }

        val profile = UserAuthProfile(
            uid = existing.uid,
            email = existing.email,
            displayName = existing.displayName,
            authProvider = AuthProvider.EMAIL_PASSWORD,
            isEmailVerified = existing.isVerified,
            lastLoginEpochMs = System.currentTimeMillis(),
            primaryPanLinked = existing.pan
        )
        markFirstLoginCompleted(existing)
        activeUserSession = profile
        Result.success(profile)
    }

    suspend fun signUpWithEmail(
        emailRaw: String,
        passwordRaw: String,
        fullNameRaw: String,
        panRaw: String? = null
    ): Result<UserAuthProfile> = withContext(Dispatchers.Default) {
        val email = emailRaw.trim().lowercase()
        val fullName = fullNameRaw.trim()
        val cleanPan = panRaw?.trim()?.uppercase()

        if (!EMAIL_REGEX.matches(email)) {
            return@withContext Result.failure(IllegalArgumentException("Please enter a valid email address."))
        }
        if (fullName.length < 2) {
            return@withContext Result.failure(IllegalArgumentException("Please enter your full name."))
        }
        if (!cleanPan.isNullOrBlank() && !cleanPan.matches(Regex("^[A-Z]{5}[0-9]{4}[A-Z]$"))) {
            return@withContext Result.failure(IllegalArgumentException("Invalid PAN format. Must be 10 characters (5 letters, 4 numbers, 1 letter)."))
        }
        if (passwordRaw.length < 6) {
            return@withContext Result.failure(IllegalArgumentException("Password must be at least 6 characters."))
        }

        // Signing up again must not overwrite someone's account or claim their PAN.
        if (localUserRegistry.containsKey(email)) {
            return@withContext Result.failure(IllegalArgumentException("An account with this email already exists on this phone. Please sign in."))
        }
        if (!cleanPan.isNullOrBlank() && localUserRegistry.values.any { it.pan.equals(cleanPan, ignoreCase = true) }) {
            return@withContext Result.failure(IllegalArgumentException("This PAN is already linked to an account on this phone. Please sign in."))
        }

        val salt = generateRandomSalt()
        val hash = hashPassword(passwordRaw, salt)
        val uid = "usr_${UUID.nameUUIDFromBytes(email.toByteArray())}"

        val userRecord = StoredUserRecord(
            uid = uid,
            email = email,
            displayName = fullName,
            passwordHash = hash,
            salt = salt,
            authProvider = AuthProvider.EMAIL_PASSWORD,
            isVerified = true,
            pan = cleanPan
        )
        persistUser(userRecord)
        markFirstLoginCompleted(userRecord)

        val profile = UserAuthProfile(
            uid = uid,
            email = email,
            displayName = fullName,
            authProvider = AuthProvider.EMAIL_PASSWORD,
            isEmailVerified = true,
            lastLoginEpochMs = System.currentTimeMillis(),
            primaryPanLinked = cleanPan
        )
        activeUserSession = profile
        Result.success(profile)
    }

    suspend fun signInWithGoogle(
        idToken: String,
        email: String,
        displayName: String,
        photoUrl: String? = null
    ): Result<UserAuthProfile> = withContext(Dispatchers.Default) {
        val cleanedEmail = email.trim().lowercase()
        if (!cleanedEmail.contains("@")) {
            return@withContext Result.failure(IllegalArgumentException("Invalid Google Account email."))
        }

        if (idToken.isBlank()) {
            return@withContext Result.failure(SecurityException("Google sign-in returned no ID token."))
        }
        // A Google sign-in must not take over an account made with a password on
        // this device: that would let anyone holding a Google account with the
        // same address skip the password and get the linked PAN.
        val existing = localUserRegistry[cleanedEmail]
        if (existing != null && existing.authProvider != AuthProvider.GOOGLE) {
            return@withContext Result.failure(
                SecurityException("This email already has a ZeroTax password account. Sign in with your password.")
            )
        }

        val uid = "goog_${UUID.nameUUIDFromBytes(cleanedEmail.toByteArray())}"
        val userRecord = StoredUserRecord(
            uid = uid,
            email = cleanedEmail,
            displayName = displayName.ifBlank { cleanedEmail.substringBefore("@") },
            passwordHash = "GOOGLE_OAUTH_TOKEN_STORED",
            salt = "GOOGLE_SALT",
            authProvider = AuthProvider.GOOGLE,
            isVerified = true,
            pan = existing?.pan
        )
        persistUser(userRecord)
        markFirstLoginCompleted(userRecord)

        val profile = UserAuthProfile(
            uid = uid,
            email = cleanedEmail,
            displayName = displayName.ifBlank { cleanedEmail.substringBefore("@") },
            photoUrl = photoUrl,
            authProvider = AuthProvider.GOOGLE,
            isEmailVerified = true,
            lastLoginEpochMs = System.currentTimeMillis(),
            primaryPanLinked = userRecord.pan
        )
        activeUserSession = profile
        Result.success(profile)
    }

    suspend fun signInAsGuestOffline(): UserAuthProfile = withContext(Dispatchers.Default) {
        val guestUid = "guest_${UUID.randomUUID().toString().take(8)}"
        val guestProfile = UserAuthProfile(
            uid = guestUid,
            email = "offline.guest@zerotax.local",
            displayName = "Local Vault User",
            photoUrl = null,
            authProvider = AuthProvider.GUEST_LOCAL,
            isEmailVerified = false,
            lastLoginEpochMs = System.currentTimeMillis()
        )
        activeUserSession = guestProfile
        guestProfile
    }

    fun verifyBiometricCipher(cipher: javax.crypto.Cipher?): Boolean {
        if (cipher == null) return false
        return runCatching {
            val probe = ByteArray(16)
            java.security.SecureRandom().nextBytes(probe)
            val ct = cipher.doFinal(probe)
            ct != null && ct.isNotEmpty()
        }.getOrDefault(false)
    }

    /**
     * Unlocks the last enrolled account on this device. Requires the cipher that
     * BiometricPrompt returns for a key that only works after a strong biometric
     * match; without it there is no proof that a biometric check happened.
     */
    suspend fun signInWithBiometrics(cipher: javax.crypto.Cipher?): Result<UserAuthProfile> = withContext(Dispatchers.Default) {
        if (!verifyBiometricCipher(cipher)) {
            return@withContext Result.failure(
                SecurityException("Biometric unlock was not confirmed by the device. Sign in with your password.")
            )
        }
        val enrolled = getLastEnrolledUser()
            ?: return@withContext Result.failure(
                IllegalStateException("No account is set up for biometric unlock on this device. Sign in first.")
            )
        val bioProfile = UserAuthProfile(
            uid = enrolled.uid,
            email = enrolled.email,
            displayName = enrolled.displayName,
            photoUrl = null,
            authProvider = AuthProvider.BIOMETRIC_VAULT,
            isEmailVerified = enrolled.isVerified,
            lastLoginEpochMs = System.currentTimeMillis(),
            primaryPanLinked = enrolled.pan
        )
        activeUserSession = bioProfile
        Result.success(bioProfile)
    }

    fun signOut() {
        activeUserSession = null
    }

    private fun generateRandomSalt(): String {
        val random = SecureRandom()
        val bytes = ByteArray(16)
        random.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun hashPassword(password: String, salt: String): String {
        return try {
            val spec = javax.crypto.spec.PBEKeySpec(password.toCharArray(), salt.toByteArray(StandardCharsets.UTF_8), 100_000, 256)
            val skf = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            val hash = skf.generateSecret(spec).encoded
            hash.joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            val digest = MessageDigest.getInstance("SHA-256")
            val input = (salt + password).toByteArray(StandardCharsets.UTF_8)
            val hash = digest.digest(input)
            hash.joinToString("") { "%02x".format(it) }
        }
    }
}

