package org.openband.companion.feature.notifications

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.openband.companion.core.designsystem.GroupDivider
import org.openband.companion.core.designsystem.InfoBanner
import org.openband.companion.core.designsystem.OBCard
import org.openband.companion.core.designsystem.OBScaffold
import org.openband.companion.core.designsystem.SectionHeader
import org.openband.companion.core.designsystem.SettingsGroup
import org.openband.companion.core.designsystem.SettingsRow
import org.openband.companion.core.designsystem.health

/** The route string reserved for this screen in the host app's navigation. */
object NotificationsRoutes { const val NOTIFICATIONS = "notifications" }

/**
 * Stateful entry point: wire as `route == NotificationsRoutes.NOTIFICATIONS -> NotificationsRoute(bandStatus, ::pop)`.
 * [bandStatus] is shown in the connection banner (e.g. the current connection state label).
 */
@Composable
fun NotificationsRoute(bandStatus: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val vm: NotificationsViewModel = viewModel(factory = NotificationsViewModel.factory(context))
    val ui by vm.ui.collectAsStateWithLifecycle()
    vm.setBandStatus(bandStatus)

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) vm.refresh() }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    // READ_PHONE_STATE is requested only here, when the user turns call alerts on.
    val phonePermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.setCallAlerts(granted); vm.refresh()
    }
    val u = ui ?: return OBScaffold("Notifications", onBack, modifier) { Text("Loading…") }
    NotificationSettingsScreen(
        u,
        NotificationActions(
            onEnableListener = { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
            onToggleApp = vm::toggleApp, onIgnoreOngoing = vm::ignoreOngoing, onIgnoreSilent = vm::ignoreSilent,
            onQuietEnabled = vm::quietEnabled, onQuietStartDelta = vm::quietStartDelta, onQuietEndDelta = vm::quietEndDelta,
            onAddKeyword = vm::addKeyword, onRemoveKeyword = vm::removeKeyword,
            onCallAlerts = { on -> if (on && !u.callPermissionGranted) phonePermission.launch(Manifest.permission.READ_PHONE_STATE) else vm.setCallAlerts(on) },
            onVibration = vm::setVibration,
            onOpenBatterySettings = {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            },
        ),
        onBack, modifier,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotificationSettingsScreen(ui: NotificationsUi, actions: NotificationActions, onBack: (() -> Unit)?, modifier: Modifier = Modifier) {
    OBScaffold("Notifications", onBack, modifier) {
        InfoBanner(
            "Forwarding to the band is not possible yet. These settings are saved now and apply once the band supports it.",
            Icons.Rounded.Info, MaterialTheme.colorScheme.primary,
        )
        InfoBanner("Band: ${ui.bandStatus}", Icons.Rounded.Notifications, MaterialTheme.colorScheme.onSurfaceVariant)

        OBCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (ui.listenerEnabled) Icons.Rounded.Notifications else Icons.Rounded.NotificationsOff, null,
                    tint = if (ui.listenerEnabled) MaterialTheme.health.success else MaterialTheme.health.warning,
                )
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    Text(if (ui.listenerEnabled) "Notification access is on" else "Notification access is off", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (ui.listenerEnabled) "OpenBand sees which apps post notifications so you can choose them below. Titles and text are never stored."
                        else "Turn on OpenBand in the system list so it can see which apps post notifications.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!ui.listenerEnabled) Button(onClick = actions.onEnableListener, Modifier.padding(top = 12.dp)) { Text("Open system settings") }
            Text(
                "Seen ${ui.counts.seen} since the app started · would forward ${ui.counts.wouldForward} · filtered ${ui.counts.ignored}",
                Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SectionHeader("Apps")
        OBCard(Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 6.dp)) {
            if (ui.apps.isEmpty()) {
                Text(
                    "No apps yet. Apps appear here after they post a notification while access is on. All apps start switched off.",
                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ui.apps.forEachIndexed { i, app ->
                if (i > 0) GroupDivider()
                SettingsRow(
                    app.label, subtitle = app.packageName, icon = Icons.Rounded.Apps,
                    trailing = { Switch(checked = app.allowed, onCheckedChange = { actions.onToggleApp(app.packageName, it) }) },
                )
            }
        }

        SettingsGroup(header = "Filters") {
            SettingsRow(
                "Ignore ongoing", subtitle = "Music players, timers, navigation", icon = Icons.Rounded.Block,
                trailing = { Switch(ui.settings.ignoreOngoing, actions.onIgnoreOngoing) },
            )
            GroupDivider()
            SettingsRow(
                "Ignore silent", subtitle = "Notifications without sound or pop-up", icon = Icons.Rounded.NotificationsOff,
                trailing = { Switch(ui.settings.ignoreSilent, actions.onIgnoreSilent) },
            )
            GroupDivider()
            SettingsRow(
                "Quiet hours", subtitle = if (ui.settings.quietHours.enabled) "${NotificationFilter.formatMinute(ui.settings.quietHours.startMinute)} to ${NotificationFilter.formatMinute(ui.settings.quietHours.endMinute)}" else "Off",
                icon = Icons.Rounded.NotificationsOff,
                trailing = { Switch(ui.settings.quietHours.enabled, actions.onQuietEnabled) },
            )
        }
        if (ui.settings.quietHours.enabled) {
            OBCard(Modifier.fillMaxWidth()) {
                Stepper("From", NotificationFilter.formatMinute(ui.settings.quietHours.startMinute), { actions.onQuietStartDelta(-30) }, { actions.onQuietStartDelta(30) })
                Stepper("Until", NotificationFilter.formatMinute(ui.settings.quietHours.endMinute), { actions.onQuietEndDelta(-30) }, { actions.onQuietEndDelta(30) })
            }
        }

        SectionHeader("Muted keywords")
        OBCard(Modifier.fillMaxWidth()) {
            Text("Notifications containing any of these words are filtered out. Words are matched in memory and never stored with a notification.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (ui.settings.muteKeywords.isNotEmpty()) {
                FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ui.settings.muteKeywords.forEach { k ->
                        AssistChip(onClick = { actions.onRemoveKeyword(k) }, label = { Text(k) }, trailingIcon = { Icon(Icons.Rounded.Close, "Remove $k", Modifier.padding(0.dp)) })
                    }
                }
            }
            var draft by remember { mutableStateOf("") }
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(draft, { draft = it.take(40) }, Modifier.weight(1f), singleLine = true, label = { Text("Add a word") })
                IconButton(onClick = { actions.onAddKeyword(draft); draft = "" }) { Icon(Icons.Rounded.Add, "Add keyword") }
            }
        }

        SettingsGroup(header = "Calls") {
            SettingsRow(
                "Incoming call alerts", icon = Icons.Rounded.Phone,
                subtitle = if (ui.settings.callAlerts) "On. Phone state permission granted: ${if (ui.callPermissionGranted) "yes" else "no"}" else "Off. Turning this on asks for the Phone state permission, only to know a call is ringing.",
                trailing = { Switch(ui.settings.callAlerts, actions.onCallAlerts) },
            )
        }

        SectionHeader("Vibration")
        OBCard(Modifier.fillMaxWidth()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VibrationPattern.entries.forEach { p ->
                    FilterChip(selected = ui.settings.vibration == p, onClick = { actions.onVibration(p) }, label = { Text(p.title) }, leadingIcon = { Icon(Icons.Rounded.Vibration, null) })
                }
            }
            Text(ui.settings.vibration.description, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium)
            Text("Applies once band forwarding is supported.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        SectionHeader("Troubleshooting")
        OBCard(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Bullet("Access is off: use Open system settings above, then switch OpenBand on in Notification access.")
                Bullet("Access is on but nothing is seen: switch it off and on again, or restart the phone. Some phones stop listeners to save power.")
                Bullet("Battery optimisation: set OpenBand to Unrestricted so the system does not stop the listener in the background.")
                Bullet("The list is empty: apps appear only after they post a notification once access is on.")
            }
            OutlinedButton(onClick = actions.onOpenBatterySettings, Modifier.padding(top = 12.dp)) {
                Icon(Icons.Rounded.BatterySaver, null); Text("Open app settings", Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
private fun Stepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        IconButton(onClick = onMinus) { Icon(Icons.Rounded.Remove, "Earlier") }
        Text(value, style = MaterialTheme.typography.titleMedium)
        IconButton(onClick = onPlus) { Icon(Icons.Rounded.Add, "Later") }
    }
}

@Composable
private fun Bullet(text: String) {
    Row {
        Text("•", Modifier.padding(end = 8.dp), style = MaterialTheme.typography.bodyMedium)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
