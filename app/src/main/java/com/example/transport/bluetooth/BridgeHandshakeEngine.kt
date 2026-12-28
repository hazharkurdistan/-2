package com.example.transport.bluetooth

import com.example.core.common.SimpleJson
import com.example.core.model.DeviceRole
import com.example.core.model.PairedDevice
import com.example.core.model.ProtocolCapabilities
import com.example.core.protocol.BridgeFrame
import com.example.core.protocol.BridgeUuids
import com.example.core.protocol.FrameFlags
import com.example.core.protocol.FramePriority
import com.example.core.protocol.MessageType
import com.example.core.protocol.ProtocolPayloads
import com.example.core.security.CryptoEngine
import com.example.core.security.EncryptedSession
import com.example.core.security.PairingWindowController
import com.example.core.security.QrPairingPayload
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import com.example.core.common.Base64Compat
import java.security.KeyPair
import java.util.UUID

/**
 * Result of a completed mutually-authenticated P-256 ECDH + HKDF-SHA256 + HMAC-SHA256 handshake.
 */
data class HandshakeOutcome(
    val session: EncryptedSession,
    val peerDevice: PairedDevice,
    val agreedProtocolVersion: Int,
    val commonCapabilities: Set<String>,
    val transcriptFingerprint: String,
    val elapsedMs: Long
)

/**
 * Executes the real BridgePhone cryptographic pairing and session-reauth handshake
 * over any [BridgeTransport] (BLE GATT, L2CAP CoC, or Loopback test harness).
 */
object BridgeHandshakeEngine {

    private const val HANDSHAKE_TIMEOUT_MS = 12_000L

    /**
     * Client-side first-time QR enrollment handshake.
     * Steps:
     * 1. Send PAIR_INIT with ephemeral P-256 public key + client nonce + session ID.
     * 2. Receive PAIR_RESPONSE with Host ephemeral P-256 public key + host nonce + HMAC proof.
     * 3. Derive HKDF-SHA256 keys, verify Host HMAC proof in constant time.
     * 4. Optionally call [onFingerprintConfirm]; if user rejects, send PAIR_REJECT.
     * 5. Send PAIR_CONFIRM with Client HMAC proof.
     * 6. Receive PAIR_COMPLETE; rotate enrollment secret -> long-term PSK.
     */
    suspend fun clientPair(
        transport: BridgeTransport,
        qrPayload: QrPairingPayload,
        clientDeviceId: String,
        clientDisplayName: String,
        onFingerprintConfirm: suspend (fingerprint: String, hostName: String) -> Boolean = { _, _ -> true },
        nowMs: () -> Long = { System.currentTimeMillis() }
    ): Result<HandshakeOutcome> = runCatching {
        val start = nowMs()
        if (qrPayload.isExpired(start)) {
            throw SecurityException("QR pairing window has expired")
        }
        val oneTimeSecret = Base64Compat.decode(qrPayload.oneTimeSecretBase64)
        val clientKp: KeyPair = CryptoEngine.generateEphemeralKeyPair()
        val clientPubBytes = clientKp.public.encoded
        val clientPubB64 = Base64Compat.encode(clientPubBytes)
        val clientNonce = CryptoEngine.randomBytes(16)
        val reqId = "pair-" + UUID.randomUUID().toString()

        val initBytes = ProtocolPayloads.jsonBytes(
            mapOf(
                "request_id" to reqId,
                "sid" to qrPayload.sessionId,
                "cid" to clientDeviceId,
                "cn" to clientDisplayName,
                "cv" to BridgeUuids.PROTOCOL_VERSION_CURRENT,
                "cmin" to BridgeUuids.PROTOCOL_VERSION_MIN,
                "cpk" to clientPubB64,
                "cnonce" to Base64Compat.encode(clientNonce),
                "caps" to ProtocolCapabilities.P1_CLIENT_BASE.sorted()
            )
        )
        transport.sendFrame(
            BridgeFrame(
                type = MessageType.PAIR_INIT,
                flags = FrameFlags.ACK_REQUIRED,
                priority = FramePriority.URGENT,
                sequence = 1,
                payload = initBytes
            )
        ).getOrThrow()

        val respFrame = withTimeout(HANDSHAKE_TIMEOUT_MS) {
            transport.incomingFrames.first {
                it.type == MessageType.PAIR_RESPONSE || it.type == MessageType.PAIR_REJECT || it.type == MessageType.ERROR
            }
        }
        if (respFrame.type != MessageType.PAIR_RESPONSE) {
            val err = runCatching { ProtocolPayloads.parseJson(respFrame.payload)["message"]?.toString() }.getOrNull()
            throw SecurityException(err ?: "Host rejected pairing")
        }
        val resp = ProtocolPayloads.parseJson(respFrame.payload)
        val hostPubB64 = resp["hpk"]?.toString() ?: throw SecurityException("Missing host ephemeral key")
        val hostNonceB64 = resp["hnonce"]?.toString() ?: throw SecurityException("Missing host nonce")
        val hostProofB64 = resp["hproof"]?.toString() ?: throw SecurityException("Missing host proof")
        val hostVersion = (resp["hv"] as Number).toInt()
        val hostMin = (resp["hmin"] as Number).toInt()
        @Suppress("UNCHECKED_CAST")
        val hostCaps = (resp["caps"] as? List<String>)?.toSet() ?: emptySet()

        val negotiated = ProtocolPayloads.negotiateVersionAndCapabilities(
            BridgeUuids.PROTOCOL_VERSION_CURRENT,
            BridgeUuids.PROTOCOL_VERSION_MIN,
            hostVersion,
            hostMin,
            ProtocolCapabilities.P1_CLIENT_BASE,
            hostCaps
        ) ?: throw SecurityException("Incompatible protocol version with Host")

        val hostPub = CryptoEngine.decodePublicKey(hostPubB64)
        val hostNonce = Base64Compat.decode(hostNonceB64)
        val ecdh = CryptoEngine.computeEcdhSharedSecret(clientKp.private, hostPub)
        val keys = EncryptedSession.deriveHandshakeKeys(
            ecdhSharedSecret = ecdh,
            enrollmentOrPsk = oneTimeSecret,
            clientNonce = clientNonce,
            hostNonce = hostNonce,
            clientPubBytes = clientPubBytes,
            hostPubBytes = hostPub.encoded
        )

        val expectedHostProof = CryptoEngine.hmacSha256(
            keys.authH2cKey,
            (qrPayload.sessionId + qrPayload.hostDeviceId + clientDeviceId).toByteArray(Charsets.UTF_8)
        )
        val receivedHostProof = Base64Compat.decode(hostProofB64)
        if (!CryptoEngine.constantTimeEquals(expectedHostProof, receivedHostProof)) {
            throw SecurityException("Host mutual authentication HMAC failed (wrong QR secret?)")
        }

        val confirmed = onFingerprintConfirm(keys.transcriptFingerprint, qrPayload.hostDisplayName)
        if (!confirmed) {
            transport.sendFrame(
                BridgeFrame(
                    type = MessageType.PAIR_REJECT,
                    priority = FramePriority.URGENT,
                    sequence = 2,
                    payload = ProtocolPayloads.error(reqId, "user_rejected", "User rejected fingerprint")
                )
            )
            throw SecurityException("Pairing rejected by user")
        }

        val clientProof = CryptoEngine.hmacSha256(
            keys.authC2hKey,
            (qrPayload.sessionId + clientDeviceId + qrPayload.hostDeviceId).toByteArray(Charsets.UTF_8)
        )
        transport.sendFrame(
            BridgeFrame(
                type = MessageType.PAIR_CONFIRM,
                flags = FrameFlags.ACK_REQUIRED,
                priority = FramePriority.URGENT,
                sequence = 2,
                payload = ProtocolPayloads.jsonBytes(
                    mapOf(
                        "request_id" to reqId,
                        "cproof" to Base64Compat.encode(clientProof)
                    )
                )
            )
        ).getOrThrow()

        val completeFrame = withTimeout(HANDSHAKE_TIMEOUT_MS) {
            transport.incomingFrames.first {
                it.type == MessageType.PAIR_COMPLETE || it.type == MessageType.PAIR_REJECT || it.type == MessageType.ERROR
            }
        }
        if (completeFrame.type != MessageType.PAIR_COMPLETE) {
            throw SecurityException("Host declined final pairing confirmation")
        }

        val rotatedPsk = EncryptedSession.rotateToLongTermPsk(ecdh, oneTimeSecret, clientDeviceId)
        val rotatedPskB64 = Base64Compat.encode(rotatedPsk)
        val session = EncryptedSession.createForRole(
            sessionId = qrPayload.sessionId,
            peerDeviceId = qrPayload.hostDeviceId,
            isHost = false,
            keys = keys,
            nowMs = nowMs()
        )
        val peer = PairedDevice(
            deviceId = qrPayload.hostDeviceId,
            displayName = qrPayload.hostDisplayName,
            role = DeviceRole.HOST,
            fingerprint = keys.transcriptFingerprint,
            publicKeyBase64 = qrPayload.hostPublicKeyBase64,
            pskBase64 = rotatedPskB64,
            pairedAtMillis = nowMs(),
            lastSeenMillis = nowMs(),
            protocolVersion = negotiated.agreedVersion,
            capabilities = negotiated.commonCapabilities,
            preferredTransport = transport.transportType
        )
        HandshakeOutcome(
            session = session,
            peerDevice = peer,
            agreedProtocolVersion = negotiated.agreedVersion,
            commonCapabilities = negotiated.commonCapabilities,
            transcriptFingerprint = keys.transcriptFingerprint,
            elapsedMs = (nowMs() - start).coerceAtLeast(0)
        )
    }

    /**
     * Host-side handler for a single incoming PAIR_INIT frame.
     */
    suspend fun hostAcceptPairing(
        transport: BridgeTransport,
        initFrame: BridgeFrame,
        pairingWindow: PairingWindowController,
        hostDeviceId: String,
        hostDisplayName: String,
        hostPublicKeyBase64: String,
        existingPairingsCount: Int,
        onFingerprintConfirm: suspend (fingerprint: String, clientName: String) -> Boolean = { _, _ -> true },
        nowMs: () -> Long = { System.currentTimeMillis() }
    ): Result<HandshakeOutcome> = runCatching {
        val start = nowMs()
        if (existingPairingsCount >= PairedDevice.MAX_SAVED_PAIRINGS) {
            transport.sendFrame(
                BridgeFrame(
                    type = MessageType.PAIR_REJECT,
                    priority = FramePriority.URGENT,
                    sequence = 1,
                    payload = ProtocolPayloads.error("", "max_pairings", "Maximum 8 paired devices reached")
                )
            )
            throw SecurityException("Max 8 saved pairings reached")
        }
        val req = ProtocolPayloads.parseJson(initFrame.payload)
        val reqId = req["request_id"]?.toString().orEmpty()
        val sessionId = req["sid"]?.toString() ?: throw SecurityException("Missing session ID")
        val clientId = req["cid"]?.toString() ?: throw SecurityException("Missing client ID")
        val clientName = req["cn"]?.toString()?.take(48) ?: "BridgePhone Client"
        val clientPubB64 = req["cpk"]?.toString() ?: throw SecurityException("Missing client key")
        val clientNonceB64 = req["cnonce"]?.toString() ?: throw SecurityException("Missing client nonce")
        val clientVersion = (req["cv"] as Number).toInt()
        val clientMin = (req["cmin"] as Number).toInt()
        @Suppress("UNCHECKED_CAST")
        val clientCaps = (req["caps"] as? List<String>)?.toSet() ?: emptySet()

        val activePayload = try {
            pairingWindow.verifyAndConsume(sessionId, nowMs())
        } catch (e: SecurityException) {
            transport.sendFrame(
                BridgeFrame(
                    type = MessageType.PAIR_REJECT,
                    priority = FramePriority.URGENT,
                    sequence = 1,
                    payload = ProtocolPayloads.error(reqId, "window_invalid", e.message ?: "Pairing window closed")
                )
            )
            throw e
        }

        val negotiated = ProtocolPayloads.negotiateVersionAndCapabilities(
            BridgeUuids.PROTOCOL_VERSION_CURRENT,
            BridgeUuids.PROTOCOL_VERSION_MIN,
            clientVersion,
            clientMin,
            ProtocolCapabilities.P1_HOST_BASE,
            clientCaps
        ) ?: run {
            transport.sendFrame(
                BridgeFrame(
                    type = MessageType.PAIR_REJECT,
                    priority = FramePriority.URGENT,
                    sequence = 1,
                    payload = ProtocolPayloads.error(reqId, "version_mismatch", "Incompatible protocol version")
                )
            )
            throw SecurityException("Incompatible protocol version")
        }

        val oneTimeSecret = Base64Compat.decode(activePayload.oneTimeSecretBase64)
        val hostKp = CryptoEngine.generateEphemeralKeyPair()
        val hostNonce = CryptoEngine.randomBytes(16)
        val clientPub = CryptoEngine.decodePublicKey(clientPubB64)
        val clientNonce = Base64Compat.decode(clientNonceB64)
        val ecdh = CryptoEngine.computeEcdhSharedSecret(hostKp.private, clientPub)
        val keys = EncryptedSession.deriveHandshakeKeys(
            ecdhSharedSecret = ecdh,
            enrollmentOrPsk = oneTimeSecret,
            clientNonce = clientNonce,
            hostNonce = hostNonce,
            clientPubBytes = clientPub.encoded,
            hostPubBytes = hostKp.public.encoded
        )
        val hostProof = CryptoEngine.hmacSha256(
            keys.authH2cKey,
            (sessionId + hostDeviceId + clientId).toByteArray(Charsets.UTF_8)
        )
        transport.sendFrame(
            BridgeFrame(
                type = MessageType.PAIR_RESPONSE,
                flags = FrameFlags.ACK_REQUIRED,
                priority = FramePriority.URGENT,
                sequence = 1,
                payload = ProtocolPayloads.jsonBytes(
                    mapOf(
                        "request_id" to reqId,
                        "hv" to BridgeUuids.PROTOCOL_VERSION_CURRENT,
                        "hmin" to BridgeUuids.PROTOCOL_VERSION_MIN,
                        "hpk" to Base64Compat.encode(hostKp.public.encoded),
                        "hnonce" to Base64Compat.encode(hostNonce),
                        "hproof" to Base64Compat.encode(hostProof),
                        "caps" to ProtocolCapabilities.P1_HOST_BASE.sorted()
                    )
                )
            )
        ).getOrThrow()

        val confirmFrame = withTimeout(HANDSHAKE_TIMEOUT_MS) {
            transport.incomingFrames.first {
                it.type == MessageType.PAIR_CONFIRM || it.type == MessageType.PAIR_REJECT
            }
        }
        if (confirmFrame.type == MessageType.PAIR_REJECT) {
            throw SecurityException("Client rejected pairing")
        }
        val confirmMap = ProtocolPayloads.parseJson(confirmFrame.payload)
        val receivedClientProof = Base64Compat.decode(
            confirmMap["cproof"]?.toString() ?: throw SecurityException("Missing client proof")
        )
        val expectedClientProof = CryptoEngine.hmacSha256(
            keys.authC2hKey,
            (sessionId + clientId + hostDeviceId).toByteArray(Charsets.UTF_8)
        )
        if (!CryptoEngine.constantTimeEquals(expectedClientProof, receivedClientProof)) {
            transport.sendFrame(
                BridgeFrame(
                    type = MessageType.PAIR_REJECT,
                    priority = FramePriority.URGENT,
                    sequence = 2,
                    payload = ProtocolPayloads.error(reqId, "hmac_failed", "Mutual auth failed")
                )
            )
            throw SecurityException("Client mutual authentication HMAC failed")
        }

        val accepted = onFingerprintConfirm(keys.transcriptFingerprint, clientName)
        if (!accepted) {
            transport.sendFrame(
                BridgeFrame(
                    type = MessageType.PAIR_REJECT,
                    priority = FramePriority.URGENT,
                    sequence = 2,
                    payload = ProtocolPayloads.error(reqId, "host_rejected", "Rejected by Host owner")
                )
            )
            throw SecurityException("Rejected by Host owner")
        }

        transport.sendFrame(
            BridgeFrame(
                type = MessageType.PAIR_COMPLETE,
                flags = FrameFlags.ACK_REQUIRED,
                priority = FramePriority.URGENT,
                sequence = 2,
                payload = ProtocolPayloads.ack(reqId, "paired", keys.transcriptFingerprint)
            )
        ).getOrThrow()

        val rotatedPsk = EncryptedSession.rotateToLongTermPsk(ecdh, oneTimeSecret, clientId)
        val session = EncryptedSession.createForRole(
            sessionId = sessionId,
            peerDeviceId = clientId,
            isHost = true,
            keys = keys,
            nowMs = nowMs()
        )
        val peer = PairedDevice(
            deviceId = clientId,
            displayName = clientName,
            role = DeviceRole.CLIENT,
            fingerprint = keys.transcriptFingerprint,
            publicKeyBase64 = clientPubB64,
            pskBase64 = Base64Compat.encode(rotatedPsk),
            pairedAtMillis = nowMs(),
            lastSeenMillis = nowMs(),
            protocolVersion = negotiated.agreedVersion,
            capabilities = negotiated.commonCapabilities,
            preferredTransport = transport.transportType
        )
        HandshakeOutcome(
            session = session,
            peerDevice = peer,
            agreedProtocolVersion = negotiated.agreedVersion,
            commonCapabilities = negotiated.commonCapabilities,
            transcriptFingerprint = keys.transcriptFingerprint,
            elapsedMs = (nowMs() - start).coerceAtLeast(0)
        )
    }

    /**
     * Re-authentication handshake for an already-paired device using its rotated PSK
     * and fresh ephemeral P-256 ECDH keys (Perfect Forward Secrecy per connection!).
     */
    suspend fun clientReauth(
        transport: BridgeTransport,
        pairedHost: PairedDevice,
        clientDeviceId: String,
        nowMs: () -> Long = { System.currentTimeMillis() }
    ): Result<EncryptedSession> = runCatching {
        val psk = Base64Compat.decode(pairedHost.pskBase64)
        val clientKp = CryptoEngine.generateEphemeralKeyPair()
        val clientNonce = CryptoEngine.randomBytes(16)
        val sid = "sess-" + UUID.randomUUID().toString()
        transport.sendFrame(
            BridgeFrame(
                type = MessageType.SESSION_AUTH_INIT,
                flags = FrameFlags.ACK_REQUIRED,
                priority = FramePriority.URGENT,
                sequence = 1,
                payload = ProtocolPayloads.jsonBytes(
                    mapOf(
                        "sid" to sid,
                        "cid" to clientDeviceId,
                        "cpk" to Base64Compat.encode(clientKp.public.encoded),
                        "cnonce" to Base64Compat.encode(clientNonce)
                    )
                )
            )
        ).getOrThrow()

        val ackFrame = withTimeout(HANDSHAKE_TIMEOUT_MS) {
            transport.incomingFrames.first {
                it.type == MessageType.SESSION_AUTH_ACK || it.type == MessageType.ERROR
            }
        }
        if (ackFrame.type != MessageType.SESSION_AUTH_ACK) {
            throw SecurityException("Host rejected session re-authentication")
        }
        val map = SimpleJson.parseObject(String(ackFrame.payload, Charsets.UTF_8))
        val hostPub = CryptoEngine.decodePublicKey(map["hpk"].toString())
        val hostNonce = Base64Compat.decode(map["hnonce"].toString())
        val hostProof = Base64Compat.decode(map["hproof"].toString())
        val ecdh = CryptoEngine.computeEcdhSharedSecret(clientKp.private, hostPub)
        val keys = EncryptedSession.deriveHandshakeKeys(
            ecdh, psk, clientNonce, hostNonce, clientKp.public.encoded, hostPub.encoded
        )
        val expected = CryptoEngine.hmacSha256(keys.authH2cKey, sid.toByteArray(Charsets.UTF_8))
        if (!CryptoEngine.constantTimeEquals(expected, hostProof)) {
            throw SecurityException("Session re-auth HMAC failed")
        }
        EncryptedSession.createForRole(sid, pairedHost.deviceId, false, keys, nowMs())
    }

    suspend fun hostAcceptReauth(
        transport: BridgeTransport,
        initFrame: BridgeFrame,
        pairedClient: PairedDevice,
        nowMs: () -> Long = { System.currentTimeMillis() }
    ): Result<EncryptedSession> = runCatching {
        if (pairedClient.revoked) throw SecurityException("Device is revoked")
        val map = ProtocolPayloads.parseJson(initFrame.payload)
        val sid = map["sid"].toString()
        val clientPub = CryptoEngine.decodePublicKey(map["cpk"].toString())
        val clientNonce = Base64Compat.decode(map["cnonce"].toString())
        val psk = Base64Compat.decode(pairedClient.pskBase64)
        val hostKp = CryptoEngine.generateEphemeralKeyPair()
        val hostNonce = CryptoEngine.randomBytes(16)
        val ecdh = CryptoEngine.computeEcdhSharedSecret(hostKp.private, clientPub)
        val keys = EncryptedSession.deriveHandshakeKeys(
            ecdh, psk, clientNonce, hostNonce, clientPub.encoded, hostKp.public.encoded
        )
        val proof = CryptoEngine.hmacSha256(keys.authH2cKey, sid.toByteArray(Charsets.UTF_8))
        transport.sendFrame(
            BridgeFrame(
                type = MessageType.SESSION_AUTH_ACK,
                flags = FrameFlags.ACK_REQUIRED,
                priority = FramePriority.URGENT,
                sequence = 1,
                payload = ProtocolPayloads.jsonBytes(
                    mapOf(
                        "sid" to sid,
                        "hpk" to Base64Compat.encode(hostKp.public.encoded),
                        "hnonce" to Base64Compat.encode(hostNonce),
                        "hproof" to Base64Compat.encode(proof)
                    )
                )
            )
        ).getOrThrow()
        EncryptedSession.createForRole(sid, pairedClient.deviceId, true, keys, nowMs())
    }
}
