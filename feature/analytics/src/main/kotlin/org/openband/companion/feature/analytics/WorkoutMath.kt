package org.openband.companion.feature.analytics

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt
import org.openband.companion.core.database.SportType
import org.openband.companion.core.database.UnitSystem
import org.openband.companion.core.designsystem.Trend
import org.openband.companion.core.designsystem.trendOf
import org.openband.companion.feature.health.DataSource
import org.openband.companion.feature.health.WorkoutRow
import org.openband.companion.feature.health.formatClock
import org.openband.companion.feature.health.formatDistance
import org.openband.companion.feature.health.formatPace

/** How performance is expressed for a sport: pace per km, pace per 100 m (swimming) or speed (everything else). */
enum class PerfKind { PACE_PER_KM, PACE_PER_100M, SPEED_KMH }

/** A workout needs at least this much distance before a pace is computed (avoids absurd values from tiny distances). */
const val MIN_PACE_DISTANCE_M = 500

object WorkoutMath {
    fun durationSec(w: WorkoutRow): Long = ((w.endMs - w.startMs) / 1000).coerceAtLeast(0)

    fun kindOf(sport: SportType): PerfKind = when (sport) {
        SportType.RUNNING, SportType.WALKING -> PerfKind.PACE_PER_KM
        SportType.SWIMMING -> PerfKind.PACE_PER_100M
        else -> PerfKind.SPEED_KMH
    }

    /** Pace (s/km), (s/100 m) or speed (km/h) of the workout; null without enough distance or time. Lower is better for paces. */
    fun perf(w: WorkoutRow): Double? {
        val m = w.distanceMeters ?: return null
        val s = durationSec(w)
        if (m < MIN_PACE_DISTANCE_M || s <= 0) return null
        return when (kindOf(w.type)) {
            PerfKind.PACE_PER_KM -> s / (m / 1000.0)
            PerfKind.PACE_PER_100M -> s / (m / 100.0)
            PerfKind.SPEED_KMH -> m / 1000.0 / (s / 3600.0)
        }
    }

    fun isBetter(kind: PerfKind, a: Double, b: Double): Boolean = if (kind == PerfKind.SPEED_KMH) a > b else a < b

    fun perfText(kind: PerfKind, v: Double, units: UnitSystem): String = when (kind) {
        PerfKind.PACE_PER_KM -> formatPace(v, units)
        PerfKind.PACE_PER_100M -> "%d:%02d /100 m".format(v.toInt() / 60, v.toInt() % 60)
        PerfKind.SPEED_KMH -> if (units == UnitSystem.METRIC) "%.1f km/h".format(v) else "%.1f mph".format(v / 1.609344)
    }

    fun perfLabel(kind: PerfKind) = if (kind == PerfKind.SPEED_KMH) "Speed" else "Pace"

    fun dateOf(w: WorkoutRow, zone: ZoneId): LocalDate = Instant.ofEpochMilli(w.startMs).atZone(zone).toLocalDate()
}

/** Which workouts a list or statistics screen includes. Empty [sports] = all sports. [toInclusive] is an inclusive date. */
data class WorkoutFilter(
    val sports: Set<SportType> = emptySet(),
    val from: LocalDate? = null,
    val toInclusive: LocalDate? = null,
    val source: DataSource = DataSource.ALL,
) {
    fun apply(rows: List<WorkoutRow>, zone: ZoneId): List<WorkoutRow> = rows.filter { w ->
        val d = WorkoutMath.dateOf(w, zone)
        (sports.isEmpty() || w.type in sports) && (from == null || d >= from) && (toInclusive == null || d <= toInclusive) &&
            (source == DataSource.ALL || (source == DataSource.DEMO) == w.demo)
    }
}

class SportStats(
    val sport: SportType,
    val count: Int,
    val totalSec: Long,
    val avgSec: Long,
    val totalMeters: Long,
    val avgMeters: Long?,
    val avgHr: Int?,
    val avgPerf: Double?,
    val kcal: Int,
)

class PersonalBest(val title: String, val value: String, val date: LocalDate, val demo: Boolean)

object WorkoutStats {
    /** Per-sport statistics: count, total / average duration and distance, average heart rate and average pace/speed. */
    fun bySport(rows: List<WorkoutRow>): List<SportStats> = rows.groupBy { it.type }.map { (sport, l) ->
        val withDist = l.filter { (it.distanceMeters ?: 0) > 0 }
        val hr = l.mapNotNull { it.avgHr }
        val perfs = l.mapNotNull { WorkoutMath.perf(it) }
        SportStats(
            sport, l.size, l.sumOf { WorkoutMath.durationSec(it) }, l.sumOf { WorkoutMath.durationSec(it) } / l.size,
            withDist.sumOf { (it.distanceMeters ?: 0).toLong() }, withDist.takeIf { it.isNotEmpty() }?.let { w -> w.sumOf { (it.distanceMeters ?: 0).toLong() } / w.size },
            hr.takeIf { it.isNotEmpty() }?.average()?.roundToInt(), perfs.takeIf { it.isNotEmpty() }?.average(), l.sumOf { it.kcal ?: 0 },
        )
    }.sortedByDescending { it.count }

    /** Personal bests of one sport: longest, longest distance, fastest pace (or highest speed), most calories. */
    fun bests(rows: List<WorkoutRow>, sport: SportType, zone: ZoneId, units: UnitSystem): List<PersonalBest> {
        val l = rows.filter { it.type == sport }
        if (l.isEmpty()) return emptyList()
        val out = ArrayList<PersonalBest>()
        l.maxBy { WorkoutMath.durationSec(it) }.let { out += PersonalBest("Longest workout", formatClock(WorkoutMath.durationSec(it)), WorkoutMath.dateOf(it, zone), it.demo) }
        l.filter { (it.distanceMeters ?: 0) > 0 }.maxByOrNull { it.distanceMeters!! }?.let { w ->
            val (v, u) = formatDistance(w.distanceMeters!!, units)
            out += PersonalBest("Longest distance", "$v $u", WorkoutMath.dateOf(w, zone), w.demo)
        }
        val kind = WorkoutMath.kindOf(sport)
        l.mapNotNull { w -> WorkoutMath.perf(w)?.let { w to it } }.let { ps ->
            if (ps.isNotEmpty()) {
                val best = ps.reduce { a, b -> if (WorkoutMath.isBetter(kind, a.second, b.second)) a else b }
                out += PersonalBest(if (kind == PerfKind.SPEED_KMH) "Highest average speed" else "Fastest average pace", WorkoutMath.perfText(kind, best.second, units), WorkoutMath.dateOf(best.first, zone), best.first.demo)
            }
        }
        l.filter { (it.kcal ?: 0) > 0 }.maxByOrNull { it.kcal!! }?.let { out += PersonalBest("Most calories", "${it.kcal} kcal", WorkoutMath.dateOf(it, zone), it.demo) }
        return out
    }

    /** Average duration of workouts in the last [windowDays] days up to [today] versus the window before; null if either has none. */
    fun durationTrend(rows: List<WorkoutRow>, today: LocalDate, zone: ZoneId, windowDays: Int = 30): Trend? {
        fun avg(from: LocalDate, toExclusive: LocalDate) = rows.filter { WorkoutMath.dateOf(it, zone).let { d -> d >= from && d < toExclusive } }
            .map { WorkoutMath.durationSec(it).toDouble() }.takeIf { it.isNotEmpty() }?.average()
        val end = today.plusDays(1)
        val mid = end.minusDays(windowDays.toLong())
        return trendOf(avg(mid, end), avg(mid.minusDays(windowDays.toLong()), mid))
    }
}
