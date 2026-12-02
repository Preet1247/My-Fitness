# BLE protocol database: Mi Fitness 9.8.348i, newer Xiaomi bands (target: Smart Band 11)

Scope: GATT layer, transport framing, command layer, health-data sync, OTA/watch-face transfer, per-model branches.
Pairing/auth handshake is out of scope (another worker); only its position in the stack is noted.
Method: static only. APK never executed. Dex files were disassembled read-only with baksmali (smali under the session scratchpad, not in the repo)
and key methods were decompiled with REA (jadx). Names `class#method` are the evidence; short obfuscated names (`t1i`, `hhg`, `i73`, `ex1` ...) are real dex class names.
No device is available, so nothing here is VERIFIED at runtime. "VERIFIED" below means "seen in code with a citation".

Companion file: `docs/REA/BLE_COMMANDS.csv` (235 observed request build sites: type, id, payload field, callers).

REA evidence ids used: `ev_7f6e649dec3d5cf9fc0d3939f8553c4cb7b1eda90dedf2186db56b1a6f0b0572` (BleTaskQueueV1#initChannels),
`ev_7e6cf61ba1b500b428579aca752bfa1cd3b55f68c296aa259f6f82d8423c800c` (FitnessDataParser#getDailyDataParserInstance),
`ev_13bd02c4...` / `ev_e671db3d...` (class searches). All other citations are class#method from the smali disassembly.

## 1. Architecture in one picture

```
App feature code (com.xiaomi.fitness.*, com.mi.fitness.*)
   builds a protobuf "Command" (dex class t1i)  ->  DeviceContact.call(t1i, ...)            [VERIFIED DeviceContactImpl#call]
   -> IMiWearCoreClient.call(type,did,bytes,...) (AIDL to MiWearCoreService)                 [VERIFIED IMiWearCoreClient]
   -> WearApiCall.call -> WearApiTask(type 0x64..0x71, bytes)
   -> TaskQueueV2 (BLE "V2"): picks L2 channel + opcode, encrypts if needed  (CipherApiCall.encryptDataV2)
   -> TransportV2 -> TransportL1 (reliable SAR: seq, ACK, window, CRC16) -> TransportL0 (8-byte L1 header framing)
   -> BleChannel: write to GATT char, notifications from another char (Nordic BLE library)
Older band firmware ("V1" queue) skips L1/L2 and uses several plain GATT characteristics.
```

## 2. GATT layer

All UUIDs below are built by `kch#a(int)`, which formats `0000%04x-0000-1000-8000-00805f9b34fb`. The 16-bit values are held in class `i73`
(static initialiser `i73#<clinit>`). So the 128-bit UUIDs are the Bluetooth base UUID with the 16-bit short value (VERIFIED by smali).

| UUID (short) | const | Role | Used by | Evidence | Status |
|---|---|---|---|---|---|
| 0xFE95 | i73.a | Xiaomi primary service for the Mi Wear protocol | BleTaskQueueV1#initChannels, BleTaskQueueV2.<clinit> (`MI_WEAR_SERVICE_UUID`), zzh$a, pn1$h | smali | VERIFIED |
| 0x0050 | i73.b | Read char: protocol/firmware-interface version, first 3 bytes formatted "a.b.c" and also packed as (b0<<16)+(b1<<8)+b2 | zzh$a (BLE manager class `zzh`), zzh$a$b#a | smali | VERIFIED (read); payload meaning INFERRED |
| 0x0051 | i73.c | V1 proto RX (device to phone) | BleTaskQueueV1#initChannels (version != 0 branch) | ev_7f6e649d | VERIFIED |
| 0x0052 | i73.d | V1 proto TX (phone to device) | same | ev_7f6e649d | VERIFIED |
| 0x0053 | i73.e | V1 "fitness" data channel (bulk health files) | same | ev_7f6e649d | VERIFIED |
| 0x0054 | i73.f | V1 voice channel | same | ev_7f6e649d | VERIFIED |
| 0x0055 | i73.g | V1 mass-data channel (write only, no notify handler) | same | ev_7f6e649d | VERIFIED |
| 0x0056 / 0x0057 | i73.h / i73.i | V1 OTA RX / OTA TX (naming per `PrivateUUID` fields otaRX/otaTX) | same | ev_7f6e649d | VERIFIED (which of 56/57 is TX: see note) |
| 0x0058, 0x0059 | i73.j, i73.k | defined, no reference found | - | `grep Li73;->j/k` found none | UNKNOWN |
| 0x005A | i73.l | V1 sensor-capture channel | same | ev_7f6e649d | VERIFIED |
| 0x005E | i73.m | V2 SAR notify char (device to phone) | BleTaskQueueV2.<clinit> (`MIWEAR_MI_SERVICE_BLE_UUID_SAR_NOTIFY`) | smali | VERIFIED |
| 0x005F | i73.n | V2 SAR write char (phone to device) | BleTaskQueueV2.<clinit> (`..._SAR_WRITE`) | smali | VERIFIED |

Notes:
- For OTA, `initChannels` passes `i73.i` (0x57) as the OTA-TX argument and `i73.h` (0x56) as OTA-RX: INFERRED from variable order in ev_7f6e649d, not independently confirmed.
- The V1 path has a second mode: when `bleApiCall.getVersion() == 0`, the UUIDs come from `DeviceInfo$PrivateUUID` (fields service, protoTX, protoRX, fitness, voice, mass, otaTX, otaRX; strings supplied per device). Where the strings originate (cloud product record vs. device) is UNKNOWN.
- Which queue is used: `ex1#newTaskQueue` (the BLE ApiCall, `BleApiCall` by its cast string) reads `jr8#getVersionName()`; a name starting with "0" selects `BleTaskQueueV1`, otherwise `BleTaskQueueV2` (VERIFIED). BLE manager `pn1` (older/other path) returns "0.0.0" so always selects V1; `zzh` returns the version read from 0xFE95/0x0050.
- Classic Bluetooth alternative: `SppChannel` / `SppTaskQueueV1/V2` over RFCOMM, UUID 00001101-0000-1000-8000-00805f9b34fb (`com.xiaomi.wearable.spp.a`). Same L0/L1/L2 stack for V2. Device types using it are UNKNOWN.
- Other UUIDs in the dex are NOT the Mi Wear protocol: standard GATT (180A DIS 2A23-2A29/2A50, 180F battery 2A19, 180D HR 2A37/2A38, 1814 RSC 2A53/2A54, 1801 + 2A05 service-changed, 2902 CCCD) in Polar SDK and Nordic helper classes (ux1, gy1, a12, vy1, com.xiaomi.android.ble.d);
  Polar PMD/PSFTP/H7 UUIDs (FB005C20-..., 6217FF49-... families, `com.polar.androidcommunications.*`); Mi Home/miio BLE (0xFE95 with chars 0x1..0x1c, 00001000/2000-1720-0206-0100-00805f9bab34 in `BluetoothConstants`); digital-key and secure-chip UUIDs (`com.xiaomi.digitalkey.wearable.utils.ConstUtils`, `BleSecurityChipOperate`); FEEE (Polar). Huami/Amazfit protocol uses its own library (see section 8).
- Notification enabling: `BleTaskQueueV2.enableNotifications` -> `BleChannel#enableNotifications`/`registerNotificationCallback`; CCCD 0x2902 handled by the Nordic BLE layer. Details UNKNOWN.

## 3. Transport framing (V2 queue: the stack a Smart Band 11 would most plausibly use, INFERRED)

### 3.1 L0 / L1 packet (all multi-byte fields little-endian; `L1Packet#getBytes`, `L1Packet$Header$Companion#get`)

| Offset | Size | Field | Notes |
|---|---|---|---|
| 0 | 2 | magic | `TransportL1.L1_HEADER_MAGIC` = -0x5a5b as short = bytes A5 A5 |
| 2 | 1 | (frx << 4) \| type | low nibble type: 1 ACK, 2 CMD, 3 DATA, 0 NAK (`L1Packet$DataType`); bit 4 = frx flag (`HEADER_FRX`=1, `HEADER_NRX`=0) |
| 3 | 1 | seqNum | sequence number (`Header.seqNum`) |
| 4 | 2 | dataLength | payload length |
| 6 | 2 | crc | CRC16 of the payload, `CRCUtil#CRC16(int seed, byte[])`, table-driven, shift-right form. Poly/seed not extracted (UNKNOWN); DataPacket and CMDPacket pass a seed from a local constant |
| 8 | n | payload | |

Header size 8 (`L1_HEADER_SIZE`). Receive side: `TransportL0#onDataReceive` queues bytes, `packetAssemble`/`flushHeader` resynchronise on the magic, wait until `size >= header+length`, compare CRC and drop on mismatch ("crc error", "payload.size != header.length" log strings). BLE notifications are treated as a byte stream, so one L1 packet can span several notifications.

### 3.2 L1 control (reliable transfer, "SAR")
- CMD packets (type 2): payload byte 0 = `CMDPacket$CMD`: L1START_REQ 1, L1START_RSP 2, L1STOP_REQ 3, L1STOP_RSP 4; followed by TLV-style config items (type byte, 2-byte length, value) parsed by `TransportL1#handleConfig` / `configTypeProcess`.
- Config types (`TransportL1$ConfigType`): VERSION 1, MPS 2, TX_WIN 3, SEND_TIMEOUT 4, DEVICE_TYPE 5, DEVICE_NAME 6.
- Defaults (`TransportL1` constants): version 1.0.0.0 (`SAR_VERSION_*`), MPS 0xFC00 (64512), local TX window 0x20 (32), remote TX window 4, send timeout 0x2710 (10 000 ms), cumulative-ACK timeout 0x1F4 (500 ms), device type 0.
- ACK packets (type 1) carry the seqNum being acknowledged; `needSendAck`/`ackImmediately`/`startCumAckTimer` implement cumulative ACKs; NAK (type 0) via `onNAKReceive`; per-item send timer `sendTimerStart` with `onSendTimeout`; TX state IDLE/BUSY (`TXState`). `isNetProxyData` exempts net-proxy data from some handling.
- Session start: `TaskQueueV2#sendStartRequest` sends L1START_REQ; band answers L1START_RSP with its own config values. Exact negotiation order UNKNOWN.
- MTU: `BleChannel#getMTU`, `setOptions(int)`; `ex1` decides large-MTU via `wear.utils.DeviceExtKt#isSupportLargeMtu(model)`: returns true unless model is `mijia.watch.band01` or `mijia.watch.v1` AND `Build.DEVICE` is "hennessy" (a phone workaround). The MTU request value itself was not located (UNKNOWN). Writes are chunked to the MTU by the BLE manager (Nordic lib), L1 MPS governs L1 payload segmentation.

### 3.3 L2 packet (inside L1 DATA payload; `L2Packet`, `HEADER_SIZE`=2)
| Byte | Field | Values |
|---|---|---|
| 0 | channel (`L2Packet$Channel`) | 1 PB (protobuf commands), 2 MASS, 3 MASS_VOICE, 4 FILE_SENSOR, 5 FILE_FITNESS, 6 OTA, 7 NETWORK, 8 LYRA, 9 RESEARCH |
| 1 | opcode (`L2Packet$OpCode`) | 1 WRITE (plain), 2 WRITE_ENC (payload encrypted), 3 READ |
| 2.. | payload | |

Priority: default 0, highest 10 (`L2Packet` constants); `TaskQueueV2#getPriority` returns PB=2, MASS_VOICE=3, NETWORK=1, all others 0 (VERIFIED from the small method).

### 3.4 App task types (`com.xiaomi.wearable.ChannelType`) and mapping to L2 channel (`TaskQueueV2#getChannel/channelToType`)
| Task type | Name | L2 channel | Encrypted (`needEncrypt`) |
|---|---|---|---|
| 0x64 | TYPE_AUTH | 1 PB | no (plain; pairing uses it) |
| 0x65 | TYPE_PROTO | 1 PB | yes (opcode WRITE_ENC) |
| 0x66 | TYPE_FITNESS | 5 FILE_FITNESS | no |
| 0x67 | TYPE_VOICE | 3 MASS_VOICE | no |
| 0x68 | TYPE_MASS | 2 MASS | no |
| 0x69 | TYPE_OTA | 6 OTA | no |
| 0x6a | TYPE_VERSION | none mapped in V2 | - |
| 0x6b | TYPE_CAPTURE | 4 FILE_SENSOR | no |
| 0x6c | TYPE_NET_PROXY | 7 NETWORK | no |
| 0x6d, 0x6e, 0x6f | TYPE_INFO, GNSS, CAMERA | no V2 channel found | UNKNOWN |
| 0x70 | TYPE_LYRA | 8 LYRA | yes |
| 0x71 | TYPE_RESREARCH (sic) | 9 RESEARCH | no |
| 0xC7 | TYPE_WEARABLE | app-level | - |

Encryption: `CipherApiCall#encryptDataV2` / `decryptDataV2` (key from the auth stage; out of scope). Inbound: `TaskQueueV2#dispatchMessage(BB[B)` decrypts when the channel opcode is 2, then `WearApiCall#handleData(type, bytes)`; PB (0x64) replies are matched to the pending `WearApiTask`.
Encryption algorithm and nonce/counter: superseded — see §9.3 (V2 = AES-128-CTR, IV = key). Original note: UNKNOWN here (`CipherApiCall` / `getCryptoCounter` exist; V1 path logs a crypto counter reset in `BleTaskQueueV1#initChannels`).

### 3.5 V1 queue (older firmware)
`BleTaskQueueV1` writes frames directly on the V1 characteristics: proto TX/RX (0x52/0x51), fitness (0x53), voice (0x54), mass (0x55), OTA (0x57/0x56), sensor (0x5A). Each callback gets `(byte type, byte[] data)` (`wr8#c(B[B)`), i.e. a 1-byte data-type prefix exists on this path; its layout is UNKNOWN.

### 3.6 Compression
- `libdevice-compress.so` exports only `Java_com_huami_core_device_feature_compress_impl_ZipCompress_{initCompress,compressExternal,decompressExternal}` and bundles miniz (tdefl/tinfl). Only referenced from the Huami (Amazfit/Zepp) path (`com.huami.core.device.feature.compress.impl.ZipCompress`). VERIFIED. Not referenced from `com.xiaomi.wearable.*`.
- `libdevice-encrypt.so`: Huami key-share (ECDH key generation JNI `KeyShareApiImpl`), Huami path only.
- `libezip.so`: `com.sifli.ezip.sifliEzipUtil` (Sifli SoC image compression, likely watch faces for another vendor path). Relation to Smart Band 11: UNKNOWN.
- No inflate/deflate/LZ4 on the Mi Wear L0/L1/L2 stack was found. Whether watch-face or health file payloads are compressed by the band is UNKNOWN.

## 4. Command layer (protobuf, VERIFIED)

The command messages are protobuf-nano with R8-obfuscated names (they do not extend `GeneratedMessageLite`, which is why a search for it finds only Huami/Polar/Tink protos). Serialization: `Lqta;->toByteArray`, `CodedOutputByteBufferNano`.

Top-level message `t1i` (`t1i#writeTo`, setters B..V):
| Field | Type | Meaning |
|---|---|---|
| 1 | varint (enum/int32) `c` | command type, 1..23 (table below) |
| 2 | varint (uint32) `d` | command id (sub-type) within the type |
| 3,4,6,7,9..25 | message (oneof, discriminator `a`) | payload message for that type; field = type + 2 (types 3 and 6 have no field 5 / 8 setters) |

Request construction pattern (e.g. `DeviceSender#startOta`): `new t1i; type=2; id=4; payload = hhg{ field6 = kgg }`. Sending: `DeviceContact#call(t1i, needResponse, callback, timeout)` -> `DeviceContactImpl#call` -> `callTimeout` -> core client.
Replies are delivered to `DataHandler#handlePacket(did, type, t1i)` (`com.xiaomi.fitness.device.contact.export.DataHandler`) or raw `handleData(did, type, bytes)`.

### 4.1 Types (type labels are INFERRED from the classes that build them; payload class names are the dex names)
| Type | Payload field | Dex class | Domain (INFERRED) | Typical callers |
|---|---|---|---|---|
| 1 | 3 | u40 | account / bind (auth worker) | WearBinderV1/V2, PSKWearBinderV2, LocalWearBinderV2, WearOSBinderV2 |
| 2 | 4 | hhg | SYSTEM (device info, battery, time, OTA, find device, settings) | 61 sites, see 4.2 |
| 4 | 6 | qyh | watch face | FaceInstallBleImpl, FaceSyncerImpl, FaceBleInfoViewModel |
| 5 | 7 | kjb | NFC / cards | AutoSwitchCardViewModel, NfcResponse |
| 7 | 9 | pnb | notifications, SMS reply, app icons | BleNotifyModel, BleSmsReplyViewModel, ApplicationIconSender |
| 8 | 10 | wn6 | health, fitness data sync, research | FitnessWearPbImpl, ResearchCommandPb, MiVitaliyDataSender |
| 9 | 11 | maa | eSIM / LPA | BluetoothSender (lpamanagement) |
| 10 | 12 | a5i | weather | SyncWeatherManagerImp, WeatherSetViewModel |
| 11 | 13 | q6g | stocks | StockListViewModel |
| 12 | 14 | ne2 | calendar | BlueToothSender#handleCalendar |
| 13 | 15 | x96 | debug / factory test / dump log | DumpLogFunction, FactoryTestFragment |
| 14 | 16 | rn0 | "AFlash"/aishan | AFlashPacketSender |
| 15 | 17 | uia | WearOS face install | FaceBleInfoViewModel#installWearOsFace |
| 16 | 18 | sr7 | location post | BlueToothSender#postLocation |
| 17 | 19 | wu2 | alarms, to-do, reminders, world clock, sleep model | AlarmConsoleService, EventMinderModel, WorldClockViewModel |
| 18 | 20 | kpa | music / media | MusicPushImpl, MediaSyncManager |
| 19 | 21 | ir0 | Alexa | AlexaComponent |
| 20 | 22 | jqg | third party: smart home, course schedule, glucose | SyncCourseClassHelper, ThirdPartyDataManager |
| 21 | 23 | c83 | emergency contacts, SOS, fall detection | EmergencyContactHelper |
| 22 | 24 | rja | mass-data control (prepare/control) | MassDataDispatcher, SilentUpgradeExtKt#massControl |
| 23 | 25 | f99 | Milink / screen cast / AICR | MilinkExtKt, ScreenCastHandler |

### 4.2 Protocol database (selected rows; the full list is in BLE_COMMANDS.csv)
Direction: P->B = phone request, B->P = band reply/event, both when the same id is used for request and response. `ch` = task type 0x65 (PROTO, encrypted, GATT 0xFE95/0x5F write, 0x5E notify on V2) unless noted. Status is OBSERVED for the request build site; payload semantics are INFERRED from caller names.

| Operation | Dir | ch | type/id | payload notes | evidence | status |
|---|---|---|---|---|---|---|
| Get battery | P->B | PROTO | 2/1 | no payload; reply parsed in `DeviceBasicStatusDataHandler#syncBattery`, `BatterySyncer#syncData` | BatterySyncer, AccessoryDeviceStatusView#readBattery | OBSERVED |
| Get device/watch info | P->B | PROTO | 2/2 | no payload | BluetoothDeviceModel#readWatchInfo, DeviceModelClient#readBleWatchInfo | OBSERVED |
| Sync time | P->B | PROTO | 2/3 | hhg field 4 = khg (time message) | TimeSyncer#syncData, BlueToothSender#syncTime | OBSERVED |
| Notify force upgrade | P->B | PROTO | 2/4 | hhg f6 = kgg (version) | DeviceSender#notifyForceUpgrade | OBSERVED |
| OTA prepare | P->B | PROTO | 2/5 | hhg f16 = wgg | DeviceSender#prepareOta | OBSERVED |
| Language sync | P->B | PROTO | 2/6 | hhg f20 = ngg | DeviceSettingsSyncer#syncBluetoothLanguage | OBSERVED |
| Find device (start/stop) | P->B | PROTO | 2/18 | no sub-message | FindDeviceViewModel#findDevice / stopFindDevice | OBSERVED |
| Find phone stop event | B->P/P->B | PROTO | 2/17 | | FindPhoneHelperImpl#sendStopEvent2Device | OBSERVED |
| Do-not-disturb / zen | P->B | PROTO | 2/14, 2/23, 2/64 | hhg f11 = mhg / f45 = tgg | DeviceSettingsSyncer#syncZenModeMode, ZenUtils | OBSERVED |
| Wear mode (accessory) | P->B | PROTO | 2/14 get, 2/15 set | hhg f35 = jhg | SwitchWearModeHelper | OBSERVED |
| Night mode, AOD, wrist-raise screen | P->B | PROTO | 2/10-11, 2/65-66, 2/24-25 | | NightModeSetViewModel, AODSettingViewModel, ScreenWakeForBleViewModel | OBSERVED |
| App list / sort / layout, widgets, shortcuts, sport sort | P->B | PROTO | 2/27-41, 2/51-53 | | AppSortViewModel, WidgetGroupManager, BleShortcutViewModel, SportSortViewModel | OBSERVED |
| Vibration modes | P->B | PROTO | 2/46-47, 2/58-61 | | VibrateModeListViewModel, VibrateModeAddViewModel | OBSERVED |
| Device log pull | P->B | PROTO | 2/80 | hhg f50 = chg | DeviceLogFunction#pullLogInfo | OBSERVED |
| Low-latency request (face install) | P->B | PROTO | 2/67 | hhg f46 = pgg | FaceLowLatencyRequester | OBSERVED |
| Unbind | P->B | PROTO | 2/0 | | BluetoothDeviceBinder#unbind | OBSERVED |
| Watch face: set/delete/pre-install/list/edit | P->B | PROTO | 4/1, 4/2, 4/4, 4/10, 4/11, 4/0 sync | qyh f6 = oyh (install info), f12 = kyh (edit) | FaceInstallBleImpl#preInstall, FaceSyncerImpl, FaceBleInfoViewModel | OBSERVED |
| Notification post / dismiss / call alert | P->B | PROTO | 7/0, 7/1 | pnb payload | NotificationDebugActivity, BleNotifyModel | OBSERVED |
| SMS list/delete/send result | P->B | PROTO | 7/9, 7/11, 7/12, 7/14 | | BleSmsReplyViewModel | OBSERVED |
| App icon push | P->B | PROTO | 7/15 | pnb f14 = snb | ApplicationIconSender$IconSendTask#prepareSendIcon | OBSERVED |
| Weather push, cities, pressure | P->B | PROTO | 10/2, 10/4-10 | a5i f1 = e5i etc. | BlueToothSender#handleWeather, WeatherSetViewModel | OBSERVED |
| Alarm alert/dismiss | P->B | PROTO | 17/16 | wu2 | AlarmConsoleService#alertBle | OBSERVED |
| Events, to-do, world clock, sleep model | P->B | PROTO | 17/6-20 | | EventMinderModel, TodoRemindViewModel, WorldClockViewModel | OBSERVED |
| Calendar sync/clear | P->B | PROTO | 12/1 | ne2 (no setters found) | BlueToothSender | OBSERVED |
| Music control / song list | P->B | PROTO | 18/* | kpa | MusicPushImpl | OBSERVED |
| Emergency contacts / SOS | P->B | PROTO | 21/0-9 | c83 f1 = e83 | EmergencyContactHelper | OBSERVED |
| Health: today fitness-id list | P->B | PROTO | 8/1 | wn6 f5 = kq6 | FitnessWearPbImpl#getTodayFitnessIds | OBSERVED |
| Health: history fitness-id list | P->B | PROTO | 8/2 | | FitnessWearPbImpl#getHistoryFitnessIds | OBSERVED |
| Health: request file by id | P->B | PROTO | 8/3 | wn6 payload with the 7-byte data id (section 5) | FitnessWearPbImpl#requestFitnessIds | OBSERVED (id layout INFERRED) |
| Health: confirm file received | P->B | PROTO | 8/5 | wn6 payload | FitnessWearPbImpl#confirmFitnessId | OBSERVED |
| Health: file bytes | B->P | FITNESS 0x66 (L2 ch 5) | n/a | chunk header, see section 5 | FitnessDataReceiver#onReceive | OBSERVED |
| Health: switches (SpO2 all-day 8, HA sleep 10, predict 39-40, etc.) | P->B | PROTO | 8/8, 8/10, 8/38-41, 8/51, 8/70-82 | | ResearchCommandPb, CurseDeviceSyncExtKt, MiVitaliyDataSender | OBSERVED |
| Mass transfer prepare | P->B | PROTO | 22/0 | rja f1 = vja | MassDataDispatcher#z | OBSERVED |
| Mass transfer control (silent upgrade) | P->B | PROTO | 22/1 | rja f3 = tja | SilentUpgradeExtKt#massControl | OBSERVED |
| Mass data segments | P->B | MASS 0x68 (L2 ch 2) | n/a | default segment length 4096 | MassDataDispatcher (log "use the default segmentLength 4096") | OBSERVED |
| Bind/auth (out of scope) | both | AUTH 0x64 / PROTO | 1/0,1,2,17,18,19,25 | u40 | Wear/PSK/Local binders | OBSERVED, not analysed |

Reply routing: replies carry the same `type`/`id` and reach `DataHandler#handlePacket`; unsolicited band events (e.g. find phone, sport start/stop, music control) arrive the same way. The mapping from event ids to handlers was not enumerated (UNKNOWN); on the Huami path see `LFEventCallbackImpl` (onFindPhone, onSportStart, onSportStop, onMusicControl, onNotificationDelete, onHrOpen, onReminderChange, onSettingsChange, phoneMuteMode).

Field numbers inside sub-messages: only setter-level (oneof) field numbers were recovered (see CSV column `subpayload_fields`). Leaf field names/numbers (e.g. inside `wn6` there are 30 oneof members, f1..f68) need a per-message pass over `writeTo`/`mergeFrom`; not done (UNKNOWN). Message names were not recoverable as the app is obfuscated; do not assume names from other projects.

## 5. Health data sync (VERIFIED flow, Java/Kotlin parsing, no native parser for this path)

Flow (V2 / Mi Wear devices):
1. Orchestration: `com.xiaomi.fit.fitness.device.mi.FitnessDeviceSyncManager`, triggered by `DeviceContactImpl` syncers (`SyncType`: NFC 0, FITNESS 1, WATCH_FACE 2, BATTERY 3, TIME 4, PROFILE 5, LANGUAGE 6, CONFIG 7, HABIT 8, CURSE 9, ALL -1).
2. Phone asks for the list of available record ids: type 8 id 1 (today) or id 2 (history) via `FitnessWearPbImpl`. The band replies with a list of 7-byte data ids.
3. For each id: type 8 id 3 request; band streams the file on task type 0x66 / L2 channel 5. `FitnessReceiverHandler` is registered for 0x66 (`const 0x66` in the class). `FitnessDataReceiver#onReceive(bytes)` expects per chunk: u16 LE sequence, u16 LE total, then data; it resets on sequence > total or total change, merges chunks (`merge`), and checks a CRC32 over the assembled file ("check crc32 failed" log) via `CRCUtil#CRC32`.
4. `FitnessDataProcessor#parseAndRecord` -> `FitnessDataParser#parse` selects a parser by id; results recorded by `MiParsedDataRecorder`; then `confirmFitnessId` (type 8 id 5) tells the band it may drop the file.

Data id (`FitnessDataId(byte[7])`, little-endian):
| Bytes | Field |
|---|---|
| 0-3 | timestamp, unsigned seconds (u32) |
| 4 | tzIn15Min (timezone in quarter hours) |
| 5 | version |
| 6 | flags: bit 7 = dataType (daily vs sport), bits 2-6 = sportType or dailyType (shared), bits 0-1 = fileType (0 record, 1 report) |
Server ids are 6 (daily) or 7 (sport) bytes (`LENGTH_SERVER_*`). `FitnessDataHeader` follows with a validity block (`FitnessDataValidity`, `DataInvalidVersion`) before the body. Per-file body layouts are in the parser classes (not transcribed here).

Parsers (`com.xiaomi.fit.fitness.parser.*`), selected by `FitnessDataParser#getDailyDataParserInstance` (ev_7e6cf61b):
| dailyType | fileType | Parser |
|---|---|---|
| 0 | 0 | DailyRecordParser (steps/HR/etc. minute records) |
| 0 | 1 | DailyReportParser |
| 2 | - | DaytimeSleepParser |
| 3 | - | NightSleepParser |
| 5 | - | UserProfileParser |
| 6 | - | ManualMeasureParser (blood pressure, temperature, etc., see data classes) |
| 8 | - | AllDaySleepParser |
| 9 | - | AbnormalRecordParser |
| 10 | - | WeightRecordParser |
| 11 | - | EcgMeasureParser |
Sport files: `getSportRecordParserInstance` / `getSportReportParserInstance` / `SportGpsParser` / `RecoverRateRecordParser` choose among ~25 sport-specific record and report parsers (outdoor run/step/no-step, biking, swimming, diving, golf, ski, triathlon, yoga, HIIT, rope skipping, rowing, climbing, ball sports, free training...). Sport type numeric values were not enumerated (UNKNOWN). Native algorithm libs (`libjni_xiaomi_sleep_algorithm`, `libsleep_*`, `libjni_gps_algo`, `libHealthCare`) post-process data after parsing; they are not part of the wire format.

The eco (`com.xiaomi.fit.fitness.eco.*`) duplicate of this pipeline exists for a second device family (UNKNOWN which).
Sleep write-back to band: type 8 id 41 (`SleepSegmentUtils#writeBackSleepToDevice`). Vitality data: 8/51 (`MiVitaliyDataSender`).
Huami path (Amazfit-style devices): `HuamiApiImpl` exposes syncActivityDataFromDevice, startSyncGpsData/PaiData/PressureData/AtrialFibData/FirstbeatData, getDailyData; separate protocol (`com.xiaomi.hm.health.bt.*`, 190 protobuf classes under `...bt.proto`). Probably not used by Smart Band 11 (INFERRED).

## 6. Firmware (OTA) and watch-face transfer (identification only)

- OTA orchestration: `com.mi.fitness.checkupdate.ota.*` (`OtaExecutor`, `GeneralOtaExecutor`, `HyOtaExecutor`, `SilentUpgradeManager`), senders `DeviceSender` / `EcoDeviceSender`.
  Control commands: System type 2 ids 4 (force-upgrade notice) and 5 (prepare OTA, wgg); mass control 22/1 for silent upgrade; actual image bytes go on OTA task type 0x69 (L2 channel 6; V1: chars 0x56/0x57) or on mass channel 0x68 (`MassDataDispatcher`, 4096-byte default segments). Which route is used per model: UNKNOWN. `libbsdiffpatch.so` ships in the APK; whether it is used for firmware/resource diffs is UNKNOWN.
- Watch-face install: `com.xiaomi.fitness.watch.face.install.*` (`FaceInstallBleImpl`, `FaceInstallBleV1Impl`, `FaceInstallBleV2Impl`, `FaceInstallHuamiImpl`, `FaceInstallController`). Control: type 4 ids 1 (set), 2 (delete), 4 (pre-install, qyh f6 = oyh), 10 (list), 11 (edit request). Data transfer via `DeviceContactImpl#sendFile` / mass channel. `wear.datatransfer.data.data.TransferFileType` has `WatchFaceWallPaper` (a different transfer SDK for WearOS-type devices).
- No signature or DRM check was bypassed or examined. Nothing here is to be reproduced for writes until read paths are verified on hardware.

## 7. Model/device-type differences

- `com.xiaomi.wearable.core.DeviceInfo` type enum (`DeviceInfo.TYPE_*`): WEAROS 1, BLE_WATCH 2, BLE_BAND 3, BLE_ECG 4, HUAMI 5, DUAL_WATCH 6, DUAL_BAND 7, JUMP_SCALE 11 (0xB), GLUCOSE_METER 12 (0xC). A Smart Band would be BLE_BAND (3) or DUAL_BAND (7): INFERRED, no numeric product-id mapping exists in code (product records come from the cloud and `ProductManager`).
- DeviceInfo also carries `model` string, `productId`, `privateUUID` (per-device GATT UUID strings), `accessType`, `oob`, `requestBond`, `createBondWithoutDialog`, `retryStrategy`.
- Binder classes per generation/path: `WearBinderV1`, `WearBinderV2`, `LocalWearBinderV2`, `PSKWearBinderV2`, `WearOSBinderV2/WearOSDeviceBinder`, `HuaMiDeviceBinder`, `BloodSugarDeviceBinder`, `BluetoothDeviceBinder` (auth worker covers details). Auth classes `WearAuthV1/V2`.
- Protocol generation switch: GATT 0xFE95/0x0050 version reading selects BleTaskQueueV1 vs V2 (section 2). `DeviceApiCall.getDeviceCapability()/V2` and `CapabilityManager` hold capability bit masks (e.g. `CAPABILITY_SUPPORT_LYRA = 0x800`); the capability exchange message and bit meanings are UNKNOWN. `Lyra` = additional channel (L2 ch 8, 0x70) with its own service `LyraService`.
- Model strings present in dex: `mijia.watch.band01`, `mijia.watch.v1` (MTU workaround), `xiaomi.watch.band1/band1A/band1S/band2/mars`, `miwear.watch.n66cn/n66nfc/m66`, `mock.miwear.product.demo`, old Mi Band 5/6/7 marketing names. Smart Band 11 identifier: UNKNOWN (likely supplied by cloud product list; not in the APK).
- Model-specific per-feature branching is mostly via cloud "feature"/product flags, not by model constants (observed names like `getSpecificModel`, `isSupportLargeMtu`, `Feature` bean in `device.manager.export.bean`). Details UNKNOWN.

## 8. Reconstruction implications (for the independent implementation)
1. A minimal read-only client needs: scan/connect, read 0xFE95/0x0050, then (V2) subscribe 0xFE95/0x5E, write 0xFE95/0x5F; implement L0/L1 framing (magic A5A5, CRC16), L1START handshake, ACK handling; then auth (other worker) before any PROTO command.
2. Command database: protobuf `Command{type=1, id=2, oneof payload=3..25}`; message definitions must be derived independently, leaf-by-leaf, from observed traffic or by field-number tracing, never copied.
3. Read-only first targets: type 2 id 1 (battery), 2/2 (device info), then health id lists 8/1 and 8/2. Writes (time, settings, OTA, faces) wait until read operations are verified on the device.

## 9. Open questions
1. CRC16 polynomial/seed and the table in `CRCUtil` (extract constants).
2. Exact L1 start-handshake payloads and which config TLVs the band sends; MTU requested value.
3. Encryption mode and key/IV/counter handling in `CipherApiCall` (auth worker may cover).
4. Meaning/layout of the 0x0050 read value beyond the first 3 version bytes; V1 data-type prefix byte.
5. Leaf protobuf fields for hhg (System, 22 members), wn6 (Health, 30 members) and others; reply message shapes.
6. Which task type/channel (OTA 0x69 vs MASS 0x68) is used for Band-class firmware and watch faces; chunk and ack protocol on the mass channel.
7. Whether Smart Band 11 uses Mi Wear V2 (0xFE95/0x5E,0x5F) or a newer variant; no 11-specific identifier exists in the APK.
8. Sport type id table and per-file binary layouts (parser classes are readable Kotlin/Java; extraction pending).
9. Event (band-initiated) ids: find phone, sport start/stop, music keys. Handlers are registered via `addDeviceDataHandler`; not enumerated.
10. Role of `libcentralclient.so`, `libDeviceSettings.so` (the latter is Alexa AVS settings, VERIFIED by exports; the former not examined) and `libmicontinuity_sdk.so`.

---
## PM review (2026-12-01)
Spot-check: `i73.<clinit>` decompiled via REA (`ev_94ae02cf815f22e2738a6febe2a9d34ca806ca9bb224fc4627b7ef6ce5de0acb`) builds 14 static UUIDs through `kch.a(int)`:
0xFE95 (service), 0x50, 0x51, 0x52, 0x53, 0x54, 0x55, 0x56, 0x57, 0x58, 0x59, 0x5A, 0x5E, 0x5F. Matches the GATT table above — **VERIFIED**.
Everything in this file remains static-only; no band traffic has been captured yet.

---

## 9. PM-requested details (CRC16, header, CCM, L1 start)

Worker 3, APK 9.8.348i. Machine-readable twin: `docs/REA/protocol_params.json`. Evidence ids are REA `ev_` prefixes (full ids in tool output).

### 9.1 CRC16 in the L1 header — VERIFIED
- `com.xiaomi.wearable.utils.CRCUtil#CRC16(int, byte[])` (`ev_deb98714…`). **The int argument is the byte count, not a seed**: callers pass `payload.length`. The accumulator starts at 0.
- Table `TABLE_16` (`CRCUtil#<clinit>`, 256 ints, read from smali): table[1]=0xC0C1, table[128]=0xA001. It equals the table generated from reflected polynomial 0xA001 (normal form 0x8005), checked in Python for all 256 entries.
- Update step: `crc = TABLE_16[(crc ^ b) & 0xFF] ^ (crc >>> 8)`. No final XOR. Result is truncated to a short and stored little-endian.
- Catalogue name: **CRC-16/ARC** (a.k.a. LHA, IBM). width 16, poly 0x8005, init 0x0000, refin true, refout true, xorout 0x0000. Check("123456789") = **0xBB3D** (computed locally).
- Seeds: DataPacket `<init>` (`ev_c62bf037…`), `CMDPacket$Companion#createCmdHeader` (`ev_27906e83…`) and receive-side `TransportL0#packetAssemble` (`ev_c630aa05…`) all use the same function with init 0. ACK/NAK packets: `ACKPacket` was not decompiled for this item; ACKs carry no payload in the paths seen, so their CRC is over an empty payload (0x0000). INFERRED.
- Covered bytes: **payload only** (bytes 8..8+len). The 8-byte header is not covered. For CMD packets the payload is `cmd byte || TLVs`, so the cmd byte is covered.
- Receive quirk (OBSERVED, `packetAssemble`): on CRC mismatch the code logs "crc error", pops one byte and calls `flushHeader`, but control then falls through to pop the whole packet and deliver it to L1. A reimplementation should simply drop on mismatch.
- Two other `CRCUtil` copies (`com.xiaomi.miot.ble`, `com.xiaomi.fitness.common.utils`) have the same member set. Only `wearable.utils` was decompiled.

### 9.2 L1 header bytes 0-7 — VERIFIED (`L1Packet#getBytes` `ev_9d1303d3…`, `L1Packet$Header$Companion#get` `ev_7f839ef0…`)
| Off | Size | Field |
|---|---|---|
| 0 | 2 | magic A5 A5 (LE short -23131) |
| 2 | 1 | `(frx << 4) | type`; type = low nibble (0 NAK, 1 ACK, 2 CMD, 3 DATA); frx = bit 4 only (`(b >> 4) & 1`); bits 5-7 ignored on read, zero on write |
| 3 | 1 | seq, unsigned 8-bit (wraps at 256) |
| 4 | 2 | length, u16 LE, **payload bytes only** (header excluded) |
| 6 | 2 | crc16, LE |
Constructors for DataPacket and CMD headers write magic 0, frx 0, seq 0 as placeholders; the sender fills magic and seq later (UNKNOWN where exactly; not needed for a client that sets them itself).

### 9.3 Encryption — CORRECTION: V2 data path is AES-CTR, not CCM — VERIFIED
`dse` AES-CCM (BouncyCastle) and the V2 session cipher are different things:

**A. V2 encrypted L2 packets (`TaskQueueV2#enqueue` `ev_c3770836…`, `#dispatchMessage` `ev_b7d4733d…`)**
- `CipherApiCall#encryptDataV2` / `#decryptDataV2` call `q0#b` / `q0#a` = `AES/CTR/NoPadding` (`ev_39092c1e…`, `ev_25dddafb…`). Smali (classes11.dex) confirms both the key and the IV argument are the same 16-byte array.
- app→band: key = IV = `mAppKey` (okm[16..32)). band→app: key = IV = `mDeviceKey` (okm[0..16)). No tag, no AAD, no counter, no nonce, no length prefix. Ciphertext length equals plaintext length.
- Consequence: each packet restarts the CTR keystream from the same IV (keystream reuse). This is the app's behaviour; it matters for interop, not for us to copy as a design.
- Which packets: L2 op code 2 = encrypted, 1 = plain (`getOpCode`). `needEncrypt(type)` is true only for task types 101 and 112 (`ev_e10d466c…`); the receive side keys off the op code in the L2 header.
- So the "tag length / nonce / counter" questions have no answer for V2: **no tag, no nonce, no counter**.

**B. AES-CCM (used by the V1 queues and the auth exchange)** — `CipherApiCall#encryptData(int,byte[])` (`ev_ddd06418…`) / `#decryptData` (`ev_68fdf1ad…`); callers `BleTaskQueueV1#run`, `SppTaskQueueV1#buildSppPacket`; `dse#d/a` (`WearAuthV2#k` also calls `dse#d`).
- Library: BouncyCastle CCM (`dse#g`, `ev_1699db31…`) with AES, **MAC size 32 bits (4 bytes)**, AAD = null/empty (`dse#d` -> `dse#e(...,null)`, `dse#a` -> `dse#b(...,null)`). `dse#f` encrypt returns ciphertext and 4-byte MAC concatenated; `dse#b` splits the last 4 bytes as MAC (`ev_a01505fa…`).
- Nonce: 12 bytes, built little-endian: `IV(4) || 0x00000000 (4) || counter(4)`; counter is zeros when the counter is not used. app→band IV = `mAppIV` = okm[36..40) (`m`); band→app IV = `mDeviceIV` = okm[32..36) (`l`). Source: `WearAuthV2#k` smali stores okm[0..16)->j, [16..32)->k, [32..36)->l, [36..40)->m, and `WearAuthV2$2#onCallback` (`ev_84911e55…`) calls `updateKeys(j,k,l,m)` = (deviceKey, appKey, deviceIV, appIV) (`ev_9f125b52…`).
- Keys: app→band = `mAppKey` (okm[16..32)); band→app = `mDeviceKey` (okm[0..16)).
- Counter (`hk3`, `ev_710cb707…`, `ev_023a90f6…`, `ev_b8b97a5b…`, `ev_cb2c2793…`): used only when type == 101 (`shouldCheckCounter`, `ev_121d30d3…`) and only for app->band encrypt. 32-bit value = (high16 << 16 | low16); `a()` increments the low 16 bits and carries into the high 16 bits when the low half wraps from 0xFFFF to 0 (a plain 32-bit +1). Counter is incremented BEFORE each encrypt, so the first packet uses 1. The 4 counter bytes in the nonce are LE (low16 LE, high16 LE).
- Wire prefix: when the counter is used, a 2-byte LE short (`hk3#b`, low 16 bits) is prepended to `ciphertext||mac`. The band's own counter is separate (`hk3#d/c/f`, fields c,d): on receive for type 101 the band's low16 comes in the first 2 bytes and `hk3#f` rejects non-increasing values (replay check); nonce uses the device counter bytes. Note the decompiled expression for reading the 2 prefix bytes looks mangled (possible decompiler artifact); verify against a capture. Direction counters are separate (app vs device), persisted via `e71`.
- All other types: counter bytes = 0, no prefix.
- Status: A VERIFIED; B VERIFIED except the byte-assembly of the prefix read (INFERRED) and carry detail.

### 9.4 L1 start handshake — VERIFIED
- App sends `L1START_REQ` (cmd byte 1) from `TransportV2#sendCmd` (`ev_8a3fabd9…`) via `TransportV2#prepare`/`TaskQueueV2#sendStartRequest` (`ev_5f312e25…`). It re-arms a delayed message (what 200 does on timeout: retry; delay constant UNKNOWN).
- Payload = `CMDPacket$Companion#createCmdData` (`ev_5539af10…`), 21 bytes, TLV = type u8, length u16 LE, value:
  - type 1 VERSION, len 3: 01 00 00
  - type 2 MPS, len 2: 0xFC00 LE = 00 FC
  - type 3 TX_WIN, len 2: 0x0020 LE = 20 00
  - type 4 SEND_TIMEOUT, len 2: 0x2710 LE = 10 27
  DEVICE_TYPE (5) and DEVICE_NAME (6) are not sent in the start request.
- Full request packet hex shape: `A5 A5 02 <seq> 16 00 <crc LE> 01 | TLVs` (len = 22 = cmd byte + 21 bytes).
- RSP (`TransportL1#onReceiveL1StartRSP` `ev_d4ded227…`, `#handleConfig` `ev_4b7bad24…`, `#configTypeProcess` `ev_26790aa8…`): parses the same TLV list after the cmd byte. Applied: MPS -> `control.setRemoteMPS` (2 bytes), TX_WIN -> `setRemoteTXWindow`. VERSION and SEND_TIMEOUT are only logged, not applied. Unknown types are logged. Then `setCmdExchanged(true)`, `cmdDataReceiver.onCmdReceive()`, `runNext()`.
- If the band sends L1START_REQ itself, app replies L1START_RSP with the same default TLVs (`onReceiveL1StartReq`, `ev_e0ec7e62…`).
- Sizes: the earlier doc's "remote TX window default 4" remains the pre-RSP default (`SAR_DEFAULT_TX_WIN_REMOTE`).

### 9.5 Resolved from section 8 open questions
- Open question 1 (CRC16 constants): resolved above.
- Open question 2 (start payloads): app side resolved; the band's actual RSP values still need a capture (UNKNOWN).
- Corrects the PM note that V2 uses AES-CCM with HKDF-derived l/m nonce bases: the HKDF split is right, but CCM is used by V1 paths only; V2 uses AES-CTR with IV = key.

### PM review of §9 (2026-12-02)
- AES mode strings in dex: `AES/CTR/NoPadding` present (classes5, classes6) — VERIFIED.
- `q0.b(key, iv, data)` = `Cipher AES/CTR/NoPadding` with separate key and IV params; `CipherApiCall#encryptDataV2` calls `q0.b(mAppKey, mAppKey, input)` — key reused as IV — **VERIFIED by PM decompile**.
- **Security observation:** within one session every V2 encrypted packet in a given direction uses the same AES-CTR keystream (fixed key, fixed IV, no counter). Two packets XORed reveal the XOR of their plaintexts, and there is no integrity tag. This is a property of the band protocol; an interoperable client must match it. OpenBand mitigates what it can: short sessions, no logging of raw ciphertext, and integrity relies on the L1 CRC only, so input parsing must be defensive.
- CRC-16/ARC parameters accepted (standard catalogue check value 0xBB3D). OpenBand will **drop** packets with CRC mismatch (unlike the original, which logs and continues).
- ARCHITECTURE.md updated: V2 data path = AES-128-CTR (key = IV), CCM only for V1 queues and the auth exchange.
