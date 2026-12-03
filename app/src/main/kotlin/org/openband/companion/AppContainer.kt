package org.openband.companion

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.openband.companion.feature.devices.DevicesModule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import org.openband.companion.core.bluetooth.BandScanner
import org.openband.companion.core.bluetooth.BluetoothAvailability
import org.openband.companion.core.bluetooth.GattConnection
import org.openband.companion.core.database.AppDatabase
import org.openband.companion.core.database.DataVault
import org.openband.companion.core.database.DemoDataStore
import org.openband.companion.core.database.ProfileRepository
import org.openband.companion.core.database.SecureDatabase
import org.openband.companion.core.bluetooth.BlePermissions
import org.openband.companion.core.privacy.BluetoothStatus
import org.openband.companion.core.privacy.PrivacyEventKind
import org.openband.companion.core.privacy.prefs.UserPreferencesRepository
import org.openband.companion.feature.backup.AutoStatus
import org.openband.companion.feature.backup.BackupSettings
import org.openband.companion.feature.dashboard.AutoBackupState
import org.openband.companion.feature.dashboard.BackupStatusUi
import org.openband.companion.feature.dashboard.PermissionKind
import org.openband.companion.feature.dashboard.PermissionUi
import org.openband.companion.feature.dashboard.PrivacyCentreUi
import org.openband.companion.feature.dashboard.RecordCount
import org.openband.companion.feature.dashboard.RecordKind
import org.openband.companion.feature.health.dashboard.ConnectionState
import org.openband.companion.feature.health.dashboard.DeviceOverviewUi
import org.openband.companion.feature.health.dashboard.PrefsDashboardLayoutStore
import org.openband.companion.feature.health.ui.RefreshResult
import org.openband.companion.core.privacy.DatabaseStatus
import org.openband.companion.core.privacy.NetworkModeRepository
import org.openband.companion.core.privacy.PrivacyLog
import org.openband.companion.core.privacy.PrivacyStatus
import org.openband.companion.core.privacy.PrivacyStatusProvider
import org.openband.companion.feature.health.HealthRepository
import org.openband.companion.feature.health.RoomHealthRepository

class AppContainer(private val context: Context) {
    val privacyLog = PrivacyLog()
    val networkModeRepository = NetworkModeRepository(context)
    val flavor = FlavorExtras(networkModeRepository, privacyLog)

    /** Theme, graph preferences and dashboard layout (DataStore). `userPreferences` is also the `GraphPreferencesSource`. */
    val userPreferences = UserPreferencesRepository(context)
    val dashboardLayoutStore = PrefsDashboardLayoutStore(userPreferences)

    val scanner = BandScanner(context)
    val gattConnection = GattConnection(context)
    val bluetoothAvailability = BluetoothAvailability(context)

    /** Name of the band while a connection is open, else null. Fed by [DevicesModule.connectedName] (see [startDevices]). */
    val connectedDevice = MutableStateFlow<String?>(null)

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Device management + connection manager (Worker C). Created on first use. */
    val devices: DevicesModule by lazy { DevicesModule.get(context) }

    /**
     * Called once from [OpenBandApp.onCreate]: mirrors the connection manager's connected-device name into
     * [connectedDevice] and resumes auto-reconnect for the last device that has it enabled (no BOOT_COMPLETED receiver).
     * Sync requests are collected here; band sync commands are disabled until the protocol is verified (CLAUDE.md).
     */
    fun startDevices() {
        appScope.launch { devices.connectedName.collect { connectedDevice.value = it } }
        appScope.launch { syncRequests.collect { /* no verified sync source yet: DisabledSyncSource */ } }
        devices.resumeAutoReconnect()
    }

    /** Opened lazily (Keystore + SQLCipher), only when data is exported or wiped. */
    val database: AppDatabase by lazy { SecureDatabase.get(context) }
    val vault: DataVault by lazy { DataVault(database) }
    val healthRepository: HealthRepository by lazy { RoomHealthRepository(database) }
    val profileRepository: ProfileRepository by lazy { ProfileRepository(database.settingDao()) }
    val demoStore: DemoDataStore by lazy { DemoDataStore(database) }

    private val bluetoothRefresh = MutableStateFlow(0)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val bluetoothStatus: Flow<BluetoothStatus> =
        bluetoothRefresh.flatMapLatest { bluetoothAvailability.observe() }

    /** Re-reads Bluetooth state and permissions, e.g. after a permission dialog or coming back from system settings. */
    fun refreshBluetooth() { bluetoothRefresh.value++ }

    private val syncChannel = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /** Emits once per accepted sync request. The band service (not wired yet) collects this to start a sync. */
    val syncRequests: SharedFlow<Unit> = syncChannel

    /** Pull-to-refresh / "Sync now": a request is only accepted while a band is connected. */
    fun requestSync(): RefreshResult {
        if (connectedDevice.value == null) return RefreshResult.NO_BAND
        syncChannel.tryEmit(Unit)
        privacyLog.record(PrivacyEventKind.SYSTEM, "sync", "band", allowed = true, detail = "sync requested")
        return RefreshResult.SYNC_REQUESTED
    }

    private val databaseStatus: Flow<DatabaseStatus> = flow {
        emit(
            try {
                SecureDatabase.get(context)
                DatabaseStatus.ENCRYPTED
            } catch (e: Exception) {
                DatabaseStatus.UNAVAILABLE
            },
        )
    }.flowOn(Dispatchers.IO)

    val privacyStatus: Flow<PrivacyStatus> = PrivacyStatusProvider(
        modeRepository = networkModeRepository,
        log = privacyLog,
        internetCapableBuild = flavor.internetCapable,
        bluetooth = bluetoothStatus,
        connectedDevice = connectedDevice,
        database = databaseStatus,
    ).status

    /** Device card on the Health tab. Fields the app has not read from the band stay null ("Unknown"). */
    val deviceOverview: Flow<DeviceOverviewUi> = combine(connectedDevice, privacyStatus) { connected, status -> connected to status }
        .map { (connected, status) ->
            val paired = runCatching { database.deviceDao().all().firstOrNull() }.getOrNull()
            DeviceOverviewUi(
                name = connected ?: paired?.name,
                model = paired?.model,
                connection = if (connected != null) ConnectionState.CONNECTED else ConnectionState.NOT_CONNECTED,
                batteryPercent = status.batteryPercent,
                lastSyncMs = status.lastSyncMs ?: paired?.lastSyncMs,
                firmwareVersion = null,
                paired = paired != null || connected != null,
            )
        }.flowOn(Dispatchers.IO)

    private val backupSettings by lazy { BackupSettings(context) }

    /** Live model of the privacy centre. Re-read whenever the app resumes (permissions may have changed). */
    val privacyCentre: Flow<PrivacyCentreUi> = combine(privacyStatus, privacyLog.entries, bluetoothRefresh) { status, log, _ -> status to log }
        .map { (status, log) ->
            val (counts, demo) = readRecordCounts()
            PrivacyCentreUi(
                status = status,
                databaseSizeBytes = databaseSize(),
                recordCounts = counts,
                demoRecordCount = demo,
                permissions = permissionStatus(),
                storagePath = context.getDatabasePath("openband.db").parent,
                backup = backupStatus(),
                networkLog = if (flavor.internetCapable) log.filter { it.kind == PrivacyEventKind.NETWORK } else emptyList(),
            )
        }.flowOn(Dispatchers.IO)

    private fun databaseSize(): Long? {
        val main = context.getDatabasePath("openband.db")
        if (!main.exists()) return null
        return listOf("", "-wal", "-shm", "-journal").sumOf { suffix -> context.getDatabasePath("openband.db$suffix").takeIf { it.exists() }?.length() ?: 0L }
    }

    private fun readRecordCounts(): Pair<List<RecordCount>?, Long> = try {
        val db = database.openHelper.readableDatabase
        fun count(sql: String): Long = db.query(sql).use { c -> if (c.moveToFirst()) c.getLong(0) else 0L }
        val tables = listOf(
            RecordKind.STEPS to "step_sample", RecordKind.HEART_RATE to "heart_rate_sample", RecordKind.SPO2 to "spo2_sample",
            RecordKind.STRESS to "stress_sample", RecordKind.SLEEP to "sleep_session", RecordKind.WORKOUTS to "workout",
        )
        val counts = tables.map { (k, t) -> RecordCount(k, count("SELECT COUNT(*) FROM $t")) } + RecordCount(RecordKind.DEVICES, count("SELECT COUNT(*) FROM device"))
        val demo = tables.sumOf { (_, t) -> count("SELECT COUNT(*) FROM $t WHERE isDemo = 1") }
        counts to demo
    } catch (e: Exception) {
        null to 0L
    }

    private fun granted(permission: String) = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private fun permissionStatus(): List<PermissionUi> {
        val out = mutableListOf<PermissionUi>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            out += PermissionUi(PermissionKind.NEARBY_DEVICES, BlePermissions.hasAll(context))
        } else {
            out += PermissionUi(PermissionKind.LOCATION_LEGACY, granted(Manifest.permission.ACCESS_FINE_LOCATION))
        }
        // Only listed once the manifest actually requests it.
        val requested = runCatching {
            context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions?.toList().orEmpty()
        }.getOrDefault(emptyList())
        if (Build.VERSION.SDK_INT >= 33 && Manifest.permission.POST_NOTIFICATIONS in requested) {
            out += PermissionUi(PermissionKind.NOTIFICATIONS, granted(Manifest.permission.POST_NOTIFICATIONS))
        }
        return out
    }

    private fun backupStatus(): BackupStatusUi {
        val auto = backupSettings.load()
        return BackupStatusUi(
            lastManualMs = backupSettings.lastManualBackupMs(),
            lastAutoMs = auto.lastSuccessMs.takeIf { it > 0 },
            autoEnabled = auto.enabled,
            autoState = when (auto.lastStatus) {
                AutoStatus.NEVER -> AutoBackupState.NEVER
                AutoStatus.OK -> AutoBackupState.OK
                AutoStatus.FOLDER_UNAVAILABLE -> AutoBackupState.FOLDER_UNAVAILABLE
                AutoStatus.KEY_MISSING -> AutoBackupState.KEY_MISSING
                AutoStatus.FAILED -> AutoBackupState.FAILED
            },
        )
    }
}
