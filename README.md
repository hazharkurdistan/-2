# BridgePhone — Phase 1 (P1) Foundation & Encrypted BLE Companion

BridgePhone is a commercial-grade, offline-first Android companion platform connecting a **HOST** phone (active SIM) and a **CLIENT** phone (no SIM, no internet required) over an end-to-end encrypted Bluetooth Low Energy link.

## Current Phase Status: P1 — Build Complete / Awaiting Physical 2-Phone Acceptance

- **Build & Automated Tests:** Implemented and verified on JVM + Robolectric.
- **Physical 2-Phone Gate:** **OPEN / NOT PASSED** (no physical Android phones are attached to the cloud build container). See `docs/PHYSICAL_DEVICE_TEST_PROTOCOL.md`.
- **Google Play Creator Program Compliance:** P1 requests **zero** prohibited permissions (`SMS`, `CALL_LOG`, `NotificationListener`, `Accessibility`, `REQUEST_INSTALL_PACKAGES`). Deferred phases (P2–P4) require explicit opt-in or a sideload distribution path.

## What Is Implemented in P1

1. **Dual-Role Architecture** (`HOST` & `CLIENT`) with safe role switching and persistent identity.
2. **Canonical BLE Engine** (`BridgeUuids` single source of truth):
   - Host: `BleAdvertiserGattServer` (Primary Service, RX write, TX indicate/notify + CCCD, Wake notify, L2CAP CoC PSM API 29+, Audio TX/RX transport-only characteristics).
   - Client: `BleCentralClient` (UUID-filtered scan, duplicate debouncing, sequential GATT op queue, negotiated MTU tracking, stale GATT cleanup).
   - `BridgeForegroundService` (`connectedDevice` type) + `ReconnectBackoffPolicy` (exponential backoff + jitter).
3. **Vetted Cryptography (`core/security`)**:
   - Ephemeral P-256 ECDH (`secp256r1`) per connection (Perfect Forward Secrecy).
   - RFC 5869 HKDF-SHA256 with distinct directional/context labels (`C2H`, `H2C`, `Auth-C2H`, `Auth-H2C`).
   - Mutual HMAC-SHA256 proofs (constant-time equality).
   - AES-256-GCM authenticated encryption with strict monotonic per-direction counters & replay rejection.
   - One-time QR pairing (2-minute window, single device per window, secret rotation to long-term PSK).
   - Android Keystore (`KeystoreSecretBox`) wrapping rotated PSKs at rest; max 8 saved pairings; revoke support.
4. **Versioned Wire Protocol (`core/protocol`)**:
   - Length-prefixed binary frames up to 64 KB with magic bytes, version, type, flags, priority, sequence, CRC32.
   - Automatic gzip compression for payloads > 512 B, MTU chunking & reassembly, byte-stream decoder, duplicate tracker, and `URGENT > CONTROL > BULK` priority queue.
5. **Diagnostics & Offline AI Technician (`feature/diagnostics`)**:
   - Live stage telemetry, negotiated MTU, median/p95 RTT, GATT status taxonomy, sanitized JSON export/share (never logs numbers, SMS, keys, or tokens).
   - Full subsystem health check (including real ECDH/AES self-test & protocol test vector) and safe auto-repair actions.
6. **Smart Permission Center (`feature/permissions`)**:
   - API-aware Nearby Devices (Android 12+), legacy Location (API ≤ 30), Notifications (Android 13+), optional Camera, battery optimization & OEM autostart guidance (Xiaomi/Redmi/POCO, Samsung, Huawei).
7. **SAF Backup & Restore (`feature/backup`)**:
   - `ACTION_OPEN_DOCUMENT_TREE` folder selection, SHA-256 read-back verification, optional PBKDF2-HMAC-SHA256 (120k) + AES-256-GCM archive encryption (no private keys exported).
8. **15 Premium Themes & Full Bilingual RTL/LTR Localization**:
   - All 10 mandatory themes (`Ocean`, `Sunset`, `Forest`, `Royal Purple`, `Rose`, `Mono`, `Neon`, `Desert`, `AMOLED Black`, `Modern Blue`) + 5 original additions (`Graphite`, `Arctic`, `Emerald`, `Copper`, `Lavender`).
   - Full **Persian (RTL)** & **English (LTR)** with bundled `Vazirmatn`, `Plus Jakarta Sans`, and `JetBrains Mono` fonts, Jalali/Gregorian calendar converter, Persian/Arabic/Western digit normalization, T9 Persian/English mapper, and OTP extractor.

## Build & Test Commands

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

## Documentation Index

- `THIRD_PARTY.md` — MIT architecture attributions & dependency licenses
- `docs/PROTOCOL.md` — Wire framing, UUID table, handshake & shared test vectors
- `docs/SECURITY.md` — Threat model, crypto lifecycle & key rotation
- `docs/TRACEABILITY_MATRIX.md` — Full P1–P10 non-removal traceability matrix
- `docs/PHYSICAL_DEVICE_TEST_PROTOCOL.md` — Mandatory 2-phone acceptance checklist
- `docs/PLAY_COMPLIANCE.md` — Creator Program & Google Play restricted permission notes
