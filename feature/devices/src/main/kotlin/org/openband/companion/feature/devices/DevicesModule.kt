package org.openband.companion.feature.devices

import android.app.Application
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.openband.companion.core.bluetooth.AdapterMonitor
import org.openband.companion.core.bluetooth.AndroidAddressScanner
import org.openband.companion.core.bluetooth.AndroidBandLinkFactory
import org.openband.companion.core.bluetooth.BlePermissions
import org.openband.companion.core.bluetooth.ConnectionEnvironment
import org.openband.companion.core.bluetooth.ConnectionError
import org.openband.companion.core.bluetooth.ConnectionManager
import org.openband.companion.core.bluetooth.ConnectionState
import org.openband.companion.core.bluetooth.ForegroundTracker
import org.openband.companion.core.bluetooth.sync.DisabledSyncSource
import org.openband.companion.core.bluetooth.sync.RecordSink
import org.openband.companion.core.bluetooth.sync.SyncQueue
import org.openband.companion.core.bluetooth.sync.SyncRecord
import org.openband.companion.core.database.Device
import org.openband.companion.core.database.SecureDatabase

/**
 * Process-wide wiring of the connection manager, device repository and (disabled) sync queue.
 * `DevicesModule.get(context)` is cheap; the encrypted database is opened lazily on first use.
 *
 * Reconnect after a phone restart: there is deliberately NO BOOT_COMPLETED receiver. Devices with the
 * persisted `autoReconnect` flag are reconnected by [resumeAutoReconnect], which the app calls when it
 * (or a future foreground service) starts. [DevicesFlow] calls it too.
 */
class DevicesModule private constructor(private val app: Application) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val adapter = AdapterMonitor(app)
    private val foreground = ForegroundTracker(app)

    val repository: DeviceRepository by lazy { DeviceRepository(SecureDatabase.get(app)) }

    /** User-entered band keys (Keystore-encrypted, never in the database or backups). See docs/XIAOMI_ACCOUNT_AUTH.md. */
    val keys: BandKeys by lazy { BandKeys(KeystoreBandKeyVault(app)) }
    private val keyVersion = MutableStateFlow(0)

    /** Key status and fingerprint for one device, refreshed whenever a key is saved or removed. */
    fun keyInfo(deviceId: String): Flow<Pair<KeyStatus, String?>> = keyVersion
        .map { keys.status(deviceId).let { st -> st to (if (st == KeyStatus.STORED) keys.fingerprint(deviceId) else null) } }
        .flowOn(Dispatchers.IO)

    /** Validates and stores the key; returns null on success or a message to show. */
    suspend fun saveKey(deviceId: String, text: String): String? =
        withContext(Dispatchers.IO) { keys.save(deviceId, text) }.also { keyVersion.update { it + 1 } }

    suspend fun removeKey(deviceId: String) { withContext(Dispatchers.IO) { keys.remove(deviceId) }; keyVersion.update { it + 1 } }

    val manager = ConnectionManager(
        scope = scope,
        links = AndroidBandLinkFactory(app),
        addressScanner = AndroidAddressScanner(app),
        env = ConnectionEnvironment(adapter.on, foreground.foreground, permissionsGranted = { BlePermissions.hasAll(app) }),
    )

    /** Placeholder sink: band sync is disabled, nothing writes through it yet. */
    private val sink = object : RecordSink { override suspend fun writeIdempotent(records: List<SyncRecord>): Int = 0 }
    val sync: SyncQueue by lazy { SyncQueue(DisabledSyncSource, sink, repository.checkpoints) }

    private val _target = MutableStateFlow<Device?>(null)
    /** The device the manager is currently aimed at (null when none). */
    val target: StateFlow<Device?> = _target.asStateFlow()

    private val _lastError = MutableStateFlow<ConnectionError?>(null)
    val lastError: StateFlow<ConnectionError?> = _lastError.asStateFlow()

    /** Address -> last time the band was seen by a scan or connection (in memory only). */
    private val _discovered = MutableStateFlow<Map<String, Long>>(emptyMap())
    val discovered: StateFlow<Map<String, Long>> = _discovered.asStateFlow()

    init {
        scope.launch {
            manager.events.collect { e ->
                val d = _target.value ?: return@collect
                runCatching { repository.log(d.id, e) }
            }
        }
        scope.launch {
            manager.state.collect { s ->
                val d = _target.value ?: return@collect
                when (s) {
                    is ConnectionState.Connected -> {
                        _discovered.update { it + (d.address to System.currentTimeMillis()) }
                        runCatching { repository.recordConnected(d.id, s.protocolVersion) }
                        if (!s.standard.isEmpty) runCatching { repository.recordStandardInfo(d.id, s.standard) }
                    }
                    is ConnectionState.Error -> _lastError.value = s.error
                    else -> {}
                }
            }
        }
    }

    /** Name of the band while the link is up (for the privacy dashboard's "connected device"), else null. */
    val connectedName: StateFlow<String?> = combine(manager.state, _target) { s, t ->
        if (s is ConnectionState.Connected) (t?.nickname?.takeIf { it.isNotBlank() } ?: t?.name) else null
    }.stateIn(scope, SharingStarted.Eagerly, null)

    fun noteSeen(address: String) { _discovered.update { it + (address to System.currentTimeMillis()) } }

    fun connect(device: Device) {
        _target.value = device
        _lastError.value = null
        manager.connect(device.address, device.autoReconnect)
    }

    fun disconnect() { manager.disconnect() }

    /** Disconnects if needed and removes the profile, its stored key and all its records. */
    fun forget(device: Device) {
        if (_target.value?.id == device.id) { manager.disconnect(); _target.value = null }
        scope.launch {
            runCatching { removeKey(device.id) }
            repository.forget(device.id)
        }
    }

    fun setAutoReconnect(device: Device, on: Boolean) {
        scope.launch {
            repository.setAutoReconnect(device.id, on)
            val t = _target.value
            if (t?.id == device.id) _target.value = t.copy(autoReconnect = on)
        }
    }

    /** Call when the app starts: reconnects the most recently used device that has auto-reconnect on. */
    fun resumeAutoReconnect() {
        if (manager.state.value != ConnectionState.Idle) return
        scope.launch {
            val d = runCatching { repository.autoReconnectDevices().firstOrNull() }.getOrNull() ?: return@launch
            connect(d)
        }
    }

    companion object {
        @Volatile private var instance: DevicesModule? = null
        fun get(context: Context): DevicesModule = instance ?: synchronized(this) {
            instance ?: DevicesModule(context.applicationContext as Application).also { instance = it }
        }
    }
}
