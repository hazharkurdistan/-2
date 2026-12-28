# Third-Party Attributions & Open-Source Licenses

BridgePhone's P1 BLE relay architecture draws conceptual inspiration from two MIT-licensed Kotlin projects. No proprietary code, branding, or databases (e.g., Truecaller) were copied.

## Architectural Inspiration (MIT License)

1. **EZcall** — https://github.com/ehsatn/EZcall
   - License: MIT
   - Ideas adapted: fixed BLE service UUID discovery, QR-assisted one-time pairing window, privacy-conscious advertising (device name only during pairing), encrypted control framing with AES-256-GCM.
   - Implementation: Written cleanly from scratch for BridgePhone (`BridgeUuids`, `BridgeFrame`, `QrPairingPayload`).

2. **Tether** — https://github.com/amirwmr/tether
   - License: MIT
   - Ideas adapted: L2CAP CoC dynamic PSM characteristic with graceful GATT fallback, dedicated Wake characteristic for urgent events, P-256 ECDH + AES-GCM session design, Android Host/Client role separation.
   - Implementation: Written cleanly from scratch for BridgePhone (`BleAdvertiserGattServer`, `BleCentralClient`, `CryptoEngine`).

## Bundled Fonts

- **Vazirmatn** (SIL Open Font License 1.1) — Persian & Latin UI typography
- **Plus Jakarta Sans** (SIL Open Font License 1.1) — English display/UI typography
- **JetBrains Mono** (SIL Open Font License 1.1) — UUIDs, fingerprints, and diagnostic logs

## Libraries (Maven)

- AndroidX Jetpack Compose, Material 3, Room, DataStore, Navigation, Lifecycle, Core KTX, Biometric (Apache 2.0)
- Kotlinx Coroutines (Apache 2.0)
- ZXing Core `3.5.3` (Apache 2.0) — offline QR encode/decode
- Robolectric `4.16.1` (MIT) & JUnit 4 (EPL 1.0) — local JVM testing
