package org.openband.companion.feature.devices

import java.text.DateFormat
import java.util.Date
import org.openband.companion.core.bluetooth.AUTH_UNSUPPORTED_MESSAGE
import org.openband.companion.core.bluetooth.discovery.BandCatalog
import org.openband.companion.core.bluetooth.discovery.BandModel
import org.openband.companion.core.bluetooth.ConnectionError
import org.openband.companion.core.bluetooth.ConnectionState
import org.openband.companion.core.bluetooth.sync.SyncProgress
import org.openband.companion.core.database.Device
import org.openband.companion.core.privacy.BluetoothStatus

enum class Tone { OK, WARN, BAD, NEUTRAL }

data class DiagRow(val label: String, val value: String, val tone: Tone = Tone.NEUTRAL, val hint: String? = null)

data class DiagnosticsUi(
    val rows: List<DiagRow>,
    val lastErrorTitle: String?,
    val lastErrorExplanation: String?,
)

/** Everything the diagnostics panel needs; all plain values so it can be built and tested without Android. */
data class DiagnosticsInput(
    val bluetooth: BluetoothStatus,
    /** Human names of missing runtime permissions, empty when all granted. */
    val missingPermissions: List<String>,
    /** Null when system location is irrelevant (Android 12+). */
    val locationServicesOn: Boolean?,
    val state: ConnectionState,
    val lastDiscoveredMs: Long?,
    val lastConnectedMs: Long?,
    val sync: SyncProgress,
    val lastSyncMs: Long?,
    val lastError: ConnectionError?,
    val nowMs: Long,
)

/** Signal strength bucket 0..4 from RSSI dBm. RSSI is a measured value (OK to show); thresholds are a UI choice. */
fun signalBars(rssi: Int): Int = when {
    rssi >= -60 -> 4
    rssi >= -70 -> 3
    rssi >= -80 -> 2
    rssi >= -90 -> 1
    else -> 0
}

/** Only the last two octets (last 4 hex digits) of an address are shown. */
fun maskAddressLast4(address: String): String {
    val tail = address.split(':').takeLast(2)
    return if (tail.size == 2) "••:••:••:••:${tail[0]}:${tail[1]}" else "••••"
}

fun relativeTime(thenMs: Long?, nowMs: Long): String {
    if (thenMs == null) return "Never"
    val s = ((nowMs - thenMs) / 1000).coerceAtLeast(0)
    return when {
        s < 45 -> "Just now"
        s < 3600 -> "${(s / 60).coerceAtLeast(1)} min ago"
        s < 86_400 -> "${s / 3600} h ago"
        else -> DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(thenMs))
    }
}

fun buildDiagnostics(i: DiagnosticsInput): DiagnosticsUi {
    val rows = ArrayList<DiagRow>()
    rows += when (i.bluetooth) {
        BluetoothStatus.READY -> DiagRow("Bluetooth", "On", Tone.OK)
        BluetoothStatus.DISABLED -> DiagRow("Bluetooth", "Off", Tone.BAD, "Turn Bluetooth on in quick settings.")
        BluetoothStatus.PERMISSION_NEEDED -> DiagRow("Bluetooth", "On, permission needed", Tone.WARN)
        BluetoothStatus.UNSUPPORTED -> DiagRow("Bluetooth", "Not supported on this phone", Tone.BAD)
    }
    rows += if (i.missingPermissions.isEmpty()) DiagRow("Permissions", "Granted", Tone.OK)
    else DiagRow("Permissions", "Missing: ${i.missingPermissions.joinToString()}", Tone.BAD, "Grant them in system settings > Apps > OpenBand.")
    i.locationServicesOn?.let {
        rows += if (it) DiagRow("Location services", "On", Tone.OK)
        else DiagRow("Location services", "Off", Tone.WARN, "Android 11 and older only find Bluetooth devices while location is on.")
    }
    rows += DiagRow("Last discovered", relativeTime(i.lastDiscoveredMs, i.nowMs), if (i.lastDiscoveredMs == null) Tone.NEUTRAL else Tone.OK)
    rows += when (val s = i.state) {
        is ConnectionState.Connected -> DiagRow("Connection", "Connected (read-only)", Tone.OK, if (s.mtu != null) "MTU ${s.mtu}" else null)
        is ConnectionState.Error -> DiagRow("Connection", if (s.retry != null) "Waiting to retry (attempt ${s.retry!!.attempt})" else "Stopped", Tone.BAD)
        ConnectionState.Idle -> DiagRow("Connection", "Not connected", Tone.NEUTRAL)
        else -> DiagRow("Connection", s.label, Tone.WARN)
    }
    // The authentication exchange is not implemented; never claim anything else.
    rows += DiagRow(
        "Authentication", "Not supported yet", Tone.WARN,
        "$AUTH_UNSUPPORTED_MESSAGE. Without it the band shares no health data with OpenBand.",
    )
    rows += when (val p = i.sync) {
        is SyncProgress.Running -> DiagRow("Sync progress", "Running: ${p.pages} pages, ${p.written} records", Tone.WARN)
        else -> DiagRow("Sync progress", "Not available yet", Tone.NEUTRAL, "Band commands stay disabled until the read path is verified on a real band.")
    }
    rows += DiagRow("Last successful sync", relativeTime(i.lastSyncMs, i.nowMs))
    rows += DiagRow("Last connected", relativeTime(i.lastConnectedMs, i.nowMs))
    val err = i.lastError
    return DiagnosticsUi(rows, err?.kind?.name?.lowercase()?.replace('_', ' ')?.replaceFirstChar { it.uppercase() }, err?.message)
}

/** Capabilities OpenBand may eventually verify per band. All start as Unknown. */
enum class Capability(val title: String) {
    STEPS("Steps"), HEART_RATE("Heart rate"), SPO2("Blood oxygen"), SLEEP("Sleep"), STRESS("Stress"),
    WORKOUTS("Workouts"), BATTERY("Battery level"), NOTIFICATIONS("Notifications to band"), ALARMS("Alarms"), WATCH_FACES("Watch faces"),
}

data class CapabilityRow(val title: String, val verified: Boolean)

fun capabilityRows(device: Device?): List<CapabilityRow> {
    val known = device?.capabilities.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    return Capability.entries.map { CapabilityRow(it.title, it.name in known) }
}

data class InfoRow(val label: String, val value: String)

data class LogRow(val timeMs: Long, val text: String)

enum class ConnectionTone { CONNECTED, BUSY, IDLE, PROBLEM }

data class DeviceDetailUi(
    val id: String,
    val title: String,
    val subtitle: String?,
    val maskedAddress: String,
    val stateLabel: String,
    val tone: ConnectionTone,
    val canConnect: Boolean,
    val canDisconnect: Boolean,
    val autoReconnect: Boolean,
    val info: List<InfoRow>,
    val capabilities: List<CapabilityRow>,
    val batteryText: String,
    /** True when [batteryText] is a real reading from the band. */
    val batteryKnown: Boolean = false,
    val diagnostics: DiagnosticsUi,
    val log: List<LogRow>,
    /** Catalogued model of this band (null if not recognised): drives the compatibility section. */
    val model: BandModel? = null,
    /** Whether the user has stored their own key for this band. Never says "authenticated": no handshake exists yet. */
    val keyStatus: KeyStatus = KeyStatus.NONE,
    /** Short SHA-256 fingerprint of the stored key (never the key). */
    val keyFingerprint: String? = null,
)

fun buildDetailUi(
    device: Device,
    state: ConnectionState,
    isTarget: Boolean,
    diagnostics: DiagnosticsUi,
    batteryPercent: Int?,
    log: List<LogRow>,
    nowMs: Long,
    keyStatus: KeyStatus = KeyStatus.NONE,
    keyFingerprint: String? = null,
): DeviceDetailUi {
    val effective = if (isTarget) state else ConnectionState.Idle
    val tone = when (effective) {
        is ConnectionState.Connected -> ConnectionTone.CONNECTED
        is ConnectionState.Error -> ConnectionTone.PROBLEM
        ConnectionState.Idle -> ConnectionTone.IDLE
        else -> ConnectionTone.BUSY
    }
    val label = when (effective) {
        is ConnectionState.Error -> if (effective.retry != null) "Reconnecting…" else "Connection failed"
        else -> effective.label
    }
    val info = listOf(
        InfoRow("Model", BandCatalog.byId(device.model)?.displayName ?: device.model ?: "Unknown"),
        InfoRow("Firmware", device.firmware ?: "Not read from band"),
        InfoRow("Protocol interface", device.protocolVersion ?: "Not read yet"),
        InfoRow("Added", relativeTime(device.addedAtMs, nowMs)),
        InfoRow("Last connected", relativeTime(device.lastConnectedMs, nowMs)),
        InfoRow("Last sync", relativeTime(device.lastSyncMs, nowMs)),
    )
    return DeviceDetailUi(
        id = device.id,
        title = device.nickname?.takeIf { it.isNotBlank() } ?: device.name,
        subtitle = (BandCatalog.byId(device.model)?.displayName ?: device.model) ?: device.name.takeIf { device.nickname != null },
        maskedAddress = maskAddressLast4(device.address),
        stateLabel = label,
        tone = tone,
        canConnect = effective is ConnectionState.Idle || effective is ConnectionState.Error,
        canDisconnect = effective !is ConnectionState.Idle && effective !is ConnectionState.Disconnecting,
        autoReconnect = device.autoReconnect,
        info = info,
        capabilities = capabilityRows(device).map {
            // A real battery reading from the band confirms that capability on this band.
            if (it.title == Capability.BATTERY.title && batteryPercent != null) it.copy(verified = true) else it
        },
        batteryText = batteryPercent?.let { "$it%" } ?: "Unknown (not read from band)",
        batteryKnown = batteryPercent != null,
        diagnostics = diagnostics,
        log = log,
        model = BandCatalog.byId(device.model),
        keyStatus = keyStatus,
        keyFingerprint = keyFingerprint,
    )
}

/** Short human text for a connection log row. */
fun describeLogEntry(kind: String, detail: String?): String {
    val base = when (kind) {
        "Idle" -> "Disconnected"
        "Scanning" -> "Searching for the band"
        "Connecting" -> "Connecting"
        "DiscoveringServices" -> "Discovering services"
        "Negotiating" -> "Negotiating MTU"
        "Authenticating" -> "Authentication step (not supported yet)"
        "Connected" -> "Connected, read-only"
        "Disconnecting" -> "Disconnecting"
        "Error" -> "Error"
        "StandardRead" -> "Standard Bluetooth info"
        else -> kind
    }
    return if (detail.isNullOrBlank() || kind == "Connected" && detail.startsWith("auth=")) base else "$base ($detail)"
}

