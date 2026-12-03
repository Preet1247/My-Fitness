package org.openband.companion.feature.health

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.flow.Flow
import org.openband.companion.core.database.SleepStage
import org.openband.companion.core.database.SportType
import org.openband.companion.core.database.UserProfile

/** Metrics that have a detail screen. */
enum class Metric(val title: String) {
    STEPS("Steps"), DISTANCE("Distance"), CALORIES("Calories"), HEART_RATE("Heart rate"), SLEEP("Sleep"), SPO2("Blood oxygen"), STRESS("Stress");

    companion object {
        fun parse(s: String): Metric? = entries.firstOrNull { it.name == s }
    }
}

/** Calendar periods plus [RANGE] (rolling "last N days" presets and custom date ranges). */
enum class Period(val label: String) { DAY("Day"), WEEK("Week"), MONTH("Month"), YEAR("Year"), RANGE("Range") }

/** Quick range chips shown on every metric detail screen. */
enum class QuickRange(val label: String) {
    TODAY("Today"), YESTERDAY("Yesterday"), LAST_7("7 days"), LAST_30("30 days"), LAST_90("90 days"), CUSTOM("Custom");

    val spanDays: Int? get() = when (this) { LAST_7 -> 7; LAST_30 -> 30; LAST_90 -> 90; else -> null }
}

/** Colour roles resolved to theme colours by the UI, so shaping code stays free of Compose. */
enum class ColorRole {
    HEART, SLEEP, SPO2, STRESS, STEPS, CALORIES, ACTIVE, WORKOUT,
    AWAKE, REM, LIGHT, DEEP, RELAXED, NORMAL, MEDIUM, HIGH,
    ZONE1, ZONE2, ZONE3, ZONE4, ZONE5, NEUTRAL,
}

/** Half-open local date range [start, endExclusive). */
data class DateRange(val start: LocalDate, val endExclusive: LocalDate) {
    val dayCount: Int get() = ChronoUnit.DAYS.between(start, endExclusive).toInt()
    val days: List<LocalDate> get() = (0 until dayCount).map { start.plusDays(it.toLong()) }
    fun startMs(zone: ZoneId): Long = start.atStartOfDay(zone).toInstant().toEpochMilli()
    fun endMs(zone: ZoneId): Long = endExclusive.atStartOfDay(zone).toInstant().toEpochMilli()
}

/**
 * A period positioned on a date. Weeks start on Monday. [Period.RANGE] covers [spanDays] days ending on [anchor]
 * (inclusive), or an explicit [custom] range; the pager steps by the range length.
 */
data class PeriodSelection(val period: Period, val anchor: LocalDate, val spanDays: Int = 7, val custom: DateRange? = null) {
    val range: DateRange
        get() = when (period) {
            Period.DAY -> DateRange(anchor, anchor.plusDays(1))
            Period.WEEK -> anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).let { DateRange(it, it.plusDays(7)) }
            Period.MONTH -> anchor.withDayOfMonth(1).let { DateRange(it, it.plusMonths(1)) }
            Period.YEAR -> anchor.withDayOfYear(1).let { DateRange(it, it.plusYears(1)) }
            Period.RANGE -> custom ?: DateRange(anchor.minusDays(spanDays - 1L), anchor.plusDays(1))
        }

    fun shift(n: Int): PeriodSelection = when (period) {
        Period.DAY -> copy(anchor = anchor.plusDays(n.toLong()))
        Period.WEEK -> copy(anchor = anchor.plusWeeks(n.toLong()))
        Period.MONTH -> copy(anchor = anchor.plusMonths(n.toLong()))
        Period.YEAR -> copy(anchor = anchor.plusYears(n.toLong()))
        Period.RANGE -> {
            val len = range.dayCount.toLong()
            if (custom != null) copy(custom = DateRange(custom.start.plusDays(n * len), custom.endExclusive.plusDays(n * len)), anchor = anchor.plusDays(n * len))
            else copy(anchor = anchor.plusDays(n * len))
        }
    }

    fun canGoNext(today: LocalDate): Boolean = shift(1).range.start <= today

    /** The comparison period: the previous day / week / month / year, or for ranges the same number of days just before. */
    fun previousRange(): DateRange = when (period) {
        Period.RANGE -> range.let { r -> DateRange(r.start.minusDays(r.dayCount.toLong()), r.start) }
        else -> shift(-1).range
    }

    /** Which quick chip this selection corresponds to (null for plain Week/Month/Year navigation). */
    fun quick(today: LocalDate): QuickRange? = when {
        period == Period.DAY && anchor == today -> QuickRange.TODAY
        period == Period.DAY && anchor == today.minusDays(1) -> QuickRange.YESTERDAY
        period == Period.RANGE && custom != null -> QuickRange.CUSTOM
        period == Period.RANGE && anchor == today -> when (spanDays) { 7 -> QuickRange.LAST_7; 30 -> QuickRange.LAST_30; 90 -> QuickRange.LAST_90; else -> null }
        period == Period.RANGE -> QuickRange.CUSTOM
        else -> null
    }

    companion object {
        fun quick(q: QuickRange, today: LocalDate, custom: DateRange? = null): PeriodSelection = when (q) {
            QuickRange.TODAY -> PeriodSelection(Period.DAY, today)
            QuickRange.YESTERDAY -> PeriodSelection(Period.DAY, today.minusDays(1))
            QuickRange.LAST_7, QuickRange.LAST_30, QuickRange.LAST_90 -> PeriodSelection(Period.RANGE, today, q.spanDays!!)
            QuickRange.CUSTOM -> {
                val r = custom ?: DateRange(today.minusDays(13), today.plusDays(1))
                PeriodSelection(Period.RANGE, r.endExclusive.minusDays(1), r.dayCount, r)
            }
        }
    }
}

class TimedValue(val ms: Long, val value: Int)

/** One local day of aggregated samples (steps: total is the sum; others use min/max/mean). */
class DayAgg(val date: LocalDate, val total: Long, val min: Int, val max: Int, val mean: Double, val count: Int)

/** Raw samples for short ranges and/or daily aggregates for long ones. See `HealthRepository.metric`. */
class MetricInput(val samples: List<TimedValue>, val daily: List<DayAgg>) {
    /** Daily aggregates, derived from samples when the repository only supplied samples. */
    fun dailyAggs(zone: ZoneId): List<DayAgg> =
        if (daily.isNotEmpty() || samples.isEmpty()) daily else aggregateDaily(samples, zone)

    companion object { val EMPTY = MetricInput(emptyList(), emptyList()) }
}

fun aggregateDaily(samples: List<TimedValue>, zone: ZoneId): List<DayAgg> = Aggregation.dailyFromSamples(samples, zone)

class SleepSegmentRow(val startMs: Long, val endMs: Long, val stage: SleepStage)

class SleepNight(val startMs: Long, val endMs: Long, val segments: List<SleepSegmentRow>, val demo: Boolean = false)

class WorkoutRow(
    val id: Long, val type: SportType, val startMs: Long, val endMs: Long, val kcal: Int?, val distanceMeters: Int?,
    /** Average heart rate over the workout window from recorded samples; null when none (or not loaded). */
    val avgHr: Int? = null,
    /** True for generated demo rows. */
    val demo: Boolean = false,
)

/** Per-day resting heart rate (ESTIMATED: mean of the lowest 10% of that day's readings). */
class DayValue(val date: LocalDate, val value: Double, val count: Int)

/** Steps per local hour of day, summed over [days] days that have data (divide by it for an average). */
class HourlyProfile(val totals: LongArray, val days: Int) {
    fun averages(): List<Double?> = totals.map { if (days == 0) null else it.toDouble() / days }
    companion object { val EMPTY = HourlyProfile(LongArray(24), 0) }
}

/** Which rows a search/aggregation may include. */
enum class DataSource { ALL, REAL, DEMO }

/** Source of health data for the UI. Implemented by Room and by an in-memory set (tests, screenshots). */
interface HealthRepository {
    val profile: Flow<UserProfile>
    val hasDemoData: Flow<Boolean>

    /**
     * Data for [metric] (STEPS, HEART_RATE, SPO2 or STRESS) over [range]. DAY ranges carry samples only; STEPS over
     * longer ranges carries daily aggregates only; YEAR ranges carry daily aggregates only; the rest carry samples.
     */
    fun metric(metric: Metric, range: DateRange, period: Period, zone: ZoneId): Flow<MetricInput>

    /** Nights whose wake-up time falls in [range]. */
    fun sleepNights(range: DateRange, zone: ZoneId): Flow<List<SleepNight>>

    fun workouts(): Flow<List<WorkoutRow>>
    fun workout(id: Long): Flow<WorkoutRow?>
    fun heartRateBetween(startMs: Long, endMs: Long): Flow<List<TimedValue>>

    // ---- analytics queries (added in 0.4); heavy work is done off the main thread ----

    /** Local-day aggregates (steps: total = sum; others: min/max/mean) over [range], bucketed with [zone] (DST-correct). */
    fun daily(metric: Metric, range: DateRange, zone: ZoneId, source: DataSource = DataSource.ALL): Flow<List<DayAgg>>

    /** Steps per local hour of day over [range]. */
    fun stepsByHour(range: DateRange, zone: ZoneId): Flow<HourlyProfile>

    /** Estimated resting heart rate per day over [range]. */
    fun restingHrDaily(range: DateRange, zone: ZoneId, source: DataSource = DataSource.ALL): Flow<List<DayValue>>

    /** Workouts with [WorkoutRow.avgHr] filled from heart-rate samples. */
    fun workoutsWithHr(): Flow<List<WorkoutRow>>

    /** Nights ending in [range] including demo flags; [source] filters. */
    fun sleepNightsFiltered(range: DateRange, zone: ZoneId, source: DataSource): Flow<List<SleepNight>>

    /** Whether any recorded (real or demo) data exists for [metric]; drives which metrics are shown. */
    fun hasData(metric: Metric): Flow<Boolean>
    fun hasWorkouts(): Flow<Boolean>
}
