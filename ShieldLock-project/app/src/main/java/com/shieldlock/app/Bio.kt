package com.shieldlock.app

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

object Bio {
    fun available(c: Context, strong: Boolean = false): Boolean {
        val auth = if (strong) Authenticators.BIOMETRIC_STRONG else Authenticators.BIOMETRIC_WEAK
        return BiometricManager.from(c).canAuthenticate(auth) == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun prompt(
        a: FragmentActivity,
        title: String,
        subtitle: String?,
        negative: String,
        strong: Boolean,
        crypto: BiometricPrompt.CryptoObject?,
        onSuccess: (BiometricPrompt.AuthenticationResult) -> Unit,
        onError: (Int, CharSequence) -> Unit = { _, _ -> }
    ) {
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onSuccess(result)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                onError(errorCode, errString)
            }
        }
        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setNegativeButtonText(negative)
            .setAllowedAuthenticators(
                if (strong) Authenticators.BIOMETRIC_STRONG else Authenticators.BIOMETRIC_WEAK
            )
        if (subtitle != null) builder.setSubtitle(subtitle)
        val info = builder.build()
        val prompt = BiometricPrompt(a, ContextCompat.getMainExecutor(a), callback)
        if (crypto != null) prompt.authenticate(info, crypto) else prompt.authenticate(info)
    }
}
