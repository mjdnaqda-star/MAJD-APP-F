package com.example.security

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

data class PasswordHashResult(
  val hashBase64: String,
  val saltBase64: String,
)

object PasswordHasher {
  private const val ITERATIONS = 65536
  private const val KEY_LENGTH_BITS = 256
  private const val ALGORITHM = "PBKDF2WithHmacSHA256"

  fun validateStrength(password: String): String? {
    if (password.length < 8) return "يجب أن تتكون كلمة المرور من 8 أحرف على الأقل."
    if (!password.any { it.isDigit() }) return "يجب أن تحتوي كلمة المرور على رقم واحد على الأقل."
    if (!password.any { it.isLetter() }) return "يجب أن تحتوي كلمة المرور على حرف واحد على الأقل."
    return null
  }

  fun hashPassword(password: String): PasswordHashResult {
    val salt = ByteArray(16)
    SecureRandom().nextBytes(salt)
    val hash = derive(password, salt)
    return PasswordHashResult(
      hashBase64 = Base64.encodeToString(hash, Base64.NO_WRAP),
      saltBase64 = Base64.encodeToString(salt, Base64.NO_WRAP),
    )
  }

  fun verifyPassword(password: String, expectedHashBase64: String, saltBase64: String): Boolean {
    if (expectedHashBase64.isBlank() || saltBase64.isBlank()) return false
    val salt = Base64.decode(saltBase64, Base64.NO_WRAP)
    val expectedHash = Base64.decode(expectedHashBase64, Base64.NO_WRAP)
    val actualHash = derive(password, salt)
    return MessageDigest.isEqual(actualHash, expectedHash)
  }

  fun sha256Hex(raw: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }
  }

  private fun derive(password: String, salt: ByteArray): ByteArray {
    val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, KEY_LENGTH_BITS)
    return try {
      SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).encoded
    } finally {
      spec.clearPassword()
    }
  }
}
