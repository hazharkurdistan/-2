package com.example.core.protocol

import com.example.core.common.SimpleJson
import java.util.PriorityQueue

/**
 * Duplicate detector & idempotency guard for request IDs and sequence numbers.
 */
class DuplicateRequestTracker(private val maxEntries: Int = 256) {
    private val seen = LinkedHashMap<String, Long>(maxEntries, 0.75f, true)

    @Synchronized
    fun markAndCheckDuplicate(requestId: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (seen.containsKey(requestId)) return true
        seen[requestId] = nowMs
        if (seen.size > maxEntries) {
            val oldest = seen.entries.iterator()
            if (oldest.hasNext()) {
                oldest.next()
                oldest.remove()
            }
        }
        return false
    }

    @Synchronized
    fun clear() = seen.clear()
}

/**
 * Priority TX queue guaranteeing URGENT (handshake, heartbeat, call control) frames
 * strictly preempt CONTROL and BULK (sync/file) frames.
 */
class PriorityFrameQueue(private val maxQueueSize: Int = 128) {
    private data class Entry(val frame: BridgeFrame, val order: Long) : Comparable<Entry> {
        override fun compareTo(other: Entry): Int {
            val pCmp = frame.priority.wireCode.compareTo(other.frame.priority.wireCode)
            return if (pCmp != 0) pCmp else order.compareTo(other.order)
        }
    }

    private val queue = PriorityQueue<Entry>()
    private var nextOrder = 0L

    @Synchronized
    fun enqueue(frame: BridgeFrame): Boolean {
        if (queue.size >= maxQueueSize) {
            // Never drop URGENT if we can evict a BULK entry
            if (frame.priority == FramePriority.URGENT) {
                val bulk = queue.firstOrNull { it.frame.priority == FramePriority.BULK }
                if (bulk != null) {
                    queue.remove(bulk)
                } else {
                    return false
                }
            } else {
                return false
            }
        }
        queue.add(Entry(frame, nextOrder++))
        return true
    }

    @Synchronized
    fun dequeue(): BridgeFrame? = queue.poll()?.frame

    @Synchronized
    fun size(): Int = queue.size

    @Synchronized
    fun clear() = queue.clear()
}

/**
 * Canonical typed JSON payload builders/parsers for P1 messages carried inside BridgeFrame.
 */
object ProtocolPayloads {

    fun jsonBytes(fields: Map<String, Any?>): ByteArray =
        SimpleJson.stringify(fields).toByteArray(Charsets.UTF_8)

    fun parseJson(bytes: ByteArray): Map<String, Any?> =
        SimpleJson.parseObject(String(bytes, Charsets.UTF_8))

    fun hello(
        requestId: String,
        deviceId: String,
        displayName: String,
        role: String,
        version: Int,
        minVersion: Int,
        capabilities: Set<String>
    ): ByteArray = jsonBytes(
        mapOf(
            "request_id" to requestId,
            "device_id" to deviceId,
            "name" to displayName,
            "role" to role,
            "version" to version,
            "min_version" to minVersion,
            "caps" to capabilities.sorted()
        )
    )

    fun ping(requestId: String, sentAtMs: Long, echoToken: String): ByteArray = jsonBytes(
        mapOf(
            "request_id" to requestId,
            "sent_at_ms" to sentAtMs,
            "token" to echoToken
        )
    )

    fun pong(requestId: String, sentAtMs: Long, echoToken: String, responderAtMs: Long): ByteArray =
        jsonBytes(
            mapOf(
                "request_id" to requestId,
                "sent_at_ms" to sentAtMs,
                "token" to echoToken,
                "responder_at_ms" to responderAtMs
            )
        )

    fun ack(requestId: String, status: String = "ok", detail: String = ""): ByteArray = jsonBytes(
        mapOf(
            "request_id" to requestId,
            "status" to status,
            "detail" to detail
        )
    )

    fun error(requestId: String, code: String, message: String): ByteArray = jsonBytes(
        mapOf(
            "request_id" to requestId,
            "code" to code,
            "message" to message
        )
    )

    fun negotiateVersionAndCapabilities(
        localVersion: Int,
        localMin: Int,
        remoteVersion: Int,
        remoteMin: Int,
        localCaps: Set<String>,
        remoteCaps: Set<String>
    ): NegotiationResult? {
        val agreed = minOf(localVersion, remoteVersion)
        if (agreed < maxOf(localMin, remoteMin)) return null
        return NegotiationResult(
            agreedVersion = agreed,
            commonCapabilities = localCaps.intersect(remoteCaps)
        )
    }

    data class NegotiationResult(
        val agreedVersion: Int,
        val commonCapabilities: Set<String>
    )
}

/**
 * Shared cross-role test vectors that BOTH Host and Client tests MUST reproduce identically.
 */
object ProtocolTestVectors {
    const val VECTOR_PING_SEQ = 42
    const val VECTOR_PING_REQUEST_ID = "req-vector-001"
    const val VECTOR_PING_SENT_MS = 1735400000000L
    const val VECTOR_PING_TOKEN = "bp-vec-token"

    fun buildPingVectorFrame(): BridgeFrame = BridgeFrame(
        version = BridgeUuids.PROTOCOL_VERSION_CURRENT,
        type = MessageType.PING,
        flags = FrameFlags.ACK_REQUIRED,
        priority = FramePriority.URGENT,
        sequence = VECTOR_PING_SEQ,
        payload = ProtocolPayloads.ping(
            VECTOR_PING_REQUEST_ID,
            VECTOR_PING_SENT_MS,
            VECTOR_PING_TOKEN
        )
    )

    // Deterministic HKDF-SHA256 vector input (documented in docs/PROTOCOL.md)
    const val VECTOR_HKDF_IKM_HEX =
        "000102030405060708090A0B0C0D0E0F101112131415161718191A1B1C1D1E1F"
    const val VECTOR_HKDF_SALT_HEX =
        "A0A1A2A3A4A5A6A7A8A9AAABACADAEAF"
    const val VECTOR_HKDF_INFO_C2H = "BridgePhone-v1-C2H"
    const val VECTOR_HKDF_INFO_H2C = "BridgePhone-v1-H2C"
}
