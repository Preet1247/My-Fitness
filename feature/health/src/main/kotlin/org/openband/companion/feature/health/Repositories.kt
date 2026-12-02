package org.openband.companion.feature.health

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.openband.companion.core.database.AppDatabase
import org.openband.companion.core.database.Bucket
import org.openband.companion.core.database.DemoDataSet
import org.openband.companion.core.database.DemoDataStore
import org.openband.companion.core.database.ProfileRepository
import org.openband.companion.core.database.SleepSegment
import org.openband.companion.core.database.SleepSession
import org.openband.companion.core.database.SleepStage
import org.openband.companion.core.database.SportType
import org.openband.companion.core.database.UserProfile
import org.openband.companion.core.database.Workout

private const val DAY_MS = 86_400_000L
private const val HOUR_MS = 3_600_000L

private fun needsDailyOnly(metric: Metric, period: Period) = period == Period.YEAR || (metric == Metric.STEPS && period != Period.DAY)

private fun zoneOffsetMs(zone: ZoneId, atMs: Long): Long = zone.rules.getOffset(Instant.ofEpochMilli(atMs)).totalSeconds * 1000L

private fun Bucket.toDayAgg() = DayAgg(LocalDate.ofEpochDay(bucket), total, lo, hi, mean, cnt)

private fun nightOf(session: SleepSession, segs: List<SleepSegment>) = SleepNight(
    session.startMs, session.endMs,
    segs.map { SleepSegmentRow(it.startMs, it.endMs, SleepStage.of(it.stage)) },
)

private fun Workout.toRow() = WorkoutRow(id, SportType.of(type), startMs, endMs, caloriesKcal, distanceMeters)

/** Room-backed repository: every query is a Flow so screens update when data changes. */
class RoomHealthRepository(private val db: AppDatabase) : HealthRepository {
    private val demo = DemoDataStore(db)
    override val profile: Flow<UserProfile> = ProfileRepository(db.settingDao()).profile
    override val hasDemoData: Flow<Boolean> = demo.hasDemoData

    override fun metric(metric: Metric, range: DateRange, period: Period, zone: ZoneId): Flow<MetricInput> {
        val from = range.startMs(zone)
        val to = range.endMs(zone)
        val offset = zoneOffsetMs(zone, from)
        if (needsDailyOnly(metric, period)) {
            val buckets = when (metric) {
                Metric.STEPS -> db.stepDao().observeBuckets(from, to, offset, DAY_MS)
                Metric.HEART_RATE -> db.heartRateDao().observeBuckets(from, to, offset, DAY_MS)
                Metric.SPO2 -> db.spo2Dao().observeBuckets(from, to, offset, DAY_MS)
                else -> db.stressDao().observeBuckets(from, to, offset, DAY_MS)
            }
            return buckets.map { b -> MetricInput(emptyList(), b.map { it.toDayAgg() }) }
        }
        return when (metric) {
            Metric.STEPS -> db.stepDao().observeBetween(from, to).map { l -> MetricInput(l.map { TimedValue(it.timestampMs, it.steps) }, emptyList()) }
            Metric.HEART_RATE -> db.heartRateDao().observeBetween(from, to).map { l -> MetricInput(l.map { TimedValue(it.timestampMs, it.bpm) }, emptyList()) }
            Metric.SPO2 -> db.spo2Dao().observeBetween(from, to).map { l -> MetricInput(l.map { TimedValue(it.timestampMs, it.percent) }, emptyList()) }
            else -> db.stressDao().observeBetween(from, to).map { l -> MetricInput(l.map { TimedValue(it.timestampMs, it.level) }, emptyList()) }
        }
    }

    override fun sleepNights(range: DateRange, zone: ZoneId): Flow<List<SleepNight>> {
        val from = range.startMs(zone)
        val to = range.endMs(zone)
        return combine(
            db.sleepDao().observeSessionsEndingBetween(from, to),
            db.sleepDao().observeSegmentsOfSessionsEndingBetween(from, to),
        ) { sessions, segs ->
            val by = segs.groupBy { it.sessionId }
            sessions.map { nightOf(it, by[it.id].orEmpty()) }
        }
    }

    override fun workouts(): Flow<List<WorkoutRow>> = db.workoutDao().observeAll().map { l -> l.map { it.toRow() } }
    override fun workout(id: Long): Flow<WorkoutRow?> = db.workoutDao().observe(id).map { it?.toRow() }
    override fun heartRateBetween(startMs: Long, endMs: Long): Flow<List<TimedValue>> =
        db.heartRateDao().observeBetween(startMs, endMs + 1).map { l -> l.map { TimedValue(it.timestampMs, it.bpm) } }
}

/** In-memory repository over a [DemoDataSet]; used by unit tests and screenshot tests (no Android needed). */
class InMemoryHealthRepository(
    private val set: DemoDataSet,
    profile: UserProfile = UserProfile(nickname = "Alex", heightCm = 175, weightKg = 72, age = 34),
    demo: Boolean = true,
) : HealthRepository {
    override val profile: Flow<UserProfile> = flowOf(profile)
    override val hasDemoData: Flow<Boolean> = flowOf(demo)

    private fun samplesOf(metric: Metric): List<TimedValue> = when (metric) {
        Metric.STEPS -> set.steps.map { TimedValue(it.timestampMs, it.steps) }
        Metric.HEART_RATE -> set.heartRate.map { TimedValue(it.timestampMs, it.bpm) }
        Metric.SPO2 -> set.spo2.map { TimedValue(it.timestampMs, it.percent) }
        else -> set.stress.map { TimedValue(it.timestampMs, it.level) }
    }

    override fun metric(metric: Metric, range: DateRange, period: Period, zone: ZoneId): Flow<MetricInput> {
        val from = range.startMs(zone)
        val to = range.endMs(zone)
        val inRange = samplesOf(metric).filter { it.ms in from until to }.sortedBy { it.ms }
        return flowOf(if (needsDailyOnly(metric, period)) MetricInput(emptyList(), aggregateDaily(inRange, zone)) else MetricInput(inRange, emptyList()))
    }

    override fun sleepNights(range: DateRange, zone: ZoneId): Flow<List<SleepNight>> {
        val from = range.startMs(zone)
        val to = range.endMs(zone)
        return flowOf(
            set.sleep.filter { it.session.endMs in from until to }.sortedBy { it.session.startMs }
                .map { nightOf(it.session, it.segments) },
        )
    }

    private val workoutRows = set.workouts.sortedByDescending { it.startMs }.mapIndexed { i, w -> w.copy(id = (i + 1).toLong()).toRow() }
    override fun workouts(): Flow<List<WorkoutRow>> = flowOf(workoutRows)
    override fun workout(id: Long): Flow<WorkoutRow?> = flowOf(workoutRows.firstOrNull { it.id == id })
    override fun heartRateBetween(startMs: Long, endMs: Long): Flow<List<TimedValue>> =
        flowOf(set.heartRate.filter { it.timestampMs in startMs..endMs }.sortedBy { it.timestampMs }.map { TimedValue(it.timestampMs, it.bpm) })
}
