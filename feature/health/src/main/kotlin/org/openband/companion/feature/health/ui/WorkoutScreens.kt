package org.openband.companion.feature.health.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.DirectionsBike
import androidx.compose.material.icons.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pool
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.openband.companion.core.database.SportType
import org.openband.companion.core.designsystem.AxisLabel
import org.openband.companion.core.designsystem.DistributionBar
import org.openband.companion.core.designsystem.DistributionPart
import org.openband.companion.core.designsystem.HeadlineStat
import org.openband.companion.core.designsystem.IconBadge
import org.openband.companion.core.designsystem.LineChart
import org.openband.companion.core.designsystem.OBCard
import org.openband.companion.core.designsystem.OBScaffold
import org.openband.companion.core.designsystem.ScreenPadding
import org.openband.companion.core.designsystem.SectionHeader
import org.openband.companion.core.designsystem.StatsCard
import org.openband.companion.feature.health.ColorRole
import org.openband.companion.feature.health.WorkoutDetailUi
import org.openband.companion.feature.health.WorkoutItemUi
import org.openband.companion.feature.health.WorkoutListUi

fun SportType.icon(): ImageVector = when (this) {
    SportType.RUNNING -> Icons.Rounded.DirectionsRun
    SportType.WALKING -> Icons.AutoMirrored.Rounded.DirectionsWalk
    SportType.CYCLING -> Icons.Rounded.DirectionsBike
    SportType.INDOOR -> Icons.Rounded.Home
    SportType.SWIMMING -> Icons.Rounded.Pool
    SportType.STRENGTH -> Icons.Rounded.FitnessCenter
    SportType.YOGA -> Icons.Rounded.Spa
    SportType.OTHER -> Icons.Rounded.MoreHoriz
}

fun SportType.role(): ColorRole = when (this) {
    SportType.RUNNING -> ColorRole.CALORIES
    SportType.WALKING -> ColorRole.STEPS
    SportType.CYCLING -> ColorRole.SPO2
    SportType.INDOOR -> ColorRole.ACTIVE
    SportType.SWIMMING -> ColorRole.ZONE1
    SportType.STRENGTH -> ColorRole.WORKOUT
    SportType.YOGA -> ColorRole.REM
    SportType.OTHER -> ColorRole.NEUTRAL
}

/** Workout tab: start cards (informational), weekly summary and history grouped by month. */
@Composable
fun WorkoutScreen(
    ui: WorkoutListUi?,
    onOpenWorkout: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onOpenHistory: (() -> Unit)? = null,
) {
    var startDialog by rememberSaveable { mutableStateOf<String?>(null) }
    androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
    Column(
        modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = ScreenPadding).padding(top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Workout", style = MaterialTheme.typography.headlineSmall)
        if (ui != null) {
            OBCard(Modifier.fillMaxWidth()) {
                Text("This week", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SummaryTile("Workouts", ui.weekCount.toString(), Modifier.weight(1f))
                    SummaryTile("Time", ui.weekDuration, Modifier.weight(1f))
                    SummaryTile("Calories", "${ui.weekKcal}", Modifier.weight(1f), "kcal")
                }
            }
        }
        if (onOpenHistory != null) {
            OBCard(Modifier.fillMaxWidth(), onClick = onOpenHistory) {
                Text("History and statistics", style = MaterialTheme.typography.titleMedium)
                Text("Filter by sport and date, compare totals, export CSV/JSON/GPX/TCX", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        SectionHeader("Start a workout")
        val sports = SportType.entries
        sports.chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { s ->
                    SportCard(s, Modifier.weight(1f)) { startDialog = s.label }
                }
            }
        }
        SectionHeader("History")
        if (ui == null || ui.groups.isEmpty()) {
            OBCard(Modifier.fillMaxWidth()) {
                Text("No workouts yet", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Workouts recorded on your band appear here after a sync.",
                    Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            ui.groups.forEach { g ->
                Text(g.title, Modifier.padding(start = 4.dp, top = 4.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                g.items.forEach { WorkoutRowCard(it) { onOpenWorkout(it.id) } }
            }
        }
    }
    }
    startDialog?.let { sport ->
        AlertDialog(
            onDismissRequest = { startDialog = null },
            icon = { IconBadge(Icons.Rounded.Bolt, MaterialTheme.colorScheme.primary, size = 44.dp) },
            title = { Text("Start $sport") },
            text = { Text("Starting workouts from the phone needs a connected band. Connect a band in the Device tab first; this is not available yet.") },
            confirmButton = { TextButton(onClick = { startDialog = null }) { Text("OK") } },
        )
    }
}

@Composable
private fun SummaryTile(label: String, value: String, modifier: Modifier = Modifier, unit: String? = null) {
    Column(modifier) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, style = MaterialTheme.typography.headlineSmall)
            if (unit != null) Text(" $unit", Modifier.padding(bottom = 3.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SportCard(sport: SportType, modifier: Modifier, onClick: () -> Unit) {
    OBCard(modifier, onClick = onClick, contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 14.dp, horizontal = 4.dp)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            IconBadge(sport.icon(), sport.role().color(), size = 44.dp)
            Text(sport.label, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 1)
        }
    }
}

@Composable
private fun WorkoutRowCard(w: WorkoutItemUi, onClick: () -> Unit) {
    OBCard(Modifier.fillMaxWidth(), onClick = onClick, contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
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

/** Workout detail: key numbers, heart-rate chart, zones. */
@Composable
fun WorkoutDetailScreen(ui: WorkoutDetailUi?, onBack: () -> Unit, modifier: Modifier = Modifier) {
    OBScaffold(ui?.title ?: "Workout", onBack, modifier) {
        if (ui == null) {
            OBCard(Modifier.fillMaxWidth()) { Text("Workout not found", style = MaterialTheme.typography.titleMedium) }
            return@OBScaffold
        }
        OBCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(ui.sport.icon(), ui.sport.role().color(), size = 52.dp)
                Column(Modifier.padding(start = 14.dp)) {
                    Text(ui.title, style = MaterialTheme.typography.titleLarge)
                    Text(ui.whenText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                ui.tiles.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth()) {
                        pair.forEach { t ->
                            Box(Modifier.weight(1f)) { HeadlineStat(t.value, t.unit, t.label, color = ui.sport.role().color()) }
                        }
                        if (pair.size == 1) Box(Modifier.weight(1f)) {}
                    }
                }
            }
        }
        OBCard(Modifier.fillMaxWidth()) {
            Text("Heart rate", Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.titleMedium)
            val c = ui.hr
            if (c == null) {
                org.openband.companion.core.designsystem.ChartEmpty("No heart-rate data for this workout", 160.dp)
            } else {
                LineChart(
                    c.points, c.xMin, c.xMax, c.xLabels, ColorRole.HEART.color(), height = 220.dp, yMin = c.yMin, yMax = c.yMax, gap = c.gap,
                    tooltip = { p -> "${p.x.toInt()} min" to "${p.y.toInt()} bpm" },
                )
            }
        }
        ui.zones?.let { z ->
            OBCard(Modifier.fillMaxWidth()) {
                Text(z.title, Modifier.padding(bottom = 14.dp), style = MaterialTheme.typography.titleMedium)
                DistributionBar(z.parts.map { DistributionPart(it.label, it.fraction, it.role.color(), it.text) })
            }
        }
        if (ui.hrRows.isNotEmpty()) StatsCard(ui.hrRows.map { Triple(it.label, it.value, it.role?.color()) }, title = "Heart rate")
    }
}
