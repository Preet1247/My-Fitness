# Roadmap

Status labels: DONE / NEXT / BLOCKED (needs something outside the code) / LATER.

## Blocking everything band-related — needs the user and the band
1. BLOCKED — Bluetooth HCI snoop capture of the official Mi Fitness app (a) pairing and (b) syncing the Band 11.
   Resolves `verifyMode` (local vs. server bind), the L1 handshake values, protobuf fields and health-file layouts.
2. BLOCKED — Band firmware version and the installed Mi Fitness version (Settings → About on the phone).

## Band integration (after the capture)
3. NEXT — Verify read-only commands: device info, battery. Turn on `@Verified` paths only.
4. NEXT — Local pairing if the band uses verifyMode 2; otherwise an explicit, optional one-time online key step with
   the user's own account (no bypass).
5. Health-file sync: steps, heart rate, SpO2, stress, sleep, workouts → replace demo data with real records.
6. Time sync, notifications forwarding, alarms, find device (writes only after reads are verified).
7. LATER — Weather via a user-chosen provider (online flavour only), watch-face management, music control.

## App
8. DONE (0.4) — Charts, analytics, workouts, devices, notifications settings, privacy centre, security audit, DB indices.
9. NEXT — Real-device test pass by the user; fix what they find.
10. NEXT — Size: ABI split / arm64-only build (−~14 MB); user-signed release build.
11. NEXT — Security open items SEC-08, SEC-10, SEC-15, SEC-19.
12. LATER — Health Connect export (optional), localisation, imperial units everywhere, home-screen widget.
