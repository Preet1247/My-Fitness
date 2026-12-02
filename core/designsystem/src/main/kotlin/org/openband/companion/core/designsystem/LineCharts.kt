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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

@Immutable
data class LinePoint(val x: Float, val y: Float)

/** An x-axis label at data position [pos]. */
@Immutable
data class AxisLabel(val pos: Float, val text: String)

/** A dashed horizontal reference line (e.g. average, resting rate). */
@Immutable
data class RefLine(val y: Float, val label: String)

private fun nearestIndex(points: List<LinePoint>, x: Float): Int {
    var lo = 0
    var hi = points.size - 1
    while (lo < hi) {
        val mid = (lo + hi) / 2
        if (points[mid].x < x) lo = mid + 1 else hi = mid
    }
    return if (lo > 0 && abs(points[lo - 1].x - x) <= abs(points[lo].x - x)) lo - 1 else lo
}

/**
 * Line/area chart over a numeric x range. Segments are broken where consecutive points are more than [gap] apart,
 * so missing data shows as a gap rather than a false line. Tap or drag to read a value.
 */
@Composable
fun LineChart(
    points: List<LinePoint>,
    xMin: Float,
    xMax: Float,
    xLabels: List<AxisLabel>,
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 200.dp,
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
) {
    if (points.isEmpty()) { ChartEmpty(emptyText, height, modifier); return }
    val style = rememberChartStyle()
    val measurer = rememberMeasurer()
    val density = LocalDensity.current.density
    var selected by remember(points) { mutableStateOf(initialSelected) }
    var widthPx by remember { mutableFloatStateOf(0f) }
    val progress = remember(points) { Animatable(0f) }
    LaunchedEffect(points) { progress.animateTo(1f, tween(800, easing = FastOutSlowInEasing)) }
    val dataLo = points.minOf { it.y }
    val dataHi = points.maxOf { it.y }
    val scale = remember(dataLo, dataHi, yMin, yMax) {
        niceScale(min(yMin ?: dataLo, dataLo), max(yMax ?: dataHi, dataHi), 5)
    }
    val rightG = 36f * density
    val bottomG = 26f * density
    val topG = 8f * density

    Canvas(
        modifier.fillMaxWidth().height(height)
            .onSizeChanged { widthPx = it.width.toFloat() }
            .scrubInput(points) { x ->
                val pw = (widthPx - rightG).coerceAtLeast(1f)
                selected = nearestIndex(points, xMin + (x / pw) * (xMax - xMin))
            },
    ) {
        val plotR = size.width - rightG
        val plotB = size.height - bottomG
        val plotH = plotB - topG
        fun xOf(v: Float) = (v - xMin) / (xMax - xMin) * plotR
        fun yOf(v: Float) = plotB - (v - scale.min) / (scale.max - scale.min) * plotH
        scale.ticks.forEach { t ->
            drawGridLine(style, yOf(t), 0f, plotR)
            drawAxisText(measurer, style, yFormat(t), plotR + 8f * density, yOf(t), align = -1)
        }
        xLabels.forEach { drawAxisText(measurer, style, it.text, xOf(it.pos).coerceIn(14f * density, plotR - 10f * density), plotB + 14f * density) }
        refLines.forEach { r ->
            dashedLine(color.copy(alpha = 0.75f), Offset(0f, yOf(r.y)), Offset(plotR, yOf(r.y)), 1.5f * density)
            drawAxisText(measurer, style, r.label, 4f * density, yOf(r.y) - 9f * density, align = -1)
        }

        // Split into gap-separated segments.
        val segments = ArrayList<List<LinePoint>>()
        var cur = ArrayList<LinePoint>()
        points.forEach { p ->
            if (cur.isNotEmpty() && p.x - cur.last().x > gap) { segments += cur; cur = ArrayList() }
            cur += p
        }
        if (cur.isNotEmpty()) segments += cur

        clipRect(0f, 0f, plotR * progress.value + 1f, size.height) {
            segments.forEach { seg ->
                if (seg.size == 1) {
                    drawCircle(color, 3.5f * density, Offset(xOf(seg[0].x), yOf(seg[0].y)))
                    return@forEach
                }
                val line = Path()
                seg.forEachIndexed { i, p ->
                    val x = xOf(p.x); val y = yOf(p.y)
                    if (i == 0) line.moveTo(x, y) else {
                        val px = xOf(seg[i - 1].x); val py = yOf(seg[i - 1].y)
                        if (smooth) { val mx = (px + x) / 2; line.cubicTo(mx, py, mx, y, x, y) } else line.lineTo(x, y)
                    }
                }
                if (fill) {
                    val area = Path().apply {
                        addPath(line)
                        lineTo(xOf(seg.last().x), plotB)
                        lineTo(xOf(seg.first().x), plotB)
                        close()
                    }
                    drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.30f), color.copy(alpha = 0.02f)), startY = topG, endY = plotB))
                }
                drawPath(line, color, style = Stroke(2.2f * density, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        if (showDots) points.forEach { p -> drawCircle(color, 3.5f * density, Offset(xOf(p.x), yOf(p.y))) }
        selected?.let { i ->
            val p = points[i]
            val x = xOf(p.x); val y = yOf(p.y)
            drawLine(color.copy(alpha = 0.5f), Offset(x, topG), Offset(x, plotB), 1.5f * density)
            drawCircle(Color.White, 6f * density, Offset(x, y))
            drawCircle(color, 4.5f * density, Offset(x, y))
            val (title, value) = tooltip(p)
            drawTooltip(measurer, style, title, value, Offset(x, y), plotR + rightG)
        }
    }
}

/** One block of a hypnogram: [start]/[end] in any consistent x unit, [lane] 0 = top row. */
@Immutable
data class LaneSegment(val start: Float, val end: Float, val lane: Int, val tooltipTitle: String, val tooltipValue: String)

/**
 * Hypnogram: stacked horizontal lanes (e.g. Awake / REM / Light / Deep), one rounded block per segment, with thin
 * connectors between consecutive segments. Lane labels sit on the right.
 */
@Composable
fun LaneTimelineChart(
    segments: List<LaneSegment>,
    xMin: Float,
    xMax: Float,
    xLabels: List<AxisLabel>,
    laneLabels: List<String>,
    laneColors: List<Color>,
    modifier: Modifier = Modifier,
    height: Dp = 220.dp,
    emptyText: String = "No data for this period",
    initialSelected: Int? = null,
) {
    if (segments.isEmpty()) { ChartEmpty(emptyText, height, modifier); return }
    val style = rememberChartStyle()
    val measurer = rememberMeasurer()
    val density = LocalDensity.current.density
    var selected by remember(segments) { mutableStateOf(initialSelected) }
    var widthPx by remember { mutableFloatStateOf(0f) }
    val progress = remember(segments) { Animatable(0f) }
    LaunchedEffect(segments) { progress.animateTo(1f, tween(800, easing = FastOutSlowInEasing)) }
    val rightG = 52f * density
    val bottomG = 26f * density
    val topG = 8f * density

    Canvas(
        modifier.fillMaxWidth().height(height)
            .onSizeChanged { widthPx = it.width.toFloat() }
            .scrubInput(segments) { x ->
                val pw = (widthPx - rightG).coerceAtLeast(1f)
                val v = xMin + (x / pw) * (xMax - xMin)
                selected = segments.indexOfFirst { v >= it.start && v < it.end }.takeIf { it >= 0 } ?: selected
            },
    ) {
        val plotR = size.width - rightG
        val plotB = size.height - bottomG
        val laneH = (plotB - topG) / laneLabels.size
        fun xOf(v: Float) = (v - xMin) / (xMax - xMin) * plotR
        fun laneCenter(l: Int) = topG + laneH * (l + 0.5f)
        laneLabels.indices.forEach { l ->
            drawGridLine(style, laneCenter(l), 0f, plotR)
            drawAxisText(measurer, style, laneLabels[l], plotR + 8f * density, laneCenter(l), align = -1)
        }
        xLabels.forEach { drawAxisText(measurer, style, it.text, xOf(it.pos).coerceIn(16f * density, plotR - 14f * density), plotB + 14f * density) }
        val blockH = laneH * 0.62f
        clipRect(0f, 0f, plotR * progress.value + 1f, size.height) {
            segments.forEachIndexed { i, s ->
                if (i > 0) {
                    val prev = segments[i - 1]
                    if (abs(prev.end - s.start) < 1e-3f * (xMax - xMin)) {
                        val x = xOf(s.start)
                        drawLine(
                            Brush.verticalGradient(
                                listOf(laneColors[prev.lane].copy(alpha = 0.5f), laneColors[s.lane].copy(alpha = 0.5f)),
                                startY = laneCenter(prev.lane), endY = laneCenter(s.lane),
                            ),
                            Offset(x, laneCenter(prev.lane)), Offset(x, laneCenter(s.lane)), 1.5f * density,
                        )
                    }
                }
            }
            segments.forEachIndexed { i, s ->
                val dim = selected != null && selected != i
                val x0 = xOf(s.start); val x1 = xOf(s.end)
                val w = max(x1 - x0, 2f * density)
                drawRoundRect(
                    Brush.verticalGradient(
                        listOf(laneColors[s.lane].copy(alpha = if (dim) 0.4f else 1f), laneColors[s.lane].copy(alpha = if (dim) 0.3f else 0.78f)),
                        startY = laneCenter(s.lane) - blockH / 2, endY = laneCenter(s.lane) + blockH / 2,
                    ),
                    Offset(x0, laneCenter(s.lane) - blockH / 2), Size(w, blockH), CornerRadius(minOf(blockH / 2, w / 2, 7f * density)),
                )
            }
        }
        selected?.let { i ->
            val s = segments[i]
            drawTooltip(measurer, style, s.tooltipTitle, s.tooltipValue, Offset((xOf(s.start) + xOf(s.end)) / 2, laneCenter(s.lane) - blockH / 2), plotR + rightG)
        }
    }
}

enum class SparkStyle { LINE, BARS }

/** Axis-less mini chart for dashboard cards. Draws a muted dashed baseline when there is no data. */
@Composable
fun Sparkline(
    values: List<Float?>,
    color: Color,
    modifier: Modifier = Modifier,
    style: SparkStyle = SparkStyle.LINE,
    fill: Boolean = true,
) {
    val outline = androidx.compose.material3.MaterialTheme.colorScheme.outlineVariant
    val density = LocalDensity.current.density
    Canvas(modifier.fillMaxWidth().height(36.dp)) {
        val present = values.filterNotNull()
        if (present.isEmpty()) {
            dashedLine(outline, Offset(0f, size.height * 0.6f), Offset(size.width, size.height * 0.6f), 2f * density)
            return@Canvas
        }
        val lo = if (style == SparkStyle.BARS) 0f else present.min()
        val hi = present.max().let { if (it - lo < 1e-3f) lo + 1f else it }
        val pad = 3f * density
        fun yOf(v: Float) = size.height - pad - (v - lo) / (hi - lo) * (size.height - 2 * pad)
        val n = values.size
        if (style == SparkStyle.BARS) {
            val slot = size.width / n
            val bw = (slot * 0.6f).coerceAtMost(8f * density)
            values.forEachIndexed { i, v ->
                if (v != null && v > 0f) {
                    val top = yOf(v)
                    drawRoundRect(color.copy(alpha = if (i == n - 1) 1f else 0.55f), Offset(slot * (i + 0.5f) - bw / 2, top), Size(bw, size.height - pad - top), CornerRadius(bw / 2))
                }
            }
            return@Canvas
        }
        val xs = { i: Int -> if (n == 1) size.width / 2 else i * size.width / (n - 1) }
        val segs = ArrayList<List<Pair<Float, Float>>>()
        var cur = ArrayList<Pair<Float, Float>>()
        values.forEachIndexed { i, v ->
            if (v == null) { if (cur.isNotEmpty()) { segs += cur; cur = ArrayList() } } else cur += xs(i) to yOf(v)
        }
        if (cur.isNotEmpty()) segs += cur
        segs.forEach { seg ->
            if (seg.size == 1) { drawCircle(color, 2.5f * density, Offset(seg[0].first, seg[0].second)); return@forEach }
            val path = Path()
            seg.forEachIndexed { i, (x, y) ->
                if (i == 0) path.moveTo(x, y) else { val (px, py) = seg[i - 1]; val mx = (px + x) / 2; path.cubicTo(mx, py, mx, y, x, y) }
            }
            if (fill) {
                val area = Path().apply { addPath(path); lineTo(seg.last().first, size.height); lineTo(seg.first().first, size.height); close() }
                drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.28f), color.copy(alpha = 0f))))
            }
            drawPath(path, color, style = Stroke(2f * density, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        segs.lastOrNull()?.lastOrNull()?.let { (x, y) -> drawCircle(color, 3f * density, Offset(x, y)) }
    }
}
