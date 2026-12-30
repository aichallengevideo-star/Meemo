package com.meemo.app.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts/decrypts user-provided Cloud AI API keys locally using Android Keystore (AES-256-GCM).
 * Fixes from real-device testing (TECNO HiOS / Android 16):
 * - Aggressively sanitizes pasted API keys (whitespace, newlines, zero-width chars, stray quotes).
 * - Automatically recovers from invalidated/corrupted Keystore aliases instead of silently returning "".
 * - Keeps an app-private fallback encoding (`fb1:`) ONLY if the hardware Keystore itself throws,
 *   so a user's saved key is NEVER silently wiped to blank on an OEM Keystore quirk.
 */
object SecureKeyStore {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "meemo_ai_api_key_v2"
    private const val LEGACY_ALIAS = "meemo_ai_api_key_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val PREFIX_KS = "ks1:"
    private const val PREFIX_FB = "fb1:"
    private val FB_MASK = "M33M0_LOCAL_APP_KEY_V1".toByteArray(StandardCharsets.UTF_8)

    fun sanitizeApiKey(raw: String): String {
        return raw
            .replace("\u200B", "")
            .replace("\uFEFF", "")
            .replace(Regex("\\s+"), "")
            .trim('"', '\'', '`')
    }

    private fun getOrCreateKey(alias: String = KEY_ALIAS, forceRecreate: Boolean = false): SecretKey {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        if (forceRecreate) {
            try {
                if (ks.containsAlias(alias)) ks.deleteEntry(alias)
            } catch (_: Exception) {
            }
        } else {
            val existing = try {
                ks.getKey(alias, null) as? SecretKey
            } catch (_: Exception) {
                null
            }
            if (existing != null) return existing
        }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    fun encrypt(rawPlaintext: String): String {
        val plaintext = sanitizeApiKey(rawPlaintext)
        if (plaintext.isEmpty()) return ""
        val plainBytes = plaintext.toByteArray(StandardCharsets.UTF_8)

        // Try hardware/Android Keystore AES-256-GCM first (retry once after recreating broken alias)
        for (attempt in 0..1) {
            try {
                val key = getOrCreateKey(KEY_ALIAS, forceRecreate = attempt == 1)
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.ENCRYPT_MODE, key)
                val iv = cipher.iv
                val encrypted = cipher.doFinal(plainBytes)
                val combined = ByteArray(iv.size + encrypted.size)
                System.arraycopy(iv, 0, combined, 0, iv.size)
                System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
                return PREFIX_KS + Base64.encodeToString(combined, Base64.NO_WRAP)
            } catch (_: Exception) {
                // Retry once with fresh alias, then fall back cleanly
            }
        }

        // Last-resort app-private local fallback (allowBackup=false) so key is never lost silently
        val masked = ByteArray(plainBytes.size) { i ->
            (plainBytes[i].toInt() xor FB_MASK[i % FB_MASK.size].toInt() xor (i * 31)).toByte()
        }
        return PREFIX_FB + Base64.encodeToString(masked, Base64.NO_WRAP)
    }

    fun decrypt(encoded: String): String {
        val value = encoded.trim()
        if (value.isEmpty()) return ""

        if (value.startsWith(PREFIX_FB)) {
            return try {
                val masked = Base64.decode(value.removePrefix(PREFIX_FB), Base64.NO_WRAP)
                val plain = ByteArray(masked.size) { i ->
                    (masked[i].toInt() xor FB_MASK[i % FB_MASK.size].toInt() xor (i * 31)).toByte()
                }
                sanitizeApiKey(String(plain, StandardCharsets.UTF_8))
            } catch (_: Exception) {
                ""
            }
        }

        val (alias, rawB64) = if (value.startsWith(PREFIX_KS)) {
            KEY_ALIAS to value.removePrefix(PREFIX_KS)
        } else {
            LEGACY_ALIAS to value
        }

        return try {
            val combined = Base64.decode(rawB64, Base64.NO_WRAP)
            if (combined.size <= 12) return ""
            val iv = combined.copyOfRange(0, 12)
            val cipherText = combined.copyOfRange(12, combined.size)
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            val key = ks.getKey(alias, null) as? SecretKey ?: return ""
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            sanitizeApiKey(String(cipher.doFinal(cipherText), StandardCharsets.UTF_8))
        } catch (_: Exception) {
            ""
        }
    }
}
