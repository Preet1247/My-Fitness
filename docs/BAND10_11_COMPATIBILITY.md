# Xiaomi Smart Band 10 and 11 — discovery fix and compatibility report (OpenBand 0.5.0)

Date 2026-12-04. Labels: VERIFIED / OBSERVED / INFERRED / UNKNOWN / BLOCKED (CLAUDE.md).
No Band 10 or Band 11 was available, so **nothing below is confirmed on real hardware**.
Sources: `docs/REA/BAND10_11_PUBLIC_RESEARCH.md` (public research),
`docs/REA/FEATURE_INVESTIGATION/DEVICE_DISCOVERY.md` (Mi Fitness 9.8.348i, static REA).

## 1. Root cause: why the bands never appeared in Add device
Without a band, the cause cannot be confirmed by capture. These are the defects found in OpenBand 0.4, most likely first:

1. **BLE only, no Bluetooth Classic discovery** (VERIFIED in our code). Public projects connect to Smart Band 9
   (VERIFIED in Gadgetbridge code) and Band 10 (OBSERVED in two forks and an issue) over **Bluetooth Classic SPP**.
   If a band is visible only to Classic inquiry, it could never appear in OpenBand's BLE-only scan. Most likely cause
   for Band 10 (INFERRED).
2. **Strict hardware filter: 0xFE95 had to be in the advertisement's service-UUID list** (VERIFIED in our code: 0.4
   `BandScanner.scan`, `CompanionAssociation.buildRequest`). Android's `ScanFilter.setServiceUuid` ignores 0xFE95 sent
   as service data. The official app scans with **no filter** and identifies Xiaomi bands by the 0xFE95 **service-data**
   frame (MiBeacon product id) (VERIFIED by static REA of Mi Fitness 9.8.348i, DEVICE_DISCOVERY.md 1.5-3). So a band
   that only sends service data was found by Mi Fitness and invisible to OpenBand. Whether Band 10/11 also list 0xFE95
   as a UUID is UNKNOWN (Gadgetbridge's BLE filter uses the 0xFE95 family, so some bands probably do).
3. **Legacy-only BLE scan** (VERIFIED in our code: default `ScanSettings`). Android then reports only legacy
   advertising. Band 10 and 11 are Bluetooth 5.4 (OBSERVED, product sources), and Mi Fitness most likely scans with
   `legacy=false` (INFERRED, DEVICE_DISCOVERY.md 1.6). A band using extended advertising would be invisible.
4. **No model registry** (VERIFIED in our code): a found device had no model, so "Xiaomi Smart Band 10/11" could
   never be shown, and any name variant was unexplained.
5. **Band busy with Mi Fitness** (INFERRED, common Bluetooth behaviour): a band connected to another app usually
   stops advertising, so no scanner sees it. The Add device screen and troubleshooting now say so.

Not the cause: permissions. Android 12+ `BLUETOOTH_SCAN` (`neverForLocation`) and `BLUETOOTH_CONNECT`, and location
on Android 11 and older, were already correct (VERIFIED, merged manifest).

## 2. What changed
**Scanning (`core/bluetooth`)**
- `BandScanner`: **no hardware filter** (as Mi Fitness), `SCAN_MODE_LOW_LATENCY`, Bluetooth 5 extended advertising
  accepted (`setLegacy(false)`, all PHYs) where the phone supports it, only while Add device is open, stopped after 20 s.
  It copies every AD field (name, UUID list, service data, manufacturer data, connectable) into a pure `Advertisement`.
- `ClassicDiscovery` (new): Bluetooth Classic inquiry over the same 20 s window; read-only (no connect, no bond).
- `CombinedDiscovery`: runs both at once; one transport failing does not stop the other.
- `CompanionAssociation`: the system picker now ORs four filters: 0xFE95 UUID list, 0xFE95 service data, and a name
  pattern per catalogued model.
- Clear scan-failure messages for every `SCAN_FAILED_*` code.

**Identification (`core/bluetooth/discovery`, pure Kotlin, unit-tested)**
- `BandCatalog`: one entry per model (Band 10, Band 11, plus a generic "Xiaomi band (unlisted model)"), each with
  name patterns, protocol family, evidence and an 8-stage support table. **To add a model, add one catalogue entry.**
- `MiBeacon`: decodes the 0xFE95 service-data frame (product id, frame counter, bondNew/registered/encrypted flags)
  using the layout verified in Mi Fitness. A band reporting "registered without bondNew" (which Mi Fitness hides) is
  still listed, with an explanation.
- `BandIdentifier`: independent signals (MiBeacon product id, model name, 0xFE95 UUID list, 0xFE95 service data,
  and Xiaomi company id 0x038F, which Mi Fitness itself does not use) combine into a confidence: CONFIRMED (name and Xiaomi data agree), LIKELY, POSSIBLE (Xiaomi data only:
  listed under "Other Xiaomi devices", never offered as a band) or NONE.
- `DiscoveryAggregator`: one entry per address (case-insensitive), so there are no duplicates. A dual-mode band seen
  on BLE and Classic is one entry. The name from a scan response is merged, RSSI is smoothed, and a device silent
  for 15 s is marked "Not advertising" rather than removed.
- `ScanStartGuard`: Android silently blocks more than 5 scan starts in 30 s; the app now says how long to wait.

**Add device screen (`feature/devices`)**
- Phases: Ready, Searching (live count and countdown), finished, failed, and "Please wait" for the rate limit.
  Stop, and Scan again.
- Band cards show the model name, the advertised name, the masked address, signal strength, an
  Identified/Probably chip, which signals matched, the transport, and a one-line support status.
- Sections for "Other Xiaomi devices" (with an unsupported-device explanation) and a collapsed
  "Other Bluetooth devices", so a band with an unexpected name can still be spotted.
- A "Supported models" card with the per-stage status. Saved devices store the model, and the device screen shows
  its compatibility table.
- Troubleshooting: two new first steps (force-stop Mi Fitness temporarily, without changing its data; check
  "Other Bluetooth devices").
- "Inspect services (read-only)" is only offered for devices seen over BLE.

## 3. Compatibility

| Stage | Smart Band 10 | Smart Band 11 |
|---|---|---|
| Discovery | **Confirmed on a real band** (user test, 2026-12-05) | Implemented, not tested on hardware |
| Identification | Name `Xiaomi Smart Band 10 XXXX` (4 hex). **VERIFIED** in your capture (2026-12-04) | Name `Xiaomi Smart Band 11 XXXX`. OBSERVED in one public fork and its README; upstream UNKNOWN |
| Transport | Mi Fitness: Bluetooth Classic SPP 0x1101, RFCOMM channel 5 (**VERIFIED**); the band also offers BLE GATT incl. Battery/Device Info (**VERIFIED**) | UNKNOWN (BLE V2 or SPP); not assumed equal to Band 10 |
| Connection | Read-only BLE link **confirmed on a real band**; SPP link not yet in OpenBand | **Partial**: read-only BLE GATT inspection, if the band exposes BLE |
| Authentication / pairing | **Blocked**: bind goes through Xiaomi's server (OBSERVED); needs your own key; reconnects are local (OBSERVED) | **Blocked** (same) |
| Device info | Battery level **confirmed on a real band** (standard Battery service); model/firmware not returned | Same, if the band offers them |
| Notifications, health data, sync | Blocked by authentication | Blocked by authentication |

"Implemented" means the code exists and is unit-tested with synthetic advertisements. Those tests check OpenBand's
logic; they are not evidence that a real band advertises that way.

## 4. Remaining protocol limitations
- **Authentication:** Band 10 binds through Xiaomi's server (capture, `docs/REA/CAPTURES/BAND10_CAPTURE_2026-12-04.md`),
  so the key must come from the user's own account. Band 11 UNKNOWN. OpenBand does not bypass this.
- **SPP transport** for Band 10: framing now VERIFIED against the capture, but OpenBand has no RFCOMM link yet.
- **Band 11 transport and identifiers** rest on a single third-party source; upstream sources (codeberg.org,
  gadgetbridge.org) were BLOCKED from this environment.
- **Product ids:** Mi Fitness identifies bands by MiBeacon product id, but the ids of Band 10 and 11 are UNKNOWN:
  9.8.348i contains no Band 8/9/10/11 identifier, and ids come from Xiaomi's cloud catalogue. The catalogue's
  `productIds` stay empty until a capture shows them; the app displays the product id it sees, so your screenshot
  can supply it.
- **Android 12+ `neverForLocation`:** Android may filter some *beacon-format* advertisements for apps that declare
  it (INFERRED from Android documentation). If a band is missing only on Android 12+ but found on Android 11, this
  flag is the first suspect.

## 5. How to test on your phone
1. Install `release/OpenBand-0.5.0-offline-debug.apk`. It updates 0.4.0 and keeps your data.
2. Charge the band and turn its screen on. Temporarily force-stop Mi Fitness (Settings → Apps → Mi Fitness →
   Force stop). This does not change Mi Fitness or its data.
3. Open OpenBand → Device → Add device → Scan for bands, and allow Nearby devices.
4. Expected: "Xiaomi Smart Band 10" or "11" in "Bands found", with a chip, "via Bluetooth LE/Classic" and, if the
   band sends it, "Xiaomi product id 0x…". That id is exactly what is needed to add product-id matching.
5. If it is not there, open "Show other Bluetooth devices" and look for the band's name. Please report: the exact
   name shown, whether it says LE or Classic, your Android version, and a screenshot. Only the last two address
   octets are shown, so the screenshot is safe to share.
6. For a band seen over BLE, "Inspect services (read-only)" lists its GATT services without writing anything. A
   screenshot of that result tells us Band 11's transport.
7. Afterwards, open Mi Fitness again; it reconnects normally.
