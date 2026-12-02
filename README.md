# OpenBand

Independent, privacy-first, local-first companion app for Xiaomi miwear-V2 smart bands (target: Smart Band 11).
No account, no ads, no analytics, no telemetry. Original code only; protocol facts come from the evidence in `docs/REA/`.

**Status: pre-alpha, read-only, not yet tested on a band.** The app can scan for bands, connect once to list
which GATT characteristics (0x50, 0x5E, 0x5F) exist, show a privacy dashboard, and export or delete its own
(encrypted) database. It writes nothing to a band and enables no notifications.

## Build

Requirements: JDK 17+ (built with 21), Android SDK platform 35 and build-tools 35.0.0 (`local.properties` with `sdk.dir=...`).

```
./gradlew test assembleOfflineDebug assembleOnlineDebug
```

APKs: `app/build/outputs/apk/{offline,online}/debug/`.

## Backup

Settings -> "Backup & restore": encrypted `.obk` files (PBKDF2-HMAC-SHA256 310k iterations + AES-256-GCM), saved where you choose
(Storage Access Framework), restored with the same password in one all-or-nothing transaction. Optional automatic backups
(off by default; daily/weekly, keep last N, WorkManager, battery-not-low only) to a folder you pick. Nothing is uploaded;
Android cloud backup stays disabled. A lost password means an unrecoverable backup. Format: `docs/BACKUP_FORMAT.md`.

## Flavors

| Flavor | applicationId | INTERNET permission | Network code |
|---|---|---|---|
| `offline` | `org.openband.companion` | none (the OS blocks all traffic) | not in the dependency graph |
| `online` | `org.openband.companion.online` | yes | `:core:network` gateway, mode OFFLINE by default, every attempt logged |

The application id is a placeholder.

## Modules

See `docs/ARCHITECTURE.md`. `:core:protocol` and `:core:security` are pure Kotlin/JVM with unit tests
(RFC 5869, RFC 3610, NIST SP 800-38C, RFC 5903 vectors). CRC16 is an interface only: the real algorithm is UNKNOWN.

## Versions

AGP 8.13.2, Gradle 8.14.3, Kotlin 2.2.21, KSP 2.2.21-2.0.5, Compose BOM 2025.09.01, Room 2.7.2,
SQLCipher for Android 4.9.0, BouncyCastle 1.82, compile/target SDK 35, min SDK 26.
