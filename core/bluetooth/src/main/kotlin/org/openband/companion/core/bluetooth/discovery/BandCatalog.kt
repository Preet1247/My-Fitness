package org.openband.companion.core.bluetooth.discovery

/**
 * Band models OpenBand recognises. Order matters: specific models first, the generic Xiaomi entry last.
 * Every identification fact cites its evidence (docs/REA/BAND10_11_PUBLIC_RESEARCH.md, DEVICE_DISCOVERY.md).
 * Stage status is honest: nothing here is SUPPORTED until confirmed on real hardware.
 *
 * To add a model: append a [BandModel] before [GENERIC]; no scanner or UI change is needed.
 */
object BandCatalog {
    private fun rx(p: String) = Regex(p, RegexOption.IGNORE_CASE)

    private const val DISCOVERY_NOTE =
        "Found by BLE scan and Bluetooth Classic inquiry with no service filter. Not yet seen by OpenBand on a real band."
    private const val AUTH_NOTE =
        "Needs the band's pairing key. Public projects use the 16-byte key made when Mi Fitness binds the band (from the " +
            "user's own Xiaomi account). Whether this band can be bound locally without the cloud is UNKNOWN until a " +
            "Bluetooth capture of the official app pairing is available. OpenBand does not bypass this."
    private const val NEEDS_AUTH = "Requires authentication first."

    private fun afterAuth(): List<StageStatus> = listOf(
        StageStatus(Stage.DEVICE_INFO, Support.BLOCKED, "$NEEDS_AUTH Battery and firmware are only readable in an authenticated session."),
        StageStatus(Stage.NOTIFICATIONS, Support.BLOCKED, "$NEEDS_AUTH Filter settings exist in the app; forwarding payload format UNKNOWN."),
        StageStatus(Stage.HEALTH_DATA, Support.BLOCKED, "$NEEDS_AUTH Health file layouts UNKNOWN for this model."),
        StageStatus(Stage.SYNC, Support.BLOCKED, "$NEEDS_AUTH Sync queue and storage are ready in the app."),
    )

    private const val CAPTURE = "HCI snoop log of Mi Fitness with a Smart Band 10 (2026-12-04, BAND10_CAPTURE_2026-12-04.md)"

    val BAND_10 = BandModel(
        id = "xiaomi-smart-band-10",
        displayName = "Xiaomi Smart Band 10",
        family = ProtocolFamily.XIAOMI_SPP,
        // Name followed by 4 hex characters; suffix optional in case a firmware omits it. "10 Pro" deliberately excluded.
        namePatterns = listOf(rx("Xiaomi Smart Band 10( [0-9A-F]{4})?")),
        evidence = listOf(
            "Name `Xiaomi Smart Band 10 XXXX` (4 hex): VERIFIED ($CAPTURE: remote name and inquiry result).",
            "Mi Fitness protocol over Bluetooth Classic SPP, UUID 0x1101, RFCOMM channel 5; A5A5 framing with CRC-16/ARC (184/184 packets): VERIFIED ($CAPTURE).",
            "Also exposes BLE GATT services 0x180F battery, 0x180A device info, 0x180D heart rate, 0xFE95, 0xFDAB, 0x1812 HID: VERIFIED ($CAPTURE).",
            "Pairing is server-assisted: Mi Fitness calls bind/hello, bind/ecdh and bind/bind on Xiaomi's servers during bind: OBSERVED (app log in the same bug report).",
            "Reconnect authentication (nonce exchange) made no server call: OBSERVED. Model M2459B1, firmware 3.2.7, model id miwear.watch.o66gl: OBSERVED.",
        ),
        stages = listOf(
            StageStatus(Stage.DISCOVERY, Support.SUPPORTED, "Found by OpenBand's Add device scan, confirmed on a real Band 10 (user test, 0.7.x)."),
            StageStatus(Stage.IDENTIFICATION, Support.SUPPORTED, "Recognised as Smart Band 10 by its name, confirmed on a real Band 10 (user test); name pattern also VERIFIED in a capture."),
            StageStatus(
                Stage.CONNECTION, Support.SUPPORTED,
                "Read-only BLE link confirmed on a real Band 10 (user test, 0.7.0/0.7.1). Mi Fitness's own protocol " +
                    "runs over Bluetooth Classic SPP, which OpenBand does not open yet.",
            ),
            StageStatus(
                Stage.AUTHENTICATION, Support.BLOCKED,
                "Pairing needs Xiaomi's server (observed): the band key comes from your Xiaomi account. With your own key, later " +
                    "reconnects need no server (observed); OpenBand's handshake is not enabled until tested on a band.",
            ),
            StageStatus(
                Stage.DEVICE_INFO, Support.PARTIAL,
                "Battery level confirmed on a real Band 10 via the standard Bluetooth battery service (user test, 0.7.1). " +
                    "Model and firmware were not returned; the connection log records why.",
            ),
            StageStatus(Stage.NOTIFICATIONS, Support.BLOCKED, "$NEEDS_AUTH Filter settings exist in the app; forwarding payload format UNKNOWN."),
            StageStatus(Stage.HEALTH_DATA, Support.BLOCKED, "$NEEDS_AUTH Health file layouts UNKNOWN for this model."),
            StageStatus(Stage.SYNC, Support.BLOCKED, "$NEEDS_AUTH Sync queue and storage are ready in the app."),
        ),
    )

    val BAND_11 = BandModel(
        id = "xiaomi-smart-band-11",
        displayName = "Xiaomi Smart Band 11",
        family = ProtocolFamily.UNKNOWN,
        namePatterns = listOf(rx("Xiaomi Smart Band 11( [0-9A-F]{4})?")),
        evidence = listOf(
            "Name `Xiaomi Smart Band 11 XXXX`: OBSERVED in one third-party Gadgetbridge fork and its README (a real band's broadcast). Upstream regex UNKNOWN.",
            "Transport (BLE V2 or Classic SPP): UNKNOWN. Not assumed to match Band 10.",
            "Model numbers M2617B1 (NFC, regulator listings) / M2616B1 (rumoured): INFERRED.",
            "MiBeacon product id: UNKNOWN (no Band 11 identifier in Mi Fitness 9.8.348i).",
            "No Band 11 traffic in the two user captures so far (both Band 10). Band 10 findings are not assumed to apply.",
        ),
        stages = listOf(
            StageStatus(Stage.DISCOVERY, Support.IMPLEMENTED_UNVERIFIED, DISCOVERY_NOTE),
            StageStatus(Stage.IDENTIFICATION, Support.IMPLEMENTED_UNVERIFIED, "Advertised name pattern from a single public source (OBSERVED); Xiaomi BLE data raises confidence when present."),
            StageStatus(
                Stage.CONNECTION, Support.PARTIAL,
                "Transport UNKNOWN. If the band advertises over BLE, OpenBand can open a read-only GATT connection and list the " +
                    "0xFE95 service ('Inspect services'), which tells us which protocol it uses. Not tested on a Band 11.",
            ),
            StageStatus(Stage.AUTHENTICATION, Support.BLOCKED, AUTH_NOTE),
        ) + afterAuth(),
    )

    /** Any other Xiaomi/Mi/Redmi band name (e.g. 10 Pro, regional names): listed so it is not silently hidden. */
    val GENERIC = BandModel(
        id = "xiaomi-band-unlisted",
        displayName = "Xiaomi band (unlisted model)",
        family = ProtocolFamily.UNKNOWN,
        namePatterns = listOf(rx("(Xiaomi|Mi|Redmi) (Smart )?Band\\b.*")),
        evidence = listOf("Generic name match only (INFERRED). Model-specific behaviour UNKNOWN."),
        stages = listOf(
            StageStatus(Stage.DISCOVERY, Support.IMPLEMENTED_UNVERIFIED, DISCOVERY_NOTE),
            StageStatus(Stage.IDENTIFICATION, Support.PARTIAL, "Recognised as a Xiaomi band by name only; exact model not catalogued."),
            StageStatus(Stage.CONNECTION, Support.PARTIAL, "Read-only BLE inspection only, if the band uses BLE."),
            StageStatus(Stage.AUTHENTICATION, Support.BLOCKED, AUTH_NOTE),
        ) + afterAuth(),
    )

    val models: List<BandModel> = listOf(BAND_10, BAND_11, GENERIC)

    /** Models shown in the "Supported models" card (the generic fallback is not a product). */
    val featured: List<BandModel> = listOf(BAND_10, BAND_11)

    fun byId(id: String?): BandModel? = models.firstOrNull { it.id == id }
}
