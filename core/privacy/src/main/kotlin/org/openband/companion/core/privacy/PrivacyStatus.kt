package org.openband.companion.core.privacy

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

enum class BluetoothStatus { UNSUPPORTED, DISABLED, PERMISSION_NEEDED, READY }

enum class DatabaseStatus { ENCRYPTED, UNENCRYPTED, UNAVAILABLE }

/** Everything the privacy dashboard card shows. Fixed "None" values are facts of the architecture. */
data class PrivacyStatus(
    val internetMode: NetworkMode = NetworkMode.OFFLINE,
    /** False for the `offline` flavor: the APK has no INTERNET permission. */
    val internetCapableBuild: Boolean = false,
    val bluetooth: BluetoothStatus = BluetoothStatus.UNSUPPORTED,
    val connectedDevice: String? = null,
    /** Battery level is not read yet: always unknown for now. */
    val batteryPercent: Int? = null,
    val database: DatabaseStatus = DatabaseStatus.UNAVAILABLE,
    val lastSyncMs: Long? = null,
    val accountDependency: String = "None",
    val ads: String = "None",
    val analytics: String = "None",
    val telemetry: String = "None",
    val lastNetworkActivity: PrivacyLogEntry? = null,
)

/** Combines the live sources into a [PrivacyStatus] stream. */
class PrivacyStatusProvider(
    private val modeRepository: NetworkModeRepository,
    private val log: PrivacyLog,
    private val internetCapableBuild: Boolean,
    private val bluetooth: Flow<BluetoothStatus>,
    private val connectedDevice: Flow<String?>,
    private val database: Flow<DatabaseStatus>,
    private val lastSyncMs: Flow<Long?> = flowOf(null),
) {
    val status: Flow<PrivacyStatus> = run {
        val mode = if (internetCapableBuild) modeRepository.mode else flowOf(NetworkMode.OFFLINE)
        val net = combine(mode, log.entries.map { e -> e.lastOrNull { it.kind == PrivacyEventKind.NETWORK } }) { m, l -> m to l }
        val dev = combine(bluetooth, connectedDevice, database, lastSyncMs) { b, d, db, s -> listOf(b, d, db, s) }
        combine(net, dev) { (m, last), x ->
            PrivacyStatus(
                internetMode = m,
                internetCapableBuild = internetCapableBuild,
                bluetooth = x[0] as BluetoothStatus,
                connectedDevice = x[1] as String?,
                database = x[2] as DatabaseStatus,
                lastSyncMs = x[3] as Long?,
                lastNetworkActivity = last,
            )
        }
    }
}
