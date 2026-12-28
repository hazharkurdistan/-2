package com.example.core.protocol

import java.util.UUID

/**
 * Single canonical source of truth for all BridgePhone BLE UUIDs and protocol constants.
 * Both Host (Peripheral/GATT Server) and Client (Central/GATT Client) MUST reference only this object.
 */
object BridgeUuids {
    const val PROTOCOL_IDENTIFIER = "BRIDGEPHONE-V1"
    const val PROTOCOL_VERSION_CURRENT = 1
    const val PROTOCOL_VERSION_MIN = 1
    const val MAX_FRAME_BYTES = 64 * 1024 // 64 KB
    const val HEADER_BYTES = 16
    const val MAGIC_BYTE_0: Byte = 0x42 // 'B'
    const val MAGIC_BYTE_1: Byte = 0x50 // 'P'

    // Primary BridgePhone GATT Service UUID (original v4 UUID space for BridgePhone)
    const val SERVICE_UUID_STRING = "4B2E1A00-7D3C-4E91-9A55-B2D1F00C8E01"
    val SERVICE_UUID: UUID = UUID.fromString(SERVICE_UUID_STRING)

    // Client -> Host control/data write characteristic (Write / Write Without Response)
    val CHAR_RX_UUID: UUID = UUID.fromString("4B2E1A01-7D3C-4E91-9A55-B2D1F00C8E01")

    // Host -> Client control/data indicate characteristic (Indicate + Notify fallback)
    val CHAR_TX_UUID: UUID = UUID.fromString("4B2E1A02-7D3C-4E91-9A55-B2D1F00C8E01")

    // Host -> Client urgent wake characteristic (Notify, 1-byte wake ping)
    val CHAR_WAKE_UUID: UUID = UUID.fromString("4B2E1A03-7D3C-4E91-9A55-B2D1F00C8E01")

    // L2CAP CoC Dynamic PSM characteristic (Read, little-endian uint16; empty if unavailable)
    val CHAR_L2CAP_PSM_UUID: UUID = UUID.fromString("4B2E1A04-7D3C-4E91-9A55-B2D1F00C8E01")

    // Dedicated transport-only audio stream characteristics (NOTE: does NOT grant cellular PSTN access)
    val CHAR_AUDIO_TX_UUID: UUID = UUID.fromString("4B2E1A05-7D3C-4E91-9A55-B2D1F00C8E01")
    val CHAR_AUDIO_RX_UUID: UUID = UUID.fromString("4B2E1A06-7D3C-4E91-9A55-B2D1F00C8E01")

    // Standard Bluetooth Client Characteristic Configuration Descriptor (CCCD)
    val DESCRIPTOR_CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    // Optional RFCOMM UUID for negotiated bulk data fallback
    val RFCOMM_BULK_UUID: UUID = UUID.fromString("4B2E1A10-7D3C-4E91-9A55-B2D1F00C8E01")
}
