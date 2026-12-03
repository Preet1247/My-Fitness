package org.openband.companion.feature.analytics

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlin.math.floor
import org.openband.companion.core.database.SportType
import org.openband.companion.core.designsystem.AxisLabel
import org.openband.companion.core.designsystem.ChartEmpty
import org.openband.companion.core.designsystem.CustomRangeDialog
import org.openband.companion.core.designsystem.DistributionBar
import org.openband.companion.core.designsystem.DistributionPart
import org.openband.companion.core.designsystem.HeadlineStat
import org.openband.companion.core.designsystem.IconBadge
import org.openband.companion.core.designsystem.InteractiveBarChart
import org.openband.companion.core.designsystem.InteractiveLineChart
import org.openband.companion.core.designsystem.OBCard
import org.openband.companion.core.designsystem.OBScaffold
import org.openband.companion.core.designsystem.RangeChips
import org.openband.companion.core.designsystem.RefLine
import org.openband.companion.core.designsystem.RouteCanvas
import org.openband.companion.core.designsystem.SectionHeader
import org.openband.companion.core.designsystem.StatsCard
import org.openband.companion.core.designsystem.TrendBadge
import org.openband.companion.feature.health.ColorRole
import org.openband.companion.feature.health.WorkoutItemUi
import org.openband.companion.feature.health.ui.color
import org.openband.companion.feature.health.ui.icon
import org.openband.companion.feature.health.ui.role

/** Date filter chips shared by the workout screens: All time, 30 days, 90 days, Custom. */
private enum class WorkoutRangeChip(val label: String) { ALL("All time"), D30("30 days"), D90("90 days"), CUSTOM("Custom") }

private fun chipOf(f: WorkoutFilter, today: LocalDate): WorkoutRangeChip = when {
    f.from == null && f.toInclusive == null -> WorkoutRangeChip.ALL
    f.toInclusive == today && f.from == today.minusDays(29) -> WorkoutRangeChip.D30
    f.toInclusive == today && f.from == today.minusDays(89) -> WorkoutRangeChip.D90
    else -> WorkoutRangeChip.CUSTOM
}

@Composable
private fun WorkoutFilters(
    filter: WorkoutFilter,
    sports: List<SportType>,
    today: LocalDate,
    singleSport: SportType?,
    onSport: (SportType) -> Unit,
    onClearSports: (() -> Unit)?,
    onRange: (LocalDate?, LocalDate?) -> Unit,
) {
    var picker by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (onClearSports != null) FilterChip(filter.sports.isEmpty(), onClearSports, { Text("All sports") })
        sports.forEach { s ->
            val selected = if (singleSport != null) singleSport == s else s in filter.sports
            FilterChip(selected, { onSport(s) }, { Text(s.label) })
        }
    }
    val chips = WorkoutRangeChip.entries
    RangeChips(chips.map { it.label }, chipOf(filter, today).ordinal, { i ->
        when (chips[i]) {
            WorkoutRangeChip.ALL -> onRange(null, null)
            WorkoutRangeChip.D30 -> onRange(today.minusDays(29), today)
            WorkoutRangeChip.D90 -> onRange(today.minusDays(89), today)
            WorkoutRangeChip.CUSTOM -> picker = true
        }
    })
    if (picker) CustomRangeDialog(filter.from ?: today.minusDays(29), filter.toInclusive ?: today, today, { s, e -> picker = false; onRange(s, e) }, { picker = false })
}

// ------------------------------------------------------------------------------------------------ history

@Composable
fun WorkoutHistoryScreen(
    ui: WorkoutHistoryUi?,
    filter: WorkoutFilter,
    today: LocalDate,
    onToggleSport: (SportType) -> Unit,
    onClearSports: () -> Unit,
    onRange: (LocalDate?, LocalDate?) -> Unit,
    onOpenWorkout: (Long) -> Unit,
    onOpenStats: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OBScaffold("Workout history", onBack, modifier, actions = {
        IconButton(onOpenStats) { Icon(Icons.Rounded.Insights, "Workout statistics") }
    }) {
        if (ui == null) return@OBScaffold
        WorkoutFilters(filter, ui.sportsPresent, today, null, onToggleSport, onClearSports, onRange)
        DemoBanner(ui.demo)
        if (ui.count == 0) { EmptyCard("No workouts match", "Change the sport or date filter. Workouts recorded on your band appear here after a sync."); return@OBScaffold }
        Text(ui.totals, style = MaterialTheme.typography.titleSmall)
        ui.groups.forEach { g ->
            Text(g.title, Modifier.padding(start = 4.dp, top = 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            g.items.forEach { WorkoutRowCard(it) { onOpenWorkout(it.id) } }
        }
    }
}

@Composable
private fun WorkoutRowCard(w: WorkoutItemUi, onClick: () -> Unit) {
    OBCard(Modifier.fillMaxWidth(), onClick = onClick, contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(w.sport.icon(), w.sport.role().color(), size = 46.dp)
            Column(Modifier.padding(start = 14.dp).weight(1f)) {
                Text(w.title, style = MaterialTheme.typography.titleMedium)
                Text(w.whenText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(w.duration, style = MaterialTheme.typography.titleMedium)
                if (w.detail.isNotEmpty()) Text(w.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------ statistics

private fun YKind.formatter(): (Float) -> String = when (this) {
    YKind.PACE_KM, YKind.PACE_100M -> { v -> "%d:%02d".format(v.toInt() / 60, v.toInt() % 60) }
    YKind.SPEED -> { v -> "%.1f".format(v) }
    YKind.BPM -> { v -> v.toInt().toString() }
}

@Composable
private fun SpecChart(spec: LineSpec, color: androidx.compose.ui.graphics.Color) {
    val n = spec.xMax.toInt().coerceAtLeast(1)
    InteractiveLineChart(
        spec.points, 0f, spec.xMax, (0 until n).map { AxisLabel(it + 0.5f, spec.labels[it].orEmpty()) }, color, gap = Float.MAX_VALUE,
        yFormat = spec.y.formatter(), showDots = n <= 40, defaultVisibleSpan = 31f.coerceAtMost(spec.xMax), snapUnit = 1f, minSpan = 5f, valueHeader = spec.title,
        tooltip = { p -> spec.texts[floor(p.x).toInt()] ?: ("" to p.y.toInt().toString()) },
    )
}

@Composable
fun WorkoutStatsScreen(
    ui: WorkoutStatsUi?,
    filter: WorkoutFilter,
    today: LocalDate,
    sportsPresent: List<SportType>,
    onSport: (SportType) -> Unit,
    onRange: (LocalDate?, LocalDate?) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OBScaffold("Workout statistics", onBack, modifier) {
        if (ui == null) return@OBScaffold
        if (ui.sports.isEmpty()) {
            WorkoutFilters(filter, sportsPresent, today, null, onSport, null, onRange)
            EmptyCard("No workouts to analyse", "Statistics appear once workouts have been recorded in the selected period."); return@OBScaffold
        }
        WorkoutFilters(filter, ui.sports.map { it.sport }, today, ui.selected, onSport, null, onRange)
        DemoBanner(ui.demo)
        val accent = (ui.selected?.role() ?: ColorRole.WORKOUT).color()
        OBCard(Modifier.fillMaxWidth()) {
            Text("Duration trend${ui.selected?.let { " · ${it.label}" } ?: ""}", style = MaterialTheme.typography.titleMedium)
            ui.durationTrend?.let { TrendBadge(it, "avg duration, last 30 days vs the 30 before", Modifier.padding(top = 8.dp)) }
            Box(Modifier.padding(top = 12.dp)) {
                InteractiveBarChart(ui.durationBars, accent, yFormat = { v -> "${v.toInt()}m" }, valueHeader = "Duration", summary = null)
            }
        }
        OBCard(Modifier.fillMaxWidth()) {
            Text("Performance${ui.selected?.let { " · ${it.label}" } ?: ""}", style = MaterialTheme.typography.titleMedium)
            if (ui.perf != null) {
                Text(ui.perf.title + (ui.perf.note?.let { " · $it" } ?: ""), Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Box(Modifier.padding(top = 12.dp)) { SpecChart(ui.perf, accent) }
            } else ChartEmpty(ui.perfUnavailable ?: "No pace or speed data", 120.dp)
            if (ui.hr != null) {
                Text(ui.hr.title, Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleSmall)
                Box(Modifier.padding(top = 8.dp)) { SpecChart(ui.hr, ColorRole.HEART.color()) }
            }
        }
        if (ui.bests.isNotEmpty()) {
            val fmt = java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy")
            StatsCard(ui.bests.map { Triple(it.title, "${it.value} · ${it.date.format(fmt)}${if (it.demo) " (demo)" else ""}", null) }, title = "Personal bests${ui.selected?.let { " · ${it.label}" } ?: ""}")
        }
        SectionHeader("Per sport")
        ui.sports.forEach { s ->
            StatsCard(s.rows.map { Triple(it.label, it.value, it.role?.color()) }, title = s.sport.label)
        }
        Text("Average pace and speed need at least ${MIN_PACE_DISTANCE_M} m of recorded distance. Heart rate is averaged from recorded samples during each workout.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ------------------------------------------------------------------------------------------------ detail

@Composable
fun WorkoutDetailPlusScreen(ui: WorkoutDetailPlusUi?, onExport: (ExportFormat) -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier) {
    OBScaffold(ui?.base?.title ?: "Workout", onBack, modifier) {
        if (ui == null) { EmptyCard("Workout not found", "It may have been removed."); return@OBScaffold }
        val b = ui.base
        val accent = b.sport.role().color()
        DemoBanner(ui.workout.demo)
        OBCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(b.sport.icon(), accent, size = 52.dp)
                Column(Modifier.padding(start = 14.dp)) {
                    Text(b.title, style = MaterialTheme.typography.titleLarge)
                    Text(b.whenText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                b.tiles.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth()) {
                        pair.forEach { t -> Box(Modifier.weight(1f)) { HeadlineStat(t.value, t.unit, t.label, color = accent) } }
                        if (pair.size == 1) Box(Modifier.weight(1f)) {}
                    }
                }
            }
        }
        OBCard(Modifier.fillMaxWidth()) {
            Text("Heart rate with zones", style = MaterialTheme.typography.titleMedium)
            val c = b.hr
            if (c == null) ChartEmpty("No heart-rate data for this workout", 160.dp) else {
                val zoneLines = listOf(0.6f to "Fat burn", 0.7f to "Aerobic", 0.8f to "Peak").map { (f, n) -> RefLine(ui.maxHr * f, "$n ${(ui.maxHr * f).toInt()}") }
                Box(Modifier.padding(top = 12.dp)) {
                    InteractiveLineChart(
                        c.points, c.xMin, c.xMax, c.xLabels, ColorRole.HEART.color(), yMin = 50f, yMax = (ui.maxHr + 5).toFloat(), gap = c.gap, refLines = zoneLines,
                        tooltip = { p -> "${p.x.toInt()} min" to "${p.y.toInt()} bpm" }, valueHeader = "bpm",
                    )
                }
                Text("Zone lines use a maximum of ${ui.maxHr} bpm (220 minus your age), a rough estimate.", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        b.zones?.let { z ->
            OBCard(Modifier.fillMaxWidth()) {
                Text(z.title, Modifier.padding(bottom = 14.dp), style = MaterialTheme.typography.titleMedium)
                DistributionBar(z.parts.map { DistributionPart(it.label, it.fraction, it.role.color(), it.text) })
            }
        }
        if (b.hrRows.isNotEmpty()) StatsCard(b.hrRows.map { Triple(it.label, it.value, it.role?.color()) }, title = "Heart rate")
        if (ui.route.isNotEmpty()) {
            OBCard(Modifier.fillMaxWidth()) {
                Text("Route", style = MaterialTheme.typography.titleMedium)
                Box(Modifier.padding(top = 12.dp)) { RouteCanvas(ui.route.map { org.openband.companion.core.designsystem.GeoPoint(it.lat, it.lon) }, accent) }
                Text("Drawn from the recorded GPS points. No map tiles are loaded; nothing leaves your device.", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        OBCard(Modifier.fillMaxWidth()) {
            Text("Pace, speed and splits", style = MaterialTheme.typography.titleMedium)
            Text(ui.paceNote, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(ui.splitsNote, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (ui.route.isEmpty()) Text("There is no route for this workout: the band's GPS data is not imported yet, so the route is hidden.", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OBCard(Modifier.fillMaxWidth()) {
            Text("Export", style = MaterialTheme.typography.titleMedium)
            Text("Saved only where you choose, through the system file picker. The file contains health data.", Modifier.padding(top = 4.dp, bottom = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ui.exports.forEach { f -> FilledTonalButton({ onExport(f) }) { Icon(Icons.Rounded.FileDownload, null, Modifier.padding(end = 6.dp)); Text(f.label) } }
            }
            if (ExportFormat.entries.any { it.needsRoute && it !in ui.exports }) Text("GPX and TCX need a recorded route.", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
