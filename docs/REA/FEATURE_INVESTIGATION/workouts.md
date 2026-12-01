# Feature investigation: workouts

Static only. Labels as in device_management.md. `t/id` refers to BLE_COMMANDS.csv rows (OBSERVED build sites).

## 1. Two workout modes
1. **Band-recorded workout** (main path for a band): the band records, the phone later pulls sport files via the health sync (8/1, 8/2, 8/3, 8/5; file type "sport" = dataType bit in the 7-byte data id; BLE_PROTOCOL s5, VERIFIED). Parsers `getSportRecordParserInstance` / `getSportReportParserInstance`, `SportGpsParser`, `RecoverRateRecordParser` and ~25 sport-specific record/report parsers (VERIFIED, BLE_PROTOCOL s5). Sport type id table: UNKNOWN (inside `FitnessDataId` flags bits 2-6 and the parser selectors; not extracted).
2. **Phone-recorded / phone-assisted workout**: manifest services `com.xiaomi.fitness.sport_manager.location.SportService` (+ `sport_eco_manager` twin), `com.xiaomi.fitness.sport.service.SportKeepAliveService`, `com.xiaomi.fitness.sport_xms.SportXmsService`, `com.xiaomi.fitness.share.mapbox.ScreenRecorderService` (VERIFIED manifest). Permissions ACCESS_FINE/BACKGROUND_LOCATION, FOREGROUND_SERVICE_LOCATION, FOREGROUND_SERVICE_HEALTH, ACTIVITY_RECOGNITION (VERIFIED manifest).

## 2. UI entry and key classes
- Route strings for launch pages: `/sport/activity/common_sport`, `/sport/activity/indoor_sport`, `/sport/activity/launch_gym`, `/sport/activity/route_detail`, `/sport/activity/created_route_detail`, `/sport_eco/activity/indoor_sport|indoor_riding_sport|jump_sport|launch_gym` (ARouter-style paths, VERIFIED strings). Concrete Activity classes not mapped (UNKNOWN).
- `com.xiaomi.fitness.sport.model.LaunchSportModel`: 39 methods incl. `getWeather`, `registerDeviceHr`/`unRegisterDeviceHr`, `refreshHr`, `reqCourseRecommend`, `loadBanner`, inner `DataHandlerImpl` / `EcoDataHandlerImpl` (VERIFIED, REA ev_738a9d22ea8d11c5ad267b7f93f833a79cb8cdc43fb77bb3a5c63562bf59dac4). It shows pre-launch screen with live band HR, weather, course recommendations (the latter two need internet).
- Weather before outdoor run: `sport.model.weather.WeatherRequest#getWeather(String, WeatherRequestData, cb, cb)` (VERIFIED, ev_5312a6904ac47f015c4361cfec4d6a59ff5211152742c90dbd08761dfec80dd1).

## 3. BLE commands for phone-triggered / phone-assisted workouts
| Purpose | t/id | Caller | Status |
|---|---|---|---|
| Ask band to start sport / gym request | 8/64 | SportGymSender#sendSportRequestToWear | OBSERVED |
| Push phone sport data (pace, speed) to band | 8/65 | SportGymSender#sendPhoneSportDataToWear, setGymPace, setGymSpeed | OBSERVED |
| Gym machine lock / wake screen | 8/67 | SportGymSender#getGymLock, wakeMachineScreen | OBSERVED |
| Sport report list | 8/6 | SportGymSender#getSportReportList | OBSERVED |
| Check whether sport is running | 8/29 | JustDanceControlSender#checkSportDoing, uzf#d | OBSERVED |
| Phone GPS / location to band | 16/2 | BlueToothSender#postLocation (payload class sr7) | OBSERVED; phone-assisted GPS INFERRED |
| Sport list order on band | 2/39-40 | SportSortViewModel | OBSERVED |
| Training plan to band / stop | 8/87, 8/88 | TrainPlanDeviceUtils | OBSERVED |
| Track (route) push/get/delete | 8/57, 8/58, 8/60 | TrackPushBleImpl | OBSERVED |
| Sport start/stop events from band | band-initiated, ids not enumerated | handlers via `addDeviceDataHandler` | UNKNOWN |
GPS-on-band: `GetAgpsUrl` request (`com.xiaomi.fitness.sync.net.agps.AgpsRequest#getAgpsUrl`, `Request$GetAgpsUrl`, VERIFIED class names) fetches an AGPS file URL from a Xiaomi server for the band GNSS; the host is UNKNOWN. Task type 0x6e GNSS has no V2 channel mapping (BLE_PROTOCOL 3.4, UNKNOWN how the AGPS file reaches the band).
Native: `libjni_gps_algo` (GPS track algorithm; caller UNKNOWN), CSV debug path `/fitness/csv/sport/gpsAlgo`.

## 4. Data store / history
- Room: `FitnessDatabase` tables `sport_report`, `sport_summary`, `sport_report_observer`, `training_load_record`, `training_plan_cur_date`, `training_plan_week`, plus `SCMDatabase` (`com.xiaomi.fitness.sport_manager.db`, `sport_eco_manager.db`; tables `scm_table`, `eco` variants) (VERIFIED DDL names; DB ownership INFERRED). Legacy `com.xiaomi.fitness.migration.exercise.ExerciseDatabase` (VERIFIED class).
- GPS track import/export: `com.xiaomi.fit.fitness.parser.sport.track.parser.GpxHelper`; `com.xiaomi.fitness.track.ExportTrackSupportTypeData` with inner GPX, KML, TCX (VERIFIED class names): the app can export routes in these formats (see advanced.md).
- Maps: Mapbox GL 9.7.0 with telemetry init provider; AMap offline packs (DEPENDENCY_MAP). Map tile hosts UNKNOWN.

## 5. Network
Course/plan recommendations, banners (`com.fitness.banner`, `hlth.io.mi.com`), weather (`GetWeather`), sport cloud sync (UNKNOWN API). Path-only strings: `/user/getPlanText`, `/user/degree`, `/user/relation` (NETWORK_ANALYSIS s3). Workout recording itself needs no network (INFERRED).

## 6. Verdict
Band-recorded workouts + history: **BLE-only/local**. Phone-assisted GPS: **BLE + phone location (local)**, AGPS and weather/maps: **optional-internet**. Cloud sport history/sharing: **Xiaomi-cloud** (not needed for local viewing). Everything about the sport start protocol beyond the opcode table is UNKNOWN.

## 7. Open questions
1. Sport type id table. 2. Band-initiated sport start/stop event ids. 3. Whether Band 11 uses the phone-GPS command 16/2 and AGPS. 4. Leaf field layout of wn6 sport messages.
