# AUTH_AND_PAIRING — Band pairing, BLE authentication & account dependency

Worker 1+3 (REA reverse-engineering + BLE auth). Target: Mi Fitness `com.xiaomi.wearable`
9.8.348i (APK sha256 `42958d45…c2a33`). All findings static; the APK is never executed.
Target wearable: Xiaomi Smart Band 11 (newer protobuf protocol = "miwear" V2).

Evidence labels: VERIFIED (seen in code/manifest, cited) / INFERRED / UNKNOWN / BLOCKED.
Citations are `class#method` (deobfuscated display names from JADX 0.8.0) or asset/lib paths.
Smali disassembly cross-checked in scratchpad; REA `inspect_android_method` used for the load-bearing bodies.

---

## 1. Summary table

| # | Finding | Label | Source |
|---|---------|-------|--------|
| 1 | Two band-auth stacks exist: legacy **V1** and protobuf **V2 ("miwear")**. V1 vs V2 chosen by `WearApiCall.getVersion()`; target band = V2. | VERIFIED | `yzh$a#onConnectSuccess`, `WearAuthV1`, `WearAuthV2` |
| 2 | V2 session key derivation = **HMAC-SHA256** (label `"miwear-auth"` login / `"miwear-bind"` bind) over a stored key + two nonces → 40 bytes → 16+16+4+4 (encKey, macKey, nonceBase, counterBase). | VERIFIED | `WearAuthV2#k`, `dse#i`, `iz7` |
| 3 | V2 session packets encrypted with **AES-CCM** (BouncyCastle `CCMBlockCipher`, repackaged `com.xiaomi.miot.ble.bouncycastle`), with a monotonic counter for replay protection. | VERIFIED | `dse#c/f/g` (`zc2`,`q22`), `CipherApiCall#encryptDataV2/decryptDataV2/shouldCheckCounter` |
| 4 | Key agreement = **ECDH on secp256r1 (NIST P-256)**. Mutual confirm = HMAC challenge/response. | VERIFIED | `dse#j` ("secp256r1"), `dse#m` ("ECDH") |
| 5 | Band tells the app which **bind mode** to use via a `getBindInfo` BLE call: `verifyMode==2` → local, `verifyMode==1` → server-assisted (PSK). | VERIFIED | `WearBinderV2#h`, `WearBinderV2$1#onCallback` |
| 6 | **Local bind** (`verifyMode==2`): app generates an ECC keypair, does ECDH with the band locally, derives the key (`"miwear-bind"`); server contacted only to **record** the binding. | VERIFIED | `LocalWearBinderV2` (strings `generate ecc key pair failed`, `miwear-bind`, `start recordToServer`) |
| 7 | **PSK bind** (`verifyMode==1`): the device key comes **from the Xiaomi server**. App POSTs both ECDH public keys to `bind/ecdh`; server returns `VerifyBindInfo.deviceKey` (Base64) which becomes the band key. | VERIFIED | `PSKWearBinderV2#R`, `#E` (`VerifyBindInfo.getDeviceKey`), `#K`, `#O` |
| 8 | Server binding API (Retrofit `DeviceBindService`): `bind/hello`, `bind/ecdh`, `bind/bind`, `device/bind_with_devicesign`, `user/get_bindkey`, `bind/update_device_info`, `home/unbind`, `privacy/device/delete`; local-bind upload `bind/device_local_bind`. | VERIFIED | `DeviceBindService`, `DeviceApiService#uploadDeviceLocalBind` |
| 9 | Per-device key material persisted locally in SharedPreferences: `auth_key`, `appCount`, `deviceCount`, `last_connect_time`, keyed by MAC. Also serialized as `encrypt_key` in the cloud-synced `Device.Detail`. | VERIFIED | `e71`, `DeviceInfo#getToken`, `Device$Detail` (`@SerializedName("encrypt_key")`) |
| 10 | `libdevice-encrypt.so` provides native ECDH (`ecdh_generate_keys`,`ecdh_shared_secret`) exposed via JNI `generatePublicKeyExternal`/`generatePrivateKeyExternal`; used by the **Huami/Amazfit** auth path, not the Xiaomi miwear V2 path. | VERIFIED | `KeyShareApiImpl`, ELF dynsyms, `w6` (DeviceAuthorizationImpl) |
| 11 | Add-device flow **gates on Xiaomi account login** (`AccountManager.isLogin()`); `userId` feeds the handshake and every bind server call. | VERIFIED | `AddDeviceActivity$onCreate$1`, `WearBinderV2#h` (`MD5(userId)`) |
| 12 | A "guest account" SDK exists but is a Xiaomi-passport server-side anonymous account, not an offline/no-server mode. | INFERRED | `com.xiaomi.accountsdk.guestaccount.*` |

---

## 2. Pairing / binding flow (protobuf V2)

VERIFIED unless noted. Entry: user scans/selects a band (`ScanDeviceActivity`,`AddDeviceActivity`
— both check `AccountManager.isLogin()` first) → `BindViewModel` → `WearableDeviceManagerImpl`
→ `BluetoothDeviceBinder`.

```
BluetoothDeviceBinder#bind
  BleUtil.discovery(); (optional createBondWithoutDialog)
  IMiWearCoreClient.openUnauthConnection(deviceInfo, cb)   // BLE connect, pre-auth channel
    → onConnected(version):
        version==0 → ix1 (WearBinderV1, legacy)
        else       → WearBinderV2("", false, deviceInfo)   // target band
        wearBinder.start(this)

WearBinderV2#h  "getBindInfo()"
  unauthCall(mac, <proto getBindInfo{checkDynamicCode, MD5(userId)}>)   // opcode 1/17
   → WearBinderV2$1#onCallback: band returns bindInfo m50{ verifyMode(a), oobMode(e),
        mac(c), deviceId(d), extra(b,f,g) }
      if verifyMode==2 and oobMode in {2,3}: LocalWearBinderV2.h(...)   // LOCAL bind
      if verifyMode==1:                      PSKWearBinderV2.x(...)     // SERVER (PSK) bind
      else onBindFailure (mode not supported)
```

### 2a. Local bind — `LocalWearBinderV2` (verifyMode 2, offline-capable crypto)
```
bindHello()            generate ECC key pair locally (secp256r1); "generate ecc key pair failed" on error
sendAppVerify()        send appDeviceId + app public key  ("sendAppVerify(),appDeviceId:… publickKey:…")
verifyDevice()         receive device random + device public key; ECDH → shareKey
                       verify device signature (HMAC, label "miwear-bind"); "_shareKey:", "_deviceSign:", "ecdh failed"
sendConfirm()/sendBindResult()  "bind-data"
recordToServer()       POST the completed binding to cloud ("start recordToServer"; recordToServer success/fail)
```
Key is established **entirely between phone and band**. The server step only *records* the
binding (device list / account ownership), carrying the already-derived material. INFERRED:
`recordToServer` failing is logged but does not derive the key.

### 2b. PSK bind — `PSKWearBinderV2` (verifyMode 1, server-dependent)
```
applyBind()   → POST bind/hello   (DeviceBindService#applyBind)      // session with cloud
R(appPub, devPub) → POST bind/ecdh (DeviceBindService#verifyBind)
     server returns VerifyBindInfo; deviceKey = Base64decode(VerifyBindInfo.getDeviceKey())  → field e (the PSK)
O(bindKey)    app proves knowledge of e via HMAC-SHA256(e, random16||oob);  send to band; opcode 1/19
     band replies with its own HMAC over e → app verifies (mutual auth)
K(bindKey)    → POST bind/bind    (DeviceBindService#confirmBind, base64(bindKey))           // cloud finalizes
```
Here the **band's secret key is held by the Xiaomi server** (bound to device SN/account) and
delivered to the app over the authenticated HTTPS session. This path **cannot** complete offline.

Both paths end by handing the derived 4-tuple to `CipherApiCall#updateKeys([B,[B,[B,[B)` and
persisting `auth_key` (+counters) via `e71` for later reconnects.

---

## 3. Reconnect / "login" handshake (`WearAuthV2`)

After first bind, every reconnect runs `WearAuthV2` (subclasses `wzh`/`xzh`, built by
`BleConnection#connect` via `yzh$a`), keyed by the stored `auth_key` (= `DeviceInfo.token`,
hex). VERIFIED from `WearAuthV2#k`:

```
appRandom (16B, dse.k) and deviceRandom exchanged (protobuf opcode 1/0x1a via WearApiCall.call)
keyMaterial = HMAC-SHA256(key = storedAuthKey, label "miwear-auth" || appRandom || deviceRandom)  // 40 bytes
   j (encKey)        = keyMaterial[0..16]
   k (macKey)        = keyMaterial[16..32]
   l (nonce base)    = keyMaterial[32..36]
   m (counter base)  = keyMaterial[36..40]
device confirm verified: HMAC-SHA256(j, deviceRandom||appRandom [||oob]) == received   // else PUB_KEY_NOT_EXIST
app confirm sent:        HMAC-SHA256(k, appRandom||deviceRandom)
app sends encrypted capability/region packet: AES-CCM(key=k, nonce = m||0||0 LE, payload = proto h70)
```
`n` (an optional appended string in the confirm hash) is the OOB/pairing value when present.

---

## 4. Cryptography (VERIFIED)

- **Curve / key agreement:** ECDH over **secp256r1 / NIST P-256** — `dse#j` (`KeyPairGenerator "EC"`,
  `"secp256r1"`), `dse#m` (`KeyAgreement "ECDH"`). (Separately, native `libdevice-encrypt.so`
  implements ECDH too — see §5.)
- **KDF / signatures:** **HMAC-SHA256** (`iz7` = `Mac.getInstance("HmacSHA256")`; `dse#i`). Domain
  separation strings `"miwear-auth"` (reconnect) and `"miwear-bind"` (first bind).
- **Record encryption:** **AES-CCM**. `dse#g` builds `CCMBlockCipher(zc2)` over AES engine (`q22`)
  with `AEADParameters(key, macSize, nonce, aad)` (`k0`,`an9`). `o1` (`#h`) is a plain AES/ECB-block
  helper. `CipherApiCall` wraps packets: `encryptData/decryptData` (V1) and `encryptDataV2/
  decryptDataV2` (V2) with `getCryptoCounter`/`updateCounter` and `shouldCheckCounter` (replay guard).
- **Nonces/randomness:** `java.security.SecureRandom` (`KeyShareApiImpl#a` → 24-byte `0x18`;
  `dse#k(n)` → n-byte random, 16B used for auth nonces).
- BouncyCastle is Xiaomi's repackaged MiOT BLE copy (`com.xiaomi.miot.ble.bouncycastle`), shared
  with the smart-home BLE stack (`BleStandardAuth*`, `BleSecurityChip*`).

No bypass of auth/signatures was attempted. This documents legitimate interoperability only.

---

## 5. `libdevice-encrypt.so` (VERIFIED)

- Loaded by `KeyShareApiImpl#<init>` → `System.loadLibrary("device-encrypt")`.
- JNI exports (arm64-v8a dynsyms): `Java_…KeyShareApiImpl_generatePublicKeyExternal([B)[B`,
  `…_generatePrivateKeyExternal([B[B)[B`. Internal symbols `ecdh_generate_keys`,
  `ecdh_shared_secret` → it is an **ECDH primitive library** (public-key gen + shared-secret).
- Caller: `w6` ("DeviceAuthorizationImpl") — the **Huami/Amazfit** device-auth path
  (`com.huami.core.device.feature.encrypt`), which combines it with SHA-256 sign/verify and a
  24-byte random (log strings `newRandom:`,`sha256:`,`signData:`,`Auth result code:`,
  `wrong chip from local encrypt!!!`). This is a *different* stack from the Xiaomi miwear V2 band
  protocol (which uses the Java `dse`/BouncyCastle crypto above, not the `.so`).
- INFERRED: the target Smart Band 11 uses the miwear V2 path; `libdevice-encrypt.so` is relevant
  to Huami-made bands/Amazfit, not strictly required for Smart Band 11 interop.

---

## 6. Cloud calls during binding (VERIFIED — endpoint paths only, no credentials)

`com.xiaomi.fitness.device.manager.api.DeviceBindService` (Retrofit):
`bind/hello` (applyBind), `bind/ecdh` (verifyBind — **returns the device key in PSK mode**),
`bind/bind` (confirmBind), `device/bind_with_devicesign` (bindWithSign),
`user/get_bindkey` (getBindKey), `bind/update_device_info`, `home/unbind`,
`privacy/device/delete` (revokeAuthorization), `source/record_source`.
`DeviceApiService`: `bind/device_local_bind` (uploadDeviceLocalBind), `getDevices`, `recordDevices`,
`deviceActive`. Scale (not the band) has its own `/bs/bind/*` set. All require an authenticated
account session (OAuth token; `auth/O2/token`). Full host/prefix: UNKNOWN from strings alone
(resolved by server-config asset / `FitnessApiService`, not inspected here).

---

## 7. Account dependency & gating (VERIFIED)

- **Login required to add a device:** `AddDeviceActivity$onCreate$1` and `ScanDeviceViewModel`
  call `com.xiaomi.fitness.account.manager.AccountManager.isLogin()`; unauthenticated users are
  routed to login before pairing.
- **userId woven into the handshake:** `WearBinderV2#h` sends `MD5(userId)` in `getBindInfo`;
  bind server calls carry the account.
- **PSK bind is hard-account-bound:** the band key is fetched from the server (`bind/ecdh`), so
  that mode is impossible without a Xiaomi account + connectivity.
- **Local bind is crypto-offline but still records to cloud** by default (`recordToServer`).
- **Guest mode:** `com.xiaomi.accountsdk.guestaccount.*` and `api/v1/auth/guest/signin` exist, but
  the guest account is a server-side Xiaomi passport anonymous identity (used e.g. for stock-token
  sync), **not** a local no-account mode. No true "use the band with no account" path was found.

Standard Xiaomi account SDKs present: `com.xiaomi.account.passportsdk.*`, `XiaomiOAuth`,
`AccountManager` — all server-backed.

---

## 8. Open questions

1. **Which `verifyMode` does Smart Band 11 report?** Decisive for offline feasibility. verifyMode 2
   ⇒ local ECDH (offline key); verifyMode 1 ⇒ server-held key. UNKNOWN without the device
   (resolvable with a read-only BLE `getBindInfo` capture — opcode 1/17 — once a verified read path
   exists). Newer Xiaomi bands commonly use server-assisted (mode 1): INFERRED, not confirmed.
2. Exact protobuf schema of `getBindInfo`/bind packets (`m50`,`d60`,`g60`,`h70`,`t1i`/`u40`). Field
   tags in extracted `assets/protos`? Not yet mapped to these classes. UNKNOWN.
3. Whether a band already bound in local mode can be re-authenticated purely from the stored
   `auth_key` with no server — likely yes (WearAuthV2 uses only the stored key), but BLOCKED on a
   device to confirm.
4. Server host/prefix and whether `recordToServer` is truly optional for local bind. UNKNOWN.
5. Role of OOB/pairing code (`oobMode`, `n`/`g` fields, `bind_device_oob`) per band model. UNKNOWN.

---

## 9. Feasibility recommendation (account-free operation)

- **If Smart Band 11 supports local bind (verifyMode 2):** account-free operation is
  **feasible**. A user-owned replacement would: generate a P-256 keypair, run the `"miwear-bind"`
  ECDH+HMAC handshake over the unauth BLE channel, persist the derived `auth_key`, and on every
  reconnect run the `"miwear-auth"` HMAC-SHA256 + AES-CCM session. No server secret is needed; the
  `recordToServer`/`bind/device_local_bind` upload can be skipped. All key material a legitimate
  owner needs is derived on-device.
- **If the band only offers PSK bind (verifyMode 1):** account-free operation is **NOT feasible**
  for first bind — the band's key is escrowed on Xiaomi's servers and only released over an
  authenticated account session (`bind/ecdh`). A replacement could still *reconnect* a band that
  Mi Fitness already bound, by reusing the `auth_key` stored locally (user-owned data), but cannot
  perform the initial bind offline. No bypass is in scope.
- **Next step:** capture the band's `getBindInfo` response (read-only) to settle Q1 before
  committing to an architecture. Target the local-bind handshake first; treat PSK as a fallback
  that requires the user's own account.

---
*Primary citations:* `WearAuthV2#k`, `WearBinderV2#h`/`WearBinderV2$1#onCallback`,
`LocalWearBinderV2`, `PSKWearBinderV2#{R,E,K,O}`, `dse#{i,j,m,c,f,g}`, `iz7`, `CipherApiCall`,
`e71`, `KeyShareApiImpl` + `libdevice-encrypt.so` dynsyms, `DeviceBindService`,
`AddDeviceActivity$onCreate$1`. APK sha256 `42958d45…c2a33`.

---
## PM review (2026-12-01)
- REA `search_android_classes` (`ev_8a2dedf4…`): `com.xiaomi.fit.device.bind.{WearBinderV2, LocalWearBinderV2, PSKWearBinderV2}` exist — VERIFIED.
- Dex strings: `miwear-bind` (classes5, classes7), `miwear-auth` (classes5, classes11), `bind/device_local_bind` (classes7) — VERIFIED.
- Decision: the architecture fork depends on the Band 11's `verifyMode`. First hardware task is a read-only capture of the bind-info exchange made by the official app (HCI snoop log), not a write from our app.

### PM correction — key derivation is HKDF, not a single HMAC (VERIFIED)
- `dse.i(label, a, b)` (REA `ev_565a6926…`) = HKDF-SHA256: `fi8.f(a, b)` is RFC 5869 *extract*
  (`PRK = HMAC-SHA256(key = b or 32 zero bytes, msg = a)`, REA `ev_12d4b174…`), then `fi8.d(label.getBytes(), 64)` is *expand* to 64 bytes (`ev_de6523d2…`).
- `WearAuthV2#k` (CLI `rea inspect-android-method … WearAuthV2 k`): `okm = HKDF(ikm = stored auth key, salt = p1 || p2, info = "miwear-auth", L = 64)`
  where p1/p2 are the method's first two byte-array params (the two 16-byte randoms; which is app vs device is INFERRED from the worker's trace).
  Split: `okm[0..16)` = key used to verify the device's confirm HMAC, `okm[16..32)` = app key `k` (also the AES-CCM key for the first encrypted packet via `dse.d`),
  `okm[32..36)` = `l`, `okm[36..40)` = `m` (nonce/counter bases). `okm[40..64)` unused here.
- Device confirm is computed over `p2 || p1`, app confirm over `p1 || p2` (concatenation orders VERIFIED; HMAC key assignment per worker trace, INFERRED).
- Implementation: use a standard RFC 5869 HKDF-SHA256 with RFC test vectors; the expand loop `fi8.c` is assumed standard (INFERRED) until checked against a capture.

## Local-bind key agreement in OpenBand (0.5.x building block)
`core/security/LocalBind.kt` implements the local-bind (`verifyMode 2`) key agreement as pure, unit-tested crypto
(`LocalBindTest`, 7 tests): generate a P-256 key pair, ECDH with the band, derive a 16-byte key labelled `miwear-bind`.
This is what "the app creates the key" means — the key is *agreed with the band*, never invented, and needs no Xiaomi
account or server for the cryptography.

Status and limits (honest):
- **@Unverified.** The derivation *shape* is from static analysis; the exact KDF operands are not confirmed against a
  band. No official test vectors exist, so the tests only prove internal consistency (both sides agree; a random key does not).
- **Not wired to the band.** It does no Bluetooth I/O and nothing calls it in the connection path. Running a real bind
  needs GATT writes, which stay gated until a read path is VERIFIED on hardware (CLAUDE.md). The app still reports
  read-only, truthfully.
- **Only works for local-bind bands in pairing mode.** It cannot produce a usable key for a band whose key is held on
  Xiaomi's server (`verifyMode 1`); that path is `PSKWearBinderV2` and needs the user's own account. No bypass.
- **Blocked on a capture.** An HCI snoop log of the official app binding a Band 10/11 would confirm the band's
  `verifyMode`, the exact bind message layout and the KDF operands — after which this can be wired behind a real,
  staged pairing flow (connected -> authenticated -> paired).

## Update 2026-12-04 — Smart Band 10 capture
A user-supplied HCI snoop log (`docs/REA/CAPTURES/BAND10_CAPTURE_2026-12-04.md`) answers open question 1 for **Band 10**:
binding is **server-assisted** — Mi Fitness calls `/healthapp/bind/hello`, `/healthapp/bind/ecdh` and
`/healthapp/bind/bind` between the band exchanges (OBSERVED in the app log, matching `DeviceBindService` above).
The reconnect handshake (protobuf auth subtypes 26/27) made no server call (OBSERVED). Transport is Bluetooth Classic
SPP (0x1101, RFCOMM channel 5) with the same A5A5/CRC-16-ARC framing as the BLE V2 layer (VERIFIED). Consequence: for
Band 10 the key must come from the user's own Xiaomi account; once a valid key is held, reconnects can be local.
Band 11 remains UNKNOWN.
