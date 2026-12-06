package com.example.security

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class KeystoreVault(private val context: Context) {
  private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  fun getDeviceFingerprint(): String {
    val androidId =
      try {
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
      } catch (_: Exception) {
        null
      } ?: "local-device"
    val model = "${Build.MANUFACTURER}_${Build.MODEL}"
    return PasswordHasher.sha256Hex("$androidId:$model").take(24)
  }

  fun getDeviceModelLabel(): String = "${Build.MANUFACTURER} ${Build.MODEL}".trim()

  fun saveActiveSessionId(sessionId: String) {
    val encrypted = encrypt(sessionId)
    prefs.edit().putString(KEY_ACTIVE_SESSION, encrypted).apply()
  }

  fun readActiveSessionId(): String? {
    val stored = prefs.getString(KEY_ACTIVE_SESSION, null) ?: return null
    return decrypt(stored)
  }

  fun clearActiveSessionId() {
    prefs.edit().remove(KEY_ACTIVE_SESSION).apply()
  }

  private fun getOrCreateKey(): SecretKey? {
    return try {
      val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
      (keyStore.getKey(KEY_ALIAS, null) as? SecretKey) ?: run {
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec =
          KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
          )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        keyGenerator.generateKey()
      }
    } catch (_: Exception) {
      null
    }
  }

  private fun encrypt(plainText: String): String {
    val key = getOrCreateKey() ?: return "RAW:${Base64.encodeToString(plainText.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)}"
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, key)
    val iv = cipher.iv
    val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
    val combined = ByteArray(1 + iv.size + cipherBytes.size)
    combined[0] = iv.size.toByte()
    System.arraycopy(iv, 0, combined, 1, iv.size)
    System.arraycopy(cipherBytes, 0, combined, 1 + iv.size, cipherBytes.size)
    return "GCM:${Base64.encodeToString(combined, Base64.NO_WRAP)}"
  }

  private fun decrypt(payload: String): String? {
    return try {
      if (payload.startsWith("RAW:")) {
        String(Base64.decode(payload.removePrefix("RAW:"), Base64.NO_WRAP), Charsets.UTF_8)
      } else if (payload.startsWith("GCM:")) {
        val key = getOrCreateKey() ?: return null
        val combined = Base64.decode(payload.removePrefix("GCM:"), Base64.NO_WRAP)
        val ivLen = combined[0].toInt() and 0xFF
        val iv = combined.copyOfRange(1, 1 + ivLen)
        val cipherBytes = combined.copyOfRange(1 + ivLen, combined.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
      } else {
        null
      }
    } catch (_: Exception) {
      null
    }
  }

  companion object {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "water_system_session_key_v1"
    private const val PREFS_NAME = "water_system_secure_vault"
    private const val KEY_ACTIVE_SESSION = "active_session_enc"
  }
}
