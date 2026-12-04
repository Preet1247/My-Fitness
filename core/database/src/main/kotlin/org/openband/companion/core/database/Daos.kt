package org.openband.companion.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface DeviceDao {
    @Query("DELETE FROM device") suspend fun deleteAll()
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun restoreAll(items: List<Device>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(device: Device)
    @Query("SELECT * FROM device ORDER BY addedAtMs") suspend fun all(): List<Device>
    @Query("DELETE FROM device WHERE id = :id") suspend fun delete(id: String)
    @Query("SELECT * FROM device ORDER BY addedAtMs") fun observeAll(): Flow<List<Device>>
    @Query("SELECT * FROM device WHERE id = :id") fun observe(id: String): Flow<Device?>
    @Query("SELECT * FROM device WHERE id = :id") suspend fun get(id: String): Device?
    @Query("SELECT * FROM device WHERE address = :address LIMIT 1") suspend fun byAddress(address: String): Device?
    @Query("UPDATE device SET nickname = :nickname WHERE id = :id") suspend fun setNickname(id: String, nickname: String?)
    @Query("UPDATE device SET autoReconnect = :on WHERE id = :id") suspend fun setAutoReconnect(id: String, on: Boolean)
    @Query("UPDATE device SET lastConnectedMs = :ms WHERE id = :id") suspend fun setLastConnected(id: String, ms: Long)
    @Query("UPDATE device SET lastSyncMs = :ms WHERE id = :id") suspend fun setLastSync(id: String, ms: Long)
    @Query("UPDATE device SET protocolVersion = :version WHERE id = :id") suspend fun setProtocolVersion(id: String, version: String?)
    @Query("UPDATE device SET firmware = :firmware WHERE id = :id") suspend fun setFirmware(id: String, firmware: String?)
    @Query("SELECT * FROM device WHERE autoReconnect = 1 ORDER BY lastConnectedMs DESC") suspend fun autoReconnectDevices(): List<Device>
}

@Dao
interface BatteryReadingDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insert(reading: BatteryReading)
    @Query("SELECT * FROM battery_reading WHERE deviceId = :deviceId ORDER BY timestampMs DESC LIMIT :limit")
    fun observeRecent(deviceId: String, limit: Int): Flow<List<BatteryReading>>
    @Query("DELETE FROM battery_reading WHERE deviceId = :deviceId") suspend fun deleteFor(deviceId: String)
    @Query("DELETE FROM battery_reading") suspend fun deleteAll()
}

@Dao
abstract class ConnectionLogDao {
    @Insert abstract suspend fun insertRaw(entry: ConnectionLogEntry)
    @Query("DELETE FROM connection_log WHERE id NOT IN (SELECT id FROM connection_log ORDER BY id DESC LIMIT :keep)")
    abstract suspend fun trimTo(keep: Int)
    @Query("SELECT * FROM connection_log WHERE deviceId = :deviceId ORDER BY id DESC LIMIT :limit")
    abstract fun observeRecent(deviceId: String, limit: Int): Flow<List<ConnectionLogEntry>>
    @Query("SELECT COUNT(*) FROM connection_log") abstract suspend fun count(): Int
    @Query("DELETE FROM connection_log WHERE deviceId = :deviceId") abstract suspend fun deleteFor(deviceId: String)
    @Query("DELETE FROM connection_log") abstract suspend fun deleteAll()

    /** Appends an entry and keeps only the newest [MAX_ROWS] rows. */
    @Transaction
    open suspend fun append(entry: ConnectionLogEntry) {
        insertRaw(entry)
        trimTo(MAX_ROWS)
    }

    companion object { const val MAX_ROWS = 500 }
}

@Dao
interface SyncCheckpointDao {
    @Query("SELECT cursorMs FROM sync_checkpoint WHERE deviceId = :deviceId AND dataType = :dataType")
    suspend fun cursor(deviceId: String, dataType: String): Long?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(checkpoint: SyncCheckpoint)
    @Query("DELETE FROM sync_checkpoint WHERE deviceId = :deviceId") suspend fun deleteFor(deviceId: String)
    @Query("DELETE FROM sync_checkpoint") suspend fun deleteAll()
    @Query("SELECT * FROM sync_checkpoint WHERE deviceId = :deviceId") fun observeFor(deviceId: String): Flow<List<SyncCheckpoint>>
}

@Dao
interface NotificationAppDao {
    @Query("SELECT * FROM notification_app ORDER BY label COLLATE NOCASE") fun observeAll(): Flow<List<NotificationApp>>
    @Query("SELECT * FROM notification_app WHERE packageName = :pkg") suspend fun get(pkg: String): NotificationApp?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(app: NotificationApp)
    @Query("UPDATE notification_app SET allowed = :allowed WHERE packageName = :pkg") suspend fun setAllowed(pkg: String, allowed: Boolean)
    @Query("UPDATE notification_app SET lastSeenMs = :ms, label = :label WHERE packageName = :pkg") suspend fun touch(pkg: String, label: String, ms: Long)
    @Query("DELETE FROM notification_app") suspend fun deleteAll()
}

@Dao
interface StepSampleDao {
    @Query("SELECT * FROM step_sample WHERE timestampMs >= :fromMs AND timestampMs < :toMs ORDER BY timestampMs")
    fun observeBetween(fromMs: Long, toMs: Long): Flow<List<StepSample>>
    /** Aggregates per fixed-width bucket; bucket = (timestampMs + offsetMs) / bucketMs (offsetMs = zone offset gives local days/hours). */
    @Query("SELECT ((timestampMs + :offsetMs) / :bucketMs) AS bucket, SUM(steps) AS total, MIN(steps) AS lo, MAX(steps) AS hi, AVG(steps) AS mean, COUNT(*) AS cnt FROM step_sample WHERE timestampMs >= :fromMs AND timestampMs < :toMs GROUP BY bucket ORDER BY bucket")
    fun observeBuckets(fromMs: Long, toMs: Long, offsetMs: Long, bucketMs: Long): Flow<List<Bucket>>
    /** Like [observeBuckets] but restricted to rows whose isDemo flag is in [demoFlags] (real = [false], demo = [true]). */
    @Query("SELECT ((timestampMs + :offsetMs) / :bucketMs) AS bucket, SUM(steps) AS total, MIN(steps) AS lo, MAX(steps) AS hi, AVG(steps) AS mean, COUNT(*) AS cnt FROM step_sample WHERE timestampMs >= :fromMs AND timestampMs < :toMs AND isDemo IN (:demoFlags) GROUP BY bucket ORDER BY bucket")
    fun observeBucketsBySource(fromMs: Long, toMs: Long, offsetMs: Long, bucketMs: Long, demoFlags: List<Boolean>): Flow<List<Bucket>>
    /** True when the table holds any row (real or demo). */
    @Query("SELECT EXISTS(SELECT 1 FROM step_sample)") fun observeHasAny(): Flow<Boolean>
    @Query("SELECT * FROM step_sample ORDER BY timestampMs DESC LIMIT 1")
    fun observeLatest(): Flow<StepSample?>
    @Query("DELETE FROM step_sample") suspend fun deleteAll()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(items: List<StepSample>)
    @Query("SELECT * FROM step_sample WHERE timestampMs BETWEEN :fromMs AND :toMs ORDER BY timestampMs")
    suspend fun between(fromMs: Long, toMs: Long): List<StepSample>
    @Query("SELECT * FROM step_sample ORDER BY timestampMs") suspend fun all(): List<StepSample>
}

@Dao
interface HeartRateSampleDao {
    @Query("SELECT * FROM heart_rate_sample WHERE timestampMs >= :fromMs AND timestampMs < :toMs ORDER BY timestampMs")
    fun observeBetween(fromMs: Long, toMs: Long): Flow<List<HeartRateSample>>
    /** Aggregates per fixed-width bucket; bucket = (timestampMs + offsetMs) / bucketMs (offsetMs = zone offset gives local days/hours). */
    @Query("SELECT ((timestampMs + :offsetMs) / :bucketMs) AS bucket, SUM(bpm) AS total, MIN(bpm) AS lo, MAX(bpm) AS hi, AVG(bpm) AS mean, COUNT(*) AS cnt FROM heart_rate_sample WHERE timestampMs >= :fromMs AND timestampMs < :toMs GROUP BY bucket ORDER BY bucket")
    fun observeBuckets(fromMs: Long, toMs: Long, offsetMs: Long, bucketMs: Long): Flow<List<Bucket>>
    /** Like [observeBuckets] but restricted to rows whose isDemo flag is in [demoFlags] (real = [false], demo = [true]). */
    @Query("SELECT ((timestampMs + :offsetMs) / :bucketMs) AS bucket, SUM(bpm) AS total, MIN(bpm) AS lo, MAX(bpm) AS hi, AVG(bpm) AS mean, COUNT(*) AS cnt FROM heart_rate_sample WHERE timestampMs >= :fromMs AND timestampMs < :toMs AND isDemo IN (:demoFlags) GROUP BY bucket ORDER BY bucket")
    fun observeBucketsBySource(fromMs: Long, toMs: Long, offsetMs: Long, bucketMs: Long, demoFlags: List<Boolean>): Flow<List<Bucket>>
    /** True when the table holds any row (real or demo). */
    @Query("SELECT EXISTS(SELECT 1 FROM heart_rate_sample)") fun observeHasAny(): Flow<Boolean>
    @Query("SELECT * FROM heart_rate_sample ORDER BY timestampMs DESC LIMIT 1")
    fun observeLatest(): Flow<HeartRateSample?>
    @Query("DELETE FROM heart_rate_sample") suspend fun deleteAll()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(items: List<HeartRateSample>)
    @Query("SELECT * FROM heart_rate_sample WHERE timestampMs BETWEEN :fromMs AND :toMs ORDER BY timestampMs")
    suspend fun between(fromMs: Long, toMs: Long): List<HeartRateSample>
    @Query("SELECT * FROM heart_rate_sample ORDER BY timestampMs") suspend fun all(): List<HeartRateSample>
}

@Dao
interface Spo2SampleDao {
    @Query("SELECT * FROM spo2_sample WHERE timestampMs >= :fromMs AND timestampMs < :toMs ORDER BY timestampMs")
    fun observeBetween(fromMs: Long, toMs: Long): Flow<List<Spo2Sample>>
    /** Aggregates per fixed-width bucket; bucket = (timestampMs + offsetMs) / bucketMs (offsetMs = zone offset gives local days/hours). */
    @Query("SELECT ((timestampMs + :offsetMs) / :bucketMs) AS bucket, SUM(percent) AS total, MIN(percent) AS lo, MAX(percent) AS hi, AVG(percent) AS mean, COUNT(*) AS cnt FROM spo2_sample WHERE timestampMs >= :fromMs AND timestampMs < :toMs GROUP BY bucket ORDER BY bucket")
    fun observeBuckets(fromMs: Long, toMs: Long, offsetMs: Long, bucketMs: Long): Flow<List<Bucket>>
    /** Like [observeBuckets] but restricted to rows whose isDemo flag is in [demoFlags] (real = [false], demo = [true]). */
    @Query("SELECT ((timestampMs + :offsetMs) / :bucketMs) AS bucket, SUM(percent) AS total, MIN(percent) AS lo, MAX(percent) AS hi, AVG(percent) AS mean, COUNT(*) AS cnt FROM spo2_sample WHERE timestampMs >= :fromMs AND timestampMs < :toMs AND isDemo IN (:demoFlags) GROUP BY bucket ORDER BY bucket")
    fun observeBucketsBySource(fromMs: Long, toMs: Long, offsetMs: Long, bucketMs: Long, demoFlags: List<Boolean>): Flow<List<Bucket>>
    /** True when the table holds any row (real or demo). */
    @Query("SELECT EXISTS(SELECT 1 FROM spo2_sample)") fun observeHasAny(): Flow<Boolean>
    @Query("SELECT * FROM spo2_sample ORDER BY timestampMs DESC LIMIT 1")
    fun observeLatest(): Flow<Spo2Sample?>
    @Query("DELETE FROM spo2_sample") suspend fun deleteAll()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(items: List<Spo2Sample>)
    @Query("SELECT * FROM spo2_sample WHERE timestampMs BETWEEN :fromMs AND :toMs ORDER BY timestampMs")
    suspend fun between(fromMs: Long, toMs: Long): List<Spo2Sample>
    @Query("SELECT * FROM spo2_sample ORDER BY timestampMs") suspend fun all(): List<Spo2Sample>
}

@Dao
interface StressSampleDao {
    @Query("SELECT * FROM stress_sample WHERE timestampMs >= :fromMs AND timestampMs < :toMs ORDER BY timestampMs")
    fun observeBetween(fromMs: Long, toMs: Long): Flow<List<StressSample>>
    /** Aggregates per fixed-width bucket; bucket = (timestampMs + offsetMs) / bucketMs (offsetMs = zone offset gives local days/hours). */
    @Query("SELECT ((timestampMs + :offsetMs) / :bucketMs) AS bucket, SUM(level) AS total, MIN(level) AS lo, MAX(level) AS hi, AVG(level) AS mean, COUNT(*) AS cnt FROM stress_sample WHERE timestampMs >= :fromMs AND timestampMs < :toMs GROUP BY bucket ORDER BY bucket")
    fun observeBuckets(fromMs: Long, toMs: Long, offsetMs: Long, bucketMs: Long): Flow<List<Bucket>>
    /** Like [observeBuckets] but restricted to rows whose isDemo flag is in [demoFlags] (real = [false], demo = [true]). */
    @Query("SELECT ((timestampMs + :offsetMs) / :bucketMs) AS bucket, SUM(level) AS total, MIN(level) AS lo, MAX(level) AS hi, AVG(level) AS mean, COUNT(*) AS cnt FROM stress_sample WHERE timestampMs >= :fromMs AND timestampMs < :toMs AND isDemo IN (:demoFlags) GROUP BY bucket ORDER BY bucket")
    fun observeBucketsBySource(fromMs: Long, toMs: Long, offsetMs: Long, bucketMs: Long, demoFlags: List<Boolean>): Flow<List<Bucket>>
    /** True when the table holds any row (real or demo). */
    @Query("SELECT EXISTS(SELECT 1 FROM stress_sample)") fun observeHasAny(): Flow<Boolean>
    @Query("SELECT * FROM stress_sample ORDER BY timestampMs DESC LIMIT 1")
    fun observeLatest(): Flow<StressSample?>
    @Query("DELETE FROM stress_sample") suspend fun deleteAll()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(items: List<StressSample>)
    @Query("SELECT * FROM stress_sample WHERE timestampMs BETWEEN :fromMs AND :toMs ORDER BY timestampMs")
    suspend fun between(fromMs: Long, toMs: Long): List<StressSample>
    @Query("SELECT * FROM stress_sample ORDER BY timestampMs") suspend fun all(): List<StressSample>
}

@Dao
interface SleepDao {
    @Query("DELETE FROM sleep_segment") suspend fun deleteAllSegments()
    @Query("DELETE FROM sleep_session") suspend fun deleteAllSessions()
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun restoreSessions(items: List<SleepSession>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertSession(session: SleepSession): Long
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertSegments(items: List<SleepSegment>)
    @Query("SELECT EXISTS(SELECT 1 FROM sleep_session)") fun observeHasAny(): Flow<Boolean>
    @Query("SELECT * FROM sleep_session ORDER BY startMs") suspend fun allSessions(): List<SleepSession>
    @Query("SELECT * FROM sleep_segment ORDER BY sessionId, startMs") suspend fun allSegments(): List<SleepSegment>
    @Query("SELECT * FROM sleep_segment WHERE sessionId = :sessionId ORDER BY startMs")
    suspend fun segmentsOf(sessionId: Long): List<SleepSegment>
    /** Sessions are assigned to the day they end on (wake-up day). */
    @Query("SELECT * FROM sleep_session WHERE endMs >= :fromMs AND endMs < :toMs ORDER BY startMs")
    fun observeSessionsEndingBetween(fromMs: Long, toMs: Long): Flow<List<SleepSession>>
    @Query("SELECT sleep_segment.* FROM sleep_segment INNER JOIN sleep_session ON sleep_session.id = sleep_segment.sessionId WHERE sleep_session.endMs >= :fromMs AND sleep_session.endMs < :toMs ORDER BY sleep_segment.startMs")
    fun observeSegmentsOfSessionsEndingBetween(fromMs: Long, toMs: Long): Flow<List<SleepSegment>>
}

@Dao
interface WorkoutDao {
    @Query("DELETE FROM workout") suspend fun deleteAll()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(items: List<Workout>)
    @Query("SELECT * FROM workout ORDER BY startMs") suspend fun all(): List<Workout>
    @Query("SELECT * FROM workout ORDER BY startMs DESC") fun observeAll(): Flow<List<Workout>>
    @Query("SELECT * FROM workout WHERE id = :id") fun observe(id: Long): Flow<Workout?>
    @Query("SELECT EXISTS(SELECT 1 FROM workout)") fun observeHasAny(): Flow<Boolean>
}

@Dao
interface AppSettingDao {
    @Query("DELETE FROM app_setting") suspend fun deleteAll()
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun restoreAll(items: List<AppSetting>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(setting: AppSetting)
    @Query("SELECT value FROM app_setting WHERE `key` = :key") suspend fun get(key: String): String?
    @Query("SELECT * FROM app_setting ORDER BY `key`") suspend fun all(): List<AppSetting>
    @Query("SELECT * FROM app_setting") fun observeAll(): Flow<List<AppSetting>>
}

/** Per-bucket aggregate returned by the `observeBuckets` queries. */
data class Bucket(val bucket: Long, val total: Long, val lo: Int, val hi: Int, val mean: Double, val cnt: Int)

/** Demo rows are identified by `isDemo = 1`; removal never touches other rows. */
@Dao
abstract class DemoDao {
    @Query(
        "SELECT (SELECT COUNT(*) FROM step_sample WHERE isDemo = 1) + (SELECT COUNT(*) FROM heart_rate_sample WHERE isDemo = 1) + " +
            "(SELECT COUNT(*) FROM spo2_sample WHERE isDemo = 1) + (SELECT COUNT(*) FROM stress_sample WHERE isDemo = 1) + " +
            "(SELECT COUNT(*) FROM sleep_session WHERE isDemo = 1) + (SELECT COUNT(*) FROM workout WHERE isDemo = 1)",
    )
    abstract fun observeDemoRowCount(): Flow<Int>

    @Query("DELETE FROM step_sample WHERE isDemo = 1") abstract suspend fun deleteDemoSteps()
    @Query("DELETE FROM heart_rate_sample WHERE isDemo = 1") abstract suspend fun deleteDemoHeartRate()
    @Query("DELETE FROM spo2_sample WHERE isDemo = 1") abstract suspend fun deleteDemoSpo2()
    @Query("DELETE FROM stress_sample WHERE isDemo = 1") abstract suspend fun deleteDemoStress()
    @Query("DELETE FROM sleep_segment WHERE sessionId IN (SELECT id FROM sleep_session WHERE isDemo = 1)") abstract suspend fun deleteDemoSegments()
    @Query("DELETE FROM sleep_session WHERE isDemo = 1") abstract suspend fun deleteDemoSessions()
    @Query("DELETE FROM workout WHERE isDemo = 1") abstract suspend fun deleteDemoWorkouts()

    @Transaction
    open suspend fun deleteAllDemo() {
        deleteDemoSteps(); deleteDemoHeartRate(); deleteDemoSpo2(); deleteDemoStress()
        deleteDemoSegments(); deleteDemoSessions(); deleteDemoWorkouts()
    }
}
