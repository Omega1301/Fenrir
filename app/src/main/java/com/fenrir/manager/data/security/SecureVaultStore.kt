package com.fenrir.manager.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

/**
 * Hardware/Android Keystore backed store for sensitive admin credentials
 * (passcode PBKDF2 hash + optional remote API bearer token).
 * Never stores plaintext passcodes or hardcoded secrets.
 */
class SecureVaultStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isAdminPasscodeSet(): Boolean = prefs.contains(KEY_PIN_HASH) && prefs.contains(KEY_PIN_SALT)

    fun setAdminPasscode(passcode: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = hashPasscode(passcode, salt, ITERATIONS)
        prefs.edit()
            .putString(KEY_PIN_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(KEY_PIN_HASH, Base64.encodeToString(hash, Base64.NO_WRAP))
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .putLong(KEY_LOCKOUT_UNTIL_MS, 0L)
            .apply()
    }

    fun getLockoutRemainingSeconds(nowMs: Long = System.currentTimeMillis()): Int {
        val until = prefs.getLong(KEY_LOCKOUT_UNTIL_MS, 0L)
        if (until <= nowMs) return 0
        return ((until - nowMs + 999L) / 1000L).toInt()
    }

    fun getFailedAttempts(): Int = prefs.getInt(KEY_FAILED_ATTEMPTS, 0)

    fun verifyAdminPasscode(passcode: String, nowMs: Long = System.currentTimeMillis()): VerifyResult {
        val remaining = getLockoutRemainingSeconds(nowMs)
        if (remaining > 0) return VerifyResult.LockedOut(remaining)

        val saltB64 = prefs.getString(KEY_PIN_SALT, null) ?: return VerifyResult.NotConfigured
        val hashB64 = prefs.getString(KEY_PIN_HASH, null) ?: return VerifyResult.NotConfigured
        val salt = Base64.decode(saltB64, Base64.NO_WRAP)
        val expectedHash = Base64.decode(hashB64, Base64.NO_WRAP)
        val actualHash = hashPasscode(passcode, salt, ITERATIONS)

        return if (MessageDigest.isEqual(actualHash, expectedHash)) {
            prefs.edit()
                .putInt(KEY_FAILED_ATTEMPTS, 0)
                .putLong(KEY_LOCKOUT_UNTIL_MS, 0L)
                .apply()
            VerifyResult.Success
        } else {
            val attempts = prefs.getInt(KEY_FAILED_ATTEMPTS, 0) + 1
            if (attempts >= MAX_ATTEMPTS) {
                prefs.edit()
                    .putInt(KEY_FAILED_ATTEMPTS, 0)
                    .putLong(KEY_LOCKOUT_UNTIL_MS, nowMs + LOCKOUT_DURATION_MS)
                    .apply()
                VerifyResult.LockedOut((LOCKOUT_DURATION_MS / 1000L).toInt())
            } else {
                prefs.edit().putInt(KEY_FAILED_ATTEMPTS, attempts).apply()
                VerifyResult.Invalid(MAX_ATTEMPTS - attempts)
            }
        }
    }

    fun saveApiToken(token: String) {
        if (token.isBlank()) {
            prefs.edit().remove(KEY_API_TOKEN_ENC).apply()
            return
        }
        val encrypted = encryptWithKeystore(token.trim())
        prefs.edit().putString(KEY_API_TOKEN_ENC, encrypted).apply()
    }

    fun getApiToken(): String {
        val enc = prefs.getString(KEY_API_TOKEN_ENC, null) ?: return ""
        return runCatching { decryptWithKeystore(enc) }.getOrDefault("")
    }

    fun hasApiToken(): Boolean = !prefs.getString(KEY_API_TOKEN_ENC, null).isNullOrBlank()

    fun setRememberAdminSession(remember: Boolean) {
        prefs.edit().putBoolean(KEY_REMEMBER_SESSION, remember).apply()
        if (!remember) clearAdminSession()
    }

    fun isRememberAdminSession(): Boolean = prefs.getBoolean(KEY_REMEMBER_SESSION, true)

    fun saveAdminSessionActive() {
        if (!isRememberAdminSession()) return
        val payload = "ACTIVE|${System.currentTimeMillis()}"
        runCatching { encryptWithKeystore(payload) }.getOrNull()?.let { enc ->
            prefs.edit().putString(KEY_SESSION_ENC, enc).apply()
        }
    }

    fun isAdminSessionRestorable(): Boolean {
        if (!isRememberAdminSession() || !isAdminPasscodeSet()) return false
        val enc = prefs.getString(KEY_SESSION_ENC, null) ?: return false
        val plain = runCatching { decryptWithKeystore(enc) }.getOrNull() ?: return false
        return plain.startsWith("ACTIVE|")
    }

    fun clearAdminSession() {
        prefs.edit().remove(KEY_SESSION_ENC).apply()
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    private fun encryptWithKeystore(plaintext: String): String {
        val cipher = Cipher.getInstance(AES_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val ctB64 = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
        return "$ivB64:$ctB64"
    }

    private fun decryptWithKeystore(payload: String): String {
        val parts = payload.split(":")
        if (parts.size != 2) return ""
        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
        val ciphertext = Base64.decode(parts[1], Base64.NO_WRAP)
        val cipher = Cipher.getInstance(AES_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }

    sealed class VerifyResult {
        data object Success : VerifyResult()
        data object NotConfigured : VerifyResult()
        data class Invalid(val remainingAttempts: Int) : VerifyResult()
        data class LockedOut(val secondsRemaining: Int) : VerifyResult()
    }

    companion object {
        private const val PREFS_NAME = "fenrir_secure_vault"
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "fenrir_admin_token_key"
        private const val AES_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_PIN_SALT = "admin_pin_salt"
        private const val KEY_PIN_HASH = "admin_pin_hash"
        private const val KEY_FAILED_ATTEMPTS = "admin_failed_attempts"
        private const val KEY_LOCKOUT_UNTIL_MS = "admin_lockout_until"
        private const val KEY_API_TOKEN_ENC = "api_token_enc"
        private const val KEY_SESSION_ENC = "admin_session_enc"
        private const val KEY_REMEMBER_SESSION = "admin_remember_session"
        private const val ITERATIONS = 100_000
        private const val MAX_ATTEMPTS = 5
        private const val LOCKOUT_DURATION_MS = 30_000L

        fun hashPasscode(passcode: String, salt: ByteArray, iterations: Int = ITERATIONS): ByteArray {
            val spec = PBEKeySpec(passcode.toCharArray(), salt, iterations, 256)
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        }
    }
}
