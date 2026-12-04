# Feature investigation: device management (Mi Fitness 9.8.348i)

Static only (APK never executed). Labels: VERIFIED (seen in code/manifest, cited) / OBSERVED (call site seen, semantics inferred) / INFERRED / UNKNOWN / BLOCKED.
Conventions: `t/id` = protobuf command `t1i` field1/field2 (see `docs/REA/BLE_PROTOCOL.md` s4, rows in `docs/REA/BLE_COMMANDS.csv`). All `t/id` rows below were located in the CSV (OBSERVED request-build sites); none has runtime confirmation. Channel is task type 0x65 PROTO (encrypted) unless stated.
Sources: REA `search_android_classes` ev_d5a54132404b809a5d57713d11ed2045be4948533f7d21a5a742fe496af30c0e (Room DB list), manifest dump (`aapt dump xmltree`, own run), dex string table, BLE_COMMANDS.csv.

## 1. Discovery / scan / bind entry
- UI/entry: bind activities by device generation (strings `/device/activity/bind_bt|bind_eco|bind_huami|bind_local|bind_wear_os|bind_third_party_nfc`, i.e. ARouter-style route paths, VERIFIED strings). Classic scan helper `no.nordicsemi.android.support.v18.scanner` (ScannerService in manifest, VERIFIED per DEPENDENCY_MAP). Permissions BLUETOOTH_SCAN/CONNECT, ACCESS_FINE_LOCATION (VERIFIED manifest).
- Scan filter: **none**. The Add-device scan passes a null filter list and identifies devices in software, bands by the 0xFE95 *service-data* MiBeacon product id (VERIFIED, superseding the earlier "filter on 0xFE95" entry; see DEVICE_DISCOVERY.md 1.5-4.1). 0xFE95 is the GATT service once connected (BLE_PROTOCOL s2).
- Cloud touch: `/device/manager/scan`, `/v2/device/ble_secure_bind`, `/v2/device/ble_standard_bind`, `/v2/device/bledevice_info`, `/v2/user/get_bindkey`, `/v2/product/category_v2|v3`, `/v2/productconfig/single_pull` (VERIFIED strings, NETWORK_ANALYSIS s2). Product catalogue also shipped offline in `assets/config/product_zh_cn.json` (VERIFIED). Which of these the Band 11 bind flow requires: UNKNOWN (see AUTH_AND_PAIRING.md).
- Binders: `WearBinderV1/V2`, `LocalWearBinderV2`, `PSKWearBinderV2` use type 1 (u40); auth out of scope here.
- Verdict: **Xiaomi-cloud-required for the stock flow (account + bind key)**; the BLE scan itself is BLE-only. `LocalWearBinderV2` (name only) suggests a local-bind variant: UNKNOWN whether usable without account.

## 2. Battery
- Request 2/1 (no payload). Callers `BatterySyncer#syncData`, `DeviceBasicStatusDataHandler#syncBattery` (reply parsing), `AccessoryDeviceStatusView#readBattery` (OBSERVED, CSV row 2/1; BLE_PROTOCOL 4.2).
- Sync orchestration type `SyncType.BATTERY` (3) in `DeviceContactImpl` syncers (BLE_PROTOCOL s5).
- Storage: Room `DeviceRecordDatabase` / `DeviceDatabase` (`com.xiaomi.fitness.device.manager.dao.*`, VERIFIED class names); table `device_record`, `device` present in DB DDL strings (table-to-DB mapping INFERRED by name).
- Verdict: **BLE-only**.

## 3. Device info / firmware info
- 2/2 read watch info: `BluetoothDeviceModel#readWatchInfo`, `DeviceModelClient#readBleWatchInfo`, `FaceBleInfoViewModel#checkDeviceVersion` (OBSERVED). GATT 0xFE95/0x0050 read returns interface version bytes (BLE_PROTOCOL s2).
- Firmware latest-version query: `com.mi.fitness.checkupdate.net.CheckupdateService` has exactly 3 methods `getLatestVersion(String,String)`, `checkHMUpgrade(String,String)`, `reportDeviceInfo(String)` returning `BaseResult<LatestVersion|OtaUpgradeResult>` (VERIFIED, REA ev_260646664fd855f2695917e0ae32402fcb569e939507429c4dbde0283f8dc4fd). Retrofit path strings seen in dex: `/v2/device/latest_ver` (VERIFIED string; link to this service INFERRED).
- Verdict: read of device info **BLE-only**; "is there a newer firmware" **Xiaomi-cloud-required**.

## 4. Device settings (read/write)
All OBSERVED request build sites (BLE_COMMANDS.csv):
| Setting | t/id | Caller |
|---|---|---|
| Language | 2/6 | DeviceSettingsSyncer#syncBluetoothLanguage |
| Time | 2/3 | TimeSyncer#syncData, BlueToothSender#syncTime |
| Night mode | 2/10, 2/11 | NightModeSetViewModel |
| Wrist-raise screen | 2/24, 2/25 | ScreenWakeForBleViewModel |
| AOD | 2/65, 2/66 | AODSettingViewModel |
| Vibration modes | 2/46-47, 2/58-61 | VibrateModeListViewModel / AddViewModel / SetViewModel |
| App list/sort/layout, widgets, shortcut button | 2/27-41, 2/51-53 | AppSortViewModel, AppLayoutSettingViewModel, WidgetGroupManager, BleShortcutViewModel |
| Sport list order | 2/39, 2/40 | SportSortViewModel |
| Phone-mute sync | 2/44 | PhoneMuteManager#syncBluetoothMuteMode |
| Unlock / un-wear password | 2/9, 2/19-21 | UnWearSettingViewModel, AuthorizeUnlockViewModel |
| Device storage info | 2/62 | MusicSettingsViewModel |
- Persistence: Room `SettingItemDatabase` (`com.xiaomi.fitness.settingitem.db`) tables `settingitem`, `settingdevice`, `bool_setting`, `int_setting`; `DeviceSettingsSyncer` pushes on sync (SyncType CONFIG 7, LANGUAGE 6, TIME 4, PROFILE 5; BLE_PROTOCOL s5). Mapping INFERRED.
- Verdict: **BLE-only / local** (settings stored locally; cloud backup of settings: UNKNOWN).

## 5. Unbind / removal
- 2/0 from `BluetoothDeviceBinder#unbind$suspendImpl` (OBSERVED). Cloud side: `/v2/home/unbind_huami_devs`, `/v2/user/del_owner_device_batch`, `/device/rename` (VERIFIED strings; caller link INFERRED).
- Local DB rows: `device`, `device_list`, `local_device`, `eco_device` tables.
- Verdict: BLE write + **Xiaomi-cloud** record deletion; local-only removal feasible (INFERRED).

## 6. Background work (device layer)
Manifest services (VERIFIED): `com.xiaomi.fitness.device.manager.internal.DeviceManagerService`, `com.xiaomi.fitness.keep_alive.KeepAliveService` + `KeepAliveJobSchedulerService`, `com.xiaomi.fitness.sync.SyncJobService`, `com.xiaomi.fitness.devicesettings.xms.DeviceSettingsXmsService`; `FOREGROUND_SERVICE_CONNECTED_DEVICE`, `REQUEST_COMPANION_RUN_IN_BACKGROUND`, `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` permissions. A BLE core service `MiWearCoreService` (AIDL) holds the link (BLE_PROTOCOL s1).

## 7. Open questions
1. Band 11 model id / product record (UNKNOWN, not in APK).
2. Whether bind needs `get_bindkey` or a local PSK path (AUTH worker).
3. Leaf protobuf fields of hhg (System, 22 members).
