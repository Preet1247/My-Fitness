package org.openband.companion.core.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min

private const val EMPTY_DEFAULT = "No data for this period"

/** One bar. [label] is drawn under the bar when not null (the caller decides which bars get a label). */
@Immutable
data class BarPoint(
    val label: String?,
    val value: Float,
    val tooltipTitle: String,
    val tooltipValue: String,
    /** Index into the chart's `barColors` when per-bar colours are used (e.g. stress levels). */
    val colorIndex: Int? = null,
    /** Short axis label candidate used by the adaptive axis of [InteractiveBarChart] (falls back to [label]). */
    val shortLabel: String? = null,
    /** Previous-period value at the same position (ghost bar); null = none. */
    val compareValue: Float? = null,
    val compareText: String? = null,
    /** When set the bar is drawn stacked (bottom-up) with the chart's `barColors`; [value] is their sum. */
    val segments: List<Float>? = null,
)

/** Vertical gradient bars with grid, right-hand axis labels, optional goal line and tap/drag tooltip. */
@Composable
fun BarChart(
    bars: List<BarPoint>,
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 200.dp,
    goal: Float? = null,
    yFormat: (Float) -> String = ::axisNumber,
    emptyText: String = EMPTY_DEFAULT,
    initialSelected: Int? = null,
    barColors: List<Color>? = null,
) {
    if (bars.isEmpty() || bars.all { it.value <= 0f }) { ChartEmpty(emptyText, height, modifier); return }
    val style = rememberChartStyle()
    val measurer = rememberMeasurer()
    val density = LocalDensity.current.density
    var selected by remember(bars) { mutableStateOf(initialSelected?.takeIf { bars.getOrNull(it)?.value?.let { v -> v > 0f } == true }) }
    var widthPx by remember { mutableFloatStateOf(0f) }
    val progress = remember(bars) { Animatable(0f) }
    LaunchedEffect(bars) { progress.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
    val maxV = max(bars.maxOf { it.value }, goal ?: 0f)
    val scale = remember(maxV) { niceScale(0f, maxV * 1.04f, 5, includeZero = true) }
    val rightG = 40f * density
    val bottomG = 26f * density
    val topG = 8f * density

    Canvas(
        modifier.fillMaxWidth().height(height)
            .onSizeChanged { widthPx = it.width.toFloat() }
            .scrubInput(bars) { x ->
                val pw = (widthPx - rightG).coerceAtLeast(1f)
                val i = ((x / pw) * bars.size).toInt().coerceIn(0, bars.size - 1)
                if (bars[i].value > 0f) selected = i
            },
    ) {
        val plotR = size.width - rightG
        val plotB = size.height - bottomG
        val plotH = plotB - topG
        fun yOf(v: Float) = plotB - (v - scale.min) / (scale.max - scale.min) * plotH
        scale.ticks.forEach { t ->
            drawGridLine(style, yOf(t), 0f, plotR)
            drawAxisText(measurer, style, yFormat(t), plotR + 8f * density, yOf(t), align = -1)
        }
        goal?.let { g ->
            dashedLine(color.copy(alpha = 0.8f), Offset(0f, yOf(g)), Offset(plotR, yOf(g)), 1.5f * density)
        }
        val slot = plotR / bars.size
        val barW = (slot * 0.56f).coerceIn(3f * density, 26f * density)
        bars.forEachIndexed { i, b ->
            val cx = slot * (i + 0.5f)
            val hFull = (b.value / (scale.max - scale.min)) * plotH
            val h = hFull * progress.value
            val dim = selected != null && selected != i
            val barColor = b.colorIndex?.let { k -> barColors?.getOrNull(k) } ?: color
            if (b.value > 0f) {
                val top = plotB - h
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        listOf(barColor.copy(alpha = if (dim) 0.4f else 1f), barColor.copy(alpha = if (dim) 0.2f else 0.55f)),
                        startY = top, endY = plotB,
                    ),
                    topLeft = Offset(cx - barW / 2, top),
                    size = Size(barW, max(h, 2f)),
                    cornerRadius = CornerRadius(min(barW / 2, 8f * density)),
                )
            }
            b.label?.let { drawAxisText(measurer, style, it, cx, plotB + 14f * density) }
        }
        selected?.let { i ->
            val b = bars[i]
            val cx = slot * (i + 0.5f)
            drawTooltip(measurer, style, b.tooltipTitle, b.tooltipValue, Offset(cx, yOf(b.value * progress.value)), plotR + rightG)
        }
    }
}

/** A stacked bar: [segments] are values from the bottom up, one per entry in the chart's colour list. */
@Immutable
data class StackedBarPoint(val label: String?, val segments: List<Float>, val tooltipTitle: String, val tooltipValue: String)

/** Stacked bars (e.g. sleep stage minutes per night). Axis labels use [yFormat]. */
@Composable
fun StackedBarChart(
    bars: List<StackedBarPoint>,
    colors: List<Color>,
    modifier: Modifier = Modifier,
    height: Dp = 200.dp,
    yFormat: (Float) -> String = ::axisNumber,
    emptyText: String = EMPTY_DEFAULT,
    initialSelected: Int? = null,
    yStep: Float? = null,
) {
    if (bars.isEmpty() || bars.all { it.segments.sum() <= 0f }) { ChartEmpty(emptyText, height, modifier); return }
    val style = rememberChartStyle()
    val measurer = rememberMeasurer()
    val density = LocalDensity.current.density
    var selected by remember(bars) { mutableStateOf(initialSelected?.takeIf { (bars.getOrNull(it)?.segments?.sum() ?: 0f) > 0f }) }
    var widthPx by remember { mutableFloatStateOf(0f) }
    val progress = remember(bars) { Animatable(0f) }
    LaunchedEffect(bars) { progress.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
    val maxV = bars.maxOf { it.segments.sum() }
    val scale = remember(maxV, yStep) {
        if (yStep == null) niceScale(0f, maxV * 1.04f, 5, true) else {
            val top = (kotlin.math.ceil(maxV / yStep) * yStep).toFloat().coerceAtLeast(yStep)
            NiceScale(0f, top, generateSequence(0f) { it + yStep }.takeWhile { it <= top + 0.001f }.toList())
        }
    }
    val rightG = 40f * density
    val bottomG = 26f * density
    val topG = 8f * density

    Canvas(
        modifier.fillMaxWidth().height(height)
            .onSizeChanged { widthPx = it.width.toFloat() }
            .scrubInput(bars) { x ->
                val pw = (widthPx - rightG).coerceAtLeast(1f)
                val i = ((x / pw) * bars.size).toInt().coerceIn(0, bars.size - 1)
                if (bars[i].segments.sum() > 0f) selected = i
            },
    ) {
        val plotR = size.width - rightG
        val plotB = size.height - bottomG
        val plotH = plotB - topG
        fun yOf(v: Float) = plotB - (v - scale.min) / (scale.max - scale.min) * plotH
        scale.ticks.forEach { t ->
            drawGridLine(style, yOf(t), 0f, plotR)
            drawAxisText(measurer, style, yFormat(t), plotR + 8f * density, yOf(t), align = -1)
        }
        val slot = plotR / bars.size
        val barW = (slot * 0.6f).coerceIn(3f * density, 26f * density)
        bars.forEachIndexed { i, b ->
            val cx = slot * (i + 0.5f)
            var acc = 0f
            val dim = selected != null && selected != i
            val n = b.segments.size
            b.segments.forEachIndexed { k, v ->
                if (v > 0f) {
                    val y0 = plotB - (acc / (scale.max - scale.min)) * plotH * progress.value
                    acc += v
                    val y1 = plotB - (acc / (scale.max - scale.min)) * plotH * progress.value
                    val first = acc - v <= 0.0001f
                    val last = b.segments.drop(k + 1).none { it > 0f }
                    val r = min(barW / 2, 5f * density)
                    // Round only the outer ends: draw rounded rect, overlap neighbours with square rects.
                    drawRoundRect(
                        colors[k % colors.size].copy(alpha = if (dim) 0.4f else 1f),
                        Offset(cx - barW / 2, y1), Size(barW, max(y0 - y1, 1f)),
                        CornerRadius(if (first || last) r else 0f),
                    )
                    if (first && !last) drawRect(colors[k % colors.size].copy(alpha = if (dim) 0.4f else 1f), Offset(cx - barW / 2, y1), Size(barW, max((y0 - y1) / 2, 0f)))
                    if (last && !first) drawRect(colors[k % colors.size].copy(alpha = if (dim) 0.4f else 1f), Offset(cx - barW / 2, y0 - max((y0 - y1) / 2, 0f)), Size(barW, max((y0 - y1) / 2, 0f)))
                }
            }
            if (n == 0) return@forEachIndexed
            b.label?.let { drawAxisText(measurer, style, it, cx, plotB + 14f * density) }
        }
        selected?.let { i ->
            val cx = slot * (i + 0.5f)
            val b = bars[i]
            drawTooltip(measurer, style, b.tooltipTitle, b.tooltipValue, Offset(cx, yOf(b.segments.sum() * progress.value)), plotR + rightG)
        }
    }
}

/** A floating min-max bar. [mid] (optional) draws a marker, e.g. the average. */
@Immutable
data class RangePoint(
    val label: String?,
    val min: Float,
    val max: Float,
    val mid: Float?,
    val tooltipTitle: String,
    val tooltipValue: String,
    /** False for a day without samples: only the label is drawn. */
    val hasData: Boolean = true,
)

/** Floating range bars (e.g. daily min-max heart rate over a week or month). Items with `hasData = false` leave a gap. */
@Composable
fun RangeBarChart(
    items: List<RangePoint>,
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 200.dp,
    yFormat: (Float) -> String = ::axisNumber,
    emptyText: String = EMPTY_DEFAULT,
    initialSelected: Int? = null,
    refLine: Float? = null,
) {
    val present = items.filter { it.hasData }
    if (present.isEmpty()) { ChartEmpty(emptyText, height, modifier); return }
    val style = rememberChartStyle()
    val measurer = rememberMeasurer()
    val density = LocalDensity.current.density
    var selected by remember(items) { mutableStateOf(initialSelected?.takeIf { items.getOrNull(it)?.hasData == true }) }
    var widthPx by remember { mutableFloatStateOf(0f) }
    val progress = remember(items) { Animatable(0f) }
    LaunchedEffect(items) { progress.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
    val lo = present.minOf { it.min }
    val hi = present.maxOf { it.max }
    val scale = remember(lo, hi) { niceScale(lo - (hi - lo) * 0.08f, hi + (hi - lo) * 0.08f, 5) }
    val rightG = 40f * density
    val bottomG = 26f * density
    val topG = 8f * density

    Canvas(
        modifier.fillMaxWidth().height(height)
            .onSizeChanged { widthPx = it.width.toFloat() }
            .scrubInput(items) { x ->
                val pw = (widthPx - rightG).coerceAtLeast(1f)
                val i = ((x / pw) * items.size).toInt().coerceIn(0, items.size - 1)
                if (items[i].hasData) selected = i
            },
    ) {
        val plotR = size.width - rightG
        val plotB = size.height - bottomG
        val plotH = plotB - topG
        fun yOf(v: Float) = plotB - (v - scale.min) / (scale.max - scale.min) * plotH
        scale.ticks.forEach { t ->
            drawGridLine(style, yOf(t), 0f, plotR)
            drawAxisText(measurer, style, yFormat(t), plotR + 8f * density, yOf(t), align = -1)
        }
        refLine?.let { dashedLine(color.copy(alpha = 0.7f), Offset(0f, yOf(it)), Offset(plotR, yOf(it)), 1.5f * density) }
        val slot = plotR / items.size
        val barW = (slot * 0.5f).coerceIn(3f * density, 18f * density)
        items.forEachIndexed { i, p ->
            val cx = slot * (i + 0.5f)
            if (p.hasData) {
                val dim = selected != null && selected != i
                val mid = (p.min + p.max) / 2f
                val yTop = yOf(mid + (p.max - mid) * progress.value)
                val yBot = yOf(mid - (mid - p.min) * progress.value)
                drawRoundRect(
                    Brush.verticalGradient(
                        listOf(color.copy(alpha = if (dim) 0.4f else 1f), color.copy(alpha = if (dim) 0.2f else 0.5f)),
                        startY = yTop, endY = yBot,
                    ),
                    Offset(cx - barW / 2, yTop), Size(barW, max(yBot - yTop, barW)), CornerRadius(barW / 2),
                )
                p.mid?.let {
                    drawCircle(Color.White, barW * 0.32f, Offset(cx, yOf(it)))
                }
            }
            p.label?.let { drawAxisText(measurer, style, it, cx, plotB + 14f * density) }
        }
        selected?.let { i ->
            items[i].takeIf { it.hasData }?.let { p ->
                drawTooltip(measurer, style, p.tooltipTitle, p.tooltipValue, Offset(slot * (i + 0.5f), yOf(p.max)), plotR + rightG)
            }
        }
    }
}
