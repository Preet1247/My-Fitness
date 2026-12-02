package org.openband.companion.feature.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.openband.companion.core.privacy.NetworkMode

@Composable
fun SettingsScreen(viewModel: SettingsViewModel, onOpenBackup: () -> Unit = {}, modifier: Modifier = Modifier) {
    val mode by viewModel.networkMode.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val resolver = LocalContext.current.contentResolver
    var confirmDelete by remember { mutableStateOf(false) }

    val jsonLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) viewModel.export(ExportKind.JSON) { resolver.openOutputStream(uri) }
    }
    val csvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) viewModel.export(ExportKind.CSV_ZIP) { resolver.openOutputStream(uri) }
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineSmall)

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Network", style = MaterialTheme.typography.titleMedium)
                if (!viewModel.networkSelectable) {
                    Text("Offline — this build cannot access the internet")
                } else {
                    NetworkMode.entries.forEach { m ->
                        Row(
                            Modifier.fillMaxWidth().selectable(selected = mode == m, role = Role.RadioButton) { viewModel.setMode(m) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = mode == m, onClick = null)
                            Text(modeLabel(m), Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp))
                        }
                    }
                    Text(
                        "No feature uses the network yet; every request is refused and logged.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Your data", style = MaterialTheme.typography.titleMedium)
                Text("Everything is stored encrypted on this phone. Exports go only where you save them.", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { jsonLauncher.launch("openband-export.json") }) { Text("Export JSON") }
                OutlinedButton(onClick = { csvLauncher.launch("openband-export-csv.zip") }) { Text("Export CSV (zip)") }
                Button(
                    onClick = { confirmDelete = true },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text("Delete all data") }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Backup & restore", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Backups are encrypted and stay on your device or wherever you save them. OpenBand never uploads them.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedButton(onClick = onOpenBackup) { Text("Backup & restore") }
            }
        }

        message?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium)
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("About", style = MaterialTheme.typography.titleMedium)
                Text("OpenBand — independent, privacy-first companion. Pre-alpha, read-only, not yet tested on a band.", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete all data?") },
            text = { Text("This permanently removes every record stored by this app on this phone. Export first if you want a copy.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; viewModel.deleteAll() }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

private fun modeLabel(m: NetworkMode) = when (m) {
    NetworkMode.OFFLINE -> "Offline (default)"
    NetworkMode.ONLINE -> "Online (only for features you enable)"
    NetworkMode.LOCAL_NETWORK -> "Local network only"
}
