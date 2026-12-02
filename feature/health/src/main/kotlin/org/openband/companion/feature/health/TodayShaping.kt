package org.openband.companion.feature.health

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import kotlin.math.roundToInt
import org.openband.companion.core.database.SleepStage
import org.openband.companion.core.database.SportType
import org.openband.companion.core.database.StressLevel

/** Raw inputs for the Health (today) tab. */
class TodayInput(
    val stepsToday: MetricInput,
    val hrToday: MetricInput,
    val stressToday: MetricInput,
    /** Last 7 days including today. */
    val stepsWeek: MetricInput,
    val spo2Week: MetricInput,
    val nights: List<SleepNight>,
    val workouts: List<WorkoutRow>,
)

object TodayShaping {
    private const val MIN_MS = 60_000L

    fun shape(input: TodayInput, ctx: ShapeContext, demo: Boolean): HealthUi {
        val p = ctx.profile
        val today = ctx.today
        val steps = input.stepsToday.samples.sumOf { it.value.toLong() }
        val kcal = if (steps > 0) Shaping.kcalForDay(steps, today, ctx) else 0
        val active = Shaping.activeMinutes(steps)
        val rings = listOf(
            RingUi("Steps", formatInt(steps, ctx.locale), "of ${formatInt(p.stepGoal, ctx.locale)}", (steps.toFloat() / p.stepGoal), ColorRole.STEPS),
            RingUi("Calories", formatInt(kcal, ctx.locale), "of ${formatInt(p.calorieGoal, ctx.locale)} kcal", kcal.toFloat() / p.calorieGoal, ColorRole.CALORIES),
            RingUi("Active", "$active", "of ${p.activeMinutesGoal} min", active.toFloat() / p.activeMinutesGoal, ColorRole.ACTIVE),
        )

        // Heart rate
        val hrSamples = input.hrToday.samples
        val hrLatest = hrSamples.lastOrNull()
        val resting = Shaping.restingHr(hrSamples.map { it.value })
        val hourly = (0 until 24).map { h ->
            hrSamples.filter { Instant.ofEpochMilli(it.ms).atZone(ctx.zone).hour == h }.map { it.value }.takeIf { it.isNotEmpty() }?.average()?.toFloat()
        }
        val hr = CardUi(
            Metric.HEART_RATE, "Heart rate", hrLatest?.value?.toString() ?: "--", "bpm",
            if (hrLatest != null) "Resting ${resting ?: "--"} bpm" else "No readings yet", ColorRole.HEART, hourly,
        )

        // Sleep: most recent night (within the last 7 days)
        val lastNight = input.nights.maxByOrNull { it.endMs }
        val sleepSum = lastNight?.let { Shaping.summarize(it, p.sleepGoalMinutes) }
        val nightsByDay = input.nights.groupBy { Instant.ofEpochMilli(it.endMs).atZone(ctx.zone).toLocalDate() }
        val sleepSpark = (6 downTo 0).map { back -> nightsByDay[today.minusDays(back.toLong())]?.maxByOrNull { it.endMs - it.startMs }?.let { Shaping.summarize(it, p.sleepGoalMinutes).sleepMin.toFloat() } }
        val sleep = CardUi(
            Metric.SLEEP, "Sleep", sleepSum?.let { formatDuration(it.sleepMin) } ?: "--", null,
            sleepSum?.let { "Score ${it.score}" } ?: "No sleep recorded", ColorRole.SLEEP, sleepSpark, barSpark = true,
        )

        // SpO2
        val spo2Samples = input.spo2Week.samples
        val spo2Daily = input.spo2Week.dailyAggs(ctx.zone).associateBy { it.date }
        val spo2Latest = spo2Samples.maxByOrNull { it.ms }
        val spo2 = CardUi(
            Metric.SPO2, "Blood oxygen", spo2Latest?.value?.toString() ?: "--", "%",
            if (spo2Latest != null) "Latest · ${timeOf(spo2Latest.ms, ctx.zone)}" else "No readings yet", ColorRole.SPO2,
            (6 downTo 0).map { back -> spo2Daily[today.minusDays(back.toLong())]?.mean?.toFloat() },
        )

        // Stress
        val stressSamples = input.stressToday.samples
        val stressLatest = stressSamples.lastOrNull()
        val stress = CardUi(
            Metric.STRESS, "Stress", stressLatest?.value?.toString() ?: "--", null,
            stressLatest?.let { StressLevel.of(it.value).label } ?: "No readings yet", ColorRole.STRESS,
            stressSamples.map { it.value.toFloat() },
        )

        // Steps and calories
        val weekAggs = input.stepsWeek.dailyAggs(ctx.zone).associateBy { it.date }
        val days7 = (6 downTo 0).map { today.minusDays(it.toLong()) }
        val stepsCard = CardUi(
            Metric.STEPS, "Steps", formatInt(steps, ctx.locale), null,
            if (steps > 0) "${(steps * 100 / p.stepGoal)}% of goal" else "No steps yet", ColorRole.STEPS,
            days7.map { d -> weekAggs[d]?.total?.toFloat() }, barSpark = true,
        )
        val calCard = CardUi(
            Metric.CALORIES, "Calories", formatInt(kcal, ctx.locale), "kcal",
            "Estimated · goal ${formatInt(p.calorieGoal, ctx.locale)}", ColorRole.CALORIES,
            days7.map { d -> weekAggs[d]?.let { Shaping.kcalForDay(it.total, d, ctx).toFloat() } }, barSpark = true,
        )

        // Workouts this week (Monday..today)
        val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val weekStartMs = weekStart.atStartOfDay(ctx.zone).toInstant().toEpochMilli()
        val weekWorkouts = input.workouts.filter { it.startMs >= weekStartMs && it.startMs <= ctx.nowMs }
        val totalMin = weekWorkouts.sumOf { ((it.endMs - it.startMs) / MIN_MS).toInt() }
        val perDay = (0 until 7).map { i ->
            val d = weekStart.plusDays(i.toLong())
            weekWorkouts.filter { Instant.ofEpochMilli(it.startMs).atZone(ctx.zone).toLocalDate() == d }.sumOf { ((it.endMs - it.startMs) / MIN_MS).toInt() }.toFloat()
        }
        val workoutCard = CardUi(
            null, "Workouts", weekWorkouts.size.toString(), if (weekWorkouts.size == 1) "this week" else "this week",
            if (weekWorkouts.isEmpty()) "None yet" else formatDuration(totalMin) + " total", ColorRole.WORKOUT, perDay, barSpark = true,
        )

        val hasData = steps > 0 || hrSamples.isNotEmpty() || input.nights.isNotEmpty() || input.workouts.isNotEmpty() || stressSamples.isNotEmpty() || spo2Samples.isNotEmpty()
        val hour = minutesOfDay(ctx.nowMs, ctx.zone) / 60
        val greeting = when { hour < 5 -> "Good night"; hour < 12 -> "Good morning"; hour < 18 -> "Good afternoon"; else -> "Good evening" }
        return HealthUi(
            dateLabel = today.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", ctx.locale)),
            greeting = if (p.nickname.isNotBlank()) "$greeting, ${p.nickname}" else greeting,
            rings = rings,
            cards = listOf(hr, sleep, spo2, stress, stepsCard, calCard, workoutCard),
            demo = demo, hasAnyData = hasData,
        )
    }
}

// ---------- Workouts ----------

data class WorkoutItemUi(val id: Long, val sport: SportType, val title: String, val whenText: String, val duration: String, val detail: String)

data class MonthGroupUi(val title: String, val items: List<WorkoutItemUi>)

data class WorkoutListUi(val weekCount: Int, val weekDuration: String, val weekKcal: Int, val groups: List<MonthGroupUi>)

data class TileUi(val label: String, val value: String, val unit: String?)

data class WorkoutDetailUi(
    val sport: SportType,
    val title: String,
    val whenText: String,
    val tiles: List<TileUi>,
    val hr: ChartUi.Line?,
    val hrRows: List<RowUi>,
    val zones: DistributionUi?,
)

object WorkoutShaping {
    private const val MIN_MS = 60_000L

    fun list(rows: List<WorkoutRow>, ctx: ShapeContext): WorkoutListUi {
        val today = ctx.today
        val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).atStartOfDay(ctx.zone).toInstant().toEpochMilli()
        val week = rows.filter { it.startMs >= weekStart && it.startMs <= ctx.nowMs }
        val monthFmt = DateTimeFormatter.ofPattern("MMMM yyyy", ctx.locale)
        val groups = rows.sortedByDescending { it.startMs }.groupBy { Instant.ofEpochMilli(it.startMs).atZone(ctx.zone).toLocalDate().withDayOfMonth(1) }
            .map { (m, l) -> MonthGroupUi(m.format(monthFmt), l.map { item(it, ctx) }) }
        return WorkoutListUi(week.size, formatDuration(week.sumOf { ((it.endMs - it.startMs) / MIN_MS).toInt() }), week.sumOf { it.kcal ?: 0 }, groups)
    }

    private fun whenText(w: WorkoutRow, ctx: ShapeContext): String {
        val d = Instant.ofEpochMilli(w.startMs).atZone(ctx.zone).toLocalDate()
        val day = when (d) { ctx.today -> "Today"; ctx.today.minusDays(1) -> "Yesterday"; else -> d.format(DateTimeFormatter.ofPattern("EEE, d MMM", ctx.locale)) }
        return "$day · ${timeOf(w.startMs, ctx.zone)}"
    }

    fun item(w: WorkoutRow, ctx: ShapeContext): WorkoutItemUi {
        val minutes = ((w.endMs - w.startMs) / MIN_MS).toInt()
        val parts = ArrayList<String>()
        w.distanceMeters?.let { formatDistance(it, ctx.units).let { (v, u) -> parts += "$v $u" } }
        w.kcal?.let { parts += "${formatInt(it, ctx.locale)} kcal" }
        return WorkoutItemUi(w.id, w.type, w.type.label, whenText(w, ctx), formatDuration(minutes), parts.joinToString(" · "))
    }

    fun detail(w: WorkoutRow, hr: List<TimedValue>, ctx: ShapeContext): WorkoutDetailUi {
        val seconds = (w.endMs - w.startMs) / 1000
        val tiles = ArrayList<TileUi>()
        tiles += TileUi("Duration", formatClock(seconds), null)
        w.distanceMeters?.takeIf { it > 0 }?.let { m ->
            val (v, u) = formatDistance(m, ctx.units)
            tiles += TileUi("Distance", v, u)
            val secPerKm = seconds / (m / 1000.0)
            when (w.type) {
                SportType.RUNNING, SportType.WALKING -> tiles += TileUi("Avg pace", formatPace(secPerKm, ctx.units).substringBefore(" /"), "/" + (if (ctx.units == org.openband.companion.core.database.UnitSystem.METRIC) "km" else "mi"))
                SportType.SWIMMING -> tiles += TileUi("Avg pace", "%d:%02d".format((seconds / (m / 100.0)).toInt() / 60, (seconds / (m / 100.0)).toInt() % 60), "/100 m")
                else -> {
                    val kmh = m / 1000.0 / (seconds / 3600.0)
                    val (sv, su) = if (ctx.units == org.openband.companion.core.database.UnitSystem.METRIC) "%.1f".format(kmh) to "km/h" else "%.1f".format(kmh / 1.609344) to "mph"
                    tiles += TileUi("Avg speed", sv, su)
                }
            }
        }
        w.kcal?.let { tiles += TileUi("Calories", formatInt(it, ctx.locale), "kcal") }
        val vals = hr.map { it.value }
        if (vals.isNotEmpty()) tiles += TileUi("Avg heart rate", vals.average().roundToInt().toString(), "bpm")
        val totalMin = (w.endMs - w.startMs) / MIN_MS.toFloat()
        val line = if (hr.isEmpty()) null else ChartUi.Line(
            hr.map { LinePointOf((it.ms - w.startMs) / MIN_MS.toFloat(), it.value.toFloat()) },
            0f, totalMin,
            generateSequence(0) { it + stepFor(totalMin) }.takeWhile { it <= totalMin }.map { org.openband.companion.core.designsystem.AxisLabel(it.toFloat(), "$it min") }.toList(),
            gap = 10f, yMin = 60f, yMax = 160f,
        )
        val zones = hr.takeIf { it.isNotEmpty() }?.let { s ->
            val z = Shaping.zones(s, ctx.profile.age)
            val tot = z.minutes.sum().coerceAtLeast(1)
            val roles = listOf(ColorRole.ZONE1, ColorRole.ZONE2, ColorRole.ZONE3, ColorRole.ZONE4, ColorRole.ZONE5)
            DistributionUi("Time in zones (max ${z.maxHr} bpm)", z.minutes.mapIndexed { i, m -> PartUi(Shaping.Zones.NAMES[i], m.toFloat() / tot, roles[i], formatDuration(m)) })
        }
        return WorkoutDetailUi(
            w.type, w.type.label, whenText(w, ctx) + " – " + timeOf(w.endMs, ctx.zone), tiles, line,
            if (vals.isEmpty()) emptyList() else listOf(
                RowUi("Average", "${vals.average().roundToInt()} bpm", ColorRole.HEART),
                RowUi("Maximum", "${vals.max()} bpm"),
                RowUi("Minimum", "${vals.min()} bpm"),
            ),
            zones,
        )
    }

    private fun stepFor(totalMin: Float) = when { totalMin <= 30 -> 10; totalMin <= 60 -> 15; else -> 20 }
}

private fun LinePointOf(x: Float, y: Float) = org.openband.companion.core.designsystem.LinePoint(x, y)
