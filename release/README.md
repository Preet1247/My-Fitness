# OpenBand 0.7.3 — build report

| Item | Value |
|---|---|
| File | `OpenBand-0.7.3-offline-debug.apk` |
| SHA-256 | `81161bee3729cb8f3c6b1e1c4f7f2a8025b0d313d35d090275f35f555f0c0c05` (also in `SHA256SUMS.txt`) |
| Size | 44,031,451 bytes (44.0 MB) |
| Package / version | `org.openband.companion`, versionName 0.7.3, versionCode 10 |
| SDK | minSdk 26 (Android 8.0), target/compile 35 |
| Flavour | `offline`: **no INTERNET permission** (checked with `aapt2 dump badging`) |
| Signature | APK Signature Scheme v2, **debug key** (`apksigner verify` passes). Signer cert SHA-256 `599de83ee66b033dbbc18a92f453d3ecb5e7c84ca98ebb4fa044b43aea6a2960` |
| Built from | branch `claude/xiaomi-mi-fitness-rea-5ymosz` (commit that adds this file) |
| Build | `./gradlew --offline test assembleOfflineDebug` — PASS |
| Tests | 428 distinct tests, 735 executions across variants, 0 failures |

## Release APK
**Not provided.** The project has no release signing configuration, and none was invented: the release key must be
created and kept by you. The optimised release build was compiled (R8 + resource shrinking, 21.8 MB, unsigned) to
check that it builds, but an unsigned APK cannot be installed. To make one yourself on a PC:
`keytool -genkeypair -keystore my.jks -alias openband -keyalg RSA -keysize 4096 -validity 10000`, then
`./gradlew assembleOfflineRelease` and `apksigner sign --ks my.jks app/build/outputs/apk/offline/release/app-offline-release-unsigned.apk`.

## Install on your phone
1. Open the download link on the phone and save the APK.
2. Open it from Downloads. If Android asks, allow "Install unknown apps" for your browser or file manager.
3. It installs **next to** Mi Fitness (different package). Mi Fitness is not touched.
4. If 0.3–0.6.0 is installed, 0.7.3 updates it in place and keeps your data.
5. To try the screens with data: Me → Demo data → Load (it is marked "demo" everywhere and can be removed).
6. **Band key (new):** Devices → your band → Authentication key → Enter key. Stored encrypted; not used yet (`docs/XIAOMI_ACCOUNT_AUTH.md`).
7. **Battery test (new):** with Mi Fitness's Bluetooth connection idle, open your band in Devices → Connect. If the band answers its standard battery service, the Battery and Firmware rows fill in.
8. **Band 10 / 11 discovery test:** follow `docs/BAND10_11_COMPATIBILITY.md` section 5.

Optional check of the download (any SHA-256 app): the hash must equal the value above.

## Verified here vs. not verified
- VERIFIED: builds, unit and screenshot tests, manifest permissions, signature, package/version metadata.
- VERIFIED by the user on a Samsung phone with a Smart Band 10: install, discovery, read-only link, battery level.
- NOT VERIFIED: firmware/model read, anything needing authentication, Smart Band 11.

Band 10/11 report: `docs/BAND10_11_COMPATIBILITY.md`. Known limitations: `docs/KNOWN_LIMITATIONS.md`. Changes: `docs/RELEASE_NOTES.md`.
