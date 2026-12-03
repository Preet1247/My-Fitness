package org.openband.companion.feature.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.text.NumberFormat
import java.util.Date
import java.util.Locale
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

enum class RecordKind { STEPS, HEART_RATE, SPO2, STRESS, SLEEP, WORKOUTS, DEVICES }

data class RecordCount(val kind: RecordKind, val count: Long)

enum class PermissionKind { NEARBY_DEVICES, LOCATION_LEGACY, NOTIFICATIONS }

data class PermissionUi(val kind: PermissionKind, val granted: Boolean)

enum class AutoBackupState { NEVER, OK, FAILED, FOLDER_UNAVAILABLE, KEY_MISSING }

/** Backup facts read from the backup feature's own settings. Null timestamps mean "never". */
data class BackupStatusUi(
    val lastManualMs: Long? = null,
    val lastAutoMs: Long? = null,
    val autoEnabled: Boolean = false,
    val autoState: AutoBackupState = AutoBackupState.NEVER,
)

/**
 * Everything the privacy centre shows, gathered by the app. Null / empty means "could not be read": the screen then
 * says so instead of showing zeros.
 */
data class PrivacyCentreUi(
    val status: PrivacyStatus = PrivacyStatus(),
    val databaseSizeBytes: Long? = null,
    /** Null when the counts could not be read. */
    val recordCounts: List<RecordCount>? = null,
    val demoRecordCount: Long = 0,
    val permissions: List<PermissionUi> = emptyList(),
    /** Absolute path of the app's private database folder, shown as the storage location. */
    val storagePath: String? = null,
    val backup: BackupStatusUi = BackupStatusUi(),
    /** Recent network log entries (online flavor only; empty otherwise). */
    val networkLog: List<PrivacyLogEntry> = emptyList(),
)

/** Short text for the privacy pill on the Health tab. */
@Composable
fun privacyPillText(status: PrivacyStatus): String =
    if (!status.internetCapableBuild || status.internetMode == NetworkMode.OFFLINE) stringResource(R.string.privacy_pill_offline) else internetText(status)

@Composable
private fun Heading(text: String, modifier: Modifier = Modifier, color: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified) {
    Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, color = color)
}

/** Privacy centre: what this app can and cannot do with your data, live from the privacy state. */
@Composable
fun PrivacyCentreScreen(
    ui: PrivacyCentreUi,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenAppSettings: () -> Unit = {},
) {
    val status = ui.status
    val ok = MaterialTheme.health.success
    val none = stringResource(R.string.privacy_none)
    OBScaffold(stringResource(R.string.privacy_title), onBack, modifier) {
        OBCard(Modifier.fillMaxWidth(), containerColor = MaterialTheme.colorScheme.primaryContainer) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(Icons.Rounded.Shield, MaterialTheme.colorScheme.primary, size = 52.dp)
                Column(Modifier.padding(start = 16.dp)) {
                    Heading(stringResource(R.string.privacy_hero_title), color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text(
                        stringResource(if (!status.internetCapableBuild) R.string.privacy_hero_offline_build else R.string.privacy_hero_online_build),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                    )
                }
            }
        }

        // Network
        SettingsGroup(header = stringResource(R.string.privacy_section_network)) {
            SettingsRow(
                stringResource(R.string.privacy_internet), subtitle = internetText(status), icon = Icons.Rounded.CloudOff, iconColor = ok, trailing = null,
            )
            Text(
                stringResource(if (!status.internetCapableBuild) R.string.privacy_internet_offline_fixed_why else R.string.privacy_internet_online_why),
                Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            GroupDivider()
            SettingsRow(
                stringResource(R.string.privacy_external),
                subtitle = when {
                    !status.internetCapableBuild -> stringResource(R.string.privacy_external_none_possible)
                    ui.networkLog.isEmpty() -> stringResource(R.string.privacy_external_none_yet)
                    else -> null
                },
                icon = Icons.Rounded.Public, iconColor = ok, trailing = null,
            )
            ui.networkLog.takeLast(5).reversed().forEach { e ->
                Text(
                    activityText(e), Modifier.padding(start = 66.dp, end = 16.dp, bottom = 6.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            GroupDivider()
            SettingsRow(
                stringResource(R.string.privacy_last_request), subtitle = status.lastNetworkActivity?.let { activityText(it) } ?: none,
                icon = Icons.Rounded.Wifi, iconColor = ok, trailing = null,
            )
        }

        // Band
        SettingsGroup(header = stringResource(R.string.privacy_section_band)) {
            SettingsRow(stringResource(R.string.privacy_bluetooth), subtitle = bluetoothText(status.bluetooth), icon = Icons.Rounded.Bluetooth, trailing = null)
            GroupDivider()
            SettingsRow(stringResource(R.string.privacy_connected_device), subtitle = status.connectedDevice ?: none, icon = Icons.Rounded.Watch, trailing = null)
            GroupDivider()
            SettingsRow(
                stringResource(R.string.privacy_battery),
                subtitle = status.batteryPercent?.let { stringResource(R.string.privacy_battery_value, it) } ?: stringResource(R.string.privacy_unknown),
                icon = Icons.Rounded.Watch, trailing = null,
            )
            GroupDivider()
            SettingsRow(
                stringResource(R.string.privacy_last_sync), subtitle = status.lastSyncMs?.let(::formatTime) ?: stringResource(R.string.privacy_never),
                icon = Icons.Rounded.Sync, trailing = null,
            )
        }

        // Local data
        SettingsGroup(header = stringResource(R.string.privacy_section_database)) {
            SettingsRow(
                stringResource(R.string.privacy_db_status), subtitle = databaseText(status.database), icon = Icons.Rounded.Lock,
                iconColor = if (status.database == DatabaseStatus.ENCRYPTED) ok else MaterialTheme.colorScheme.error, trailing = null,
            )
            GroupDivider()
            SettingsRow(
                stringResource(R.string.privacy_db_size),
                subtitle = ui.databaseSizeBytes?.let(::formatBytes) ?: stringResource(R.string.privacy_db_size_unavailable),
                icon = Icons.Rounded.Storage, trailing = null,
            )
            GroupDivider()
            val counts = ui.recordCounts
            SettingsRow(
                stringResource(R.string.privacy_records),
                subtitle = if (counts == null) stringResource(R.string.privacy_records_unavailable) else null,
                icon = Icons.Rounded.Storage, trailing = null,
            )
            counts?.forEach { c ->
                Row(Modifier.fillMaxWidth().padding(start = 66.dp, end = 16.dp, bottom = 4.dp)) {
                    Text(stringResource(recordLabel(c.kind)), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(NumberFormat.getIntegerInstance().format(c.count), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (counts != null && ui.demoRecordCount > 0) {
                Text(
                    stringResource(R.string.privacy_records_demo, NumberFormat.getIntegerInstance().format(ui.demoRecordCount)),
                    Modifier.padding(start = 66.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary,
                )
            }
            GroupDivider()
            SettingsRow(stringResource(R.string.privacy_storage), subtitle = stringResource(R.string.privacy_storage_body), icon = Icons.Rounded.Folder, trailing = null)
            ui.storagePath?.let {
                Text(it, Modifier.padding(start = 66.dp, end = 16.dp, bottom = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // Permissions
        SettingsGroup(header = stringResource(R.string.privacy_section_permissions)) {
            if (ui.permissions.isEmpty()) {
                Text(stringResource(R.string.privacy_perm_none), Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
            }
            ui.permissions.forEachIndexed { i, p ->
                if (i > 0) GroupDivider()
                PermissionRow(p, onOpenAppSettings)
            }
        }

        // Backup
        SettingsGroup(header = stringResource(R.string.privacy_section_backup)) {
            val b = ui.backup
            val never = stringResource(R.string.privacy_backup_never)
            SettingsRow(stringResource(R.string.privacy_backup_manual), subtitle = b.lastManualMs?.let(::formatTime) ?: never, icon = Icons.Rounded.Backup, trailing = null)
            GroupDivider()
            SettingsRow(
                stringResource(R.string.privacy_backup_auto_state),
                subtitle = stringResource(if (b.autoEnabled) R.string.privacy_backup_auto_on else R.string.privacy_backup_auto_off),
                icon = Icons.Rounded.Backup, trailing = null,
            )
            GroupDivider()
            val autoStatus = when (b.autoState) {
                AutoBackupState.FAILED -> stringResource(R.string.privacy_backup_status_failed)
                AutoBackupState.FOLDER_UNAVAILABLE -> stringResource(R.string.privacy_backup_status_folder)
                AutoBackupState.KEY_MISSING -> stringResource(R.string.privacy_backup_status_key)
                else -> null
            }
            SettingsRow(
                stringResource(R.string.privacy_backup_auto),
                subtitle = listOfNotNull(b.lastAutoMs?.let(::formatTime) ?: never, autoStatus).joinToString(" · "),
                icon = Icons.Rounded.Backup, trailing = null,
            )
        }

        // Configuration
        SettingsGroup(header = stringResource(R.string.privacy_section_config)) {
            val rows = listOf(
                R.string.privacy_account to R.string.privacy_account_value,
                R.string.privacy_ads to R.string.privacy_ads_value,
                R.string.privacy_analytics to R.string.privacy_analytics_value,
                R.string.privacy_telemetry to R.string.privacy_telemetry_value,
                R.string.privacy_cloud_backup to R.string.privacy_cloud_backup_value,
            )
            rows.forEachIndexed { i, (t, v) ->
                if (i > 0) GroupDivider()
                SettingsRow(stringResource(t), subtitle = stringResource(v), icon = Icons.Rounded.Block, iconColor = ok, trailing = null)
            }
        }
    }
}

@Composable
private fun PermissionRow(p: PermissionUi, onOpenAppSettings: () -> Unit) {
    val (nameRes, whyRes) = when (p.kind) {
        PermissionKind.NEARBY_DEVICES -> R.string.privacy_perm_nearby to R.string.privacy_perm_nearby_why
        PermissionKind.LOCATION_LEGACY -> R.string.privacy_perm_location to R.string.privacy_perm_location_why
        PermissionKind.NOTIFICATIONS -> R.string.privacy_perm_notifications to R.string.privacy_perm_notifications_why
    }
    val name = stringResource(nameRes)
    val color = if (p.granted) MaterialTheme.health.success else MaterialTheme.colorScheme.error
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(permissionIcon(p.kind), color, Modifier.padding(end = 14.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.bodyLarge)
                Text(stringResource(whyRes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(Modifier.padding(start = 50.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(if (p.granted) R.string.privacy_granted else R.string.privacy_denied), style = MaterialTheme.typography.labelLarge, color = color)
            val cd = stringResource(R.string.privacy_open_settings_for, name)
            OutlinedButton(
                onClick = onOpenAppSettings,
                modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = cd },
            ) { Text(stringResource(R.string.privacy_open_settings)) }
        }
    }
}

private fun permissionIcon(k: PermissionKind): ImageVector = when (k) {
    PermissionKind.NEARBY_DEVICES -> Icons.Rounded.Bluetooth
    PermissionKind.LOCATION_LEGACY -> Icons.Rounded.Public
    PermissionKind.NOTIFICATIONS -> Icons.Rounded.Notifications
}

private fun recordLabel(k: RecordKind): Int = when (k) {
    RecordKind.STEPS -> R.string.privacy_rec_steps
    RecordKind.HEART_RATE -> R.string.privacy_rec_hr
    RecordKind.SPO2 -> R.string.privacy_rec_spo2
    RecordKind.STRESS -> R.string.privacy_rec_stress
    RecordKind.SLEEP -> R.string.privacy_rec_sleep
    RecordKind.WORKOUTS -> R.string.privacy_rec_workouts
    RecordKind.DEVICES -> R.string.privacy_rec_devices
}

@Composable
internal fun internetText(s: PrivacyStatus): String = stringResource(
    when {
        !s.internetCapableBuild -> R.string.privacy_internet_offline_fixed
        s.internetMode == NetworkMode.OFFLINE -> R.string.privacy_internet_offline
        s.internetMode == NetworkMode.ONLINE -> R.string.privacy_internet_online
        else -> R.string.privacy_internet_local
    },
)

@Composable
internal fun bluetoothText(b: BluetoothStatus): String = stringResource(
    when (b) {
        BluetoothStatus.UNSUPPORTED -> R.string.privacy_bt_unsupported
        BluetoothStatus.DISABLED -> R.string.privacy_bt_off
        BluetoothStatus.PERMISSION_NEEDED -> R.string.privacy_bt_permission
        BluetoothStatus.READY -> R.string.privacy_bt_ready
    },
)

@Composable
internal fun databaseText(d: DatabaseStatus): String = stringResource(
    when (d) {
        DatabaseStatus.ENCRYPTED -> R.string.privacy_db_encrypted
        DatabaseStatus.UNENCRYPTED -> R.string.privacy_db_unencrypted
        DatabaseStatus.UNAVAILABLE -> R.string.privacy_db_unavailable
    },
)

@Composable
private fun activityText(e: PrivacyLogEntry): String = stringResource(
    R.string.privacy_external_entry, e.feature, e.target,
    stringResource(if (e.allowed) R.string.privacy_allowed else R.string.privacy_refused), formatTime(e.timestampMs),
)

internal fun formatBytes(bytes: Long, locale: Locale = Locale.getDefault()): String = when {
    bytes < 1024 -> String.format(locale, "%d B", bytes)
    bytes < 1024 * 1024 -> String.format(locale, "%.1f KB", bytes / 1024.0)
    else -> String.format(locale, "%.1f MB", bytes / (1024.0 * 1024.0))
}

private fun formatTime(ms: Long): String = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ms))
