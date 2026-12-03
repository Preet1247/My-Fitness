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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** First index with xs[i] >= x (binary search). */
internal fun lowerBound(xs: FloatArray, x: Float): Int {
    var lo = 0
    var hi = xs.size
    while (lo < hi) { val mid = (lo + hi) ushr 1; if (xs[mid] < x) lo = mid + 1 else hi = mid }
    return lo
}

private fun nearest(xs: FloatArray, x: Float): Int {
    if (xs.isEmpty()) return -1
    val i = lowerBound(xs, x)
    return when {
        i <= 0 -> 0
        i >= xs.size -> xs.size - 1
        abs(xs[i - 1] - x) <= abs(xs[i] - x) -> i - 1
        else -> i
    }
}

/** Builds line + area paths for the visible slice, breaking at gaps. Downsamples with LTTB when there are more points than pixels. */
private class Built(val line: Path, val area: Path?, val dots: FloatArray)

private fun buildPaths(
    xs: FloatArray, ys: FloatArray, x0: Float, x1: Float, gap: Float, pixels: Int, smooth: Boolean, fill: Boolean,
    px: (Float) -> Float, py: (Float) -> Float, baseline: Float,
): Built {
    val line = Path()
    val area = if (fill) Path() else null
    val lo = (lowerBound(xs, x0) - 1).coerceAtLeast(0)
    val hi = min(xs.size, lowerBound(xs, x1) + 1)
    val idx: IntArray? = if (hi - lo > pixels && pixels >= 3) lttbIndices(xs, ys, lo, hi, pixels) else null
    val count = idx?.size ?: (hi - lo)
    val dots = ArrayList<Float>()
    var prevX = 0f
    var prevY = 0f
    var segLen = 0
    var firstX = 0f
    var firstY = 0f
    fun finish() {
        if (segLen == 1) { dots += prevX; dots += prevY }
        if (segLen >= 2 && area != null) { area.lineTo(prevX, baseline); area.lineTo(firstX, baseline); area.close() }
        segLen = 0
    }
    for (k in 0 until count) {
        val i = if (idx != null) idx[k] else lo + k
        val x = px(xs[i])
        val y = py(ys[i])
        if (segLen > 0 && xs[i] - lastDataX(xs, idx, lo, k) > gap) finish()
        if (segLen == 0) {
            line.moveTo(x, y); area?.moveTo(x, baseline); area?.lineTo(x, y); firstX = x; firstY = y
        } else {
            if (smooth && count <= 240) { val mx = (prevX + x) / 2; line.cubicTo(mx, prevY, mx, y, x, y); area?.cubicTo(mx, prevY, mx, y, x, y) }
            else { line.lineTo(x, y); area?.lineTo(x, y) }
        }
        prevX = x; prevY = y; segLen++
    }
    finish()
    return Built(line, area, dots.toFloatArray())
}

private fun lastDataX(xs: FloatArray, idx: IntArray?, lo: Int, k: Int): Float = if (idx != null) xs[idx[k - 1]] else xs[lo + k - 1]

/**
 * Line / area chart over a numeric x range with the same interaction model as [InteractiveBarChart]: horizontal
 * scroll + pinch-zoom (viewport indicator, optional day snapping via [snapUnit]), tap/drag tooltip, min/max/avg
 * lines, previous-period comparison overlay ([compare], already shifted onto this period's x axis), data table and
 * a spoken summary. Paths are built once per viewport in `drawWithCache`; series with more points than pixels are
 * downsampled (LTTB) so 2 years of minute data stay smooth. Missing data is a gap, never a zero.
 */
@Composable
fun InteractiveLineChart(
    points: List<LinePoint>,
    xMin: Float,
    xMax: Float,
    xLabels: List<AxisLabel>,
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 220.dp,
    yMin: Float? = null,
    yMax: Float? = null,
    gap: Float = Float.MAX_VALUE,
    refLines: List<RefLine> = emptyList(),
    tooltip: (LinePoint) -> Pair<String, String> = { "" to axisNumber(it.y) },
    yFormat: (Float) -> String = ::axisNumber,
    fill: Boolean = true,
    smooth: Boolean = true,
    showDots: Boolean = false,
    emptyText: String = "No data for this period",
    initialSelected: Int? = null,
    compare: List<LinePoint>? = null,
    compareLabel: String = "Previous period",
    /** Visible x span when first shown (null = everything). Longer series scroll/zoom. */
    defaultVisibleSpan: Float? = null,
    /** Day-boundary snapping unit in x units (0 = free, e.g. intraday minutes). */
    snapUnit: Float = 0f,
    /** Smallest zoom span in x units; 0 = one eighth of the whole range. */
    minSpan: Float = 0f,
    summary: String? = null,
    valueHeader: String = "Value",
    initialStats: Boolean = false,
    initialCompare: Boolean = true,
    initialTable: Boolean = false,
    showToolbar: Boolean = true,
) {
    if (points.isEmpty()) { ChartEmpty(emptyText, height, modifier); return }
    val style = rememberChartStyle()
    val measurer = rememberMeasurer()
    val density = LocalDensity.current.density
    val total = max(xMax - xMin, 1e-3f)
    val state = remember(points, xMin, xMax, defaultVisibleSpan) {
        ChartViewportState(total, if (minSpan <= 0f) total / 8f else min(minSpan, total), snapUnit, Viewport.latest(total, defaultVisibleSpan ?: total))
    }
    val xs = remember(points) { FloatArray(points.size) { points[it].x } }
    val ys = remember(points) { FloatArray(points.size) { points[it].y } }
    val cxs = remember(compare) { compare?.let { c -> FloatArray(c.size) { c[it].x } } }
    val cys = remember(compare) { compare?.let { c -> FloatArray(c.size) { c[it].y } } }
    var selected by remember(points) { mutableStateOf(initialSelected?.takeIf { it in points.indices }) }
    var widthPx by remember { mutableFloatStateOf(0f) }
    var statsOn by rememberSaveable { mutableStateOf(initialStats) }
    var compareOn by rememberSaveable { mutableStateOf(initialCompare) }
    var tableOn by rememberSaveable { mutableStateOf(initialTable) }
    val progress = remember(points) { Animatable(0f) }
    LaunchedEffect(points) { progress.animateTo(1f, tween(800, easing = FastOutSlowInEasing)) }
    val dataLo = remember(points, compare) { min(ys.min(), cys?.minOrNull() ?: Float.MAX_VALUE) }
    val dataHi = remember(points, compare) { max(ys.max(), cys?.maxOrNull() ?: -Float.MAX_VALUE) }
    val scale = remember(dataLo, dataHi, yMin, yMax) { niceScale(min(yMin ?: dataLo, dataLo), max(yMax ?: dataHi, dataHi), 5) }
    val stats = remember(points) { seriesStats(points.map { it.y }) }
    val hasCompare = compare != null && compare.isNotEmpty()
    val spoken = summary ?: remember(points) {
        val s = stats!!
        "Line chart with ${points.size} points from ${tooltip(points.first()).first} to ${tooltip(points.last()).first}. " +
            "Average ${yFormat(s.mean)}, lowest ${yFormat(s.min)}, highest ${yFormat(s.max)}."
    }
    val rightG = 36f * density
    val bottomG = (if (state.zoomable) 34f else 26f) * density
    val topG = 8f * density
    val caption = if (state.isZoomed) {
        val v = state.vp
        "${tooltip(points[nearest(xs, xMin + v.start)]).first} – ${tooltip(points[nearest(xs, xMin + v.end)]).first}  ·  pinch to zoom, drag to scroll"
    } else null

    Column(modifier.fillMaxWidth()) {
        if (showToolbar) ChartToolbar(statsOn, { statsOn = it }, hasCompare, compareOn, { compareOn = it }, compareLabel, tableOn, { tableOn = it }, state, caption)
        if (tableOn) {
            val step = max(1, points.size / 400)
            val rows = points.filterIndexed { i, _ -> i % step == 0 }.map { p ->
                val t = tooltip(p)
                val prev = if (hasCompare && cxs != null) nearest(cxs, p.x).takeIf { it >= 0 && abs(cxs[it] - p.x) <= gap }?.let { yFormat(cys!![it]) } else null
                TableRow(t.first.ifEmpty { axisNumber(p.x) }, t.second, prev)
            }
            ChartDataTable(rows, valueHeader, if (hasCompare) compareLabel else null)
            return@Column
        }
        Spacer(
            Modifier.fillMaxWidth().height(height)
                .onSizeChanged { widthPx = it.width.toFloat() }
                .semantics { contentDescription = spoken }
                .chartGestures(points, if (state.zoomable) state else null, { w -> w - rightG }) { x ->
                    val pw = (widthPx - rightG).coerceAtLeast(1f)
                    val v = state.vp
                    selected = nearest(xs, xMin + v.start + x / pw * v.span)
                }
                .drawWithCache {
                    val plotR = size.width - rightG
                    val plotB = size.height - bottomG
                    val plotH = plotB - topG
                    val vp = state.vp
                    val vx0 = xMin + vp.start
                    val vx1 = xMin + vp.end
                    fun xOf(v: Float) = (v - vx0) / vp.span * plotR
                    fun yOf(v: Float) = plotB - (v - scale.min) / (scale.max - scale.min) * plotH
                    val pixels = max(3, plotR.toInt())
                    val main = buildPaths(xs, ys, vx0, vx1, gap, pixels, smooth, fill, ::xOf, ::yOf, plotB)
                    val ghost = if (hasCompare && cxs != null && cys != null) buildPaths(cxs, cys, vx0, vx1, gap, pixels, smooth, false, ::xOf, ::yOf, plotB) else null
                    val tickText = scale.ticks.map { measurer.measure(yFormat(it), style.axisText) }
                    // adaptive x labels
                    val vis = xLabels.withIndex().filter { it.value.pos >= vx0 - 1e-3f && it.value.pos <= vx1 + 1e-3f }
                    val xl = if (vis.size > 1) {
                        var maxW = 0
                        vis.forEach { maxW = max(maxW, measurer.measure(it.value.text, style.axisText).size.width) }
                        val slotPx = (xLabels.getOrNull(1)?.pos?.minus(xLabels[0].pos) ?: 1f).coerceAtLeast(1e-3f) / vp.span * plotR
                        val stride = labelStride(slotPx, maxW.toFloat(), 8f * density)
                        vis.filter { it.index % stride == 0 }.map { it.value.pos to measurer.measure(it.value.text, style.axisText) }
                    } else vis.map { it.value.pos to measurer.measure(it.value.text, style.axisText) }
                    val statLines = if (statsOn && stats != null) listOf(
                        Triple(stats.mean, "avg ${yFormat(stats.mean)}", color),
                        Triple(stats.max, "max ${yFormat(stats.max)}", style.axisText.color),
                        Triple(stats.min, "min ${yFormat(stats.min)}", style.axisText.color),
                    ).map { (v, t, c) -> Triple(v, measurer.measure(t, style.axisText), c) } else emptyList()
                    val refText = refLines.map { it to measurer.measure(it.label, style.axisText) }
                    val strokeW = 2.2f * density
                    val lineStroke = Stroke(strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    val ghostStroke = Stroke(1.8f * density, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f * density, 8f * density)))
                    val fillBrush = Brush.verticalGradient(listOf(color.copy(alpha = 0.30f), color.copy(alpha = 0.02f)), startY = topG, endY = plotB)
                    onDrawBehind {
                        val p = progress.value
                        val sel = selected
                        tickText.forEachIndexed { k, r ->
                            val y = yOf(scale.ticks[k])
                            drawGridLine(style, y, 0f, plotR)
                            drawText(r, topLeft = Offset(plotR + 8f * density, y - r.size.height / 2f))
                        }
                        xl.forEach { (pos, r) ->
                            val x = xOf(pos).coerceIn(14f * density, plotR - 10f * density)
                            drawText(r, topLeft = Offset((x - r.size.width / 2f).coerceIn(0f, (plotR - r.size.width).coerceAtLeast(0f)), plotB + 14f * density - r.size.height / 2f))
                        }
                        refText.forEach { (r, t) ->
                            dashedLine(color.copy(alpha = 0.75f), Offset(0f, yOf(r.y)), Offset(plotR, yOf(r.y)), 1.5f * density)
                            drawText(t, topLeft = Offset(4f * density, yOf(r.y) - 9f * density - t.size.height / 2f))
                        }
                        clipRect(0f, 0f, plotR * p + 1f, size.height) {
                            if (compareOn && ghost != null) drawPath(ghost.line, color.copy(alpha = 0.5f), style = ghostStroke)
                            main.area?.let { drawPath(it, fillBrush) }
                            drawPath(main.line, color, style = lineStroke)
                            var d = 0
                            while (d < main.dots.size) { drawCircle(color, 3.5f * density, Offset(main.dots[d], main.dots[d + 1])); d += 2 }
                        }
                        clipRect(0f, 0f, plotR, size.height) {
                            if (showDots) {
                                val lo = lowerBound(xs, vx0); val hi = min(xs.size, lowerBound(xs, vx1) + 1)
                                if (hi - lo < pixels / 6) for (i in lo until hi) drawCircle(color, 3.5f * density, Offset(xOf(xs[i]), yOf(ys[i])))
                            }
                            statLines.forEach { (v, r, c) ->
                                val y = yOf(v)
                                dashedLine(c.copy(alpha = 0.7f), Offset(0f, y), Offset(plotR, y), 1.2f * density)
                                drawRoundRect(style.tooltipBg.copy(alpha = 0.85f), Offset(2f * density, y - r.size.height - 3f * density), Size(r.size.width + 8f * density, r.size.height + 2f * density), CornerRadius(4f * density))
                                drawText(r, topLeft = Offset(6f * density, y - r.size.height - 2f * density), color = style.tooltipValue.color)
                            }
                        }
                        if (state.isZoomed) {
                            val ty = size.height - 5f * density
                            drawRoundRect(style.track, Offset(0f, ty), Size(plotR, 3f * density), CornerRadius(2f * density))
                            drawRoundRect(color.copy(alpha = 0.7f), Offset(vp.start / state.total * plotR, ty), Size(max(vp.span / state.total * plotR, 6f * density), 3f * density), CornerRadius(2f * density))
                        }
                        if (sel != null && xs[sel] >= vx0 && xs[sel] <= vx1) {
                            val pt = points[sel]
                            val x = xOf(pt.x)
                            val y = yOf(pt.y)
                            drawLine(color.copy(alpha = 0.5f), Offset(x, topG), Offset(x, plotB), 1.5f * density)
                            drawCircle(Color.White, 6f * density, Offset(x, y))
                            drawCircle(color, 4.5f * density, Offset(x, y))
                            val (title, value) = tooltip(pt)
                            val prev = if (compareOn && hasCompare && cxs != null) nearest(cxs, pt.x).takeIf { it >= 0 && abs(cxs[it] - pt.x) <= gap }?.let { "Previous: ${yFormat(cys!![it])}" } else null
                            drawTooltip(measurer, style, title, value, Offset(x, y), plotR + rightG, extra = prev)
                        }
                    }
                },
        )
    }
}
