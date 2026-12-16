package `in`.zerotax.app.security

import android.content.Context
import com.google.android.play.core.integrity.IntegrityManagerFactory
import com.google.android.play.core.integrity.IntegrityTokenRequest
import `in`.zerotax.core.security.network.IntegrityTokenProvider
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Gets a classic Play Integrity token over the nonce the API hands out at sign-in.
 * [cloudProjectNumber] is only needed when the app is not distributed through Google Play.
 */
class PlayIntegrityTokenProvider(
    context: Context,
    private val cloudProjectNumber: Long? = null,
) : IntegrityTokenProvider {

    private val manager = IntegrityManagerFactory.create(context.applicationContext)

    override suspend fun requestToken(nonce: String): String = suspendCancellableCoroutine { cont ->
        val request = IntegrityTokenRequest.builder()
            .setNonce(nonce)
            .apply { cloudProjectNumber?.let { setCloudProjectNumber(it) } }
            .build()
        manager.requestIntegrityToken(request)
            .addOnSuccessListener { response -> cont.resume(response.token()) }
            .addOnFailureListener { error -> cont.resumeWithException(error) }
    }
}
