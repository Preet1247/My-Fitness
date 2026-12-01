package org.openband.companion.feature.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date
import org.openband.companion.core.privacy.BluetoothStatus
import org.openband.companion.core.privacy.DatabaseStatus
import org.openband.companion.core.privacy.NetworkMode
import org.openband.companion.core.privacy.PrivacyLogEntry
import org.openband.companion.core.privacy.PrivacyStatus

@Composable
fun DashboardScreen(status: PrivacyStatus, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Today", style = MaterialTheme.typography.headlineSmall)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("No data yet", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Health data will appear here once a band has been synced. " +
                        "This pre-alpha build only scans for bands.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        PrivacyCard(status)
    }
}

@Composable
fun PrivacyCard(status: PrivacyStatus, modifier: Modifier = Modifier) {
    Card(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Privacy", style = MaterialTheme.typography.titleMedium)
            StatusRow("Internet", internetText(status))
            StatusRow("Bluetooth", bluetoothText(status.bluetooth))
            StatusRow("Connected device", status.connectedDevice ?: "None")
            StatusRow("Battery", status.batteryPercent?.let { "$it%" } ?: "Unknown")
            StatusRow("Database", databaseText(status.database))
            StatusRow("Last sync", status.lastSyncMs?.let { formatTime(it) } ?: "Never")
            StatusRow("Account dependency", status.accountDependency)
            StatusRow("Ads", status.ads)
            StatusRow("Analytics", status.analytics)
            StatusRow("Telemetry", status.telemetry)
            StatusRow("Last network activity", status.lastNetworkActivity?.let(::activityText) ?: "None")
        }
    }
}

@Composable
private fun StatusRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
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
