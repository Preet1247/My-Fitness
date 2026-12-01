# Static network map — Mi Fitness 9.8.348i

**STATIC ONLY. RUNTIME CAPTURE PENDING.** Everything below was read from dex strings, smali and assets. Nothing here is OBSERVED on the wire. A hostname present in code may be dead, region-specific, debug-only or gated by consent. No keys, tokens, client ids or signing secrets are recorded; they exist in the APK (e.g. `assets/api_key.txt`, a map-service key embedded in an offline-map URL, `assets/keys/mipay_sdk_hybrid_key.pem`, `assets/log_pub_key`) but are deliberately not copied.

Labels: VERIFIED = string/code seen (citation given); INFERRED = purpose deduced; UNKNOWN.
Sources: dex string table (all 11 dex), apktool smali (scratchpad), `assets/server_config/*.json`, `assets/region.json`, `assets/config/product_zh_cn.json`, manifest.

## 0. Client-side facts
- `usesCleartextTraffic=true`; `networkSecurityConfig` present (not decoded). VERIFIED (manifest).
- HTTP stack: OkHttp + an internal Retrofit factory (`com.xiaomi.fitness.sync.net.RetrofitFactory`); a `CommonInterceptor` adds device/app parameters (device type, app version, language, model, OS version, locale, a "miwatch-" prefixed tag) to requests; a `HeaderInterceptor` adds headers. VERIFIED (class names/const strings), exact values UNKNOWN.
- Region routing: `assets/region.json` maps 247 country codes to a server region code: sg 137, de 55, us 52, ru 1, cn 1, i2 1. `assets/server_config/servers.json` and per-language files hold the localized country list with the same `machineCode` (cn/sg/de/us/ru). VERIFIED. Hostnames are likely prefixed by the region (strings `%s...watch.iot.mi.com`, `region.hlth.io.mi.com`); exact composition UNKNOWN.

## 1. Account / authentication
| Host | Paths (static) | Evidence |
|---|---|---|
| `account.xiaomi.com`, `api.account.xiaomi.com`, `open.account.xiaomi.com`, `act.account.xiaomi.com`, `.account.xiaomi.com` (cookie domain), `account.preview.n.xiaomi.net` | `/pass/...` (e.g. `/pass/v2/register`, `/pass/sns/login/load`, `/pass/sns/bind`, `/pass/auth/security/home`, `/pass/preference`, `/pass/notice/config`, `/pass/usersCard`, `/pass2/mobileOriginal/config|verify`, `/pass/getCode`, `/pass/activator`), `/oauth2/authorize`, `/login/passtoken/refresh`, `/loginStep2`, `/logoutDeviceWithIdentityAuth` | Passport SDK: `com.xiaomi.accountsdk.account.URLs`, `account.openauth.XiaomiOAuthConstants` |
| same host | account profile: `/user/profile`, `/user/full`, `/user/coreInfo`, `/user/phone`, `/user/openidV2`, `/user/region`, `/user/getSecurityToken`, `/user/vipLevelInfo`, `/user/addPhone`, `/user/changePassword`, `/user/setIncome`, `/user/setEducation`, `/user/setLocation`, `/user/updateIconRequest` etc. | `URLs`, `wrc` |
| `verify.sec.xiaomi.com`, `open.weixin.qq.com`/`long.open.weixin.qq.com` (QR login), `login.live.com`, `login.yahoo.com`, `accounts.google.com`, `www.facebook.com`, `connect.facebook.net`, `twitter.com`, `www.linkedin.com` | third-party sign-in surfaces inside Passport | dex strings |
| `na/eu/apac.account.amazon.com`, `api.amazon.com`, `api.amazon.co.uk/.co.jp`, `api.sandbox.amazon.com` | Login With Amazon for Alexa | strings; `AmazonApiService` |
| `api.mibimagic.xiaomi.com`, `api.ucashier.mipay.com`, `app.mipay.com`, `m.mipay.com`, `web.recharge.mipay.com`, `sf.pay.xiaomi.com`, `billapi.xiaomi.com`, `tsmapi.pay.xiaomi.com`, `tsmclient.miui.com`, `staging.m.pay.mipay.com` | Mi Pay / transit-card (optional) | strings |

## 2. Device binding / Xiaomi IoT cloud
Hosts: `api.io.mi.com` (`/app` prefix, e.g. `/app/v2/public/get_timestamp`, `/app/v2/plugin/get_protocol`), `hlth.io.mi.com`, `region.hlth.io.mi.com`, `st.iot.home.mi.com`, `staging.home.mi.com`, `home.mi.com`, `.io.mi.com`, `pv.api.io.mi.com`, `shopapi.io.mi.com`, `api.device.xiaomi.net`. VERIFIED (strings, `smarthome.core.server.internal.api.HostApiIO`, `smarthome.setting.LoginSetting`).

Path prefixes in `com.xiaomi.smarthome.core.server.internal.api/bluetooth` and `device.api.DevicelibApi` (VERIFIED strings):
- Binding: `/device/bltbind`, `/device/blelockbind`, `/device/bltapplydid`, `/device/deviceinfo`, `/device/devicepass`, `/device/rename`, `/device/setting_update`, `/device/extra_info`, `/device/get_utc_time`, `/device/event`, `/device/batchdevicedatas`, `/v2/device/ble_secure_bind`, `/v2/device/ble_standard_bind`, `/v2/device/bledevice_info`, `/v2/device/latest_ver`, `/v2/device/get_extra_data|set_extra_data`, `/v2/device/get_rpc_msg_sign`, `/v2/home/device_list_page`, `/v2/home/get_device_cert`, `/v2/home/unbind_huami_devs`, `/v2/user/device_list_page`, `/v2/user/get_bindkey`, `/user/get_bindkey`, `/v2/user/del_owner_device_batch`, `/v2/pincode/check_generic`.
- Mesh/IR (Mi Home, probably unused for bands): `/v2/blemesh/*`, `/v2/irdevice/*`, `/v2/miotspec/action`.
- Plugins: `/v2/plugin/fetch_plugin`, `/v2/plugin/fetch_sdk`, `/v2/plugin/get_config_info_new`, `/v2/plugin/get_support_models`, `/v2/product/category_v2|v3`, `/v2/productconfig/single_pull`.
- INFERRED: bind key retrieval (`get_bindkey`) is how the cloud hands the BLE session secret to the phone. UNKNOWN whether the Band 11 uses it. Cross-check with BLE-auth worker.
- Product catalogue: `assets/config/product_zh_cn.json` lists models with icons on `cdn.cnbj1.fds.api.mi-img.com` (first model `xiaomi.watch.mars`). VERIFIED.

## 3. Health data sync / upload
- Cloud store hosts: `hlth.io.mi.com`, `region.hlth.io.mi.com` (`/app/v1/resource/download`, `/abroad_download`, `/applinks/peripheral/connect`, `/third-oauth/v3/callback` for Suunto/Strava style third-party links), `staging-hlth.research.xiaomiwear.com`, `hlth.research.xiaomiwear.com/download` (research build). VERIFIED strings.
- The concrete health-data upload endpoints are NOT visible as plain paths. Local DB name `fitness_data` (`FitnessDatabase$Companion`) and CSV debug paths `/fitness/csv/...` are local files. UNKNOWN: server API for fitness records (likely behind a signed `/healthapp`-style gateway: `SmartHomeSDK` references `/healthapp`). Needs runtime capture.
- NOTE: `/fitness/data`, `/weather`, `/watchface`, `/market`, `/account`, `/info`, `/nfc`, `/lpa`, `/system`, `/camera/response` in `com.xiaomi.fitness.device.DataLayerMessenger` are Wear OS DataLayer message paths (phone to Wear OS watch), NOT HTTP. VERIFIED (class). Do not mistake them for REST routes.
- Feature paths: `/user/degree`, `/user/getPlanText`, `/user/relation` (account/user domain, see section 1 host).

## 4. Config / app update / catalogue
| Host | Purpose | Evidence |
|---|---|---|
| `watch.iot.mi.com`, `st-watch.iot.mi.com`, `pv-watch-appstore.iot.mi.com`, `st-watch-appstore.iot.mi.com`, `watch-appstore.iot.mi.com` | H5 pages (user guide, manuals, privacy, eSIM, Alexa guide, course/activity pages) and watch app store; `%swatch.iot.mi.com` region-prefixed | dex strings |
| `i.ai.mi.com`, `m.mi.com`, `res.eco.mi.com`, `cdn.eco.mi.com`, `res.pre.mi.com`, `asp.mi.com`, `privacy.mi.com` | AI/eco/marketing/privacy pages | strings; `com.xiaomi.eco.reporter.DataReporterKt` |
| `com.mi.fitness.checkupdate.net.CheckupdateService`, `com.xiaomi.fitness.research.upgrade.AppDownloader` | app/firmware update checks | class names; URLs UNKNOWN |
| `cg.play-analytics.com` | base of `StockHostService`/`SyncRequest.getStockHost` (stock quotes for the watch); the `sync.net` package also has `GetWeather` and `GetAgpsUrl` requests | smali; INFERRED purpose; weather and AGPS hostnames UNKNOWN |

## 5. Firmware / watch-face / resource CDN
`cdn.web-global.fds.api.mi-img.com` (122 strings: `hlth-common-resource/oobe/device/...`, `hlth-operate/appres/...`, `miwear-docs/...`), `cdn.cnbj0|cnbj1.fds.api.mi-img.com` (`miio.files`, `mijia-healthapp-watch-data-online`, `hlth-operate`), `cnbj1.fds.api.xiaomi.com`, `cdn.fds.api.xiaomi.com` (`mipay.nextpay`). VERIFIED. Firmware OTA download URL discovery is dynamic (`/v2/device/latest_ver`, `CheckupdateService`); host for the firmware blob UNKNOWN. Plugin zips from `miio.files` (4 zips named `commonfile_zip_*`). Offline maps: `restapi.amap.com` (`/v5/rtos/raster/...`, `OfflineMapDownloadManager`).

## 6. Telemetry / log upload
| Host | Path | Component | Label |
|---|---|---|---|
| `tracking.miui.com`, `tracking.intl.miui.com`, `tracking.india.miui.com`, `tracking.rus.miui.com` | `/track/v4`, `/track/key_get` | OneTrack (`com.xiaomi.onetrack.*`) | VERIFIED strings |
| `api.ad.xiaomi.com` | `/api/v4/detail/config`, `/api/v4/detail/config_common`, `/api/open/device/writeBack` | OneTrack SDK config (class `com.xiaomi.onetrack.a.b.b`); despite the "ad" name, used by the tracking SDK | VERIFIED host/paths in OneTrack; purpose INFERRED |
| `app-measurement.com` (`/a`) | Firebase Analytics batch upload | gms measurement | VERIFIED string; Firebase collection gated, see DEPENDENCY_MAP |
| Mapbox telemetry (events host not present as a plain string; assets list `com.mapbox.android.telemetry`) | | `MapboxTelemetryInitProvider` | UNKNOWN host |
| FDS multipart upload (class `UploadDeviceLogUtils`, `fdsFileUp`) | device (band) log zip | see section 8 | VERIFIED code |
| Alipay: `/log/ap`, `/sdk/log` | Alipay SDK own log/risk endpoints (`apmobilesecuritysdk`, `alipay.sdk.packet`) | embedded Alipay | VERIFIED strings |
| Google Wear lib | `DeviceUsageMetricsSyncWorker` | usage metrics | INFERRED; host UNKNOWN |
| Third-party tracking domains inside strings: `analytics.tiktok.com`, `t.contentsquare.net`, `cdn.decibelinsight.net`, `*.demdex.net`, `tags.tiqcdn.com`, `assets.adobedtm.com`, `consent.trustarc.com`, `cm.everesttech.net`, `s.yjtag.jp`, `bam-cell.nr-data.net` | carrier/eSIM web flows of the Google Wear companion library (regex/allow-list for operator web pages), not app telemetry | INFERRED (found next to carrier regexes such as `telus`, `verizon`, `vodafone`) |

## 7. Push
Mi Push: `resolver.msg.global.xiaomi.net`, `fr.|ru.|idmb.|mb.resolver.msg.global.xiaomi.net`, `app.chat.global.xiaomi.net` and regional variants, plus two AWS ELB fallback names (eu-central-1, ap-south-1). VERIFIED (`com.xiaomi.push`). FCM via Google Play Services (no explicit host). OneTrack/Passport also use `xmsf`-style channels, UNKNOWN.

## 8. Log upload and `assets/log_pub_key`
- `assets/log_pub_key` (458 bytes, RSA/EC public key in PEM; contents not copied) is loaded only by `com.xiaomi.mi_connect_service.util.FileLogger#loadPubKey` (smali_classes11). VERIFIED (only reference in dex).
- `FileLogger` is the cross-device (mi_connect / continuity) logger: rolling log files, crash banners, and an export routine that zips logs to `.../MIUI/debug_log/common/` as `encrypted_log_*.zip` using the public key. INFERRED: hybrid encryption so only Xiaomi can read exported logs. It is a local export; no HTTP upload was found in this class. Belongs to the ROM continuity stack, not to the health path.
- App-level logs: `com.xiaomi.fitness.debug.work.LogWork` (WorkManager `Worker`) and `debug.work.request.UploadDeviceLogUtils` pull the band's device log over BLE (`DeviceLogFunction`, `statistics.bigdata.DeviceLogDataHandler` reassembles chunks with CRC32, writes to `onetrack/` and `/log/devicelog/` local dirs) and upload a zip as `multipart/form-data` to Xiaomi FDS storage (call `fdsFileUp`). Triggered by user feedback flow (`FeedbackQuestionActivity`, `BleLogUploadProgressListener`) — INFERRED; periodic auto-trigger of `LogWork` UNKNOWN.
- Feedback: `com.xiaomi.fitness.feedback.*` (`BaseUploadFile`), `FeedBackDumpLogReceiver` handles the MIUI `DUMP_CACHED_LOG` action. VERIFIED class names.

## 9. Ads / marketing
No ad network SDK found. Marketing/activity H5 pages: `huodong.mi.com`, `watch.iot.mi.com/libai/*`, `m.sonyselect.cn`, third-party health partners (`www.jk.cn`, `*.pajk.cn`, `api.995120.cn`, `fe.pkucare.com`, `api.miinsurtech.com`). `com.fitness.banner` (103 classes) = in-app banners served from the fitness cloud (CityService on `hlth.io.mi.com`). Static only.

## 10. Maps / weather / Alexa
- Maps: Mapbox GL 9.7.0 (style/tile hosts not plain strings, UNKNOWN), AMap offline packs (`restapi.amap.com`). Weather: weather source UNKNOWN (watch weather is pushed from phone: `SyncJobService` log tag `Wearable.weather`, `Request$GetWeather`).
- Alexa: `api.amazonalexa.com`, `api.amazon.*`, LWA hosts; `assets/AlexaClientSDKConfig.json` holds device config (not copied).

## Open items for the runtime phase
1. Capture which tracking/analytics hosts actually fire before and after privacy consent.
2. Identify the health-record upload API and confirm whether a purely local operation is possible with the Band 11.
3. Firmware/watch-face download hosts and signature verification.
4. Decode `networkSecurityConfig` (pinning / cleartext exceptions).
