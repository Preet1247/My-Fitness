package org.openband.companion.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Single source of the Room schema version; also recorded in backup headers. */
object DatabaseSchema {
    const val VERSION = 2
}

@Database(
    entities = [
        Device::class, StepSample::class, HeartRateSample::class, Spo2Sample::class, StressSample::class,
        SleepSession::class, SleepSegment::class, Workout::class, AppSetting::class,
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
}

/** v1 -> v2: adds the demo-data marker column to every sample table. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        listOf("step_sample", "heart_rate_sample", "spo2_sample", "stress_sample", "sleep_session", "workout").forEach { t ->
            db.execSQL("ALTER TABLE `$t` ADD COLUMN `isDemo` INTEGER NOT NULL DEFAULT 0")
        }
    }
}
