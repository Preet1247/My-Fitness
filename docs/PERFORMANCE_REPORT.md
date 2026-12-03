# Performance report — OpenBand 0.4.0 (2026-12-03)

All numbers below were measured in this build container (Linux, 4 vCPU, 15 GB RAM, JDK 17).
**No phone or emulator was available** (no KVM, no attached device), so on-device numbers
(cold start, frame times, memory, battery) are **not measured** and are not claimed.

## 1. Database range queries (new in 0.4: schema v4 time indices)
Problem found: every chart/analytics query filters on `timestampMs` (or `startMs`) **without** a device id, but the
only index was the unique `(deviceId, timestampMs)` pair, so SQLite scanned the whole table.
Fix: `MIGRATION_3_4` adds `index_<table>_timestampMs` on step/heart-rate/SpO2/stress samples and `index_<table>_startMs`
on sleep sessions and workouts. `MigrationTest.migration3To4AddsTimeIndicesAndRangeQueriesUseThem` checks with
`EXPLAIN QUERY PLAN` that each range query now uses the new index.

Measurement: `python3 tools/perf/range_query_bench.py` — 1,051,200 heart-rate rows (2 years at one per minute),
SQLite 3.53.1 in memory, median of 30 runs (10 for the 90-day query). Same SQL as `Daos.kt`.

| Query | Without index | With index | Change |
|---|---|---|---|
| One day of raw samples, ordered | 30.85 ms | 0.79 ms | 39x faster |
| 7 days, hourly buckets (week chart) | 35.97 ms | 2.24 ms | 16x faster |
| 90 days, daily buckets | 64.97 ms | 34.82 ms | 1.9x faster |

Caveat: on the phone the database is SQLCipher (page-level AES), which adds a per-page cost; absolute times will be
higher, the relative gain from avoiding a full scan should hold (INFERRED, not measured on device).

## 2. Aggregation and chart shaping (JVM, Worker D)
Source: `feature/health/build/reports/perf.txt`, written by the perf test on every `test` run.
1,051,200 minute samples per metric, zone Europe/Berlin (DST-correct). Latest run:

| Work | 7 days | 30 days | 90 days | 2 years |
|---|---|---|---|---|
| Steps daily aggregation (+ previous period) | 1.9 ms | 1.1 ms | 2.7 ms | 12.4 ms |
| Heart-rate daily aggregation | 0.2 ms | 0.4 ms | 1.0 ms | 8.2 ms |
| Shape steps detail model | 1.7 ms | 9.5 ms | 6.3 ms | 23.3 ms |
| Shape heart-rate detail model | 0.7 ms | 1.2 ms | 2.0 ms | 22.2 ms |

LTTB downsampling of 1.05 M points to 1,000: 19.1 ms. Regrouping 70,080 quarter-hour buckets to local days: 5.6 ms.
Target was < 200 ms per operation; all pass. Timings vary run to run on a shared container (an earlier run measured
LTTB at 7.8 ms).

Chart rendering: charts draw on `Canvas` with `drawWithCache`; series longer than the pixel width are downsampled
with LTTB before drawing, so draw cost is bounded by screen width, not by data size (design property, VERIFIED in
code; frame times not measured on device).

## 3. APK size
| Artifact | Size | DEX (uncompressed) | Native libs (compressed) |
|---|---|---|---|
| `offline` debug (shipped in `release/`) | 41.4 MB | 67.1 MB in 17 files (no R8) | 19.5 MB |
| `offline` release, R8 + resource shrinking (unsigned, not shipped) | 21.8 MB | 3.8 MB in 1 file | 19.5 MB |
| Baseline before 0.4 (debug) | 39.9 MB | 64.9 MB | — |

The native part is SQLCipher for four ABIs (arm64-v8a, armeabi-v7a, x86, x86_64). Next size win (not done): ABI
splits or an `arm64-v8a`-only build would cut roughly 14 MB from each APK. A signed release build needs the user's own key.

## 4. Build and test time
| Command | Time |
|---|---|
| `./gradlew test assembleOfflineDebug assembleOnlineDebug assembleOfflineRelease` (warm cache) | 231 s |
| Baseline `./gradlew test assembleOfflineDebug` before 0.4 | 83 s |

## 5. Bluetooth and battery
The connection manager uses exponential backoff (2 s doubling to 5 min, 12 attempts), per-operation timeouts, a single
GATT operation queue and Android CompanionDeviceManager for background reconnects instead of continuous scanning
(design, VERIFIED in code and unit tests). Real radio time, reconnect latency and battery drain are **not measured**:
no band was available.

## 6. Not measured (needs a phone)
Cold/warm start time, frame jank, memory, database open time with SQLCipher, BLE reconnect latency, battery use.
Suggested method when a device is available: `adb shell am start -W` for start-up, `dumpsys gfxinfo` for frames,
Android Studio profiler for memory.
