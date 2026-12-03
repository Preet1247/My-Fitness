package org.openband.companion.feature.health.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDate
import kotlin.math.floor
import org.openband.companion.core.designsystem.ActivityCalendar
import org.openband.companion.core.designsystem.ChartEmpty
import org.openband.companion.core.designsystem.CustomRangeDialog
import org.openband.companion.core.designsystem.DatePager
import org.openband.companion.core.designsystem.DistributionBar
import org.openband.companion.core.designsystem.DistributionPart
import org.openband.companion.core.designsystem.ExplainerText
import org.openband.companion.core.designsystem.HeadlineStat
import org.openband.companion.core.designsystem.InfoBanner
import org.openband.companion.core.designsystem.InteractiveBarChart
import org.openband.companion.core.designsystem.InteractiveLineChart
import org.openband.companion.core.designsystem.LaneTimelineChart
import org.openband.companion.core.designsystem.LegendDot
import org.openband.companion.core.designsystem.OBCard
import org.openband.companion.core.designsystem.OBScaffold
import org.openband.companion.core.designsystem.RangeBarChart
import org.openband.companion.core.designsystem.RangeChips
import org.openband.companion.core.designsystem.SegmentedTabs
import org.openband.companion.core.designsystem.StackedBarChart
import org.openband.companion.core.designsystem.StatsCard
import org.openband.companion.core.designsystem.TrendBadge
import org.openband.companion.feature.health.ChartUi
import org.openband.companion.feature.health.ColorRole
import org.openband.companion.feature.health.DetailUi
import org.openband.companion.feature.health.DistributionUi
import org.openband.companion.feature.health.Metric
import org.openband.companion.feature.health.MetricDetailViewModel
import org.openband.companion.feature.health.Period
import org.openband.companion.feature.health.QuickRange
import org.openband.companion.feature.health.SectionUi
import org.openband.companion.feature.health.TooltipKind

private val CalendarPeriods = listOf(Period.DAY, Period.WEEK, Period.MONTH, Period.YEAR)

/** Stateful wrapper: collects the ViewModel and renders [MetricDetailContent]. Route: `metric:<NAME>` (see [Metric.parse]). */
@Composable
fun MetricDetailScreen(viewModel: MetricDetailViewModel, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    MetricDetailContent(
        metric = viewModel.metric, ui = ui, onBack = onBack,
        onPeriod = viewModel::setPeriod, onPrev = viewModel::previous, onNext = viewModel::next, modifier = modifier,
        onQuick = viewModel::setQuick, onCustom = viewModel::setCustom, today = viewModel.today(),
    )
}

/**
 * Shared scaffold of all metric detail screens: period tabs, quick-range chips (Today, Yesterday, 7/30/90 days,
 * Custom picker), date pager that steps by the range length, headline with trend vs the previous period, the main
 * chart (scroll / zoom / compare / data table) and extra sections.
 */
@Composable
fun MetricDetailContent(
    metric: Metric,
    ui: DetailUi?,
    onBack: () -> Unit,
    onPeriod: (Period) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    initialSelectedBar: Int? = null,
    onQuick: (QuickRange) -> Unit = {},
    onCustom: (LocalDate, LocalDate) -> Unit = { _, _ -> },
    today: LocalDate = LocalDate.now(),
    initialShowPicker: Boolean = false,
) {
    val accent = metric.role().color()
    var showPicker by remember { mutableStateOf(initialShowPicker) }
    OBScaffold(metric.title, onBack, modifier) {
        SegmentedTabs(CalendarPeriods.map { it.label }, CalendarPeriods.indexOf(ui?.selection?.period), { onPeriod(CalendarPeriods[it]) }, accent = accent)
        RangeChips(QuickRange.entries.map { it.label }, ui?.selection?.quick(today)?.ordinal ?: -1, { i ->
            val q = QuickRange.entries[i]
            if (q == QuickRange.CUSTOM) showPicker = true else onQuick(q)
        })
        if (ui == null) return@OBScaffold
        if (showPicker) {
            CustomRangeDialog(
                ui.selection.range.start, ui.selection.range.endExclusive.minusDays(1), today,
                onConfirm = { s, e -> showPicker = false; onCustom(s, e) }, onDismiss = { showPicker = false },
            )
        }
        DatePager(ui.rangeLabel, onPrev, onNext, ui.canGoNext)
        if (ui.demo) InfoBanner("Includes demo data. Remove it in Me > Data.", Icons.Rounded.Science, MaterialTheme.colorScheme.tertiary)
        OBCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                HeadlineStat(ui.headline.value, ui.headline.unit, ui.headline.caption, Modifier.weight(1f), color = accent)
                ui.headline.badge?.let { Pill(it, accent) }
            }
            ui.trend?.let { TrendBadge(it.trend, it.caption, Modifier.padding(top = 8.dp)) }
            ui.estimateNote?.let { Text(it, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Box(Modifier.padding(top = 12.dp)) {
                if (!ui.hasData && ui.emptyReason != null) ChartEmpty(ui.emptyReason, 180.dp) else DetailChart(ui, initialSelectedBar)
            }
            if (ui.chart is ChartUi.Stacked) {
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    listOf("Deep" to ColorRole.DEEP, "Light" to ColorRole.LIGHT, "REM" to ColorRole.REM, "Awake" to ColorRole.AWAKE)
                        .forEach { (l, r) -> LegendDot(r.color(), l) }
                }
            }
            if (ui.chart is ChartUi.Bars && ui.chart.colorRoles != null && ui.chart.bars.any { it.segments != null }) StageLegend()
        }
        ui.distribution?.let { DistributionCard(it) }
        if (ui.hasData) ui.sections.forEach { SectionCard(ui, it, accent) }
        if (ui.rows.isNotEmpty()) StatsCard(ui.rows.map { Triple(it.label, it.value, it.role?.color()) }, title = "Statistics")
        ExplainerText(ui.explainer, title = ui.explainerTitle)
    }
}

@Composable
private fun StageLegend() {
    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        listOf("Deep" to ColorRole.DEEP, "Light" to ColorRole.LIGHT, "REM" to ColorRole.REM, "Awake" to ColorRole.AWAKE).forEach { (l, r) -> LegendDot(r.color(), l) }
    }
}

@Composable
private fun SectionCard(ui: DetailUi, s: SectionUi, accent: androidx.compose.ui.graphics.Color) {
    OBCard(Modifier.fillMaxWidth()) {
        Text(s.title, style = MaterialTheme.typography.titleMedium)
        s.trend?.let { TrendBadge(it.trend, it.caption, Modifier.padding(top = 8.dp)) }
        s.chart?.let { c ->
            Box(Modifier.padding(top = 12.dp)) { ChartView(ui, c, accent, null) }
            if (c is ChartUi.Bars && c.colorRoles != null && c.bars.any { it.segments != null }) StageLegend()
        }
        s.distribution?.let { d ->
            Box(Modifier.padding(top = 14.dp)) { DistributionBar(d.parts.map { DistributionPart(it.label, it.fraction, it.role.color(), it.text) }) }
        }
        if (s.rows.isNotEmpty()) Column(Modifier.padding(top = 8.dp)) { s.rows.forEach { org.openband.companion.core.designsystem.StatRow(it.label, it.value, dot = it.role?.color()) } }
        s.note?.let { Text(it, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun Pill(text: String, color: androidx.compose.ui.graphics.Color) {
    Surface(shape = CircleShape, color = color.copy(alpha = 0.15f)) {
        Text(text, Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge, color = color)
    }
}

@Composable
private fun DistributionCard(d: DistributionUi) {
    OBCard(Modifier.fillMaxWidth()) {
        Text(d.title, Modifier.padding(bottom = 14.dp), style = MaterialTheme.typography.titleMedium)
        val parts = d.parts.map { DistributionPart(it.label, it.fraction, it.role.color(), it.text) }
        DistributionBar(parts)
    }
}

@Composable
fun DetailChart(ui: DetailUi, initialSelected: Int? = null) = ChartView(ui, ui.chart, ui.metric.role().color(), initialSelected)

@Composable
private fun ChartView(ui: DetailUi, chart: ChartUi, accent: androidx.compose.ui.graphics.Color, initialSelected: Int?) {
    when (val c = chart) {
        is ChartUi.Bars -> {
            val colors = c.colorRoles?.map { it.color() }
            InteractiveBarChart(
                c.bars, accent, goal = c.goal, barColors = colors, yFormat = c.yFormat.formatter(), height = 220.dp, initialSelected = initialSelected,
                defaultVisible = c.defaultVisible, compareLabel = ui.compareLabel, valueHeader = c.valueHeader,
            )
        }
        is ChartUi.Line -> {
            val tooltip = remember(c, ui.metric) {
                { p: org.openband.companion.core.designsystem.LinePoint ->
                    when (c.tooltipKind) {
                        TooltipKind.DAILY -> c.dayTexts[floor(p.x).toInt()] ?: ("" to p.y.toInt().toString())
                        else -> lineTooltip(ui.metric, p.x, p.y)
                    }
                }
            }
            InteractiveLineChart(
                c.points, c.xMin, c.xMax, c.xLabels, accent, height = 220.dp, yMin = c.yMin, yMax = c.yMax, gap = c.gap,
                refLines = c.refLines, showDots = c.showDots, yFormat = c.yFormat.formatter(), tooltip = tooltip,
                initialSelected = initialSelected, compare = c.compare, compareLabel = ui.compareLabel,
                defaultVisibleSpan = c.defaultVisibleSpan, snapUnit = c.snapUnit, minSpan = if (c.snapUnit > 0f) 7f else 0f, valueHeader = c.valueHeader,
            )
        }
        is ChartUi.Ranges -> RangeBarChart(c.items, accent, height = 220.dp, yFormat = c.yFormat.formatter(), initialSelected = initialSelected)
        is ChartUi.Stacked -> StackedBarChart(c.bars, c.roles.map { it.color() }, height = 220.dp, yFormat = c.yFormat.formatter(), yStep = c.yStep, initialSelected = initialSelected)
        is ChartUi.Calendar -> {
            var sel by remember(c) { mutableStateOf<LocalDate?>(null) }
            ActivityCalendar(c.cells, accent, c.goal, unitLabel = c.unitLabel, selectedDate = sel, onSelect = { sel = it })
        }
        is ChartUi.Hypnogram -> {
            LaneTimelineChart(
                c.segments, c.xMin, c.xMax, c.xLabels, listOf("Awake", "REM", "Light", "Deep"),
                listOf(ColorRole.AWAKE, ColorRole.REM, ColorRole.LIGHT, ColorRole.DEEP).map { it.color() },
                height = 230.dp, initialSelected = initialSelected,
            )
        }
    }
}

private fun lineTooltip(metric: Metric, xMinutes: Float, y: Float): Pair<String, String> {
    val m = xMinutes.toInt()
    val unit = if (metric == Metric.SPO2) "%" else " bpm"
    return "%02d:%02d".format(m / 60 % 24, m % 60) to "${y.toInt()}$unit"
}
