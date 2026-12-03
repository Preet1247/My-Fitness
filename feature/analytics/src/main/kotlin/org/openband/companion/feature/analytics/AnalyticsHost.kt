package org.openband.companion.feature.analytics

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.openband.companion.feature.health.Environment
import org.openband.companion.feature.health.HealthRepository

/**
 * Single entry point for the app's router: renders the analytics screen for [route] (see [AnalyticsRoutes]).
 * Use it when [AnalyticsRoutes.isAnalytics] is true. Metric detail screens stay `metric:<NAME>` (feature:health);
 * [onNavigate] receives such routes too (e.g. `metric:DISTANCE`) plus [AnalyticsRoutes.workout] routes.
 */
@Composable
fun AnalyticsDestination(
    route: String,
    repo: HealthRepository,
    env: Environment,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    routes: RouteSource = NoRouteSource,
) {
    val workoutId = AnalyticsRoutes.workoutIdOf(route)
    when {
        workoutId != null -> {
            val vm: WorkoutDetailViewModel = viewModel(key = route, factory = viewModelFactory { initializer { WorkoutDetailViewModel(repo, env, routes, workoutId) } })
            WorkoutDetailRoute(vm, onBack, modifier)
        }
        route == AnalyticsRoutes.RECORDS -> {
            val vm: RecordsViewModel = viewModel(key = route, factory = viewModelFactory { initializer { RecordsViewModel(repo, env) } })
            val ui by vm.ui.collectAsStateWithLifecycle()
            PersonalRecordsScreen(ui, onBack, modifier = modifier)
        }
        route == AnalyticsRoutes.GOALS -> {
            val vm: GoalHistoryViewModel = viewModel(key = route, factory = viewModelFactory { initializer { GoalHistoryViewModel(repo, env) } })
            val ui by vm.ui.collectAsStateWithLifecycle()
            GoalHistoryScreen(ui, { vm.days.value = it }, onBack, modifier)
        }
        route == AnalyticsRoutes.CALENDAR -> {
            val vm: CalendarViewModel = viewModel(key = route, factory = viewModelFactory { initializer { CalendarViewModel(repo, env) } })
            val ui by vm.ui.collectAsStateWithLifecycle()
            val months by vm.months.collectAsStateWithLifecycle()
            ActivityCalendarScreen(ui, months, { vm.months.value = it }, onBack, modifier)
        }
        route == AnalyticsRoutes.SEARCH -> {
            val vm: SearchViewModel = viewModel(key = route, factory = viewModelFactory { initializer { SearchViewModel(repo, env) } })
            val state by vm.state.collectAsStateWithLifecycle()
            val result by vm.result.collectAsStateWithLifecycle()
            HealthSearchScreen(state, result, vm.today(), vm::setField, vm::setQuick, vm::setCustom, vm::setMin, vm::setMax, vm::setSource, onBack, modifier)
        }
        route == AnalyticsRoutes.WORKOUT_HISTORY || route == AnalyticsRoutes.WORKOUT_STATS -> {
            // one ViewModel for both so the filter survives switching between them
            val vm: WorkoutAnalyticsViewModel = viewModel(key = "analytics:workouts", factory = viewModelFactory { initializer { WorkoutAnalyticsViewModel(repo, env) } })
            val filter by vm.filter.collectAsStateWithLifecycle()
            if (route == AnalyticsRoutes.WORKOUT_HISTORY) {
                val ui by vm.history.collectAsStateWithLifecycle()
                WorkoutHistoryScreen(ui, filter, vm.today(), vm::toggleSport, vm::clearSports, vm::setRange, { onNavigate(AnalyticsRoutes.workout(it)) }, { onNavigate(AnalyticsRoutes.WORKOUT_STATS) }, onBack, modifier)
            } else {
                val ui by vm.stats.collectAsStateWithLifecycle()
                val present by vm.sportsPresent.collectAsStateWithLifecycle()
                WorkoutStatsScreen(ui, filter, vm.today(), present, vm::selectSport, vm::setRange, onBack, modifier)
            }
        }
        else -> {
            val vm: HubViewModel = viewModel(key = AnalyticsRoutes.HUB, factory = viewModelFactory { initializer { HubViewModel(repo, env) } })
            val ui by vm.ui.collectAsStateWithLifecycle()
            AnalyticsHubScreen(ui, vm::setKind, vm::previous, vm::next, onNavigate, onBack, modifier)
        }
    }
}

/** Workout detail with export through the Storage Access Framework: nothing is written until the user picks a location. */
@Composable
fun WorkoutDetailRoute(vm: WorkoutDetailViewModel, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<ExportFormat?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val f = pending
        val e = ui?.export
        pending = null
        if (uri != null && f != null && e != null) scope.launch {
            val text = withContext(Dispatchers.Default) { WorkoutExporter.build(e, f) }
            val ok = text != null && withContext(Dispatchers.IO) {
                runCatching { ctx.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null }.getOrDefault(false)
            }
            Toast.makeText(ctx, if (ok) "Exported ${f.label}" else "Export failed", Toast.LENGTH_SHORT).show()
        }
    }
    WorkoutDetailPlusScreen(ui, onExport = { f -> ui?.export?.let { pending = f; launcher.launch(WorkoutExporter.fileName(it, f)) } }, onBack = onBack, modifier = modifier)
}
