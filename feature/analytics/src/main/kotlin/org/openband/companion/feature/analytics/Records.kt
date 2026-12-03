package org.openband.companion.feature.analytics

import java.time.LocalDate
import java.time.ZoneId
import org.openband.companion.core.database.SportType
import org.openband.companion.core.database.UnitSystem
import org.openband.companion.feature.health.DayAgg
import org.openband.companion.feature.health.DayValue
import org.openband.companion.feature.health.SleepMath
import org.openband.companion.feature.health.SleepNight
import org.openband.companion.feature.health.WorkoutRow
import org.openband.companion.feature.health.formatClock
import org.openband.companion.feature.health.formatDuration
import org.openband.companion.feature.health.formatInt

/** One personal record with the date it was set. [demo] marks records that come from generated demo data. */
class RecordItem(val title: String, val value: String, val date: LocalDate, val demo: Boolean, val sport: SportType? = null, val note: String? = null)

object Records {
    /**
     * Personal records over whatever data is given: most steps in a day, longest sleep, lowest estimated resting
     * heart rate, longest workout and the fastest pace (highest speed) per sport. Missing data -> the record is
     * simply absent (never a 0).
     */
    fun compute(
        steps: List<DayAgg>,
        nights: List<SleepNight>,
        resting: List<DayValue>,
        workouts: List<WorkoutRow>,
        zone: ZoneId,
        units: UnitSystem,
        demo: Boolean,
        locale: java.util.Locale = java.util.Locale.getDefault(),
    ): List<RecordItem> {
        val out = ArrayList<RecordItem>()
        steps.maxByOrNull { it.total }?.let { out += RecordItem("Most steps in a day", formatInt(it.total, locale) + " steps", it.date, demo) }
        SleepMath.minutesByWakeDate(nights, zone).maxByOrNull { it.value }?.let { out += RecordItem("Longest sleep", formatDuration(it.value), it.key, demo) }
        resting.minByOrNull { it.value }?.let { out += RecordItem("Lowest resting heart rate", "${it.value.toInt()} bpm", it.date, demo, note = "Estimated: mean of that day's lowest 10% of readings") }
        workouts.maxByOrNull { WorkoutMath.durationSec(it) }?.let {
            out += RecordItem("Longest workout", formatClock(WorkoutMath.durationSec(it)), WorkoutMath.dateOf(it, zone), it.demo, it.type, it.type.label)
        }
        SportType.entries.forEach { sport ->
            val kind = WorkoutMath.kindOf(sport)
            val best = workouts.filter { it.type == sport }.mapNotNull { w -> WorkoutMath.perf(w)?.let { w to it } }
                .let { l -> if (l.isEmpty()) null else l.reduce { a, b -> if (WorkoutMath.isBetter(kind, a.second, b.second)) a else b } }
            if (best != null) {
                out += RecordItem(
                    if (kind == PerfKind.SPEED_KMH) "Highest average speed" else "Fastest average pace", WorkoutMath.perfText(kind, best.second, units),
                    WorkoutMath.dateOf(best.first, zone), best.first.demo, sport, sport.label,
                )
            }
        }
        return out
    }
}
