package com.example.security

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal

enum class BiometricCapability {
  AVAILABLE,
  NOT_ENROLLED,
  UNAVAILABLE,
}

object BiometricHelper {

  fun checkCapability(context: Context): BiometricCapability {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
      return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        BiometricCapability.AVAILABLE
      } else {
        BiometricCapability.UNAVAILABLE
      }
    }
    val manager = context.getSystemService(BiometricManager::class.java) ?: return BiometricCapability.UNAVAILABLE
    return when (manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK)) {
      BiometricManager.BIOMETRIC_SUCCESS -> BiometricCapability.AVAILABLE
      BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricCapability.NOT_ENROLLED
      else -> BiometricCapability.UNAVAILABLE
    }
  }

  fun authenticate(
    context: Context,
    title: String,
    subtitle: String,
    negativeButtonText: String = "إلغاء",
    onSuccess: () -> Unit,
    onError: (String) -> Unit,
  ) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
      onError("المصادقة الحيوية تتطلب Android 9 أو أحدث.")
      return
    }
    val cancellationSignal = CancellationSignal()
    val prompt =
      BiometricPrompt.Builder(context)
        .setTitle(title)
        .setSubtitle(subtitle)
        .setNegativeButton(
          negativeButtonText,
          context.mainExecutor,
        ) { _, _ ->
          onError("تم إلغاء التحقق بالبصمة.")
        }
        .build()

    prompt.authenticate(
      cancellationSignal,
      context.mainExecutor,
      object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
          super.onAuthenticationSucceeded(result)
          onSuccess()
        }

        override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
          super.onAuthenticationError(errorCode, errString)
          onError(errString?.toString() ?: "تعذر التحقق بالبصمة.")
        }

        override fun onAuthenticationFailed() {
          super.onAuthenticationFailed()
          onError("لم تتطابق البصمة، حاول مجددًا.")
        }
      },
    )
  }
}
