package org.openband.companion.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Single source of the Room schema version; also recorded in backup headers. */
object DatabaseSchema {
    const val VERSION = 4
}

@Database(
    entities = [
        Device::class, StepSample::class, HeartRateSample::class, Spo2Sample::class, StressSample::class,
        SleepSession::class, SleepSegment::class, Workout::class, AppSetting::class,
        BatteryReading::class, ConnectionLogEntry::class, SyncCheckpoint::class, NotificationApp::class,
    ],
    version = DatabaseSchema.VERSION,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun deviceDao(): DeviceDao
    abstract fun stepDao(): StepSampleDao
    abstract fun heartRateDao(): HeartRateSampleDao
    abstract fun spo2Dao(): Spo2SampleDao
    abstract fun stressDao(): StressSampleDao
    abstract fun sleepDao(): SleepDao
    abstract fun workoutDao(): WorkoutDao
    abstract fun settingDao(): AppSettingDao
    abstract fun demoDao(): DemoDao
    abstract fun batteryDao(): BatteryReadingDao
    abstract fun connectionLogDao(): ConnectionLogDao
    abstract fun syncCheckpointDao(): SyncCheckpointDao
    abstract fun notificationAppDao(): NotificationAppDao
}

/** v1 -> v2: adds the demo-data marker column to every sample table. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        listOf("step_sample", "heart_rate_sample", "spo2_sample", "stress_sample", "sleep_session", "workout").forEach { t ->
            db.execSQL("ALTER TABLE `$t` ADD COLUMN `isDemo` INTEGER NOT NULL DEFAULT 0")
        }
    }
}

/**
 * v2 -> v3: saved device profiles (new `device` columns), battery history, connection log,
 * sync checkpoints and the notification per-app rules. Existing rows keep their values; new Device
 * columns default to "unknown / off".
 */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `device` ADD COLUMN `nickname` TEXT")
        db.execSQL("ALTER TABLE `device` ADD COLUMN `firmware` TEXT")
        db.execSQL("ALTER TABLE `device` ADD COLUMN `protocolVersion` TEXT")
        db.execSQL("ALTER TABLE `device` ADD COLUMN `autoReconnect` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `device` ADD COLUMN `lastConnectedMs` INTEGER")
        db.execSQL("ALTER TABLE `device` ADD COLUMN `capabilities` TEXT NOT NULL DEFAULT ''")

        db.execSQL("CREATE TABLE IF NOT EXISTS `battery_reading` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `deviceId` TEXT NOT NULL, `timestampMs` INTEGER NOT NULL, `percent` INTEGER NOT NULL, `charging` INTEGER)")
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_battery_reading_deviceId_timestampMs` ON `battery_reading` (`deviceId`, `timestampMs`)")

        db.execSQL("CREATE TABLE IF NOT EXISTS `connection_log` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `deviceId` TEXT NOT NULL, `timestampMs` INTEGER NOT NULL, `kind` TEXT NOT NULL, `detail` TEXT)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_connection_log_timestampMs` ON `connection_log` (`timestampMs`)")

        db.execSQL("CREATE TABLE IF NOT EXISTS `sync_checkpoint` (`deviceId` TEXT NOT NULL, `dataType` TEXT NOT NULL, `cursorMs` INTEGER NOT NULL, `updatedAtMs` INTEGER NOT NULL, PRIMARY KEY(`deviceId`, `dataType`))")

        db.execSQL("CREATE TABLE IF NOT EXISTS `notification_app` (`packageName` TEXT NOT NULL, `label` TEXT NOT NULL, `allowed` INTEGER NOT NULL, `lastSeenMs` INTEGER NOT NULL, PRIMARY KEY(`packageName`))")
    }
}

/**
 * v3 -> v4: time-range indices. Chart/analytics queries filter on time without a device id, which the
 * `(deviceId, time)` unique index cannot serve, so they scanned the whole table. Indices only; no data change.
 */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        listOf("step_sample", "heart_rate_sample", "spo2_sample", "stress_sample").forEach { t ->
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_${t}_timestampMs` ON `$t` (`timestampMs`)")
        }
        listOf("sleep_session", "workout").forEach { t ->
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_${t}_startMs` ON `$t` (`startMs`)")
        }
    }
}
