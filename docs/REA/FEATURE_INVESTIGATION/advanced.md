# Feature investigation: advanced (firmware update, cloud sync, faces download, export, third-party health)

Static only. Labels as in device_management.md.

## 1. Firmware update (OTA)
- Check: `com.mi.fitness.checkupdate.net.CheckupdateService` with `getLatestVersion`, `checkHMUpgrade`, `reportDeviceInfo` (VERIFIED, REA ev_260646664fd855f2695917e0ae32402fcb569e939507429c4dbde0283f8dc4fd). Retrofit path seen in dex: `/v2/device/latest_ver` (VERIFIED string; link INFERRED). The response type `OtaUpgradeResult` / `LatestVersion` carries the image URL (field names UNKNOWN; not decompiled). Host: UNKNOWN (region-routed `*.hlth.io.mi.com` / `api.io.mi.com`, NETWORK_ANALYSIS s2/s5); download bucket candidates `cdn.cnbj*.fds.api.mi-img.com` (INFERRED).
- Download/execute: `com.mi.fitness.checkupdate.ota.OtaExecutor`, `GeneralOtaExecutor`, `HyOtaExecutor`, `SilentUpgradeManager`; also `com.xiaomi.fitness.research.upgrade.AppDownloader` (BLE_PROTOCOL s6, NETWORK_ANALYSIS s4).
- BLE: 2/4 notify force upgrade (`DeviceSender#notifyForceUpgrade`, payload kgg), 2/5 prepare OTA (`DeviceSender#prepareOta`, payload wgg), 22/1 mass control for silent upgrade (`SilentUpgradeExtKt#massControl`), image bytes on OTA task 0x69 (L2 ch 6) or mass channel 0x68, 4096-byte segments (`MassDataDispatcher`) (all OBSERVED/VERIFIED per BLE_PROTOCOL). Which route a Band 11 uses: UNKNOWN. `libbsdiffpatch` suggests differential images (INFERRED).
- Integrity/signature check on phone or band: UNKNOWN; **BLOCKED** from reproduction for writes (CLAUDE.md: no write until read verified; no signature bypass).
- Verdict: **Xiaomi-cloud-required** (firmware discovery and files); BLE transfer itself needs no account (INFERRED).

## 2. Cloud data sync
- Health data upload: concrete API not visible (UNKNOWN); hosts `hlth.io.mi.com`, `region.hlth.io.mi.com`; paths `/healthapp...`, `/fitness_summary`, `/fitness` appear as strings; Room table `fds_data_id` (VERIFIED strings) suggests FDS object ids per record. Retrofit stack `com.xiaomi.fitness.sync.net.RetrofitFactory`, `SyncJobService`.
- Cloud also holds device list/bind (`/v2/home/*`, `/v2/user/device_list_page`), settings (`/device/setting_update`), user profile (`UserDatabase` table `user_info_profile`).
- Verdict: Xiaomi-cloud for backup/multi-device; **not** needed for on-phone data (INFERRED). Opt-out behaviour: UNKNOWN.

## 3. Watch-face downloads
Market UI `com.xiaomi.fitness.watch.face.market.*`, install via `FaceInstallBleImpl` (V1/V2/Huami variants), 4/4 pre-install. Download URLs from cloud store (host UNKNOWN). Local custom faces designed in app. See wearable_functions.md. Verdict: **Xiaomi-cloud-required** for store.

## 4. Data export
- Route export: `com.xiaomi.fitness.track.ExportTrackSupportTypeData` with `GPX`, `KML`, `TCX` inner classes; `ExportTrackSupportTypeDataKt` (VERIFIED class names via dex descriptors). Trigger UI: UNKNOWN. Output format of health records (CSV/JSON) not found; `/fitness/csv/*` strings are debug CSV paths (NETWORK_ANALYSIS). No general "export all health data" feature found (searched `ExportHealth|DataExport|exportData`: zero matches; INFERRED absent).
- Provider `permission:com.xiaomi.wearable.permission.health_provider` / `DEFAULT_READ_DATA` / `DEFAULT_WRITE_DATA` (manifest, VERIFIED): the app exposes a ContentProvider to other Xiaomi apps (provider class not traced).

## 5. Health Connect / Google Fit
- Health Connect: **no references** found in dex strings (grep `healthconnect|health.connect`: zero), no `android.permission.health.*` in manifest permissions dump (INFERRED absent).
- Google Fit: `com.xiaomi.fitness.access.GoogleFitAccessActivity`; strings `bindGoogleFit`, `unbindGoogleFit`, `GoogleFitBindRequestParamModel(authCode=...)`, `getGoogleFitBindStatus`, `processGoogleFitSchema`, `buildIntentUriToGoogleFitLoginPage` (VERIFIED). The OAuth authCode is sent to a Xiaomi server (string `/googlefit`), i.e. the sync to Google is server-to-server, not on phone (INFERRED). Verdict: Xiaomi-cloud-required.
- Third-party (Strava/Suunto-like) links via `/app/v1/resource/download`, `/third-oauth/v3/callback` (NETWORK_ANALYSIS s3), cloud-side.

## 6. Telemetry related to these features
OneTrack, Firebase, Mapbox telemetry, device-log upload (`UploadDeviceLogUtils`, 2/80) - see NETWORK_ANALYSIS; none required for features.

## 7. Open questions
1. Firmware JSON schema + signature verification. 2. Upload API for fitness records. 3. Whether any local export of steps/HR exists beyond GPX/KML/TCX. 4. Mass channel chunk/ack protocol.
