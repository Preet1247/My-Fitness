# Test results

## Baseline before the 0.4 upgrade (2026-12-03, commit 2994e36)
| Item | Value |
|---|---|
| Build `./gradlew test assembleOfflineDebug` | PASS, 83 s (warm Gradle cache, 4 vCPU) |
| JVM unit + screenshot tests | 204 executed (all variants), 0 failures |
| Debug APK (offline) | 39.9 MB, dex 64.9 MB uncompressed (debug, no R8) |
| Version | 0.1.0-pre-alpha (code 1), applicationId `org.openband.companion` |
| Kotlin main sources | ~7,990 lines, 15 modules |
| Release signing config | none (by design: user-owned key, never committed) |
| Device/emulator testing | not possible here: no KVM in the container; no phone attached |
| Band testing | BLOCKED: user has no band at hand; protocol command layer unverified |

## 0.4.0 release build (2026-12-03)
| Item | Value |
|---|---|
| `./gradlew test assembleOfflineDebug assembleOnlineDebug assembleOfflineRelease` | PASS, 231 s (warm cache, 4 vCPU) |
| Final `./gradlew test assembleOfflineDebug` | PASS, 55 s |
| Tests | 361 distinct (628 executions across debug/release variants), **0 failures, 0 skipped** |
| New this release | DB migration 3→4 with query-plan check; CSV injection; network gateway size cap; manifest policy (no INTERNET in offline, cleartext off, allowBackup off); password dialogs FLAG_SECURE; connection state machine/backoff; sync queue dedupe; notification filter; chart math, DST aggregation, analytics logic; screenshot tests (light/dark/small/tablet/font 1.5) |
| `aapt2 dump badging` offline debug | `org.openband.companion` 0.4.0 (4); permissions: BLUETOOTH_SCAN (neverForLocation), BLUETOOTH_CONNECT, BLUETOOTH/BLUETOOTH_ADMIN/ACCESS_FINE_LOCATION (maxSdk 30), READ_PHONE_STATE, WAKE_LOCK, ACCESS_NETWORK_STATE, RECEIVE_BOOT_COMPLETED, FOREGROUND_SERVICE, own DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION. **No INTERNET.** |
| `aapt2` online debug | `org.openband.companion.online`, same list **plus INTERNET** (gateway OFF by default, empty allowlist) |
| `apksigner verify` | offline debug: v2 signature verifies (debug key, cert SHA-256 `599de83e…2960`, same as 0.3 → in-place update works) |
| Release (R8) build | builds, 21.8 MB unsigned; not shipped (no signing config) |
| Screenshot review (PM) | found and fixed: chart tooltip covering y-axis labels; heart-rate range headline showed resting estimate above a daily-average chart |
| Device / emulator | NOT RUN: no KVM, no attached phone. User to verify install and UI on their phone |
| Band | BLOCKED: no band at hand; sync/auth disabled |

## 0.5.0 Band 10/11 discovery (2026-12-04)
| Item | Value |
|---|---|
| `./gradlew test assembleOfflineDebug assembleOnlineDebug assembleOfflineRelease` | PASS, 168 s |
| Tests | 396 distinct (692 executions), **0 failures** |
| New | `DiscoveryTest` (24: Band 10/11 name, Classic, confidence, no cross-match, generic fallback, non-bands, MiBeacon decode, product-id match, no invented ids, de-dup, scan-response merge, dual-mode, stale, sort, rate limit, catalogue honesty, address masking); `DevicesViewModelTest` (5: listing, auto-stop message, permission error, throttle, rescan); 6 new device screenshots |
| `aapt2` offline debug | 0.5.0 (5); permissions unchanged from 0.4.0; **no INTERNET** |
| `apksigner` | v2 verifies, same debug cert as 0.3/0.4 |
| Android versions | Code paths for API 26-35 compile and are unit-tested; NOT run on any device (no emulator/KVM, no phone attached) |
| Hardware | NOT TESTED: no Band 10/11 available. Fake advertisements in tests verify app logic only |
