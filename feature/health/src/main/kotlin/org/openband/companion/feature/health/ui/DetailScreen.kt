package org.openband.companion.feature.health.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.openband.companion.core.designsystem.BarChart
import org.openband.companion.core.designsystem.DatePager
import org.openband.companion.core.designsystem.DistributionBar
import org.openband.companion.core.designsystem.DistributionPart
import org.openband.companion.core.designsystem.ExplainerText
import org.openband.companion.core.designsystem.HeadlineStat
import org.openband.companion.core.designsystem.LaneTimelineChart
import org.openband.companion.core.designsystem.LegendDot
import org.openband.companion.core.designsystem.LineChart
import org.openband.companion.core.designsystem.OBCard
import org.openband.companion.core.designsystem.OBScaffold
import org.openband.companion.core.designsystem.RangeBarChart
import org.openband.companion.core.designsystem.SegmentedTabs
import org.openband.companion.core.designsystem.StackedBarChart
import org.openband.companion.core.designsystem.StatsCard
import org.openband.companion.feature.health.ChartUi
import org.openband.companion.feature.health.DetailUi
import org.openband.companion.feature.health.DistributionUi
import org.openband.companion.feature.health.Metric
import org.openband.companion.feature.health.MetricDetailViewModel
import org.openband.companion.feature.health.Period

/** Stateful wrapper: collects the ViewModel and renders [MetricDetailContent]. */
@Composable
fun MetricDetailScreen(viewModel: MetricDetailViewModel, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    MetricDetailContent(
        metric = viewModel.metric, ui = ui, onBack = onBack,
        onPeriod = viewModel::setPeriod, onPrev = viewModel::previous, onNext = viewModel::next, modifier = modifier,
    )
}

/** Shared scaffold of all six detail screens: tabs, date pager, headline, chart, statistics, explainer. */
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
) {
    val accent = metric.role().color()
    OBScaffold(metric.title, onBack, modifier) {
        val periods = Period.entries
        SegmentedTabs(periods.map { it.label }, ui?.selection?.period?.ordinal ?: 0, { onPeriod(periods[it]) }, accent = accent)
        if (ui == null) return@OBScaffold
        DatePager(ui.rangeLabel, onPrev, onNext, ui.canGoNext)
        OBCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                HeadlineStat(ui.headline.value, ui.headline.unit, ui.headline.caption, Modifier.weight(1f), color = accent)
                ui.headline.badge?.let { Pill(it, accent) }
            }
            Box(Modifier.padding(top = 12.dp)) { DetailChart(ui, initialSelectedBar) }
            if (ui.chart is ChartUi.Stacked) {
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    listOf("Deep" to org.openband.companion.feature.health.ColorRole.DEEP, "Light" to org.openband.companion.feature.health.ColorRole.LIGHT,
                        "REM" to org.openband.companion.feature.health.ColorRole.REM, "Awake" to org.openband.companion.feature.health.ColorRole.AWAKE)
                        .forEach { (l, r) -> LegendDot(r.color(), l) }
                }
            }
        }
        ui.distribution?.let { DistributionCard(it) }
        if (ui.rows.isNotEmpty()) StatsCard(ui.rows.map { Triple(it.label, it.value, it.role?.color()) }, title = "Statistics")
        ExplainerText(ui.explainer, title = ui.explainerTitle)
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
fun DetailChart(ui: DetailUi, initialSelected: Int? = null) {
    val accent = ui.metric.role().color()
    when (val c = ui.chart) {
        is ChartUi.Bars -> {
            val colors = c.colorRoles?.map { it.color() }
            BarChart(c.bars, accent, goal = c.goal, barColors = colors, yFormat = c.yFormat.formatter(), height = 220.dp, initialSelected = initialSelected)
        }
        is ChartUi.Line -> LineChart(
            c.points, c.xMin, c.xMax, c.xLabels, accent, height = 220.dp, yMin = c.yMin, yMax = c.yMax, gap = c.gap,
            refLines = c.refLines, showDots = c.showDots, yFormat = c.yFormat.formatter(),
            tooltip = remember(c, ui.metric) { { p -> lineTooltip(ui.metric, p.x, p.y) } },
            initialSelected = initialSelected,
        )
        is ChartUi.Ranges -> RangeBarChart(c.items, accent, height = 220.dp, yFormat = c.yFormat.formatter(), initialSelected = initialSelected)
        is ChartUi.Stacked -> StackedBarChart(c.bars, c.roles.map { it.color() }, height = 220.dp, yFormat = c.yFormat.formatter(), yStep = c.yStep, initialSelected = initialSelected)
        is ChartUi.Hypnogram -> {
            LaneTimelineChart(
                c.segments, c.xMin, c.xMax, c.xLabels, listOf("Awake", "REM", "Light", "Deep"),
                listOf(org.openband.companion.feature.health.ColorRole.AWAKE, org.openband.companion.feature.health.ColorRole.REM,
                    org.openband.companion.feature.health.ColorRole.LIGHT, org.openband.companion.feature.health.ColorRole.DEEP).map { it.color() },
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
