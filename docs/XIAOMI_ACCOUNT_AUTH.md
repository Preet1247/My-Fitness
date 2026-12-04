# Xiaomi account, band keys and offline operation (OpenBand 0.6.0)

Question investigated: can OpenBand sign in to the user's own Xiaomi account, use it to pair a Smart Band 10/11,
then work with the internet switched off?

## 1. What the official app does (REA evidence, `docs/REA/AUTH_AND_PAIRING.md`)
| Finding | Label | Source |
|---|---|---|
| Add device requires a Xiaomi account login (`AccountManager.isLogin()`); the user id feeds the bind handshake. | VERIFIED | AUTH_AND_PAIRING item 11 |
| The band chooses the bind mode: `verifyMode 2` = local ECDH (key made on phone + band), `verifyMode 1` = server-assisted (PSK). | VERIFIED | item 5 |
| In `verifyMode 1` the band key is returned by Xiaomi's private API (`bind/ecdh` → `VerifyBindInfo.deviceKey`); `user/get_bindkey` re-fetches it. | VERIFIED | items 7, 8 |
| After binding, reconnects use only the locally stored `auth_key` (`miwear-auth` session keys). | INFERRED (likely) | item 2 / section 8 |
| Band 10 binds through Xiaomi's server (bind/hello, bind/ecdh, bind/bind). | OBSERVED | user capture 2026-12-04 (`docs/REA/CAPTURES/BAND10_CAPTURE_2026-12-04.md`) |
| Band 10 reconnect authentication made no server call. | OBSERVED | same capture |
| Band 11 bind mode. | UNKNOWN | needs a Band 11 capture |

So the account matters for **one thing**: obtaining the 16-byte band key, and only if the band uses `verifyMode 1`.
Everything after that is local Bluetooth.

## 2. Why OpenBand has no Xiaomi sign-in screen
- Xiaomi's public OAuth (Xiaomi Open Platform) needs an application registered with Xiaomi, and its tokens are not
  accepted by the private Mi Fitness binding API. Even a working OAuth login would not return a band key.
- The only login that reaches `bind/ecdh` / `user/get_bindkey` is Mi Fitness's own client login. Reproducing it means
  presenting OpenBand as Mi Fitness (its client id and request signing) to Xiaomi's servers. That is impersonation of
  another company's client, against Xiaomi's terms, and can trigger captcha or account locks. It is excluded by
  CLAUDE.md ("no bypass of … access controls", "no copying of proprietary code").
- A login screen that cannot deliver a key would be a fake, which the project does not ship.

## 3. What OpenBand does instead (0.6.0)
**Your own key, entered once, stored encrypted, used offline.**
1. The user obtains their band's key from their own account outside OpenBand (for example the method the Gadgetbridge
   project documents), or — if the band uses local bind — no account key is needed at all.
2. Device → Authentication key → Enter key. Input is checked (`core/security/AuthKeyInput.kt`: 32 hex digits, no
   all-zero key). The dialog uses FLAG_SECURE and a masked field.
3. Storage (`feature/devices/BandKeyVault.kt`): AES-256-GCM under a non-exportable Android Keystore key, device id as
   associated data, file in the no-backup directory named by a SHA-256 of the device id. Not in the database, backups,
   exports or logs. The screen shows only a 6-digit SHA-256 fingerprint. Forget device and Remove key delete it.
4. Status shown: "No key entered", "Key stored on this phone (not used yet)", "Key can't be read". There is no
   "Authenticated" state; it will appear only when the band has accepted the key in a real handshake.

**Not done (blocked, not faked):** the key is not yet sent to the band. The handshake (`miwear-auth`) and the local
bind (`LocalBind.kt`) are implemented as crypto but are `@Unverified`; running them needs one HCI snoop capture to
confirm message layout and KDF operands, and a real band to test against. CLAUDE.md also forbids writes to the band
until a read is VERIFIED.

## 4. Online vs offline
| Operation | Needs internet / Xiaomi server? |
|---|---|
| Getting the band key — Band 10 (server bind observed) | Yes, once, outside OpenBand (your account); a new key after every re-pair |
| Getting the key — Band 11 | UNKNOWN until a Band 11 capture |
| Storing the key, discovery, connecting | No (`offline` build has no INTERNET permission) |
| Reconnect / authentication with a stored key | No — OBSERVED for Mi Fitness with Band 10; OpenBand's handshake not yet enabled |
| Battery, model, firmware via standard Bluetooth services (0.7.0) | No — tried read-only on connect; untested on a band |
| Health sync, battery, time, notifications, settings | No — not implemented until authentication is verified |
| Firmware updates, weather data, Xiaomi cloud sync | Yes — not offered |

## 5. Next steps
1. One Bluetooth HCI snoop log of Mi Fitness pairing/syncing the user's band → confirms `verifyMode`, bind layout, KDF.
2. Wire stored key → `miwear-auth` handshake behind a read-only first step (battery/device info), test on the band.
3. Only after a verified read: time sync, then health sync, then writes.
