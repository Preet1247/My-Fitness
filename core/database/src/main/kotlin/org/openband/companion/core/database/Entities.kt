package org.openband.companion.core.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

// Timestamps are epoch milliseconds (UTC). No table stores account identifiers.

@Serializable
@Entity(tableName = "device")
data class Device(
    @PrimaryKey val id: String,
    val name: String,
    /** Bluetooth address; sensitive, stays in the encrypted database only. */
    val address: String,
    val model: String? = null,
    val addedAtMs: Long,
    val lastSyncMs: Long? = null,
)

@Serializable
@Entity(tableName = "step_sample", indices = [Index("deviceId", "timestampMs", unique = true)])
data class StepSample(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val deviceId: String,
    val timestampMs: Long,
    val steps: Int,
)

@Serializable
@Entity(tableName = "heart_rate_sample", indices = [Index("deviceId", "timestampMs", unique = true)])
data class HeartRateSample(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val deviceId: String,
    val timestampMs: Long,
    val bpm: Int,
)

@Serializable
@Entity(tableName = "spo2_sample", indices = [Index("deviceId", "timestampMs", unique = true)])
data class Spo2Sample(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val deviceId: String,
    val timestampMs: Long,
    val percent: Int,
)

@Serializable
@Entity(tableName = "stress_sample", indices = [Index("deviceId", "timestampMs", unique = true)])
data class StressSample(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val deviceId: String,
    val timestampMs: Long,
    val level: Int,
)

@Serializable
@Entity(tableName = "sleep_session", indices = [Index("deviceId", "startMs", unique = true)])
data class SleepSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val deviceId: String,
    val startMs: Long,
    val endMs: Long,
)

@Serializable
@Entity(
    tableName = "sleep_segment",
    foreignKeys = [ForeignKey(SleepSession::class, ["id"], ["sessionId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("sessionId")],
)
data class SleepSegment(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val startMs: Long,
    val endMs: Long,
    /** Stage code; the band's stage numbering is UNKNOWN, so this is stored as an opaque int. */
    val stage: Int,
)

@Serializable
@Entity(tableName = "workout", indices = [Index("deviceId", "startMs", unique = true)])
data class Workout(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val deviceId: String,
    /** Workout type code (opaque until the band's numbering is verified). */
    val type: Int,
    val startMs: Long,
    val endMs: Long,
    val caloriesKcal: Int? = null,
    val distanceMeters: Int? = null,
)

@Serializable
@Entity(tableName = "app_setting")
data class AppSetting(
    @PrimaryKey val key: String,
    val value: String,
)
