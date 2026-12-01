# Feature investigation: health monitoring

Static only. Labels as in device_management.md. Pipeline facts come from BLE_PROTOCOL s5 (VERIFIED by smali/REA ev_7e6cf61ba1b500b428579aca752bfa1cd3b55f68c296aa259f6f82d8423c800c) and are summarised, not redone. DB DDL names: dex strings `CREATE TABLE IF NOT EXISTS` (VERIFIED strings); owning Room DB inferred by name; REA DB list ev_d5a54132404b809a5d57713d11ed2045be4948533f7d21a5a742fe496af30c0e.

## 1. Common sync path (steps, HR, SpO2, stress, sleep, daily stats)
- Entry: `FitnessDeviceSyncManager` (`com.xiaomi.fit.fitness.device.mi`), triggered by SyncType FITNESS (1) from `DeviceContactImpl` syncers and by `SyncJobService` (manifest) (VERIFIED names).
- BLE: 8/1 today ids, 8/2 history ids, 8/3 request file, 8/5 confirm (CSV rows, `FitnessWearPbImpl`); file bytes arrive on task type 0x66 / L2 channel 5 (`FitnessReceiverHandler`, `FitnessDataReceiver#onReceive`). Medical variants 8/71-75 (`MedicalWearPbImpl`) for ECG/BP-style data (OBSERVED).
- Parsing in Java/Kotlin: `FitnessDataProcessor#parseAndRecord` -> `FitnessDataParser#parse` -> `MiParsedDataRecorder` (VERIFIED, BLE_PROTOCOL s5). Parsers: DailyRecordParser (type 0/0), DailyReportParser (0/1), DaytimeSleepParser (2), NightSleepParser (3), UserProfileParser (5), ManualMeasureParser (6), AllDaySleepParser (8), AbnormalRecordParser (9), WeightRecordParser (10), EcgMeasureParser (11).
- Where computation happens: the band produces the per-minute records and sleep/report files (band-side algorithm, INFERRED because the phone only requests/parses files); phone parses binary layout in Java. Phone-side derived metrics (trends, aggregation) in `com.xiaomi.fitness.aggregation.db.FitnessSummaryDatabase` (VERIFIED class) - algorithm location UNKNOWN.
- DB: `FitnessDatabase` (`com.xiaomi.fit.fitness.persist.db`, file `fitness_data`, VERIFIED string). Tables by metric (INFERRED mapping): `step_record`, `step_detail`, `hr_record`, `spo2_record`, `stress_record`, `sleep_segment`, `calorie_record`, `stand_record`, `energy_record`, `temperature_record`, `pai_record`, `vitality_record`, `v02max_record`, `training_load_record`, `physical_fitness_status`, `running_ability_record`, `daily_report`, `daily_report_tmp`, `hearing_health_record`, `menstruation_record`/`curse_record`, `blood_pressure_record`, `ecg_medical_record`, `weight_item_record`, `fds_data_id`, `data_project`.
- Cloud: `fds_data_id` and `/fitness_summary`, `/fitness` strings suggest cloud sync keyed by data ids (INFERRED); concrete upload API UNKNOWN (NETWORK_ANALYSIS s3). Server ids are 6/7 bytes (`LENGTH_SERVER_*`).
- Account: required for stock app login; reading the band over BLE is independent of cloud once keys exist (auth dependent, see AUTH_AND_PAIRING.md).
- Verdict: **BLE-only for acquisition + local parsing/DB**; cloud upload optional-internet (INFERRED).

## 2. Per-metric notes
| Metric | Evidence | Notes |
|---|---|---|
| Steps / calories / distance | DailyRecordParser, `step_record`, `step_detail`; band `READ_STEPS`/`ACTIVITY_RECOGNITION` perms (manifest VERIFIED) | Phone pedometer not required (INFERRED) |
| Heart rate | `hr_record`; settings 8/10-8/11 `BleHrSettingViewModel` (OBSERVED) | continuous HR toggles on band |
| SpO2 | `spo2_record`; 8/8 get all-day switch, 8/9 set (`ResearchCommandPb`, `BleSpo2SettingViewModel`) | native libs for ECG only (`libjni_mi_ecg_algo`) |
| Stress | `stress_record`; 8/14-8/15 (`BlePressureSettingViewModel`) | |
| Sleep | NightSleepParser/DaytimeSleepParser/AllDaySleepParser; `sleep_segment`; 8/41 write-back (`SleepSegmentUtils#writeBackSleepToDevice`); 8/61-69 sleep rhythm; native libs `libjni_xiaomi_sleep_algorithm`, `libsleep_detect`, `libsleep_quality` present (VERIFIED in lib list, WORKER_BRIEF). Which call them: UNKNOWN (not traced) | Phone-side sleep algorithm possible; staging fed by band records |
| Daily stats/goals | `daily_report`, `goal`; 8/42-43 goals (`GoalConfigSupport`) | |
| Trends | `FitnessSummaryDatabase` (`/fitness_summary`) | local aggregation INFERRED |
| Others | HRV/vitality 8/51 `MiVitaliyDataSender`; sedentary 8/12-13; BP reminders 8/17; ECG reminders 8/18-19 | |

## 3. Background work
`SyncJobService`, `KeepAliveService`, `DeviceManagerService`, WorkManager configured in `FitnessApp` (DEPENDENCY_MAP). Periodic sync intervals UNKNOWN.

## 4. Open questions
1. Per-file binary layouts (parsers are readable Java; not transcribed). 2. Which JNI calls the sleep/ECG libs. 3. Exact table-to-entity mapping (Room `@Entity` classes not enumerated). 4. Cloud upload API.
