# Feature investigation: device discovery ("Add device" BLE scan), Mi Fitness 9.8.348i

Static analysis only. The APK was never executed. Labels: VERIFIED (seen in code with a citation), INFERRED (follows from verified code but has no runtime check), UNKNOWN.
Target: `/home/user/mifitness-apk/mifitness-9.8.348i.apk` (SHA-256 `42958d45…2a33`, see WORKER_BRIEF). Sources:
- JADX decompilation through REA (`rea inspect-android-method`, jadx-headless-mcp 0.8.0). Each evidence id below is the REA result for the cited method.
- apktool smali/resource decode (own run, scratchpad only, not committed) for constants and cross-references.
- A byte scan of every APK zip entry, plus the nested asset zips, for the band-name search in section 5.

Package abbreviation: `scan.` = `com.xiaomi.fitness.device.manager.ui.scan`.

> Correction to `device_management.md` s1, which says "Scan filter: GATT service 0xFE95". The Add-device scan uses **no ScanFilter**. 0xFE95 is matched in software against advertisement service data (section 2).

## 1. Scan entry, filters and settings

| # | Finding | Label | Source |
|---|---------|-------|--------|
| 1.1 | `ScanDeviceViewModel#startSearch` has two paths. With no product chosen (`deviceInfo == null`) it calls `searchBleByNamePrefixAndMiBeacon()`. With a product chosen on the Add-device list it calls `searchBleSpecial(deviceInfo)`. | VERIFIED | `scan.ScanDeviceViewModel#startSearch`, ev_805cd72de207a6e46c499e0ab21bc918c03fb736f61ec42f9cbbf5b4f2f8e483 |
| 1.2 | The generic path walks the product catalogue (`ProductManagerInternal#getDeviceInfoList`). Products of type 1 (WearOS) or 5 (Huami) contribute their `bltNamePrefix` to a name list. Types 2/3/6/7 (BLE watch, BLE band, dual watch, dual band; `isWearProduct`) contribute `productId` plus `productIds` to a "wear product id" list. All other types, plus Eco products, go to a "local product id" list. | VERIFIED | `ScanDeviceViewModel#searchBleByNamePrefixAndMiBeacon` ev_f6690b28…; `#isWearProduct` ev_5bfd8c04…; type constants in `com.xiaomi.fitness.device.manager.bean.Product` (`TYPE_WEAROS=1, TYPE_BLE_WATCH=2, TYPE_BLE_BAND=3, TYPE_HUAMI=5, TYPE_DUAL_WATCH=6, TYPE_DUAL_BAND=7`) |
| 1.3 | Those three lists become three software "recognizers": `NameRecognizer(names)`, `BeaconRecognizer(wearIds, checkRegistered=true)` and `LocalBeaconRecognizer(localIds)`. The Kotlin default-args constructor forces `checkRegistered=true` because mask bit 2 overrides the literal `false`. | VERIFIED | `scan.ScanManager#searchBleByNamePrefixOrMiBeacon` ev_ae46c985…; `BeaconRecognizer.<init>(List,Z,I,DefaultConstructorMarker)` smali (`and-int/lit8 p3,0x2` sets `p2=1`) |
| 1.4 | `searchBleSpecial`: WearOS and Huami products scan by name prefix only. Models in `FILTER_PRODUCT_MODEL` (contains `yunmai.scales.ms3001`) use the MiJia SDK scan, except on Play builds. Every other product, Xiaomi bands included, uses `searchBleByMiBeacon(productIds or [productId], checkRegistered = !isSportMachine)`. | VERIFIED | `ScanDeviceViewModel#searchBleSpecial` ev_d9fdcb9b…; `ScanManager#searchBleByMiBeacon` ev_6e8d1c9d… |
| 1.5 | **The scan has no ScanFilter.** `ScanManager#searchByRecognizers` starts the Nordic scanner compat (`no.nordicsemi.android.support.v18.scanner.a#b(List,ScanSettings,callback)`) with `null` as the filter list. Every advertisement is delivered to the app and checked in software. | VERIFIED | `ScanManager#searchByRecognizers` ev_88e9ffed…; `ScanManager$searchByRecognizers$3#invokeSuspend` smali (`const/4 v2,0x0` passed as the List) |
| 1.6 | ScanSettings are `new ScanSettings.b().d(false).j(2)`. `j(int)` writes field `a`, range-checked -1..2 with the message "invalid scan mode", so it is `setScanMode(SCAN_MODE_LOW_LATENCY=2)`. `d(boolean)` writes field `f`, which defaults to `true` and sits just before the PHY field (default 0xff). It is most likely `setLegacy(false)`, which also accepts extended (BT5) advertising. | scan mode VERIFIED; legacy=false INFERRED (field order matches Nordic `ScanSettings.Builder`) | `ScanManager#searchByRecognizers` ev_88e9ffed…; `no/nordicsemi/.../ScanSettings$b.smali` `<init>`, `j(I)`, `d(Z)` |
| 1.7 | Scan timeout is 30 000 ms (`postDelayed(..., 30000L)`). In parallel, `searchOnlyMijia` runs the MiJia SDK scan (30 s); it returns immediately on Play-channel builds. | VERIFIED | `ScanManager#searchByRecognizers` ev_88e9ffed…; `ScanManager#searchOnlyMijia` ev_5b2fc417… |
| 1.8 | Each scan result is passed to every recognizer in turn: Name, then Beacon, then LocalBeacon. Every non-null result is posted to `onFound`. A single advertisement can therefore produce more than one hit. Later de-duplication by address happens in the view model (1.9). | VERIFIED | `ScanManager#recognizeSearchResult$lambda$3` ev_5d95eafd… |
| 1.9 | `onFound` processing: | VERIFIED | `scan.ScanDeviceViewModel$mSearchCallback$1$1#invoke(BleDevice)` smali; `#isDeviceValid` ev_5cdf9309…; `#addScanItem` ev_ed97a29e… |
| | • `productId == 0` is logged as "is invalid ble device". | | |
| | • The product is looked up by model. | | |
| | • `isDeviceValid` checks that the product matches the chosen product id(s), unless nothing was chosen or `scanMode==1`. | | |
| | • `isExist(address)` removes duplicates. | | |
| | • The device is then added to the visible list. | | |
| 1.10 | Other ScanFilter users exist in the APK but are not in the band Add-device path: blood-sugar `BtScanner`, Polar SDK, Google wear companion, and MiJia `BleScanCenter`/`BleScanOption` (obfuscated `hbj`/`ecj` in classes10, which build name/address/service-UUID filters for the MiJia SDK). | VERIFIED (existence) / INFERRED (not used for bands) | smali cross-reference of `ScanFilter$Builder;-><init>` and Nordic `a;->b(List…)` callers |

## 2. Advertisement parsing (MiBeacon, service data 0xFE95)

Parser classes: `scan.beacon.BeaconParser`, `scan.beacon.PacketReader`, `scan.recognize.BeaconRecognizer$Companion`, and the model class `com.xiaomi.fitness.mijia.sdk.data.AdvPacket`.

| # | Finding | Label | Source |
|---|---------|-------|--------|
| 2.1 | The raw scan-record bytes (`ScanRecord#getBytes`, obfuscated `fge#b`) are split into AD structures, each `[len][type][len-1 bytes]`. | VERIFIED | `BeaconParser#parseBeacon` ev_686b473a…, `BeaconParser#parse` ev_d99457c1… |
| 2.2 | Only AD type **0x16 (22, Service Data, 16-bit UUID)** whose first little-endian u16 is **0xFE95 (65173)** is parsed. The parser stops at the first one that parses. | VERIFIED | `BeaconRecognizer$Companion#parse(BeaconItem)` ev_dfbb67c5…, `#parseBeacon` ev_e2908cc6… |
| 2.3 | The reader is little-endian. `getBit(n,i)` returns bit `i` of `n`. `getInt(n,s,e)` returns bits `s..e` of `n` inclusive. | VERIFIED | `PacketReader#<init>` ev_be6a3598…, `#getBit` ev_f7606151…, `#getInt` ev_351abe56…, `#getShort` ev_1d2aa93d… |

Byte layout of the service-data payload as the app reads it. Offsets count from the start of the AD data, so the UUID is at offset 0. This layout is VERIFIED from `BeaconRecognizer$Companion#parse(PacketReader)` ev_97b708fd….

| Offset | Size | Field (app name) | Notes |
|---|---|---|---|
| 0 | 2 | UUID | `95 FE` (0xFE95, LE) |
| 2 | 1 | frame control, low byte | bit2 `bondNew`, bit3 `encrypted`, bit4 `withMac`, bit5 `withCapability`, bit6 `withEvent`, bit7 `withMesh`. Bits 0–1 are not read. |
| 3 | 1 | frame control, high byte | bit0 `registered`, bit1 `bindingCfm`, bits2–3 `authMode`, bits4–7 `version` |
| 4 | 2 | `productId` | u16 LE. This is the key used to identify the product. |
| 6 | 1 | `frameCounter` | |
| +6 | 6 | `mac` (if `withMac`) | Bytes arrive in reverse order and are printed MSB-first as `AA:BB:…`, i.e. stored little-endian. |
| +1 | 1 | capability (if `withCapability`) | bit0 connectable, bit1 centralable, bit2 encryptable, bits3–4 `bindable`, bit5 ioCapability |
| +2 | 2 | combo key (if `isComboPacket`) | `isComboPacket` = bindable==3 and version>=3. See 2.5: never reached in practice. |
| +2 | 2 | IO capability (if capability bit5) | Byte 1: input bits0–3, output bits4–7. Byte 2 is skipped. |
| var | var | event/object (if `withEvent`) | version>=5: `len` u8 then `id` u8. Older: `id` u16 then `len` u8. Then `len` bytes are skipped. |
| var | 3+4 or 3+1 | extended frame counter + MIC (if `encrypted`) | MIC is 4 bytes for version>=4, else 1. See 2.5. |
| var | 2 | mesh (if `withMesh`) | pbType bits0–1, state bits2–3, version bits4–7; then 1 byte skipped |

| # | Finding | Label | Source |
|---|---------|-------|--------|
| 2.4 | The MAC field uses `PacketReader#getMac`, which reverses the 6 bytes. The app copies it into `BleDevice.mac`. The connect address used is the Android `BluetoothDevice#getAddress`, not this field. | VERIFIED | `PacketReader#getMac` ev_ad8c4f07…; `BeaconRecognizer#recognize` ev_1cc9ad21… (`new BleDevice(address, beacon.getMac(), productId, model, packet, name, rssi, false)`) |
| 2.5 | Parser quirk: `frameControl` is attached to the `AdvPacket` only at the very end of parsing, and its default is `null`. As a result, `isComboPacket()` is always false during parsing, so the combo key is never read. For **encrypted** frames, `getFrameControl()` returns `null`, `checkNotNull` throws, and the exception is caught ("beacon parser exception 2"), so `frameControl` stays `null`. `isRegistered()` and `isBondNew()` then return false for encrypted frames. | INFERRED (static reading of smali and decompiled code; no runtime check) | `BeaconRecognizer$Companion.smali` lines with `isComboPacket` (≈368), `getFrameControl` (≈555), `setFrameControl` (≈677); `AdvPacket` default-ctor smali (mask bit 1 sets `frameControl=null`) |
| 2.6 | Name fallback: if the OS gives no device name, `parseName` walks the raw AD structures and returns the trimmed UTF-8 text of AD type 0x08 or 0x09 (short or complete local name). | VERIFIED | `BeaconRecognizer$Companion#parseName` ev_a1856f31… |
| 2.7 | **Manufacturer data is not used to identify Xiaomi bands.** No 0x038F (Xiaomi, 911) manufacturer lookup is in the scan path. The only manufacturer-data read in that path is company **0x00E0** (Google, `NameRecognizer.GOOGLE_MANUFACTURE`) in `parseM61PhoneSwitching`, used for the WearOS M61 watch: bytes `[0]=8,[1]=20,[2]=0` and bit1 of `[7]`. `0x38f` occurs only in packed array-data tables in obfuscated `t1c`/`v1c` (classes5), not in scan code. | VERIFIED (scan path); INFERRED (t1c/v1c unrelated) | `NameRecognizer#parseM61PhoneSwitching` ev_52e9d791…; smali grep |
| 2.8 | `NameRecognizer` rejects a name match if the record also has service data with UUID **0xFDAB (64939)** ("unlock beacon"). | VERIFIED | `NameRecognizer#isUnlockBeacon` ev_8b2868b4… |

## 3. From advertisement to product (model)

| # | Finding | Label | Source |
|---|---------|-------|--------|
| 3.1 | `BeaconRecognizer#recognize` steps: | VERIFIED | `BeaconRecognizer#recognize` ev_1cc9ad21… |
| | 1. Parse the 0xFE95 frame. | | |
| 3.2 | 2. Apply `isAvailable` (section 4). | | |
| 3.3 | 3. If an id list is set, require that it contains `productId`. | | |
| 3.4 | 4. Find the `WearableProduct` with the same `productId`, falling back to `EcoProduct`. | | |
| 3.5 | 5. Require product `status` not 0 (NONE) or 4 (SOLD_OUT) and a non-empty `model`. | | |
| 3.6 | 6. Emit `BleDevice(address, mac, productId, model, packet, name, rssi)`. | | |
| | **Identification is by the 16-bit `productId` alone.** The name plays no part for MiBeacon products. | | |
| 3.7 | `NameRecognizer#recognize` steps: | VERIFIED | `NameRecognizer#recognize` ev_c7b0214d…; `NameRecognizer` smali string constants |
| | • Match `name.startsWith(prefix)` for each catalogue prefix, or one of the special cases: `fitMiSmartBand5` ("Mi Smart Band 5"/"Kongming"), `fitMiSmartBand6` ("Mi Smart Band 6"/"Pangu"), `fitMiSmartBand7` ("L66"/"Xiaomi Smart Band 7"), `fitL61W` ("m61w"/"m61t", "xiaomi ", "M2233W1", "M2234W1", "Xiaomi Watch 2", "Xiaomi Watch 2 Pro"), `fitM61C`. | | |
| | • Look up the product whose `bltNamePrefix` equals the prefix. | | |
| | Only type 1/5 prefixes are fed in (1.2), so this path covers WearOS and Huami-protocol devices, e.g. Band 5/6/7, not miwear bands. | | |
| 3.8 | The product catalogue is **not** in the APK for bands. `ProductManagerRemoteImpl` loads asset `config/product_<region>.json` at app create ("app create loadFromAsset:"). The shipped `assets/config/product_zh_cn.json` holds a single 2019 product (`xiaomi.watch.mars`, pd_id 1711). The catalogue is refreshed from the cloud through `DeviceApiService#getProductConfig` (`product/get_config_info`) and `#getProductConfigByCategory` (`product/get_config_info_by_category`), and kept with a last-modify time. | VERIFIED | `com.xiaomi.fitness.device.manager.remote.ProductManagerRemoteImpl` strings; `com/xiaomi/fitness/device/manager/api/DeviceApiService.smali` annotations; `/home/user/mifitness-apk/extracted/assets/config/product_zh_cn.json` |
| 3.9 | Catalogue fields used by discovery: `pd_id` (productId), `pd_type` (type, see 1.2), `model`, `blt_name` (`bltNamePrefix`), `status_android`, `productIds`/`groupId`. The field names come from the asset JSON and the debug `ProductInterceptor` sample. The `productIds`/`groupId` mapping is inferred from the getters. | VERIFIED (field names) / INFERRED (JSON-to-getter mapping) | asset JSON; `com.xiaomi.fitness.debug.http.ProductInterceptor` (debug mock for `mijia.watch.m61c`, pd_id 16648) |

## 4. Does the advertisement have to say "pairable"?

| # | Finding | Label | Source |
|---|---------|-------|--------|
| 4.1 | `BeaconRecognizer#isAvailable` returns **false** only when `checkRegistered` is true, the frame has `registered` set (FC high-byte bit0), and `bondNew` is not set (FC low-byte bit2). Otherwise it returns true. In the Add-device flow `checkRegistered` is true for bands (1.3, 1.4). So a band that advertises "registered" without "bondNew" is hidden. All other combinations are shown. | VERIFIED | `BeaconRecognizer#isAvailable` ev_eb48f9ee… |
| 4.2 | `LocalBeaconRecognizer#isAvailable` always returns true. | VERIFIED | ev_9003b22f… |
| 4.3 | Capability `bindable`, `bindingCfm`, `authMode` and `connectable` are parsed but are **not** checked anywhere in the scan or list path. The only consumers of `AdvPacket` are the recognizers, the MiJia scan (`isRegistered`), and `ScanDeviceActivity`, which passes the packet to `EcoBindDeviceManager#shouldEcoDeviceBindActivity` for sport machines. | VERIFIED (cross-reference of all `AdvPacket;->` getters in smali) | smali grep |
| 4.4 | Extra conditions to appear: a non-zero `productId` that is in the cloud catalogue with status not NONE or SOLD_OUT; a match to the chosen product when the user started from a specific product; not already listed (by address). | VERIFIED | 1.9, 3.6 |
| 4.5 | Because of the parser quirk in 2.5, encrypted frames never count as "registered", so they are not filtered out by 4.1. | INFERRED | 2.5 |

## 5. Band 8/9/10/11 identifiers

| # | Finding | Label | Source |
|---|---------|-------|--------|
| 5.1 | **No "Band 8", "Band 9", "Band 10" or "Band 11" string exists in the APK, in any language.** The search covered every zip entry, UTF-8 and UTF-16LE, with case-insensitive patterns for `band ?(8\|9\|10\|11)`, `手环 ?(8\|9\|10\|11)`, `手环八/九/十`, `Bande/Pulsera/Браслет N`, and `M2239/M2345/M2441/M2442/M2522`. It also covered the decoded `res/`, the decoded `assets/`, `/home/user/mifitness-apk/extracted/`, and the four nested `assets/*_ripple.zip`/`*_star.zip` (Lottie only). There were zero hits. The only numbered "Smart Band" strings are 5, 6 and 7 (`classes7.dex`, `classes8.dex`, `resources.arsc`: `Mi Smart Band 5`, `Mi Smart Band 6`, `Xiaomi Smart Band 7`, `Xiaomi Smart Band 7 Pro`, `小米手环5`). | VERIFIED (absence across all entries scanned) | own Python/grep scan of the APK; summaries in scratchpad `band_any.txt`, `band_strings.txt` |
| 5.2 | Band-family identifiers that do exist: | VERIFIED (string/constant); the codename-to-retail mapping is UNKNOWN unless stated | `com.xiaomi.fitness.device.manager.bean.Product` static fields; `DeviceModelExtKt#isL66/#isL67/#isM66`; sleep banner classes in `com.xiaomi.fitness.health.sleep.ui` |
| | • `HUAMI_BAND_7` = "Xiaomi Smart Band 7" and `HUAMI_BAND_7_PRO` = "Xiaomi Smart Band 7 Pro". `isL66` matches the prefix "Xiaomi Smart Band 7" but not the Pro, so L66 = Band 7. | | |
| | • `isL67` matches product id 0x1AE5 (6885). | | |
| | • `KONG_MING_NAME` = "Mi Smart Band 5". | | |
| | • `PAN_GU_NAME` = "Mi Smart Band 6". | | |
| | • `ZILONG_MODEL` = `mijia.watch.band01`. | | |
| | • `M66` = `miwear.watch.m66`. | | |
| | • `miwear.watch.n66cn` and `miwear.watch.n66nfc` appear in sleep-banner product lists. | | |
| | • `hmpace.bracelet.v3nfc/v4/v5h` are older Huami Mi Bands. | | |
| | • `xiaomi.watch.band1/band2` appear in the smarthome `DeviceFactory`. | | |
| 5.3 | Which of `miwear.watch.m66`, `n66cn` or `n66nfc` (if any) is Smart Band 8 or 9 cannot be decided from the APK. The prefix `miwear.` suggests the newer miwear generation. | UNKNOWN / INFERRED (prefix only) | — |
| 5.4 | Smart Band 8–11 are recognised purely by `productId` from the cloud catalogue. The app needs no band-specific code to discover a new band: a new `pd_id` entry with type 3/7 in the catalogue makes the 0xFE95 beacon match. | INFERRED (from 1.2 + 3.1) | — |

## 6. Implications for OpenBand (independent implementation)
- Scan with no filter, or with a software check for AD 0x16 / UUID 0xFE95. Read the u16 LE product id at offset 4 of the service data. Read FC bits `registered` and `bondNew` to judge whether the band is bindable. Do not rely on manufacturer data. (INFERRED)
- Use the Android address for GATT. The MiBeacon MAC field (if present) is the reversed 6-byte value. (INFERRED)
- The Band 11 `pd_id` must be captured from a real advertisement, for example a passive scan with nRF Connect. It is not in the APK. (UNKNOWN)

## 7. Open questions
1. Band 11 `productId` and the FC flags in its advertisement (registered, bondNew, encrypted, withMac, version): UNKNOWN, needs a passive BLE capture.
2. Whether Band 10/11 use BT5 extended advertising (the scan sets legacy=false): UNKNOWN.
3. The codename-to-retail mapping for m66/n66* and the Band 8/9/10/11 `pd_id`s live in the cloud catalogue (`product/get_config_info*`). They were not available offline: UNKNOWN.
4. Runtime confirmation of the encrypted-frame parser quirk (2.5): UNKNOWN.

## Appendix: full REA evidence ids (rea inspect-android-method, jadx-headless-mcp 0.8.0)
- `com.xiaomi.fitness.device.manager.ui.scan.ScanDeviceViewModel$mSearchCallback$1$1.invoke$lambda$1`: ev_e2de57efa672f726746a81a90a1a4e0f5b2393d9215ea5990d63af937bf7d3cf
- `com.xiaomi.fitness.device.manager.ui.scan.ScanDeviceViewModel$mSearchCallback$1$1.invoke.0`: ev_5f357b41c9c593a819f7e52b7db47a4dcb3bb9aed0fd5c02fb479761a15c61f1
- `com.xiaomi.fitness.device.manager.ui.scan.ScanDeviceViewModel.addScanItem`: ev_ed97a29e16e78d1c1605b8e0d9e686851c95fa4a595feef8c538d0673f018ba7
- `com.xiaomi.fitness.device.manager.ui.scan.ScanDeviceViewModel.attach`: ev_b071067dd1cb92fd614a355431a58375450ae07d4aa1c14174bda7b35f9bcdc5
- `com.xiaomi.fitness.device.manager.ui.scan.ScanDeviceViewModel.isDeviceValid`: ev_5cdf930916ca8e94a65738340d2c28389add1679613133b39e673a76a353eff9
- `com.xiaomi.fitness.device.manager.ui.scan.ScanDeviceViewModel.isWearProduct`: ev_5bfd8c0421371a970d7b1cf1381c5aa1228c7c36021c900c8fbd33e6e3bfd768
- `com.xiaomi.fitness.device.manager.ui.scan.ScanDeviceViewModel.searchBleByNamePrefix`: ev_78d85b82219fb9ac4796f9df346d2a6633b3a779ddc477512a7dba237b09acc8
- `com.xiaomi.fitness.device.manager.ui.scan.ScanDeviceViewModel.searchBleByNamePrefixAndMiBeacon`: ev_f6690b28a57eb5eccaaec98b498fbf3d0a61b3169d2b28b1c9cd290d82ddeb52
- `com.xiaomi.fitness.device.manager.ui.scan.ScanDeviceViewModel.searchBleSpecial`: ev_d9fdcb9b3da662378e7b7aa3ba173c9bcc2d5c8d8d284ce3d81adae3a875027b
- `com.xiaomi.fitness.device.manager.ui.scan.ScanDeviceViewModel.startSearch`: ev_805cd72de207a6e46c499e0ab21bc918c03fb736f61ec42f9cbbf5b4f2f8e483
- `com.xiaomi.fitness.device.manager.ui.scan.ScanManager.recognizeSearchResult$lambda$3`: ev_5d95eafd195622381b7730fb218c44caa47cb18e1b9506baca57171055bbe78b
- `com.xiaomi.fitness.device.manager.ui.scan.ScanManager.searchBleByMiBeacon`: ev_6e8d1c9d572482aa9e3e6749d93cdcf59de233d05d76fb2ef763277902eeb962
- `com.xiaomi.fitness.device.manager.ui.scan.ScanManager.searchBleByNamePrefixOrMiBeacon`: ev_ae46c9856d1564235fe557ec8d7a4ecd80bae64184dd40b54511b7e454da35f6
- `com.xiaomi.fitness.device.manager.ui.scan.ScanManager.searchByRecognizers`: ev_88e9ffed0011a5282886d9812b5594a92bda0dacfc742fff7a71b4985e2a031c
- `com.xiaomi.fitness.device.manager.ui.scan.ScanManager.searchOnlyMijia`: ev_5b2fc41716bf65faf83165abace8ee4077d343e7d84135f793d9cde9b6b76010
- `com.xiaomi.fitness.device.manager.ui.scan.beacon.BeaconParser.parse`: ev_d99457c1d19ef187fd79fd9761929e1be43044196596b3c4e077bd428f7e18cf
- `com.xiaomi.fitness.device.manager.ui.scan.beacon.BeaconParser.parseBeacon`: ev_686b473a60e19114322e403a7faf085ff6beeafa13135183456e73871e58020e
- `com.xiaomi.fitness.device.manager.ui.scan.beacon.PacketReader.<init>`: ev_be6a35981302e1e67d3ff9fcc385d0231fe233e98cbc89d9b9569e9e2f31d7b2
- `com.xiaomi.fitness.device.manager.ui.scan.beacon.PacketReader.getBit`: ev_f760615137a7469f18fc2ccf57381401e2ab14d4a51744187692c7d189bc0903
- `com.xiaomi.fitness.device.manager.ui.scan.beacon.PacketReader.getByte`: ev_5c5f0b3fab2333f5637a0b077680a7d6697285bb80e4f64f8b644875e4f50868
- `com.xiaomi.fitness.device.manager.ui.scan.beacon.PacketReader.getInt`: ev_351abe564474c89b59acf2fc16182dd917be56d0d833a4396c9808fdb991fd3e
- `com.xiaomi.fitness.device.manager.ui.scan.beacon.PacketReader.getMac`: ev_ad8c4f071a48689b435bdc7d393f2fb4f0afb0541a570e898fe3e5e2a675f196
- `com.xiaomi.fitness.device.manager.ui.scan.beacon.PacketReader.getShort`: ev_1d2aa93d71a8b65616ec0bfa5af0550cc7cf16fb91afbeac81b325ea333e14ee
- `com.xiaomi.fitness.device.manager.ui.scan.beacon.PacketReader.getShortString`: ev_e391c8688b3ecaba71fd4c55674f88fbfb4ca09226bd12106dd25e5cb15eed8a
- `com.xiaomi.fitness.device.manager.ui.scan.recognize.BeaconRecognizer$Companion.parse.0`: ev_97b708fdb72e22f12742eb5a5ccb1cb8af6b6fc3b803d2b2aa7d1a88b5f35c7a
- `com.xiaomi.fitness.device.manager.ui.scan.recognize.BeaconRecognizer$Companion.parse.1`: ev_dfbb67c5ed7679acff4f5f3ea7072b4abb4b77eefa521d29844a20a18130b78a
- `com.xiaomi.fitness.device.manager.ui.scan.recognize.BeaconRecognizer$Companion.parseBeacon`: ev_e2908cc61b3fdf2095944818670917215a637645c644f6a2d1e500f5c3e175af
- `com.xiaomi.fitness.device.manager.ui.scan.recognize.BeaconRecognizer$Companion.parseName`: ev_a1856f31a0569a6cb68d3302c4cdee6325c59f173babad2428e22ca00cbf7760
- `com.xiaomi.fitness.device.manager.ui.scan.recognize.BeaconRecognizer.isAvailable`: ev_eb48f9ee9157e3a266e688affb2e5fe466b410a721e6d51a37a0eb797b3fd724
- `com.xiaomi.fitness.device.manager.ui.scan.recognize.BeaconRecognizer.recognize`: ev_1cc9ad214cfacd497c05e66e24dbd495be863f4865afa61865eaa245d61b0f8d
- `com.xiaomi.fitness.device.manager.ui.scan.recognize.LocalBeaconRecognizer.isAvailable`: ev_9003b22f4ee55fff24b8957acfefe7b2ebc6841bcb86b4c76cbadb34b32290d9
- `com.xiaomi.fitness.device.manager.ui.scan.recognize.NameRecognizer.isUnlockBeacon`: ev_8b2868b4c45e88268211511a1a1eda5b313770ebf890ccdc1881ad2200e13532
- `com.xiaomi.fitness.device.manager.ui.scan.recognize.NameRecognizer.parseM61PhoneSwitching`: ev_52e9d791fe5fbcff462aa098d67a13a35f3f38793c1ebf4c0866243090f5ccb8
- `com.xiaomi.fitness.device.manager.ui.scan.recognize.NameRecognizer.recognize`: ev_c7b0214d5dc9a4320233570f471f8164b696507e7f5ba54132bf8182083b3a22
