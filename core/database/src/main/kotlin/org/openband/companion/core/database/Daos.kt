package org.openband.companion.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface DeviceDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(device: Device)
    @Query("SELECT * FROM device ORDER BY addedAtMs") suspend fun all(): List<Device>
    @Query("DELETE FROM device WHERE id = :id") suspend fun delete(id: String)
}

@Dao
interface StepSampleDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(items: List<StepSample>)
    @Query("SELECT * FROM step_sample WHERE timestampMs BETWEEN :fromMs AND :toMs ORDER BY timestampMs")
    suspend fun between(fromMs: Long, toMs: Long): List<StepSample>
    @Query("SELECT * FROM step_sample ORDER BY timestampMs") suspend fun all(): List<StepSample>
}

@Dao
interface HeartRateSampleDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(items: List<HeartRateSample>)
    @Query("SELECT * FROM heart_rate_sample WHERE timestampMs BETWEEN :fromMs AND :toMs ORDER BY timestampMs")
    suspend fun between(fromMs: Long, toMs: Long): List<HeartRateSample>
    @Query("SELECT * FROM heart_rate_sample ORDER BY timestampMs") suspend fun all(): List<HeartRateSample>
}

@Dao
interface Spo2SampleDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(items: List<Spo2Sample>)
    @Query("SELECT * FROM spo2_sample WHERE timestampMs BETWEEN :fromMs AND :toMs ORDER BY timestampMs")
    suspend fun between(fromMs: Long, toMs: Long): List<Spo2Sample>
    @Query("SELECT * FROM spo2_sample ORDER BY timestampMs") suspend fun all(): List<Spo2Sample>
}

@Dao
interface StressSampleDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(items: List<StressSample>)
    @Query("SELECT * FROM stress_sample WHERE timestampMs BETWEEN :fromMs AND :toMs ORDER BY timestampMs")
    suspend fun between(fromMs: Long, toMs: Long): List<StressSample>
    @Query("SELECT * FROM stress_sample ORDER BY timestampMs") suspend fun all(): List<StressSample>
}

@Dao
interface SleepDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertSession(session: SleepSession): Long
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertSegments(items: List<SleepSegment>)
    @Query("SELECT * FROM sleep_session ORDER BY startMs") suspend fun allSessions(): List<SleepSession>
    @Query("SELECT * FROM sleep_segment ORDER BY sessionId, startMs") suspend fun allSegments(): List<SleepSegment>
    @Query("SELECT * FROM sleep_segment WHERE sessionId = :sessionId ORDER BY startMs")
    suspend fun segmentsOf(sessionId: Long): List<SleepSegment>
}

@Dao
interface WorkoutDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertAll(items: List<Workout>)
    @Query("SELECT * FROM workout ORDER BY startMs") suspend fun all(): List<Workout>
}

@Dao
interface AppSettingDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun put(setting: AppSetting)
    @Query("SELECT value FROM app_setting WHERE `key` = :key") suspend fun get(key: String): String?
    @Query("SELECT * FROM app_setting ORDER BY `key`") suspend fun all(): List<AppSetting>
}
