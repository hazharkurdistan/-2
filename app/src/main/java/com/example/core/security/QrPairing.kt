package com.example.core.security

import com.example.core.common.Base64Compat
import com.example.core.common.SimpleJson
import com.example.core.protocol.BridgeUuids
import java.util.UUID

/**
 * One-time QR pairing payload carrying a high-entropy 256-bit secret,
 * 2-minute enrollment window, canonical service UUID, and host device identity.
 * Never carries any long-term private key.
 */
data class QrPairingPayload(
    val version: Int = BridgeUuids.PROTOCOL_VERSION_CURRENT,
    val sessionId: String,
    val hostDeviceId: String,
    val hostDisplayName: String,
    val serviceUuid: String = BridgeUuids.SERVICE_UUID_STRING,
    val oneTimeSecretBase64: String,
    val hostPublicKeyBase64: String,
    val createdAtMillis: Long,
    val expiresAtMillis: Long
) {
    val fingerprint: String
        get() = CryptoEngine.computeFingerprint(
            Base64Compat.decode(hostPublicKeyBase64),
            hostDeviceId.toByteArray(Charsets.UTF_8),
            sessionId.toByteArray(Charsets.UTF_8)
        )

    fun isExpired(nowMs: Long = System.currentTimeMillis()): Boolean = nowMs > expiresAtMillis

    fun toQrString(): String {
        val json = SimpleJson.stringify(
            mapOf(
                "t" to "bp_pair",
                "v" to version,
                "sid" to sessionId,
                "hid" to hostDeviceId,
                "hn" to hostDisplayName,
                "svc" to serviceUuid,
                "sec" to oneTimeSecretBase64,
                "hpk" to hostPublicKeyBase64,
                "iat" to createdAtMillis,
                "exp" to expiresAtMillis
            )
        )
        return PREFIX + Base64Compat.encodeUrlNoPadding(json.toByteArray(Charsets.UTF_8))
    }

    /**
     * Compact manual pairing fallback string (still embeds the full high-entropy secret,
     * NOT a weak 6-digit PIN!).
     */
    fun toManualCode(): String = toQrString()

    companion object {
        const val PREFIX = "bridgephone://pair?d="
        const val PAIRING_WINDOW_MILLIS = 2L * 60L * 1000L // 2-minute window

        fun create(
            hostDeviceId: String,
            hostDisplayName: String,
            hostPublicKeyBase64: String,
            nowMs: Long = System.currentTimeMillis()
        ): QrPairingPayload {
            val secret = Base64Compat.encode(CryptoEngine.randomBytes(32))
            return QrPairingPayload(
                version = BridgeUuids.PROTOCOL_VERSION_CURRENT,
                sessionId = UUID.randomUUID().toString(),
                hostDeviceId = hostDeviceId,
                hostDisplayName = hostDisplayName.take(48),
                serviceUuid = BridgeUuids.SERVICE_UUID_STRING,
                oneTimeSecretBase64 = secret,
                hostPublicKeyBase64 = hostPublicKeyBase64,
                createdAtMillis = nowMs,
                expiresAtMillis = nowMs + PAIRING_WINDOW_MILLIS
            )
        }

        fun parse(raw: String): QrPairingPayload {
            val trimmed = raw.trim()
            val encoded = if (trimmed.startsWith(PREFIX)) trimmed.removePrefix(PREFIX) else trimmed
            val json = String(Base64Compat.decodeUrl(encoded), Charsets.UTF_8)
            val map = SimpleJson.parseObject(json)
            require(map["t"] == "bp_pair") { "Not a BridgePhone pairing payload" }
            val svc = map["svc"]?.toString() ?: ""
            require(svc.equals(BridgeUuids.SERVICE_UUID_STRING, ignoreCase = true)) {
                "Service UUID mismatch"
            }
            val version = (map["v"] as Number).toInt()
            require(version in BridgeUuids.PROTOCOL_VERSION_MIN..BridgeUuids.PROTOCOL_VERSION_CURRENT) {
                "Unsupported pairing version: $version"
            }
            val secretB64 = map["sec"]?.toString() ?: throw IllegalArgumentException("Missing secret")
            require(Base64Compat.decode(secretB64).size >= 32) {
                "Insufficient pairing secret entropy"
            }
            return QrPairingPayload(
                version = version,
                sessionId = map["sid"]?.toString() ?: throw IllegalArgumentException("Missing session id"),
                hostDeviceId = map["hid"]?.toString() ?: throw IllegalArgumentException("Missing host id"),
                hostDisplayName = map["hn"]?.toString()?.take(48) ?: "BridgePhone Host",
                serviceUuid = svc,
                oneTimeSecretBase64 = secretB64,
                hostPublicKeyBase64 = map["hpk"]?.toString() ?: throw IllegalArgumentException("Missing host key"),
                createdAtMillis = (map["iat"] as Number).toLong(),
                expiresAtMillis = (map["exp"] as Number).toLong()
            )
        }
    }
}

/**
 * Guards one-time pairing sessions: enforces 2-minute TTL, single-use enrollment,
 * and immediate invalidation after successful pairing or rejection.
 */
class PairingWindowController {
    private var activePayload: QrPairingPayload? = null
    private var consumedSessionIds = LinkedHashSet<String>()

    @Synchronized
    fun openWindow(
        hostDeviceId: String,
        hostDisplayName: String,
        hostPublicKeyBase64: String,
        nowMs: Long = System.currentTimeMillis()
    ): QrPairingPayload {
        val payload = QrPairingPayload.create(hostDeviceId, hostDisplayName, hostPublicKeyBase64, nowMs)
        activePayload = payload
        return payload
    }

    @Synchronized
    fun currentWindow(nowMs: Long = System.currentTimeMillis()): QrPairingPayload? {
        val current = activePayload ?: return null
        if (current.isExpired(nowMs)) {
            activePayload = null
            return null
        }
        return current
    }

    @Synchronized
    fun verifyAndConsume(sessionId: String, nowMs: Long = System.currentTimeMillis()): QrPairingPayload {
        if (consumedSessionIds.contains(sessionId)) {
            throw SecurityException("One-time pairing session already consumed")
        }
        val active = activePayload ?: throw SecurityException("No active pairing window")
        if (active.sessionId != sessionId) {
            throw SecurityException("Pairing session ID mismatch")
        }
        if (active.isExpired(nowMs)) {
            activePayload = null
            throw SecurityException("Pairing window expired (2-minute limit)")
        }
        // Single device per window — immediately invalidate!
        consumedSessionIds.add(sessionId)
        activePayload = null
        return active
    }

    @Synchronized
    fun closeWindow() {
        activePayload = null
    }
}
