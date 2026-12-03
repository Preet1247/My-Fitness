package org.openband.companion.feature.analytics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import org.openband.companion.core.designsystem.ActivityCalendar
import org.openband.companion.core.designsystem.CustomRangeDialog
import org.openband.companion.core.designsystem.DatePager
import org.openband.companion.core.designsystem.GroupDivider
import org.openband.companion.core.designsystem.IconBadge
import org.openband.companion.core.designsystem.InfoBanner
import org.openband.companion.core.designsystem.InteractiveBarChart
import org.openband.companion.core.designsystem.OBCard
import org.openband.companion.core.designsystem.OBScaffold
import org.openband.companion.core.designsystem.RangeChips
import org.openband.companion.core.designsystem.SectionHeader
import org.openband.companion.core.designsystem.SegmentedTabs
import org.openband.companion.core.designsystem.SettingsGroup
import org.openband.companion.core.designsystem.SettingsRow
import org.openband.companion.core.designsystem.TrendBadge
import org.openband.companion.feature.health.DataSource
import org.openband.companion.feature.health.Metric
import org.openband.companion.feature.health.QuickRange
import org.openband.companion.feature.health.ui.color
import org.openband.companion.feature.health.ui.icon
import org.openband.companion.feature.health.ui.role

/** Navigation targets of the analytics module. The app host maps these strings to [AnalyticsDestination]. */
object AnalyticsRoutes {
    const val HUB = "analytics"
    const val RECORDS = "analytics:records"
    const val GOALS = "analytics:goals"
    const val CALENDAR = "analytics:calendar"
    const val SEARCH = "analytics:search"
    const val WORKOUT_HISTORY = "analytics:workouts"
    const val WORKOUT_STATS = "analytics:workout-stats"
    private const val WORKOUT_PREFIX = "analytics:workout:"

    fun workout(id: Long) = "$WORKOUT_PREFIX$id"
    fun workoutIdOf(route: String): Long? = route.takeIf { it.startsWith(WORKOUT_PREFIX) }?.removePrefix(WORKOUT_PREFIX)?.toLongOrNull()
    fun isAnalytics(route: String) = route == HUB || route.startsWith("analytics:")
    fun metric(m: Metric) = "metric:${m.name}"
}

@Composable
internal fun DemoBanner(show: Boolean) {
    if (show) InfoBanner("Includes demo data. Remove it in Me > Data.", Icons.Rounded.Science, MaterialTheme.colorScheme.tertiary)
}

@Composable
internal fun EmptyCard(title: String, text: String) {
    OBCard(Modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(text, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ------------------------------------------------------------------------------------------------ hub

@Composable
fun AnalyticsHubScreen(
    ui: HubUi?,
    onKind: (SummaryKind) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onOpen: (String) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    OBScaffold("Analytics", onBack, modifier) {
        val kinds = SummaryKind.entries
        SegmentedTabs(kinds.map { it.label }, ui?.summary?.kind?.ordinal ?: 0, { onKind(kinds[it]) })
        if (ui == null) return@OBScaffold
        DatePager(ui.summary.rangeLabel, onPrev, onNext, ui.summary.canGoNext)
        DemoBanner(ui.demo)
        if (ui.summary.isEmpty) EmptyCard("No data in this period", "Nothing was recorded for this period yet. Sync your band, or pick another period.")
        else OBCard(Modifier.fillMaxWidth()) {
            ui.summary.items.chunked(2).forEachIndexed { i, pair ->
                Row(Modifier.fillMaxWidth().padding(top = if (i == 0) 0.dp else 18.dp)) {
                    pair.forEach { SummaryTile(it, Modifier.weight(1f)) }
                    if (pair.size == 1) Box(Modifier.weight(1f)) {}
                }
            }
        }
        SettingsGroup(header = "Explore") {
            SettingsRow("Personal records", subtitle = "Best days, nights and workouts", icon = Icons.Rounded.EmojiEvents, iconColor = MaterialTheme.colorScheme.tertiary, onClick = { onOpen(AnalyticsRoutes.RECORDS) })
            GroupDivider()
            SettingsRow("Goal history", subtitle = "Streaks and how often you hit your goals", icon = Icons.Rounded.Flag, onClick = { onOpen(AnalyticsRoutes.GOALS) })
            GroupDivider()
            SettingsRow("Activity calendar", subtitle = "Steps per day as a heat map", icon = Icons.Rounded.CalendarMonth, onClick = { onOpen(AnalyticsRoutes.CALENDAR) })
            GroupDivider()
            SettingsRow("Search health data", subtitle = "Find days by metric, range and value", icon = Icons.Rounded.Search, onClick = { onOpen(AnalyticsRoutes.SEARCH) })
            if (ui.hasWorkouts) {
                GroupDivider()
                SettingsRow("Workout history", subtitle = "Filter by sport and date", icon = Icons.AutoMirrored.Rounded.List, onClick = { onOpen(AnalyticsRoutes.WORKOUT_HISTORY) })
                GroupDivider()
                SettingsRow("Workout statistics", subtitle = "Per-sport totals, trends and bests", icon = Icons.Rounded.FitnessCenter, onClick = { onOpen(AnalyticsRoutes.WORKOUT_STATS) })
            }
        }
        val available = ui.metrics.filter { it.available }
        if (available.isNotEmpty()) {
            SettingsGroup(header = "Trends and charts") {
                available.forEachIndexed { i, m ->
                    if (i > 0) GroupDivider()
                    SettingsRow(m.title, icon = m.metric.icon(), iconColor = m.metric.role().color(), onClick = { onOpen(AnalyticsRoutes.metric(m.metric)) })
                }
            }
        }
        val hidden = ui.metrics.filter { !it.available }
        if (hidden.isNotEmpty()) {
            OBCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Rounded.Insights, MaterialTheme.colorScheme.outline, size = 30.dp)
                    Text("Not available yet", Modifier.padding(start = 10.dp), style = MaterialTheme.typography.titleSmall)
                }
                Text("Charts are only shown for metrics with recorded data.", Modifier.padding(top = 6.dp, bottom = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                hidden.forEach { m ->
                    Column(Modifier.padding(top = 8.dp)) {
                        Text(m.title, style = MaterialTheme.typography.bodyLarge)
                        Text(m.reason.orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryTile(item: SummaryItem, modifier: Modifier = Modifier) {
    Column(modifier.padding(end = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(item.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (item.estimated) Text(" · estimated", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(item.value, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.headlineSmall, color = item.role.color())
        item.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        item.trend?.let { TrendBadge(it.trend, it.caption, Modifier.padding(top = 6.dp)) }
    }
}

// ------------------------------------------------------------------------------------------------ records

@Composable
fun PersonalRecordsScreen(ui: RecordsUi?, onBack: () -> Unit, onOpenWorkouts: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    OBScaffold("Personal records", onBack, modifier) {
        if (ui == null) return@OBScaffold
        DemoBanner(ui.demo)
        if (ui.items.isEmpty()) {
            EmptyCard("No records yet", "Records appear once steps, sleep, heart rate or workouts have been recorded.")
            return@OBScaffold
        }
        val fmt = DateTimeFormatter.ofPattern("EEE d MMM yyyy")
        val general = ui.items.filter { it.sport == null || it.title == "Longest workout" }
        val perSport = ui.items.filter { it.sport != null && it.title != "Longest workout" }
        OBCard(Modifier.fillMaxWidth()) {
            general.forEachIndexed { i, r ->
                if (i > 0) androidx.compose.material3.HorizontalDivider(Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                RecordRow(r, fmt)
            }
        }
        if (perSport.isNotEmpty()) {
            SectionHeader("Fastest pace per sport")
            OBCard(Modifier.fillMaxWidth()) {
                perSport.forEachIndexed { i, r ->
                    if (i > 0) androidx.compose.material3.HorizontalDivider(Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    RecordRow(r, fmt)
                }
            }
        }
        Text(
            "Records come from recorded data only. Resting heart rate is an app-side estimate. Demo data is never mixed into records once real data exists.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RecordRow(r: RecordItem, fmt: DateTimeFormatter) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        r.sport?.let { IconBadge(it.icon(), it.role().color(), Modifier.padding(end = 14.dp), size = 40.dp) }
            ?: IconBadge(Icons.Rounded.EmojiEvents, MaterialTheme.colorScheme.tertiary, Modifier.padding(end = 14.dp), size = 40.dp)
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(if (r.sport != null && r.title != "Longest workout") "${r.sport.label}" else r.title, style = MaterialTheme.typography.titleSmall)
            Text(
                listOfNotNull(if (r.sport != null && r.title != "Longest workout") r.title else r.note, r.date.format(fmt), if (r.demo) "demo data" else null).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(r.value, style = MaterialTheme.typography.titleMedium)
    }
}

// ------------------------------------------------------------------------------------------------ goals

@Composable
fun GoalHistoryScreen(ui: GoalHistoryUi?, onDays: (Int) -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier, initialDays: Int = 90) {
    OBScaffold("Goal history", onBack, modifier) {
        val options = listOf(30, 90, 365)
        RangeChips(listOf("30 days", "90 days", "1 year"), options.indexOf(ui?.days ?: initialDays), { onDays(options[it]) })
        if (ui == null) return@OBScaffold
        Text(ui.rangeLabel, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        DemoBanner(ui.demo)
        if (ui.cards.isEmpty()) { EmptyCard("No goal data", "Goal history needs recorded steps or sleep in this period."); return@OBScaffold }
        ui.cards.forEach { c ->
            OBCard(Modifier.fillMaxWidth()) {
                Text(c.title, style = MaterialTheme.typography.titleMedium)
                Text("Goal ${c.goalText}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val s = c.stats
                if (s != null) {
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                        Stat("Goal met", s.percentMet?.let { "$it%" } ?: "–", "${s.daysMet} of ${s.daysTracked} days", c.role.color(), Modifier.weight(1f))
                        Stat("Current streak", "${s.currentStreak}", if (s.currentStreak == 1) "day" else "days", c.role.color(), Modifier.weight(1f))
                        Stat("Longest streak", "${s.longestStreak}", if (s.longestStreak == 1) "day" else "days", c.role.color(), Modifier.weight(1f))
                    }
                    if (s.longestStreak > 0 && s.longestStart != null && s.longestEnd != null) {
                        val f = DateTimeFormatter.ofPattern("d MMM")
                        Text("Longest streak: ${s.longestStart.format(f)} – ${s.longestEnd.format(f)}", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                c.unitNote?.let { Text(it, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                val fmt: (Float) -> String = if (c.yHours) ({ v: Float -> "${(v / 60f).toInt()}h" }) else ({ v: Float -> org.openband.companion.core.designsystem.axisNumber(v) })
                Box(Modifier.padding(top = 12.dp)) {
                    InteractiveBarChart(c.bars, c.role.color(), goal = c.goal, yFormat = fmt, valueHeader = c.title)
                }
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, sub: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.headlineSmall, color = color)
        Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ------------------------------------------------------------------------------------------------ calendar

@Composable
fun ActivityCalendarScreen(ui: CalendarScreenUi?, months: Int, onMonths: (Int) -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier, initialSelected: LocalDate? = null) {
    OBScaffold("Activity calendar", onBack, modifier) {
        val options = listOf(1, 3, 6)
        RangeChips(listOf("This month", "3 months", "6 months"), options.indexOf(months), { onMonths(options[it]) })
        if (ui == null) return@OBScaffold
        DemoBanner(ui.demo)
        if (!ui.hasData) { EmptyCard("No step data", "Steps per day appear here after your band has synced."); return@OBScaffold }
        var sel by remember(ui) { mutableStateOf(initialSelected) }
        OBCard(Modifier.fillMaxWidth()) {
            ActivityCalendar(ui.cells, MaterialTheme.colorScheme.primary.let { org.openband.companion.feature.health.ColorRole.STEPS.color() }, ui.goal, selectedDate = sel, onSelect = { sel = it })
        }
    }
}

// ------------------------------------------------------------------------------------------------ search

@Composable
fun HealthSearchScreen(
    state: SearchState,
    result: SearchResultUi?,
    today: LocalDate,
    onField: (SearchField) -> Unit,
    onQuick: (QuickRange) -> Unit,
    onCustom: (LocalDate, LocalDate) -> Unit,
    onMin: (String) -> Unit,
    onMax: (String) -> Unit,
    onSource: (DataSource) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var picker by remember { mutableStateOf(false) }
    OBScaffold("Search health data", onBack, modifier) {
        OBCard(Modifier.fillMaxWidth()) {
            Text("Metric", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SearchField.entries.forEach { f -> FilterChip(state.field == f, { onField(f) }, { Text(f.label) }) }
            }
            Text("Date range", Modifier.padding(top = 14.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val quicks = listOf(QuickRange.LAST_7, QuickRange.LAST_30, QuickRange.LAST_90, QuickRange.CUSTOM)
            RangeChips(quicks.map { it.label }, quicks.indexOf(state.sel.quick(today)), { i -> if (quicks[i] == QuickRange.CUSTOM) picker = true else onQuick(quicks[i]) }, Modifier.padding(top = 6.dp))
            val unit = if (state.field == SearchField.SLEEP_MINUTES) "hours" else state.field.unit
            Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(state.minText, onMin, Modifier.weight(1f), label = { Text("At least ($unit)") }, singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal))
                OutlinedTextField(state.maxText, onMax, Modifier.weight(1f), label = { Text("At most ($unit)") }, singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal))
            }
            Text("Data", Modifier.padding(top = 14.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            RangeChips(listOf("All", "Real only", "Demo only"), state.source.ordinal, { onSource(DataSource.entries[it]) }, Modifier.padding(top = 6.dp))
        }
        if (picker) CustomRangeDialog(state.sel.range.start, state.sel.range.endExclusive.minusDays(1), today, { s, e -> picker = false; onCustom(s, e) }, { picker = false })
        if (result == null) return@OBScaffold
        Text("${result.hits.size} matching days · ${result.rangeLabel}", style = MaterialTheme.typography.titleSmall)
        if (result.hits.isEmpty()) { EmptyCard("No days match", "Try a wider date range or looser value limits. Days without recorded data are never matched."); return@OBScaffold }
        result.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        val fmt = DateTimeFormatter.ofPattern("EEE d MMM yyyy")
        OBCard(Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
            result.hits.take(200).forEach { h ->
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(h.date.format(fmt), style = MaterialTheme.typography.bodyLarge)
                        if (h.demo) Text("demo data", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                    }
                    Text(h.text, style = MaterialTheme.typography.titleSmall)
                }
                androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }
            if (result.hits.size > 200) Text("Showing the 200 most recent matches.", Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodySmall)
        }
    }
}
