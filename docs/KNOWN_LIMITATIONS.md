# Known limitations — OpenBand 0.7.0

## The band itself
- **Smart Band 10 / 11:** discovery and identification are implemented but untested on real bands; Band 10's
  Bluetooth Classic link and authentication for both are not available (`docs/BAND10_11_COMPATIBILITY.md`).
  Band 10 pairing goes through Xiaomi's servers (observed in your capture), so its key must come from your account.
- Battery/model/firmware come from standard Bluetooth services only if the band answers them without a Xiaomi
  session; if it refuses, these rows stay "not read".
- **Cannot sync with a Smart Band 11 yet.** Scanning and connecting are implemented, but pairing/authentication and
  health-data sync are disabled. The bind mode the band uses (`verifyMode`), the protobuf fields and the health-file
  layouts are UNKNOWN until a Bluetooth HCI snoop capture of the official app is available. All health screens
  therefore show either your own demo data (clearly marked, removable) or "no data".
- **Band key:** you can store your own key (0.6.0), but it is not used yet; there is no in-app Xiaomi sign-in
  (`docs/XIAOMI_ACCOUNT_AUTH.md`). If the Android Keystore key is lost (e.g. after a factory reset of lock-screen
  credentials on some phones), the stored key shows "can't be read" and must be entered again.
- No writes to the band (settings, alarms, watch faces, firmware) — by project rule until reads are verified.
- Notification forwarding: the filter settings work, but nothing is sent to the band.

## Testing
- Not installed or run on a real phone or emulator by the developer (no KVM, no device attached). Verification was
  by unit tests, Robolectric screenshot tests, `aapt2` and `apksigner`. Please report anything that looks wrong.
- Bluetooth behaviour, battery use and start-up time are not measured (see PERFORMANCE_REPORT.md).

## Build and install
- Only a **debug-signed** APK is provided. There is no release signing key in the project (by design: the key
  belongs to the user and is never committed). The debug APK is larger (44.0 MB) and not optimised.
- This debug APK is signed with the build machine's debug key. It installs over 0.3 (same key; the database is
  migrated to v4). A future release signed with your own key cannot be installed over it (different signature);
  move data with Backup/Restore. The `online` flavour has a separate application id (`.online`) and separate data.
- Android may warn about installing from an unknown source; that is expected for a sideloaded APK.

## Estimates, not measurements
Calories, distance, resting heart rate, sleep score and heart-rate zones are calculated by the app and labelled
"estimated". They are not medical values.

## Security items still open (see SECURITY_AUDIT.md)
- SEC-08: restore loads up to 256 MiB into memory before checking the password; a huge file can crash the app.
- SEC-10: database key hardening (StrongBox, atomic write, recovery if the Keystore key is lost).
- SEC-15: the app is visible in the recents thumbnail (no "hide in recents" option yet).
- SEC-19: local-network host names are not re-checked after DNS resolution (no feature uses that mode yet).
- SEC-01: the band's own encryption (AES-CTR with a reused keystream, no integrity check) is weak; this is the band's
  design and cannot be fixed by the app.

## Other
- Workout maps, GPX/TCX export and splits need GPS route data from the band (UNKNOWN format); hidden until then.
- Imperial units are stored but not yet applied everywhere (profile height/weight steppers use metric).
- English only.
