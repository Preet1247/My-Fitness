# Architecture (Milestone 5 — approved by PM 2026-12-01)

Independent, local-first companion app for Xiaomi miwear-V2 bands (target: Smart Band 11).
Evidence base: `docs/REA/*`. Nothing here copies Xiaomi code; protocol constants come from REA evidence and are tagged.

## Principles
1. **Offline by default.** The `offline` build flavor has **no `INTERNET` permission at all**, so the OS enforces it. The `online` flavor routes every request through one gateway that is OFF until the user enables a mode.
2. **No third-party telemetry.** No Firebase, analytics, crash reporting, push, ads or maps telemetry. Dependency allowlist: AndroidX, Kotlin/KotlinX, BouncyCastle (`bcprov-jdk18on`), SQLCipher; anything else needs PM approval.
3. **Protocol code is pure Kotlin and unit-tested**, separate from Android. Every protocol constant carries a status:
   `@Verified` (seen in REA evidence), `@Inferred` or `@Unverified` (not yet seen on a real band). Code paths that **write to the band** are disabled unless every constant they use is device-verified, per CLAUDE.md.
4. **Read-only first.** The MVP only scans and connects; no configuration writes, no firmware.

## Modules
| Module | Type | Responsibility |
|---|---|---|
| `:core:protocol` | Kotlin/JVM | L0 framing (8-byte header, magic `A5A5`, LE), L1 reliable transfer (CMD/DATA/ACK/NAK, seq, window, config TLVs), L2 channel mux (channel byte + opcode byte), CRC16 behind an interface (poly/seed **UNKNOWN**), protobuf message codecs (own `.proto`, added as fields are verified). |
| `:core:security` | Kotlin/JVM | P-256 ECDH, HKDF-SHA256 (RFC 5869), HMAC-SHA256, session-key schedule for `miwear-auth` (okm 64 B → 16/16/4/4). **V2 packet cipher = AES-128-CTR with IV = key** (app→band key okm[16..32), band→app okm[0..16)), VERIFIED. AES-CCM (4-byte tag, nonce IV4‖0‖ctr4) only for V1 queues and the auth exchange. |
| `:core:bluetooth` | Android lib | BLE scan (filter service `0xFE95`), GATT connect, characteristic discovery (`0x50`, `0x5E`, `0x5F`), MTU negotiation, reconnection, foreground service (`connectedDevice` type). Bridges GATT bytes to `:core:protocol`. |
| `:core:database` | Android lib | Room + SQLCipher. Entities: device, step/hr/spo2/stress samples, sleep sessions/segments, workouts, settings. Key in Android Keystore. Export/import JSON+CSV, full wipe. |
| `:core:network` | Android lib | `NetworkGateway`: the single OkHttp/HttpURLConnection owner. Modes: OFFLINE (default), ONLINE (per-feature allowlist), LOCAL_NETWORK. Every request is logged to the privacy log. Absent from the `offline` flavor's dependency graph. |
| `:core:privacy` | Android lib | Network-mode state, privacy log, permission status, and the privacy dashboard model. |
| `:feature:dashboard` | Android lib | Today summary and privacy dashboard card. |
| `:feature:devices` | Android lib | Scan, pair, device details, battery, remove. |
| `:feature:settings` | Android lib | Network mode, data export/import/wipe, about. |
| `:feature:analytics` | Android lib | Summaries, personal records, goal history and streaks, activity calendar, health-data search, workout history/statistics/detail, CSV/JSON/GPX/TCX export via SAF. Entry point `AnalyticsDestination`. |
| `:app` | Android app | Navigation, DI (manual or Hilt; PM prefers manual to keep dependencies small), flavors `offline` / `online`. |
Later modules: `:feature:health`, `:feature:sleep`, `:feature:workouts`, `:feature:notifications`, `:feature:watchfaces`, `:feature:backup`.

## Platform
Kotlin 2.x, Jetpack Compose + Material 3, coroutines/Flow. minSdk 26, targetSdk/compileSdk 35. Signing: debug key now; release key created by the user (never committed).
Permissions (offline flavor, initial):
- `BLUETOOTH_SCAN` (neverForLocation), `BLUETOOTH_CONNECT`;
- legacy `BLUETOOTH`/`BLUETOOTH_ADMIN` (maxSdk 30) and `ACCESS_FINE_LOCATION` (maxSdk 30) for scanning on Android ≤ 11;
- `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_CONNECTED_DEVICE`, `POST_NOTIFICATIONS`.

Notification listener, calls, calendar and the rest are added only with their feature, each justified in PERMISSION_AUDIT terms.

## Pairing strategy (from AUTH_AND_PAIRING)
- Band reports `verifyMode = 2` (local): P-256 ECDH and the `miwear-bind` derivation on the phone, with no server. Not implemented until the bind-info message fields are verified from a capture.
- Band reports `verifyMode = 1` (server PSK): an optional, explicit online step with the user's own Xiaomi account, isolated in `:core:network`. Designed later and only with user approval. No bypass.

## Testing
JVM unit tests for `:core:protocol` and `:core:security` against published test vectors (RFC 5869 HKDF, NIST SP 800-38C / RFC 3610 CCM, NIST P-256 ECDH known-answer). Room DAO tests via Robolectric or instrumented tests later. `./gradlew test assembleOfflineDebug` must pass before any merge.
