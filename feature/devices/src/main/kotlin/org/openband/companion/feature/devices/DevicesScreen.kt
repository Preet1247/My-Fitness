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
import org.openband.companion.core.bluetooth.ScannedBand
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
        modifier = modifier,
    )
}

/** Stateless Add device screen (also used for screenshots). */
@Composable
fun AddDeviceScreen(
    state: DevicesUiState,
    onScan: () -> Unit,
    onStop: () -> Unit,
    onAdd: (ScannedBand) -> Unit,
    onInspect: (ScannedBand) -> Unit,
    onSystemPicker: () -> Unit,
    onHelp: (() -> Unit)?,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    canSave: Boolean = true,
    animate: Boolean = true,
) {
    OBScaffold(title = "Add device", onBack = onBack, modifier = modifier) {
        OBCard(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                RadarPulse(active = state.scanning, animate = animate)
                Text(
                    when {
                        state.scanning -> "Searching for bands… ${state.secondsLeft}s"
                        state.bands.isEmpty() -> "Ready to search"
                        else -> "${state.bands.size} band${if (state.bands.size == 1) "" else "s"} found"
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    "Hold the band close and keep it awake. Close the Mi Fitness app first: a band can only talk to one app at a time.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.scanning) OutlinedButton(onClick = onStop) { Text("Stop") }
                else Button(onClick = onScan) { Icon(Icons.Rounded.Search, null, Modifier.size(18.dp)); Text("Scan for bands", Modifier.padding(start = 8.dp)) }
            }
        }
        state.message?.let { InfoBanner(it, Icons.Rounded.HelpOutline, MaterialTheme.health.warning) }

        if (state.bands.isNotEmpty()) {
            Text("Nearby bands", style = MaterialTheme.typography.titleMedium)
            state.bands.forEach { band ->
                BandRow(
                    band, saved = band.address in state.savedAddresses, canSave = canSave,
                    enabled = state.inspecting == null, busy = state.inspecting == band.address,
                    onAdd = { onAdd(band) }, onInspect = { onInspect(band) },
                )
            }
        }
        state.inspection?.let { InspectionCard(state.inspectedAddress, it) }

        if (state.companionSupported) {
            OutlinedButton(onClick = onSystemPicker, modifier = Modifier.fillMaxWidth()) { Text("Pair with the system picker instead") }
            Text(
                "The Android picker needs no location permission and helps the phone reconnect in the background. It only selects the band; nothing is written to it.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (onHelp != null) TextButton(onClick = onHelp) { Text("Band not showing up? See pairing help") }
        Text(
            "Pre-alpha: adding a band only saves it on this phone. Reading data from the band needs authentication, which is not supported yet.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun BandRow(band: ScannedBand, saved: Boolean, canSave: Boolean, enabled: Boolean, busy: Boolean, onAdd: () -> Unit, onInspect: () -> Unit) {
    OBCard(Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SignalBars(signalBars(band.rssi), Modifier.padding(end = 14.dp))
            Column(Modifier.weight(1f)) {
                Text(band.name ?: "Unnamed band", style = MaterialTheme.typography.titleMedium)
                Text("${maskAddressLast4(band.address)}  ·  ${band.rssi} dBm", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (busy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            else if (saved) Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CheckCircle, null, Modifier.size(18.dp), tint = MaterialTheme.health.success)
                Text("Saved", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.health.success)
            }
            else if (canSave) Button(onClick = onAdd, enabled = enabled) { Text("Add") }
        }
        TextButton(onClick = onInspect, enabled = enabled && !busy) { Text("Inspect services (read-only)") }
    }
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
