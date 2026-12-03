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
import org.openband.companion.core.designsystem.OBCard
import org.openband.companion.core.designsystem.OBScaffold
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.openband.companion.core.privacy.NetworkMode

@Composable
fun SettingsScreen(viewModel: SettingsViewModel, onOpenBackup: () -> Unit = {}, modifier: Modifier = Modifier, onBack: (() -> Unit)? = null) {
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

    OBScaffold(stringResource(R.string.data_title), onBack, modifier) {

        OBCard(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.data_network), style = MaterialTheme.typography.titleMedium)
                if (!viewModel.networkSelectable) {
                    Text(stringResource(R.string.data_offline_build))
                } else {
                    NetworkMode.entries.forEach { m ->
                        Row(
                            Modifier.fillMaxWidth().selectable(selected = mode == m, role = Role.RadioButton) { viewModel.setMode(m) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = mode == m, onClick = null)
                            Text(stringResource(modeLabel(m)), Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp))
                        }
                    }
                    Text(
                        stringResource(R.string.data_network_note),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        OBCard(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.data_your_data), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.data_your_data_body), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.data_export_plain_warning), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                OutlinedButton(onClick = { jsonLauncher.launch("openband-export.json") }) { Text(stringResource(R.string.data_export_json)) }
                OutlinedButton(onClick = { csvLauncher.launch("openband-export-csv.zip") }) { Text(stringResource(R.string.data_export_csv)) }
                Button(
                    onClick = { confirmDelete = true },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) { Text(stringResource(R.string.data_delete_all)) }
            }
        }

        OBCard(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.me_backup), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.data_backup_body),
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedButton(onClick = onOpenBackup) { Text(stringResource(R.string.me_backup)) }
            }
        }

        message?.let {
            Text(
                stringResource(
                    when (it) {
                        DataMessage.EXPORT_OK -> R.string.data_msg_export_ok
                        DataMessage.EXPORT_FAILED -> R.string.data_msg_export_failed
                        DataMessage.DELETE_OK -> R.string.data_msg_delete_ok
                        DataMessage.DELETE_FAILED -> R.string.data_msg_delete_failed
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        OBCard(Modifier.fillMaxWidth()) {
            Column {
                Text(stringResource(R.string.data_about), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.data_about_body), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.data_delete_title)) },
            text = { Text(stringResource(R.string.data_delete_body)) },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; viewModel.deleteAll() }) { Text(stringResource(R.string.data_delete_confirm)) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.data_cancel)) } },
        )
    }
}

private fun modeLabel(m: NetworkMode) = when (m) {
    NetworkMode.OFFLINE -> R.string.data_mode_offline
    NetworkMode.ONLINE -> R.string.data_mode_online
    NetworkMode.LOCAL_NETWORK -> R.string.data_mode_local
}
