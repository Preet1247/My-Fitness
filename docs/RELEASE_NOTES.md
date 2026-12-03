# Release notes

## 0.4.0 (versionCode 4) — 2026-12-03 — "major development upgrade"
Debug build for interface testing. **Does not sync with the band yet** (see KNOWN_LIMITATIONS.md).
APK: `release/OpenBand-0.4.0-offline-debug.apk` (SHA-256 in `release/SHA256SUMS.txt`). No INTERNET permission.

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
