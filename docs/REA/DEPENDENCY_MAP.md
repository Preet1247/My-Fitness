# Dependency / SDK map — Mi Fitness 9.8.348i (com.xiaomi.wearable)

Status: static analysis only (Worker 4). Nothing was executed; nothing observed at runtime.
Labels: VERIFIED = seen in manifest/dex with citation; INFERRED = reasoned from static evidence; UNKNOWN = not determined.

## Method and sources
- Class inventory: own parser over the 11 `classes*.dex` class tables (90,953 distinct class descriptors; REA reports 47,681 top-level classes, the difference is nested/inner classes). Counts below are descriptor counts per package prefix. VERIFIED (reproducible via `search_android_classes`).
- Manifest: `aapt dump xmltree` of `AndroidManifest.xml` (661 name-bearing entries; 408 activities, 81 services, 49 receivers, 19 providers, 104 meta-data).
- Code reading: apktool smali decode of the APK in the session scratchpad (not committed). Obfuscated classes are cited by their smali name (e.g. `txb`).
- Application class: `com.xiaomi.fitness.FitnessApp` (Hilt). VERIFIED (manifest `android:name`).
- Manifest flags: `allowBackup=false`, `usesCleartextTraffic=true`, `networkSecurityConfig` present (res/xml not decoded). VERIFIED.

## Absent SDKs (searched, zero classes) — VERIFIED
Firebase Crashlytics, Firebase Perf/RemoteConfig, Facebook SDK (only `com.facebook.react*` = React Native, 612 classes), AppsFlyer, Adjust, Branch, Sentry, Tencent Bugly, Huawei HMS, Umeng, Baidu, Heytap/Vivo/Meizu push, `com.android.installreferrer` library, Microsoft AppCenter. No third-party ad SDK (`com.google.android.gms.ads` has only the 6 `ads.identifier` classes).

## SDK table
Category key: AN analytics, TEL telemetry, PUSH, CRASH, ADID identifier, PAY, MAP, VOICE, FUNC functional, ROM Xiaomi-ROM integration.

| SDK (package prefix, class count) | Purpose | Cat. | Init point | Replacement needs it? |
|---|---|---|---|---|
| `com.google.firebase.analytics` (26) + `com.google.android.gms.measurement` (326) + `gms.internal.measurement` (462) | Firebase Analytics / AppMeasurement | AN | Manifest provider `FirebaseInitProvider` (auto-init) + `AppMeasurementReceiver/Service/JobService`. Manifest meta-data `firebase_analytics_collection_enabled=false`, then app wrapper `FirebaseAnalytics` (default package, smali `FirebaseAnalytics.smali`) calls `setAnalyticsCollectionEnabled(true)` only when the privacy-agree preference (`RegionPreference.PRIVACY_AGREE`) is set; it logs events and sets user properties (gender, BMI, age, language, device_user, wearable_model/num/name) | NO — drop |
| `com.google.firebase.messaging` (94), `firebase.iid`, `firebase.installations` (70), `firebase.components` | FCM push + Firebase installation ID | PUSH | Manifest: `FirebaseMessagingService`, `FirebaseInstanceIdReceiver`, `ComponentDiscoveryService` (registrars: iid, messaging, analytics-connector, installations, datatransport) | NO (optional UnifiedPush later) |
| `com.google.android.datatransport` (39) | Google transport used by Firebase/Wear libs; CCT backend | TEL | Manifest `TransportBackendDiscovery`, `JobInfoSchedulerService`, `AlarmManagerSchedulerBroadcastReceiver` | NO |
| `com.google.android.libraries.wear.companion` (1,230) | Google Wear OS companion stack (pairing, calendar/contacts/time sync, eSIM, notifications, FCM for eSIM). Includes `DeviceUsageMetricsSyncWorker` (usage metrics to Google) | FUNC (Wear OS watches only) + TEL | ~25 manifest services/receivers/providers incl. `PersistentProcessProvider` (provider auto-init), `WearBootReceiver` | NO for a Xiaomi Smart Band (not Wear OS). Needed only if Wear OS watches were in scope |
| `com.google.android.gms.wearable` (565), `.location` (122), `.maps` (264), `.auth` (171), `.common` (612) | Play Services client stubs bundled in dex | FUNC | Referenced by Wear/Firebase libs; manifest `RevocationBoundService` | NO |
| `com.google.android.gms.ads.identifier` (6) | `AdvertisingIdClient` (GAID) | ADID | Used inside gms measurement (`measurement.internal.zzfb`); not called from app code | NO |
| `com.google.android.play.core.assetpacks` (17) | Play asset delivery | FUNC | Manifest `AssetPackExtractionService`, `ExtractionForegroundService` | NO |
| `com.xiaomi.onetrack` (228) | Xiaomi OneTrack analytics (events batched to Xiaomi tracking servers) | AN/TEL | No manifest provider. Created explicitly: `txb` (OneTrackHelper: builds `Configuration`, mode APP, exception catcher ON, activity auto-track OFF) and `com.xiaomi.accountsdk.account.stat.OneTrackStatImpl`; app facade `com.xiaomi.fitness.statistics.OnetrackImpl` (has `setPrivacyExperienceAccepted`). OneTrack itself checks a "user experience plan" flag before upload | NO — drop |
| `com.xiaomi.mipush` (27) + `com.xiaomi.push` (140) + `com.xiaomi.channel.commonutils` | Xiaomi Mi Push | PUSH | Manifest: `XMPushService`, `XMJobService` (both `:pushservice` process), `PushMessageHandler`, `MessageHandleService`, `NetworkStatusReceiver`, `PingReceiver`, provider `MIPushProvider`; SDK 5_1_5-G; registration in `com.xiaomi.mipush.sdk.b` | NO |
| `com.xiaomi.passport` (745), `com.xiaomi.accountsdk` (457), `com.xiaomi.account` (168), `com.xiaomi.accounts` | Xiaomi Account login/OAuth (`account.xiaomi.com`) | FUNC (auth) | Manifest `OwnAppXiaomiAccountAuthenticatorService`, `AppAccountExchangeService`, `PassportFileProvider` | YES if the cloud/account path is kept; NO for a fully local replacement (see UNKNOWN: band bind key may be cloud-issued, `user/get_bindkey` path) |
| `com.xiaomi.smarthome` (2,240), `com.smarthome.core`, `com.xiaomi.miot`, `com.miot.rn` | Mi Home / miot device framework (BLE bind, plugin RN host, `HostApiIO`, `DeviceApi`) | FUNC | `com.smarthome.core.SmartHomeSDK`, 10 `ProcessInitData$DataShareService*` services | Reference only (protocol knowledge); not a runtime dependency |
| `com.huami.bluetooth` (768), `com.xiaomi.hm` (1,274), `com.xiaomi.fit.device` | BLE stack and protobuf messages for the Huami lineage of bands/watches | FUNC | App code | Reference for protocol (Worker 1/2) |
| `no.nordicsemi.android.support.v18.scanner` (85) | BLE scanner/DFU helper | FUNC | Manifest `ScannerService`, `PendingIntentReceiver` | Possibly (open source, replaceable) |
| `com.mapbox.mapboxsdk` (251) + `com.mapbox.android.telemetry` (44) + `mapbox.core` | Map rendering (workout routes), Mapbox telemetry | MAP + TEL | Manifest provider `MapboxTelemetryInitProvider` (auto-init) + `MapboxTelemetryService`, `ErrorReporterJobIntentService`; app uses `MapboxUtilImpl`; GL SDK 9.7.0 (`assets/sdk_versions`) | Maps optional; use MapLibre/OSM without telemetry |
| `com.autonavi` (42) | AMap wearable bridge; offline map pack download via `restapi.amap.com` (`OfflineMapDownloadManager`) | MAP | Manifest `AMapWearableConnectService` | NO |
| `com.amazon.identity` (83), `com.banya.alexa4watch` (57), AVS native libs, `assets/AlexaClientSDKConfig.json` | Alexa on watch (LWA login + AVS) | VOICE | Manifest `ExpirationJobService`, `RefreshJobService` (`com.xiaomi.wearable.alexa.scheduler`); `AmazonApiService` | NO (optional feature) |
| `com.alipay` (256), `com.alipay.security`, `apmobilesecuritysdk`, `com.ta.utdid2` (28) | Alipay payment SDK + device-fingerprint "security" module (reads IMEI, MAC, serial; posts to its own report endpoints) | PAY + ADID | App/pay flows; no manifest provider | NO |
| `com.tencent.mm` (217) | WeChat login/share/pay | FUNC | Activities | NO |
| `com.mibi.sdk` (429), `com.mipay.sdk` (132), `com.miui.tsmclient*` (1,143+59), `com.tsmclient.smartcard`, `com.miui.sekeytool` | Mi Pay / NFC card & transit (SE) | PAY / ROM | Manifest `TSMProvider`, `TSMPublicProvider` | NO (optional NFC feature) |
| `com.xiaomi.mi_connect_service` (250), `com.xiaomi.continuity` (142), `com.xiaomi.idm` (224), `com.milink`, `com.miui.circulate`, `com.miui.headset`, `com.duokan.airkan` | Xiaomi cross-device (HyperConnect/continuity/cast) | ROM | Manifest provider `com.xiaomi.continuity.InitializationProvider` (auto-init), `AirkanService` | NO |
| `com.miui.bugreport.logprovider` | MIUI bug-report log provider (`DumpLogProvider`) | ROM/TEL | Manifest provider | NO |
| `com.facebook.react` (612), `com.horcrux.svg`, `swmansion.rnscreens`, `assets/plugin_rn_sdk` | React Native host for Xiaomi plugins | FUNC | Used by smarthome plugin host | NO |
| `com.polar.androidcommunications` (167) | Polar BLE HR-sensor protocol | FUNC | App code | Optional |
| `com.synapsor.operational_control_lib` (265), `cn.miao.health` (30), `com.zhzn.lib` (53; reads Android ID, `smali_classes11/com/zhzn/lib/e`) | Vendor libraries of unclear role | UNKNOWN | UNKNOWN | UNKNOWN — review before reuse |
| Open source: okhttp3 (327), retrofit2, rxjava, netty (582), coil, gson, protobuf (627), bouncycastle, joda/threeten, exoplayer2 (516), tensorflowlite, lottie, MMKV | Infrastructure | FUNC | n/a | Free to substitute |

## Initialisation points (summary) — VERIFIED from manifest
Auto-start before `Application.onCreate` via ContentProvider (relevant to privacy):
`FirebaseInitProvider`, `MapboxTelemetryInitProvider`, `MIPushProvider`, `com.xiaomi.continuity.InitializationProvider`, Google Wear `PersistentProcessProvider`, `androidx.startup` (profileinstaller receiver). Application class `FitnessApp` additionally: custom WorkManager configuration, component bootstrap (`AppCallbackMediator.init`), `CrashHandler.init` (in-app crash handler; no Crashlytics/Sentry). Analytics start (OneTrack/Firebase) is code-initialised and gated on the privacy agreement (INFERRED: gating of OneTrack by the same flag is not fully traced).

## Advertising / device identifiers (static) — see also NETWORK_ANALYSIS.md
| Identifier | Where (VERIFIED code locations) | Note |
|---|---|---|
| Google Advertising ID | `com.google.android.gms.ads.identifier.AdvertisingIdClient`, called from gms measurement `zzfb` | Part of Firebase Analytics; moot if Firebase removed |
| OAID/MSA | `com.xiaomi.onetrack.util.oaid.helpers.{f,g,h,l}`, `onetrack.util.{g,n}`, `OneTrack` | OneTrack OAID collection across OEM providers; `cy2` also references OAID |
| Android ID (`Settings.Secure`) | `com.xiaomi.account.privacy_data.android_id.AndroidIdGetter`, `account.openauth.internal.HashedDeviceIdUtil`, `smarthome.library.securecompact.SettingsSecureCompat`, `mi_connect_service.util.PropertyUtils`, `onetrack.api.b`, `onetrack.f.b`, `zhzn.lib.e`, `ta.utdid2`, `channel.commonutils.android.a`, Wear lib `zzbzv` (`/device_info/android_id`) | many SDKs read it |
| IMEI / device id / serial | `onetrack.util.DeviceUtil`, `smarthome.library.deviceId.DeviceIdCompat` + `TelephonyManagerDeviceIdCompact`, `alipay.security.mobile.module.b`/`d`, `ta.utdid2`, `HashedDeviceIdUtil`, `PassportUserEnvironment` (serial), RN `AndroidInfoModule` | Permissions READ_PHONE_STATE, READ_PRIVILEGED_PHONE_STATE declared |
| Wi-Fi/BLE MAC | `alipay...b`, `sdk.util.a`, `HuaMiDeviceBinder`, Wear fast-pair classes | BLE MAC of the band is functionally needed; phone MAC is not |
| Install referrer | `gms.internal.measurement.zzbp/zzbq`, `measurement.internal.zzfc/zzkn`; permission `...BIND_GET_INSTALL_REFERRER_SERVICE` | Firebase-internal only |
| Account passport id | Passport SDK | Needed only for Xiaomi cloud |

## Replacement decision
Required (functional): BLE stack (reimplemented from protocol knowledge, Nordic open-source helpers acceptable), local database/protobuf parsing, optional OpenStreetMap/MapLibre for routes.
Drop entirely: Firebase (Analytics, Messaging, Installations), Google Wear companion libs, OneTrack, Mi Push, Mapbox telemetry, Alipay/UTDID fingerprinting, WeChat, Mi Pay/TSM, continuity/milink, MIUI bug-report provider, React Native plugin host, Alexa (until requested).
Open question: does the Smart Band 11 bind/session key require Xiaomi account + cloud (`user/get_bindkey`, `device/bltbind` paths)? UNKNOWN; needs runtime capture and cross-reference with Worker 1's BLE/auth findings.
