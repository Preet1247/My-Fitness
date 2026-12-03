package org.openband.companion.feature.analytics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import org.openband.companion.core.database.SportType
import org.openband.companion.feature.health.DataSource
import org.openband.companion.feature.health.DateRange
import org.openband.companion.feature.health.Environment
import org.openband.companion.feature.health.HealthRepository
import org.openband.companion.feature.health.PeriodSelection
import org.openband.companion.feature.health.QuickRange

private val WhileSubscribed = SharingStarted.WhileSubscribed(5_000)

@OptIn(ExperimentalCoroutinesApi::class)
class HubViewModel(private val repo: HealthRepository, private val env: Environment) : ViewModel() {
    private val kind = MutableStateFlow(SummaryKind.WEEK)
    private val anchor = MutableStateFlow(env.today())
    val ui: StateFlow<HubUi?> = combine(kind, anchor) { k, a -> k to a }.flatMapLatest { (k, a) -> hubFlow(repo, env, k, a) }.stateIn(viewModelScope, WhileSubscribed, null)

    fun setKind(k: SummaryKind) { kind.value = k }
    fun previous() { anchor.value = PeriodSelection(kind.value.period, anchor.value).shift(-1).anchor }
    fun next() { val s = PeriodSelection(kind.value.period, anchor.value); if (s.canGoNext(env.today())) anchor.value = s.shift(1).anchor }
}

class RecordsViewModel(repo: HealthRepository, env: Environment) : ViewModel() {
    val ui: StateFlow<RecordsUi?> = recordsFlow(repo, env).stateIn(viewModelScope, WhileSubscribed, null)
}

@OptIn(ExperimentalCoroutinesApi::class)
class GoalHistoryViewModel(private val repo: HealthRepository, private val env: Environment) : ViewModel() {
    val days = MutableStateFlow(90)
    val ui: StateFlow<GoalHistoryUi?> = days.flatMapLatest { goalHistoryFlow(repo, env, it) }.stateIn(viewModelScope, WhileSubscribed, null)
}

@OptIn(ExperimentalCoroutinesApi::class)
class CalendarViewModel(private val repo: HealthRepository, private val env: Environment) : ViewModel() {
    val months = MutableStateFlow(3)
    val ui: StateFlow<CalendarScreenUi?> = months.flatMapLatest { calendarFlow(repo, env, it) }.stateIn(viewModelScope, WhileSubscribed, null)
}

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModel(private val repo: HealthRepository, private val env: Environment) : ViewModel() {
    val state = MutableStateFlow(SearchState(sel = PeriodSelection.quick(QuickRange.LAST_30, env.today())))
    val result: StateFlow<SearchResultUi?> = state.flatMapLatest { searchFlow(repo, env, it) }.stateIn(viewModelScope, WhileSubscribed, null)
    fun today(): LocalDate = env.today()

    private fun with(
        field: SearchField? = null, sel: PeriodSelection? = null, min: String? = null, max: String? = null, source: DataSource? = null, resetThresholds: Boolean = false,
    ) {
        val s = state.value
        state.value = SearchState(
            field ?: s.field, sel ?: s.sel, if (resetThresholds) "" else min ?: s.minText, if (resetThresholds) "" else max ?: s.maxText, source ?: s.source,
        )
    }

    fun setField(f: SearchField) = with(field = f, resetThresholds = true)
    fun setQuick(q: QuickRange) = with(sel = PeriodSelection.quick(q, env.today()))
    fun setCustom(s: LocalDate, e: LocalDate) = with(sel = PeriodSelection.quick(QuickRange.CUSTOM, env.today(), DateRange(s, e.plusDays(1))))
    fun setMin(t: String) = with(min = t)
    fun setMax(t: String) = with(max = t)
    fun setSource(s: DataSource) = with(source = s)
}

/** Workout history and statistics share one filter. Heart-rate averages are loaded once per workout change. */
class WorkoutAnalyticsViewModel(repo: HealthRepository, private val env: Environment) : ViewModel() {
    val filter = MutableStateFlow(WorkoutFilter())
    private val sport = MutableStateFlow<SportType?>(null)
    private val rows = repo.workoutsWithHr().stateIn(viewModelScope, WhileSubscribed, emptyList())

    val history: StateFlow<WorkoutHistoryUi?> = combine(rows, filter, repo.profile) { r, f, p -> workoutHistory(r, f, env.context(p)) }
        .flowOn(Dispatchers.Default).stateIn(viewModelScope, WhileSubscribed, null)
    val stats: StateFlow<WorkoutStatsUi?> = combine(rows, filter, sport, repo.profile) { r, f, s, p -> workoutStats(r, f, s, env.context(p)) }
        .flowOn(Dispatchers.Default).stateIn(viewModelScope, WhileSubscribed, null)
    val sportsPresent: StateFlow<List<SportType>> = rows.map { r -> r.map { it.type }.distinct().sortedBy { it.ordinal } }.stateIn(viewModelScope, WhileSubscribed, emptyList())

    fun today(): LocalDate = env.today()
    fun toggleSport(s: SportType) { val f = filter.value; filter.value = f.copy(sports = if (s in f.sports) f.sports - s else f.sports + s) }
    fun clearSports() { filter.value = filter.value.copy(sports = emptySet()) }
    fun selectSport(s: SportType) { sport.value = s }
    fun setRange(from: LocalDate?, to: LocalDate?) { filter.value = filter.value.copy(from = from, toInclusive = to) }
}

class WorkoutDetailViewModel(repo: HealthRepository, env: Environment, routes: RouteSource, id: Long) : ViewModel() {
    val ui: StateFlow<WorkoutDetailPlusUi?> = workoutDetailPlusFlow(repo, env, routes, id).stateIn(viewModelScope, WhileSubscribed, null)
}
