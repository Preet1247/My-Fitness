package org.openband.companion.feature.health

import java.time.Instant
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import org.openband.companion.core.database.SleepStage
import org.openband.companion.core.database.StressLevel
import org.openband.companion.core.designsystem.AxisLabel
import org.openband.companion.core.designsystem.BarPoint
import org.openband.companion.core.designsystem.LaneSegment
import org.openband.companion.core.designsystem.LinePoint
import org.openband.companion.core.designsystem.RangePoint
import org.openband.companion.core.designsystem.RefLine
import org.openband.companion.core.designsystem.StackedBarPoint

private const val MIN_MS = 60_000L
private const val HOUR_MS = 3_600_000L

/** Pure functions that turn stored samples into chart-ready models. No Android, no Compose. */
object Shaping {

    // ---------- shared helpers ----------

    internal fun strideMeters(heightCm: Int) = heightCm * 0.415 / 100.0

    internal fun distanceMeters(steps: Long, heightCm: Int) = (steps * strideMeters(heightCm)).roundToInt()

    /** Active minutes estimate: steps / ~100 steps per minute of purposeful movement. ESTIMATE. */
    internal fun activeMinutes(steps: Long) = (steps / 100).toInt().coerceIn(0, 24 * 60)

    /** Resting rate estimate: mean of the lowest 10% of samples (at least 3). INFERRED, not a clinical value. */
    fun restingHr(values: List<Int>): Int? {
        if (values.size < 3) return null
        val sorted = values.sorted()
        val n = max(3, sorted.size / 10)
        return sorted.take(n).average().roundToInt()
    }

    internal fun fractionOfDayElapsed(date: LocalDate, ctx: ShapeContext): Double = when {
        date < ctx.today -> 1.0
        date > ctx.today -> 0.0
        else -> minutesOfDay(ctx.nowMs, ctx.zone) / 1440.0
    }

    internal fun kcalForDay(steps: Long, date: LocalDate, ctx: ShapeContext): Int =
        (ctx.profile.basalKcalPerDay * fractionOfDayElapsed(date, ctx) + steps * ctx.profile.kcalPerStep).roundToInt()

    private fun xLabelsHours(): List<AxisLabel> = listOf(0, 6, 12, 18).map { AxisLabel(it * 60f, clockLabel(it * 60)) } + AxisLabel(1440f, "24:00")

    /** Labels/ids for a bucket list over [sel]. Returns (labelOrNull, title) per bucket. */
    private fun bucketTitles(sel: PeriodSelection, ctx: ShapeContext): List<Pair<String?, String>> = when (sel.period) {
        Period.DAY -> (0 until 24).map { h -> (if (h % 6 == 0) "%02d".format(h) else null) to "%02d:00 – %02d:00".format(h, (h + 1) % 24) }
        Period.WEEK -> sel.range.days.map { shortDay(it.dayOfWeek, ctx.locale) to "${shortDay(it.dayOfWeek, ctx.locale)} ${it.dayOfMonth} ${monthShort(it.monthValue, ctx.locale)}" }
        Period.MONTH -> sel.range.days.map { d -> (if ((d.dayOfMonth - 1) % 7 == 0) d.dayOfMonth.toString() else null) to "${d.dayOfMonth} ${monthShort(d.monthValue, ctx.locale)}" }
        Period.YEAR -> (1..12).map { m -> monthShort(m, ctx.locale).take(3) to "${monthShort(m, ctx.locale)} ${sel.anchor.year}" }
    }

    private fun base(metric: Metric, sel: PeriodSelection, ctx: ShapeContext) = Triple(
        rangeLabel(sel, ctx.today, ctx.locale), sel.canGoNext(ctx.today), sel.range,
    )

    /** Groups day aggregates by month for the year view. Returns 12 slots (null = no data). */
    private fun <T> byMonth(aggs: List<DayAgg>, f: (List<DayAgg>) -> T): List<T?> =
        (1..12).map { m -> aggs.filter { it.date.monthValue == m }.takeIf { it.isNotEmpty() }?.let(f) }

    // ---------- steps & calories ----------

    fun activity(metric: Metric, sel: PeriodSelection, input: MetricInput, ctx: ShapeContext): DetailUi {
        require(metric == Metric.STEPS || metric == Metric.CALORIES)
        val calories = metric == Metric.CALORIES
        val (label, canNext, range) = base(metric, sel, ctx)
        val p = ctx.profile
        val titles = bucketTitles(sel, ctx)
        val unitWord = if (calories) "kcal" else "steps"
        val goal = if (calories) p.calorieGoal else p.stepGoal
        val bars: List<BarPoint>
        val rows: List<RowUi>
        val headline: Headline
        var hasData: Boolean
        val chartGoal: Float?

        if (sel.period == Period.DAY) {
            val hourly = LongArray(24)
            input.samples.forEach { hourly[Instant.ofEpochMilli(it.ms).atZone(ctx.zone).hour] += it.value.toLong() }
            val total = hourly.sum()
            hasData = total > 0
            val fracNow = fractionOfDayElapsed(sel.anchor, ctx)
            val basalPerHour = p.basalKcalPerDay / 24.0
            val nowHour = if (sel.anchor == ctx.today) minutesOfDay(ctx.nowMs, ctx.zone) / 60 else if (sel.anchor < ctx.today) 24 else -1
            val values = (0 until 24).map { h ->
                if (!hasData) 0f else if (calories) (if (h <= nowHour) (basalPerHour + hourly[h] * p.kcalPerStep).toFloat() else 0f) else hourly[h].toFloat()
            }
            bars = values.mapIndexed { h, v -> BarPoint(titles[h].first, v, titles[h].second, "${formatInt(v.roundToInt(), ctx.locale)} $unitWord") }
            val dayKcal = if (hasData) kcalForDay(total, sel.anchor, ctx) else 0
            chartGoal = null
            headline = if (calories) Headline(formatInt(dayKcal, ctx.locale), "kcal", "Estimated burn") else Headline(formatInt(total, ctx.locale), "steps", "Total steps", badge = if (hasData) "${(total * 100 / p.stepGoal)}% of goal" else null)
            val best = hourly.withIndex().maxByOrNull { it.value }?.takeIf { it.value > 0 }
            val (dist, du) = formatDistance(distanceMeters(total, p.heightCm), ctx.units)
            rows = if (calories) listOf(
                RowUi("Active (from steps)", "${formatInt((total * p.kcalPerStep).roundToInt(), ctx.locale)} kcal", ColorRole.CALORIES),
                RowUi("Resting (basal)", "${formatInt((p.basalKcalPerDay * fracNow).roundToInt(), ctx.locale)} kcal", ColorRole.NEUTRAL),
                RowUi("Daily goal", "${formatInt(p.calorieGoal, ctx.locale)} kcal"),
                RowUi("Goal progress", "${if (hasData) dayKcal * 100 / p.calorieGoal else 0}%"),
            ) else listOf(
                RowUi("Distance (estimated)", "$dist $du", ColorRole.STEPS),
                RowUi("Active time (estimated)", formatDuration(activeMinutes(total)), ColorRole.ACTIVE),
                RowUi("Calories from steps", "${formatInt((total * p.kcalPerStep).roundToInt(), ctx.locale)} kcal", ColorRole.CALORIES),
                RowUi("Most active hour", best?.let { "%02d:00 · %s".format(it.index, formatInt(it.value, ctx.locale)) } ?: "–"),
                RowUi("Daily goal", "${formatInt(p.stepGoal, ctx.locale)} steps"),
            )
        } else {
            val aggs = input.dailyAggs(ctx.zone).associateBy { it.date }
            fun dayValue(d: LocalDate): Long? = aggs[d]?.let { if (calories) kcalForDay(it.total, d, ctx).toLong() else it.total }
            val values: List<Float>
            val daysWithData: List<Pair<LocalDate, Long>>
            if (sel.period == Period.YEAR) {
                val all = aggs.values.toList()
                daysWithData = all.map { it.date to dayValue(it.date)!! }
                values = byMonth(all) { l -> l.map { dayValue(it.date)!! }.average().toFloat() }.map { it ?: 0f }
            } else {
                daysWithData = range.days.mapNotNull { d -> dayValue(d)?.let { d to it } }
                values = range.days.map { (dayValue(it) ?: 0L).toFloat() }
            }
            hasData = daysWithData.isNotEmpty()
            val avg = if (hasData) daysWithData.map { it.second }.average() else 0.0
            bars = values.mapIndexed { i, v ->
                val tv = if (sel.period == Period.YEAR) "${formatInt(v.roundToInt(), ctx.locale)} $unitWord / day" else "${formatInt(v.roundToInt(), ctx.locale)} $unitWord"
                BarPoint(titles[i].first, v, titles[i].second, tv)
            }
            chartGoal = if (sel.period == Period.YEAR) null else goal.toFloat()
            headline = Headline(formatInt(avg.roundToInt(), ctx.locale), "$unitWord / day", "Daily average")
            val totalSteps = range.days.sumOf { aggs[it]?.total ?: 0L }.let { if (sel.period == Period.YEAR) aggs.values.sumOf { a -> a.total } else it }
            val best = daysWithData.maxByOrNull { it.second }
            val reached = daysWithData.count { it.second >= goal }
            val (dist, du) = formatDistance(distanceMeters(totalSteps, p.heightCm), ctx.units)
            rows = if (calories) listOf(
                RowUi("Total", "${formatInt(daysWithData.sumOf { it.second }, ctx.locale)} kcal", ColorRole.CALORIES),
                RowUi("Highest day", best?.let { "${formatInt(it.second, ctx.locale)} kcal · ${it.first.dayOfMonth} ${monthShort(it.first.monthValue, ctx.locale)}" } ?: "–"),
                RowUi("Days at goal", "$reached of ${daysWithData.size}"),
                RowUi("Daily goal", "${formatInt(p.calorieGoal, ctx.locale)} kcal"),
            ) else listOf(
                RowUi("Total steps", formatInt(totalSteps, ctx.locale), ColorRole.STEPS),
                RowUi("Best day", best?.let { "${formatInt(it.second, ctx.locale)} · ${it.first.dayOfMonth} ${monthShort(it.first.monthValue, ctx.locale)}" } ?: "–"),
                RowUi("Days at goal", "$reached of ${daysWithData.size}"),
                RowUi("Distance (estimated)", "$dist $du", ColorRole.ACTIVE),
                RowUi("Active time / day (estimated)", formatDuration(if (hasData) activeMinutes(avg.toLong()) else 0), ColorRole.ACTIVE),
            )
        }
        val explainer = if (calories)
            "Calories are an estimate: resting energy from your profile (height, weight, age, sex) plus energy for the steps recorded. It is not a direct measurement and will differ from other devices."
        else
            "Steps are counted by the band's motion sensor. Distance and active time are estimates based on your height and typical walking cadence."
        return DetailUi(
            metric, sel, label, canNext, headline,
            ChartUi.Bars(bars, chartGoal, yFormat = YFormat.PLAIN),
            null, rows, if (calories) "About these numbers" else "About steps", explainer, hasData,
        )
    }

    // ---------- heart rate ----------

    class Zones(val maxHr: Int, val minutes: IntArray) {
        companion object { val NAMES = listOf("Resting", "Warm-up", "Fat burn", "Aerobic", "Peak") }
    }

    fun zones(values: List<TimedValue>, age: Int): Zones {
        val maxHr = (220 - age).coerceIn(120, 210)
        val sorted = values.sortedBy { it.ms }
        val diffs = sorted.zipWithNext { a, b -> ((b.ms - a.ms) / MIN_MS).toInt() }.filter { it in 1..15 }.sorted()
        val interval = if (diffs.isEmpty()) 5 else diffs[diffs.size / 2]
        val mins = IntArray(5)
        sorted.forEach { s ->
            val f = s.value.toDouble() / maxHr
            val z = when { f < 0.5 -> 0; f < 0.6 -> 1; f < 0.7 -> 2; f < 0.8 -> 3; else -> 4 }
            mins[z] += interval
        }
        return Zones(maxHr, mins)
    }

    private val zoneRoles = listOf(ColorRole.ZONE1, ColorRole.ZONE2, ColorRole.ZONE3, ColorRole.ZONE4, ColorRole.ZONE5)

    fun heartRate(sel: PeriodSelection, input: MetricInput, ctx: ShapeContext): DetailUi {
        val (label, canNext, range) = base(Metric.HEART_RATE, sel, ctx)
        val titles = bucketTitles(sel, ctx)
        val samples = input.samples
        val explainer = "Heart rate is measured optically at the wrist and sampled periodically. Resting rate is estimated from your lowest readings. Zones use a maximum of 220 minus your age, which is only a rough guide."
        val distribution = samples.takeIf { it.isNotEmpty() }?.let { s ->
            val z = zones(s, ctx.profile.age)
            val total = z.minutes.sum().coerceAtLeast(1)
            DistributionUi(
                "Time in zones (max ${z.maxHr} bpm)",
                z.minutes.mapIndexed { i, m -> PartUi(Zones.NAMES[i], m.toFloat() / total, zoneRoles[i], formatDuration(m)) },
            )
        }
        if (sel.period == Period.DAY) {
            val pts = samples.map { LinePoint((it.ms - range.startMs(ctx.zone)) / MIN_MS.toFloat(), it.value.toFloat()) }
            val vals = samples.map { it.value }
            val avg = vals.takeIf { it.isNotEmpty() }?.average()
            val resting = restingHr(vals)
            val last = samples.lastOrNull()
            return DetailUi(
                Metric.HEART_RATE, sel, label, canNext,
                Headline(avg?.roundToInt()?.toString() ?: "--", "bpm", "Average", badge = resting?.let { "Resting $it" }),
                ChartUi.Line(
                    pts, 0f, 1440f, xLabelsHours(), gap = 20f,
                    refLines = if (avg != null) listOf(RefLine(avg.toFloat(), "Avg ${avg.roundToInt()}")) else emptyList(),
                    yMin = 40f, yMax = 120f,
                ),
                distribution,
                listOf(
                    RowUi("Resting (estimated)", resting?.let { "$it bpm" } ?: "–", ColorRole.HEART),
                    RowUi("Lowest", vals.minOrNull()?.let { "$it bpm" } ?: "–"),
                    RowUi("Highest", vals.maxOrNull()?.let { "$it bpm" } ?: "–"),
                    RowUi("Latest", last?.let { "${it.value} bpm · ${timeOf(it.ms, ctx.zone)}" } ?: "–"),
                    RowUi("Readings", vals.size.toString()),
                ),
                "About heart rate", explainer, vals.isNotEmpty(),
            )
        }
        val aggs = input.dailyAggs(ctx.zone)
        val items: List<RangePoint>
        if (sel.period == Period.YEAR) {
            val m = byMonth(aggs) { l -> Triple(l.minOf { it.min }, l.maxOf { it.max }, l.sumOf { it.mean * it.count } / l.sumOf { it.count }) }
            items = m.mapIndexed { i, t ->
                if (t == null) RangePoint(titles[i].first, 0f, 0f, null, titles[i].second, "", hasData = false)
                else RangePoint(titles[i].first, t.first.toFloat(), t.second.toFloat(), t.third.toFloat(), titles[i].second, "${t.first}–${t.second} bpm · avg ${t.third.roundToInt()}")
            }
        } else {
            val byDay = aggs.associateBy { it.date }
            items = range.days.mapIndexed { i, d ->
                val a = byDay[d]
                if (a == null) RangePoint(titles[i].first, 0f, 0f, null, titles[i].second, "", hasData = false)
                else RangePoint(titles[i].first, a.min.toFloat(), a.max.toFloat(), a.mean.toFloat(), titles[i].second, "${a.min}–${a.max} bpm · avg ${a.mean.roundToInt()}")
            }
        }
        val allVals = samples.map { it.value }
        val avg = if (aggs.isNotEmpty()) aggs.sumOf { it.mean * it.count } / aggs.sumOf { it.count } else null
        val restingPerDay = samples.groupBy { Instant.ofEpochMilli(it.ms).atZone(ctx.zone).toLocalDate() }.mapNotNull { (_, l) -> restingHr(l.map { it.value }) }
        val resting = restingPerDay.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
        return DetailUi(
            Metric.HEART_RATE, sel, label, canNext,
            Headline(resting?.toString() ?: avg?.roundToInt()?.toString() ?: "--", "bpm", if (resting != null) "Average resting" else "Average"),
            ChartUi.Ranges(items),
            distribution,
            listOf(
                RowUi("Average", avg?.let { "${it.roundToInt()} bpm" } ?: "–", ColorRole.HEART),
                RowUi("Average resting (estimated)", resting?.let { "$it bpm" } ?: "–"),
                RowUi("Lowest", aggs.minOfOrNull { it.min }?.let { "$it bpm" } ?: "–"),
                RowUi("Highest", aggs.maxOfOrNull { it.max }?.let { "$it bpm" } ?: "–"),
                RowUi("Days with data", aggs.size.toString()),
            ),
            "About heart rate", explainer, aggs.isNotEmpty(),
        )
    }

    // ---------- SpO2 ----------

    fun spo2(sel: PeriodSelection, input: MetricInput, ctx: ShapeContext): DetailUi {
        val (label, canNext, range) = base(Metric.SPO2, sel, ctx)
        val titles = bucketTitles(sel, ctx)
        val explainer = "Blood oxygen (SpO2) is an optical estimate from the band, usually taken at rest or during sleep. It is not a medical device. If you are worried about a reading, speak to a health professional."
        if (sel.period == Period.DAY) {
            val s = input.samples
            val mins = s.map { (it.ms - range.startMs(ctx.zone)) / MIN_MS.toFloat() }
            val xMin = mins.minOrNull()?.let { (kotlin.math.floor((it - 30f) / 60f) * 60f).coerceAtLeast(0f) } ?: 0f
            val xMax = mins.maxOrNull()?.let { (kotlin.math.ceil((it + 30f) / 60f) * 60f).coerceAtMost(1440f).coerceAtLeast(xMin + 120f) } ?: 1440f
            val step = if (xMax - xMin > 600f) 240 else 120
            val labels = generateSequence((kotlin.math.ceil(xMin / step) * step).toInt()) { it + step }.takeWhile { it <= xMax }.map { AxisLabel(it.toFloat(), clockLabel(it)) }.toList()
            val v = s.map { it.value }
            val last = s.lastOrNull()
            return DetailUi(
                Metric.SPO2, sel, label, canNext,
                Headline(v.takeIf { it.isNotEmpty() }?.average()?.roundToInt()?.toString() ?: "--", "%", "Average"),
                ChartUi.Line(
                    s.mapIndexed { i, x -> LinePoint(mins[i], x.value.toFloat()) }, xMin, xMax, labels, gap = Float.MAX_VALUE,
                    yMin = 90f, yMax = 100f, showDots = true, yFormat = YFormat.PERCENT,
                ),
                null,
                listOf(
                    RowUi("Average", v.takeIf { it.isNotEmpty() }?.average()?.roundToInt()?.let { "$it%" } ?: "–", ColorRole.SPO2),
                    RowUi("Lowest", v.minOrNull()?.let { "$it%" } ?: "–"),
                    RowUi("Highest", v.maxOrNull()?.let { "$it%" } ?: "–"),
                    RowUi("Latest", last?.let { "${it.value}% · ${timeOf(it.ms, ctx.zone)}" } ?: "–"),
                    RowUi("Readings", v.size.toString()),
                ),
                "About blood oxygen", explainer, v.isNotEmpty(),
            )
        }
        val aggs = input.dailyAggs(ctx.zone)
        val items: List<RangePoint> = if (sel.period == Period.YEAR) {
            byMonth(aggs) { l -> Triple(l.minOf { it.min }, l.maxOf { it.max }, l.sumOf { it.mean * it.count } / l.sumOf { it.count }) }.mapIndexed { i, t ->
                if (t == null) RangePoint(titles[i].first, 0f, 0f, null, titles[i].second, "", hasData = false)
                else RangePoint(titles[i].first, t.first.toFloat(), t.second.toFloat(), t.third.toFloat(), titles[i].second, "${t.first}–${t.second}% · avg ${t.third.roundToInt()}%")
            }
        } else {
            val byDay = aggs.associateBy { it.date }
            range.days.mapIndexed { i, d ->
                val a = byDay[d]
                if (a == null) RangePoint(titles[i].first, 0f, 0f, null, titles[i].second, "", hasData = false)
                else RangePoint(titles[i].first, a.min.toFloat(), a.max.toFloat(), a.mean.toFloat(), titles[i].second, "${a.min}–${a.max}% · avg ${a.mean.roundToInt()}%")
            }
        }
        val avg = if (aggs.isNotEmpty()) aggs.sumOf { it.mean * it.count } / aggs.sumOf { it.count } else null
        return DetailUi(
            Metric.SPO2, sel, label, canNext,
            Headline(avg?.roundToInt()?.toString() ?: "--", "%", "Average"),
            ChartUi.Ranges(items, YFormat.PERCENT),
            null,
            listOf(
                RowUi("Average", avg?.let { "${it.roundToInt()}%" } ?: "–", ColorRole.SPO2),
                RowUi("Lowest", aggs.minOfOrNull { it.min }?.let { "$it%" } ?: "–"),
                RowUi("Highest", aggs.maxOfOrNull { it.max }?.let { "$it%" } ?: "–"),
                RowUi("Readings", aggs.sumOf { it.count }.toString()),
            ),
            "About blood oxygen", explainer, aggs.isNotEmpty(),
        )
    }

    // ---------- stress ----------

    private val levelRoles = listOf(ColorRole.RELAXED, ColorRole.NORMAL, ColorRole.MEDIUM, ColorRole.HIGH)

    fun stressDistribution(values: List<Int>, intervalMin: Int): DistributionUi? {
        if (values.isEmpty()) return null
        val counts = StressLevel.entries.map { lvl -> values.count { StressLevel.of(it) == lvl } }
        val total = values.size
        return DistributionUi(
            "Time by level",
            StressLevel.entries.mapIndexed { i, lvl -> PartUi(lvl.label, counts[i].toFloat() / total, levelRoles[i], if (intervalMin > 0) formatDuration(counts[i] * intervalMin) else "${counts[i] * 100 / total}%") },
        )
    }

    fun stress(sel: PeriodSelection, input: MetricInput, ctx: ShapeContext): DetailUi {
        val (label, canNext, range) = base(Metric.STRESS, sel, ctx)
        val titles = bucketTitles(sel, ctx)
        val explainer = "Stress is estimated from heart-rate variability while you are at rest. Scores run from 1 to 100 and are grouped into relaxed, normal, medium and high. It is a wellness indicator, not a medical measurement."
        fun levelOf(v: Double) = StressLevel.of(v.roundToInt())
        if (sel.period == Period.DAY) {
            val slots = arrayOfNulls<Int>(48)
            val startMs = range.startMs(ctx.zone)
            input.samples.forEach { s -> val i = ((s.ms - startMs) / (30 * MIN_MS)).toInt(); if (i in 0..47) slots[i] = s.value }
            val v = input.samples.map { it.value }
            val bars = (0 until 48).map { i ->
                val value = slots[i]
                val t = "%02d:%02d".format(i / 2, (i % 2) * 30)
                BarPoint(if (i % 12 == 0) "%02d".format(i / 2) else null, (value ?: 0).toFloat(), t, value?.let { "$it · ${StressLevel.of(it).label}" } ?: "–", colorIndex = value?.let { StressLevel.of(it).ordinal })
            }
            val avg = v.takeIf { it.isNotEmpty() }?.average()
            val last = input.samples.lastOrNull()
            return DetailUi(
                Metric.STRESS, sel, label, canNext,
                Headline(avg?.roundToInt()?.toString() ?: "--", null, "Average", badge = avg?.let { levelOf(it).label }),
                ChartUi.Bars(bars, colorRoles = levelRoles),
                stressDistribution(v, 30),
                listOf(
                    RowUi("Average", avg?.let { "${it.roundToInt()} · ${levelOf(it).label}" } ?: "–", ColorRole.STRESS),
                    RowUi("Highest", v.maxOrNull()?.toString() ?: "–"),
                    RowUi("Lowest", v.minOrNull()?.toString() ?: "–"),
                    RowUi("Latest", last?.let { "${it.value} · ${timeOf(it.ms, ctx.zone)}" } ?: "–"),
                    RowUi("Readings", v.size.toString()),
                ),
                "About stress", explainer, v.isNotEmpty(),
            )
        }
        val aggs = input.dailyAggs(ctx.zone)
        val bars: List<BarPoint> = if (sel.period == Period.YEAR) {
            byMonth(aggs) { l -> l.sumOf { it.mean * it.count } / l.sumOf { it.count } }.mapIndexed { i, a ->
                BarPoint(titles[i].first, (a ?: 0.0).toFloat(), titles[i].second, a?.let { "avg ${it.roundToInt()} · ${levelOf(it).label}" } ?: "–", colorIndex = a?.let { levelOf(it).ordinal })
            }
        } else {
            val byDay = aggs.associateBy { it.date }
            range.days.mapIndexed { i, d ->
                val a = byDay[d]?.mean
                BarPoint(titles[i].first, (a ?: 0.0).toFloat(), titles[i].second, a?.let { "avg ${it.roundToInt()} · ${levelOf(it).label}" } ?: "–", colorIndex = a?.let { levelOf(it).ordinal })
            }
        }
        val avg = if (aggs.isNotEmpty()) aggs.sumOf { it.mean * it.count } / aggs.sumOf { it.count } else null
        return DetailUi(
            Metric.STRESS, sel, label, canNext,
            Headline(avg?.roundToInt()?.toString() ?: "--", null, "Average", badge = avg?.let { levelOf(it).label }),
            ChartUi.Bars(bars, colorRoles = levelRoles),
            stressDistribution(input.samples.map { it.value }, 30),
            listOf(
                RowUi("Average", avg?.let { "${it.roundToInt()} · ${levelOf(it).label}" } ?: "–", ColorRole.STRESS),
                RowUi("Highest reading", aggs.maxOfOrNull { it.max }?.toString() ?: "–"),
                RowUi("Lowest reading", aggs.minOfOrNull { it.min }?.toString() ?: "–"),
                RowUi("Days with data", aggs.size.toString()),
            ),
            "About stress", explainer, aggs.isNotEmpty(),
        )
    }

    // ---------- sleep ----------

    class SleepSummary(
        val inBedMin: Int, val sleepMin: Int, val stageMin: Map<SleepStage, Int>, val score: Int,
    )

    fun summarize(night: SleepNight, goalMinutes: Int): SleepSummary {
        val stage = SleepStage.entries.associateWith { st -> night.segments.filter { it.stage == st }.sumOf { ((it.endMs - it.startMs) / MIN_MS).toInt() } }
        val inBed = ((night.endMs - night.startMs) / MIN_MS).toInt()
        val sleep = inBed - (stage[SleepStage.AWAKE] ?: 0)
        return SleepSummary(inBed, sleep, stage, sleepScore(sleep, inBed, stage[SleepStage.DEEP] ?: 0, stage[SleepStage.REM] ?: 0, stage[SleepStage.AWAKE] ?: 0, goalMinutes))
    }

    /**
     * OpenBand's own transparent score (0-100), NOT the band's: 50 duration vs goal, 20 deep share (13-23% ideal),
     * 15 REM share (18-28% ideal), 15 low time awake (<= 5%).
     */
    fun sleepScore(sleepMin: Int, inBedMin: Int, deep: Int, rem: Int, awake: Int, goalMinutes: Int): Int {
        if (inBedMin <= 0) return 0
        fun band(pct: Double, lo: Double, hi: Double, width: Double, pts: Double) =
            if (pct in lo..hi) pts else pts * max(0.0, 1.0 - (if (pct < lo) lo - pct else pct - hi) / width)
        val dur = min(sleepMin.toDouble() / goalMinutes, 1.0) * 50
        val d = band(deep * 100.0 / inBedMin, 13.0, 23.0, 13.0, 20.0)
        val r = band(rem * 100.0 / inBedMin, 18.0, 28.0, 18.0, 15.0)
        val a = 15 * max(0.0, 1.0 - max(0.0, awake * 100.0 / inBedMin - 5.0) / 15.0)
        return (dur + d + r + a).roundToInt().coerceIn(0, 100)
    }

    private val stageLane = mapOf(SleepStage.AWAKE to 0, SleepStage.REM to 1, SleepStage.LIGHT to 2, SleepStage.DEEP to 3)
    private val stageRole = mapOf(SleepStage.AWAKE to ColorRole.AWAKE, SleepStage.REM to ColorRole.REM, SleepStage.LIGHT to ColorRole.LIGHT, SleepStage.DEEP to ColorRole.DEEP)
    private val stageName = mapOf(SleepStage.AWAKE to "Awake", SleepStage.REM to "REM", SleepStage.LIGHT to "Light", SleepStage.DEEP to "Deep")

    fun sleep(sel: PeriodSelection, nights: List<SleepNight>, ctx: ShapeContext): DetailUi {
        val (label, canNext, range) = base(Metric.SLEEP, sel, ctx)
        val titles = bucketTitles(sel, ctx)
        val goal = ctx.profile.sleepGoalMinutes
        val explainer = "Sleep stages are estimated from movement and heart rate. The score is OpenBand's own simple summary of duration, deep and REM share and time awake; it is a guide, not a diagnosis."
        if (sel.period == Period.DAY) {
            val main = nights.maxByOrNull { it.endMs - it.startMs }
                ?: return DetailUi(Metric.SLEEP, sel, label, canNext, Headline("--", null, "Total sleep"), ChartUi.Hypnogram(emptyList(), 0f, 1f, emptyList()), null, emptyList(), "About sleep", explainer, false)
            val sum = summarize(main, goal)
            val xMax = sum.inBedMin.toFloat()
            val stepH = if (sum.inBedMin > 420) 2 else 1
            val startLocal = Instant.ofEpochMilli(main.startMs).atZone(ctx.zone)
            var tick = startLocal.truncatedTo(java.time.temporal.ChronoUnit.HOURS).plusHours(1)
            val labels = ArrayList<AxisLabel>()
            while (tick.toInstant().toEpochMilli() < main.endMs) {
                if (tick.hour % stepH == 0) labels += AxisLabel((tick.toInstant().toEpochMilli() - main.startMs) / MIN_MS.toFloat(), "%02d:00".format(tick.hour))
                tick = tick.plusHours(1)
            }
            val segs = main.segments.map { s ->
                val m = ((s.endMs - s.startMs) / MIN_MS).toInt()
                LaneSegment(
                    (s.startMs - main.startMs) / MIN_MS.toFloat(), (s.endMs - main.startMs) / MIN_MS.toFloat(), stageLane.getValue(s.stage),
                    "${stageName.getValue(s.stage)} · ${timeOf(s.startMs, ctx.zone)}–${timeOf(s.endMs, ctx.zone)}", formatDuration(m),
                )
            }
            fun pct(m: Int) = if (sum.inBedMin > 0) m * 100 / sum.inBedMin else 0
            val order = listOf(SleepStage.AWAKE, SleepStage.REM, SleepStage.LIGHT, SleepStage.DEEP)
            val dist = DistributionUi(
                "Sleep stages",
                order.map { st -> val m = sum.stageMin[st] ?: 0; PartUi(stageName.getValue(st), m.toFloat() / sum.inBedMin.coerceAtLeast(1), stageRole.getValue(st), "${pct(m)}%") },
            )
            return DetailUi(
                Metric.SLEEP, sel, label, canNext,
                Headline(formatDuration(sum.sleepMin), null, "Total sleep", badge = "Score ${sum.score}"),
                ChartUi.Hypnogram(segs, 0f, xMax, labels),
                dist,
                listOf(
                    RowUi("Bedtime", timeOf(main.startMs, ctx.zone)),
                    RowUi("Wake-up", timeOf(main.endMs, ctx.zone)),
                    RowUi("Time in bed", formatDuration(sum.inBedMin)),
                ) + order.map { st -> val m = sum.stageMin[st] ?: 0; RowUi(if (st == SleepStage.AWAKE) "Awake" else stageName.getValue(st) + (if (st == SleepStage.LIGHT || st == SleepStage.DEEP) " sleep" else " sleep"), "${formatDuration(m)} · ${pct(m)}%", stageRole.getValue(st)) },
                "About sleep", explainer, true,
            )
        }
        // Week / month / year: stacked bars per day (or month average).
        val perDay = nights.groupBy { Instant.ofEpochMilli(it.endMs).atZone(ctx.zone).toLocalDate() }.mapValues { (_, l) -> l.maxByOrNull { it.endMs - it.startMs }!! }
        val order = listOf(SleepStage.DEEP, SleepStage.LIGHT, SleepStage.REM, SleepStage.AWAKE)
        fun segmentsOf(sum: SleepSummary) = order.map { (sum.stageMin[it] ?: 0).toFloat() }
        val summaries = perDay.mapValues { summarize(it.value, goal) }
        val bars: List<StackedBarPoint> = if (sel.period == Period.YEAR) {
            (1..12).map { m ->
                val l = summaries.filterKeys { it.monthValue == m }.values
                if (l.isEmpty()) StackedBarPoint(titles[m - 1].first, order.map { 0f }, titles[m - 1].second, "–")
                else {
                    val avgStages = order.map { st -> l.map { it.stageMin[st] ?: 0 }.average().toFloat() }
                    StackedBarPoint(titles[m - 1].first, avgStages, titles[m - 1].second, "avg " + formatDuration(l.map { it.sleepMin }.average().roundToInt()))
                }
            }
        } else {
            range.days.mapIndexed { i, d ->
                val s = summaries[d]
                if (s == null) StackedBarPoint(titles[i].first, order.map { 0f }, titles[i].second, "–")
                else StackedBarPoint(titles[i].first, segmentsOf(s), titles[i].second, formatDuration(s.sleepMin) + " · score ${s.score}")
            }
        }
        val all = summaries.values.toList()
        val nightsList = perDay.values.toList()
        fun avgClock(f: (SleepNight) -> Long): String {
            val offs = nightsList.map { ((minutesOfDay(f(it), ctx.zone) - 720) % 1440 + 1440) % 1440 }
            return if (offs.isEmpty()) "–" else clockLabel(((offs.average().roundToInt() + 720) % 1440))
        }
        fun avgStage(st: SleepStage) = if (all.isEmpty()) "–" else formatDuration(all.map { it.stageMin[st] ?: 0 }.average().roundToInt())
        val avgSleep = all.takeIf { it.isNotEmpty() }?.map { it.sleepMin }?.average()?.roundToInt()
        val avgScore = all.takeIf { it.isNotEmpty() }?.map { it.score }?.average()?.roundToInt()
        return DetailUi(
            Metric.SLEEP, sel, label, canNext,
            Headline(avgSleep?.let { formatDuration(it) } ?: "--", null, "Average per night", badge = avgScore?.let { "Score $it" }),
            ChartUi.Stacked(bars, listOf(ColorRole.DEEP, ColorRole.LIGHT, ColorRole.REM, ColorRole.AWAKE), YFormat.HOURS, 120f),
            DistributionUi(
                "Average stages",
                listOf(SleepStage.AWAKE, SleepStage.REM, SleepStage.LIGHT, SleepStage.DEEP).let { ord ->
                    val tot = all.sumOf { it.inBedMin }.coerceAtLeast(1)
                    if (all.isEmpty()) emptyList() else ord.map { st -> val m = all.sumOf { it.stageMin[st] ?: 0 }; PartUi(stageName.getValue(st), m.toFloat() / tot, stageRole.getValue(st), "${m * 100 / tot}%") }
                },
            ).takeIf { it.parts.isNotEmpty() },
            listOf(
                RowUi("Average bedtime", avgClock { it.startMs }),
                RowUi("Average wake-up", avgClock { it.endMs }),
                RowUi("Average deep sleep", avgStage(SleepStage.DEEP), ColorRole.DEEP),
                RowUi("Average light sleep", avgStage(SleepStage.LIGHT), ColorRole.LIGHT),
                RowUi("Average REM sleep", avgStage(SleepStage.REM), ColorRole.REM),
                RowUi("Nights recorded", all.size.toString()),
            ),
            "About sleep", explainer, all.isNotEmpty(),
        )
    }
}
