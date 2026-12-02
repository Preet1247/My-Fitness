package org.openband.companion.core.database

import androidx.room.Database
import androidx.room.RoomDatabase

/** Single source of the Room schema version; also recorded in backup headers. */
object DatabaseSchema {
    const val VERSION = 1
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
}
