# Smart Band 10 — HCI snoop capture analysis (2026-12-04)

**Source:** Android bug report supplied by the user (Samsung phone, Mi Fitness installed), containing
`FS/data/log/bt/btsnoop_hci.log` (12-04 21:04–23:34) and the app log (`dumpstate.txt`). The raw files are **not** in the
repository (they contain key exchange material, the band's serial number, account and device ids, and the band's
Bluetooth address). Identifiers below are redacted. Analysis scripts: plain Python btsnoop/L2CAP/RFCOMM parsing written
for this project (not committed; reproducible from this description).

Band: `Xiaomi Smart Band 10 ••••` (name VERIFIED), hardware model M2459B1, firmware 3.2.7, Mi Fitness model id
`miwear.watch.o66gl` (OBSERVED in the app log). No Smart Band 11 traffic is in this log.

## 1. Transport
| Finding | Label | Evidence |
|---|---|---|
| Mi Fitness talks to the band over **Bluetooth Classic**: SDP search for UUID **0x1101** (Serial Port), then RFCOMM **server channel 5** (DLCI 10). | VERIFIED | L2CAP PSM 1 then PSM 3; SDP ServiceSearchAttribute with UUID16 0x1101; RFCOMM SABM on DLCI 10 |
| Classic link also opens HID (PSM 0x11/0x13), started by the band. | VERIFIED | L2CAP ConnReq from band |
| The band **also** exposes BLE GATT: services 0x1800, 0x1801, 0xFE95, 0xFDAB, 0x180F (Battery), 0x1812 (HID), 0x180A (Device Information), 0x180D (Heart Rate). | VERIFIED | ATT Read By Group Type responses on the LE link (connection opened by the phone's system, not by Mi Fitness) |
| Whether the standard Battery / Device Information characteristics answer a read without a Xiaomi session. | UNKNOWN | no read of them in the log; OpenBand 0.7.0 tries it read-only |

## 2. Framing on the SPP channel
| Finding | Label | Evidence |
|---|---|---|
| Version hello first: phone `BA DC FE 00 C0 03 00 00 0n 00 EF`, band `BA DC FE 00 00 06 00 01 02 00 03 00 41 EF`. Meaning of the fields UNKNOWN. | VERIFIED (bytes) | first RFCOMM payloads of both sessions |
| Then L1 packets identical to the BLE V2 layer already in `core/protocol` (`L1.kt`): magic A5A5, type (1 ACK, 2 CMD, 3 DATA), seq, u16 LE length, **CRC-16/ARC over the payload**. | VERIFIED | 184 of 184 packets match the CRC; conformance tests `Band10CaptureConformanceTest` |
| CMD packets carry a 22-byte session configuration each way. | VERIFIED (bytes), meaning UNKNOWN | |
| DATA payload = L2 header (channel, opcode) + body. Channel 1 = protobuf commands; opcode 1 = plain, 2 = encrypted. | VERIFIED | `L2.kt` decodes them |

## 3. Authentication and binding (protobuf `Command{type=1, subtype, auth=3}`)
Field numbers inside `auth` are structural observations; byte values are not recorded here.

| Step | Phone → band | Band → phone | App log | Label |
|---|---|---|---|---|
| Reconnect attempt | subtype 26, `{30: {1: 16-byte nonce}}` | subtype 26, `{3: 4}` | `sendAppVerify` → "device not bound" | OBSERVED |
| Bind info | subtype 17, `{11: {1: 0, 2: 16 bytes}}` | subtype 17, `{12: {serial, address, model id, device id, 5: 3, 16 bytes, …}} (meaning of field 5 UNKNOWN)` | `getBindInfo` | OBSERVED |
| Key exchange | subtype 18, `{13: {1: 64-byte P-256 point, 2: 32 bytes, 3: 16-char id}}` | subtype 18, `{14: {1: 64-byte P-256 point, 2: 32 bytes}}` | `bindHello` → **server `/healthapp/bind/hello`**, `verifyServer` | OBSERVED; both 64-byte values are valid P-256 points (checked) |
| Verify | subtype 19, `{15: {16 bytes, 32 bytes, 26-char id}}` | subtype 19, `{16: {16, 32, 32 bytes}}` | `verifyDevice` → **server `/healthapp/bind/ecdh`** | OBSERVED |
| Confirm | subtype 25, `{29: {1: 40 bytes}}` | subtype 25, `{3: 0}` | `confirmBind` → **server `/healthapp/bind/bind`** → "bind success" | OBSERVED |
| Session auth | subtype 26 nonce; subtype 27 `{32: {1: 32 bytes, 2: 30 bytes}}` | subtype 26 `{31: {16 bytes, 32 bytes}}`; subtype 27 `{33: {1: 1, …}}` | `sendAppVerify` → `verify sign success` → `sendAppConfirm` → "device ready" — **no server call** | OBSERVED |

The first bind attempt failed at the server (`confirmBind fail message = server error`); the phone then sent subtype 25
`{3: 5}` and dropped the link. The second attempt succeeded. Encrypted traffic (opcode 2) follows on channels 1 and 2.

## 4. Conclusions
1. **Band 10 binds through Xiaomi's servers** (bind/hello → bind/ecdh → bind/bind). The band key cannot be created
   offline by a third-party app. This settles the open question in AUTH_AND_PAIRING.md section 8 for Band 10
   (server-assisted path). INFERRED: the server signs the phone's ECDH key (the 32-byte values next to the points), so
   the band only accepts a bind that Xiaomi's server approved.
2. **Reconnects are local.** The nonce exchange (subtypes 26/27) made no server call, matching the reconnect scheme in
   `MiwearSessionKeys` / public research. With the user's own key, offline operation is possible in principle.
3. The key changes on every new bind; a key obtained before a re-pair is no longer valid.
4. OpenBand can already speak the packet framing; what is missing is an SPP (RFCOMM) link and enabling the handshake,
   which needs testing on the band with the user's own key.
5. Standard BLE services offer a possible read-only path for battery, model and firmware without any Xiaomi session.

## 5. Still unknown
- Band 11: everything (no traffic in this log).
- Meaning of the version hello and session-config fields.
- Whether standard BLE reads work without a Xiaomi session. First test (OpenBand 0.7.0, user report): OpenBand's
  BLE link **connected** to the Band 10 (OBSERVED), but battery and firmware stayed empty (OBSERVED). Cause UNKNOWN:
  services not listed to OpenBand, no answer, or refused. 0.7.1 writes the outcome of each read to the connection log.
  Second test (0.7.1, 2026-12-05): **battery level read successfully** from 0x180F/0x2A19 without any Xiaomi session
  (VERIFIED by the user's screenshot); firmware/model still empty (cause in the connection log, not yet reported).

## 6. Second capture (2026-12-06, same band, same phone)
Raw bug report not committed. Identifiers redacted.
| Finding | Label | Evidence |
|---|---|---|
| Mi Fitness bound the band again at 10:08 and at 10:25 (bind/hello → bind/ecdh → bind/bind each time). Every bind creates a new key. | OBSERVED | app log + subtypes 17/18/19/25 on RFCOMM |
| Three Mi Fitness reconnects in between used only subtypes 26/27 and ended "device ready", with no server call. | OBSERVED | app log `WearAuth … verify sign success`, no `/healthapp/` request |
| Gadgetbridge (installed by the user) opened RFCOMM channel 5, completed version hello and session config, sent the phone nonce and received the band's nonce + 32-byte HMAC, then logged `Watch hmac mismatch` and disconnected (4 attempts, 10:15–10:18). | OBSERVED | Gadgetbridge log `XiaomiAuthService` |
| Interpretation: the key entered in Gadgetbridge did not match the band's current key (most likely fetched before the 10:08 re-bind, or mistyped). | INFERRED | |
| The band's HMAC in subtype 26 lets a phone check a key **without** completing authentication or changing anything on the band — the read-only key check planned for OpenBand. | INFERRED (matches public protocol) | |
| OpenBand's BLE reconnect at 10:13–10:16 reported BAND_NOT_FOUND while Mi Fitness and Gadgetbridge were using the band. | OBSERVED | `OpenBandBle` log |
