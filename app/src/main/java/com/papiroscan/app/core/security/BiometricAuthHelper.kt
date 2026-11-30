package com.papiroscan.app.core.security

import android.content.Context
import android.content.ContextWrapper
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

enum class BiometricAvailability {
    READY,
    NO_HARDWARE,
    NOT_ENROLLED,
    UNAVAILABLE
}

object BiometricAuthHelper {

    private const val STRONG_OR_WEAK =
        Authenticators.BIOMETRIC_STRONG or Authenticators.BIOMETRIC_WEAK
    private const val BIOMETRIC_OR_DEVICE =
        Authenticators.BIOMETRIC_STRONG or Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL

    fun findFragmentActivity(context: Context): FragmentActivity? {
        var current: Context? = context
        while (current is ContextWrapper) {
            if (current is FragmentActivity) return current
            current = current.baseContext
        }
        return current as? FragmentActivity
    }

    fun checkAvailability(context: Context, includeDeviceCredential: Boolean = true): BiometricAvailability {
        val manager = BiometricManager.from(context)
        val authenticators = if (includeDeviceCredential) BIOMETRIC_OR_DEVICE else STRONG_OR_WEAK
        return when (manager.canAuthenticate(authenticators)) {
            BiometricManager.BIOMETRIC_SUCCESS -> BiometricAvailability.READY
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE,
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> BiometricAvailability.NO_HARDWARE
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricAvailability.NOT_ENROLLED
            else -> BiometricAvailability.UNAVAILABLE
        }
    }

    fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        preferInAppPinButton: Boolean = false,
        negativeButtonText: String = "Usar PIN",
        onSuccess: () -> Unit,
        onFallbackToPin: () -> Unit,
        onCancelOrError: (String?) -> Unit
    ) {
        val manager = BiometricManager.from(activity)
        val canBiometricOnly = manager.canAuthenticate(STRONG_OR_WEAK) == BiometricManager.BIOMETRIC_SUCCESS
        val canWithCredential = manager.canAuthenticate(BIOMETRIC_OR_DEVICE) == BiometricManager.BIOMETRIC_SUCCESS

        if (preferInAppPinButton && !canBiometricOnly) {
            if (canWithCredential) {
                launchPrompt(
                    activity = activity,
                    title = title,
                    subtitle = subtitle,
                    useDeviceCredential = true,
                    negativeButtonText = negativeButtonText,
                    onSuccess = onSuccess,
                    onFallbackToPin = onFallbackToPin,
                    onCancelOrError = onCancelOrError
                )
            } else {
                onFallbackToPin()
            }
            return
        }

        if (!canWithCredential && !canBiometricOnly) {
            onFallbackToPin()
            return
        }

        launchPrompt(
            activity = activity,
            title = title,
            subtitle = subtitle,
            useDeviceCredential = !preferInAppPinButton || !canBiometricOnly,
            negativeButtonText = negativeButtonText,
            onSuccess = onSuccess,
            onFallbackToPin = onFallbackToPin,
            onCancelOrError = onCancelOrError
        )
    }

    private fun launchPrompt(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        useDeviceCredential: Boolean,
        negativeButtonText: String,
        onSuccess: () -> Unit,
        onFallbackToPin: () -> Unit,
        onCancelOrError: (String?) -> Unit
    ) {
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    when (errorCode) {
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON -> onFallbackToPin()
                        BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_CANCELED -> onCancelOrError(null)
                        else -> onCancelOrError(errString.toString())
                    }
                }
            }
        )

        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)

        if (useDeviceCredential) {
            builder.setAllowedAuthenticators(BIOMETRIC_OR_DEVICE)
        } else {
            builder.setAllowedAuthenticators(STRONG_OR_WEAK)
            builder.setNegativeButtonText(negativeButtonText)
        }

        prompt.authenticate(builder.build())
    }
}
