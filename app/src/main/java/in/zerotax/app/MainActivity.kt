package `in`.zerotax.app

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.*
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import `in`.zerotax.app.ui.auth.AuthenticationScreen
import `in`.zerotax.app.ui.ca.CaAuditorPortalScreen
import `in`.zerotax.app.ui.navigation.ZeroTaxFourTapSpineScaffold
import `in`.zerotax.app.ui.onboarding.AutomatedOnboardingScreen
import `in`.zerotax.app.ui.splash.SplashScreen
import `in`.zerotax.app.ui.theme.ZeroTaxTheme
import `in`.zerotax.app.viewmodel.ZeroTaxViewModel
import `in`.zerotax.core.database.SqlCipherHardwareVaultBuilder
import `in`.zerotax.core.model.AuthSessionState
import `in`.zerotax.core.security.ZeroTaxAuthSecurityManager
import `in`.zerotax.core.security.network.ZeroTaxApiSessionManager
import `in`.zerotax.app.security.PlayIntegrityTokenProvider
import `in`.zerotax.feature.portalbridge.ItdTransactionFetcher

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        ZeroTaxAuthSecurityManager.init(applicationContext)
        ZeroTaxApiSessionManager.init(applicationContext)
        if (ZeroTaxApiSessionManager.integrityTokenProvider == null) {
            ZeroTaxApiSessionManager.integrityTokenProvider =
                runCatching { PlayIntegrityTokenProvider(applicationContext) }.getOrNull()
        }

        runCatching {
            ItdTransactionFetcher.databaseInstance =
                SqlCipherHardwareVaultBuilder.build(applicationContext)
        }

        // Strict Enterprise Security Invariant: Hardware-level screen capture and switcher preview prevention in production
        if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) == 0) {
            window.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE
            )
        }

        // VAPT Break #15 Fix: Hardware-level overlay & tapjacking prevention
        window.decorView.filterTouchesWhenObscured = true

        setContent {
            ZeroTaxTheme {
                val viewModel: ZeroTaxViewModel = viewModel()
                val uiState by viewModel.uiState.collectAsState()
                var isSplashFinished by remember { mutableStateOf(false) }
                var showCaPortalInMain by remember { mutableStateOf(false) }

                Surface(modifier = Modifier.fillMaxSize()) {
                    if (showCaPortalInMain) {
                        val caProfile = `in`.zerotax.app.ui.ca.caProfileFromUser(uiState)
                        CaAuditorPortalScreen(
                            caProfile = caProfile,
                            clientReturn = null,
                            onExitCaPortal = { showCaPortalInMain = false }
                        )
                    } else {
                        AnimatedContent(
                            targetState = Triple(
                                isSplashFinished,
                                uiState.authSessionState is AuthSessionState.Authenticated,
                                uiState.hasCompletedOnboarding
                            ),
                            transitionSpec = {
                                fadeIn(animationSpec = tween(400, easing = FastOutSlowInEasing)) togetherWith
                                fadeOut(animationSpec = tween(300, easing = FastOutSlowInEasing))
                            },
                            label = "AppLaunchTransition"
                        ) { (splashFinished, isAuthenticated, hasCompletedOnboarding) ->
                            if (!splashFinished) {
                                SplashScreen(
                                    onInitializationComplete = { isSplashFinished = true }
                                )
                            } else if (!isAuthenticated) {
                                AuthenticationScreen(
                                    onAuthenticationSuccess = { /* state handled in viewModel */ },
                                    onSignInWithEmail = { loginId, password, isSignUp, name, pan ->
                                        viewModel.signInWithLoginId(loginId, password, isSignUp, name, pan)
                                    },
                                    onSignInWithGoogle = { idToken, email, name ->
                                        viewModel.signInWithGoogle(idToken, email, name)
                                    },
                                    onBiometricUnlock = {
                                        launchBiometricHardwareAuth(viewModel)
                                    },
                                    onLaunchCaPortal = {
                                        showCaPortalInMain = true
                                    },
                                    isLoading = uiState.isAuthLoading,
                                    errorMessage = uiState.authErrorMessage
                                )
                            } else if (!hasCompletedOnboarding) {
                                AutomatedOnboardingScreen(
                                    viewModel = viewModel,
                                    onOnboardingFinished = {
                                        // Transition handled via uiState.hasCompletedOnboarding
                                    },
                                    onLaunchCaPortal = {
                                        showCaPortalInMain = true
                                    }
                                )
                            } else {
                                ZeroTaxFourTapSpineScaffold(viewModel = viewModel)
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * VAPT Break #8 Fix: Enforces hardware-backed BiometricPrompt.CryptoObject binding.
     * Prevents Frida hooks or unauthenticated method invocation from bypassing biometric checks.
     */
    private fun launchBiometricHardwareAuth(viewModel: ZeroTaxViewModel) {
        val executor = ContextCompat.getMainExecutor(this)
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("ZeroTax Sovereign Vault Unlock")
            .setSubtitle("Confirm identity via biometric hardware")
            .setNegativeButtonText("Use Password / PIN")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .build()

        // Without a biometric-bound cipher there is nothing that proves a match,
        // so there is no unlock: the user signs in with their password instead.
        val biometricCipher = runCatching {
            SqlCipherHardwareVaultBuilder.createCipherForBiometricAuth()
        }.getOrNull()
        if (biometricCipher == null) {
            viewModel.reportBiometricUnavailable()
            return
        }

        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                super.onAuthenticationSucceeded(result)
                // Only the cipher the prompt hands back has been unlocked by the match.
                viewModel.signInWithBiometrics(result.cryptoObject?.cipher)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                super.onAuthenticationError(errorCode, errString)
                if (errorCode != BiometricPrompt.ERROR_USER_CANCELED && errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON) {
                    viewModel.reportBiometricUnavailable()
                }
            }
        }

        val prompt = BiometricPrompt(this, executor, callback)
        try {
            prompt.authenticate(promptInfo, BiometricPrompt.CryptoObject(biometricCipher))
        } catch (e: Exception) {
            viewModel.reportBiometricUnavailable()
        }
    }
}
