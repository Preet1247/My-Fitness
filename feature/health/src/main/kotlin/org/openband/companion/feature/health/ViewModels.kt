package org.openband.companion.feature.health

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
    return when (metric) {
        Metric.SLEEP -> repo.sleepNights(sel.range, env.zone).map { Shaping.sleep(sel, it, ctx) }
        Metric.STEPS, Metric.CALORIES -> repo.metric(Metric.STEPS, sel.range, sel.period, env.zone).map { Shaping.activity(metric, sel, it, ctx) }
        Metric.HEART_RATE -> repo.metric(metric, sel.range, sel.period, env.zone).map { Shaping.heartRate(sel, it, ctx) }
        Metric.SPO2 -> repo.metric(metric, sel.range, sel.period, env.zone).map { Shaping.spo2(sel, it, ctx) }
        Metric.STRESS -> repo.metric(metric, sel.range, sel.period, env.zone).map { Shaping.stress(sel, it, ctx) }
    }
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

/** Detail screen with period tabs and a date pager, for one metric. */
@OptIn(ExperimentalCoroutinesApi::class)
class MetricDetailViewModel(
    val metric: Metric,
    private val repo: HealthRepository,
    private val env: Environment = Environment(),
    initialPeriod: Period = Period.DAY,
) : ViewModel() {
    private val _selection = MutableStateFlow(PeriodSelection(initialPeriod, env.today()))
    val selection: StateFlow<PeriodSelection> = _selection

    val ui: StateFlow<DetailUi?> = _selection.flatMapLatest { sel -> detailUi(metric, sel, repo, env) }
        .stateIn(viewModelScope, WhileSubscribed, null)

    fun setPeriod(p: Period) { _selection.value = PeriodSelection(p, _selection.value.anchor) }
    fun previous() { _selection.value = _selection.value.shift(-1) }
    fun next() { val s = _selection.value; if (s.canGoNext(env.today())) _selection.value = s.shift(1) }

    companion object {
        fun factory(metric: Metric, repo: HealthRepository, env: Environment = Environment()) =
            viewModelFactory { initializer { MetricDetailViewModel(metric, repo, env) } }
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
