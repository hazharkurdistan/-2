# Mandatory Two-Physical-Phone P1 Acceptance Protocol

Because this cloud build environment has no physical Android devices attached, **Phase 1 physical acceptance remains OPEN** until all 16 checks below are executed on two real phones (Host = active SIM phone; Client = secondary phone).

| # | Scenario | Expected Result | Status |
|---|---|---|---|
| 1 | Fresh install Host/Client QR pairing | Mutual P-256 ECDH + fingerprint match + encrypted PING/PONG | PENDING REAL PHONES |
| 2 | Pairing with BT already ON | Discovers canonical UUID within bounded timeout | PENDING REAL PHONES |
| 3 | BT initially OFF then enabled | Clear BT-disabled prompt → recovers cleanly | PENDING REAL PHONES |
| 4 | Permission denied once, then granted | No crash; exact missing permission named | PENDING REAL PHONES |
| 5 | User rejects fingerprint dialog | No session saved; PAIR_REJECT sent | PENDING REAL PHONES |
| 6 | Wrong / expired (>2 min) QR code | Rejected with `PAIRING_EXPIRED` / `AUTH_KEY_MISMATCH` | PENDING REAL PHONES |
| 7 | Reconnect after app close/reopen | Session re-establishes without reinstall | PENDING REAL PHONES |
| 8 | BT off/on on either phone | Auto-reconnects with exponential backoff + jitter | PENDING REAL PHONES |
| 9 | Screen off / Doze restriction | Foreground notification visible; guidance shown | PENDING REAL PHONES |
| 10 | Device reboot | Recovers cleanly when app opens | PENDING REAL PHONES |
| 11 | Process death recovery | Restores paired devices from Room + Keystore | PENDING REAL PHONES |
| 12 | Temporary out-of-range & return | Transitions Reconnecting → Connected | PENDING REAL PHONES |
| 13 | Simultaneous scan/advertise | Duplicate discoveries debounced | PENDING REAL PHONES |
| 14 | Corrupted/replayed/wrong-version packet | Rejected; logged in sanitized diagnostics | PENDING REAL PHONES |
| 15 | Large transfer + urgent control | URGENT preempts BULK in PriorityFrameQueue | PENDING REAL PHONES |
| 16 | 20 consecutive connect/disconnect cycles | 20/20 succeed without clearing BT pairings | PENDING REAL PHONES |
