package eu.kanade.translation.api

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts API credentials and Discord session tokens at rest using Android Keystore AES-256-GCM
 * (`enc:v1:...`). Uses an in-process AES-256 test key exclusively when running on a non-Android
 * JVM unit test host where `AndroidKeyStore` does not exist.
 */
object ApiSecretCipher {

    private const val KEY_ALIAS = "nox_api_credentials_aes_v1"
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val PREFIX = "enc:v1:"
    private const val GCM_TAG_BITS = 128

    private val jvmTestFallbackKey: SecretKey? by lazy {
        if (!isJvmTestHost()) {
            null
        } else {
            runCatching {
                KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
            }.getOrNull()
        }
    }

    private fun isJvmTestHost(): Boolean {
        val vmName = System.getProperty("java.vm.name").orEmpty()
        val runtime = System.getProperty("java.runtime.name").orEmpty()
        return !vmName.contains("Dalvik", ignoreCase = true) &&
            !runtime.contains("Android", ignoreCase = true)
    }

    fun isEncrypted(value: String): Boolean = value.startsWith(PREFIX)

    fun encrypt(plain: String): String {
        val clean = plain.trim()
        if (clean.isEmpty() || isEncrypted(clean)) return clean
        val key = getOrCreateKey() ?: return clean
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val encrypted = cipher.doFinal(clean.toByteArray(Charsets.UTF_8))
            val ivB64 = Base64.getUrlEncoder().withoutPadding().encodeToString(iv)
            val ctB64 = Base64.getUrlEncoder().withoutPadding().encodeToString(encrypted)
            "$PREFIX$ivB64:$ctB64"
        }.getOrDefault(clean)
    }

    fun decrypt(stored: String): String {
        val clean = stored.trim()
        if (!isEncrypted(clean)) return clean
        val payload = clean.removePrefix(PREFIX)
        val sep = payload.indexOf(':')
        if (sep <= 0) return ""
        val key = getOrCreateKey() ?: return ""
        return runCatching {
            val iv = Base64.getUrlDecoder().decode(payload.substring(0, sep))
            val ct = Base64.getUrlDecoder().decode(payload.substring(sep + 1))
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ct), Charsets.UTF_8)
        }.getOrDefault("")
    }

    private fun getOrCreateKey(): SecretKey? = runCatching {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey) ?: run {
            val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            kg.init(spec)
            kg.generateKey()
        }
    }.getOrNull() ?: jvmTestFallbackKey
}
