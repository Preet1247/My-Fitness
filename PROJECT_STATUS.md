# Project status

Last updated: 2026-12-01 · Current milestone: **6 — Minimum viable application (skeleton built; band testing BLOCKED — user has no band at hand)**. Milestones 1–3 done statically; 4 (BLE on device) pending hardware; 5 done.

Target wearable: **Xiaomi Smart Band 11** (stated by user; model/firmware not yet VERIFIED on device)

## Milestone 1 findings

| Check | Result | Status |
|---|---|---|
| Execution environment | Ephemeral cloud container (Linux), not the user's computer | VERIFIED |
| Repository | Empty; branch `claude/xiaomi-mi-fitness-rea-5ymosz` | VERIFIED |
| Node.js / npm | v22.23.5 / 10.9.9 | VERIFIED |
| Java | Present | VERIFIED |
| REA installed | `rea-agents` 7.0.0 installed globally (user approved 2026-12-01). `rea setup --client claude-code` applied: MCP server `rea` added to `/root/.claude.json` (backup `/root/.claude.json.rea.backup`), skill `reverse-engineer-anything` installed | VERIFIED |
| REA JADX provider | `jadx-headless-mcp` 0.8.0 at `/opt/rea-tools/`, SHA-256 matched REA's pin `4b9a01c2…2a7ca20dec3d08810b310fc80a2372`; `rea doctor` reports jadx available | VERIFIED |
| Note | This container is ephemeral: REA install must be redone in a new session or on the user's computer | VERIFIED |
| REA package | `rea-agents` 7.0.0 on npm (published 2026-11-30), repo morluto/rea, bins `rea`/`rea-agents`. Docs list Android apps, firmware, recorded runtime/network activity as supported targets | VERIFIED (npm metadata + README) |
| ADB, Frida | Not installed (no device to talk to here) | VERIFIED |
| apktool | 2.7.0 (Ubuntu apt) at `/usr/bin/apktool`; REA `inspect-apktool-client` returned evidence `ev_9899125e…`; set as `REA_APKTOOL_COMMAND` in the MCP registration | VERIFIED |
| USB / Android device | No USB access; no attached user computer | BLOCKED |
| Mi Fitness installed app | Cannot be reached from this container | BLOCKED |
| Paired wearable model | Unknown | BLOCKED |
| Bluetooth hardware | None in container; BLE work must run on a real phone | BLOCKED |

## Why blocked
The phone, the installed Mi Fitness app and the wearable are only reachable from the user's own
computer. This session has no attached computer (no Remote Control folders listed).

## Unblock options (user chooses)
1. **Run Claude Code locally** on the computer the phone is plugged into (recommended — ADB, Frida
   and HCI snoop logs all need USB). Then run `npx rea-agents setup`, choose Claude Code, review, restart.
2. **Attach that computer to this cloud session** via the Claude desktop app → Settings → Claude Code →
   Remote Control, sharing a project folder.
3. **Static-only start**: pull the APK yourself (`adb shell pm path com.mi.health`, then `adb pull`)
   and commit or upload it; REA static analysis can run here. Runtime/BLE work still needs option 1 or 2.

## Workers
None assigned yet: there is no evidence to hand them. Planned split once the APK exists:
manifest/SDK/tracker inventory · feature tracing · BLE classes · network/endpoint audit.

## Next steps
1. User picks an unblock option and approves REA setup.
2. Record device model + app versionCode (`adb shell dumpsys package <pkg> | grep version`).
3. REA APK inspection → `docs/REA/ORIGINAL_APP_FORENSICS.md`.

## APK acquisition attempt (2026-12-01)
- Created personal cloud environment `My-Fitness` (allows apkpure.com, d.apkpure.com, www.apkmirror.com) — VERIFIED.
- APKPure listing reports latest Mi Fitness (`com.mi.health`) version **9.9.772** — OBSERVED (third-party listing, not yet the user's installed version).
- APKPure download endpoint and APKMirror both return Cloudflare bot challenges (HTTP 403) — BLOCKED. Not circumvented by design.
- Remaining route: user pulls the APK from their phone (`adb shell pm path com.mi.health` → `adb pull`) or downloads it in a browser and uploads it.

## Milestone 2 — reference APK (2026-12-01)
| Fact | Value | Status |
|---|---|---|
| Source | APKPure download by user, delivered via draft GitHub release `apk-reference` (not published; repo is public) | VERIFIED |
| Package / version | `com.xiaomi.wearable` 9.8.348i (code 908348), minSdk 26, targetSdk 34 | VERIFIED (REA `ev_6809295b…`) |
| SHA-256 | `42958d4589654d9a9317b9b777f0a8b3c2637b8c8b11229308f9aea4143c2a33` | VERIFIED |
| Signature | v2, cryptographically verifies (apksigner); cert SHA-256 `b031fe98…58f2d8`, RSA-1024, C=CN | VERIFIED |
| Signed by Xiaomi | Plausible (CN cert, valid signature); not yet compared with the copy installed on the user's phone | INFERRED |
| Size | 47,681 classes / 11 dex; 396 activities, 65 services, 36 receivers, 12 providers (component list capped at 512) | VERIFIED |
| Note | Package for global Mi Fitness is `com.xiaomi.wearable`, not `com.mi.health` | VERIFIED |

### Worker assignments
| Worker | Model | Scope | Output |
|---|---|---|---|
| BLE auth + account | Opus | Pairing/binding, band authentication crypto, cloud calls during binding, login gating | `docs/REA/AUTH_AND_PAIRING.md` — DONE, PM spot-checked |
| BLE protocol | Sonnet | GATT UUIDs, framing, protobuf command set, health sync, OTA/watch-face transfer | `docs/REA/BLE_PROTOCOL.md`, `BLE_COMMANDS.csv` — DONE, PM spot-checked (UUIDs) |
| Privacy | Sonnet | SDK/tracker inventory, ad IDs, permission audit, static endpoint map | `docs/REA/DEPENDENCY_MAP.md`, `NETWORK_ANALYSIS.md`, `PERMISSION_AUDIT.md` — DONE, secret-scan clean |
Shared brief: `docs/REA/WORKER_BRIEF.md`. | Feature tracing | Sonnet | Phase 2 per-feature reports + compatibility matrix | `docs/REA/FEATURE_INVESTIGATION/*`, `docs/FEATURE_COMPATIBILITY_MATRIX.md` — DONE (37 features: 24 need more RE, 7 need Xiaomi cloud, 2 optional internet, 4 not reproducible), PM spot-checked |

**Feasibility report:** `docs/REA/FEASIBILITY_REPORT.md`. Deciding unknown: Band 11 bind `verifyMode` (local ECDH vs server PSK) — needs HCI snoop capture from the user's phone.

## Milestone 5 — architecture + skeleton (2026-12-01)
- Architecture: `docs/ARCHITECTURE.md` (PM-approved).
- Android SDK installed in this container (platform 35, build-tools 35.0.0; Android SDK licence accepted by the user); `dl.google.com` added to the My-Fitness environment (user approved).
- PM REA finding: V2 session KDF is **HKDF-SHA256** (`miwear-auth`, 64-byte okm, split 16/16/4/4) — VERIFIED (`ev_565a6926`, `ev_12d4b174`, `ev_de6523d2`); correction appended to `docs/REA/AUTH_AND_PAIRING.md`.
- Skeleton (Android worker, Sonnet; PM-reviewed): 10 modules, flavors `offline`/`online`. AGP 8.13.2, Kotlin 2.2.21, Compose BOM 2025.09.01, Room 2.7.2 + SQLCipher 4.9.0, BouncyCastle 1.82.
- PM verification: `./gradlew clean test assembleOfflineDebug` passes, 16 test suites, 0 failures (RFC 5869, RFC 3610, NIST SP800-38C, RFC 4231, RFC 5903 vectors);
  `aapt2 dump permissions` on the offline APK shows **no INTERNET** (`docs/REA/OFFLINE_APK_PERMISSIONS.md`); no Xiaomi branding in sources.
- Band I/O is read-only (scan for 0xFE95, connect, list characteristics). No writes, no notifications enabled.

## Outstanding / next
1. **Hardware (user):** HCI snoop capture of the official app syncing with the Band 11; band firmware version; installed Mi Fitness version.
2. Unknowns blocking band I/O: CRC16 poly/seed, L1 start handshake, AES-CCM nonce/tag details, bind-info fields, protobuf leaf fields.
3. Can be done without the band: decompile CRC16 (`CRCUtil#CRC16`) and CCM parameter construction (`dse#c/f/g`, `CipherApiCall`) via REA; then implement L1 session logic against those (still flagged @Unverified until a capture confirms).

## Backup & restore (Worker 5)
- `:core:backup` (JVM crypto/format/retention, 18 tests) and `:feature:backup` (UI, WorkManager auto-backup) added; format in docs/BACKUP_FORMAT.md. Not yet tried on a device (UNKNOWN: SAF provider behaviour).
- WorkManager adds WAKE_LOCK, ACCESS_NETWORK_STATE, RECEIVE_BOOT_COMPLETED, FOREGROUND_SERVICE; offline APK still has no INTERNET.

## Protocol parameters (2026-12-02)
- REA (worker, PM-verified): L1 CRC = CRC-16/ARC over payload; header layout confirmed; **V2 encrypted packets = AES-128-CTR with IV = key** (PM decompile of `CipherApiCall#encryptDataV2` → `q0.b(mAppKey, mAppKey, ·)`); AES-CCM only on V1 queues/auth; L1START_REQ = 22 bytes exactly.
- Code: `Crc16Arc`, CRC-checked reassembler (drops bad packets), `L1Start` request/response, `V2PacketCipher`, `V1CcmCipher` — protocol 23 + security 29 tests pass.
- Security note: the band protocol reuses the CTR keystream within a session and has no integrity tag (documented in BLE_PROTOCOL.md §9 PM review).
- Still needs the band: which framing Band 11 uses (V2 assumed), band L1START_RSP values, bind-info fields, protobuf leaf fields, health-file layouts.

## UI redesign — OpenBand 0.3 (2026-12-02)
- `:core:designsystem` (own palette, Canvas charts), `:feature:health`; tabs Health / Workout / Device / Me; Day/Week/Month/Year detail screens for steps, calories, heart rate, sleep, SpO2, stress; workouts; demo data (flagged `isDemo`, removable); DB schema v2 with migration.
- Original design (no Xiaomi assets/palette). PM reviewed all screenshots (`docs/screenshots/`), sent 4 fixes back (dark-mode contrast, hypnogram, tooltip defaults, greeting) — verified fixed.
- 134 tests pass; offline APK still has no INTERNET. APK: `dist/OpenBand-offline-debug-0.3.apk`.
- Estimates (calories, resting HR, sleep score, zones) are app-side estimates, labelled in UI; real band values replace them once sync works.

## Charts and analytics (Worker D, 2026-12-03)
- `:core:designsystem`: interactive bar/line charts (pinch-zoom, pan, day snapping, tap/drag tooltip, min/max/avg, previous-period overlay, adaptive labels, data-table view, LTTB downsampling, `drawWithCache`), `RangeChips`, `CustomRangeDialog` (DateRangePicker), `ActivityCalendar`, `RouteCanvas`.
- `:feature:health`: ranges Today/Yesterday/7/30/90/Custom plus Day/Week/Month/Year; `Metric.DISTANCE` (estimated); DST-correct local-day aggregation (UTC quarter-hour buckets regrouped per `ZoneId`, fixes the fixed-offset bug); LRU cache per range; metrics without data show a reason, never zeros.
- `:feature:analytics` (new): routes `analytics`, `analytics:records|goals|calendar|search|workouts|workout-stats|workout:<id>`; mount with `AnalyticsDestination` (route, repo, env, onNavigate, onBack, routes). Route UI and GPX/TCX stay hidden until a `RouteSource` supplies data (default `NoRouteSource`).
- Perf (JVM, 1.05M minute samples per metric, 2 years): aggregation 7/30/90 days / 2 years = 0.5/0.3/0.7/3.9 ms (steps), shaping 5-9 ms, LTTB 1.05M to 1000 points 7.8 ms, regroup 70k buckets 2.7 ms. All far below the 200 ms target (VERIFIED: `feature/health/build/reports/perf.txt`).
- Tests: health 38, analytics 26, designsystem chart math 14, all pass; `test assembleOfflineDebug` passes. Screenshots in `docs/screenshots/charts/{light,dark}`.
- Open: sample tables lack a `timestampMs`-only index (schema change, Worker C/PM); band sleep-stage and sport numbering still UNKNOWN; no per-sample pace/GPS, so splits are not shown; goals come from `UserProfile` (TODO for a preference interface); old BarChart/LineChart not yet removed.

## Milestone 0.4.0 — major development upgrade (2026-12-03)
- Merged: Worker A (shell, adaptive layout, theme, dashboard customisation, privacy centre), Worker C (BLE connection
  manager, backoff/timeouts, sync queue, devices, diagnostics, notifications settings, DB v3), Worker D (interactive
  charts, ranges, analytics, workouts, exports), Worker E (security audit + fixes). PM: wiring, analytics entry points
  (Me → Insights, Workout → History), DB v4 time indices (query up to 39x faster, measured), tooltip and heart-rate
  headline fixes, plain-export warning (SEC-12), version 0.4.0 (code 4).
- 361 tests / 0 failures. Offline APK still has no INTERNET.
- Deliverable: `release/OpenBand-0.4.0-offline-debug.apk` (debug-signed; no release key exists, none invented),
  `release/README.md` (build report, SHA-256, install), docs: SECURITY_AUDIT, PRIVACY_VERIFICATION, PERFORMANCE_REPORT,
  RELEASE_NOTES, ROADMAP, KNOWN_LIMITATIONS, TEST_RESULTS.
- Not verified: real device install/run (no device/KVM), anything involving the band.
- Next: user tests the APK; HCI snoop capture to unblock band sync (ROADMAP.md).

## Milestone 0.5.0 — Smart Band 10/11 discovery (2026-12-04)
- Workers: public research (docs/REA/BAND10_11_PUBLIC_RESEARCH.md) and static REA of Mi Fitness discovery
  (docs/REA/FEATURE_INVESTIGATION/DEVICE_DISCOVERY.md: no scan filter, MiBeacon 0xFE95 service-data product id).
- Root causes and fix: docs/BAND10_11_COMPATIBILITY.md. Unfiltered BLE scan (extended advertising where supported) and
  Bluetooth Classic inquiry, `BandCatalog`/`BandIdentifier`/`MiBeacon`/`DiscoveryAggregator`, new Add device UI.
- 396 tests / 0 failures; release/OpenBand-0.5.0-offline-debug.apk.
- Blocked: hardware confirmation, Band 10/11 product ids, Band 11 transport, authentication key or local bind.

## Milestone 0.6.0 — Xiaomi account question, user-held band key (2026-12-04)
- Investigated in-app Xiaomi sign-in: the band key comes from Xiaomi's private Mi Fitness API (`bind/ecdh`,
  `user/get_bindkey`, VERIFIED in REA); public OAuth tokens don't reach it; the only route is impersonating Mi Fitness's
  client — rejected (CLAUDE.md). Write-up: `docs/XIAOMI_ACCOUNT_AUTH.md`.
- Built: user-entered key (`AuthKeyInput`), Keystore AES-GCM vault (`BandKeyVault`), device-screen section, delete on
  Remove key / Forget. Key not used yet; no "authenticated" state exists.
- 420 tests / 0 failures; release/OpenBand-0.6.0-offline-debug.apk (SHA-256 be897745…f76d).
- Blocked on: one HCI snoop log (verifyMode, bind layout, KDF), and a real band for testing.

## Milestone 0.7.0 — Band 10 capture analysed (2026-12-04)
- User HCI snoop log (Band 10, fw 3.2.7): SPP 0x1101 / RFCOMM ch 5, A5A5 + CRC-16/ARC framing VERIFIED (184/184);
  server-assisted bind (bind/hello, bind/ecdh, bind/bind) OBSERVED; local reconnect auth OBSERVED; BLE GATT with
  standard Battery/Device Info services VERIFIED. Report: `docs/REA/CAPTURES/BAND10_CAPTURE_2026-12-04.md` (raw log not committed).
- Built: read-only standard battery/model/firmware read on connect; capture conformance tests; Band 10 catalogue update.
- 428 tests / 0 failures; release/OpenBand-0.7.0-offline-debug.apk (SHA-256 3c5d5405…6d1a).
- Next: user test of the battery read; Band 11 capture; RFCOMM link + key-check handshake with the user's own key.
