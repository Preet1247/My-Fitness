# Feature investigation: wearable functions

Static only. Labels as in device_management.md. `t/id` from BLE_COMMANDS.csv (OBSERVED unless noted); BLE_PROTOCOL s4.1 gives type to payload-class mapping. Payload field layouts are UNKNOWN for all rows below (only the oneof field number was recovered).

## Summary table
| Function | UI / entry | Key classes | BLE t/id | Data source | DB | Verdict |
|---|---|---|---|---|---|---|
| Notifications | Manifest service `com.xiaomi.wearable.home.devices.ble.sync.NotifySyncService` (BIND_NOTIFICATION_LISTENER_SERVICE, process `:device`, VERIFIED manifest; class has `onCreate` only, REA ev_b4eef565c7ba94a6c23b8bf30d8e82694af158a434bb4c55cebbe574274aae0e, so logic is delegated, UNKNOWN where) | `BleNotifyModel`, `ApplicationIconSender`, `toggleNotificationListenerService` (string) | 7/0 post, 7/1 dismiss/end call, 7/15 app icon | Android notification listener | `notice`, `reminder_notice_mapping`, `app*` (INFERRED) | BLE-only + local |
| Calls | Google Wear lib `BridgingInCallService` (BIND_INCALL_SERVICE, manifest) is for Wear OS watches; Mi path uses `NotificationDebugActivity#alertCall`, `BleNotifyModel#missPhoneCall` | | 7/0 (call alert), 7/1 (stop) | READ_PHONE_STATE, ANSWER_PHONE_CALLS, CALL_PHONE, READ_CALL_LOG, READ_CONTACTS (manifest VERIFIED) | | BLE-only; reject/answer path UNKNOWN |
| SMS quick reply | `BleSmsReplyViewModel` | | 7/9, 7/11, 7/12, 7/14 | READ_SMS, SEND_SMS (manifest) | | BLE + phone SMS |
| Alarms | `AlarmConsoleService` (manifest), `AlarmWeekdayHelper` | | 17/16 alert/dismiss, 17/6 weekday info | local | `reminder`, `reminder_notice_mapping` | BLE-only/local |
| Timers / events / to-do / world clock | `EventMinderModel`, `TodoRemindViewModel`, `WorldClockViewModel`, `MiuiTodoSyncDeviceManager` | | 17/10-20 | local (MIUI notes perm `com.miui.notes.permission.ACCESS_NOTE`) | | BLE-only/local. A dedicated countdown-timer command was not found: UNKNOWN |
| Calendar | `BlueToothSender#handleCalendar` | | 12/1 (payload `ne2`, setters not found) | READ_CALENDAR | | BLE-only |
| Weather | `SyncWeatherManagerImp`, `WeatherSetViewModel`, `BlueToothSender#handleWeather`, service `com.xiaomi.fitness.sync.WeatherLocationService`, `huami.weather.HuamiWeatherService` (Huami path) | | 10/2 push, 10/4 pressure, 10/5-10/10 city list/config | **Cloud**: `Request$GetWeather` carries latitude, longitude, locationKey, model, fw_ver and flags get_current / get_daily_forecast / get_hourly_forecast / get_aqi / get_alerts / get_indices / get_city_location (VERIFIED fields, REA ev_31ed67193dea1ebc6134f5acca9d266e0fae52064337a78e3d6e94e2b8263f21). Host/path UNKNOWN; strings `getWeatherFromNet`, `getWeatherCityList`, `WEATHER_LOCATION_BY_ANDROID` (location from Android vs by city) | settings only | **Xiaomi-cloud-required** for data; the push to band is BLE. A replacement could use any weather API (needs mapping of fields: UNKNOWN) |
| Stocks | `StockListViewModel`, `StockSearchViewModel`, `StockDatabase` | | 11/0-4 | `SyncRequest.getStockHost` host `cg.play-analytics.com` base (INFERRED) | `StockInfo` | optional-internet |
| Watch faces | `com.xiaomi.fitness.watch.face.*`: `FaceInstallBleImpl`, `FaceSyncerImpl`, `FaceHelperImpl`, `FaceDesignerViewModel`, `FaceEditViewModel`, `FaceDetailViewModel`, market classes `face.market.DeviceFaceMarketFeedAdapter`, `FaceMarketBasicTabItemViewHolder` | | 4/0 sync, 4/1 set, 4/2 delete, 4/4 pre-install, 4/6 bulk delete, 4/10 list, 4/11 edit request, 4/3 photo remove | Store listing and downloads from Xiaomi CDN/cloud (`/watchface`, `/watch_face/` strings; host UNKNOWN; `cdn.*.fds.api.mi-img.com` buckets exist, NETWORK_ANALYSIS s5); custom faces built on-phone (`FaceDesignerViewModel`); transfer bytes: mass/file channel, UNKNOWN which | `face_common_table`, `face_ble_photo`, `face_huami_realm` | list/set/delete BLE-only; store **Xiaomi-cloud-required**; custom faces local (INFERRED) |
| Do not disturb | `ZenModeViewModel`, `ZenUtils`, `DeviceSettingsSyncer#syncZenModeMode`; ACCESS_NOTIFICATION_POLICY | | 2/14, 2/23, 2/64 | phone DND state | | BLE-only |
| Raise-to-wake / screen | `ScreenWakeForBleViewModel` | | 2/24 get, 2/25 set | | | BLE-only |
| Display (AOD, night mode) | `AODSettingViewModel`, `NightModeSetViewModel` | | 2/65-66, 2/10-11 | | | BLE-only |
| Vibration | `VibrateMode*ViewModel` | | 2/46-47, 2/58-61 (59 = test) | | | BLE-only |
| Find phone | `com.xiaomi.fitness.devicesettings.common.findPhone.FindPhoneHelperImpl` (`sendStopEvent2Device`), `FindPhoneHelperExtKt`, DI `FindPhoneHelperModule` (VERIFIED names) | | 2/17 stop event; start event arrives band->phone (id UNKNOWN) | local ringtone | | BLE-only |
| Find device | `FindDeviceViewModel#findDevice/stopFindDevice`, `DeviceSettingsXmsImpl#startFind...` | | 2/18 | | | BLE-only |
| Music control | `MusicPushImpl`, `MediaSyncManager`, `MusicSettingsViewModel`, `MusicPushService` (manifest); MEDIA_CONTENT_CONTROL, READ_MEDIA_AUDIO | | 18/0-1 state, 18/3-13 song lists, 18/11 file pre-send | phone media sessions; local files pushed to band | | BLE-only/local; music file transfer channel UNKNOWN |
| Camera remote | `PhotoSetViewModel#getHIDStatus/setHIDStatus`, `TransportViewModel#sendHidData`; legacy `DataLayerMessenger` path `/camera/response` is Wear OS only | | 2/7 get HID status, 2/8 set / send HID | band acts as BLE HID remote (INFERRED); task type 0x6f CAMERA unmapped | | BLE-only (INFERRED) |
| Emergency / SOS | `EmergencyContactHelper` | | 21/0-9 | `com.miui.emergency.READ_SOS_CONTACTS` | | BLE-only |
| Alexa | `AlexaComponent` (AVS libs) | | 19/* | Amazon cloud | | optional-internet / Amazon cloud |
| NFC / transit cards | `fz2`, `AutoSwitchCardViewModel` | | 5/0-22 | Mi Pay / TSM clouds | `trans_card_info`, `bank_*` | cloud-required |

## Notes
- Notification listener: Mi path is `NotifySyncService`; the Google Wear library registers a second `CompanionNotificationListenerService` (manifest) used for Wear OS watches only (INFERRED). Filtering/app-allow lists: UNKNOWN (tables `AppInfo`/`apps` DDL names exist but owner unverified).
- Notification payload class `pnb` (type 7 -> oneof field 9) fields UNKNOWN.
- Background services present: `AlarmConsoleService`, `MusicPushService`, `NotifySyncService`, `WeatherLocationService`, `SyncJobService`, `DeviceSettingsXmsService` (VERIFIED manifest).
