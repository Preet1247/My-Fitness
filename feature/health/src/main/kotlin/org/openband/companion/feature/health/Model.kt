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
    STEPS("Steps"), CALORIES("Calories"), HEART_RATE("Heart rate"), SLEEP("Sleep"), SPO2("Blood oxygen"), STRESS("Stress");

    companion object {
        fun parse(s: String): Metric? = entries.firstOrNull { it.name == s }
    }
}

enum class Period(val label: String) { DAY("Day"), WEEK("Week"), MONTH("Month"), YEAR("Year") }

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

/** A period (day/week/month/year) positioned on a date. Weeks start on Monday. */
data class PeriodSelection(val period: Period, val anchor: LocalDate) {
    val range: DateRange
        get() = when (period) {
            Period.DAY -> DateRange(anchor, anchor.plusDays(1))
            Period.WEEK -> anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).let { DateRange(it, it.plusDays(7)) }
            Period.MONTH -> anchor.withDayOfMonth(1).let { DateRange(it, it.plusMonths(1)) }
            Period.YEAR -> anchor.withDayOfYear(1).let { DateRange(it, it.plusYears(1)) }
        }

    fun shift(n: Int): PeriodSelection = copy(
        anchor = when (period) {
            Period.DAY -> anchor.plusDays(n.toLong())
            Period.WEEK -> anchor.plusWeeks(n.toLong())
            Period.MONTH -> anchor.plusMonths(n.toLong())
            Period.YEAR -> anchor.plusYears(n.toLong())
        },
    )

    fun canGoNext(today: LocalDate): Boolean = shift(1).range.start <= today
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

fun aggregateDaily(samples: List<TimedValue>, zone: ZoneId): List<DayAgg> =
    samples.groupBy { Instant.ofEpochMilli(it.ms).atZone(zone).toLocalDate() }.toSortedMap().map { (d, l) ->
        DayAgg(d, l.sumOf { it.value.toLong() }, l.minOf { it.value }, l.maxOf { it.value }, l.map { it.value }.average(), l.size)
    }

class SleepSegmentRow(val startMs: Long, val endMs: Long, val stage: SleepStage)

class SleepNight(val startMs: Long, val endMs: Long, val segments: List<SleepSegmentRow>)

class WorkoutRow(val id: Long, val type: SportType, val startMs: Long, val endMs: Long, val kcal: Int?, val distanceMeters: Int?)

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
}
