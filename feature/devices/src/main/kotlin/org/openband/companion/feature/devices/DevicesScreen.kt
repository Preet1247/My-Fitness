package org.openband.companion.feature.devices

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import org.openband.companion.core.designsystem.OBCard
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.openband.companion.core.bluetooth.BandUuids
import org.openband.companion.core.bluetooth.BlePermissions
import org.openband.companion.core.bluetooth.InspectionOutcome
import org.openband.companion.core.bluetooth.InspectionResult
import org.openband.companion.core.bluetooth.ScannedBand

/** @param onPermissionResult called after the permission dialog so the app can refresh Bluetooth status. */
@Composable
fun DevicesScreen(viewModel: DevicesViewModel, onPermissionResult: () -> Unit, modifier: Modifier = Modifier, onBack: (() -> Unit)? = null) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        onPermissionResult()
        if (grants.values.all { it }) viewModel.startScan()
    }
    DisposableEffect(Unit) { onDispose { viewModel.stopScan() } }

    androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
    Column(
        modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            Text("Add device", style = MaterialTheme.typography.headlineSmall)
        }
        Text(
            "Looks for nearby bands and can connect once to list which protocol characteristics exist. " +
                "Nothing is written to the band. Pre-alpha: not yet tested on a band.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (state.scanning) {
                OutlinedButton(onClick = viewModel::stopScan) { Text("Stop scan") }
                CircularProgressIndicator(Modifier.padding(start = 4.dp), strokeWidth = 2.dp)
            } else {
                Button(onClick = {
                    val missing = BlePermissions.missing(context)
                    if (missing.isEmpty()) viewModel.startScan() else launcher.launch(missing.toTypedArray())
                }) { Text("Scan for bands") }
            }
        }
        state.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.bands.isEmpty() && state.scanning) item { Text("Searching…") }
            items(state.bands, key = { it.address }) { band ->
                BandRow(band, enabled = state.inspecting == null, busy = state.inspecting == band.address) {
                    viewModel.inspect(band)
                }
            }
            state.inspection?.let { outcome ->
                item { InspectionCard(state.inspectedAddress, outcome) }
            }
        }
    }
    }
}

@Composable
private fun BandRow(band: ScannedBand, enabled: Boolean, busy: Boolean, onInspect: () -> Unit) {
    OBCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(band.name ?: "Unnamed band", style = MaterialTheme.typography.titleMedium)
                Text("${maskAddress(band.address)}  ·  ${band.rssi} dBm", style = MaterialTheme.typography.bodySmall)
            }
            if (busy) CircularProgressIndicator(strokeWidth = 2.dp) else {
                OutlinedButton(onClick = onInspect, enabled = enabled) { Text("Inspect") }
            }
        }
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
