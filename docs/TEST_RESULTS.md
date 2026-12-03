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
