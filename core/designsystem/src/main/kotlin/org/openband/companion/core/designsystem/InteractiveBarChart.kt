package org.openband.companion.core.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Spoken / table summary of a bar series: count, range, average, highest and lowest day. */
fun barSummary(bars: List<BarPoint>, fmt: (Float) -> String, what: String = "Bar chart"): String {
    val st = seriesStats(bars.map { it.value.takeIf { v -> v > 0f } }) ?: return "$what with no data."
    val withData = st.count
    return buildString {
        append("$what with ${bars.size} values, $withData with data, from ${bars.first().tooltipTitle} to ${bars.last().tooltipTitle}. ")
        append("Average ${fmt(st.mean)}. Highest ${fmt(st.max)} on ${bars[st.maxIndex].tooltipTitle}. Lowest ${fmt(st.min)} on ${bars[st.minIndex].tooltipTitle}.")
    }
}

/**
 * Bar chart for day / week / month / long ranges.
 *
 * - Horizontal scroll and pinch-zoom when there are more than [defaultVisible] bars (the latest bars are shown first;
 *   a thin scroll indicator shows the visible window; the window snaps to whole bars = day boundaries).
 * - Tap or drag selects a bar and shows a tooltip.
 * - Toolbar toggles: min/max/average reference lines, previous-period ghost bars, data table.
 * - Stacked bars when [BarPoint.segments] is set (colours = [barColors]).
 * - Axis labels thin out automatically with width and zoom; the chart carries a content description summary.
 */
@Composable
fun InteractiveBarChart(
    bars: List<BarPoint>,
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 220.dp,
    goal: Float? = null,
    yFormat: (Float) -> String = ::axisNumber,
    emptyText: String = "No data for this period",
    initialSelected: Int? = null,
    barColors: List<Color>? = null,
    defaultVisible: Int = 31,
    initialStats: Boolean = false,
    initialCompare: Boolean = true,
    initialTable: Boolean = false,
    compareLabel: String = "Previous period",
    summary: String? = null,
    valueHeader: String = "Value",
    showToolbar: Boolean = true,
) {
    if (bars.isEmpty() || bars.all { it.value <= 0f }) { ChartEmpty(emptyText, height, modifier); return }
    val style = rememberChartStyle()
    val measurer = rememberMeasurer()
    val density = LocalDensity.current.density
    val n = bars.size
    val state = remember(bars, defaultVisible) {
        ChartViewportState(n.toFloat(), min(7, n).toFloat(), 1f, Viewport.latest(n.toFloat(), defaultVisible.toFloat()))
    }
    var selected by remember(bars) { mutableStateOf(initialSelected?.takeIf { bars.getOrNull(it)?.value?.let { v -> v > 0f } == true }) }
    var widthPx by remember { mutableFloatStateOf(0f) }
    var statsOn by rememberSaveable { mutableStateOf(initialStats) }
    var compareOn by rememberSaveable { mutableStateOf(initialCompare) }
    var tableOn by rememberSaveable { mutableStateOf(initialTable) }
    val hasCompare = remember(bars) { bars.any { it.compareValue != null } }
    val stats = remember(bars) { seriesStats(bars.map { it.value.takeIf { v -> v > 0f } }) }
    val maxV = remember(bars, goal) { max(max(bars.maxOf { it.value }, bars.maxOf { it.compareValue ?: 0f }), goal ?: 0f) }
    val scale = remember(maxV) { niceScale(0f, maxV * 1.04f, 5, includeZero = true) }
    val progress = remember(bars) { Animatable(0f) }
    LaunchedEffect(bars) { progress.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
    val spoken = summary ?: remember(bars) { barSummary(bars, yFormat) }
    val adaptive = remember(bars) { bars.any { it.shortLabel != null } }
    val rightG = 40f * density
    val bottomG = (if (state.zoomable) 34f else 26f) * density
    val topG = 8f * density
    val vpNow = state.vp
    val caption = if (state.isZoomed) {
        val f = floor(vpNow.start).toInt().coerceIn(0, n - 1)
        val l = (ceil(vpNow.end).toInt() - 1).coerceIn(0, n - 1)
        "${bars[f].tooltipTitle} – ${bars[l].tooltipTitle}  ·  pinch to zoom, drag to scroll"
    } else null

    Column(modifier.fillMaxWidth()) {
        if (showToolbar) {
            ChartToolbar(statsOn, { statsOn = it }, hasCompare, compareOn, { compareOn = it }, compareLabel, tableOn, { tableOn = it }, state, caption)
        }
        if (tableOn) {
            ChartDataTable(
                bars.map { b -> TableRow(b.tooltipTitle, if (b.value > 0f) b.tooltipValue else "No data", b.compareText.takeIf { hasCompare }) },
                valueHeader, if (hasCompare) compareLabel else null,
            )
            return@Column
        }
        Spacer(
            Modifier.fillMaxWidth().height(height)
                .onSizeChanged { widthPx = it.width.toFloat() }
                .semantics { contentDescription = spoken }
                .chartGestures(bars, if (state.zoomable) state else null, { w -> w - rightG }) { x ->
                    val pw = (widthPx - rightG).coerceAtLeast(1f)
                    val v = state.vp
                    val i = floor(v.start + x / pw * v.span).toInt().coerceIn(0, n - 1)
                    if (bars[i].value > 0f) selected = i
                }
                .drawWithCache {
                    val plotR = size.width - rightG
                    val plotB = size.height - bottomG
                    val plotH = plotB - topG
                    val vp = state.vp
                    val slot = plotR / vp.span
                    val first = floor(vp.start).toInt().coerceAtLeast(0)
                    val last = (ceil(vp.end).toInt() - 1).coerceAtMost(n - 1)
                    val range = scale.max - scale.min
                    fun yOf(v: Float) = plotB - (v - scale.min) / range * plotH
                    val tickText = scale.ticks.map { measurer.measure(yFormat(it), style.axisText) }
                    // adaptive x labels: the widest candidate decides the stride; stride is index-aligned so labels do not jump
                    var stride = 1
                    if (adaptive) {
                        var maxW = 0
                        for (i in first..last) (bars[i].shortLabel ?: bars[i].label)?.let { maxW = max(maxW, measurer.measure(it, style.axisText).size.width) }
                        stride = labelStride(slot, maxW.toFloat(), 6f * density)
                    }
                    val labelText = arrayOfNulls<androidx.compose.ui.text.TextLayoutResult>(last - first + 1)
                    for (i in first..last) {
                        val t = bars[i].shortLabel ?: bars[i].label
                        if (t != null && (!adaptive || i % stride == 0)) labelText[i - first] = measurer.measure(t, style.axisText)
                    }
                    val statLines = if (statsOn && stats != null) listOf(
                        Triple(stats.mean, "avg ${yFormat(stats.mean)}", color),
                        Triple(stats.max, "max ${yFormat(stats.max)}", style.axisText.color),
                        Triple(stats.min, "min ${yFormat(stats.min)}", style.axisText.color),
                    ).map { (v, t, c) -> Triple(v, measurer.measure(t, style.axisText), c) } else emptyList()
                    val barW = (slot * 0.56f).coerceIn(3f * density, 30f * density)
                    onDrawBehind {
                        val p = progress.value
                        val sel = selected
                        tickText.forEachIndexed { k, r ->
                            val y = yOf(scale.ticks[k])
                            drawGridLine(style, y, 0f, plotR)
                            drawText(r, topLeft = Offset(plotR + 8f * density, y - r.size.height / 2f))
                        }
                        goal?.let { g -> dashedLine(color.copy(alpha = 0.8f), Offset(0f, yOf(g)), Offset(plotR, yOf(g)), 1.5f * density) }
                        clipRect(0f, 0f, plotR, size.height) {
                            for (i in first..last) {
                                val b = bars[i]
                                val cx = (i + 0.5f - vp.start) * slot
                                val dim = sel != null && sel != i
                                if (compareOn && b.compareValue != null && b.compareValue > 0f) {
                                    val top = yOf(b.compareValue)
                                    val gw = (barW * 1.25f).coerceAtMost(slot * 0.9f)
                                    drawRoundRect(color.copy(alpha = 0.16f), Offset(cx - gw / 2, top), Size(gw, plotB - top), CornerRadius(min(gw / 2, 6f * density)))
                                    drawRoundRect(color.copy(alpha = 0.55f), Offset(cx - gw / 2, top), Size(gw, plotB - top), CornerRadius(min(gw / 2, 6f * density)), style = Stroke(1f * density))
                                }
                                if (b.value > 0f) {
                                    val seg = b.segments
                                    if (seg != null && barColors != null) {
                                        var acc = 0f
                                        var lastSeg = seg.indexOfLast { it > 0f }
                                        seg.forEachIndexed { k, v ->
                                            if (v <= 0f) return@forEachIndexed
                                            val y0 = plotB - acc / range * plotH * p
                                            acc += v
                                            val y1 = plotB - acc / range * plotH * p
                                            val c = barColors[k % barColors.size].copy(alpha = if (dim) 0.4f else 1f)
                                            if (k == lastSeg) {
                                                val r = min(barW / 2, 5f * density)
                                                drawRoundRect(c, Offset(cx - barW / 2, y1), Size(barW, max(y0 - y1, 1f)), CornerRadius(r))
                                                drawRect(c, Offset(cx - barW / 2, y1 + r), Size(barW, max(y0 - y1 - r, 0f)))
                                            } else drawRect(c, Offset(cx - barW / 2, y1), Size(barW, max(y0 - y1, 1f)))
                                        }
                                    } else {
                                        val h = b.value / range * plotH * p
                                        val top = plotB - h
                                        val barColor = b.colorIndex?.let { k -> barColors?.getOrNull(k) } ?: color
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
                                }
                                labelText[i - first]?.let { r -> drawText(r, topLeft = Offset((cx - r.size.width / 2f).coerceIn(0f, (plotR - r.size.width).coerceAtLeast(0f)), plotB + 14f * density - r.size.height / 2f)) }
                            }
                            statLines.forEach { (v, r, c) ->
                                val y = yOf(v)
                                dashedLine(c.copy(alpha = 0.7f), Offset(0f, y), Offset(plotR, y), 1.2f * density)
                                drawRoundRect(style.tooltipBg.copy(alpha = 0.85f), Offset(2f * density, y - r.size.height - 3f * density), Size(r.size.width + 8f * density, r.size.height + 2f * density), CornerRadius(4f * density))
                                drawText(r, topLeft = Offset(6f * density, y - r.size.height - 2f * density), color = style.tooltipValue.color)
                            }
                        }
                        // scroll indicator = visible window
                        if (state.isZoomed) {
                            val ty = size.height - 5f * density
                            drawRoundRect(style.track, Offset(0f, ty), Size(plotR, 3f * density), CornerRadius(2f * density))
                            val x0 = vp.start / state.total * plotR
                            val w = vp.span / state.total * plotR
                            drawRoundRect(color.copy(alpha = 0.7f), Offset(x0, ty), Size(max(w, 6f * density), 3f * density), CornerRadius(2f * density))
                        }
                        if (sel != null && sel in first..last) {
                            val b = bars[sel]
                            val cx = (sel + 0.5f - vp.start) * slot
                            val top = yOf(b.value * p)
                            drawTooltip(
                                measurer, style, b.tooltipTitle, b.tooltipValue, Offset(cx.coerceIn(0f, plotR), top), plotR + rightG,
                                extra = if (compareOn && b.compareText != null) "Previous: ${b.compareText}" else null,
                            )
                        }
                    }
                },
        )
    }
}
