# Project status

Last updated: 2026-12-01 · Current milestone: **1 — REA setup (BLOCKED)**

## Milestone 1 findings

| Check | Result | Status |
|---|---|---|
| Execution environment | Ephemeral cloud container (Linux), not the user's computer | VERIFIED |
| Repository | Empty; branch `claude/xiaomi-mi-fitness-rea-5ymosz` | VERIFIED |
| Node.js / npm | v22.23.5 / 10.9.9 | VERIFIED |
| Java | Present | VERIFIED |
| REA installed | No. No MCP servers configured in Claude Code | VERIFIED |
| REA package | `rea-agents` 7.0.0 on npm (published 2026-11-30), repo morluto/rea, bins `rea`/`rea-agents`. Docs list Android apps, firmware, recorded runtime/network activity as supported targets | VERIFIED (npm metadata + README) |
| ADB, Frida, JADX, apktool | Not installed | VERIFIED |
| USB / Android device | No USB access; no attached user computer | BLOCKED |
| Mi Fitness installed app | Cannot be reached from this container | BLOCKED |
| Paired wearable model | Unknown | BLOCKED |
| Bluetooth hardware | None in container; BLE work must run on a real phone | BLOCKED |

## Why blocked
The phone, the installed Mi Fitness app and the wearable are only reachable from the user's own
computer. This session has no attached computer (no Remote Control folders listed).

## Unblock options (user chooses)
1. **Run Claude Code locally** on the computer the phone is plugged into (recommended — ADB, Frida
   and HCI snoop logs all need USB). Then run `npx rea-agents setup`, choose Claude Code, review, restart.
2. **Attach that computer to this cloud session** via the Claude desktop app → Settings → Claude Code →
   Remote Control, sharing a project folder.
3. **Static-only start**: pull the APK yourself (`adb shell pm path com.mi.health`, then `adb pull`)
   and commit or upload it; REA static analysis can run here. Runtime/BLE work still needs option 1 or 2.

## Workers
None assigned yet: there is no evidence to hand them. Planned split once the APK exists:
manifest/SDK/tracker inventory · feature tracing · BLE classes · network/endpoint audit.

## Next steps
1. User picks an unblock option and approves REA setup.
2. Record device model + app versionCode (`adb shell dumpsys package <pkg> | grep version`).
3. REA APK inspection → `docs/REA/ORIGINAL_APP_FORENSICS.md`.
