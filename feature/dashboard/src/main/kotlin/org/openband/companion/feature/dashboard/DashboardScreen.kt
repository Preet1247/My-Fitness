package org.openband.companion.feature.dashboard

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date
import org.openband.companion.core.designsystem.GroupDivider
import org.openband.companion.core.designsystem.IconBadge
import org.openband.companion.core.designsystem.OBCard
import org.openband.companion.core.designsystem.OBScaffold
import org.openband.companion.core.designsystem.SettingsGroup
import org.openband.companion.core.designsystem.SettingsRow
import org.openband.companion.core.designsystem.health
import org.openband.companion.core.privacy.BluetoothStatus
import org.openband.companion.core.privacy.DatabaseStatus
import org.openband.companion.core.privacy.NetworkMode
import org.openband.companion.core.privacy.PrivacyLogEntry
import org.openband.companion.core.privacy.PrivacyStatus

/** Short text for the privacy pill on the Health tab. */
fun privacyPillText(status: PrivacyStatus): String = if (!status.internetCapableBuild || status.internetMode == NetworkMode.OFFLINE) "Offline" else internetText(status)

/** Privacy dashboard: what this app can and cannot do with your data, live from the privacy state. */
@Composable
fun PrivacyDashboardScreen(status: PrivacyStatus, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val ok = MaterialTheme.health.success
    OBScaffold("Privacy", onBack, modifier) {
        OBCard(Modifier.fillMaxWidth(), containerColor = MaterialTheme.colorScheme.primaryContainer) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(Icons.Rounded.Shield, MaterialTheme.colorScheme.primary, size = 52.dp)
                Column(Modifier.padding(start = 16.dp)) {
                    Text("Your data stays on this phone", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text(
                        if (!status.internetCapableBuild) "This build has no internet permission at all." else "Network access is controlled by you.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                    )
                }
            }
        }
        SettingsGroup(header = "Network") {
            SettingsRow("Internet", subtitle = internetText(status), icon = Icons.Rounded.CloudOff, iconColor = ok, trailing = null)
            GroupDivider()
            SettingsRow("Last network activity", subtitle = status.lastNetworkActivity?.let(::activityText) ?: "None", icon = Icons.Rounded.Public, iconColor = ok, trailing = null)
        }
        SettingsGroup(header = "Band") {
            SettingsRow("Bluetooth", subtitle = bluetoothText(status.bluetooth), icon = Icons.Rounded.Bluetooth, trailing = null)
            GroupDivider()
            SettingsRow("Connected device", subtitle = status.connectedDevice ?: "None", icon = Icons.Rounded.Watch, trailing = null)
            GroupDivider()
            SettingsRow("Battery", subtitle = status.batteryPercent?.let { "$it%" } ?: "Unknown", icon = Icons.Rounded.Watch, trailing = null)
            GroupDivider()
            SettingsRow("Last sync", subtitle = status.lastSyncMs?.let(::formatTime) ?: "Never", icon = Icons.Rounded.Sync, trailing = null)
        }
        SettingsGroup(header = "Storage and tracking") {
            SettingsRow("Database", subtitle = databaseText(status.database), icon = Icons.Rounded.Lock, iconColor = if (status.database == DatabaseStatus.ENCRYPTED) ok else MaterialTheme.colorScheme.error, trailing = null)
            GroupDivider()
            SettingsRow("Account dependency", subtitle = status.accountDependency, icon = Icons.Rounded.Block, iconColor = ok, trailing = null)
            GroupDivider()
            SettingsRow("Ads", subtitle = status.ads, icon = Icons.Rounded.Block, iconColor = ok, trailing = null)
            GroupDivider()
            SettingsRow("Analytics", subtitle = status.analytics, icon = Icons.Rounded.Block, iconColor = ok, trailing = null)
            GroupDivider()
            SettingsRow("Telemetry", subtitle = status.telemetry, icon = Icons.Rounded.Block, iconColor = ok, trailing = null)
        }
    }
}

internal fun internetText(s: PrivacyStatus): String = when {
    !s.internetCapableBuild -> "Offline (no permission)"
    s.internetMode == NetworkMode.OFFLINE -> "Offline"
    s.internetMode == NetworkMode.ONLINE -> "Online"
    else -> "Local network only"
}

internal fun bluetoothText(b: BluetoothStatus) = when (b) {
    BluetoothStatus.UNSUPPORTED -> "Not supported"
    BluetoothStatus.DISABLED -> "Off"
    BluetoothStatus.PERMISSION_NEEDED -> "Permission needed"
    BluetoothStatus.READY -> "Ready"
}

internal fun databaseText(d: DatabaseStatus) = when (d) {
    DatabaseStatus.ENCRYPTED -> "Encrypted"
    DatabaseStatus.UNENCRYPTED -> "Not encrypted"
    DatabaseStatus.UNAVAILABLE -> "Unavailable"
}

private fun activityText(e: PrivacyLogEntry) =
    "${e.feature} ${e.target} ${if (e.allowed) "allowed" else "refused"} ${formatTime(e.timestampMs)}"

private fun formatTime(ms: Long): String = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ms))
