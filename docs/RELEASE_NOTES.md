# Release notes

## 0.7.3 (versionCode 10) — 2026-12-06 — clearer messages from the second Band 10 log
APK: `release/OpenBand-0.7.3-offline-debug.apk`. No new permissions.
- "Band not found" now says the band may be busy with Mi Fitness or Gadgetbridge (seen in your second log) and to
  close those apps first. Troubleshooting and pairing help updated the same way.
- Authentication key text: explains that every re-pair in Mi Fitness gives the band a new key and the old one stops
  working (observed twice in your log); no longer says it waits for "a Bluetooth log".
- Connection log shows the last 12 entries (was 8), so the "Standard Bluetooth info" line stays visible.
- Band 11 entry notes that no Band 11 traffic has been captured yet.

## 0.7.2 (versionCode 9) — 2026-12-05 — first real reading from a Smart Band 10
APK: `release/OpenBand-0.7.2-offline-debug.apk`. No new permissions.
- **Confirmed on your Band 10 (user test of 0.7.1):** discovery, identification, the read-only Bluetooth link, and the
  battery level (read from the band's standard Bluetooth battery service, no Xiaomi login involved). Firmware and model
  were not returned.
- Compatibility list: those stages now show "Supported"/"Partial"; "Battery level" capability shows "Verified" once a
  real reading exists.
- Fixed: long values squeezed the labels in the compatibility list to a few letters per line.
- Battery card text and icon reflect real readings.

## 0.7.1 (versionCode 8) — 2026-12-04 — diagnostics for the battery/firmware read
APK: `release/OpenBand-0.7.1-offline-debug.apk`. No new permissions.
- First real-band result: OpenBand's read-only link connected to a Smart Band 10, but battery and firmware did not
  come back. The connection log now has a "Standard Bluetooth info" entry saying which standard services the band
  listed and, for each read, "read", "no answer" or "refused (status N)". No values or addresses are logged.

## 0.7.0 (versionCode 7) — 2026-12-04 — Band 10 capture results, standard battery/firmware read
APK: `release/OpenBand-0.7.0-offline-debug.apk`. No new permissions, still no INTERNET permission.
- **Your Bluetooth log analysed** (`docs/REA/CAPTURES/BAND10_CAPTURE_2026-12-04.md`). Band 10: Mi Fitness uses
  Bluetooth Classic SPP (channel 5) with the same packet format OpenBand already implements (checksum matched on 184 of
  184 packets); pairing goes through Xiaomi's servers; reconnects do not.
- **New, read-only:** on connect, OpenBand reads battery level, model and firmware from the band's standard Bluetooth
  services when it offers them (Band 10 does, per the log). Real readings fill the device's battery history and the
  Firmware row. The serial number is never read. Whether the band answers without a Xiaomi session is untested.
- Band 10 catalogue entry updated with the capture evidence. 8 new tests (4 capture conformance, 2 connection,
  2 parsing); 428 tests, 0 failures.

## 0.6.0 (versionCode 6) — 2026-12-04 — your own band key, stored offline
APK: `release/OpenBand-0.6.0-offline-debug.apk`. Still no INTERNET permission and no new permissions.
Full write-up: `docs/XIAOMI_ACCOUNT_AUTH.md`.
- **New: Device → Authentication key.** Enter your band's own 16-byte key (32 hex digits). It is checked, encrypted
  with an Android Keystore key, kept out of the database, backups, exports and logs, shown only as a short
  fingerprint, and deleted by Remove key or Forget device. The entry dialog is hidden from screenshots.
- **No Xiaomi sign-in screen, on purpose.** Xiaomi offers no approved way for another app to obtain a band key; the
  only route is posing as Mi Fitness to Xiaomi's private servers. See the write-up for details and the alternative.
- **Not yet:** the stored key is not sent to the band. Authentication, pairing and sync stay off until a Bluetooth
  log confirms the handshake and it is tested on a real band. The app never shows "authenticated" before that.
- 16 new tests (8 key parsing, 7 key storage, 1 screenshot).

## 0.5.0 (versionCode 5) — 2026-12-04 — Smart Band 10 / 11 discovery
APK: `release/OpenBand-0.5.0-offline-debug.apk`. Still no INTERNET permission and no new permissions.
Full report: `docs/BAND10_11_COMPATIBILITY.md`.
- **Fixed: bands not appearing in Add device.** Causes found in 0.4: BLE-only scan (Band 10 is reported to use
  Bluetooth Classic), a hardware filter requiring 0xFE95 in the UUID list (Mi Fitness itself uses no filter and reads
  0xFE95 service data), legacy-only BLE scanning, and no model registry.
- Discovery now runs a BLE scan (no filter, extended advertising where supported) and a Bluetooth Classic inquiry
  together, for 20 s, only while the screen is open.
- New model catalogue: Xiaomi Smart Band 10 and Smart Band 11 as separate entries with evidence, plus a generic
  "unlisted Xiaomi band". Identification combines name, Xiaomi 0xFE95 service data (MiBeacon product id) and the
  0xFE95 UUID, and shows which signals matched.
- One entry per device (merged across BLE/Classic and scan responses); "Not advertising" marking; explanation for
  Android's 5-scans-per-30-s limit and for every scan error code.
- Add device redesign: band cards with model, chip, transport, product id, support summary; "Other Xiaomi devices";
  collapsible "Other Bluetooth devices"; "Supported models" card with an 8-stage status per model; Scan again.
- The system picker matches the same bands. Saved devices show their model and compatibility table.
- **Not yet:** connecting Band 10 (Classic SPP link), authentication for either band, and any band data. See the report.
- 35 new tests (24 identification/de-duplication, 5 view-model, 6 screenshots).

## 0.4.0 (versionCode 4) — 2026-12-03 — "major development upgrade"
Debug build for interface testing. **Does not sync with the band yet** (see KNOWN_LIMITATIONS.md).
APK: was `release/OpenBand-0.4.0-offline-debug.apk` (replaced by 0.5.0; still in git history). No INTERNET permission.

### New
- **App shell:** edge-to-edge layout, navigation rail on tablets and landscape, screen transitions, splash screen,
  light/dark/system theme, all text in string resources.
- **Dashboard:** device overview card, today's activity rings, health summary cards; reorder and hide cards.
- **Charts:** interactive bar, line, area and range charts with tap/drag tooltips, pinch-zoom, scrolling, min/max/avg
  bands, previous-period comparison, data-table view; ranges Today, Yesterday, 7, 30, 90 days, custom, and
  Day/Week/Month/Year. New metric: distance (estimated). Correct across daylight-saving changes.
- **Analytics (Me → Insights):** personal records, goal history and streaks, activity calendar, health-data search.
- **Workouts:** history with sport and date filters, statistics, detail; export CSV/JSON (GPX/TCX once routes exist).
- **Devices:** saved device profiles, nicknames, auto-reconnect, connection state machine with backoff and timeouts,
  sync queue with checkpoints and de-duplication, diagnostics and connection log, troubleshooting guide.
- **Notifications:** per-app allow list, quiet hours, mute keywords, filter statistics (forwarding to the band not yet possible).
- **Privacy centre:** network mode, permission status, record counts, backup status, open app settings.
- **Data:** warning that JSON/CSV exports are unencrypted.

### Improved
- Database schema v4: time indices make chart queries up to 39x faster on large histories (PERFORMANCE_REPORT.md).
- Chart tooltips no longer cover the axis labels; the heart-rate headline now matches the chart it describes.

### Security
- CSV formula-injection guard, screenshot protection on backup password dialogs, strict network security config,
  release log stripping, 8 MiB network response cap. Full audit: SECURITY_AUDIT.md, PRIVACY_VERIFICATION.md.

### Tests
361 distinct tests (628 executions across build variants), 0 failures.

## 0.3 — 2026-12-02
New design system and health screens with demo data; `dist/OpenBand-offline-debug-0.3.apk`.

## 0.2 — 2026-12-02
Encrypted backup and restore (`.obk`), auto-backup.

## 0.1.0-pre-alpha — 2026-12-01
Project skeleton, protocol framing, encrypted database, offline/online flavours, scan and connect.
