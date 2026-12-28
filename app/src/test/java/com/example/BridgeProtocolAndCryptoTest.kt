package com.example

import com.example.core.common.Base64Compat
import com.example.core.common.JalaliCalendar
import com.example.core.common.LogSanitizer
import com.example.core.common.TextNormalizer
import com.example.core.database.BridgeUserSettings
import com.example.core.model.DeviceRole
import com.example.core.model.DigitStyle
import com.example.core.model.PairedDevice
import com.example.core.model.ProtocolCapabilities
import com.example.core.protocol.BridgeFrame
import com.example.core.protocol.BridgeUuids
import com.example.core.protocol.DuplicateRequestTracker
import com.example.core.protocol.FrameChunkAssembler
import com.example.core.protocol.FrameFlags
import com.example.core.protocol.FramePriority
import com.example.core.protocol.MessageType
import com.example.core.protocol.PriorityFrameQueue
import com.example.core.protocol.ProtocolException
import com.example.core.protocol.ProtocolPayloads
import com.example.core.protocol.ProtocolTestVectors
import com.example.core.protocol.ProtocolVersionException
import com.example.core.protocol.StreamFrameDecoder
import com.example.core.security.CryptoEngine
import com.example.core.security.EncryptedSession
import com.example.core.security.PairingWindowController
import com.example.core.security.QrPairingPayload
import com.example.core.security.ReplayAttackException
import com.example.feature.backup.BackupManager
import com.example.transport.bluetooth.BridgeHandshakeEngine
import com.example.transport.bluetooth.LoopbackTransportPair
import com.example.transport.bluetooth.ReconnectBackoffPolicy
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BridgeProtocolAndCryptoTest {

    @Test
    fun sharedPingVector_roundTripsIdentically() {
        val frame = ProtocolTestVectors.buildPingVectorFrame()
        val encoded = frame.encode()
        val decoded = BridgeFrame.decode(encoded)
        assertEquals(frame, decoded)
        assertEquals(ProtocolTestVectors.VECTOR_PING_SEQ, decoded.sequence)
        assertEquals(FramePriority.URGENT, decoded.priority)
        assertTrue(decoded.ackRequired)
    }

    @Test
    fun largePayload_compressesAndDecompressesCleanly() {
        val large = ("BridgePhone-Sync-Page-Record-".repeat(80)).toByteArray(Charsets.UTF_8)
        val frame = BridgeFrame(type = MessageType.SYNC_PLACEHOLDER, sequence = 7, payload = large)
        val encoded = frame.encode()
        assertTrue("Expected gzip compression to shrink repetitive payload", encoded.size < large.size)
        val decoded = BridgeFrame.decode(encoded)
        assertArrayEquals(large, decoded.payload)
    }

    @Test
    fun chunking_reassemblesOutOfOrderAtMinMtu23() {
        val payload = ByteArray(1800) { (it * 31).toByte() }
        val frame = BridgeFrame(type = MessageType.DIAGNOSTIC_ECHO, sequence = 99, payload = payload)
        val chunks = frame.toChunks(transferId = 12, maxChunkPayload = 14) // 23-byte ATT MTU safe!
        assertTrue(chunks.size > 10)
        val assembler = FrameChunkAssembler()
        var reassembled: ByteArray? = null
        // Feed in reverse order to prove out-of-order resilience
        for (chunk in chunks.reversed()) {
            val res = assembler.onChunkReceived(chunk)
            if (res != null) reassembled = res
        }
        assertEquals(frame, BridgeFrame.decode(reassembled!!))
    }

    @Test
    fun streamDecoder_handlesPartialAndCoalescedFrames() {
        val f1 = BridgeFrame(type = MessageType.PING, sequence = 1, payload = "one".toByteArray())
        val f2 = BridgeFrame(type = MessageType.PONG, sequence = 2, payload = "two".toByteArray())
        val combined = f1.encode() + f2.encode()
        val decoder = StreamFrameDecoder()
        val collected = mutableListOf<BridgeFrame>()
        // Feed 3 bytes at a time
        for (i in combined.indices step 3) {
            val end = (i + 3).coerceAtMost(combined.size)
            collected.addAll(decoder.feed(combined.copyOfRange(i, end)))
        }
        assertEquals(listOf(f1, f2), collected)
    }

    @Test(expected = ProtocolException::class)
    fun corruptedCrc_isRejected() {
        val bytes = ProtocolTestVectors.buildPingVectorFrame().encode()
        bytes[bytes.size - 1] = (bytes[bytes.size - 1].toInt() xor 0xFF).toByte()
        BridgeFrame.decode(bytes)
    }

    @Test(expected = ProtocolVersionException::class)
    fun unsupportedProtocolVersion_isRejected() {
        val bytes = ProtocolTestVectors.buildPingVectorFrame().encode()
        bytes[2] = 99.toByte()
        BridgeFrame.decode(bytes)
    }

    @Test
    fun priorityQueue_urgentPreemptsBulk() {
        val q = PriorityFrameQueue()
        val bulk = BridgeFrame(type = MessageType.SYNC_PLACEHOLDER, priority = FramePriority.BULK, sequence = 1, payload = ByteArray(1))
        val ctrl = BridgeFrame(type = MessageType.ACK, priority = FramePriority.CONTROL, sequence = 2, payload = ByteArray(1))
        val urgent = BridgeFrame(type = MessageType.PING, priority = FramePriority.URGENT, sequence = 3, payload = ByteArray(1))
        q.enqueue(bulk)
        q.enqueue(ctrl)
        q.enqueue(urgent)
        assertEquals(FramePriority.URGENT, q.dequeue()!!.priority)
        assertEquals(FramePriority.CONTROL, q.dequeue()!!.priority)
        assertEquals(FramePriority.BULK, q.dequeue()!!.priority)
    }

    @Test
    fun duplicateTracker_detectsRepeatedRequestIds() {
        val tracker = DuplicateRequestTracker(maxEntries = 4)
        assertFalse(tracker.markAndCheckDuplicate("r1"))
        assertTrue(tracker.markAndCheckDuplicate("r1"))
        assertFalse(tracker.markAndCheckDuplicate("r2"))
    }

    @Test
    fun crypto_hkdfDirectionSeparation_andReplayRejection() {
        val ikm = LogSanitizer.fromHex(ProtocolTestVectors.VECTOR_HKDF_IKM_HEX)
        val salt = LogSanitizer.fromHex(ProtocolTestVectors.VECTOR_HKDF_SALT_HEX)
        val c2h = CryptoEngine.hkdfSha256(ikm, salt, ProtocolTestVectors.VECTOR_HKDF_INFO_C2H.toByteArray())
        val h2c = CryptoEngine.hkdfSha256(ikm, salt, ProtocolTestVectors.VECTOR_HKDF_INFO_H2C.toByteArray())
        assertFalse(c2h.contentEquals(h2c))

        val keys = EncryptedSession.Companion.HandshakeKeys(c2h, h2c, c2h, h2c, "AAAA · BBBB · CCCC")
        val client = EncryptedSession.createForRole("s1", "host", false, keys)
        val host = EncryptedSession.createForRole("s1", "client", true, keys)
        val pkt = client.encrypt("secret-sms-test".toByteArray())
        assertEquals("secret-sms-test", String(host.decrypt(pkt)))
        try {
            host.decrypt(pkt)
            fail("Replay must be rejected")
        } catch (_: ReplayAttackException) {
            // expected
        }
        // Reflection attack (client trying to decrypt its own C2H packet) must fail!
        assertTrue(runCatching { client.decrypt(pkt) }.isFailure)
    }

    @Test
    fun pairingWindow_enforcesSingleUseAndExpiry() {
        val kp = CryptoEngine.generateEphemeralKeyPair()
        val pubB64 = Base64Compat.encode(kp.public.encoded)
        val controller = PairingWindowController()
        val payload = controller.openWindow("h1", "Host", pubB64, nowMs = 1_000L)
        assertFalse(payload.isExpired(1_000L + 60_000L))
        assertTrue(payload.isExpired(1_000L + 121_000L))

        val parsed = QrPairingPayload.parse(payload.toQrString())
        assertEquals(payload.sessionId, parsed.sessionId)
        assertEquals(payload.fingerprint, parsed.fingerprint)

        // First consume succeeds
        controller.verifyAndConsume(payload.sessionId, nowMs = 5_000L)
        // Second consume of same QR must fail (one device per window!)
        assertTrue(runCatching { controller.verifyAndConsume(payload.sessionId, nowMs = 6_000L) }.isFailure)
    }

    @Test
    fun handshake_pairReauthAnd20Cycles_succeed() = runTest {
        val hostKp = CryptoEngine.generateEphemeralKeyPair()
        val hostPubB64 = Base64Compat.encode(hostKp.public.encoded)
        val window = PairingWindowController()
        val qr = window.openWindow("host-1", "Pixel Host", hostPubB64)
        val pair = LoopbackTransportPair(mtu = 247)

        val hostJob = async {
            val init = pair.hostEnd.incomingFrames.first()
            BridgeHandshakeEngine.hostAcceptPairing(
                pair.hostEnd, init, window, "host-1", "Pixel Host", hostPubB64, 0
            )
        }
        val clientJob = async {
            BridgeHandshakeEngine.clientPair(pair.clientEnd, qr, "client-1", "Tablet Client")
        }
        val cRes = clientJob.await().getOrThrow()
        val hRes = hostJob.await().getOrThrow()
        assertEquals(cRes.transcriptFingerprint, hRes.transcriptFingerprint)
        assertEquals(cRes.peerDevice.pskBase64, hRes.peerDevice.pskBase64)
        assertNotEquals(qr.oneTimeSecretBase64, cRes.peerDevice.pskBase64) // Secret rotated!

        // 20 consecutive PFS re-authentication cycles
        repeat(20) {
            val p = LoopbackTransportPair(mtu = 247)
            val hj = async {
                val init = p.hostEnd.incomingFrames.first()
                BridgeHandshakeEngine.hostAcceptReauth(p.hostEnd, init, hRes.peerDevice)
            }
            val cj = async {
                BridgeHandshakeEngine.clientReauth(p.clientEnd, cRes.peerDevice, "client-1")
            }
            val cs = cj.await().getOrThrow()
            val hs = hj.await().getOrThrow()
            val pt = "ping-cycle".toByteArray()
            assertArrayEquals(pt, hs.decrypt(cs.encrypt(pt)))
            cs.wipeKeys()
            hs.wipeKeys()
            p.hostEnd.close()
        }
    }

    @Test
    fun handshake_userRejectAndWrongSecret_failSafely() = runTest {
        val hostKp = CryptoEngine.generateEphemeralKeyPair()
        val hostPubB64 = Base64Compat.encode(hostKp.public.encoded)
        val window = PairingWindowController()
        val qr = window.openWindow("h", "Host", hostPubB64)
        val tamperedQr = qr.copy(
            oneTimeSecretBase64 = Base64Compat.encode(CryptoEngine.randomBytes(32))
        )
        val pair = LoopbackTransportPair()
        val hj = async {
            val init = pair.hostEnd.incomingFrames.first()
            BridgeHandshakeEngine.hostAcceptPairing(pair.hostEnd, init, window, "h", "Host", hostPubB64, 0)
        }
        val cj = async {
            BridgeHandshakeEngine.clientPair(pair.clientEnd, tamperedQr, "c", "Client")
        }
        assertTrue(cj.await().isFailure)
        hj.cancel()
    }

    @Test
    fun backup_encryptedRoundTripAndTamperDetection() {
        val settings = BridgeUserSettings(role = DeviceRole.HOST, localDeviceName = "TestHost")
        val dev = PairedDevice(
            deviceId = "d1", displayName = "Client", role = DeviceRole.CLIENT,
            fingerprint = "1111 · 2222 · 3333", publicKeyBase64 = "pk", pskBase64 = "TOP_SECRET_PSK",
            pairedAtMillis = 1L, lastSeenMillis = 2L, protocolVersion = 1,
            capabilities = ProtocolCapabilities.P1_CLIENT_BASE
        )
        val (encrypted, _) = BackupManager.createBackupZipBytes(
            settings, listOf(dev), """{"ok":true}""", setOf("settings", "pairings_meta", "diagnostics"), "StrongPass!99"
        )
        val manifest = BackupManager.verifyAndReadManifest(encrypted, "StrongPass!99").getOrThrow()
        assertEquals(true, manifest["encrypted"])
        assertTrue(BackupManager.verifyAndReadManifest(encrypted, "WrongPass").isFailure)
        val tampered = encrypted.copyOf().also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 1).toByte() }
        assertTrue(BackupManager.verifyAndReadManifest(tampered, "StrongPass!99").isFailure)
    }

    @Test
    fun localization_digitsJalaliT9OtpAndSanitizer() {
        assertEquals("09123456789", TextNormalizer.toWesternDigits("۰۹۱۲۳۴۵۶۷۸۹"))
        assertEquals("09123456789", TextNormalizer.toWesternDigits("٠٩١٢٣٤٥٦٧٨٩"))
        assertEquals("۰۹۱۲", TextNormalizer.formatDigits("0912", DigitStyle.PERSIAN))
        assertEquals("789", TextNormalizer.toT9Digits("علی"))
        assertEquals("254", TextNormalizer.toT9Digits("Ali"))
        assertEquals("482910", TextNormalizer.extractOtpCode("کد تایید شما: ۴۸۲۹۱۰"))
        assertEquals("991122", TextNormalizer.extractOtpCode("Your verification code is 991122"))

        // Jalali <-> Gregorian Nowruz check (2025-03-21 == 1404/01/01)
        val j = JalaliCalendar.gregorianToJalali(2025, 3, 21)
        assertEquals(1404, j.year)
        assertEquals(1, j.month)
        assertEquals(1, j.day)
        val g = JalaliCalendar.jalaliToGregorian(1404, 1, 1)
        assertEquals(2025, g.year)
        assertEquals(3, g.month)
        assertEquals(21, g.day)

        val sanitized = LogSanitizer.sanitize("Calling +989121234567 with secret=ABCD1234")
        assertFalse(sanitized.contains("9121234567"))
        assertFalse(sanitized.contains("ABCD1234"))
        assertNull(ProtocolPayloads.negotiateVersionAndCapabilities(1, 1, 2, 2, setOf("a"), setOf("a")))
    }

    @Test
    fun reconnectBackoff_growsAndCapsThenStops() {
        val policy = ReconnectBackoffPolicy(initialDelayMs = 1000L, maxDelayMs = 8000L, maxAttempts = 5)
        val delays = generateSequence { policy.nextDelayMs() }.toList()
        assertEquals(5, delays.size)
        assertTrue(delays.all { it in 500L..8000L })
        assertNull(policy.nextDelayMs())
        policy.reset()
        assertEquals(0, policy.currentAttempt)
    }

    @Test
    fun base64Compat_rfc4648VectorsAndRoundTrip() {
        val vectors = listOf(
            "" to "",
            "f" to "Zg==",
            "fo" to "Zm8=",
            "foo" to "Zm9v",
            "foob" to "Zm9vYg==",
            "fooba" to "Zm9vYmE=",
            "foobar" to "Zm9vYmFy"
        )
        for ((plain, expected) in vectors) {
            val encoded = Base64Compat.encode(plain.toByteArray(Charsets.UTF_8))
            assertEquals(expected, encoded)
            assertEquals(plain, String(Base64Compat.decode(encoded), Charsets.UTF_8))
        }
        val binary = ByteArray(100) { (it * 7 - 50).toByte() }
        assertArrayEquals(binary, Base64Compat.decode(Base64Compat.encode(binary)))
        assertArrayEquals(binary, Base64Compat.decodeUrl(Base64Compat.encodeUrlNoPadding(binary)))
    }
}
