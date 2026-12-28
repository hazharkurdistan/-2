# Google Play & Creator Program Compliance Notes

## Phase 1 (Current Build) — Creator Program Compliant
P1 declares **only**:
- API-aware Bluetooth permissions (`BLUETOOTH_SCAN` with `neverForLocation`, `BLUETOOTH_CONNECT`, `BLUETOOTH_ADVERTISE` on API 31+; legacy `BLUETOOTH`, `BLUETOOTH_ADMIN`, `ACCESS_FINE_LOCATION` capped at `maxSdkVersion="30"`).
- `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_CONNECTED_DEVICE` (visible ongoing notification).
- `POST_NOTIFICATIONS` (contextual, Android 13+).
- `CAMERA` (optional QR scanning; `uses-feature required="false"`; Photo Picker fallback requires zero permissions).
- `RECEIVE_BOOT_COMPLETED` and `VIBRATE`.

P1 declares **none** of the 12 permissions unconditionally prohibited on the Google Play Creator Program.

## Deferred Phases (P2–P4) — Disclosure
The full Master Prompt requests SMS relay (`READ_SMS`, `SEND_SMS`, `RECEIVE_SMS`, `RECEIVE_MMS`), Call Log sync (`READ_CALL_LOG`, `WRITE_CALL_LOG`, `PROCESS_OUTGOING_CALLS`), default Phone/Dialer (`ROLE_DIALER` / `InCallService`), and Notification Mirroring (`BIND_NOTIFICATION_LISTENER_SERVICE`).
- These capabilities are **prohibited on the Google Play Creator Program**.
- For standard Google Play distribution, they require strict cross-device sync / default handler policy approval.
- They are intentionally **not declared in P1**. Implementing them requires explicit user confirmation (noting Creator Program ineligibility) or a separate sideload build flavor.
