# OpenBand security audit (static, pre-alpha)

Auditor: Worker E (security & privacy). Date: 2026-12-03. Status: first pass, **not** an independent or penetration audit.
Nothing here claims the app is "secure"; it records what was checked, what was fixed and what is still open.

## 1. Scope

In scope: the OpenBand Android sources in this repository (all Gradle modules), the three built artifacts
(`app-offline-debug`, `app-online-debug`, `app-offline-release-unsigned`), their merged manifests, dex strings,
native libraries and the resolved runtime dependency tree.

Out of scope: the Xiaomi band firmware, the original Mi Fitness app, the Android OS/Keystore implementation, any
real-device runtime test (no device or traffic capture was available), online CVE databases (the network could not
reach them).

## 2. Method

| Step | Command / source |
|---|---|
| Build | `./gradlew --offline assembleOfflineDebug assembleOnlineDebug assembleOfflineRelease` |
| Permissions | `aapt2 dump permissions <apk>` (outputs summarised in PRIVACY_VERIFICATION.md) |
| Manifest | `app/build/intermediates/merged_manifest/offlineRelease/.../AndroidManifest.xml` (every component reviewed) |
| Code review | grep + reading: `Log.`/println/printStackTrace, PendingIntent, WebView, FileProvider, Clipboard, exported, Intent extras, `HttpURLConnection`/`Socket`, preference keys |
| Crypto review | `BackupCrypto`, `BackupFormat`, `AutoBackupKeyStore`, `DatabasePassphrase`, `V2PacketCipher` |
| Strings | `strings` over `classes*.dex` and `lib/*/*.so` of the offline release and online debug APKs, URL regex |
| Dependencies | `./gradlew :app:dependencies --configuration {offline,online}ReleaseRuntimeClasspath` |
| Tests | `./gradlew test assembleOfflineDebug assembleOnlineDebug` |

Evidence labels follow CLAUDE.md. Everything in this file is VERIFIED against the artifacts/sources named unless marked otherwise.

## 3. Findings

Severity: Critical / High / Medium / Low / Info. Status: Fixed / Accepted / Open. No Critical or High issue was found in the app code.

| ID | Sev | Component | Description | Status | Evidence |
|---|---|---|---|---|---|
| SEC-01 | Medium | Band link (protocol, inherited) | The band's V2 encrypted channel is AES-128-CTR with IV equal to the key, fixed per session, no counter and no MAC. Keystream is reused for every packet in a direction, so XOR of ciphertexts leaks XOR of plaintexts, and ciphertext is bit-malleable. This is the **band's** design, reproduced only for interoperability; OpenBand cannot fix it. Mitigations in the app: read-only link (no write path), `InboundGuard` length bound, CRC drop, defensive parsing, no raw bytes logged. `core:security` is not yet wired into the app. | Accepted (inherited) | `docs/REA/BLE_PROTOCOL.md` section 9.3 and PM review; `core/security/.../V2PacketCipher.kt` KDoc |
| SEC-02 | Low | CSV export (`Csv.table`) | Text cells beginning with `= + - @ TAB CR` were written verbatim, so a device name such as `=HYPERLINK(...)` would execute in a spreadsheet (formula injection). | **Fixed**: `Csv.guardText` prefixes an apostrophe on string cells only; numbers (e.g. negative) stay numeric. | `core/database/.../DataVault.kt`, test `CsvTest.textCellsThatLookLikeFormulasAreNeutralised` |
| SEC-03 | Low | Backup password dialogs | Password entry could be captured by screenshots / screen recording / recents thumbnail. | **Fixed**: all three password dialogs use `DialogProperties(securePolicy = SecureOn)` (FLAG_SECURE on the dialog window). The rest of the app is not FLAG_SECURE (see SEC-15). | `feature/backup/.../BackupScreen.kt`, test `PasswordDialogSecurityTest` |
| SEC-04 | Low | Online flavor networking policy | No `network-security-config`. Cleartext is already off by default for targetSdk 35, but this relied on a platform default and user-installed CAs were trusted. | **Fixed**: `res/xml/network_security_config.xml` (base-config cleartext false, system CAs only) plus `usesCleartextTraffic="false"`, applied to both flavors. | `app/src/main/res/xml/network_security_config.xml`, `AndroidManifest.xml`, test `ManifestPolicyTest` |
| SEC-05 | Low | Release logging | Only `BleLog` logs, and it is disabled when `!BuildConfig.DEBUG`, but R8 kept the `Log.*` call sites and argument construction. | **Fixed**: `-assumenosideeffects` rule for `Log.v/d/i/w` in `app/proguard-rules.pro` (applies to the minified release build). Debug logs already redact addresses (last two octets) and print byte counts only. | `app/proguard-rules.pro`, `core/bluetooth/.../BleLog.kt` |
| SEC-06 | Low | `HttpUrlConnectionGateway` | Response body was read with an unbounded `readBytes()`; a hostile server could exhaust memory. | **Fixed**: 8 MiB cap (`maxResponseBytes`), result `Failure("ResponseTooLarge")`. | `core/network/.../NetworkGateway.kt`, test `oversizedResponseIsRejectedNotBuffered` |
| SEC-07 | Info | Network, LOCAL_NETWORK mode | With cleartext forbidden globally, LOCAL_NETWORK mode reaches https endpoints only. A per-host cleartext exception must be added explicitly when a feature needs plain http to a LAN device (NSC cannot express CIDR ranges). No feature uses this mode today. | Accepted (documented) | `network_security_config.xml` comment, `NetworkGateway.kt` KDoc |
| SEC-08 | Low | Backup restore | `readBounded` caps the file at 256 MiB + 64 KiB but buffers it fully in memory **before** authentication, then decrypts to another buffer, gunzips to a third, builds a `String` and decodes JSON. A very large file can cause OutOfMemoryError (crash, no data change: restore is transactional and happens after decode). Gzip bombs are bounded (256 MiB). | Open: lower the pre-auth cap (e.g. 64 MiB) or stream | `BackupViewModel.readBounded`, `BackupCrypto.gunzip`, `BackupFormat.MAX_PAYLOAD_BYTES` |
| SEC-09 | Low | Backup import validation | Header is validated (magic, version, KDF/cipher names, salt/nonce size, 310k to 10M iterations, length bounds, GCM tag over header as AAD) and `schemaVersion` newer than the app is refused. Payload decoding checks `format`/`version` but not value ranges (negative timestamps, huge lists). Only holders of the backup password can produce a payload that passes authentication, so impact is limited to self-inflicted bad data. | Accepted | `BackupCrypto.parseHeader/decrypt`, `BackupService.preview`, `DataVault.replaceAll` |
| SEC-10 | Low | `DatabasePassphrase` | Good: 32 random bytes, AES-256-GCM wrap by non-exportable Keystore key (alias `openband_db_wrap_v1`), blob in `noBackupFilesDir`, never logged, SQLCipher clears the passphrase after open. Gaps: StrongBox not requested; no `setUnlockedDeviceRequired`; blob written non-atomically; if the Keystore key disappears (device reset, key invalidation) `unwrap` throws and the app cannot open its database (availability, not confidentiality). | Open (hardening) | `core/database/.../DatabasePassphrase.kt` |
| SEC-11 | Info | `.obk` crypto | PBKDF2-HMAC-SHA256 at 310k (enforced minimum), AES-256-GCM, 12-byte random nonce per file, header bound as AAD, key bytes wiped (`DerivedKey.wipe`), password `PBEKeySpec` cleared. Auto-backup reuses one derived key (and salt) across files, each with a fresh random 96-bit nonce: safe for the <= 60 retained files; the derived key is stored Keystore-wrapped (`AutoBackupKeyStore`). Passwords are `String`s inside Compose state before conversion to `CharArray`, so they cannot be reliably zeroed (JVM limitation). | Accepted | `BackupCrypto.kt`, `AutoBackupKeyStore.kt`, `BackupScreen.kt` |
| SEC-12 | Low | JSON/CSV exports | Exports are written unencrypted to a SAF location chosen by the user. That is by design, but the UI shows no warning that the file is plain text health data. | **Fixed** (0.4.0): the Data screen states exports are unencrypted and points to Backup | `SettingsViewModel`, `DataVault.exportJson/exportCsvZip` |
| SEC-13 | Info | Manifest permissions | Library-added permissions present in **both** flavors: `WAKE_LOCK`, `ACCESS_NETWORK_STATE`, `RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE` (WorkManager). None grants network access. Removing them was not attempted because WorkManager's network-constraint tracker would throw a SecurityException if `ACCESS_NETWORK_STATE` is missing and a constraint is ever used. See PRIVACY_VERIFICATION.md for the per-permission justification. | Accepted | merged manifest, `aapt2 dump permissions` |
| SEC-14 | Info | Exported components | Offline release exports exactly: `MainActivity` (launcher, no extras parsed), `OpenBandNotificationListener` (protected by `BIND_NOTIFICATION_LISTENER_SERVICE`, system-only), WorkManager `SystemJobService` (`BIND_JOB_SERVICE`), `DiagnosticsReceiver` and `ProfileInstallReceiver` (both require `android.permission.DUMP`, i.e. adb shell only). `InitializationProvider` is `exported=false`; Room's `MultiInstanceInvalidationService` is `exported=false`. No `FileProvider`, WebView, PendingIntent, custom permissions, deep links, content providers of our own, or clipboard use. Runtime receivers use `RECEIVER_NOT_EXPORTED`. | Accepted | merged manifest; `grep -rn PendingIntent\|WebView\|FileProvider\|ClipboardManager` finds nothing |
| SEC-15 | Low | Recents / screenshots | The main activity is not FLAG_SECURE, so health screens appear in the recents thumbnail and can be screenshotted. A user-facing "hide in recents" setting is not implemented. | Open (optional feature) | `MainActivity` |
| SEC-16 | Info | Notification listener | Stores package name, app label (<= 60 chars), allow flag, last-seen time (encrypted DB). Title/text are read only when the user configured mute keywords, kept in memory for the filter decision, never stored or logged; nothing is forwarded. Mute keywords and app list live in `app_setting`/`notification_app`; keywords are included in JSON/CSV exports and backups (they are user configuration, but may be personal). The app list reveals installed apps. | Accepted | `OpenBandNotificationListener.kt`, `NotificationSettingsStore` |
| SEC-17 | Info | DataStore | `user_prefs` (theme, graph range, dashboard order/hidden) and `privacy_settings` (network mode). No secrets and no health data. | Accepted | `UserPreferences.kt`, `NetworkModeRepository.kt` |
| SEC-18 | Info | Build hygiene | `debuggable=true` only in debug variants (release manifest has none). `allowBackup=false`, `fullBackupContent=false`, data extraction rules exclude root/file/database/sharedpref/external for both cloud backup and device transfer. Release APK contains kotlinx-coroutines `DebugProbesKt.bin` (library resource, inert). Release signing is left to the user; the artifact audited was unsigned. | Accepted | merged manifests, `ManifestPolicyTest` |
| SEC-19 | Low | Gateway, `.local`/`.lan` hosts | `NetworkPolicy.isLocalHost` accepts `*.local`/`*.lan` names without resolving them, so a poisoned mDNS/DNS answer could point such a name at a public address (only reachable if a future feature enables LOCAL_NETWORK). | Open (before any LOCAL_NETWORK feature ships: resolve and re-check the address) | `NetworkGateway.kt` |
| SEC-20 | Info | Dependencies | See section 5. No telemetry/crash/analytics library; no HTTP client library; no known-CVE dependency identified from memory (not an online scan). | Accepted | dependency tree |

## 4. Review notes by area

### 4.1 Manifest and components
Source manifests are minimal (one activity). All other entries come from libraries (see SEC-14). `targetSdk` 35, so
`exported` is explicit on every component and Android 14 receiver rules apply. Intent handling: the only
`getParcelableExtra` is the system's CompanionDeviceManager result (`CompanionAssociation`), the only `startActivity`
calls are explicit system-settings intents. Navigation routes (`metric:`, `workout:`, `band:`) are internal Compose
routes, not intent-reachable. File access is via the Storage Access Framework only (`CreateDocument`, `OpenDocument`,
`OpenDocumentTree`, persistable URI permissions released on change); the app's own files are `noBackupFilesDir`
(wrapped keys) and the SQLCipher database.

### 4.2 Local data
See SEC-09 to SEC-12, SEC-16, SEC-17. DataStore holds only UI preferences and the network mode.

### 4.3 Network
Offline flavor: no INTERNET permission (aapt2) and no `core:network` module (dependency tree). Online flavor: INTERNET
is declared, the only code that opens connections is `HttpUrlConnectionGateway`
(`grep -rn "openConnection\|HttpURLConnection\|Socket("` outside it: no matches), which refuses everything when the mode
is OFFLINE (default), requires an allowlisted feature tag, https in ONLINE mode, no redirects, host-only logging.
The allowlist in `FlavorExtras.kt` is currently empty of real features (see PRIVACY_VERIFICATION.md). No analytics.

### 4.4 Bluetooth
`BandLink` is read-only by construction (no write, no notification subscription writes); `InboundGuard` bounds every
inbound array (1 to 512 bytes; version value 3 to 32 bytes); the L1 CRC-16/ARC check drops mismatching frames in
`:core:protocol`; `BleLog` is off in release and redacts addresses; connection state is an in-process `StateFlow`, not
broadcast or exposed through any exported component. Android's own GATT visibility to other apps is outside the app's control.

### 4.5 Not done / limits
No dynamic testing on a device, no traffic capture, no fuzzing of the parsers, no review of Compose UI string content
for personal data, no check of the Gradle wrapper/plugin supply chain beyond reading the dependency tree.

## 5. Dependencies

Resolved from `offlineReleaseRuntimeClasspath` (137 coordinates; the online classpath adds only `:core:network`).
Everything except the items below is AndroidX / Kotlin / JetBrains. **This is a list from memory of public advisories
up to my knowledge cutoff, not an online CVE scan.**

| Library | Version | Note |
|---|---|---|
| net.zetetic:sqlcipher-android | 4.9.0 | Encrypted DB engine; no known advisory recalled for 4.9.0 |
| androidx.room (runtime/ktx) | 2.7.2 | |
| androidx.work:work-runtime(-ktx) | 2.10.2 | adds the exported components in SEC-14 |
| androidx.datastore (preferences) | 1.1.7 | |
| androidx.compose (ui, foundation, runtime) | 1.9.2 | |
| androidx.compose.material3 / window-size-class | 1.4.0 | |
| androidx.compose.material:material-icons-core / extended | 1.7.8 | extended is pulled in by `:core:designsystem` (`api`) |
| androidx.activity | 1.10.1 | |
| androidx.core / core-ktx | 1.16.0 | |
| androidx.core:core-splashscreen | 1.0.1 | |
| androidx.lifecycle (runtime) | 2.9.4 | |
| androidx.emoji2 / startup / profileinstaller | 1.4.0 / 1.1.1 / 1.4.0 | |
| org.jetbrains.kotlin:kotlin-stdlib | 2.2.21 | |
| org.jetbrains.kotlinx:kotlinx-serialization-json | 1.9.0 | |
| com.squareup.okio:okio | 3.4.0 | transitive of DataStore; no network use |

Absent (grep of the tree): Firebase, Crashlytics, Play services, Google analytics, Sentry, OkHttp, Retrofit, Ktor, Coil, Glide.

Unused dependencies: `material-icons-extended` is declared but the debug APKs are about 40 MB versus 21.5 MB for the
minified release: R8 strips unused icon classes, so its size impact on the release APK is small, while it adds
several MB of classes (hundreds of thousands of methods before shrinking) to debug builds and build time. It was
**not removed or measured in isolation** (designsystem and icons are another worker's area); replacing it by
vector drawables for the icons actually used is a possible later cleanup, not a security issue.

## 6. Fixes made in this pass

| File | Change |
|---|---|
| `core/database/.../DataVault.kt` | `Csv.guardText` formula-injection guard on string cells |
| `feature/backup/.../BackupScreen.kt` | `PasswordDialogProperties` (FLAG_SECURE) on all password dialogs |
| `app/src/main/res/xml/network_security_config.xml`, `app/src/main/AndroidManifest.xml` | cleartext off, system CAs only, explicit `usesCleartextTraffic=false` |
| `app/proguard-rules.pro` | strip `Log.v/d/i/w` in release |
| `core/network/.../NetworkGateway.kt` | 8 MiB response cap |
| Tests | `CsvTest` (+1), `NetworkGatewayTest` (+1), `ManifestPolicyTest` (4, new), `PasswordDialogSecurityTest` (new) |

## 7. Open items (suggested order)

1. SEC-08 lower pre-auth restore size cap / stream decryption.
2. SEC-12 warning text on the unencrypted JSON/CSV exports.
3. SEC-10 StrongBox-with-fallback, atomic key-blob write, graceful "key lost" recovery screen.
4. SEC-19 and SEC-07 before any LOCAL_NETWORK feature ships.
5. SEC-15 optional "hide app content in recents" (FLAG_SECURE on the activity).
6. SEC-01 stays a protocol limitation; revisit if the band ever offers a newer session cipher.
