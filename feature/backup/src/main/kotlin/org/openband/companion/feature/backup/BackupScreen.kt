package org.openband.companion.feature.backup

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.openband.companion.core.backup.BackupFormat

const val BACKUP_PRIVACY_TEXT = "Backups are encrypted and stay on your device or wherever you save them. OpenBand never uploads them."

private enum class Dialog { NONE, CREATE_PASSWORD, RESTORE_PASSWORD }

@Composable
fun BackupScreen(viewModel: BackupViewModel, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val resolver = context.contentResolver
    var dialog by remember { mutableStateOf(Dialog.NONE) }
    var restoreUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var autoPasswordDialog by remember { mutableStateOf(false) }

    val createLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) viewModel.createBackup { resolver.openOutputStream(uri, "wt") } else viewModel.cancelCreate()
    }
    val openLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { restoreUri = uri; dialog = Dialog.RESTORE_PASSWORD }
    }
    val treeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) { viewModel.folderPicked(context, uri); autoPasswordDialog = true }
    }

    val auto = state.auto
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("Back") }
            Text("Backup & restore", style = MaterialTheme.typography.headlineSmall)
        }
        Text(BACKUP_PRIVACY_TEXT, style = MaterialTheme.typography.bodyMedium)

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Manual backup", style = MaterialTheme.typography.titleMedium)
                Text("Choose a password and a place to save the file. Restore needs the same password.", style = MaterialTheme.typography.bodySmall)
                Button(enabled = !state.busy, onClick = { dialog = Dialog.CREATE_PASSWORD }) { Text("Create backup now") }
                OutlinedButton(enabled = !state.busy, onClick = { openLauncher.launch(arrayOf("*/*")) }) { Text("Restore from backup") }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Automatic backup", style = MaterialTheme.typography.titleMedium)
                if (!auto.enabled) {
                    Text("Off. Saves an encrypted backup to a folder you pick, on a schedule, without using the network.", style = MaterialTheme.typography.bodySmall)
                    Button(enabled = !state.busy, onClick = { treeLauncher.launch(null) }) { Text("Turn on: choose folder") }
                } else {
                    Text("On. Folder: ${folderLabel(auto.folder)}", style = MaterialTheme.typography.bodyMedium)
                    Text("Frequency", style = MaterialTheme.typography.labelLarge)
                    Frequency.entries.forEach { f ->
                        Row(
                            Modifier.fillMaxWidth().selectable(selected = auto.frequency == f, role = Role.RadioButton) { viewModel.setFrequency(f) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = auto.frequency == f, onClick = null)
                            Text(f.label, Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp))
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Keep last ${auto.keep} backups", Modifier.weight(1f))
                        OutlinedButton(enabled = auto.keep > AutoBackupSettings.MIN_KEEP, onClick = { viewModel.setKeep(auto.keep - 1) }) { Text("-") }
                        OutlinedButton(enabled = auto.keep < AutoBackupSettings.MAX_KEEP, onClick = { viewModel.setKeep(auto.keep + 1) }) { Text("+") }
                    }
                    Text("Older backup files in that folder (openband-backup-*.obk only) are deleted.", style = MaterialTheme.typography.bodySmall)
                    Text(
                        if (auto.lastStatus == AutoStatus.NEVER) "Last backup: none yet"
                        else "Last attempt: ${BackupViewModel.formatMillis(auto.lastAttemptMs)} - ${BackupViewModel.statusText(auto.lastStatus)}" +
                            if (auto.lastSuccessMs > 0 && auto.lastStatus != AutoStatus.OK) "\nLast success: ${BackupViewModel.formatMillis(auto.lastSuccessMs)}" else "",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(enabled = !state.busy, onClick = viewModel::backupNow) { Text("Back up now") }
                        OutlinedButton(enabled = !state.busy, onClick = { treeLauncher.launch(null) }) { Text("Change folder") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(enabled = !state.busy, onClick = { autoPasswordDialog = true }) { Text("Change password") }
                        TextButton(enabled = !state.busy, onClick = viewModel::disableAuto) { Text("Turn off") }
                    }
                    Text("The key is protected by the Android Keystore on this phone; the password itself is not stored.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        if (state.busy) Text("Working...", style = MaterialTheme.typography.bodyMedium)
        state.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }

    when (dialog) {
        Dialog.CREATE_PASSWORD -> PasswordDialog(
            title = "Protect this backup",
            confirmLabel = "Choose location",
            askTwice = true,
            onCancel = { dialog = Dialog.NONE },
            onConfirm = { pw ->
                dialog = Dialog.NONE
                viewModel.setCreatePassword(pw)
                createLauncher.launch(viewModel.suggestedFileName())
            },
        )
        Dialog.RESTORE_PASSWORD -> PasswordDialog(
            title = "Backup password",
            confirmLabel = "Open",
            askTwice = false,
            onCancel = { dialog = Dialog.NONE; restoreUri = null },
            onConfirm = { pw ->
                val uri = restoreUri
                dialog = Dialog.NONE; restoreUri = null
                if (uri != null) viewModel.inspect({ resolver.openInputStream(uri) }, pw) else pw.fill('\u0000')
            },
        )
        Dialog.NONE -> Unit
    }

    if (autoPasswordDialog) {
        PasswordDialog(
            title = "Password for automatic backups",
            confirmLabel = "Turn on",
            askTwice = true,
            onCancel = { autoPasswordDialog = false; viewModel.cancelPendingFolder() },
            onConfirm = { pw -> autoPasswordDialog = false; viewModel.enableAuto(pw) },
        )
    }

    state.restoreSummary?.let { s ->
        AlertDialog(
            onDismissRequest = viewModel::cancelRestore,
            title = { Text("Replace current data?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Backup made: ${s.createdAt}")
                    Text("App version: ${s.appVersion}")
                    s.counts.forEach { (k, v) -> Text("$k: $v", style = MaterialTheme.typography.bodySmall) }
                    Text("This replaces all current data on this phone with the backup. It cannot be undone.", style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = { TextButton(onClick = viewModel::confirmRestore) { Text("Replace data") } },
            dismissButton = { TextButton(onClick = viewModel::cancelRestore) { Text("Cancel") } },
        )
    }
}

private fun folderLabel(uri: android.net.Uri?): String =
    uri?.lastPathSegment?.substringAfterLast(':')?.ifBlank { null } ?: "chosen folder"

/** Password entry must not appear in screenshots, screen recordings or the recents thumbnail (FLAG_SECURE on the dialog window). */
internal val PasswordDialogProperties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn)

@Composable
private fun PasswordDialog(
    title: String,
    confirmLabel: String,
    askTwice: Boolean,
    onCancel: () -> Unit,
    onConfirm: (CharArray) -> Unit,
) {
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    val tooShort = askTwice && pw.length < BackupFormat.MIN_PASSWORD_LENGTH
    val mismatch = askTwice && pw != pw2
    val valid = if (askTwice) !tooShort && !mismatch else pw.isNotEmpty()
    AlertDialog(
        onDismissRequest = onCancel,
        properties = PasswordDialogProperties,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (askTwice) {
                    Text(
                        "If you lose this password, the backup cannot be recovered. Nobody, including the developers, can reset it.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                OutlinedTextField(
                    value = pw, onValueChange = { pw = it }, singleLine = true, label = { Text("Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                    supportingText = if (askTwice) ({ Text("At least ${BackupFormat.MIN_PASSWORD_LENGTH} characters") }) else null,
                    isError = askTwice && pw.isNotEmpty() && tooShort,
                )
                if (askTwice) {
                    OutlinedTextField(
                        value = pw2, onValueChange = { pw2 = it }, singleLine = true, label = { Text("Repeat password") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                        isError = pw2.isNotEmpty() && mismatch,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = { val c = pw.toCharArray(); pw = ""; pw2 = ""; onConfirm(c) }) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
    )
}
