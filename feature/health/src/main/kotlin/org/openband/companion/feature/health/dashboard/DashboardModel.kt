package org.openband.companion.feature.health.dashboard

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import org.openband.companion.core.database.StressLevel
import org.openband.companion.core.database.UnitSystem
import org.openband.companion.feature.health.DateRange
import org.openband.companion.feature.health.Environment
import org.openband.companion.feature.health.HealthRepository
import org.openband.companion.feature.health.Metric
import org.openband.companion.feature.health.Period
import org.openband.companion.feature.health.PeriodSelection
import org.openband.companion.feature.health.Shaping
import org.openband.companion.feature.health.ShapeContext
import org.openband.companion.feature.health.TodayInput

/**
 * Typed values for the dashboard. A null value always means "no data": the UI shows a dash and an explanation,
 * never zero. Nothing in here is a pre-formatted string, so all text lives in resources.
 */
data class ActivityUi(
    val steps: Long?,
    val stepGoal: Int,
    /** Estimated from steps and height. */
    val distanceMeters: Int?,
    val units: UnitSystem,
    /** Estimated (basal + walking). */
    val kcal: Int?,
    val kcalGoal: Int,
    /** Estimated from step cadence. */
    val activeMinutes: Int?,
    val activeGoal: Int,
) {
    fun progress(value: Number?, goal: Int): Float = if (value == null || goal <= 0) 0f else (value.toFloat() / goal)
}

data class HeartUi(val latestBpm: Int?, val latestAtMs: Long?, val restingBpm: Int?, val spark: List<Float?>)

data class SleepCardUi(val sleepMin: Int?, val score: Int?, val spark: List<Float?>)

data class Spo2CardUi(val percent: Int?, val atMs: Long?, val spark: List<Float?>)

data class StressCardUi(val score: Int?, val level: StressLevel?, val spark: List<Float?>)

data class WorkoutsCardUi(val countThisWeek: Int, val totalMinutes: Int, val spark: List<Float?>)

enum class DayPart { NIGHT, MORNING, AFTERNOON, EVENING }

data class DashboardUi(
    val date: LocalDate,
    val dayPart: DayPart,
    val nickname: String,
    val demo: Boolean,
    val hasAnyData: Boolean,
    val activity: ActivityUi,
    val heart: HeartUi,
    val sleep: SleepCardUi,
    val spo2: Spo2CardUi,
    val stress: StressCardUi,
    val workouts: WorkoutsCardUi,
)

enum class ConnectionState { CONNECTED, NOT_CONNECTED, UNKNOWN }

/** What the device card shows. Anything the app has not read from the band is null and rendered as "Unknown". */
data class DeviceOverviewUi(
    val name: String? = null,
    val model: String? = null,
    val connection: ConnectionState = ConnectionState.NOT_CONNECTED,
    val batteryPercent: Int? = null,
    val lastSyncMs: Long? = null,
    val firmwareVersion: String? = null,
    /** True when a band has been paired with this phone. */
    val paired: Boolean = false,
)

object DashboardShaping {
    private const val MIN_MS = 60_000L

    fun shape(input: TodayInput, ctx: ShapeContext, demo: Boolean): DashboardUi {
        val p = ctx.profile
        val today = ctx.today

        val stepSamples = input.stepsToday.samples
        val steps = stepSamples.takeIf { it.isNotEmpty() }?.sumOf { it.value.toLong() }
        val activity = ActivityUi(
            steps = steps,
            stepGoal = p.stepGoal,
            distanceMeters = steps?.let { Shaping.distanceMeters(it, p.heightCm) },
            units = p.units,
            kcal = steps?.let { Shaping.kcalForDay(it, today, ctx) },
            kcalGoal = p.calorieGoal,
            activeMinutes = steps?.let { Shaping.activeMinutes(it) },
            activeGoal = p.activeMinutesGoal,
        )

        val hr = input.hrToday.samples
        val latestHr = hr.lastOrNull()
        val hourly = (0 until 24).map { h ->
            hr.filter { Instant.ofEpochMilli(it.ms).atZone(ctx.zone).hour == h }.map { it.value }.takeIf { it.isNotEmpty() }?.average()?.toFloat()
        }
        val heart = HeartUi(latestHr?.value, latestHr?.ms, Shaping.restingHr(hr.map { it.value }), hourly)

        val lastNight = input.nights.maxByOrNull { it.endMs }
        val summary = lastNight?.let { Shaping.summarize(it, p.sleepGoalMinutes) }
        val nightsByDay = input.nights.groupBy { Instant.ofEpochMilli(it.endMs).atZone(ctx.zone).toLocalDate() }
        val sleep = SleepCardUi(
            sleepMin = summary?.sleepMin,
            score = summary?.score,
            spark = (6 downTo 0).map { back ->
                nightsByDay[today.minusDays(back.toLong())]?.maxByOrNull { it.endMs - it.startMs }
                    ?.let { Shaping.summarize(it, p.sleepGoalMinutes).sleepMin.toFloat() }
            },
        )

        val spo2Daily = input.spo2Week.dailyAggs(ctx.zone).associateBy { it.date }
        val spo2Latest = input.spo2Week.samples.maxByOrNull { it.ms }
        val spo2 = Spo2CardUi(
            spo2Latest?.value, spo2Latest?.ms,
            (6 downTo 0).map { back -> spo2Daily[today.minusDays(back.toLong())]?.mean?.toFloat() },
        )

        val stressSamples = input.stressToday.samples
        val stressLatest = stressSamples.lastOrNull()
        val stress = StressCardUi(stressLatest?.value, stressLatest?.let { StressLevel.of(it.value) }, stressSamples.map { it.value.toFloat() })

        val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val weekStartMs = weekStart.atStartOfDay(ctx.zone).toInstant().toEpochMilli()
        val weekWorkouts = input.workouts.filter { it.startMs >= weekStartMs && it.startMs <= ctx.nowMs }
        val perDay = (0 until 7).map { i ->
            val d = weekStart.plusDays(i.toLong())
            weekWorkouts.filter { Instant.ofEpochMilli(it.startMs).atZone(ctx.zone).toLocalDate() == d }
                .sumOf { ((it.endMs - it.startMs) / MIN_MS).toInt() }.toFloat()
        }
        val workouts = WorkoutsCardUi(weekWorkouts.size, weekWorkouts.sumOf { ((it.endMs - it.startMs) / MIN_MS).toInt() }, perDay)

        val hasData = steps != null || hr.isNotEmpty() || input.nights.isNotEmpty() || input.workouts.isNotEmpty() ||
            stressSamples.isNotEmpty() || input.spo2Week.samples.isNotEmpty()
        val hour = Instant.ofEpochMilli(ctx.nowMs).atZone(ctx.zone).hour
        val part = when { hour < 5 -> DayPart.NIGHT; hour < 12 -> DayPart.MORNING; hour < 18 -> DayPart.AFTERNOON; else -> DayPart.EVENING }
        return DashboardUi(today, part, p.nickname, demo, hasData, activity, heart, sleep, spo2, stress, workouts)
    }
}

/** Dashboard stream from a repository. Mirrors the inputs of the older `todayUi`, shaped into typed values. */
fun dashboardUi(repo: HealthRepository, env: Environment): Flow<DashboardUi> {
    val today = env.today()
    val dayRange = PeriodSelection(Period.DAY, today).range
    val weekRange = DateRange(today.minusDays(6), today.plusDays(1))
    val inputs: Flow<TodayInput> = combine(
        repo.metric(Metric.STEPS, dayRange, Period.DAY, env.zone),
        repo.metric(Metric.HEART_RATE, dayRange, Period.DAY, env.zone),
        repo.metric(Metric.STRESS, dayRange, Period.DAY, env.zone),
        repo.metric(Metric.STEPS, weekRange, Period.WEEK, env.zone),
        repo.metric(Metric.SPO2, weekRange, Period.WEEK, env.zone),
    ) { a -> a }.combine(repo.sleepNights(weekRange, env.zone)) { a, n -> a to n }
        .combine(repo.workouts()) { (a, n), w -> TodayInput(a[0], a[1], a[2], a[3], a[4], n, w) }
    return combine(inputs, repo.profile, repo.hasDemoData) { i, p, d -> DashboardShaping.shape(i, env.context(p), d) }
}
