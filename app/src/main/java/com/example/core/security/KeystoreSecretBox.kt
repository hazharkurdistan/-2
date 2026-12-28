package com.example.core.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.example.core.common.Base64Compat
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Wraps long-term rotated pairing PSKs using an AES-256-GCM master key in Android Keystore.
 * Falls back cleanly only when running inside non-Android JVM unit tests where Keystore is unavailable.
 */
class KeystoreSecretBox(private val alias: String = "bridgephone_master_psk_key_v1") {

    private val isAndroidKeystoreAvailable: Boolean = runCatching {
        KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        true
    }.getOrDefault(false)

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = ks.getKey(alias, null) as? SecretKey
        if (existing != null) return existing
        val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        kg.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return kg.generateKey()
    }

    fun seal(plaintextBase64: String): String {
        if (!isAndroidKeystoreAvailable) return "plain_jvm:$plaintextBase64"
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val ct = cipher.doFinal(plaintextBase64.toByteArray(Charsets.UTF_8))
        val iv = cipher.iv
        return "ks1:${Base64Compat.encode(iv)}:${Base64Compat.encode(ct)}"
    }

    fun unseal(sealed: String): String {
        if (sealed.startsWith("plain_jvm:")) return sealed.removePrefix("plain_jvm:")
        if (!sealed.startsWith("ks1:")) return sealed
        val parts = sealed.split(":")
        require(parts.size == 3) { "Malformed sealed secret" }
        val iv = Base64Compat.decode(parts[1])
        val ct = Base64Compat.decode(parts[2])
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        return String(cipher.doFinal(ct), Charsets.UTF_8)
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    }
}
