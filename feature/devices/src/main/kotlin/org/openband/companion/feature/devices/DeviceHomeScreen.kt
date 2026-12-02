package org.openband.companion.feature.devices

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BluetoothConnected
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import org.openband.companion.core.designsystem.GroupDivider
import org.openband.companion.core.designsystem.IconBadge
import org.openband.companion.core.designsystem.OBCard
import org.openband.companion.core.designsystem.OBScaffold
import org.openband.companion.core.designsystem.ScreenPadding
import org.openband.companion.core.designsystem.SettingsGroup
import org.openband.companion.core.designsystem.SettingsRow
import org.openband.companion.core.designsystem.StatusChip
import org.openband.companion.core.designsystem.health

/** What the Device tab shows. `name == null` means no band is paired/connected. */
data class DeviceHomeUi(
    val name: String?,
    val connected: Boolean,
    val batteryPercent: Int?,
    val lastSyncText: String,
    val statusText: String,
)

/** The band settings that will need a connection; each opens a placeholder for now. */
enum class BandSetting(val title: String, val subtitle: String, val icon: ImageVector) {
    NOTIFICATIONS("Notifications", "App alerts, calls and messages", Icons.Rounded.Notifications),
    ALARMS("Alarms", "Smart wake-up and alarm schedule", Icons.Rounded.Alarm),
    HEALTH_MONITORING("Health monitoring", "Heart rate, SpO2 and stress intervals", Icons.Rounded.FavoriteBorder),
    DISPLAY("Display & watch faces", "Brightness, raise to wake, faces", Icons.Rounded.PhoneAndroid),
    DND("Do not disturb", "Quiet hours on the band", Icons.Rounded.DoNotDisturbOn),
    FIRMWARE("Firmware info", "Version and update status", Icons.Rounded.Info),
}

/** Device tab: band hero card, quick actions, settings sections and "Add device". */
@Composable
fun DeviceHomeScreen(
    ui: DeviceHomeUi,
    onFindDevice: () -> Unit,
    onSyncNow: () -> Unit,
    onOpenSetting: (BandSetting) -> Unit,
    onAddDevice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
    Column(
        modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = ScreenPadding).padding(top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Device", style = MaterialTheme.typography.headlineSmall)
        HeroCard(ui, onFindDevice, onSyncNow, onAddDevice)
        SettingsGroup(header = "Band settings") {
            BandSetting.entries.forEachIndexed { i, s ->
                if (i > 0) GroupDivider()
                SettingsRow(s.title, subtitle = s.subtitle, icon = s.icon, onClick = { onOpenSetting(s) })
            }
        }
        SettingsGroup(header = "Devices") {
            SettingsRow("Add device", subtitle = "Scan for nearby bands and inspect them (read-only)", icon = Icons.Rounded.Add, onClick = onAddDevice)
        }
    }
    }
}

@Composable
private fun HeroCard(ui: DeviceHomeUi, onFind: () -> Unit, onSync: () -> Unit, onAdd: () -> Unit) {
    val connected = ui.connected
    OBCard(Modifier.fillMaxWidth(), containerColor = MaterialTheme.colorScheme.primaryContainer) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BandIllustration(Modifier.width(92.dp).height(150.dp), active = connected)
            Column(Modifier.padding(start = 20.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(ui.name ?: "No band connected", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                if (connected) StatusChip("Connected", Icons.Rounded.BluetoothConnected, MaterialTheme.health.success)
                else StatusChip("Not connected", Icons.Rounded.BluetoothDisabled, MaterialTheme.colorScheme.outline)
                val pct = ui.batteryPercent
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.BatteryChargingFull, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text(pct?.let { "$it%" } ?: "Battery unknown", Modifier.padding(start = 6.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                if (pct != null) LinearProgressIndicator(
                    progress = { pct / 100f }, Modifier.fillMaxWidth().height(6.dp),
                    color = MaterialTheme.health.success, trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.15f), strokeCap = StrokeCap.Round,
                )
                Text("Last sync: ${ui.lastSyncText}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f))
            }
        }
        Row(Modifier.padding(top = 18.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = onFind, enabled = connected, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.Vibration, null, Modifier.size(18.dp)); Text("Find device", Modifier.padding(start = 8.dp))
            }
            Button(onClick = onSync, enabled = connected, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.Sync, null, Modifier.size(18.dp)); Text("Sync now", Modifier.padding(start = 8.dp))
            }
        }
        if (!connected) {
            Text(
                "Find device and Sync now need a connected band. Syncing is not available in this pre-alpha build.",
                Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
            )
            Button(onClick = onAdd, Modifier.padding(top = 12.dp).fillMaxWidth()) {
                Icon(Icons.Rounded.Add, null, Modifier.size(18.dp)); Text("Add device", Modifier.padding(start = 8.dp))
            }
        }
    }
}

/** An original, simple band drawing: a strap with a rounded watch body and a small display. */
@Composable
fun BandIllustration(modifier: Modifier = Modifier, active: Boolean = true) {
    val strap = MaterialTheme.colorScheme.primary
    val body = MaterialTheme.colorScheme.inverseSurface
    val screenTop = if (active) MaterialTheme.health.spo2 else MaterialTheme.colorScheme.outline
    val screenBottom = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    val ink = Color.White
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        // strap
        drawRoundRect(Brush.verticalGradient(listOf(strap.copy(alpha = 0.25f), strap, strap.copy(alpha = 0.25f))), Offset(w * 0.3f, 0f), Size(w * 0.4f, h), CornerRadius(w * 0.12f))
        // body
        val bw = w * 0.86f
        val bh = h * 0.58f
        val bx = (w - bw) / 2
        val by = (h - bh) / 2
        drawRoundRect(body, Offset(bx, by), Size(bw, bh), CornerRadius(bw * 0.3f))
        // screen
        val sx = bx + bw * 0.1f
        val sy = by + bh * 0.07f
        val sw = bw * 0.8f
        val sh = bh * 0.86f
        drawRoundRect(Brush.verticalGradient(listOf(screenTop.copy(alpha = if (active) 0.9f else 0.35f), screenBottom.copy(alpha = if (active) 0.95f else 0.35f)), sy, sy + sh), Offset(sx, sy), Size(sw, sh), CornerRadius(sw * 0.24f))
        // tiny activity ring + bars on the display
        val cx = sx + sw / 2
        val cy = sy + sh * 0.38f
        val r = sw * 0.25f
        drawArc(ink.copy(alpha = 0.35f), 0f, 360f, false, Offset(cx - r, cy - r), Size(r * 2, r * 2), style = Stroke(sw * 0.07f))
        if (active) drawArc(ink, -90f, 250f, false, Offset(cx - r, cy - r), Size(r * 2, r * 2), style = Stroke(sw * 0.07f, cap = StrokeCap.Round))
        val barY = sy + sh * 0.78f
        listOf(0.55f, 0.8f, 0.4f).forEachIndexed { i, f ->
            val bx0 = sx + sw * (0.2f + i * 0.22f)
            drawRoundRect(ink.copy(alpha = if (active) 0.9f else 0.35f), Offset(bx0, barY + sh * (0.14f - 0.14f * f)), Size(sw * 0.12f, sh * 0.14f * f), CornerRadius(sw * 0.04f))
        }
    }
}

/** Placeholder for band settings that need a connection. */
@Composable
fun ComingSoonScreen(title: String, icon: ImageVector, onBack: () -> Unit, modifier: Modifier = Modifier) {
    OBScaffold(title, onBack, modifier) {
        OBCard(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                IconBadge(icon, MaterialTheme.colorScheme.primary, size = 64.dp)
                Text("Requires connection to band — coming soon", style = MaterialTheme.typography.titleMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Text(
                    "OpenBand does not write any setting to a band until reading from that band has been verified on real hardware.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
    }
}
