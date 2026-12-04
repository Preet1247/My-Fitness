package org.openband.companion.feature.devices

import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.openband.companion.core.bluetooth.ConnectionEvent
import org.openband.companion.core.bluetooth.sync.CheckpointStore
import org.openband.companion.core.database.AppDatabase
import org.openband.companion.core.database.BatteryReading
import org.openband.companion.core.database.ConnectionLogEntry
import org.openband.companion.core.database.Device
import org.openband.companion.core.database.SyncCheckpoint

/** Saved device profiles plus their battery history, connection log and sync checkpoints (all in the encrypted database). */
class DeviceRepository(private val db: AppDatabase, private val clockMs: () -> Long = System::currentTimeMillis) {
    private val devices get() = db.deviceDao()

    val allDevices: Flow<List<Device>> get() = devices.observeAll()
    fun observe(id: String): Flow<Device?> = devices.observe(id)
    suspend fun get(id: String): Device? = withContext(Dispatchers.IO) { devices.get(id) }

    /** Saves a profile for a scanned band, or returns the existing one with the same address. */
    suspend fun add(name: String?, address: String, model: String? = null): Device = withContext(Dispatchers.IO) {
        devices.byAddress(address) ?: Device(
            id = UUID.randomUUID().toString(),
            name = name?.takeIf { it.isNotBlank() } ?: "Band",
            address = address,
            model = model,
            addedAtMs = clockMs(),
        ).also { devices.upsert(it) }
    }

    suspend fun setNickname(id: String, nickname: String?) = withContext(Dispatchers.IO) { devices.setNickname(id, nickname?.trim()?.take(40)?.takeIf { it.isNotEmpty() }) }
    suspend fun setAutoReconnect(id: String, on: Boolean) = withContext(Dispatchers.IO) { devices.setAutoReconnect(id, on) }
    suspend fun autoReconnectDevices(): List<Device> = withContext(Dispatchers.IO) { devices.autoReconnectDevices() }

    suspend fun recordConnected(id: String, protocolVersion: String?) = withContext(Dispatchers.IO) {
        devices.setLastConnected(id, clockMs())
        if (protocolVersion != null) devices.setProtocolVersion(id, protocolVersion)
    }

    /** Stores what the band reported through the standard Bluetooth services (battery history, firmware). */
    suspend fun recordStandardInfo(id: String, info: org.openband.companion.core.bluetooth.StandardInfo) = withContext(Dispatchers.IO) {
        info.firmware?.let { devices.setFirmware(id, it) }
        info.batteryPercent?.let { if (it in 0..100) db.batteryDao().insert(BatteryReading(deviceId = id, timestampMs = clockMs(), percent = it, charging = null)) }
    }

    suspend fun recordSyncCompleted(id: String, atMs: Long) = withContext(Dispatchers.IO) { devices.setLastSync(id, atMs) }

    /** Removes the profile and everything recorded for it. Does not touch the band or the Mi Fitness app. */
    suspend fun forget(id: String) = withContext(Dispatchers.IO) {
        db.connectionLogDao().deleteFor(id)
        db.batteryDao().deleteFor(id)
        db.syncCheckpointDao().deleteFor(id)
        devices.delete(id)
    }

    suspend fun log(deviceId: String, event: ConnectionEvent) = withContext(Dispatchers.IO) {
        db.connectionLogDao().append(ConnectionLogEntry(deviceId = deviceId, timestampMs = event.timeMs, kind = event.kind, detail = event.detail))
    }

    fun recentLog(deviceId: String, limit: Int = 30): Flow<List<LogRow>> =
        db.connectionLogDao().observeRecent(deviceId, limit).map { rows -> rows.map { LogRow(it.timestampMs, describeLogEntry(it.kind, it.detail)) } }

    /** Latest real battery reading; null until a verified read path writes one. */
    fun latestBattery(deviceId: String): Flow<Int?> = db.batteryDao().observeRecent(deviceId, 1).map { it.firstOrNull()?.percent }

    suspend fun addBatteryReading(deviceId: String, percent: Int, charging: Boolean?) = withContext(Dispatchers.IO) {
        if (percent in 0..100) db.batteryDao().insert(BatteryReading(deviceId = deviceId, timestampMs = clockMs(), percent = percent, charging = charging))
    }

    val checkpoints: CheckpointStore = object : CheckpointStore {
        override suspend fun load(deviceId: String, dataType: String): Long? = withContext(Dispatchers.IO) { db.syncCheckpointDao().cursor(deviceId, dataType) }
        override suspend fun save(deviceId: String, dataType: String, cursorMs: Long, updatedAtMs: Long) = withContext(Dispatchers.IO) {
            db.syncCheckpointDao().put(SyncCheckpoint(deviceId, dataType, cursorMs, updatedAtMs))
        }
        override suspend fun clear(deviceId: String) = withContext(Dispatchers.IO) { db.syncCheckpointDao().deleteFor(deviceId) }
    }
}
