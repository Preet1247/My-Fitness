package org.openband.companion.feature.health

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import org.openband.companion.core.database.UserProfile

/** Clock and zone are injected so tests and screenshots are deterministic. */
class Environment(val zone: ZoneId = ZoneId.systemDefault(), val clock: () -> Long = System::currentTimeMillis) {
    fun context(profile: UserProfile) = ShapeContext(zone, clock(), profile)
    fun today() = Instant.ofEpochMilli(clock()).atZone(zone).toLocalDate()
}

private val WhileSubscribed = SharingStarted.WhileSubscribed(5_000)

/** Shapes the Health (today) tab from a repository. Shared by the ViewModel and by tests. */
fun todayUi(repo: HealthRepository, env: Environment): Flow<HealthUi> {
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
    return combine(inputs, repo.profile, repo.hasDemoData) { i, p, d -> TodayShaping.shape(i, env.context(p), d) }
}

/** Shapes one detail screen. Shared by the ViewModel and by tests. */
fun detailUi(metric: Metric, sel: PeriodSelection, repo: HealthRepository, env: Environment): Flow<DetailUi> =
    repo.profile.flatMapLatest { profile -> detailUi(metric, sel, repo, env, profile) }

@OptIn(ExperimentalCoroutinesApi::class)
private fun detailUi(metric: Metric, sel: PeriodSelection, repo: HealthRepository, env: Environment, profile: UserProfile): Flow<DetailUi> {
    val ctx = env.context(profile)
    if (sel.period == Period.RANGE || metric == Metric.DISTANCE) return rangeUi(metric, sel, repo, env, ctx)
    return when (metric) {
        Metric.SLEEP -> repo.sleepNights(sel.range, env.zone).map { Shaping.sleep(sel, it, ctx) }
        Metric.STEPS, Metric.CALORIES, Metric.DISTANCE -> repo.metric(Metric.STEPS, sel.range, sel.period, env.zone).map { Shaping.activity(metric, sel, it, ctx) }
        Metric.HEART_RATE -> repo.metric(metric, sel.range, sel.period, env.zone).map { Shaping.heartRate(sel, it, ctx) }
        Metric.SPO2 -> repo.metric(metric, sel.range, sel.period, env.zone).map { Shaping.spo2(sel, it, ctx) }
        Metric.STRESS -> repo.metric(metric, sel.range, sel.period, env.zone).map { Shaping.stress(sel, it, ctx) }
    }
}

/** Multi-day shaping from local-day aggregates; the heavy work runs on Dispatchers.Default. */
private fun rangeUi(metric: Metric, sel: PeriodSelection, repo: HealthRepository, env: Environment, ctx: ShapeContext): Flow<DetailUi> {
    val zone = env.zone
    val r = sel.range
    val pr = sel.previousRange()
    val flow: Flow<DetailUi> = when (metric) {
        Metric.SLEEP -> combine(repo.sleepNights(r, zone), repo.sleepNights(pr, zone), repo.hasDemoData) { a, b, d ->
            RangeShaping.shape(metric, RangeInput(sel, nights = a, prevNights = b, demo = d), ctx)
        }
        Metric.STEPS, Metric.DISTANCE, Metric.CALORIES -> {
            val needHourly = metric == Metric.STEPS || r.dayCount == 1
            combine(
                repo.daily(Metric.STEPS, r, zone), repo.daily(Metric.STEPS, pr, zone),
                if (needHourly) repo.stepsByHour(r, zone) else flowOf(HourlyProfile.EMPTY), repo.hasDemoData,
            ) { a, b, h, d -> RangeShaping.shape(metric, RangeInput(sel, a, b, hourly = h, demo = d), ctx) }
        }
        Metric.HEART_RATE -> {
            val restingOk = r.dayCount <= 400
            combine(
                repo.daily(metric, r, zone), repo.daily(metric, pr, zone),
                if (restingOk) repo.restingHrDaily(r, zone) else flowOf(emptyList()),
                if (restingOk) repo.restingHrDaily(pr, zone) else flowOf(emptyList()), repo.hasDemoData,
            ) { a, b, rc, rp, d -> RangeShaping.shape(metric, RangeInput(sel, a, b, resting = rc, prevResting = rp, demo = d), ctx) }
        }
        Metric.SPO2, Metric.STRESS -> combine(repo.daily(metric, r, zone), repo.daily(metric, pr, zone), repo.hasDemoData) { a, b, d ->
            RangeShaping.shape(metric, RangeInput(sel, a, b, demo = d), ctx)
        }
    }
    return flow.flowOn(Dispatchers.Default)
}

fun workoutDetailUi(repo: HealthRepository, env: Environment, id: Long): Flow<WorkoutDetailUi?> =
    combine(repo.workout(id), repo.profile) { w, p -> w to p }.flatMapLatest { (w, p) ->
        if (w == null) flowOf(null) else repo.heartRateBetween(w.startMs, w.endMs).map { WorkoutShaping.detail(w, it, env.context(p)) }
    }

fun workoutListUi(repo: HealthRepository, env: Environment): Flow<WorkoutListUi> =
    combine(repo.workouts(), repo.profile) { w, p -> WorkoutShaping.list(w, env.context(p)) }

/** Health (today) tab. */
class HealthViewModel(repo: HealthRepository, env: Environment = Environment()) : ViewModel() {
    val ui: StateFlow<HealthUi?> = todayUi(repo, env).stateIn(viewModelScope, WhileSubscribed, null)
}

/** Detail screen with period tabs, quick range chips and a date pager, for one metric. Recent results are cached per selection. */
@OptIn(ExperimentalCoroutinesApi::class)
class MetricDetailViewModel(
    val metric: Metric,
    private val repo: HealthRepository,
    private val env: Environment = Environment(),
    initialPeriod: Period = Period.DAY,
    initialQuick: QuickRange? = null,
) : ViewModel() {
    private val _selection = MutableStateFlow(
        initialQuick?.let { PeriodSelection.quick(it, env.today()) } ?: PeriodSelection(initialPeriod, env.today()),
    )
    val selection: StateFlow<PeriodSelection> = _selection

    /** Last results per selection (LRU, 24 entries): going back to a range shows it instantly while it refreshes. */
    private val cache = object : LinkedHashMap<PeriodSelection, DetailUi>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<PeriodSelection, DetailUi>?) = size > 24
    }

    val ui: StateFlow<DetailUi?> = _selection.flatMapLatest { sel ->
        flow {
            synchronized(cache) { cache[sel] }?.let { emit(it) }
            emitAll(detailUi(metric, sel, repo, env).onEach { synchronized(cache) { cache[sel] = it } })
        }
    }.stateIn(viewModelScope, WhileSubscribed, null)

    fun setPeriod(p: Period) { _selection.value = PeriodSelection(p, _selection.value.anchor) }
    fun setQuick(q: QuickRange) { if (q != QuickRange.CUSTOM) _selection.value = PeriodSelection.quick(q, env.today()) }
    /** Custom range, inclusive of both dates. */
    fun setCustom(start: java.time.LocalDate, endInclusive: java.time.LocalDate) {
        _selection.value = PeriodSelection.quick(QuickRange.CUSTOM, env.today(), DateRange(start, endInclusive.plusDays(1)))
    }
    fun today(): java.time.LocalDate = env.today()
    fun previous() { _selection.value = _selection.value.shift(-1) }
    fun next() { val s = _selection.value; if (s.canGoNext(env.today())) _selection.value = s.shift(1) }

    companion object {
        fun factory(metric: Metric, repo: HealthRepository, env: Environment = Environment(), initialQuick: QuickRange? = null) =
            viewModelFactory { initializer { MetricDetailViewModel(metric, repo, env, initialQuick = initialQuick) } }
    }
}

class WorkoutViewModel(private val repo: HealthRepository, private val env: Environment = Environment()) : ViewModel() {
    val ui: StateFlow<WorkoutListUi?> = workoutListUi(repo, env).stateIn(viewModelScope, WhileSubscribed, null)

    fun detail(id: Long): Flow<WorkoutDetailUi?> = workoutDetailUi(repo, env, id)

    companion object {
        fun factory(repo: HealthRepository, env: Environment = Environment()) = viewModelFactory { initializer { WorkoutViewModel(repo, env) } }
    }
}

/** For callers that build one factory per tab. */
fun healthViewModelFactory(repo: HealthRepository, env: Environment = Environment()) = viewModelFactory { initializer { HealthViewModel(repo, env) } }
