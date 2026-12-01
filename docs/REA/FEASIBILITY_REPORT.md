# Initial technical feasibility report

Date: 2026-12-01 · Reference: Mi Fitness `com.xiaomi.wearable` 9.8.348i (SHA-256 `42958d45…c2a33`) · Target: Xiaomi Smart Band 11
Basis: **static REA analysis only.** No phone, band or network traffic has been observed yet. Labels: VERIFIED (in code), INFERRED, UNKNOWN, BLOCKED.

Detail reports: [AUTH_AND_PAIRING](AUTH_AND_PAIRING.md) · [BLE_PROTOCOL](BLE_PROTOCOL.md) · [DEPENDENCY_MAP](DEPENDENCY_MAP.md) · [NETWORK_ANALYSIS](NETWORK_ANALYSIS.md) · [PERMISSION_AUDIT](PERMISSION_AUDIT.md) · feature tracing in [FEATURE_INVESTIGATION/](FEATURE_INVESTIGATION/) (in progress)

## Bottom line
A local-first replacement is **technically feasible for the Bluetooth side**. The transport, framing, protobuf command layer and session crypto are all standard primitives implemented in Java (VERIFIED).
**One unknown decides how account-free it can be:** the bind mode the Band 11 reports during pairing (`verifyMode`).
- **Mode 2, local bind:** the phone and band agree a key by ECDH on the device. A replacement can pair with **no account and no internet**.
- **Mode 1, PSK bind:** the band's key is held on Xiaomi's server and is only released to a logged-in account (`bind/ecdh`).
  A first pairing then needs one legitimate online step with the user's own account, after which everything can run offline with the stored key.
  We will not bypass this.

Resolving that is the **first hardware task**: a read-only Bluetooth HCI snoop log while the official app pairs the band.

## Answers

### What does Mi Fitness actually do internally?
It is a very large app: 47.7k classes, 396 activities and 102 permissions (VERIFIED). Around a wearable core (`com.xiaomi.fit.*`) it bundles:
- several device stacks: Xiaomi "miwear" V1/V2, Huami/Amazfit, Mi Home (`miio`), Google Wear companion and Polar;
- a React Native plugin platform (667 asset files);
- the Amazon Alexa SDK;
- Mapbox and AMap maps;
- NFC payments (Mi Pay, Alipay and secure-element tooling);
- Xiaomi continuity/cross-device services;
- native health algorithms for sleep, ECG, GPS and TensorFlow Lite.

All app functions are gated on a Xiaomi account login. Pairing will not even start without one (`AccountManager.isLogin` check in `AddDeviceActivity` and `ScanDeviceViewModel`, VERIFIED).

### Which features are local?
Session crypto, BLE framing, health-file parsing (`FitnessDataProcessor` and `FitnessDataParser`, in Java) and display of synced history are local (VERIFIED). The sleep, ECG and GPS post-processing algorithms run locally, but in proprietary native libraries we cannot reuse (VERIFIED that the libraries exist; INFERRED that they are used for the band). The per-feature breakdown is still in progress.

### Which features communicate over Bluetooth?
Service `0xFE95`, characteristics `0x50`–`0x5F` (VERIFIED). The V2 transport multiplexes these channels: protobuf commands, bulk transfer, voice, sensor, fitness files, OTA, network proxy and research (VERIFIED). The top-level protobuf has 23 command types covering:
- system/device info;
- watch face;
- notifications;
- health;
- weather;
- alarms;
- and others.

The type labels are INFERRED from the classes that call them. Health history is pulled from the band as files: list ids → request file → chunked transfer → CRC32 → acknowledge (VERIFIED).

### Which features require an account?
In the original app, all of them (VERIFIED). Technically, only the **PSK first-bind** truly needs the server, because that is where the key is held (VERIFIED code path; UNKNOWN whether Band 11 uses it). Cloud sync, the watch-face store, firmware downloads and possibly weather are account/cloud features (INFERRED, being traced).

### Which features depend on Xiaomi cloud services?
| Feature | Status |
|---|---|
| Login (`account.xiaomi.com`) | VERIFIED |
| Device binding record and key escrow (`api.io.mi.com`, `hlth.io.mi.com`: `bind/*`, `user/get_bindkey`) | VERIFIED |
| Health-data cloud sync | INFERRED; the upload API is not visible as plain paths |
| Firmware and watch-face CDN (`*.fds.api.mi-img.com`) | INFERRED |
| Weather source | UNKNOWN |
| H5 pages (`watch.iot.mi.com`) | VERIFIED |

### Which services are advertising or telemetry?
- Firebase Analytics and AppMeasurement. It is enabled after the privacy consent and sends gender, BMI, age, language and wearable model.
- Xiaomi OneTrack.
- Mi Push and FCM.
- Mapbox telemetry.
- Wear-companion usage metrics.
- Device-log upload to FDS (`LogWork`).
- Identifier collection (GAID, OAID, Android ID, and IMEI/serial/MAC through the Alipay UTDID and OneTrack libraries).

No ad-network SDK, AppsFlyer, Adjust, Crashlytics or Sentry was found (VERIFIED by package search). None of these are needed by the replacement.

### What can be reproduced independently?
Subject to the Band 11 using the V2 path (INFERRED):
- discovery;
- connection and V2 framing;
- authentication after a key exists;
- device info and battery;
- time sync;
- notification forwarding;
- alarms, DND and display settings;
- find device / find phone;
- weather push (using our own optional data source);
- health-file sync and parsing for steps, HR, SpO2, stress, sleep stages and workouts as reported by the band;
- local storage, export and backup.

### What requires additional BLE reverse engineering?
- Leaf protobuf field schemas for each command;
- the CRC16 polynomial and seed;
- the L1 start handshake;
- the `0x0050` version payload;
- the bind-info message fields;
- band-initiated event ids;
- the sport-type table;
- the binary layout of each health-file type;
- which channel carries firmware and watch-face data;
- Band 11-specific branches. There is no Band 11 model identifier in 9.8.348i, so it may need a newer APK.

### What cannot currently be reproduced?
| Item | Status | Reason |
|---|---|---|
| Account-free **first pairing** if Band 11 is PSK mode | BLOCKED by design | The key is server-held; no bypass. |
| Xiaomi's proprietary sleep/ECG/GPS algorithms | Not reused | Show the band's own results; write our own trend logic. |
| Watch-face store and firmware downloads | Cloud content | Could be optional-online later, subject to terms. |
| Firmware updates | Deferred | No firmware writes during initial development. |
| Mi Pay/NFC, Alexa, Xiaomi continuity | Out of scope | |

### What tools and models are needed?
- **Have:** REA 7.0.0 with the JADX and apktool providers, apksigner, and Opus/Sonnet workers.
- **Missing:** physical access. Either a computer with ADB attached to the phone (Remote Control or local Claude Code), or the user capturing an HCI snoop log on the phone (Developer options → "Enable Bluetooth HCI snoop log", then a bug report) and uploading it to a draft release. REA's `inspect_pcap_capture`/`inspect_packet_capture` need `tshark` installed here to read it.
- **Useful prior art:** Gadgetbridge, an open-source Android app, publicly supports several Xiaomi protobuf-protocol devices (INFERRED from public knowledge; not yet checked). It is AGPL, so it can be used as a protocol reference, but no code is copied unless the project chooses AGPL.

### Recommended architecture
Kotlin + Jetpack Compose + Material 3, minSdk 26, offline by default:
```
app/                     navigation, DI, privacy dashboard
core/bluetooth/          GATT client, V2 L1 framing (ACK/seq/CRC), L2 channel mux, reconnection
core/protocol/           our own .proto definitions written from evidence; command codecs per feature
core/security/           ECDH P-256 local bind, HMAC-SHA256 KDF, AES-CCM session; Android Keystore-wrapped key storage
core/database/           Room (SQLCipher or Keystore-encrypted fields) — samples, sleep, workouts, devices
core/network/            single gateway; OFF by default; per-feature allowlist (weather, optional key import)
core/privacy/            network-mode state, audit log of every outbound request
feature/{dashboard,devices,health,sleep,workouts,notifications,watchfaces,settings,backup}
```
- Key import path for PSK-mode bands: an explicit, user-initiated, one-time online step using the user's own Xiaomi account. It is isolated in `core/network` and can be removed after use.
- No Firebase, OneTrack, push, maps telemetry or analytics libraries. The permissions requested will be a small subset of the W/O lists in PERMISSION_AUDIT.

## Next steps
1. **Hardware evidence (needs the user):** HCI snoop capture of the official app (a) pairing and (b) a normal sync, which resolves `verifyMode`, the handshake and the field layouts. Also the band's firmware version.
2. Finish feature tracing and the compatibility matrix (worker running).
3. Check whether a newer Mi Fitness (9.9.x) adds Band 11-specific code, and compare versions with REA.
4. Then Milestone 5 (architecture approval) → 6 (MVP: scan, connect, read-only device info/battery).
