package org.openband.companion.feature.health

import java.time.LocalDate
import org.openband.companion.core.designsystem.AxisLabel
import org.openband.companion.core.designsystem.CalendarCell
import org.openband.companion.core.designsystem.Trend
import org.openband.companion.core.designsystem.BarPoint
import org.openband.companion.core.designsystem.LaneSegment
import org.openband.companion.core.designsystem.LinePoint
import org.openband.companion.core.designsystem.RangePoint
import org.openband.companion.core.designsystem.RefLine
import org.openband.companion.core.designsystem.StackedBarPoint

enum class YFormat { PLAIN, HOURS, PERCENT }

/** How a [ChartUi.Line] tooltip title/value is written. DAILY series carry their own text per day in [ChartUi.Line.dayTexts] (key = day index = floor(x)). */
enum class TooltipKind { CLOCK_BPM, CLOCK_PERCENT, DAILY }

/** The chart a detail screen draws. Plain data: the UI maps [ColorRole]s to theme colours. */
sealed interface ChartUi {
    data class Bars(
        val bars: List<BarPoint>,
        val goal: Float? = null,
        val colorRoles: List<ColorRole>? = null,
        val yFormat: YFormat = YFormat.PLAIN,
        /** Bars shown before scrolling (the latest ones); longer series scroll and zoom. */
        val defaultVisible: Int = 31,
        val valueHeader: String = "Value",
    ) : ChartUi

    data class Line(
        val points: List<LinePoint>,
        val xMin: Float,
        val xMax: Float,
        val xLabels: List<AxisLabel>,
        val gap: Float,
        val refLines: List<RefLine> = emptyList(),
        val yMin: Float? = null,
        val yMax: Float? = null,
        val showDots: Boolean = false,
        val yFormat: YFormat = YFormat.PLAIN,
        /** Previous period shifted onto this period's x axis (ghost line); null = none. */
        val compare: List<LinePoint>? = null,
        val defaultVisibleSpan: Float? = null,
        val snapUnit: Float = 0f,
        val tooltipKind: TooltipKind = TooltipKind.CLOCK_BPM,
        val valueHeader: String = "Value",
        val dayTexts: Map<Int, Pair<String, String>> = emptyMap(),
    ) : ChartUi

    data class Ranges(val items: List<RangePoint>, val yFormat: YFormat = YFormat.PLAIN) : ChartUi

    data class Stacked(val bars: List<StackedBarPoint>, val roles: List<ColorRole>, val yFormat: YFormat, val yStep: Float?) : ChartUi

    /** Steps-per-day heat-map calendar. */
    data class Calendar(val cells: List<CalendarCell>, val goal: Float?, val unitLabel: String = "steps") : ChartUi

    data class Hypnogram(val segments: List<LaneSegment>, val xMin: Float, val xMax: Float, val xLabels: List<AxisLabel>) : ChartUi
}

data class Headline(val value: String, val unit: String?, val caption: String, val badge: String? = null)

/** "↑ 12%" versus the previous period; [caption] reads "vs previous 30 days". */
data class TrendUi(val trend: Trend, val caption: String)

/** Extra block under the main chart: a titled chart and/or distribution with an explanatory note. */
data class SectionUi(
    val title: String,
    val chart: ChartUi? = null,
    val distribution: DistributionUi? = null,
    val rows: List<RowUi> = emptyList(),
    val note: String? = null,
    val trend: TrendUi? = null,
)

data class PartUi(val label: String, val fraction: Float, val role: ColorRole, val text: String)

data class DistributionUi(val title: String, val parts: List<PartUi>)

data class RowUi(val label: String, val value: String, val role: ColorRole? = null)

/** Everything a detail screen shows for one metric and one period. */
data class DetailUi(
    val metric: Metric,
    val selection: PeriodSelection,
    val rangeLabel: String,
    val canGoNext: Boolean,
    val headline: Headline,
    val chart: ChartUi,
    val distribution: DistributionUi?,
    val rows: List<RowUi>,
    val explainerTitle: String,
    val explainer: String,
    val hasData: Boolean,
    /** Period-vs-previous trend of the headline value, when computable. */
    val trend: TrendUi? = null,
    /** Additional charts (hourly distribution, resting trend, stage distribution, calendar ...). */
    val sections: List<SectionUi> = emptyList(),
    /** Visible label when the numbers are app-side estimates, e.g. "Estimated from steps x stride length". */
    val estimateNote: String? = null,
    /** True when generated demo rows are part of the data. */
    val demo: Boolean = false,
    /** Label for the comparison overlay, e.g. "Previous 30 days". */
    val compareLabel: String = "Previous period",
    /** Short reason shown instead of charts when the metric has no recorded data. */
    val emptyReason: String? = null,
)

/** Today overview. */
data class RingUi(val label: String, val value: String, val goal: String, val progress: Float, val role: ColorRole)

data class CardUi(
    val metric: Metric?,
    val title: String,
    val value: String,
    val unit: String?,
    val caption: String,
    val role: ColorRole,
    val spark: List<Float?>,
    val barSpark: Boolean = false,
)

data class HealthUi(
    val dateLabel: String,
    val greeting: String,
    val rings: List<RingUi>,
    val cards: List<CardUi>,
    val demo: Boolean,
    val hasAnyData: Boolean,
)
