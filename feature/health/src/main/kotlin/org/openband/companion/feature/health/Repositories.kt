package org.openband.companion.feature.health

import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.openband.companion.core.database.AppDatabase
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

private fun flagsOf(source: DataSource): List<Boolean> = when (source) { DataSource.ALL -> listOf(false, true); DataSource.REAL -> listOf(false); DataSource.DEMO -> listOf(true) }

private fun nightOf(session: SleepSession, segs: List<SleepSegment>) = SleepNight(
    session.startMs, session.endMs,
    segs.map { SleepSegmentRow(it.startMs, it.endMs, SleepStage.of(it.stage)) },
    session.isDemo,
)

private fun Workout.toRow(avgHr: Int? = null) = WorkoutRow(id, SportType.of(type), startMs, endMs, caloriesKcal, distanceMeters, avgHr, isDemo)

/** Room-backed repository: every query is a Flow so screens update when data changes. */
class RoomHealthRepository(private val db: AppDatabase) : HealthRepository {
    private val demo = DemoDataStore(db)
    override val profile: Flow<UserProfile> = ProfileRepository(db.settingDao()).profile
    override val hasDemoData: Flow<Boolean> = demo.hasDemoData

    override fun metric(metric: Metric, range: DateRange, period: Period, zone: ZoneId): Flow<MetricInput> {
        val from = range.startMs(zone)
        val to = range.endMs(zone)
        if (needsDailyOnly(metric, period)) return daily(metric, range, zone).map { MetricInput(emptyList(), it) }
        return when (metric) {
            Metric.STEPS -> db.stepDao().observeBetween(from, to).map { l -> MetricInput(l.map { TimedValue(it.timestampMs, it.steps) }, emptyList()) }
            Metric.HEART_RATE -> db.heartRateDao().observeBetween(from, to).map { l -> MetricInput(l.map { TimedValue(it.timestampMs, it.bpm) }, emptyList()) }
            Metric.SPO2 -> db.spo2Dao().observeBetween(from, to).map { l -> MetricInput(l.map { TimedValue(it.timestampMs, it.percent) }, emptyList()) }
            else -> db.stressDao().observeBetween(from, to).map { l -> MetricInput(l.map { TimedValue(it.timestampMs, it.level) }, emptyList()) }
        }
    }

    override fun daily(metric: Metric, range: DateRange, zone: ZoneId, source: DataSource): Flow<List<DayAgg>> {
        val from = range.startMs(zone)
        val to = range.endMs(zone)
        val f = flagsOf(source)
        // UTC quarter-hour buckets from SQL, regrouped into local days with java.time (DST-correct), off the main thread.
        val buckets = when (metric) {
            Metric.STEPS, Metric.DISTANCE, Metric.CALORIES -> db.stepDao().observeBucketsBySource(from, to, 0, QUARTER_HOUR_MS, f)
            Metric.HEART_RATE -> db.heartRateDao().observeBucketsBySource(from, to, 0, QUARTER_HOUR_MS, f)
            Metric.SPO2 -> db.spo2Dao().observeBucketsBySource(from, to, 0, QUARTER_HOUR_MS, f)
            Metric.STRESS -> db.stressDao().observeBucketsBySource(from, to, 0, QUARTER_HOUR_MS, f)
            Metric.SLEEP -> return flowOf(emptyList())
        }
        return buckets.map { Aggregation.regroupBuckets(it, QUARTER_HOUR_MS, zone) }.flowOn(Dispatchers.Default)
    }

    override fun stepsByHour(range: DateRange, zone: ZoneId): Flow<HourlyProfile> =
        db.stepDao().observeBucketsBySource(range.startMs(zone), range.endMs(zone), 0, QUARTER_HOUR_MS, flagsOf(DataSource.ALL))
            .map { Aggregation.hourlyProfile(it, QUARTER_HOUR_MS, zone) }.flowOn(Dispatchers.Default)

    override fun restingHrDaily(range: DateRange, zone: ZoneId, source: DataSource): Flow<List<DayValue>> =
        db.heartRateDao().observeBetween(range.startMs(zone), range.endMs(zone))
            .map { l -> Aggregation.restingPerDay(l.filter { source == DataSource.ALL || (source == DataSource.DEMO) == it.isDemo }.map { TimedValue(it.timestampMs, it.bpm) }, zone) }
            .flowOn(Dispatchers.Default)

    override fun workoutsWithHr(): Flow<List<WorkoutRow>> = db.workoutDao().observeAll().map { l ->
        l.map { w ->
            val hr = db.heartRateDao().between(w.startMs, w.endMs)
            w.toRow(hr.takeIf { it.isNotEmpty() }?.let { h -> h.sumOf { it.bpm.toLong() }.toDouble() / h.size }?.let { Math.round(it).toInt() })
        }
    }.flowOn(Dispatchers.Default)

    override fun sleepNightsFiltered(range: DateRange, zone: ZoneId, source: DataSource): Flow<List<SleepNight>> =
        sleepNights(range, zone).map { l -> l.filter { source == DataSource.ALL || (source == DataSource.DEMO) == it.demo } }

    override fun hasData(metric: Metric): Flow<Boolean> = when (metric) {
        Metric.STEPS, Metric.DISTANCE, Metric.CALORIES -> db.stepDao().observeHasAny()
        Metric.HEART_RATE -> db.heartRateDao().observeHasAny()
        Metric.SPO2 -> db.spo2Dao().observeHasAny()
        Metric.STRESS -> db.stressDao().observeHasAny()
        Metric.SLEEP -> db.sleepDao().observeHasAny()
    }

    override fun hasWorkouts(): Flow<Boolean> = db.workoutDao().observeHasAny()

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
    profile: UserProfile = UserProfile(heightCm = 175, weightKg = 72, age = 34),
    private val demo: Boolean = true,
) : HealthRepository {
    private val isDemo get() = demo
    private fun Workout.toRow(isDemoSet: Boolean) = WorkoutRow(id, SportType.of(type), startMs, endMs, caloriesKcal, distanceMeters, null, isDemoSet)
    override val profile: Flow<UserProfile> = flowOf(profile)
    override val hasDemoData: Flow<Boolean> = flowOf(isDemo)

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

    private val workoutRows = set.workouts.sortedByDescending { it.startMs }.mapIndexed { i, w -> w.copy(id = (i + 1).toLong()).toRow(isDemoSet = demo) }
    private fun hrOf(startMs: Long, endMs: Long) = set.heartRate.filter { it.timestampMs in startMs..endMs }.map { it.bpm }
    override fun workouts(): Flow<List<WorkoutRow>> = flowOf(workoutRows)
    override fun workout(id: Long): Flow<WorkoutRow?> = flowOf(workoutRows.firstOrNull { it.id == id })
    override fun daily(metric: Metric, range: DateRange, zone: ZoneId, source: DataSource): Flow<List<DayAgg>> {
        if (metric == Metric.SLEEP || !sourceOk(source)) return flowOf(emptyList())
        val from = range.startMs(zone); val to = range.endMs(zone)
        return flowOf(Aggregation.dailyFromSamples(samplesOf(metric).filter { it.ms in from until to }, zone))
    }

    private fun sourceOk(source: DataSource) = source == DataSource.ALL || (source == DataSource.DEMO) == isDemo

    override fun stepsByHour(range: DateRange, zone: ZoneId): Flow<HourlyProfile> {
        val from = range.startMs(zone); val to = range.endMs(zone)
        return flowOf(Aggregation.hourlyProfileFromSamples(samplesOf(Metric.STEPS).filter { it.ms in from until to }, zone))
    }

    override fun restingHrDaily(range: DateRange, zone: ZoneId, source: DataSource): Flow<List<DayValue>> {
        if (!sourceOk(source)) return flowOf(emptyList())
        val from = range.startMs(zone); val to = range.endMs(zone)
        return flowOf(Aggregation.restingPerDay(samplesOf(Metric.HEART_RATE).filter { it.ms in from until to }, zone))
    }

    override fun workoutsWithHr(): Flow<List<WorkoutRow>> = flowOf(
        workoutRows.map { w -> val hr = hrOf(w.startMs, w.endMs); WorkoutRow(w.id, w.type, w.startMs, w.endMs, w.kcal, w.distanceMeters, hr.takeIf { it.isNotEmpty() }?.average()?.let { Math.round(it).toInt() }, w.demo) },
    )

    override fun sleepNightsFiltered(range: DateRange, zone: ZoneId, source: DataSource): Flow<List<SleepNight>> =
        sleepNights(range, zone).map { l -> if (sourceOk(source)) l else emptyList() }

    override fun hasData(metric: Metric): Flow<Boolean> = flowOf(
        when (metric) { Metric.SLEEP -> set.sleep.isNotEmpty(); else -> samplesOf(if (metric == Metric.DISTANCE || metric == Metric.CALORIES) Metric.STEPS else metric).isNotEmpty() },
    )

    override fun hasWorkouts(): Flow<Boolean> = flowOf(workoutRows.isNotEmpty())

    override fun heartRateBetween(startMs: Long, endMs: Long): Flow<List<TimedValue>> =
        flowOf(set.heartRate.filter { it.timestampMs in startMs..endMs }.sortedBy { it.timestampMs }.map { TimedValue(it.timestampMs, it.bpm) })
}
