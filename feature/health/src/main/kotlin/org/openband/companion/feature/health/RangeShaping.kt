package org.openband.companion.feature.health

import java.time.LocalDate
import kotlin.math.roundToInt
import org.openband.companion.core.database.SleepStage
import org.openband.companion.core.database.StressLevel
import org.openband.companion.core.database.UnitSystem
import org.openband.companion.core.designsystem.AxisLabel
import org.openband.companion.core.designsystem.BarPoint
import org.openband.companion.core.designsystem.CalendarCell
import org.openband.companion.core.designsystem.LinePoint
import org.openband.companion.core.designsystem.RangePoint
import org.openband.companion.core.designsystem.trendOf

/** Everything the multi-day shapers need; built by [detailUi] from repository flows. */
class RangeInput(
    val sel: PeriodSelection,
    val daily: List<DayAgg> = emptyList(),
    val prevDaily: List<DayAgg> = emptyList(),
    val hourly: HourlyProfile? = null,
    val resting: List<DayValue> = emptyList(),
    val prevResting: List<DayValue> = emptyList(),
    val nights: List<SleepNight> = emptyList(),
    val prevNights: List<SleepNight> = emptyList(),
    val demo: Boolean = false,
)

/**
 * Detail models for ranges (7/30/90 days, custom, and the Distance metric). Works from local-day aggregates so it
 * scales to long ranges; the charts scroll and zoom. Pure functions: no Android, no Compose, no clock.
 */
object RangeShaping {
    private val calendarLimitDays = 186

    // ---------- helpers ----------

    private fun shortLabel(d: LocalDate, n: Int, ctx: ShapeContext) =
        if (n <= 14) shortDay(d.dayOfWeek, ctx.locale) else "${d.dayOfMonth} ${monthShort(d.monthValue, ctx.locale)}"

    private fun dayTitle(d: LocalDate, ctx: ShapeContext, withYear: Boolean) =
        "${shortDay(d.dayOfWeek, ctx.locale)} ${d.dayOfMonth} ${monthShort(d.monthValue, ctx.locale)}" + if (withYear) " ${d.year}" else ""

    private fun trendCaption(sel: PeriodSelection) = when (sel.period) {
        Period.DAY -> "vs previous day"
        Period.WEEK -> "vs previous week"
        Period.MONTH -> "vs previous month"
        Period.YEAR -> "vs previous year"
        Period.RANGE -> "vs previous ${sel.range.dayCount} days"
    }

    private fun compareName(sel: PeriodSelection) = when (sel.period) {
        Period.DAY -> "Previous day"; Period.WEEK -> "Previous week"; Period.MONTH -> "Previous month"; Period.YEAR -> "Previous year"
        Period.RANGE -> "Previous ${sel.range.dayCount} days"
    }

    private fun prevDate(sel: PeriodSelection, i: Int): LocalDate? {
        val p = sel.previousRange()
        return p.start.plusDays(i.toLong()).takeIf { it < p.endExclusive }
    }

    private fun emptyUi(metric: Metric, sel: PeriodSelection, ctx: ShapeContext, reason: String, explainerTitle: String, explainer: String, demo: Boolean) = DetailUi(
        metric, sel, rangeLabel(sel, ctx.today, ctx.locale), sel.canGoNext(ctx.today),
        Headline("--", null, "No data"), ChartUi.Bars(emptyList()), null, emptyList(), explainerTitle, explainer, false,
        emptyReason = reason, demo = demo, compareLabel = compareName(sel),
    )

    private fun noData(metric: Metric) = when (metric) {
        Metric.SLEEP -> "No sleep was recorded in this period. Sleep appears here after your band has synced a night."
        Metric.HEART_RATE -> "No heart-rate readings were recorded in this period."
        Metric.SPO2 -> "No blood-oxygen readings were recorded in this period. Not every band measures it."
        Metric.STRESS -> "No stress readings were recorded in this period."
        else -> "No step data was recorded in this period."
    }

    private fun periodTrend(cur: List<Double>, prev: List<Double>, sel: PeriodSelection): TrendUi? =
        trendOf(cur.takeIf { it.isNotEmpty() }?.average(), prev.takeIf { it.isNotEmpty() }?.average())?.let { TrendUi(it, trendCaption(sel)) }

    // ---------- steps / distance / calories ----------

    fun activity(metric: Metric, inp: RangeInput, ctx: ShapeContext): DetailUi {
        require(metric == Metric.STEPS || metric == Metric.DISTANCE || metric == Metric.CALORIES)
        val sel = inp.sel
        val range = sel.range
        val n = range.dayCount
        val p = ctx.profile
        val imperial = ctx.units == UnitSystem.IMPERIAL
        val distUnit = if (imperial) "mi" else "km"
        val (explainer, expTitle) = when (metric) {
            Metric.DISTANCE -> Pair("Distance is estimated, not measured: steps multiplied by a stride length of ${(Shaping.strideMeters(p.heightCm) * 100).roundToInt()} cm (your height x 0.415). Workouts with GPS would be more accurate, but this band data has none yet.", "About estimated distance")
            Metric.CALORIES -> Pair("Calories are an estimate: basal energy from your profile (Mifflin-St Jeor) plus about ${"%.3f".format(p.kcalPerStep)} kcal per step. Not a medical value.", "About estimated calories")
            else -> Pair("Steps are counted by the band's accelerometer and stored per sample. Days without any recorded sample are shown as empty, not as zero.", "About steps")
        }
        if (inp.daily.isEmpty()) return emptyUi(metric, sel, ctx, noData(Metric.STEPS), expTitle, explainer, inp.demo)
        val byDate = inp.daily.associateBy { it.date }
        val prevByDate = inp.prevDaily.associateBy { it.date }
        fun value(a: DayAgg): Double = when (metric) {
            Metric.DISTANCE -> Shaping.distanceMeters(a.total, p.heightCm) / (if (imperial) 1609.344 else 1000.0)
            Metric.CALORIES -> Shaping.kcalForDay(a.total, a.date, ctx).toDouble()
            else -> a.total.toDouble()
        }
        fun text(v: Double): String = when (metric) {
            Metric.DISTANCE -> "%.2f %s (est.)".format(v, distUnit)
            Metric.CALORIES -> "${formatInt(v.roundToInt(), ctx.locale)} kcal (est.)"
            else -> "${formatInt(v.roundToInt(), ctx.locale)} steps"
        }
        val goal = when (metric) { Metric.STEPS -> p.stepGoal.toFloat(); Metric.CALORIES -> p.calorieGoal.toFloat(); else -> null }
        val multiYear = range.start.year != range.endExclusive.minusDays(1).year
        val yFormat = YFormat.PLAIN
        val bars: List<BarPoint>
        if (n == 1) {
            // single day: hourly bars (steps by hour), distance / calories scaled from steps
            val hourly = (inp.hourly ?: HourlyProfile.EMPTY).totals
            bars = (0 until 24).map { h ->
                val steps = hourly[h]
                val v = when (metric) {
                    Metric.DISTANCE -> Shaping.distanceMeters(steps, p.heightCm) / (if (imperial) 1609.344 else 1000.0)
                    Metric.CALORIES -> steps * p.kcalPerStep
                    else -> steps.toDouble()
                }
                BarPoint(if (h % 6 == 0) "%02d".format(h) else null, v.toFloat(), "%02d:00 – %02d:00".format(h, (h + 1) % 24), if (steps > 0) text(v) else "No data")
            }
        } else {
            bars = range.days.mapIndexed { i, d ->
                val a = byDate[d]
                val pd = prevDate(sel, i)?.let { prevByDate[it] }
                BarPoint(
                    null, a?.let { value(it).toFloat() } ?: 0f, dayTitle(d, ctx, multiYear), a?.let { text(value(it)) } ?: "No data",
                    shortLabel = shortLabel(d, n, ctx), compareValue = pd?.let { value(it).toFloat() }, compareText = pd?.let { text(value(it)) },
                )
            }
        }
        val curVals = inp.daily.map { value(it) }
        val prevVals = inp.prevDaily.map { value(it) }
        val avg = curVals.average()
        val best = inp.daily.maxBy { value(it) }
        val total = curVals.sum()
        val headlineValue = when (metric) {
            Metric.DISTANCE -> "%.2f".format(avg)
            else -> formatInt(avg.roundToInt(), ctx.locale)
        }
        val headline = Headline(headlineValue, when (metric) { Metric.DISTANCE -> distUnit; Metric.CALORIES -> "kcal"; else -> "steps" }, if (n == 1) "Total" else "Daily average")
        val rows = ArrayList<RowUi>()
        rows += RowUi("Total", text(total).removeSuffix(" (est.)"), when (metric) { Metric.CALORIES -> ColorRole.CALORIES; Metric.DISTANCE -> ColorRole.ACTIVE; else -> ColorRole.STEPS })
        rows += RowUi("Daily average", text(avg), null)
        rows += RowUi("Best day", "${text(value(best))} · ${dayTitle(best.date, ctx, multiYear)}")
        rows += RowUi("Days with data", "${inp.daily.size} of $n")
        if (goal != null && n > 1) {
            val met = curVals.count { it >= goal }
            rows += RowUi("Goal reached", "$met of ${inp.daily.size} days (${met * 100 / inp.daily.size}%)")
        }
        val sections = ArrayList<SectionUi>()
        if (metric == Metric.STEPS) {
            inp.hourly?.takeIf { n > 1 && it.days > 0 }?.let { h ->
                val avgH = h.averages()
                val peak = avgH.indices.maxBy { avgH[it] ?: 0.0 }
                sections += SectionUi(
                    "Daily activity distribution",
                    ChartUi.Bars(
                        (0 until 24).map { hr ->
                            val v = avgH[hr]
                            BarPoint(if (hr % 6 == 0) "%02d".format(hr) else null, (v ?: 0.0).toFloat(), "%02d:00 – %02d:00".format(hr, (hr + 1) % 24), if (v == null) "No data" else "${formatInt(v.roundToInt(), ctx.locale)} steps on average")
                        },
                        defaultVisible = 24, valueHeader = "Average steps",
                    ),
                    note = "Average steps in each hour of the day over ${h.days} days with data. Busiest hour: %02d:00.".format(peak),
                )
            }
            if (n > 7) {
                val all = (inp.daily + inp.prevDaily).associateBy { it.date }
                val last = range.endExclusive.minusDays(1)
                val week = (6 downTo 0).map { last.minusDays(it.toLong()) }
                if (week.any { all.containsKey(it) }) {
                    sections += SectionUi(
                        "Weekly comparison",
                        ChartUi.Bars(
                            week.map { d ->
                                val a = all[d]; val b = all[d.minusDays(7)]
                                BarPoint(shortDay(d.dayOfWeek, ctx.locale), (a?.total ?: 0L).toFloat(), dayTitle(d, ctx, false), a?.let { formatInt(it.total, ctx.locale) + " steps" } ?: "No data",
                                    compareValue = b?.total?.toFloat(), compareText = b?.let { formatInt(it.total, ctx.locale) + " steps" })
                            },
                            goal = p.stepGoal.toFloat(), defaultVisible = 7, valueHeader = "This week",
                        ),
                        trend = periodTrend(week.mapNotNull { all[it]?.total?.toDouble() }, week.mapNotNull { all[it.minusDays(7)]?.total?.toDouble() }, sel).let { it?.copy(caption = "vs the 7 days before") },
                        note = "The last 7 days of the range against the 7 days before them (outlined ghost bars). Toggle the comparison in the chart toolbar.",
                    )
                }
            }
            if (n > 1) {
                val calDays = range.days.takeLast(calendarLimitDays)
                sections += SectionUi(
                    "Activity calendar",
                    ChartUi.Calendar(
                        calDays.map { d ->
                            val a = byDate[d]
                            CalendarCell(d, a?.total?.toFloat(), "${dayTitle(d, ctx, true)}: " + (a?.let { formatInt(it.total, ctx.locale) + " steps" } ?: "no data"))
                        },
                        p.stepGoal.toFloat(),
                    ),
                    note = if (n > calendarLimitDays) "Showing the last $calendarLimitDays days of the range." else "Steps per day; darker means more. Dots mark days that reached your goal of ${formatInt(p.stepGoal, ctx.locale)}.",
                )
            }
        }
        return DetailUi(
            metric, sel, rangeLabel(sel, ctx.today, ctx.locale), sel.canGoNext(ctx.today), headline,
            ChartUi.Bars(bars, goal = goal, yFormat = yFormat, defaultVisible = if (n == 1) 24 else 31, valueHeader = if (n == 1) "Per hour" else "Per day"),
            null, rows, expTitle, explainer, true,
            trend = if (n > 1 || inp.prevDaily.isNotEmpty()) periodTrend(curVals, prevVals, sel) else null,
            sections = sections,
            estimateNote = if (metric == Metric.STEPS) null else "Estimated: ${if (metric == Metric.DISTANCE) "steps x stride length from your profile" else "basal energy + steps from your profile"}. Not measured by the band.",
            demo = inp.demo, compareLabel = compareName(sel),
        )
    }

    // ---------- heart rate ----------

    private fun dailyLine(
        metric: Metric, sel: PeriodSelection, ctx: ShapeContext, cur: Map<LocalDate, Double>, prev: Map<LocalDate, Double>,
        unit: String, yFormat: YFormat, valueText: (Double) -> String, lo: Map<LocalDate, Int>? = null, hi: Map<LocalDate, Int>? = null,
    ): ChartUi.Line {
        val range = sel.range
        val n = range.dayCount
        val multiYear = range.start.year != range.endExclusive.minusDays(1).year
        val pts = ArrayList<LinePoint>()
        val cmp = ArrayList<LinePoint>()
        val texts = HashMap<Int, Pair<String, String>>()
        range.days.forEachIndexed { i, d ->
            cur[d]?.let { v ->
                pts += LinePoint(i + 0.5f, v.toFloat())
                val extra = if (lo != null && hi != null && lo[d] != null) " (${lo[d]}–${hi[d]})" else ""
                texts[i] = dayTitle(d, ctx, multiYear) to valueText(v) + extra
            }
            prevDate(sel, i)?.let { pd -> prev[pd]?.let { cmp += LinePoint(i + 0.5f, it.toFloat()) } }
        }
        return ChartUi.Line(
            pts, 0f, n.toFloat(), range.days.mapIndexed { i, d -> AxisLabel(i + 0.5f, shortLabel(d, n, ctx)) }, gap = 1.6f,
            yFormat = yFormat, compare = cmp.takeIf { it.isNotEmpty() }, defaultVisibleSpan = 31f.coerceAtMost(n.toFloat()), snapUnit = 1f,
            showDots = n <= 40, tooltipKind = TooltipKind.DAILY, dayTexts = texts, valueHeader = unit,
        )
    }

    fun heartRate(inp: RangeInput, ctx: ShapeContext): DetailUi {
        val sel = inp.sel
        val range = sel.range
        val explainer = "Heart rate is measured optically at the wrist and sampled periodically. Resting rate is estimated from the lowest 10% of each day's readings; it is not a clinical value."
        if (inp.daily.isEmpty()) return emptyUi(Metric.HEART_RATE, sel, ctx, noData(Metric.HEART_RATE), "About heart rate", explainer, inp.demo)
        val cur = inp.daily.associate { it.date to it.mean }
        val prev = inp.prevDaily.associate { it.date to it.mean }
        val restingCur = inp.resting.associate { it.date to it.value }
        val restingPrev = inp.prevResting.associate { it.date to it.value }
        val line = dailyLine(Metric.HEART_RATE, sel, ctx, cur, prev, "bpm (daily average)", YFormat.PLAIN, { "${it.roundToInt()} bpm avg" }, inp.daily.associate { it.date to it.min }, inp.daily.associate { it.date to it.max })
        val n = range.dayCount
        val avg = inp.daily.sumOf { it.mean * it.count } / inp.daily.sumOf { it.count }
        val resting = restingCur.values.takeIf { it.isNotEmpty() }?.average()
        val sections = ArrayList<SectionUi>()
        if (restingCur.isNotEmpty()) {
            val rl = dailyLine(Metric.HEART_RATE, sel, ctx, restingCur, restingPrev, "bpm (estimated resting)", YFormat.PLAIN, { "${it.roundToInt()} bpm resting (est.)" })
            sections += SectionUi(
                "Resting heart rate trend (estimated)", rl.copy(showDots = n <= 40),
                trend = periodTrend(restingCur.values.toList(), restingPrev.values.toList(), sel),
                note = "Estimated by the app: the mean of your lowest 10% of readings each day (at least 3 readings). A falling trend is usually a sign of improving fitness, but this is not a medical measurement.",
                rows = listOf(RowUi("Lowest day", "${restingCur.values.min().roundToInt()} bpm"), RowUi("Highest day", "${restingCur.values.max().roundToInt()} bpm")),
            )
        }
        val multiYear = range.start.year != range.endExclusive.minusDays(1).year
        val byDate = inp.daily.associateBy { it.date }
        sections += SectionUi(
            "Daily range",
            ChartUi.Ranges(
                range.days.mapIndexed { i, d ->
                    val a = byDate[d]
                    if (a == null) RangePoint(shortLabel(d, n, ctx).takeIf { n <= 14 }, 0f, 0f, null, dayTitle(d, ctx, multiYear), "", hasData = false)
                    else RangePoint(shortLabel(d, n, ctx).takeIf { n <= 14 || i % 7 == 0 }, a.min.toFloat(), a.max.toFloat(), a.mean.toFloat(), dayTitle(d, ctx, multiYear), "${a.min}–${a.max} bpm · avg ${a.mean.roundToInt()}")
                },
            ),
            note = "Lowest to highest reading per day; the marker is the average.",
        )
        val rows = listOf(
            RowUi("Average", "${avg.roundToInt()} bpm", ColorRole.HEART),
            RowUi("Average resting (estimated)", resting?.let { "${it.roundToInt()} bpm" } ?: "–"),
            RowUi("Lowest", "${inp.daily.minOf { it.min }} bpm"),
            RowUi("Highest", "${inp.daily.maxOf { it.max }} bpm"),
            RowUi("Days with data", "${inp.daily.size} of $n"),
        )
        return DetailUi(
            Metric.HEART_RATE, sel, rangeLabel(sel, ctx.today, ctx.locale), sel.canGoNext(ctx.today),
            Headline(resting?.roundToInt()?.toString() ?: avg.roundToInt().toString(), "bpm", if (resting != null) "Average resting (est.)" else "Average"),
            line, null, rows, "About heart rate", explainer, true,
            trend = periodTrend(if (resting != null) restingCur.values.toList() else inp.daily.map { it.mean }, if (resting != null) restingPrev.values.toList() else inp.prevDaily.map { it.mean }, sel),
            sections = sections, demo = inp.demo, compareLabel = compareName(sel),
        )
    }

    // ---------- spo2 and stress ----------

    fun spo2(inp: RangeInput, ctx: ShapeContext): DetailUi {
        val sel = inp.sel
        val explainer = "Blood oxygen is estimated optically at the wrist. Values are indicative only and not a medical measurement."
        if (inp.daily.isEmpty()) return emptyUi(Metric.SPO2, sel, ctx, noData(Metric.SPO2), "About blood oxygen", explainer, inp.demo)
        val line = dailyLine(Metric.SPO2, sel, ctx, inp.daily.associate { it.date to it.mean }, inp.prevDaily.associate { it.date to it.mean }, "% (daily average)", YFormat.PERCENT, { "${it.roundToInt()}% avg" }, inp.daily.associate { it.date to it.min }, inp.daily.associate { it.date to it.max })
            .copy(yMin = 90f, yMax = 100f)
        val avg = inp.daily.sumOf { it.mean * it.count } / inp.daily.sumOf { it.count }
        return DetailUi(
            Metric.SPO2, sel, rangeLabel(sel, ctx.today, ctx.locale), sel.canGoNext(ctx.today), Headline(avg.roundToInt().toString(), "%", "Average"), line, null,
            listOf(RowUi("Average", "${avg.roundToInt()}%", ColorRole.SPO2), RowUi("Lowest", "${inp.daily.minOf { it.min }}%"), RowUi("Highest", "${inp.daily.maxOf { it.max }}%"), RowUi("Days with data", "${inp.daily.size} of ${sel.range.dayCount}")),
            "About blood oxygen", explainer, true,
            trend = periodTrend(inp.daily.map { it.mean }, inp.prevDaily.map { it.mean }, sel), demo = inp.demo, compareLabel = compareName(sel),
        )
    }

    fun stress(inp: RangeInput, ctx: ShapeContext): DetailUi {
        val sel = inp.sel
        val explainer = "Stress is a 1–100 score derived from heart-rate variability. Bands: relaxed 1–29, normal 30–59, medium 60–79, high 80–100 (the app's own thresholds)."
        if (inp.daily.isEmpty()) return emptyUi(Metric.STRESS, sel, ctx, noData(Metric.STRESS), "About stress", explainer, inp.demo)
        val line = dailyLine(Metric.STRESS, sel, ctx, inp.daily.associate { it.date to it.mean }, inp.prevDaily.associate { it.date to it.mean }, "score (daily average)", YFormat.PLAIN, { "${it.roundToInt()} avg" }, inp.daily.associate { it.date to it.min }, inp.daily.associate { it.date to it.max })
        val avg = inp.daily.sumOf { it.mean * it.count } / inp.daily.sumOf { it.count }
        val levels = inp.daily.groupingBy { StressLevel.of(it.mean.roundToInt()) }.eachCount()
        val roles = mapOf(StressLevel.RELAXED to ColorRole.RELAXED, StressLevel.NORMAL to ColorRole.NORMAL, StressLevel.MEDIUM to ColorRole.MEDIUM, StressLevel.HIGH to ColorRole.HIGH)
        val dist = DistributionUi("Days by average stress level", StressLevel.entries.map { PartUi(it.label, (levels[it] ?: 0).toFloat() / inp.daily.size, roles[it]!!, "${levels[it] ?: 0} days") })
        return DetailUi(
            Metric.STRESS, sel, rangeLabel(sel, ctx.today, ctx.locale), sel.canGoNext(ctx.today), Headline(avg.roundToInt().toString(), null, "Average", badge = StressLevel.of(avg.roundToInt()).label), line, dist,
            listOf(RowUi("Average", avg.roundToInt().toString(), ColorRole.STRESS), RowUi("Lowest", inp.daily.minOf { it.min }.toString()), RowUi("Highest", inp.daily.maxOf { it.max }.toString()), RowUi("Days with data", "${inp.daily.size} of ${sel.range.dayCount}")),
            "About stress", explainer, true,
            trend = periodTrend(inp.daily.map { it.mean }, inp.prevDaily.map { it.mean }, sel), demo = inp.demo, compareLabel = compareName(sel),
        )
    }

    // ---------- sleep ----------

    private class NightDay(val date: LocalDate, val sleepMin: Int, val stage: Map<SleepStage, Int>, val inBed: Int, val score: Int)

    private fun nightDays(nights: List<SleepNight>, ctx: ShapeContext): List<NightDay> =
        nights.groupBy { java.time.Instant.ofEpochMilli(it.endMs).atZone(ctx.zone).toLocalDate() }.toSortedMap().map { (d, l) ->
            val sums = l.map { Shaping.summarize(it, ctx.profile.sleepGoalMinutes) }
            NightDay(d, sums.sumOf { it.sleepMin }, SleepStage.entries.associateWith { st -> sums.sumOf { it.stageMin[st] ?: 0 } }, sums.sumOf { it.inBedMin }, sums.map { it.score }.average().roundToInt())
        }

    fun sleep(inp: RangeInput, ctx: ShapeContext): DetailUi {
        val sel = inp.sel
        val range = sel.range
        val explainer = "Sleep is assigned to the day you wake up. Stage numbering from the band is not verified yet, so stages use the app's own mapping. The score is the app's own estimate (duration vs goal, deep and REM share, time awake)."
        val cur = nightDays(inp.nights, ctx)
        if (cur.isEmpty()) return emptyUi(Metric.SLEEP, sel, ctx, noData(Metric.SLEEP), "About sleep", explainer, inp.demo)
        val prev = nightDays(inp.prevNights, ctx)
        val byDate = cur.associateBy { it.date }
        val prevByDate = prev.associateBy { it.date }
        val n = range.dayCount
        val multiYear = range.start.year != range.endExclusive.minusDays(1).year
        val goal = ctx.profile.sleepGoalMinutes
        val bars = range.days.mapIndexed { i, d ->
            val a = byDate[d]; val pd = prevDate(sel, i)?.let { prevByDate[it] }
            BarPoint(null, (a?.sleepMin ?: 0).toFloat(), dayTitle(d, ctx, multiYear), a?.let { formatDuration(it.sleepMin) } ?: "No data", shortLabel = shortLabel(d, n, ctx),
                compareValue = pd?.sleepMin?.toFloat(), compareText = pd?.let { formatDuration(it.sleepMin) })
        }
        val order = listOf(SleepStage.DEEP, SleepStage.LIGHT, SleepStage.REM, SleepStage.AWAKE)
        val stageBars = range.days.mapIndexed { i, d ->
            val a = byDate[d]
            BarPoint(null, (a?.inBed ?: 0).toFloat(), dayTitle(d, ctx, multiYear),
                a?.let { x -> order.joinToString(" · ") { st -> "${st.name.lowercase().replaceFirstChar { c -> c.uppercase() }} ${formatDuration(x.stage[st] ?: 0)}" } } ?: "No data",
                shortLabel = shortLabel(d, n, ctx), segments = order.map { (a?.stage?.get(it) ?: 0).toFloat() })
        }
        val totalInBed = cur.sumOf { it.inBed }.coerceAtLeast(1)
        val parts = order.map { st ->
            val m = cur.sumOf { it.stage[st] ?: 0 }
            val role = when (st) { SleepStage.DEEP -> ColorRole.DEEP; SleepStage.LIGHT -> ColorRole.LIGHT; SleepStage.REM -> ColorRole.REM; SleepStage.AWAKE -> ColorRole.AWAKE }
            PartUi(st.name.lowercase().replaceFirstChar { it.uppercase() }, m.toFloat() / totalInBed, role, "${(m * 100f / totalInBed).roundToInt()}% · avg ${formatDuration(m / cur.size)}")
        }
        val avgMin = cur.map { it.sleepMin }.average()
        val longest = cur.maxBy { it.sleepMin }
        val shortest = cur.minBy { it.sleepMin }
        val rows = listOf(
            RowUi("Average per night", formatDuration(avgMin.roundToInt()), ColorRole.SLEEP),
            RowUi("Longest", "${formatDuration(longest.sleepMin)} · ${dayTitle(longest.date, ctx, multiYear)}"),
            RowUi("Shortest", "${formatDuration(shortest.sleepMin)} · ${dayTitle(shortest.date, ctx, multiYear)}"),
            RowUi("Nights recorded", "${cur.size} of $n"),
            RowUi("Goal reached", "${cur.count { it.sleepMin >= goal }} of ${cur.size} nights"),
            RowUi("Average sleep score (estimated)", cur.map { it.score }.average().roundToInt().toString()),
        )
        return DetailUi(
            Metric.SLEEP, sel, rangeLabel(sel, ctx.today, ctx.locale), sel.canGoNext(ctx.today), Headline(formatDuration(avgMin.roundToInt()), null, "Average per night"),
            ChartUi.Bars(bars, goal = goal.toFloat(), yFormat = YFormat.HOURS, valueHeader = "Sleep"), null, rows, "About sleep", explainer, true,
            trend = periodTrend(cur.map { it.sleepMin.toDouble() }, prev.map { it.sleepMin.toDouble() }, sel),
            sections = listOf(
                SectionUi(
                    "Sleep stages",
                    ChartUi.Bars(stageBars, colorRoles = listOf(ColorRole.DEEP, ColorRole.LIGHT, ColorRole.REM, ColorRole.AWAKE), yFormat = YFormat.HOURS, valueHeader = "Time in bed"),
                    distribution = DistributionUi("Stage distribution (share of time in bed)", parts),
                    note = "Stacked per night: deep, light, REM, awake.",
                ),
            ),
            demo = inp.demo, compareLabel = compareName(sel),
        )
    }

    /** Dispatch for the range path. */
    fun shape(metric: Metric, inp: RangeInput, ctx: ShapeContext): DetailUi = when (metric) {
        Metric.STEPS, Metric.DISTANCE, Metric.CALORIES -> activity(metric, inp, ctx)
        Metric.HEART_RATE -> heartRate(inp, ctx)
        Metric.SPO2 -> spo2(inp, ctx)
        Metric.STRESS -> stress(inp, ctx)
        Metric.SLEEP -> sleep(inp, ctx)
    }

}
