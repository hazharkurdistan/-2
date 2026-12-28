package com.example.core.protocol

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

enum class FramePriority(val wireCode: Int) {
    /** Handshake, heartbeat, call ringing, answer/reject/end */
    URGENT(0),
    /** Normal control commands, ACKs, status queries */
    CONTROL(1),
    /** Sync pages, contacts, call logs, file chunks */
    BULK(2);

    companion object {
        fun fromCode(code: Int): FramePriority =
            entries.firstOrNull { it.wireCode == code } ?: CONTROL
    }
}

enum class MessageType(val code: Int) {
    HELLO(0x01),
    HELLO_ACK(0x02),
    PAIR_INIT(0x10),
    PAIR_RESPONSE(0x11),
    PAIR_CONFIRM(0x12),
    PAIR_COMPLETE(0x13),
    PAIR_REJECT(0x14),
    SESSION_AUTH_INIT(0x20),
    SESSION_AUTH_ACK(0x21),
    ENCRYPTED_ENVELOPE(0x30),
    PING(0x40),
    PONG(0x41),
    ACK(0x42),
    ERROR(0x43),
    UNPAIR(0x44),
    TRANSPORT_PROBE(0x50),
    TRANSPORT_PROBE_ACK(0x51),
    TRANSPORT_SELECT(0x52),
    DIAGNOSTIC_ECHO(0x60),
    SYNC_PLACEHOLDER(0x70);

    companion object {
        fun fromCode(code: Int): MessageType? = entries.firstOrNull { it.code == code }
    }
}

object FrameFlags {
    const val COMPRESSED: Int = 0x01
    const val ENCRYPTED: Int = 0x02
    const val ACK_REQUIRED: Int = 0x04
}

/**
 * Canonical length-prefixed binary frame format for BridgePhone v1:
 *  [0..1]  Magic 'B' 'P' (0x42, 0x50)
 *  [2]     Protocol version (uint8)
 *  [3]     Message type (uint8)
 *  [4]     Flags (bit0=compressed, bit1=encrypted, bit2=ackRequired)
 *  [5]     Priority (0=urgent, 1=control, 2=bulk)
 *  [6..7]  Reserved (0x0000)
 *  [8..11] Sequence number (uint32 BE)
 *  [12..15]Payload length (uint32 BE, 0..65536)
 *  [16..16+len-1] Payload bytes
 *  [16+len..20+len-1] CRC32 checksum over header+payload (uint32 BE)
 */
data class BridgeFrame(
    val version: Int = BridgeUuids.PROTOCOL_VERSION_CURRENT,
    val type: MessageType,
    val flags: Int = 0,
    val priority: FramePriority = FramePriority.CONTROL,
    val sequence: Int,
    val payload: ByteArray
) {
    val isCompressed: Boolean get() = (flags and FrameFlags.COMPRESSED) != 0
    val isEncrypted: Boolean get() = (flags and FrameFlags.ENCRYPTED) != 0
    val ackRequired: Boolean get() = (flags and FrameFlags.ACK_REQUIRED) != 0

    fun encode(): ByteArray {
        val rawPayload = if (payload.size > 512 && !isEncrypted && !isCompressed) {
            val gz = compressGzip(payload)
            if (gz.size < payload.size) gz else payload
        } else {
            payload
        }
        val effectiveFlags = if (rawPayload !== payload) flags or FrameFlags.COMPRESSED else flags
        require(rawPayload.size <= BridgeUuids.MAX_FRAME_BYTES) {
            "Frame payload ${rawPayload.size} exceeds max ${BridgeUuids.MAX_FRAME_BYTES}"
        }
        val bodySize = BridgeUuids.HEADER_BYTES + rawPayload.size
        val buf = ByteBuffer.allocate(bodySize + 4).order(ByteOrder.BIG_ENDIAN)
        buf.put(BridgeUuids.MAGIC_BYTE_0)
        buf.put(BridgeUuids.MAGIC_BYTE_1)
        buf.put((version and 0xFF).toByte())
        buf.put((type.code and 0xFF).toByte())
        buf.put((effectiveFlags and 0xFF).toByte())
        buf.put((priority.wireCode and 0xFF).toByte())
        buf.putShort(0)
        buf.putInt(sequence)
        buf.putInt(rawPayload.size)
        buf.put(rawPayload)
        val crc = CRC32().apply { update(buf.array(), 0, bodySize) }.value.toInt()
        buf.putInt(crc)
        return buf.array()
    }

    /**
     * Splits an encoded frame into transport-safe MTU chunks with a 6-byte chunk header:
     * [transferId:uint16 BE][chunkIndex:uint16 BE][totalChunks:uint16 BE][data...]
     */
    fun toChunks(transferId: Int, maxChunkPayload: Int): List<ByteArray> {
        val encoded = encode()
        val safePayload = maxChunkPayload.coerceAtLeast(14)
        val totalChunks = (encoded.size + safePayload - 1) / safePayload
        require(totalChunks in 1..65535) { "Too many chunks: $totalChunks" }
        return List(totalChunks) { idx ->
            val start = idx * safePayload
            val end = (start + safePayload).coerceAtMost(encoded.size)
            val dataLen = end - start
            val chunk = ByteBuffer.allocate(6 + dataLen).order(ByteOrder.BIG_ENDIAN)
            chunk.putShort((transferId and 0xFFFF).toShort())
            chunk.putShort((idx and 0xFFFF).toShort())
            chunk.putShort((totalChunks and 0xFFFF).toShort())
            chunk.put(encoded, start, dataLen)
            chunk.array()
        }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BridgeFrame) return false
        return version == other.version &&
            type == other.type &&
            flags == other.flags &&
            priority == other.priority &&
            sequence == other.sequence &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = version
        result = 31 * result + type.hashCode()
        result = 31 * result + flags
        result = 31 * result + priority.hashCode()
        result = 31 * result + sequence
        result = 31 * result + payload.contentHashCode()
        return result
    }

    companion object {
        const val CHUNK_HEADER_BYTES = 6

        fun decode(raw: ByteArray): BridgeFrame {
            if (raw.size < BridgeUuids.HEADER_BYTES + 4) {
                throw ProtocolException("Frame too short: ${raw.size}")
            }
            val buf = ByteBuffer.wrap(raw).order(ByteOrder.BIG_ENDIAN)
            val m0 = buf.get()
            val m1 = buf.get()
            if (m0 != BridgeUuids.MAGIC_BYTE_0 || m1 != BridgeUuids.MAGIC_BYTE_1) {
                throw ProtocolException("Invalid frame magic bytes")
            }
            val version = buf.get().toInt() and 0xFF
            if (version < BridgeUuids.PROTOCOL_VERSION_MIN || version > BridgeUuids.PROTOCOL_VERSION_CURRENT) {
                throw ProtocolVersionException("Unsupported protocol version: $version")
            }
            val typeCode = buf.get().toInt() and 0xFF
            val type = MessageType.fromCode(typeCode)
                ?: throw ProtocolException("Unknown message type: $typeCode")
            val flags = buf.get().toInt() and 0xFF
            val priority = FramePriority.fromCode(buf.get().toInt() and 0xFF)
            buf.getShort() // reserved
            val seq = buf.getInt()
            val len = buf.getInt()
            if (len < 0 || len > BridgeUuids.MAX_FRAME_BYTES) {
                throw ProtocolException("Invalid payload length: $len")
            }
            val expectedTotal = BridgeUuids.HEADER_BYTES + len + 4
            if (raw.size != expectedTotal) {
                throw ProtocolException("Frame length mismatch: got ${raw.size}, expected $expectedTotal")
            }
            val payload = ByteArray(len)
            buf.get(payload)
            val receivedCrc = buf.getInt()
            val computedCrc = CRC32().apply {
                update(raw, 0, BridgeUuids.HEADER_BYTES + len)
            }.value.toInt()
            if (receivedCrc != computedCrc) {
                throw ProtocolException("CRC32 mismatch: corrupted frame")
            }
            val finalPayload = if ((flags and FrameFlags.COMPRESSED) != 0) {
                decompressGzip(payload, BridgeUuids.MAX_FRAME_BYTES)
            } else {
                payload
            }
            return BridgeFrame(
                version = version,
                type = type,
                flags = flags and FrameFlags.COMPRESSED.inv(),
                priority = priority,
                sequence = seq,
                payload = finalPayload
            )
        }

        private fun compressGzip(data: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            GZIPOutputStream(out).use { it.write(data) }
            return out.toByteArray()
        }

        private fun decompressGzip(data: ByteArray, maxBytes: Int): ByteArray {
            GZIPInputStream(ByteArrayInputStream(data)).use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(1024)
                var total = 0
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    total += read
                    if (total > maxBytes) {
                        throw ProtocolException("Decompressed payload exceeds max size")
                    }
                    out.write(buf, 0, read)
                }
                return out.toByteArray()
            }
        }
    }
}

open class ProtocolException(message: String) : Exception(message)
class ProtocolVersionException(message: String) : ProtocolException(message)

/**
 * Reassembles MTU-sized chunks back into complete BridgeFrame byte arrays.
 * Protects against out-of-order chunks, partial drops, and unbounded memory growth.
 */
class FrameChunkAssembler(
    private val maxConcurrentTransfers: Int = 8,
    private val maxTransferBytes: Int = BridgeUuids.MAX_FRAME_BYTES + 64
) {
    private data class InFlight(
        val totalChunks: Int,
        val chunks: MutableMap<Int, ByteArray> = mutableMapOf(),
        var totalBytes: Int = 0,
        val createdAtMs: Long = System.currentTimeMillis()
    )

    private val transfers = LinkedHashMap<Int, InFlight>()

    @Synchronized
    fun onChunkReceived(chunk: ByteArray, nowMs: Long = System.currentTimeMillis()): ByteArray? {
        if (chunk.size < BridgeFrame.CHUNK_HEADER_BYTES) {
            throw ProtocolException("Chunk shorter than header: ${chunk.size}")
        }
        // Evict stale transfers older than 15 seconds
        transfers.entries.removeAll { nowMs - it.value.createdAtMs > 15_000L }

        val buf = ByteBuffer.wrap(chunk).order(ByteOrder.BIG_ENDIAN)
        val transferId = buf.getShort().toInt() and 0xFFFF
        val index = buf.getShort().toInt() and 0xFFFF
        val total = buf.getShort().toInt() and 0xFFFF
        if (total <= 0 || index >= total) {
            throw ProtocolException("Invalid chunk bounds: idx=$index total=$total")
        }
        val slice = ByteArray(chunk.size - BridgeFrame.CHUNK_HEADER_BYTES)
        buf.get(slice)

        if (total == 1) {
            return slice
        }

        val entry = transfers.getOrPut(transferId) {
            if (transfers.size >= maxConcurrentTransfers) {
                val oldestKey = transfers.entries.firstOrNull()?.key
                if (oldestKey != null) transfers.remove(oldestKey)
            }
            InFlight(totalChunks = total, createdAtMs = nowMs)
        }
        if (entry.totalChunks != total) {
            transfers.remove(transferId)
            throw ProtocolException("Mismatched total chunk count for transfer $transferId")
        }
        if (!entry.chunks.containsKey(index)) {
            entry.totalBytes += slice.size
            if (entry.totalBytes > maxTransferBytes) {
                transfers.remove(transferId)
                throw ProtocolException("Transfer $transferId exceeded max allowed bytes")
            }
            entry.chunks[index] = slice
        }
        if (entry.chunks.size == entry.totalChunks) {
            transfers.remove(transferId)
            val out = ByteArrayOutputStream(entry.totalBytes)
            for (i in 0 until entry.totalChunks) {
                out.write(entry.chunks[i] ?: throw ProtocolException("Missing chunk $i"))
            }
            return out.toByteArray()
        }
        return null
    }

    @Synchronized
    fun clear() {
        transfers.clear()
    }
}

/**
 * Handles byte-stream framing (e.g. L2CAP CoC / RFCOMM) where reads may be partial or coalesced.
 */
class StreamFrameDecoder {
    private val buffer = ByteArrayOutputStream()

    @Synchronized
    fun feed(bytes: ByteArray): List<BridgeFrame> {
        buffer.write(bytes)
        val out = mutableListOf<BridgeFrame>()
        while (true) {
            val all = buffer.toByteArray()
            if (all.size < BridgeUuids.HEADER_BYTES + 4) break
            if (all[0] != BridgeUuids.MAGIC_BYTE_0 || all[1] != BridgeUuids.MAGIC_BYTE_1) {
                // Scan forward to next magic boundary
                var nextIdx = -1
                for (i in 1 until all.size - 1) {
                    if (all[i] == BridgeUuids.MAGIC_BYTE_0 && all[i + 1] == BridgeUuids.MAGIC_BYTE_1) {
                        nextIdx = i
                        break
                    }
                }
                buffer.reset()
                if (nextIdx >= 0) {
                    buffer.write(all, nextIdx, all.size - nextIdx)
                    continue
                } else {
                    break
                }
            }
            val payloadLen = ByteBuffer.wrap(all, 12, 4).order(ByteOrder.BIG_ENDIAN).int
            if (payloadLen < 0 || payloadLen > BridgeUuids.MAX_FRAME_BYTES) {
                buffer.reset()
                throw ProtocolException("Invalid stream frame length: $payloadLen")
            }
            val frameTotal = BridgeUuids.HEADER_BYTES + payloadLen + 4
            if (all.size < frameTotal) break
            val frameBytes = all.copyOfRange(0, frameTotal)
            buffer.reset()
            if (all.size > frameTotal) {
                buffer.write(all, frameTotal, all.size - frameTotal)
            }
            out.add(BridgeFrame.decode(frameBytes))
        }
        return out
    }

    @Synchronized
    fun reset() {
        buffer.reset()
    }
}
