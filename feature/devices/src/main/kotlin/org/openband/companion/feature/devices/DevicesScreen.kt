package org.openband.companion.feature.devices

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Pending
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.SignalWifiOff
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.openband.companion.core.bluetooth.BandUuids
import org.openband.companion.core.bluetooth.BlePermissions
import org.openband.companion.core.bluetooth.CompanionAssociation
import org.openband.companion.core.bluetooth.InspectionOutcome
import org.openband.companion.core.bluetooth.InspectionResult
import org.openband.companion.core.bluetooth.discovery.BandCatalog
import org.openband.companion.core.bluetooth.discovery.BandModel
import org.openband.companion.core.bluetooth.discovery.Confidence
import org.openband.companion.core.bluetooth.discovery.DiscoveredDevice
import org.openband.companion.core.bluetooth.discovery.Stage
import org.openband.companion.core.bluetooth.discovery.Support
import org.openband.companion.core.bluetooth.discovery.Transport
import org.openband.companion.core.designsystem.StatusChip
import org.openband.companion.core.designsystem.InfoBanner
import org.openband.companion.core.designsystem.OBCard
import org.openband.companion.core.designsystem.OBScaffold
import org.openband.companion.core.designsystem.health

/**
 * Stateful "Add device" screen. @param onPermissionResult called after the permission dialog so the app can refresh Bluetooth status.
 * @param onOpenDevice called with the new profile's id after "Add" (only when the view model has a repository).
 */
@Composable
fun DevicesScreen(
    viewModel: DevicesViewModel,
    onPermissionResult: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onOpenDevice: ((String) -> Unit)? = null,
    onHelp: (() -> Unit)? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        onPermissionResult()
        if (grants.values.all { it }) viewModel.startScan()
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        CompanionAssociation.addressFromResult(result.data)?.let { (name, address) -> viewModel.addFromPicker(name, address) }
    }
    DisposableEffect(Unit) { onDispose { viewModel.stopScan() } }
    LaunchedEffect(state.addedDeviceId) {
        val id = state.addedDeviceId
        if (id != null && onOpenDevice != null) { onOpenDevice(id); viewModel.consumeAdded() }
    }

    AddDeviceScreen(
        state = state,
        onScan = {
            val missing = BlePermissions.missing(context)
            if (missing.isEmpty()) viewModel.startScan() else launcher.launch(missing.toTypedArray())
        },
        onStop = viewModel::stopScan,
        onAdd = viewModel::add,
        onInspect = viewModel::inspect,
        onSystemPicker = {
            CompanionAssociation.start(context, onPending = { picker.launch(androidx.activity.result.IntentSenderRequest.Builder(it).build()) }, onFailure = { })
        },
        onHelp = onHelp,
        onBack = onBack,
        canSave = viewModel.canSave,
        onToggleOthers = viewModel::setShowOtherDevices,
        modifier = modifier,
    )
}

/** Stateless Add device screen (also used for screenshots). */
@Composable
fun AddDeviceScreen(
    state: DevicesUiState,
    onScan: () -> Unit,
    onStop: () -> Unit,
    onAdd: (DiscoveredDevice) -> Unit,
    onInspect: (DiscoveredDevice) -> Unit,
    onSystemPicker: () -> Unit,
    onHelp: (() -> Unit)?,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    canSave: Boolean = true,
    animate: Boolean = true,
    onToggleOthers: (Boolean) -> Unit = {},
) {
    OBScaffold(title = "Add device", onBack = onBack, modifier = modifier) {
        ScanHeader(state, onScan, onStop, animate)
        state.message?.let {
            val color = if (state.phase == ScanPhase.FAILED || state.phase == ScanPhase.THROTTLED) MaterialTheme.colorScheme.error else MaterialTheme.health.warning
            InfoBanner(it, Icons.Rounded.HelpOutline, color)
        }

        val candidates = state.candidates
        if (candidates.isNotEmpty()) {
            Text("Bands found", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            candidates.forEach { d ->
                key(d.address) {
                    BandRow(
                        d, saved = d.address.uppercase() in state.savedAddresses, canSave = canSave,
                        enabled = state.inspecting == null, busy = state.inspecting == d.address,
                        onAdd = { onAdd(d) }, onInspect = { onInspect(d) },
                    )
                }
            }
        }
        state.inspection?.let { InspectionCard(state.inspectedAddress, it) }

        val xiaomi = state.unrecognisedXiaomi
        if (xiaomi.isNotEmpty()) {
            Text("Other Xiaomi devices", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Text(
                "These advertise Xiaomi Bluetooth data but do not match a supported band. They may be other Xiaomi products " +
                    "(sensors, earbuds) or a band model OpenBand does not know yet. If one is your band, report its name in the pairing help.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            xiaomi.forEach { d -> key(d.address) { OtherRow(d) } }
        }

        val others = state.others
        if (others.isNotEmpty()) {
            TextButton(onClick = { onToggleOthers(!state.showOtherDevices) }) {
                Icon(if (state.showOtherDevices) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                Text("${if (state.showOtherDevices) "Hide" else "Show"} other Bluetooth devices (${others.size})", Modifier.padding(start = 6.dp))
            }
            if (state.showOtherDevices) others.forEach { d -> key(d.address) { OtherRow(d) } }
        }

        SupportedModelsCard()

        if (state.companionSupported) {
            OutlinedButton(onClick = onSystemPicker, modifier = Modifier.fillMaxWidth()) { Text("Pair with the system picker instead") }
            Text(
                "The Android picker needs no location permission and helps the phone reconnect in the background. It only selects the band; nothing is written to it.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (onHelp != null) TextButton(onClick = onHelp) { Text("Band not showing up? See troubleshooting") }
        Text(
            "Pre-alpha: adding a band saves it on this phone and lets you inspect its Bluetooth services. Reading data from the " +
                "band needs authentication, which is not available yet.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ScanHeader(state: DevicesUiState, onScan: () -> Unit, onStop: () -> Unit, animate: Boolean) {
    OBCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RadarPulse(active = state.scanning, animate = animate)
            val n = state.candidates.size
            Text(
                when (state.phase) {
                    ScanPhase.SCANNING -> if (n == 0) "Searching for bands… ${state.secondsLeft}s" else "Searching… $n band${if (n == 1) "" else "s"} found · ${state.secondsLeft}s"
                    ScanPhase.IDLE -> "Ready to search"
                    ScanPhase.FAILED -> "Scan failed"
                    ScanPhase.THROTTLED -> "Please wait"
                    ScanPhase.FINISHED -> if (n == 0) "No band found" else "$n band${if (n == 1) "" else "s"} found"
                },
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            Text(
                "Wake the band (turn the screen on) and hold it close. Close the Mi Fitness app first: a band talks to one app at a time.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.scanning) OutlinedButton(onClick = onStop) { Text("Stop") }
            else Button(onClick = onScan) {
                Icon(if (state.phase == ScanPhase.IDLE) Icons.Rounded.Search else Icons.Rounded.Refresh, null, Modifier.size(18.dp))
                Text(if (state.phase == ScanPhase.IDLE) "Scan for bands" else "Scan again", Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
private fun BandRow(d: DiscoveredDevice, saved: Boolean, canSave: Boolean, enabled: Boolean, busy: Boolean, onAdd: () -> Unit, onInspect: () -> Unit) {
    val id = d.identification
    OBCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Watch, null, Modifier.padding(end = 12.dp).size(28.dp), tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(id.model?.displayName ?: "Xiaomi band (model not recognised)", style = MaterialTheme.typography.titleMedium)
                Text(
                    listOfNotNull(d.name?.takeIf { it != id.model?.displayName }, maskAddressLast4(d.address)).joinToString("  ·  "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SignalBars(if (d.stale) 0 else signalBars(d.rssi), Modifier.padding(start = 8.dp))
        }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            StatusChip(confidenceLabel(id.confidence), Icons.Rounded.Verified, if (id.confidence == Confidence.CONFIRMED) MaterialTheme.health.success else MaterialTheme.health.warning)
            if (d.stale) StatusChip("Not advertising", Icons.Rounded.SignalWifiOff, MaterialTheme.colorScheme.onSurfaceVariant)
            else Text("${d.rssi} dBm", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            "Matched: " + id.signals.joinToString(", ") { it.label } + " · via " + d.transports.sortedBy { it.ordinal }.joinToString(" + ") { it.label },
            Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        id.beacon?.let { b ->
            Text(
                "Xiaomi product id 0x%04X".format(b.productId) + if (b.bondNew) " · in pairing mode" else "",
                Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (b.boundElsewhere) Text(
                "This band reports that it is already bound to an account. The official app would hide it; pairing a new app " +
                    "normally needs the band in pairing mode. OpenBand does not change the existing binding.",
                Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.health.warning,
            )
        }
        Text(
            supportSummary(id.model), Modifier.padding(top = 2.dp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            val ble = Transport.BLE in d.transports
            if (ble) TextButton(onClick = onInspect, enabled = enabled && !busy && !d.stale) { Text("Inspect services (read-only)") }
            else Text("Seen over Bluetooth Classic only", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            if (busy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            else if (saved) Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CheckCircle, null, Modifier.size(18.dp), tint = MaterialTheme.health.success)
                Text("Saved", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.health.success)
            }
            else if (canSave) Button(onClick = onAdd, enabled = enabled) { Text("Add") }
        }
    }
}

@Composable
private fun OtherRow(d: DiscoveredDevice) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        SignalBars(if (d.stale) 0 else signalBars(d.rssi), Modifier.padding(end = 12.dp))
        Column(Modifier.weight(1f)) {
            Text(d.name ?: "Unnamed device", style = MaterialTheme.typography.bodyLarge)
            Text(
                "${maskAddressLast4(d.address)} · " + (if (d.identification.signals.isEmpty()) "not a supported band" else d.identification.signals.joinToString(", ") { it.label }) +
                    (d.identification.beacon?.let { " · product id 0x%04X".format(it.productId) } ?: ""),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** What OpenBand can do with each catalogued model, stage by stage (honest status, no hardware claims). */
@Composable
fun SupportedModelsCard(modifier: Modifier = Modifier, initiallyExpanded: Boolean = false) {
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    OBCard(modifier.fillMaxWidth(), onClick = { expanded = !expanded }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Supported models", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, if (expanded) "Collapse" else "Expand")
        }
        Text(
            BandCatalog.featured.joinToString(" · ") { it.displayName },
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (expanded) BandCatalog.featured.forEach { m ->
            Text(m.displayName, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall)
            Text(m.family.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            m.stages.forEach { st ->
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.Top) {
                    Icon(supportIcon(st.support), null, Modifier.size(16.dp).padding(top = 2.dp), tint = supportColor(st.support))
                    Column(Modifier.padding(start = 8.dp)) {
                        Text("${st.stage.label}: ${st.support.label}", style = MaterialTheme.typography.bodySmall)
                        Text(st.note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

private fun confidenceLabel(c: Confidence): String = when (c) {
    Confidence.CONFIRMED -> "Identified"
    Confidence.LIKELY -> "Probably this model"
    Confidence.POSSIBLE -> "Xiaomi device"
    Confidence.NONE -> "Unknown"
}

/** One line: how far this model works today. */
internal fun supportSummary(model: BandModel?): String {
    if (model == null) return "Unknown model: discovery and read-only inspection only."
    val auth = model.status(Stage.AUTHENTICATION).support
    return "Discovery: ${model.status(Stage.DISCOVERY).support.label.lowercase()} · Pairing: ${auth.label.lowercase()}"
}

private fun supportIcon(s: Support): ImageVector = when (s) {
    Support.SUPPORTED -> Icons.Rounded.CheckCircle
    Support.IMPLEMENTED_UNVERIFIED, Support.PARTIAL -> Icons.Rounded.Pending
    Support.NOT_YET -> Icons.Rounded.RemoveCircleOutline
    Support.BLOCKED -> Icons.Rounded.Block
}

@Composable
private fun supportColor(s: Support): Color = when (s) {
    Support.SUPPORTED -> MaterialTheme.health.success
    Support.IMPLEMENTED_UNVERIFIED, Support.PARTIAL -> MaterialTheme.health.warning
    Support.NOT_YET -> MaterialTheme.colorScheme.onSurfaceVariant
    Support.BLOCKED -> MaterialTheme.colorScheme.error
}

@Composable
private fun InspectionCard(address: String?, outcome: InspectionOutcome) {
    OBCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Inspection ${address?.let(::maskAddress) ?: ""}", style = MaterialTheme.typography.titleMedium)
            when (outcome) {
                is InspectionOutcome.Failed -> Text("Failed: ${outcome.reason}")
                is InspectionOutcome.Found -> InspectionDetails(outcome.result)
            }
        }
    }
}

@Composable
private fun InspectionDetails(r: InspectionResult) {
    Text("Service 0xFE95: ${if (r.servicePresent) "present" else "not found"}")
    Text("MTU: ${r.mtu ?: "not negotiated"}")
    BandUuids.EXPECTED.forEach { (short, role) ->
        Text("0x%02X %s: %s".format(short, role, if (r.expectedPresent[short] == true) "present" else "missing"))
    }
    if (r.characteristics.isNotEmpty()) {
        Text("All characteristics in service:", style = MaterialTheme.typography.labelLarge)
        r.characteristics.forEach { c ->
            val id = c.shortUuid?.let { "0x%02X".format(it) } ?: c.uuid
            Text("$id  [${c.properties.joinToString(", ")}]", style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Shows only the last two octets of a Bluetooth address. */
internal fun maskAddress(address: String): String =
    address.split(':').takeLast(2).joinToString(":", prefix = "XX:XX:XX:XX:")
