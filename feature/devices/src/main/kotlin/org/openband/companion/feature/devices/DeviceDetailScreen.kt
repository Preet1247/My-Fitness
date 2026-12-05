package org.openband.companion.feature.devices

import org.openband.companion.core.bluetooth.discovery.Stage
import org.openband.companion.core.bluetooth.discovery.Support
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.BatteryUnknown
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import java.text.DateFormat
import java.util.Date
import org.openband.companion.core.designsystem.GroupDivider
import org.openband.companion.core.designsystem.IconBadge
import org.openband.companion.core.designsystem.InfoBanner
import org.openband.companion.core.designsystem.OBCard
import org.openband.companion.core.designsystem.OBScaffold
import org.openband.companion.core.designsystem.SectionHeader
import org.openband.companion.core.designsystem.SettingsGroup
import org.openband.companion.core.designsystem.SettingsRow
import org.openband.companion.core.designsystem.StatusChip
import org.openband.companion.core.designsystem.health

class DeviceDetailActions(
    val onConnect: () -> Unit = {},
    val onDisconnect: () -> Unit = {},
    val onAutoReconnect: (Boolean) -> Unit = {},
    val onRename: (String?) -> Unit = {},
    val onForget: () -> Unit = {},
    val onTroubleshooting: () -> Unit = {},
    val onPairingHelp: () -> Unit = {},
    /** Validate and store the user's own key; call the second argument when it was saved. */
    val onSaveKey: (String, () -> Unit) -> Unit = { _, _ -> },
    val onRemoveKey: () -> Unit = {},
    /** Validation message for the key dialog (null = none). */
    val keyError: String? = null,
    val onKeyDialogClosed: () -> Unit = {},
)

@Composable
fun DeviceDetailScreen(ui: DeviceDetailUi, actions: DeviceDetailActions, onBack: (() -> Unit)?, modifier: Modifier = Modifier) {
    var renaming by remember { mutableStateOf(false) }
    var confirmForget by remember { mutableStateOf(false) }
    var enteringKey by remember { mutableStateOf(false) }
    var confirmRemoveKey by remember { mutableStateOf(false) }

    OBScaffold(
        title = "Device", onBack = onBack, modifier = modifier,
        actions = { IconButton(onClick = { renaming = true }) { Icon(Icons.Rounded.Edit, "Rename") } },
    ) {
        OBCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(Icons.Rounded.Watch, MaterialTheme.colorScheme.primary, size = 48.dp)
                Column(Modifier.padding(start = 14.dp).weight(1f)) {
                    Text(ui.title, style = MaterialTheme.typography.titleLarge)
                    Text(
                        listOfNotNull(ui.subtitle, ui.maskedAddress).joinToString("  ·  "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            val (icon, color) = when (ui.tone) {
                ConnectionTone.CONNECTED -> Icons.Rounded.BluetoothConnected to MaterialTheme.health.success
                ConnectionTone.BUSY -> Icons.Rounded.Sync to MaterialTheme.colorScheme.primary
                ConnectionTone.IDLE -> Icons.Rounded.BluetoothDisabled to MaterialTheme.colorScheme.onSurfaceVariant
                ConnectionTone.PROBLEM -> Icons.Rounded.ErrorOutline to MaterialTheme.colorScheme.error
            }
            StatusChip(ui.stateLabel, icon, color, Modifier.padding(top = 14.dp))
            Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = actions.onConnect, enabled = ui.canConnect) { Text("Connect") }
                OutlinedButton(onClick = actions.onDisconnect, enabled = ui.canDisconnect) { Text("Disconnect") }
            }
        }

        InfoBanner(
            "Read-only: without authentication (not supported yet) the band shares no health data with OpenBand.",
            Icons.Rounded.Info, MaterialTheme.colorScheme.primary,
        )

        SectionHeader("Authentication key")
        OBCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Key, null, tint = when (ui.keyStatus) {
                    KeyStatus.STORED -> MaterialTheme.colorScheme.primary
                    KeyStatus.UNREADABLE -> MaterialTheme.colorScheme.error
                    KeyStatus.NONE -> MaterialTheme.colorScheme.onSurfaceVariant
                })
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    Text(ui.keyStatus.label, style = MaterialTheme.typography.titleSmall)
                    ui.keyFingerprint?.let {
                        Text("Fingerprint $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Text(
                "Your band's own 16-byte key. It is stored encrypted on this phone only (Android Keystore), never in " +
                    "backups, exports or logs, and is deleted when you forget the device. OpenBand does not sign in to " +
                    "Xiaomi or download keys. Every time the band is paired again in Mi Fitness it gets a new key and " +
                    "the old one stops working. OpenBand does not use the key yet, so storing it changes nothing on the band.",
                Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { enteringKey = true }) { Text(if (ui.keyStatus == KeyStatus.NONE) "Enter key" else "Replace key") }
                if (ui.keyStatus != KeyStatus.NONE) {
                    TextButton(onClick = { confirmRemoveKey = true }) { Text("Remove key", color = MaterialTheme.colorScheme.error) }
                }
            }
        }

        SettingsGroup {
            SettingsRow(
                "Auto-reconnect", subtitle = "Reconnect when the app starts and after a dropped link, with increasing delays",
                icon = Icons.Rounded.Sync,
                trailing = { Switch(checked = ui.autoReconnect, onCheckedChange = actions.onAutoReconnect) },
            )
        }

        SectionHeader("Information")
        OBCard(Modifier.fillMaxWidth()) { ui.info.forEach { KeyValueRow(it.label, it.value) } }

        SectionHeader("Capabilities")
        OBCard(Modifier.fillMaxWidth()) {
            ui.capabilities.forEach {
                KeyValueRow(
                    it.title, if (it.verified) "Verified" else "Unknown",
                    valueColor = if (it.verified) MaterialTheme.health.success else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                if (ui.capabilities.any { it.verified }) "A capability is marked Verified only after it has been confirmed on your band."
                else "A capability is marked Verified only after it has been confirmed on your band. None have been yet.",
                Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        ui.model?.let { m ->
            SectionHeader("${m.displayName} compatibility")
            OBCard(Modifier.fillMaxWidth()) {
                m.stages.forEach { st ->
                    KeyValueRow(st.stage.label, st.support.label, valueColor = when (st.support) {
                        Support.SUPPORTED -> MaterialTheme.health.success
                        Support.BLOCKED -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    })
                }
                Text(
                    m.status(Stage.AUTHENTICATION).note,
                    Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        SectionHeader("Battery")
        OBCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (ui.batteryKnown) Icons.Rounded.BatteryStd else Icons.Rounded.BatteryUnknown, null,
                    tint = if (ui.batteryKnown) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(ui.batteryText, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleMedium)
            }
            Text(
                if (ui.batteryKnown) "Latest reading from the band's standard Bluetooth battery service, taken when OpenBand connects."
                else "Shown only from real readings, taken from the band's standard Bluetooth battery service when OpenBand connects.",
                Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SectionHeader("Connection diagnostics")
        DiagnosticsPanel(ui.diagnostics)

        SectionHeader("Connection log")
        OBCard(Modifier.fillMaxWidth()) {
            if (ui.log.isEmpty()) Text("No connection attempts yet.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val fmt = remember { DateFormat.getTimeInstance(DateFormat.MEDIUM) }
            ui.log.take(12).forEach { KeyValueRow(it.text, fmt.format(Date(it.timeMs))) }
        }

        SettingsGroup(header = "Help") {
            SettingsRow("Troubleshooting", subtitle = "Step-by-step checks when the band will not connect", icon = Icons.Rounded.HelpOutline, onClick = actions.onTroubleshooting)
            GroupDivider()
            SettingsRow("Pairing instructions", subtitle = "How to connect a band the first time", icon = Icons.Rounded.Bluetooth, onClick = actions.onPairingHelp)
        }

        OutlinedButton(
            onClick = { confirmForget = true }, modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) { Text("Forget this device") }
        Text(
            "Forgetting removes the profile, its stored key, connection log and sync progress from this phone. It does not change the band or the Mi Fitness app.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (renaming) {
        var text by remember { mutableStateOf(ui.title) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Nickname") },
            text = { OutlinedTextField(text, { text = it.take(40) }, singleLine = true) },
            confirmButton = { TextButton(onClick = { actions.onRename(text); renaming = false }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Cancel") } },
        )
    }
    if (enteringKey) {
        var text by remember { mutableStateOf("") }
        val close = { enteringKey = false; actions.onKeyDialogClosed() }
        AlertDialog(
            onDismissRequest = close,
            // The key must not appear in screenshots, screen recordings or the recents thumbnail.
            properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
            title = { Text("Band key") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("32 hex digits (0-9, A-F). Spaces and colons are ignored.", style = MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(
                        text, { text = it.take(80) }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                        isError = actions.keyError != null,
                        supportingText = actions.keyError?.let { { Text(it) } },
                    )
                }
            },
            confirmButton = { TextButton(onClick = { actions.onSaveKey(text) { text = ""; close() } }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { text = ""; close() }) { Text("Cancel") } },
        )
    }
    if (confirmRemoveKey) {
        AlertDialog(
            onDismissRequest = { confirmRemoveKey = false },
            title = { Text("Remove the key?") },
            text = { Text("It is deleted from this phone. The band and the Mi Fitness app are not changed.") },
            confirmButton = { TextButton(onClick = { confirmRemoveKey = false; actions.onRemoveKey() }) { Text("Remove", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmRemoveKey = false }) { Text("Cancel") } },
        )
    }
    if (confirmForget) {
        AlertDialog(
            onDismissRequest = { confirmForget = false },
            title = { Text("Forget ${ui.title}?") },
            text = { Text("You can add it again later with Add device.") },
            confirmButton = { TextButton(onClick = { confirmForget = false; actions.onForget() }) { Text("Forget", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmForget = false }) { Text("Cancel") } },
        )
    }
}

/** Connection diagnostics: one row per check plus a plain-language explanation of the last error. */
@Composable
fun DiagnosticsPanel(ui: DiagnosticsUi, modifier: Modifier = Modifier) {
    OBCard(modifier.fillMaxWidth()) {
        ui.rows.forEach { row ->
            KeyValueRow(row.label, row.value, valueColor = if (row.tone == Tone.NEUTRAL) MaterialTheme.colorScheme.onSurface else toneColor(row.tone), dot = toneColor(row.tone), hint = row.hint)
        }
        Column(Modifier.padding(top = 10.dp)) {
            Text("Last error", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (ui.lastErrorTitle == null) Text("None", style = MaterialTheme.typography.bodyMedium)
            else {
                Text(ui.lastErrorTitle, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                Text(ui.lastErrorExplanation.orEmpty(), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
fun DiagnosticsScreen(ui: DiagnosticsUi, onBack: (() -> Unit)?, modifier: Modifier = Modifier) {
    OBScaffold(title = "Diagnostics", onBack = onBack, modifier = modifier) { DiagnosticsPanel(ui) }
}
