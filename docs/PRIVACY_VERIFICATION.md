# OpenBand privacy verification

Date: 2026-12-03. Method: static inspection of built APKs and sources (see SECURITY_AUDIT.md). This document records
**evidence**, not a guarantee. Artifacts: `app-offline-release-unsigned.apk` (offline), `app-online-debug.apk` (online).

## 1. Offline guarantee: no network permission

`aapt2 dump permissions app-offline-release-unsigned.apk` (identical list for `app-offline-debug`):

```
package: org.openband.companion
uses-permission: name='android.permission.BLUETOOTH_SCAN' usesPermissionFlags='neverForLocation'
uses-permission: name='android.permission.BLUETOOTH_CONNECT'
uses-permission: name='android.permission.BLUETOOTH' maxSdkVersion='30'
uses-permission: name='android.permission.BLUETOOTH_ADMIN' maxSdkVersion='30'
uses-permission: name='android.permission.ACCESS_FINE_LOCATION' maxSdkVersion='30'
uses-permission: name='android.permission.READ_PHONE_STATE'
uses-permission: name='android.permission.WAKE_LOCK'
uses-permission: name='android.permission.ACCESS_NETWORK_STATE'
uses-permission: name='android.permission.RECEIVE_BOOT_COMPLETED'
uses-permission: name='android.permission.FOREGROUND_SERVICE'
permission: org.openband.companion.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION   (androidx.core, signature-level, own package)
```

There is **no `android.permission.INTERNET`** in the offline flavor (VERIFIED). The online flavor adds exactly
`android.permission.INTERNET` (`app/src/online/AndroidManifest.xml`) and nothing else. `ManifestPolicyTest` fails the
build if INTERNET appears in the main manifest.

Without INTERNET, Android denies socket creation to the app's UID, so even a bug or a library could not send data off
the device over IP. (It does not constrain Bluetooth, nor other apps the user chooses to share an export with.)

| Permission | Justification | Evidence of use |
|---|---|---|
| BLUETOOTH_SCAN (neverForLocation) | find the user's band | `BandScanner` |
| BLUETOOTH_CONNECT | connect and read from the paired band | `AndroidBandLink` |
| BLUETOOTH, BLUETOOTH_ADMIN (max API 30) | same, Android 11 and older | |
| ACCESS_FINE_LOCATION (max API 30) | required by Android 11 and older for BLE scan; not used for location | `BlePermissions` |
| READ_PHONE_STATE | optional, requested at runtime only when "Incoming call alerts" is switched on; learns that a call rings, no numbers/contacts | `NotificationsRoute` |
| WAKE_LOCK, RECEIVE_BOOT_COMPLETED, FOREGROUND_SERVICE, ACCESS_NETWORK_STATE | added by WorkManager (scheduled backups); no network access | merged manifest |
| Notification access (not a manifest permission) | user enables in system settings; see section 5 | `OpenBandNotificationListener` |

Compared with the original app's audit (`docs/REA/PERMISSION_AUDIT.md`): no location (API 31+), contacts, SMS, storage,
camera, microphone, accounts or `QUERY_ALL_PACKAGES`.

## 2. Dependency tree: no telemetry

`./gradlew :app:dependencies --configuration offlineReleaseRuntimeClasspath`: 137 coordinates, all AndroidX,
Kotlin/JetBrains, `net.zetetic:sqlcipher-android:4.9.0` and `com.squareup.okio:okio:3.4.0` (DataStore transitive).
The online classpath is the same plus `:core:network` (in-repo, `HttpURLConnection` only).
A case-insensitive search of the online tree for `firebase|crashlytics|analytics|sentry|play-services|gms|mixpanel|amplitude|datadog|bugsnag|okhttp|retrofit|ktor|coil|glide` returned **0 matches**.
No analytics, crash reporting, ad, push or HTTP-client libraries are present.

## 3. URL string scan

Method: `strings -n 8 classes*.dex | grep -oE 'https?://...'` and `strings` over the native libraries.

Offline release (all 6 URLs are comments/diagnostic text inside libraries, none is an endpoint):

| String | Origin | Reachable? |
|---|---|---|
| `http://schemas.android.com/apk/res/android` | XML namespace | not a network target |
| `https://developer.android.com/training/articles/direct-boot` | AndroidX (room/work) message | text only |
| `https://goo.gle/compose-feedback` | Compose error message | text only |
| `https://issuetracker.google.com/...` (2) | AndroidX bug references in exception text | text only |
| `https://youtrack.jetbrains.com/issue/KT-55980` | Kotlin stdlib/coroutines message | text only |

Online debug adds more issue-tracker/YouTrack links of the same kind (13 distinct URLs in total, all issue references
or documentation text); no host in our own code. `libsqlcipher.so` contains the format string `http://%s` and clang
toolchain URLs in its `.comment`; these come from the SQLite/OpenSSL sources, SQLCipher contains no networking code.
`libandroidx.graphics.path.so` and `libdatastore_shared_counter.so` contain none. Our own sources contain no http(s)
literal other than test fixtures (`example.invalid`, loopback). **No telemetry endpoint exists in either flavor.**

## 4. Data flows

| Data | Where stored | Protection | Leaves the device? |
|---|---|---|---|
| Health samples (steps, HR, SpO2, stress, sleep, workouts), devices, settings | Room database `openband.db` | SQLCipher, random 32-byte key wrapped by non-exportable Android Keystore AES-GCM key; wrapped blob in `noBackupFilesDir` | No |
| UI preferences, network mode | DataStore `user_prefs`, `privacy_settings` | app-private storage; no secrets or health data | No |
| Privacy/network event log | memory only (200 entries) | host and short detail only; cleared at process end | No |
| Notification metadata (package, label, allow flag, last seen) and mute keywords | encrypted DB (`notification_app`, `app_setting`) | as above | No |
| Notification content (title/text) | memory only, only when mute keywords exist, never stored/logged | n/a | No (nothing is forwarded to the band) |
| Backups `.obk` | SAF location the user picks (manual) or folder the user grants (automatic) | PBKDF2-SHA256 310k, AES-256-GCM, header as AAD; auto-backup key Keystore-wrapped | Only where the user saves it |
| JSON / CSV exports | SAF location the user picks | **unencrypted** by design | Only where the user saves it |
| Band data (BLE) | read from the band into the DB | link is read-only; protocol weakness below | No (local Bluetooth radio only) |

What leaves the device:
* **Offline flavor: nothing over IP** (no INTERNET permission).
* **Online flavor: nothing today.** `FlavorExtras` constructs the gateway with `allowedFeatures = emptySet()`, so every
  request is refused and logged whatever the network mode. Any future feature must be registered explicitly, work in
  non-OFFLINE mode only, use https (ONLINE) and appears in the in-app Privacy Centre log (host only). Redirects are
  not followed, responses are capped at 8 MiB.

## 5. Notification listener data handling

Source: `OpenBandNotificationListener.kt`. The listener copies a few primitives (package, ongoing/silent/group flags),
reads title and text **only** if the user defined mute keywords, evaluates the filter in memory and discards the text.
Stored: package name, app label (<= 60 chars), allow flag, last-seen timestamp. Not stored or logged: title, text,
extras, sender, person data. No forwarding path to the band exists yet. The service is `exported=true` only because
the system must bind it; it requires `BIND_NOTIFICATION_LISTENER_SERVICE`, which only the system holds, and the user must
enable it in system settings.

## 6. Android cloud backup disabled

Merged manifest (offline release): `android:allowBackup="false"`, `android:fullBackupContent="false"`,
`android:dataExtractionRules="@xml/data_extraction_rules"` where every domain (`root`, `file`, `database`, `sharedpref`,
`external`) is excluded for both `cloud-backup` and `device-transfer`. The Keystore key never leaves the device and the
wrapped blobs are in `noBackupFilesDir`. Guarded by `ManifestPolicyTest`. Not verified on a device (`adb shell bmgr`
was unavailable).

## 7. Network policy (online flavor)

`network_security_config.xml`: cleartext forbidden for all hosts, system CAs only. The local-network mode therefore
supports https only until a per-host exception is added; this is a documented limitation (SEC-07).

## 8. Limitations

* No runtime traffic capture, no device was available: "nothing leaves the device" rests on the missing INTERNET
  permission, the dependency tree, the string scan and source review, not on observed packets.
* The band link inherits a weak vendor protocol (AES-CTR, IV equal to the key, no MAC; BLE_PROTOCOL.md section 9.3).
  A nearby attacker able to capture the radio traffic could learn plaintext relations and modify encrypted packets
  undetected; OpenBand cannot fix this and treats inbound data as untrusted.
* JSON/CSV exports are plaintext; a backup is only as strong as its password (8 characters minimum, PBKDF2 310k).
* Dependency review is from memory (no online CVE scan was possible).
* A rooted or compromised device, other apps with accessibility or screen-capture rights, and the Android Keystore
  implementation itself are outside the threat model. Only the three backup password dialogs are FLAG_SECURE; the
  health screens can appear in recents and screenshots.
* This is a static, pre-alpha review; it does not make the app "fully secure".
