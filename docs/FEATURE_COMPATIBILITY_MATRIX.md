# Feature compatibility matrix (Mi Fitness 9.8.348i vs. independent replacement)

Static analysis only; nothing is reproduced yet. Status values: "Requires further reverse engineering" / "Requires optional internet" / "Requires original cloud service" / "Not currently reproducible". Evidence labels per `docs/REA/FEATURE_INVESTIGATION/*.md`; `t/id` = protobuf type/id in `docs/REA/BLE_COMMANDS.csv`.

| Feature | Original dependency | Replacement plan status | Key evidence | Notes |
|---|---|---|---|---|
| Device discovery / scan | BLE (service 0xFE95) | Requires further reverse engineering | BLE_PROTOCOL s2; scanner lib in manifest | Scan filter and advertisement format UNKNOWN |
| Pairing / bind | BLE + Xiaomi account + cloud bind key (INFERRED) | Requires original cloud service | `/v2/device/ble_secure_bind`, `/v2/user/get_bindkey` strings; AUTH_AND_PAIRING.md | Local-bind variant (`LocalWearBinderV2`) unverified |
| Battery | BLE-only | Requires further reverse engineering | t/id 2/1 | Reply layout unknown; first read-only target |
| Device / firmware info | BLE-only | Requires further reverse engineering | t/id 2/2, GATT 0x0050 | |
| Device settings (display, vibration, screen wake, language, time) | BLE-only | Requires further reverse engineering | 2/3, 2/6, 2/10-11, 2/24-25, 2/46-47, 2/65-66 | Write path: gated until reads verified |
| Unbind / removal | BLE + cloud record | Requires further reverse engineering | 2/0; `/v2/user/del_owner_device_batch` string | Local-only removal INFERRED possible |
| Steps / calories | BLE file sync, Java parsing | Requires further reverse engineering | 8/1-8/5, FitnessDataParser (ev_7e6cf61b...) | Binary layouts not transcribed |
| Heart rate | BLE file sync | Requires further reverse engineering | `hr_record`, DailyRecordParser; 8/10-11 | |
| SpO2 | BLE file sync | Requires further reverse engineering | `spo2_record`; 8/8-9 | |
| Stress | BLE file sync | Requires further reverse engineering | `stress_record`; 8/14-15 | |
| Sleep | BLE files + possible native phone algorithm | Requires further reverse engineering | NightSleepParser, `libjni_xiaomi_sleep_algorithm` | Which stage computed on phone UNKNOWN |
| Daily stats / trends | Local aggregation | Requires further reverse engineering | `FitnessSummaryDatabase` | Algorithms not traced |
| ECG / blood pressure / medical | BLE + native ECG lib, possibly regulated | Not currently reproducible | EcgMeasureParser, `libjni_mi_ecg_algo`, 8/71-75 | Algorithm in proprietary native lib; do not copy |
| Workout records / history | BLE sport files | Requires further reverse engineering | sport parsers, `sport_report` | Sport-type table UNKNOWN |
| Start workout from phone | BLE | Requires further reverse engineering | 8/64-65, 8/67 (`SportGymSender`) | Band 11 applicability UNKNOWN |
| Phone-assisted GPS | BLE + phone location | Requires further reverse engineering | 16/2 `postLocation`, SportService | |
| AGPS data | Xiaomi server + BLE | Requires original cloud service | `Request$GetAgpsUrl` | Host and band transfer UNKNOWN |
| Workout maps | Mapbox / AMap | Requires optional internet | Mapbox 9.7.0, AMap | Replaceable with open tiles |
| Notifications | BLE + NotificationListenerService | Requires further reverse engineering | `NotifySyncService` (manifest), 7/0-1 | Payload layout UNKNOWN |
| Calls / SMS reply | BLE + phone permissions | Requires further reverse engineering | 7/0-1, 7/9-14 | Answer/reject path UNKNOWN |
| Alarms / events / to-do / world clock | BLE | Requires further reverse engineering | 17/6-20 | Dedicated timer command not found |
| Calendar | BLE | Requires further reverse engineering | 12/1 | Payload setters not found |
| Weather | Xiaomi weather cloud + BLE | Requires original cloud service | `Request$GetWeather` fields (ev_31ed6719...); 10/2, 10/4-10 | Any weather API could feed 10/2 once payload layout known: then "optional internet" |
| Stocks | Cloud quotes + BLE | Requires optional internet | 11/0-4, StockHostService | |
| Watch faces: list/set/delete | BLE | Requires further reverse engineering | 4/0-4/11 | Install transfer channel UNKNOWN |
| Watch face store / downloads | Xiaomi cloud + CDN | Requires original cloud service | `/watchface` strings, face market classes | Format/signature of faces UNKNOWN |
| Do not disturb | BLE | Requires further reverse engineering | 2/14, 2/23, 2/64 | |
| Find phone / find device | BLE | Requires further reverse engineering | 2/17, 2/18 | Band-initiated start event id UNKNOWN |
| Music control | BLE + media sessions | Requires further reverse engineering | 18/0-13 | File push channel UNKNOWN |
| Camera remote | BLE (HID, INFERRED) | Requires further reverse engineering | 2/7, 2/8 | |
| Firmware update | Xiaomi cloud + BLE OTA | Not currently reproducible | `CheckupdateService`, 2/4-5, 22/1, task 0x69/0x68 | Signature/verification unknown; write-gated, no bypass |
| Cloud data sync / backup | Xiaomi cloud | Requires original cloud service | `fds_data_id`, `/fitness_summary` strings | Upload API UNKNOWN; not needed for local use |
| Data export | Local (GPX/KML/TCX tracks only) | Requires further reverse engineering | `ExportTrackSupportTypeData` | No general health export found; replacement would add its own |
| Health Connect | none | Not currently reproducible | zero references found | New integration would be original work |
| Google Fit | Xiaomi cloud OAuth relay | Requires original cloud service | `GoogleFitBindRequestParamModel`, `/googlefit` | |
| Alexa | Amazon cloud | Requires original cloud service | AVS libs, `AmazonApiService` | Optional |
| NFC / transit cards | Mi Pay / TSM clouds | Not currently reproducible | type 5, `trans_card_info` | Secure-element; out of scope |

## OpenBand app status at 0.4.0 (2026-12-03)
What the replacement app itself does today, independent of the band protocol work above.

| Area | App status | Band data |
|---|---|---|
| Health dashboard, detail charts (steps, distance, calories, HR, SpO2, stress, sleep) | Implemented, interactive, all ranges | None yet: demo data or "no data" |
| Analytics: records, goals/streaks, calendar, search | Implemented | Uses stored data only |
| Workouts: history, filters, statistics, CSV/JSON export | Implemented; GPX/TCX hidden until routes exist | Sport/route formats UNKNOWN |
| Device: scan, connect, saved profiles, auto-reconnect, diagnostics | Implemented (not hardware-tested) | Auth/sync disabled until verified |
| Smart Band 10 / 11 discovery and identification (0.5.0) | Implemented: BLE + Classic, model catalogue | Connection/auth: see BAND10_11_COMPATIBILITY.md |
| Notifications: allow list, quiet hours, keywords | Settings implemented | Forwarding BLOCKED (payload UNKNOWN) |
| Backup/restore (encrypted `.obk`), JSON/CSV export, delete all | Implemented | — |
| Privacy centre, offline-only flavour, network gateway | Implemented | — |
| Pairing, time sync, alarms, weather, watch faces, firmware | Not implemented | Requires capture / write gating |
