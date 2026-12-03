package org.openband.companion.feature.analytics

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.openband.companion.core.database.SportType
import org.openband.companion.core.designsystem.BarPoint
import org.openband.companion.core.designsystem.CalendarCell
import org.openband.companion.core.designsystem.LinePoint
import org.openband.companion.core.designsystem.Trend
import org.openband.companion.core.designsystem.trendOf
import org.openband.companion.feature.health.ColorRole
import org.openband.companion.feature.health.DataSource
import org.openband.companion.feature.health.DateRange
import org.openband.companion.feature.health.Environment
import org.openband.companion.feature.health.HealthRepository
import org.openband.companion.feature.health.Metric
import org.openband.companion.feature.health.MonthGroupUi
import org.openband.companion.feature.health.Period
import org.openband.companion.feature.health.PeriodSelection
import org.openband.companion.feature.health.RowUi
import org.openband.companion.feature.health.ShapeContext
import org.openband.companion.feature.health.Shaping
import org.openband.companion.feature.health.SleepMath
import org.openband.companion.feature.health.TrendUi
import org.openband.companion.feature.health.WorkoutDetailUi
import org.openband.companion.feature.health.WorkoutRow
import org.openband.companion.feature.health.WorkoutShaping
import org.openband.companion.feature.health.formatClock
import org.openband.companion.feature.health.formatDistance
import org.openband.companion.feature.health.formatDuration
import org.openband.companion.feature.health.formatInt
import org.openband.companion.feature.health.minutesOfDay
import org.openband.companion.feature.health.rangeLabel

// ---------------------------------------------------------------------------------------------------------------
// UI models for the analytics screens. Plain data, built by the pure/flow functions below and rendered by Screens.kt.
// ---------------------------------------------------------------------------------------------------------------

/** Everything since the app's first possible data: used for personal records and the search screen's "all time". */
fun allTime(env: Environment) = DateRange(LocalDate.of(2015, 1, 1), env.today().plusDays(1))

enum class SummaryKind(val label: String, val period: Period) { DAY("Daily", Period.DAY), WEEK("Weekly", Period.WEEK), MONTH("Monthly", Period.MONTH) }

class SummaryItem(val label: String, val value: String, val trend: TrendUi?, val note: String?, val role: ColorRole, val estimated: Boolean = false)

class SummaryUi(val kind: SummaryKind, val rangeLabel: String, val canGoNext: Boolean, val items: List<SummaryItem>, val demo: Boolean) {
    val isEmpty: Boolean get() = items.isEmpty()
}

class MetricEntry(val metric: Metric, val title: String, val available: Boolean, val reason: String?)

class HubUi(val summary: SummaryUi, val metrics: List<MetricEntry>, val hasWorkouts: Boolean, val demo: Boolean)

class RecordsUi(val items: List<RecordItem>, val demo: Boolean)

class GoalCardUi(
    val title: String, val goalText: String, val unitNote: String?, val stats: GoalStats?, val bars: List<BarPoint>, val goal: Float,
    val role: ColorRole, val yHours: Boolean,
)

class GoalHistoryUi(val rangeLabel: String, val days: Int, val cards: List<GoalCardUi>, val demo: Boolean)

class CalendarScreenUi(val rangeLabel: String, val cells: List<CalendarCell>, val goal: Float, val hasData: Boolean, val demo: Boolean)

class SearchState(
    val field: SearchField = SearchField.STEPS_TOTAL,
    val sel: PeriodSelection,
    val minText: String = "",
    val maxText: String = "",
    val source: DataSource = DataSource.ALL,
)

class SearchResultUi(val hits: List<SearchHit>, val rangeLabel: String, val unitHint: String, val daysSearched: Int, val note: String?)

class WorkoutHistoryUi(val groups: List<MonthGroupUi>, val count: Int, val totals: String, val sportsPresent: List<SportType>, val demo: Boolean)

class SportStatsUi(val sport: SportType, val rows: List<RowUi>)

enum class YKind { PACE_KM, PACE_100M, SPEED, BPM }

class LineSpec(val title: String, val points: List<LinePoint>, val xMax: Float, val labels: Map<Int, String>, val texts: Map<Int, Pair<String, String>>, val y: YKind, val note: String?)

class WorkoutStatsUi(
    val sports: List<SportStatsUi>,
    val selected: SportType?,
    val durationBars: List<BarPoint>,
    val durationTrend: Trend?,
    val perf: LineSpec?,
    val hr: LineSpec?,
    val bests: List<PersonalBest>,
    val perfUnavailable: String?,
    val demo: Boolean,
)

class WorkoutDetailPlusUi(
    val base: WorkoutDetailUi,
    val workout: WorkoutRow,
    val route: List<RoutePoint>,
    val exports: List<ExportFormat>,
    val maxHr: Int,
    val splitsNote: String,
    val paceNote: String,
    val export: WorkoutExport,
)

// ---------------------------------------------------------------------------------------------------------------
// Summaries
// ---------------------------------------------------------------------------------------------------------------

private fun trendUi(cur: List<Double>, prev: List<Double>, caption: String): TrendUi? =
    trendOf(cur.takeIf { it.isNotEmpty() }?.average(), prev.takeIf { it.isNotEmpty() }?.average())?.let { TrendUi(it, caption) }

private fun kcalOf(date: LocalDate, steps: Long, ctx: ShapeContext): Int {
    val frac = if (date < ctx.today) 1.0 else if (date > ctx.today) 0.0 else minutesOfDay(ctx.nowMs, ctx.zone) / 1440.0
    return (ctx.profile.basalKcalPerDay * frac + steps * ctx.profile.kcalPerStep).roundToInt()
}

/** Pure: the daily / weekly / monthly summary of the period [sel] versus the previous one. Metrics without data are omitted. */
fun buildSummary(
    kind: SummaryKind, sel: PeriodSelection, ctx: ShapeContext,
    steps: List<org.openband.companion.feature.health.DayAgg>, prevSteps: List<org.openband.companion.feature.health.DayAgg>,
    hr: List<org.openband.companion.feature.health.DayAgg>, prevHr: List<org.openband.companion.feature.health.DayAgg>,
    nights: List<org.openband.companion.feature.health.SleepNight>, prevNights: List<org.openband.companion.feature.health.SleepNight>,
    workouts: List<WorkoutRow>, demo: Boolean,
): SummaryUi {
    val items = ArrayList<SummaryItem>()
    val cap = when (kind) { SummaryKind.DAY -> "vs previous day"; SummaryKind.WEEK -> "vs previous week"; SummaryKind.MONTH -> "vs previous month" }
    val perDay = if (kind == SummaryKind.DAY) "" else " (daily average compared)"
    val p = ctx.profile
    if (steps.isNotEmpty()) {
        val total = steps.sumOf { it.total }
        items += SummaryItem("Steps", formatInt(total, ctx.locale), trendUi(steps.map { it.total.toDouble() }, prevSteps.map { it.total.toDouble() }, cap),
            if (kind == SummaryKind.DAY) null else "avg ${formatInt(total / steps.size, ctx.locale)} per day with data", ColorRole.STEPS)
        val meters = steps.sumOf { Shaping.distanceMeters(it.total, p.heightCm) }
        val (dv, du) = formatDistance(meters, ctx.units)
        items += SummaryItem("Distance", "$dv $du", trendUi(steps.map { it.total.toDouble() }, prevSteps.map { it.total.toDouble() }, cap + perDay), "steps x stride length", ColorRole.ACTIVE, estimated = true)
        val kcal = steps.sumOf { kcalOf(it.date, it.total, ctx) }
        items += SummaryItem("Calories", "${formatInt(kcal, ctx.locale)} kcal", trendUi(steps.map { kcalOf(it.date, it.total, ctx).toDouble() }, prevSteps.map { kcalOf(it.date, it.total, ctx).toDouble() }, cap + perDay), "basal + steps", ColorRole.CALORIES, estimated = true)
    }
    if (hr.isNotEmpty()) {
        val avg = hr.sumOf { it.mean * it.count } / hr.sumOf { it.count }
        items += SummaryItem("Heart rate", "${avg.roundToInt()} bpm", trendUi(hr.map { it.mean }, prevHr.map { it.mean }, cap), "average", ColorRole.HEART)
    }
    val sleep = SleepMath.minutesByWakeDate(nights, ctx.zone, p.sleepGoalMinutes)
    if (sleep.isNotEmpty()) {
        val prevSleep = SleepMath.minutesByWakeDate(prevNights, ctx.zone, p.sleepGoalMinutes)
        items += SummaryItem("Sleep", formatDuration(sleep.values.average().roundToInt()), trendUi(sleep.values.map { it.toDouble() }, prevSleep.values.map { it.toDouble() }, cap), "average per night", ColorRole.SLEEP)
    }
    val r = sel.range
    val w = workouts.filter { WorkoutMath.dateOf(it, ctx.zone).let { d -> d >= r.start && d < r.endExclusive } }
    val pw = workouts.filter { WorkoutMath.dateOf(it, ctx.zone).let { d -> val pr = sel.previousRange(); d >= pr.start && d < pr.endExclusive } }
    if (w.isNotEmpty()) {
        items += SummaryItem("Workouts", "${w.size}", trendUi(listOf(w.size.toDouble()), listOf(pw.size.toDouble()).takeIf { pw.isNotEmpty() } ?: emptyList(), cap),
            "${formatDuration((w.sumOf { WorkoutMath.durationSec(it) } / 60).toInt())} in total", ColorRole.WORKOUT)
    }
    return SummaryUi(kind, rangeLabel(sel, ctx.today, ctx.locale), sel.canGoNext(ctx.today), items, demo)
}

fun summaryFlow(repo: HealthRepository, env: Environment, kind: SummaryKind, anchor: LocalDate): Flow<SummaryUi> {
    val sel = PeriodSelection(kind.period, anchor)
    val r = sel.range
    val pr = sel.previousRange()
    val z = env.zone
    val a = combine(repo.daily(Metric.STEPS, r, z), repo.daily(Metric.STEPS, pr, z), repo.daily(Metric.HEART_RATE, r, z), repo.daily(Metric.HEART_RATE, pr, z)) { s, ps, h, ph -> listOf(s, ps, h, ph) }
    val b = combine(repo.sleepNights(r, z), repo.sleepNights(pr, z), repo.workouts(), repo.hasDemoData, repo.profile) { n, pn, w, d, p -> Triple(Pair(n, pn), w, d to p) }
    return combine(a, b) { x, y ->
        val ctx = env.context(y.third.second)
        buildSummary(kind, sel, ctx, x[0], x[1], x[2], x[3], y.first.first, y.first.second, y.second, y.third.first)
    }.flowOn(Dispatchers.Default)
}

private val unavailableReasons = mapOf(
    Metric.STEPS to "No step data yet. Steps appear after the first band sync.",
    Metric.DISTANCE to "Distance is estimated from steps, so it needs step data first.",
    Metric.CALORIES to "Calories are estimated from steps and your profile, so they need step data first.",
    Metric.HEART_RATE to "No heart-rate readings yet. They appear after a band sync with heart-rate monitoring on.",
    Metric.SLEEP to "No sleep recorded yet. Wear the band overnight and sync.",
    Metric.SPO2 to "No blood-oxygen readings yet. Not every band or setting records it.",
    Metric.STRESS to "No stress readings yet. They appear after a sync with stress monitoring on.",
)

/** Which metrics have recorded data (shown) and which are hidden with a reason. */
fun metricEntries(repo: HealthRepository): Flow<List<MetricEntry>> {
    val flows = Metric.entries.map { m -> repo.hasData(m).map { m to it } }
    return combine(flows) { arr -> arr.map { (m, has) -> MetricEntry(m, m.title, has, if (has) null else unavailableReasons[m]) } }
}

fun hubFlow(repo: HealthRepository, env: Environment, kind: SummaryKind, anchor: LocalDate): Flow<HubUi> =
    combine(summaryFlow(repo, env, kind, anchor), metricEntries(repo), repo.hasWorkouts(), repo.hasDemoData) { s, m, w, d -> HubUi(s, m, w, d) }

// ---------------------------------------------------------------------------------------------------------------
// Records, goals, calendar
// ---------------------------------------------------------------------------------------------------------------

private fun recordsFor(repo: HealthRepository, env: Environment, source: DataSource): Flow<List<RecordItem>> {
    val all = allTime(env)
    val z = env.zone
    val a = combine(repo.daily(Metric.STEPS, all, z, source), repo.sleepNightsFiltered(all, z, source), repo.restingHrDaily(all, z, source)) { s, n, r -> Triple(s, n, r) }
    return combine(a, repo.workoutsWithHr(), repo.profile) { (s, n, r), w, p ->
        Records.compute(s, n, r, w.filter { source == DataSource.ALL || (source == DataSource.DEMO) == it.demo }, z, p.units, source == DataSource.DEMO)
    }
}

/** Personal records from real data; when there is none, from demo data (flagged as demo). */
fun recordsFlow(repo: HealthRepository, env: Environment): Flow<RecordsUi> =
    combine(recordsFor(repo, env, DataSource.REAL), recordsFor(repo, env, DataSource.DEMO)) { real, demo ->
        if (real.isNotEmpty()) RecordsUi(real, false) else RecordsUi(demo, demo.isNotEmpty())
    }.flowOn(Dispatchers.Default)

private fun goalRangeLabel(r: DateRange): String {
    val f = DateTimeFormatter.ofPattern("d MMM yyyy")
    return "${r.start.format(f)} – ${r.endExclusive.minusDays(1).format(f)}"
}

/** Goal achievement over the last [days] days: hit rate and streaks for the step, sleep and (estimated) calorie goals. */
fun goalHistoryFlow(repo: HealthRepository, env: Environment, days: Int): Flow<GoalHistoryUi> {
    val today = env.today()
    val range = DateRange(today.minusDays(days - 1L), today.plusDays(1))
    val z = env.zone
    return combine(repo.daily(Metric.STEPS, range, z), repo.sleepNights(range, z), repo.profile, repo.hasDemoData) { steps, nights, p, demo ->
        val ctx = env.context(p)
        val cards = ArrayList<GoalCardUi>()
        fun bars(values: Map<LocalDate, Double>, fmt: (Double) -> String) = range.days.map { d ->
            BarPoint(null, values[d]?.toFloat() ?: 0f, "${d.dayOfMonth} ${java.time.Month.of(d.monthValue).getDisplayName(java.time.format.TextStyle.SHORT, ctx.locale)}", values[d]?.let(fmt) ?: "No data",
                shortLabel = if (days <= 14) d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, ctx.locale) else "${d.dayOfMonth} ${java.time.Month.of(d.monthValue).getDisplayName(java.time.format.TextStyle.SHORT, ctx.locale)}")
        }
        val stepVals = steps.associate { it.date to it.total.toDouble() }
        if (stepVals.isNotEmpty()) cards += GoalCardUi("Daily steps", "${formatInt(p.stepGoal, ctx.locale)} steps", null, Goals.stats(stepVals, p.stepGoal.toDouble(), range, today), bars(stepVals) { "${formatInt(it.roundToInt(), ctx.locale)} steps" }, p.stepGoal.toFloat(), ColorRole.STEPS, false)
        val sleepVals = SleepMath.minutesByWakeDate(nights, z, p.sleepGoalMinutes).mapValues { it.value.toDouble() }
        if (sleepVals.isNotEmpty()) cards += GoalCardUi("Sleep", formatDuration(p.sleepGoalMinutes), null, Goals.stats(sleepVals, p.sleepGoalMinutes.toDouble(), range, today), bars(sleepVals) { formatDuration(it.roundToInt()) }, p.sleepGoalMinutes.toFloat(), ColorRole.SLEEP, true)
        // calories: completed days only (today is partial); estimated from steps
        val kcalVals = steps.filter { it.date < today }.associate { it.date to kcalOf(it.date, it.total, ctx).toDouble() }
        if (kcalVals.isNotEmpty()) cards += GoalCardUi("Calories (estimated)", "${formatInt(p.calorieGoal, ctx.locale)} kcal", "Estimated from steps and your profile; today is excluded until it is over.", Goals.stats(kcalVals, p.calorieGoal.toDouble(), range, today), bars(kcalVals) { "${formatInt(it.roundToInt(), ctx.locale)} kcal (est.)" }, p.calorieGoal.toFloat(), ColorRole.CALORIES, false)
        GoalHistoryUi(goalRangeLabel(range), days, cards, demo)
    }.flowOn(Dispatchers.Default)
}

/** Heat-map calendar of steps per day for the last [months] calendar months including this one. */
fun calendarFlow(repo: HealthRepository, env: Environment, months: Int): Flow<CalendarScreenUi> {
    val today = env.today()
    val start = today.withDayOfMonth(1).minusMonths(months - 1L)
    val range = DateRange(start, today.plusDays(1))
    return combine(repo.daily(Metric.STEPS, range, env.zone), repo.profile, repo.hasDemoData) { steps, p, demo ->
        val ctx = env.context(p)
        val by = steps.associateBy { it.date }
        val f = DateTimeFormatter.ofPattern("EEE d MMM yyyy", ctx.locale)
        CalendarScreenUi(
            goalRangeLabel(range),
            range.days.map { d -> CalendarCell(d, by[d]?.total?.toFloat(), "${d.format(f)}: " + (by[d]?.let { formatInt(it.total, ctx.locale) + " steps" } ?: "no data")) },
            p.stepGoal.toFloat(), steps.isNotEmpty(), demo,
        )
    }.flowOn(Dispatchers.Default)
}

// ---------------------------------------------------------------------------------------------------------------
// Search
// ---------------------------------------------------------------------------------------------------------------

private fun parseThreshold(field: SearchField, text: String): Double? =
    text.trim().replace(',', '.').toDoubleOrNull()?.let { if (field == SearchField.SLEEP_MINUTES) it * 60.0 else it }

fun searchFlow(repo: HealthRepository, env: Environment, st: SearchState): Flow<SearchResultUi> {
    val range = st.sel.range
    val z = env.zone
    val min = parseThreshold(st.field, st.minText)
    val max = parseThreshold(st.field, st.maxText)
    val sources = when (st.source) { DataSource.ALL -> listOf(DataSource.REAL, DataSource.DEMO); else -> listOf(st.source) }
    val perSource: List<Flow<List<SearchHit>>> = sources.map { src ->
        val demo = src == DataSource.DEMO
        if (st.field == SearchField.SLEEP_MINUTES) repo.sleepNightsFiltered(range, z, src).map { n -> Search.filterSleep(SleepMath.minutesByWakeDate(n, z), min, max, demo) }
        else repo.daily(st.field.metric, range, z, src).map { Search.filterDaily(it, st.field, min, max, demo) }
    }
    return combine(perSource) { arr -> arr.toList().flatten().sortedByDescending { it.date } }.map { hits ->
        SearchResultUi(
            hits, rangeLabel(st.sel, env.today(), java.util.Locale.getDefault()), if (st.field == SearchField.SLEEP_MINUTES) "hours" else st.field.unit, range.dayCount,
            if (hits.any { it.demo }) "Rows marked demo come from generated demo data." else null,
        )
    }.flowOn(Dispatchers.Default)
}

// ---------------------------------------------------------------------------------------------------------------
// Workouts
// ---------------------------------------------------------------------------------------------------------------

fun workoutHistory(rows: List<WorkoutRow>, filter: WorkoutFilter, ctx: ShapeContext): WorkoutHistoryUi {
    val filtered = filter.apply(rows, ctx.zone).sortedByDescending { it.startMs }
    val fmt = DateTimeFormatter.ofPattern("MMMM yyyy", ctx.locale)
    val groups = filtered.groupBy { WorkoutMath.dateOf(it, ctx.zone).withDayOfMonth(1) }
        .map { (m, l) -> MonthGroupUi(m.format(fmt), l.map { WorkoutShaping.item(it, ctx) }) }
    val totalSec = filtered.sumOf { WorkoutMath.durationSec(it) }
    return WorkoutHistoryUi(groups, filtered.size, "${filtered.size} workouts · ${formatDuration((totalSec / 60).toInt())}", rows.map { it.type }.distinct().sortedBy { it.ordinal }, rows.any { it.demo })
}

fun workoutStats(rows: List<WorkoutRow>, filter: WorkoutFilter, selectedSport: SportType?, ctx: ShapeContext): WorkoutStatsUi {
    val filtered = filter.apply(rows, ctx.zone).sortedBy { it.startMs }
    val stats = WorkoutStats.bySport(filtered)
    val sportsUi = stats.map { s ->
        val kind = WorkoutMath.kindOf(s.sport)
        val r = ArrayList<RowUi>()
        r += RowUi("Workouts", s.count.toString())
        r += RowUi("Total time", formatDuration((s.totalSec / 60).toInt()))
        r += RowUi("Average time", formatClock(s.avgSec))
        if (s.totalMeters > 0) {
            val (tv, tu) = formatDistance(s.totalMeters.toInt(), ctx.units)
            r += RowUi("Total distance", "$tv $tu")
            s.avgMeters?.let { formatDistance(it.toInt(), ctx.units).let { (v, u) -> r += RowUi("Average distance", "$v $u") } }
        }
        s.avgHr?.let { r += RowUi("Average heart rate", "$it bpm", ColorRole.HEART) }
        s.avgPerf?.let { r += RowUi("Average ${WorkoutMath.perfLabel(kind).lowercase()}", WorkoutMath.perfText(kind, it, ctx.units)) }
        if (s.kcal > 0) r += RowUi("Calories", "${formatInt(s.kcal, ctx.locale)} kcal")
        SportStatsUi(s.sport, r)
    }
    val sport = selectedSport?.takeIf { s -> filtered.any { it.type == s } } ?: stats.firstOrNull { it.totalMeters > 0 }?.sport ?: stats.firstOrNull()?.sport
    val forSport = filtered.filter { it.type == sport }
    val dfmt = DateTimeFormatter.ofPattern("d MMM", ctx.locale)
    val bars = filtered.filter { sport == null || it.type == sport }.map { w ->
        val min = (WorkoutMath.durationSec(w) / 60f)
        BarPoint(null, min, "${w.type.label} · ${WorkoutMath.dateOf(w, ctx.zone).format(dfmt)}", formatClock(WorkoutMath.durationSec(w)), shortLabel = WorkoutMath.dateOf(w, ctx.zone).format(dfmt))
    }
    fun series(title: String, y: YKind, value: (WorkoutRow) -> Double?, text: (Double) -> String, note: String?): LineSpec? {
        val pts = ArrayList<LinePoint>(); val labels = HashMap<Int, String>(); val texts = HashMap<Int, Pair<String, String>>()
        forSport.forEachIndexed { i, w ->
            labels[i] = WorkoutMath.dateOf(w, ctx.zone).format(dfmt)
            value(w)?.let { v -> pts += LinePoint(i + 0.5f, v.toFloat()); texts[i] = "${w.type.label} · ${WorkoutMath.dateOf(w, ctx.zone).format(dfmt)}" to text(v) }
        }
        return if (pts.isEmpty()) null else LineSpec(title, pts, forSport.size.toFloat(), labels, texts, y, note)
    }
    val kind = sport?.let { WorkoutMath.kindOf(it) }
    val perf = kind?.let { k ->
        series("${WorkoutMath.perfLabel(k)} per workout", when (k) { PerfKind.PACE_PER_KM -> YKind.PACE_KM; PerfKind.PACE_PER_100M -> YKind.PACE_100M; PerfKind.SPEED_KMH -> YKind.SPEED },
            { WorkoutMath.perf(it) }, { WorkoutMath.perfText(k, it, ctx.units) }, if (k == PerfKind.SPEED_KMH) "Higher is faster." else "Lower is faster.")
    }
    val hr = series("Average heart rate per workout", YKind.BPM, { it.avgHr?.toDouble() }, { "${it.toInt()} bpm" }, null)
    return WorkoutStatsUi(
        sportsUi, sport, bars, WorkoutStats.durationTrend(filtered.filter { sport == null || it.type == sport }, ctx.today, ctx.zone),
        perf, hr, sport?.let { WorkoutStats.bests(filtered, it, ctx.zone, ctx.units) }.orEmpty(),
        if (perf == null && sport != null) "No distance recorded for ${sport.label.lowercase()} workouts, so pace or speed cannot be shown." else null,
        filtered.any { it.demo },
    )
}

@OptIn(ExperimentalCoroutinesApi::class)
fun workoutDetailPlusFlow(repo: HealthRepository, env: Environment, routes: RouteSource, id: Long): Flow<WorkoutDetailPlusUi?> =
    combine(repo.workout(id), repo.profile) { w, p -> w to p }.flatMapLatest { (w, p) ->
        if (w == null) flowOf(null) else {
            combine(repo.heartRateBetween(w.startMs, w.endMs), routes.route(id)) { hr, route ->
                val ctx = env.context(p)
                val maxHr = (220 - p.age).coerceIn(120, 210)
                val base = WorkoutShaping.detail(w, hr, ctx)
                val e = WorkoutExport(w, hr, route)
                WorkoutDetailPlusUi(
                    base, w, route, WorkoutExporter.available(e), maxHr,
                    "Splits need distance samples over time. The band data imported so far only has a total distance per workout, so splits are not available.",
                    if (w.distanceMeters == null) "No distance was recorded, so there is no pace or speed." else "Only the average is available: the band data has no pace or speed samples over time.",
                    e,
                )
            }
        }
    }.flowOn(Dispatchers.Default)

/** Export payload for [id] (heart rate and route are read again at export time). */
suspend fun loadExport(repo: HealthRepository, routes: RouteSource, id: Long): WorkoutExport? {
    val w = repo.workout(id).first() ?: return null
    return WorkoutExport(w, repo.heartRateBetween(w.startMs, w.endMs).first(), routes.route(id).first())
}
