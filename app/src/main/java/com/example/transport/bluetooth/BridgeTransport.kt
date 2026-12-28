package com.example.transport.bluetooth

import com.example.core.model.TransportType
import com.example.core.protocol.BridgeFrame
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * Abstract bidirectional framed transport shared by BLE GATT, L2CAP CoC, RFCOMM, Wi-Fi UDP,
 * and the deterministic in-memory Loopback test harness.
 */
interface BridgeTransport {
    val transportType: TransportType
    val negotiatedMtu: Int
    val incomingFrames: Flow<BridgeFrame>

    suspend fun sendFrame(frame: BridgeFrame): Result<Unit>
    suspend fun close()
}

/**
 * In-memory paired loopback transport used by unit/integration tests and the in-app
 * protocol self-test tool (always clearly labeled as LOOPBACK_TEST, never faked as BLE).
 */
class LoopbackTransportPair(mtu: Int = 247) {
    private val hostInbox = MutableSharedFlow<BridgeFrame>(extraBufferCapacity = 64)
    private val clientInbox = MutableSharedFlow<BridgeFrame>(extraBufferCapacity = 64)

    @Volatile
    var dropNextPackets: Int = 0

    @Volatile
    var closed: Boolean = false

    val hostEnd: BridgeTransport = object : BridgeTransport {
        override val transportType: TransportType = TransportType.LOOPBACK_TEST
        override val negotiatedMtu: Int = mtu
        override val incomingFrames: Flow<BridgeFrame> = hostInbox.asSharedFlow()
        override suspend fun sendFrame(frame: BridgeFrame): Result<Unit> {
            if (closed) return Result.failure(IllegalStateException("Loopback closed"))
            val decoded = BridgeFrame.decode(frame.encode())
            clientInbox.tryEmit(decoded)
            return Result.success(Unit)
        }

        override suspend fun close() {
            closed = true
        }
    }

    val clientEnd: BridgeTransport = object : BridgeTransport {
        override val transportType: TransportType = TransportType.LOOPBACK_TEST
        override val negotiatedMtu: Int = mtu
        override val incomingFrames: Flow<BridgeFrame> = clientInbox.asSharedFlow()
        override suspend fun sendFrame(frame: BridgeFrame): Result<Unit> {
            if (closed) return Result.failure(IllegalStateException("Loopback closed"))
            if (dropNextPackets > 0) {
                dropNextPackets--
                return Result.failure(IllegalStateException("Simulated packet drop"))
            }
            val decoded = BridgeFrame.decode(frame.encode())
            hostInbox.tryEmit(decoded)
            return Result.success(Unit)
        }

        override suspend fun close() {
            closed = true
        }
    }
}
