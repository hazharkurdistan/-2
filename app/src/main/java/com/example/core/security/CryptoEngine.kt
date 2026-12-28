package com.example.core.security

import com.example.core.common.LogSanitizer
import com.example.core.common.Base64Compat
import java.nio.ByteBuffer
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Vetted cryptographic primitives ONLY (JCA/JCE standard implementations):
 * - Ephemeral P-256 ECDH (secp256r1)
 * - HKDF-SHA256 (RFC 5869) with explicit direction/context labels
 * - HMAC-SHA256 mutual authentication proofs with constant-time comparison
 * - AES-256-GCM authenticated encryption with per-direction strict monotonic counters
 */
object CryptoEngine {
    private const val EC_CURVE = "secp256r1"
    private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val GCM_IV_BYTES = 12
    private const val HMAC_ALG = "HmacSHA256"

    private val secureRandom = SecureRandom()

    fun randomBytes(length: Int): ByteArray = ByteArray(length).also { secureRandom.nextBytes(it) }

    fun generateEphemeralKeyPair(): KeyPair {
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec(EC_CURVE), secureRandom)
        return kpg.generateKeyPair()
    }

    fun encodePublicKey(publicKey: PublicKey): String =
        Base64Compat.encode(publicKey.encoded)

    fun decodePublicKey(base64: String): PublicKey {
        val bytes = Base64Compat.decode(base64)
        return KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(bytes))
    }

    fun computeEcdhSharedSecret(privateKey: PrivateKey, peerPublicKey: PublicKey): ByteArray {
        val ka = KeyAgreement.getInstance("ECDH")
        ka.init(privateKey)
        ka.doPhase(peerPublicKey, true)
        return ka.generateSecret()
    }

    /**
     * RFC 5869 HKDF-SHA256 Extract + Expand.
     */
    fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, lengthBytes: Int = 32): ByteArray {
        val effectiveSalt = if (salt.isEmpty()) ByteArray(32) else salt
        val prk = hmacSha256(effectiveSalt, ikm)
        val okm = ByteArray(lengthBytes)
        var t = ByteArray(0)
        var offset = 0
        var counter = 1
        while (offset < lengthBytes) {
            val input = ByteArray(t.size + info.size + 1)
            System.arraycopy(t, 0, input, 0, t.size)
            System.arraycopy(info, 0, input, t.size, info.size)
            input[input.lastIndex] = counter.toByte()
            t = hmacSha256(prk, input)
            val copyLen = minOf(t.size, lengthBytes - offset)
            System.arraycopy(t, 0, okm, offset, copyLen)
            offset += copyLen
            counter++
        }
        return okm
    }

    fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance(HMAC_ALG)
        mac.init(SecretKeySpec(key, HMAC_ALG))
        return mac.doFinal(data)
    }

    fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean = MessageDigest.isEqual(a, b)

    fun sha256(data: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(data)

    /**
     * Human-readable 12-hex-character authentication fingerprint (e.g. "A7F3 · 91C2 · 4E08").
     */
    fun computeFingerprint(vararg parts: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        for (p in parts) {
            md.update(ByteBuffer.allocate(4).putInt(p.size).array())
            md.update(p)
        }
        val hex = LogSanitizer.toHex(md.digest()).take(12)
        return "${hex.substring(0, 4)} · ${hex.substring(4, 8)} · ${hex.substring(8, 12)}"
    }

    /**
     * Derives deterministic 12-byte GCM IV from 4-byte direction prefix + 8-byte strict counter.
     */
    fun deriveCounterIv(directionTag: Int, counter: Long): ByteArray =
        ByteBuffer.allocate(GCM_IV_BYTES)
            .putInt(directionTag)
            .putLong(counter)
            .array()

    fun aesGcmEncrypt(
        key: ByteArray,
        iv: ByteArray,
        plaintext: ByteArray,
        aad: ByteArray = ByteArray(0)
    ): ByteArray {
        require(key.size == 32) { "AES-256 key must be 32 bytes" }
        require(iv.size == GCM_IV_BYTES) { "GCM IV must be 12 bytes" }
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        if (aad.isNotEmpty()) cipher.updateAAD(aad)
        return cipher.doFinal(plaintext)
    }

    fun aesGcmDecrypt(
        key: ByteArray,
        iv: ByteArray,
        ciphertextWithTag: ByteArray,
        aad: ByteArray = ByteArray(0)
    ): ByteArray {
        require(key.size == 32) { "AES-256 key must be 32 bytes" }
        require(iv.size == GCM_IV_BYTES) { "GCM IV must be 12 bytes" }
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
        if (aad.isNotEmpty()) cipher.updateAAD(aad)
        return cipher.doFinal(ciphertextWithTag)
    }
}

/**
 * Stateful authenticated encrypted session using distinct directional keys
 * and strict monotonic counters (anti-replay + anti-reorder on reliable streams).
 */
class EncryptedSession(
    val sessionId: String,
    val peerDeviceId: String,
    val isHost: Boolean,
    private val sendKey: ByteArray,
    private val recvKey: ByteArray,
    private val sendDirectionTag: Int,
    private val recvDirectionTag: Int,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val ttlMillis: Long = 24L * 60L * 60L * 1000L
) {
    private var sendCounter: Long = 0L
    private var highestRecvCounter: Long = -1L

    fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean =
        nowMs - createdAtMillis > ttlMillis

    /**
     * Wire format: [counter:8 bytes BE][ciphertext+16-byte GCM tag]
     * AAD binds the counter and direction tag so tampering or direction reflection fails.
     */
    @Synchronized
    fun encrypt(plaintext: ByteArray, nowMs: Long = System.currentTimeMillis()): ByteArray {
        if (isExpired(nowMs)) throw SecurityException("Session expired; re-authentication required")
        val ctr = sendCounter++
        val iv = CryptoEngine.deriveCounterIv(sendDirectionTag, ctr)
        val aad = ByteBuffer.allocate(12).putInt(sendDirectionTag).putLong(ctr).array()
        val ct = CryptoEngine.aesGcmEncrypt(sendKey, iv, plaintext, aad)
        return ByteBuffer.allocate(8 + ct.size).putLong(ctr).put(ct).array()
    }

    @Synchronized
    fun decrypt(packet: ByteArray, nowMs: Long = System.currentTimeMillis()): ByteArray {
        if (isExpired(nowMs)) throw SecurityException("Session expired; re-authentication required")
        if (packet.size < 8 + 16) throw SecurityException("Encrypted packet too short")
        val ctr = ByteBuffer.wrap(packet, 0, 8).long
        if (ctr <= highestRecvCounter) {
            throw ReplayAttackException("Replayed or out-of-order counter: $ctr <= $highestRecvCounter")
        }
        val iv = CryptoEngine.deriveCounterIv(recvDirectionTag, ctr)
        val aad = ByteBuffer.allocate(12).putInt(recvDirectionTag).putLong(ctr).array()
        val ct = packet.copyOfRange(8, packet.size)
        val pt = CryptoEngine.aesGcmDecrypt(recvKey, iv, ct, aad)
        highestRecvCounter = ctr
        return pt
    }

    @Synchronized
    fun wipeKeys() {
        sendKey.fill(0)
        recvKey.fill(0)
    }

    companion object {
        private const val DIR_TAG_C2H = 0x43324801 // "C2H\1"
        private const val DIR_TAG_H2C = 0x48324301 // "H2C\1"
        private val INFO_C2H = "BridgePhone-v1-C2H".toByteArray(Charsets.UTF_8)
        private val INFO_H2C = "BridgePhone-v1-H2C".toByteArray(Charsets.UTF_8)
        private val INFO_AUTH_C2H = "BridgePhone-v1-Auth-C2H".toByteArray(Charsets.UTF_8)
        private val INFO_AUTH_H2C = "BridgePhone-v1-Auth-H2C".toByteArray(Charsets.UTF_8)

        data class HandshakeKeys(
            val c2hKey: ByteArray,
            val h2cKey: ByteArray,
            val authC2hKey: ByteArray,
            val authH2cKey: ByteArray,
            val transcriptFingerprint: String
        )

        fun deriveHandshakeKeys(
            ecdhSharedSecret: ByteArray,
            enrollmentOrPsk: ByteArray,
            clientNonce: ByteArray,
            hostNonce: ByteArray,
            clientPubBytes: ByteArray,
            hostPubBytes: ByteArray
        ): HandshakeKeys {
            val salt = CryptoEngine.sha256(enrollmentOrPsk + clientNonce + hostNonce)
            val c2h = CryptoEngine.hkdfSha256(ecdhSharedSecret, salt, INFO_C2H, 32)
            val h2c = CryptoEngine.hkdfSha256(ecdhSharedSecret, salt, INFO_H2C, 32)
            val authC2h = CryptoEngine.hkdfSha256(ecdhSharedSecret, salt, INFO_AUTH_C2H, 32)
            val authH2c = CryptoEngine.hkdfSha256(ecdhSharedSecret, salt, INFO_AUTH_H2C, 32)
            val fp = CryptoEngine.computeFingerprint(clientPubBytes, hostPubBytes, clientNonce, hostNonce)
            return HandshakeKeys(c2h, h2c, authC2h, authH2c, fp)
        }

        fun createForRole(
            sessionId: String,
            peerDeviceId: String,
            isHost: Boolean,
            keys: HandshakeKeys,
            nowMs: Long = System.currentTimeMillis()
        ): EncryptedSession = if (isHost) {
            EncryptedSession(
                sessionId = sessionId,
                peerDeviceId = peerDeviceId,
                isHost = true,
                sendKey = keys.h2cKey.copyOf(),
                recvKey = keys.c2hKey.copyOf(),
                sendDirectionTag = DIR_TAG_H2C,
                recvDirectionTag = DIR_TAG_C2H,
                createdAtMillis = nowMs
            )
        } else {
            EncryptedSession(
                sessionId = sessionId,
                peerDeviceId = peerDeviceId,
                isHost = false,
                sendKey = keys.c2hKey.copyOf(),
                recvKey = keys.h2cKey.copyOf(),
                sendDirectionTag = DIR_TAG_C2H,
                recvDirectionTag = DIR_TAG_H2C,
                createdAtMillis = nowMs
            )
        }

        /**
         * Rotates enrollment secret into a fresh long-term per-device PSK so a copied QR is useless.
         */
        fun rotateToLongTermPsk(ecdhSharedSecret: ByteArray, oneTimeSecret: ByteArray, deviceId: String): ByteArray {
            val info = "BridgePhone-v1-RotatedPSK-$deviceId".toByteArray(Charsets.UTF_8)
            return CryptoEngine.hkdfSha256(ecdhSharedSecret, oneTimeSecret, info, 32)
        }
    }
}

class ReplayAttackException(message: String) : SecurityException(message)
