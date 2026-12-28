# BridgePhone Wire Protocol v1 (`BRIDGEPHONE-V1`)

## Single Canonical UUID Source (`BridgeUuids.kt`)

| Role / Characteristic | UUID | Properties |
|---|---|---|
| Primary Service | `4B2E1A00-7D3C-4E91-9A55-B2D1F00C8E01` | Primary GATT Service |
| Control RX (Client → Host) | `4B2E1A01-7D3C-4E91-9A55-B2D1F00C8E01` | Write, Write Without Response |
| Control TX (Host → Client) | `4B2E1A02-7D3C-4E91-9A55-B2D1F00C8E01` | Indicate, Notify (+ CCCD `0x2902`) |
| Wake Notify | `4B2E1A03-7D3C-4E91-9A55-B2D1F00C8E01` | Notify (1-byte wake ping) |
| L2CAP CoC PSM | `4B2E1A04-7D3C-4E91-9A55-B2D1F00C8E01` | Read (LE uint16; empty if unavailable) |
| Audio TX / RX | `4B2E1A05...` / `4B2E1A06...` | Transport-only (does NOT grant PSTN access) |
| RFCOMM Bulk (optional) | `4B2E1A10-7D3C-4E91-9A55-B2D1F00C8E01` | Optional negotiated bulk path |

## Frame Layout (Big-Endian)

```
[0..1]   Magic: 'B' 'P' (0x42, 0x50)
[2]      Version (uint8 = 1)
[3]      MessageType (uint8)
[4]      Flags (bit0=gzip compressed, bit1=encrypted, bit2=ack required)
[5]      Priority (0=URGENT, 1=CONTROL, 2=BULK)
[6..7]   Reserved (0x0000)
[8..11]  Sequence Number (uint32)
[12..15] Payload Length (uint32, 0..65536)
[16..]   Payload Bytes
[end-4]  CRC32 over header + payload (uint32)
```

## Shared Cross-Role Test Vectors

Defined in `com.example.core.protocol.ProtocolTestVectors`:
- `PING` vector: `seq=42`, `request_id="req-vector-001"`, `sent_at_ms=1735400000000`, `token="bp-vec-token"`, `priority=URGENT`, `flags=ACK_REQUIRED`.
- `HKDF-SHA256` vector:
  - `IKM`: `000102030405060708090A0B0C0D0E0F101112131415161718191A1B1C1D1E1F`
  - `Salt`: `A0A1A2A3A4A5A6A7A8A9AAABACADAEAF`
  - `Info (C2H)`: `BridgePhone-v1-C2H`
  - `Info (H2C)`: `BridgePhone-v1-H2C`
