# Permission audit — Mi Fitness 9.8.348i (com.xiaomi.wearable)

Source: `aapt dump permissions` and `aapt dump xmltree AndroidManifest.xml` on the APK (VERIFIED). 102 `uses-permission` entries plus 11 app-defined custom permissions. minSdk 26, targetSdk 34.
Background-behaviour and tracker facts: see DEPENDENCY_MAP.md. Classification is a design recommendation for the privacy-first replacement; "why" is INFERRED from permission semantics unless a code citation is given.

Classes: **W** needed for core wearable function; **O** needed for an optional feature (request at feature opt-in, runtime); **U** unnecessary for the replacement; **X** Xiaomi/MIUI/HyperOS-only (inert on other ROMs).

## 1. Core wearable function (W)
| Permission | Why |
|---|---|
| BLUETOOTH, BLUETOOTH_ADMIN | Legacy BLE access (API <31) |
| BLUETOOTH_SCAN | Find and pair the band (API 31+); declare `neverForLocation` in the replacement |
| BLUETOOTH_CONNECT | Talk to the paired band (API 31+) |
| FOREGROUND_SERVICE | Keep the BLE sync service alive |
| FOREGROUND_SERVICE_CONNECTED_DEVICE | Foreground service type for the BLE connection |
| FOREGROUND_SERVICE_DATA_SYNC | Foreground type for history sync/file transfer |
| POST_NOTIFICATIONS | Sync status notification (API 33+) |
| WAKE_LOCK | Hold CPU during sync |
| RECEIVE_BOOT_COMPLETED | Restart the sync service after reboot |
| REQUEST_COMPANION_PROFILE_WATCH, REQUEST_OBSERVE_COMPANION_DEVICE_PRESENCE, REQUEST_COMPANION_RUN_IN_BACKGROUND, REQUEST_COMPANION_USE_DATA_IN_BACKGROUND | CompanionDeviceManager pairing: lets Android wake the app when the band is near without broad background rights. Preferred privacy-friendly path |
| ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION | Required on API <31 for BLE scanning; also used for GPS workouts (see O) |
| INTERNET, ACCESS_NETWORK_STATE | Only if any cloud/update feature is kept; a fully local replacement can omit INTERNET (keep OFF by default) |

## 2. Optional features (O) — request just in time
| Permission | Feature / why |
|---|---|
| ACCESS_BACKGROUND_LOCATION, FOREGROUND_SERVICE_LOCATION | Phone-GPS workout tracking while screen is off |
| ACTIVITY_RECOGNITION, FOREGROUND_SERVICE_HEALTH | Phone step counting / workout detection |
| READ_CONTACTS | Show caller names on the band |
| READ_PHONE_STATE | Incoming-call state for call alerts (not the privileged form) |
| READ_CALL_LOG | Missed-call notifications (can usually be dropped) |
| ANSWER_PHONE_CALLS | Accept/reject calls from the band |
| CALL_PHONE | Dial from the band (rare; can be dropped) |
| MANAGE_ONGOING_CALLS | Call-control integration; verify need (new API) |
| SEND_SMS | Quick SMS reply from the band; high risk, drop unless requested |
| READ_SMS | SMS display on the band; drop unless requested (notification listener covers it) |
| READ_CALENDAR, WRITE_CALENDAR | Calendar sync to the band; WRITE probably unnecessary |
| RECORD_AUDIO | Voice assistant / voice reply |
| CAMERA | Remote shutter, QR scanning; also device binding by QR |
| NFC | NFC card / transit features |
| ACCESS_NOTIFICATION_POLICY | Sync Do-Not-Disturb with the band |
| MEDIA_CONTENT_CONTROL, QUERY_AUDIO_STATE, MODIFY_AUDIO_ROUTING | Music control from the band (the standard notification-listener media-session path is enough) |
| READ_MEDIA_AUDIO, READ_MEDIA_IMAGES, READ_MEDIA_VIDEO, READ_EXTERNAL_STORAGE, WRITE_EXTERNAL_STORAGE (max SDK 28) | Upload ringtones/music/watch-face images; prefer the system picker (no permission) |
| SCHEDULE_EXACT_ALARM, com.android.alarm.permission.SET_ALARM | Band alarm sync / smart alarm |
| REQUEST_IGNORE_BATTERY_OPTIMIZATIONS | Optional battery whitelist; Companion Device presence usually suffices |
| CHANGE_WIFI_STATE, ACCESS_WIFI_STATE, CHANGE_WIFI_MULTICAST_STATE, CHANGE_NETWORK_STATE | Wi-Fi hand-off for large transfers/firmware to the band (watch Wi-Fi config) |
| FLASHLIGHT | Flashlight control from the band |
| VIBRATE | Phone vibration alerts |
| SYSTEM_ALERT_WINDOW | Overlay (e.g. incoming call card); drop |
| GET_ACCOUNTS | Only for Google/Xiaomi account pickers; drop |
| DOWNLOAD_WITHOUT_NOTIFICATION, ACCESS_DOWNLOAD_MANAGER | Silent download of firmware/watch faces; replace with own foreground download |

## 3. Unnecessary for a privacy-first replacement (U)
| Permission | Reason |
|---|---|
| QUERY_ALL_PACKAGES | Lets the app enumerate every installed app (used for notification-filter app list). Use a scoped `<queries>` or the notification listener's own app list instead. High privacy cost |
| READ_PRIVILEGED_PHONE_STATE | System/privileged only; device identifiers (IMEI) — not needed |
| GET_PACKAGE_SIZE, GET_TASKS (max SDK 20), REORDER_TASKS, KILL_BACKGROUND_PROCESSES | Process/app management; unneeded |
| WRITE_SECURE_SETTINGS | Signature/privileged; not grantable normally |
| WRITE_USER_DICTIONARY | Unrelated (keyboard dictionary) |
| INTERACT_ACROSS_USERS | Privileged; not grantable normally |
| BLUETOOTH_PRIVILEGED | Privileged BT; not grantable normally |
| START_FOREGROUND_SERVICES_FROM_BACKGROUND | Privileged; not needed with Companion Device presence |
| USE_CREDENTIALS, MANAGE_ACCOUNTS, AUTHENTICATE_ACCOUNTS | Legacy AccountManager authenticator for the Xiaomi account; drop with the account SDK |
| com.google.android.c2dm.permission.RECEIVE | Firebase Cloud Messaging; drop |
| com.google.android.finsky.permission.BIND_GET_INSTALL_REFERRER_SERVICE | Install-referrer tracking (Firebase Analytics); drop |
| com.google.android.providers.gsf.permission.READ_GSERVICES | Play Services legacy; drop |
| MANAGE_NOTIFICATIONS | Not a standard Android permission; MIUI-specific, see X |

## 4. Xiaomi / MIUI / HyperOS-only (X) — inert elsewhere; omit
`com.miui.huanji.receivebroadcast` (phone-clone), `com.miui.emergency.READ_SOS_CONTACTS`, `miui.permission.ACCESS_BLE_SETTINGS`, `miui.permission.NOTIFICATION_VERIFY`, `com.android.systemui.permission.NOTIFICATION`, `com.miui.notes.permission.ACCESS_NOTE`, `com.miui.circulate.device.PERSIST`, `miui.permission.powerkeeper.HIDDEN_MODE_PROVIDER`, `com.xiaomi.permission.AUTH_SERVICE`, `miui.permission.READ_STEPS`, `com.xiaomi.permission.BIND_CONTINUITY_SERVICE_INTERNAL`, `com.xiaomi.permission.BIND_CONTINUITY_SERVICE`, `com.mi.health.permission.DEFAULT_READ_DATA`, `com.xiaomi.wearable.permission.DEFAULT_READ_DATA`, `com.xiaomi.mi_connect_service.permission.MI_WEAR_CORE`, `com.xiaomi.mi_connect_service.permission.RECEIVE_ENDPOINT`, `miui.permission.ACCESS_HEADSET_LOCAL`, `com.miui.bugreport.permission.DUMP_CACHED_LOG`, `com.miui.permission.ACCESS_ESE` (secure element), `miui.permission.ACCESS_MILINK_CAST`, `miui.permission.ACCESS_CAST_PROVIDER`, `com.xiaomi.wearable.permission.MIPUSH_RECEIVE` (own-app Mi Push receive, custom but declared as used), `MANAGE_NOTIFICATIONS`.
Note: `miui.permission.READ_STEPS` plus `com.xiaomi.wearable.permission.health_provider` show the MIUI Health step-data bridge; a replacement should use Health Connect (optional) instead.

## 5. App-defined custom permissions (VERIFIED, defined by this app)
`com.xiaomi.wearable.provider.device.read`, `com.mi.fitness.permission.CONSOLE_ALARM_RECEIVE`, `com.xiaomi.wearable.broadcast.permission.action_login`, `com.xiaomi.wearable.permission.MIPUSH_RECEIVE`, `com.xiaomi.wearable.permission.health_provider`, `com.xiaomi.fitness.preference.CHANGE`, `com.xiaomi.wearable.permission.DEFAULT_READ_DATA`, `com.xiaomi.wearable.permission.DEFAULT_WRITE_DATA`, `com.xiaomi.wearable.permission.RECEIVER_PROCESS_MESSAGE`, `com.xiaomi.wearable.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`. They gate the app's own providers/receivers (`DeviceProvider`, `DataContentProvider`, ...). A replacement needs none; share data only via explicit user export.

## 6. Special-access (non-manifest-runtime) features declared
- Notification Listener: needed for notification mirroring to the band (declared as a service with BIND permission; the Google Wear library has its own `CompanionNotificationListenerService`). W for notification feature.
- Accessibility service and device-admin: no `BIND_ACCESSIBILITY_SERVICE` or `BIND_DEVICE_ADMIN` in the manifest (VERIFIED by grep). Two services require `BIND_NOTIFICATION_LISTENER_SERVICE` (VERIFIED).
- `uses-feature` includes telephony, camera, bluetooth_le (VERIFIED, from manifest).

## 7. Summary for the replacement
- Minimal baseline manifest: Bluetooth (scan/connect, `neverForLocation`), Companion-Device permissions, foreground service (connected device, data sync), POST_NOTIFICATIONS, WAKE_LOCK, RECEIVE_BOOT_COMPLETED. No INTERNET unless a feature requires it.
- Request on opt-in only: contacts, phone state/calls, calendar, location (+background), activity recognition, camera, microphone, media, exact alarms.
- Never request: QUERY_ALL_PACKAGES, privileged phone state, SMS send/read (unless explicit feature), account-manager permissions, GSF/FCM/install-referrer.
- Static limitation: this audit shows declared permissions, not whether code paths run. Runtime permission prompts will be recorded in the runtime phase.
