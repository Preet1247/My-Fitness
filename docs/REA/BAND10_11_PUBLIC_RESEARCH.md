# Xiaomi Smart Band 10 / 11 (vs 8 / 9) — public BLE discovery and pairing facts

Research date: 2026-12-04. Scope: PUBLIC sources only (open-source code and web pages). No device or capture
was used. Nothing here is copied code. AGPL Gadgetbridge sources were read for facts only (names, UUIDs, behaviour).

## Evidence labels used in this file

| Label | Meaning here |
|---|---|
| VERIFIED (code) | Read by me in a cloned source tree. Path and commit are given. |
| OBSERVED (web) | Quoted from a web search result snippet. The page itself could not be fetched (see BLOCKED), so the wording is the search engine's extract of it. |
| OBSERVED (fork) | Read in a third-party fork of Gadgetbridge. It is not upstream and may differ from it. |
| INFERRED | My conclusion from the evidence above. Not stated by any source. |
| UNKNOWN | No public source found. |
| BLOCKED | The source exists but this session's network refused it. |

## Sources and access

| Id | Source | Status |
|---|---|---|
| S1 | `github.com/Freeyourgadget/gadgetbridge` (GitHub mirror), shallow clone, commit `a0948ee1`, 2024-12-22 | VERIFIED (code). The mirror is **stale**. It stops before Band 10 existed. |
| S2 | `github.com/ShawnXanz/gadgetbridge_xiaomipro10`, commit `f479821b`, 2026-12-03. Its README says "Upstream: Codeberg Freeyourgadget/Gadgetbridge", and its `CHANGELOG.md` carries the upstream changelog. | OBSERVED (fork). This is the most recent upstream-derived tree I could reach. |
| S3 | `github.com/YuiBai468/gadgetbridge-miband11`, commit `a5b0fca2`, 2026-10-06, "feat: add Xiaomi Smart Band 11 support and HTTP health push" | OBSERVED (fork). Third-party; it is **not** the upstream Band 11 implementation. |
| S4 | codeberg.org (upstream repo, issues #5029, #5323, #5537, #5606, PR #7054) | **BLOCKED**: curl got `CONNECT tunnel failed, response 403`; WebFetch got `ENOTFOUND codeberg.org`. |
| S5 | gadgetbridge.org (device wiki, pairing docs, blog) | **BLOCKED**: WebFetch got `ENOTFOUND gadgetbridge.org`. The content was seen only as search snippets. |
| S6 | mi.com spec and FAQ pages, news coverage | OBSERVED (web), from search snippets only. |

Upstream file layout changed after S1. Coordinators moved from `devices/xiaomi/miband9/` to
`devices/xiaomi/watches/` (S2, S3). Paths below are relative to
`app/src/main/java/nodomain/freeyourgadget/gadgetbridge/`.

## Shared Xiaomi-protobuf facts (Gadgetbridge), applying to all four bands

| Item | Value | Label / source |
|---|---|---|
| Discovery method | The device is matched by a regex on the advertised Bluetooth name (`getSupportedDeviceName()`). The BLE scan filter is built from the V1 service UUIDs in `XiaomiUuids`. | VERIFIED (code) S1 `devices/xiaomi/XiaomiCoordinator.java#createBLEScanFilters`; OBSERVED (fork) S2 (same, iterates `BLE_V1_UUIDS`) |
| BLE V1 service | `0000fe95-0000-1000-8000-00805f9b34fb` (0xFE95). It is flagged `encrypted=true`. A code comment lists "Mi Band 8, Redmi Watch 3 Active, Watch S1 (Active), Redmi Smart Band 2, Redmi Watch 2 Lite". | VERIFIED (code) S1 `service/devices/xiaomi/XiaomiUuids.java` |
| BLE V1 characteristics (on FE95) | command read `0x0051`, command write `0x0052`, activity data `0x0053`, data upload `0x0055`. Each uses the Bluetooth base UUID `0000xxxx-0000-1000-8000-00805f9b34fb`. | VERIFIED (code) S1 `XiaomiUuids.java` |
| BLE V2 (newer) | service `0xFE95`, `BLE_V2_CHARACTERISTIC_RX_UUID = 0x005E`, `BLE_V2_CHARACTERISTIC_TX_UUID = 0x005F`. The code comment says "Mi Band 9 Active". `BleNamesResolver` names them "Xiaomi V2 RX/TX". | OBSERVED (fork) S2 `service/devices/xiaomi/XiaomiUuids.java`, `service/btle/BleNamesResolver.java` (not in S1) |
| Classic transport | SPP, service UUID `0x1101` (`UUID_SERVICE_SERIAL_PORT_PROFILE`). The framing has V1 and V2 (`XiaomiSppProtocolV1/V2`, `XiaomiSppPacketV1/V2`). | VERIFIED (code) S1 `XiaomiUuids.java`, `XiaomiSppSupport.java` |
| Default transport | `XiaomiCoordinator extends AbstractBLEDeviceCoordinator`, which returns `ConnectionType.BLE` unless a coordinator overrides it. If the type is `BOTH`, a "force connection type" setting is shown. | VERIFIED (code) S1 `devices/AbstractBLEDeviceCoordinator.java`, `XiaomiCoordinator.java` |
| Auth (Gadgetbridge) | A **pre-shared 16-byte secret ("auth key")** plus a nonce exchange: `CMD_NONCE=26`, `CMD_AUTH=27`, HMAC-SHA256 confirmations, session keys derived with the label `"miwear-auth"`, and AES-CCM packet encryption. Gadgetbridge does **not** perform the initial bind or ECDH. No `ecdh`/`secp256` string exists in its Xiaomi service package. | VERIFIED (code) S1 `service/devices/xiaomi/XiaomiAuthService.java`; OBSERVED (fork) S2 (same constants; grep for ecdh/secp256 returns nothing) |
| Where the key comes from | "the authentication key is stored on Huami servers or in the original Mi Fit / Mi Fitness / Xiaomi Wear / Zepp app's database". For Mi Fitness devices, the `huami-token` project "is able to connect to the Xiaomi cloud and retrieve the auth key". Unpairing in the vendor app invalidates the key. | OBSERVED (web) gadgetbridge.org/basics/pairing/huami-xiaomi-server/ (BLOCKED for fetch) |
| Auth-key format accepted | 32 chars, `0x` + 32 hex, or digits only (`validateAuthKey`) | VERIFIED (code) S1 `XiaomiCoordinator.java#validateAuthKey` |
| BLE vs Classic caveat | "Some Xiaomi devices support both Bluetooth LE and Classic, depending on the firmware version … Gadgetbridge is unable to determine which connection type the device supports" | OBSERVED (web) gadgetbridge.org "Xiaomi protobuf watches" page |

## Xiaomi Smart Band 8 (comparison)

| Field | Value | Label / source |
|---|---|---|
| Advertised name pattern | `^Xiaomi Smart Band 8 [A-Z0-9]{4}$` (Active: `^Xiaomi( Smart)? Band 8 Active [A-Z0-9]{4}$`; Pro: `^Xiaomi Smart Band 8 Pro [0-9A-F]{4}$`) | VERIFIED (code) S1 `devices/xiaomi/miband8*/…Coordinator.java` |
| Model numbers | UNKNOWN. No source confirmed one. | UNKNOWN |
| Bluetooth version | 5.1 | OBSERVED (web) gadgetsandwearables.com Band 9 vs 8 comparison |
| BLE service UUIDs | `0xFE95`. The code comment names "Mi Band 8". | VERIFIED (code) S1 `XiaomiUuids.java` |
| Characteristic UUIDs | `0x0051` / `0x0052` / `0x0053` / `0x0055` (V1) | VERIFIED (code) S1 |
| Transport | BLE. There is no override, so the default `BLE` applies. The 8 Pro overrides to `BT_CLASSIC`. | VERIFIED (code) S1 |
| Auth method | Cloud or vendor-app key plus nonce/HMAC (Gadgetbridge) | VERIFIED (code) S1 |
| Gadgetbridge status | "Experimental support for Mi Band 8 (Xiaomi Smart Band 8)"; `isExperimental()=true` | VERIFIED (code) S1 `CHANGELOG.md`, coordinator |

## Xiaomi Smart Band 9 (comparison)

| Field | Value | Label / source |
|---|---|---|
| Advertised name pattern | `^Xiaomi Smart Band 9 [0-9A-F]{4}$` (Pro: `… 9 Pro [0-9A-F]{4}$`; Active: `^Xiaomi( Smart)? Band 9 Active [0-9A-F]{4}$`) | VERIFIED (code) S1 `devices/xiaomi/miband9/MiBand9Coordinator.java`; Active is OBSERVED (fork) S2 |
| Model numbers | M2345B1 / M2346B1 appear in a pre-launch Chinese filing for the "Band 9" family. They are not mapped to a retail variant. | OBSERVED (web) notebookcheck.net "First signs of Xiaomi Smart Band 9 leak" (snippet) |
| Bluetooth version | 5.4 (9 Active: 5.3) | OBSERVED (web) gadgetsandwearables.com; mi.com 9 Active FAQ |
| BLE service UUIDs | No Band-9-specific BLE UUID is used, because GB connects over SPP. Band **9 Active** uses V2 (`0xFE95` with `0x005E`/`0x005F`) per the code comment. | VERIFIED (code) S1 (transport); OBSERVED (fork) S2 (9 Active V2) |
| Characteristic UUIDs | N/A for the GB transport (SPP). UNKNOWN whether the band also exposes the FE95 V1/V2 characteristics. | UNKNOWN |
| Transport | `ConnectionType.BT_CLASSIC` (SPP `0x1101`) | VERIFIED (code) S1 `MiBand9Coordinator#getConnectionType` |
| Auth method | Cloud or vendor-app key plus nonce/HMAC | VERIFIED (code) S1 |
| Gadgetbridge status | "Experimental support for Xiaomi Smart Band 9"; `isExperimental()=true` | VERIFIED (code) S1 `CHANGELOG.md` |

## Xiaomi Smart Band 10

| Field | Value | Label / source |
|---|---|---|
| Advertised name pattern | `^Xiaomi Smart Band 10 [0-9A-F]{4}$` (Pro: `^Xiaomi Smart Band 10 Pro [0-9A-F]{4}$`) | OBSERVED (fork) S2 and S3 `devices/xiaomi/watches/MiBand10Coordinator.java`, `MiBand10ProCoordinator.java`. Both forks agree. Upstream is BLOCKED. |
| Suffix meaning | 4 uppercase hex characters. Possibly derived from the MAC address. | INFERRED (from the regex only) |
| Model numbers | M2459B1 (retail listing); M2457B1 (user report in a GB issue, via snippet). The variant mapping is UNKNOWN. | OBSERVED (web) bestbuy.ca listing snippet; codeberg issue snippet (BLOCKED) |
| Bluetooth version | "Bluetooth® 5.4" | OBSERVED (web) mi.com/global/product/xiaomi-smart-band-10/specs |
| BLE service UUIDs | UNKNOWN for Band 10 specifically. The GB scan filter for every Xiaomi coordinator is the FE95-family list, so FE95 advertising is likely. | UNKNOWN / INFERRED |
| Characteristic UUIDs | UNKNOWN. GB does not use GATT for this band. | UNKNOWN |
| Transport | `ConnectionType.BT_CLASSIC` (SPP). A user-issue snippet says a developer noted "the band uses a Bluetooth SPP transport". | OBSERVED (fork) S2/S3 `MiBand10Coordinator#getConnectionType`; OBSERVED (web) codeberg issue #5537 snippet |
| Auth method | GB: cloud or vendor-app key plus nonce/HMAC. Whether Mi Fitness binds Band 10 by local ECDH or by a server key (PSK) is UNKNOWN from public sources. | OBSERVED (fork) S2 `XiaomiAuthService.java`; UNKNOWN for vendor bind |
| Gadgetbridge status | "Initial support for Xiaomi Smart Band 9 Active, Band 10, Watch S4" (0.87.0); "Experimental support for Xiaomi Smart Band 10 Pro" (later); `isExperimental()=true`. Issue #5606 (0.87.1) reports missing device actions. | OBSERVED (fork) S2 `CHANGELOG.md`; OBSERVED (web) newreleases.io 0.87.0, codeberg #5606 snippet |
| Launch | Mid-2025 (0.87.0 added it; Notebookcheck covers firmware 2.1.71). The exact date was not confirmed. | UNKNOWN (exact date) |

## Xiaomi Smart Band 11

| Field | Value | Label / source |
|---|---|---|
| Existence / launch | China launch about Sept 2026 (sources disagree: 5 vs 7 Sept). Global launch in Paris on 2026-11-17. | OBSERVED (web) gizmochina.com 2026-11-17; baike.baidu.com (lower reliability) |
| Advertised name pattern | Upstream regex UNKNOWN (PR #7054 is BLOCKED). The third-party fork uses `^Xiaomi Smart Band 11 [0-9A-F]{4}$`, and its README says a real Band 11 broadcasts `Xiaomi Smart Band 11 XXXX` (suffix redacted here). | OBSERVED (fork) S3 `MiBand11Coordinator.java`, `FORK-说明.md`; upstream UNKNOWN |
| Model numbers | M2616B1 (standard, reported as rumoured) and M2617B1 (NFC; listed by UAE TDRA and Taiwan NCC). M2561B1 is speculative, possibly "11 Active". | OBSERVED (web) gizmochina.com 2026-05-24, propakistani.pk, thetechoutlook.com |
| Bluetooth version | 5.4. NCC lists "Bluetooth and BLE", 2402–2480 MHz. The band can broadcast standard BLE heart rate. | OBSERVED (web) Band 11 launch coverage; gizmochina certification article |
| BLE service UUIDs | UNKNOWN | UNKNOWN |
| Characteristic UUIDs | UNKNOWN | UNKNOWN |
| Transport | Upstream: UNKNOWN. Fork S3: `BT_CLASSIC`, but only because `MiBand11Coordinator extends MiBand10Coordinator`. That is the fork author's choice, not a protocol finding. | OBSERVED (fork) S3; upstream UNKNOWN |
| Auth method | GB wiki: "requires a Xiaomi token to pair … pair with vendor (Xiaomi Wear, Mi Fit, Mi Fitness) app first, then obtain the authentication key". Vendor bind mode (local ECDH vs PSK) is UNKNOWN publicly. See `docs/REA/AUTH_AND_PAIRING.md` open question 1. | OBSERVED (web) gadgetbridge.org Xiaomi device page snippet; UNKNOWN for vendor bind |
| Gadgetbridge status | Listed in "Gadgetbridge 2026.11.0" new devices ("Xiaomi Smart Band 11, Smart Band 11 Active, Watch S5"). Wiki: "Mostly supported", experimental, added in PR #7054, tested on firmware 4.100.139. | OBSERVED (web) gadgetbridge.org/blog/release-2026_11_00/ and wiki snippets |

## Implications for OpenBand discovery

1. **Do not filter scans on FE95 alone.** Bands 9 and 10 are driven over **Classic SPP (`0x1101`)** in Gadgetbridge, and Band 11 is UNKNOWN. A BLE-only, UUID-filtered scan may still see the advertisement, but the data link may need RFCOMM. (INFERRED)
2. **Name-regex matching is the reliable public discriminator.** The pattern `^Xiaomi Smart Band <N>( Pro| Active)? <4 hex>$` holds for bands 8 to 10. Band 11 follows the same format only per a third-party fork. Match Band 10 and Band 11 as **separate** patterns, and match "10 Pro" before "10". Band 8 uses `[A-Z0-9]` rather than hex, so do not over-constrain it. (VERIFIED/OBSERVED as tabled)
3. **Support three transports behind one interface:** BLE V1 (FE95 with 0x51/0x52/0x53/0x55), BLE V2 (FE95 with 0x5E/0x5F), and SPP V1/V2. Select the transport by observed capability, not by model number, because GB itself says the transport can change with firmware. (INFERRED)
4. **Auth:** every public implementation reuses a 16-byte key created by the vendor bind (cloud or vendor-app database). No public source shows an independent local ECDH bind for Band 10 or 11. OpenBand's `AUTH_AND_PAIRING.md` `verifyMode` question stays open and needs a read-only capture. Per CLAUDE.md, OpenBand must **not** follow GB's advice to unpair, revoke permissions or uninstall Mi Fitness. (OBSERVED / rule)
5. **Discovery must stay read-only** (scan and name match). Connection or auth attempts wait until a read-only operation is VERIFIED on the user's device. (Rule, CLAUDE.md)
6. **Next steps to unblock:** allow `codeberg.org` and `gadgetbridge.org` in the session network so the upstream `MiBand11Coordinator`, PR #7054 and the Band 10 and 11 wiki pages can be read directly. That would upgrade the OBSERVED (fork/web) rows to VERIFIED.
