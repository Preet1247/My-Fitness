package org.openband.companion.feature.health

import org.openband.companion.core.designsystem.AxisLabel
import org.openband.companion.core.designsystem.BarPoint
import org.openband.companion.core.designsystem.LaneSegment
import org.openband.companion.core.designsystem.LinePoint
import org.openband.companion.core.designsystem.RangePoint
import org.openband.companion.core.designsystem.RefLine
import org.openband.companion.core.designsystem.StackedBarPoint

enum class YFormat { PLAIN, HOURS, PERCENT }

/** The chart a detail screen draws. Plain data: the UI maps [ColorRole]s to theme colours. */
sealed interface ChartUi {
    data class Bars(
        val bars: List<BarPoint>,
        val goal: Float? = null,
        val colorRoles: List<ColorRole>? = null,
        val yFormat: YFormat = YFormat.PLAIN,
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
    ) : ChartUi

    data class Ranges(val items: List<RangePoint>, val yFormat: YFormat = YFormat.PLAIN) : ChartUi

    data class Stacked(val bars: List<StackedBarPoint>, val roles: List<ColorRole>, val yFormat: YFormat, val yStep: Float?) : ChartUi

    data class Hypnogram(val segments: List<LaneSegment>, val xMin: Float, val xMax: Float, val xLabels: List<AxisLabel>) : ChartUi
}

data class Headline(val value: String, val unit: String?, val caption: String, val badge: String? = null)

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
