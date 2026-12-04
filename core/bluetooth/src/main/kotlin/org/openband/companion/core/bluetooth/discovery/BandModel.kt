package org.openband.companion.core.bluetooth.discovery

/** Compatibility stages, in the order a band becomes usable. */
enum class Stage(val label: String) {
    DISCOVERY("Discovery"),
    IDENTIFICATION("Device identification"),
    CONNECTION("Connection"),
    AUTHENTICATION("Authentication and pairing"),
    DEVICE_INFO("Basic device information"),
    NOTIFICATIONS("Notifications and calls"),
    HEALTH_DATA("Health and fitness data"),
    SYNC("Synchronisation and other features"),
}

enum class Support(val label: String) {
    /** Implemented and confirmed on real hardware. */
    SUPPORTED("Supported"),
    /** Implemented in OpenBand but not yet confirmed on this model's hardware. */
    IMPLEMENTED_UNVERIFIED("Implemented, not yet tested on this band"),
    /** Partly implemented (e.g. read-only part only). */
    PARTIAL("Partial"),
    /** Not implemented yet; no external blocker. */
    NOT_YET("Not supported yet"),
    /** Cannot be implemented until something outside the code is available (capture, key, documentation). */
    BLOCKED("Blocked"),
}

data class StageStatus(val stage: Stage, val support: Support, val note: String)

/** Which wire protocol family a model uses. Kept explicit so models are never assumed to share one. */
enum class ProtocolFamily(val label: String) {
    /** Xiaomi "miwear" V2 framing over GATT 0xFE95 (0x5E notify / 0x5F write), BLE_PROTOCOL.md. */
    MIWEAR_V2_BLE("Xiaomi miwear V2 over BLE"),
    /** Xiaomi protocol over Bluetooth Classic SPP (0x1101), as public projects report for Smart Band 9/10. Not implemented. */
    XIAOMI_SPP("Xiaomi protocol over Bluetooth Classic (SPP), per public projects"),
    UNKNOWN("Protocol not yet known (BLE or Bluetooth Classic)"),
}

/**
 * One supported (or recognised) band model. Pure data: add a model by adding an entry to [BandCatalog].
 * @param namePatterns case-insensitive full-match patterns for the advertised name, covering regional/variant names.
 * @param evidence short citations for each identification fact (CLAUDE.md evidence rules).
 */
data class BandModel(
    val id: String,
    val displayName: String,
    val family: ProtocolFamily,
    val namePatterns: List<Regex>,
    val evidence: List<String>,
    /** MiBeacon product ids (0xFE95 service data). Empty until VERIFIED from a capture of this model. */
    val productIds: Set<Int> = emptySet(),
    val stages: List<StageStatus>,
) {
    fun matchesName(name: String): Boolean = namePatterns.any { it.matches(name) }
    fun status(stage: Stage): StageStatus = stages.first { it.stage == stage }

    init {
        require(stages.map { it.stage }.toSet() == Stage.entries.toSet()) { "$id must describe every stage" }
    }
}
