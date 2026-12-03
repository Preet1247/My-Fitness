package org.openband.companion.core.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** A rounded "nice" axis: min/max snapped to a tidy step, with the tick values in between. */
data class NiceScale(val min: Float, val max: Float, val ticks: List<Float>)

/** Computes tidy axis ticks (1/2/5 x 10^n steps). Pure; unit-tested. */
fun niceScale(dataMin: Float, dataMax: Float, maxTicks: Int = 5, includeZero: Boolean = false): NiceScale {
    var lo = if (includeZero) minOf(0f, dataMin) else dataMin
    var hi = if (includeZero) maxOf(0f, dataMax) else dataMax
    if (hi - lo < 1e-6f) {
        val pad = if (abs(hi) < 1e-6f) 1f else abs(hi) * 0.1f
        lo -= pad; hi += pad
        if (includeZero && dataMin >= 0f) lo = 0f
    }
    val step = niceNumber((hi - lo) / (maxTicks - 1).coerceAtLeast(1))
    val nMin = floor(lo / step) * step
    val nMax = ceil(hi / step) * step
    val ticks = ArrayList<Float>()
    var v = nMin
    var guard = 0
    while (v <= nMax + step * 0.001f && guard++ < 100) { ticks += v; v += step }
    return NiceScale(nMin, nMax, ticks)
}

private fun niceNumber(x: Float): Float {
    val exp = floor(log10(x.toDouble())).toInt()
    val f = x / 10.0.pow(exp).toFloat()
    val nf = when { f <= 1f -> 1f; f <= 2f -> 2f; f <= 5f -> 5f; else -> 10f }
    return nf * 10.0.pow(exp).toFloat()
}

/** Compact number for axes: 12000 -> "12k", 2500 -> "2.5k". */
fun axisNumber(v: Float): String = when {
    abs(v) >= 10_000f -> "${(v / 1000f).toInt()}k"
    abs(v) >= 1_000f -> (v / 1000f).let { if (it == floor(it)) "${it.toInt()}k" else "%.1fk".format(it) }
    v == floor(v) -> v.toInt().toString()
    else -> "%.1f".format(v)
}

/** Colours and text styles shared by all charts so they follow the theme. */
@Immutable
class ChartStyle(
    val grid: Color,
    val axisText: TextStyle,
    val tooltipBg: Color,
    val tooltipTitle: TextStyle,
    val tooltipValue: TextStyle,
    val track: Color,
)

@Composable
fun rememberChartStyle(): ChartStyle {
    val cs = MaterialTheme.colorScheme
    val base = MaterialTheme.typography.labelSmall
    return remember(cs, base) {
        ChartStyle(
            grid = cs.outlineVariant,
            axisText = base.copy(color = cs.onSurfaceVariant, fontSize = 11.sp),
            tooltipBg = cs.inverseSurface,
            tooltipTitle = base.copy(color = cs.inverseOnSurface.copy(alpha = 0.75f), fontSize = 11.sp),
            tooltipValue = base.copy(color = cs.inverseOnSurface, fontSize = 15.sp, fontWeight = FontWeight.Bold),
            track = cs.surfaceVariant,
        )
    }
}

/** Friendly empty state used by every chart. */
@Composable
fun ChartEmpty(text: String, height: Dp, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.Timeline, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.outline)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/**
 * Press/drag selection. Calls [onX] with the pointer x in px while a finger is down. Horizontal drags are consumed
 * so the chart can be scrubbed; vertical drags stay with the parent scroll container.
 */
fun Modifier.scrubInput(key: Any?, onX: (Float) -> Unit): Modifier = pointerInput(key) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        onX(down.position.x)
        while (true) {
            val ev = awaitPointerEvent()
            val ch = ev.changes.firstOrNull() ?: break
            if (!ch.pressed || ch.isConsumed) break
            val dx = abs(ch.position.x - ch.previousPosition.x)
            val dy = abs(ch.position.y - ch.previousPosition.y)
            if (dx > dy) { ch.consume(); onX(ch.position.x) }
        }
    }
}

internal fun DrawScope.dashedLine(color: Color, from: Offset, to: Offset, width: Float = 1.5f) {
    drawLine(color, from, to, strokeWidth = width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f)))
}

/** Draws a tooltip bubble (title above value) anchored above [anchor], clamped inside [bounds] width. */
internal fun DrawScope.drawTooltip(
    measurer: TextMeasurer,
    style: ChartStyle,
    title: String,
    value: String,
    anchor: Offset,
    boundsWidth: Float,
    minTop: Float = 0f,
    extra: String? = null,
) {
    val t = measurer.measure(title, style.tooltipTitle)
    val v = measurer.measure(value, style.tooltipValue)
    val x2 = extra?.let { measurer.measure(it, style.tooltipTitle) }
    val padH = 12.dp.toPx(); val padV = 8.dp.toPx()
    val w = maxOf(t.size.width, v.size.width, x2?.size?.width ?: 0) + padH * 2
    val h = t.size.height + v.size.height + (x2?.size?.height ?: 0) + padV * 2
    val x = (anchor.x - w / 2).coerceIn(0f, (boundsWidth - w).coerceAtLeast(0f))
    val y = (anchor.y - h - 10.dp.toPx()).coerceAtLeast(minTop)
    drawRoundRect(style.tooltipBg, Offset(x, y), Size(w, h), CornerRadius(12.dp.toPx()))
    drawText(t, topLeft = Offset(x + padH, y + padV))
    drawText(v, topLeft = Offset(x + padH, y + padV + t.size.height))
    if (x2 != null) drawText(x2, topLeft = Offset(x + padH, y + padV + t.size.height + v.size.height))
}

@Composable
internal fun rememberMeasurer(): TextMeasurer = rememberTextMeasurer()

internal fun DrawScope.drawGridLine(style: ChartStyle, y: Float, x0: Float, x1: Float) {
    drawLine(style.grid, Offset(x0, y), Offset(x1, y), strokeWidth = 1.dp.toPx())
}

internal fun DrawScope.drawAxisText(measurer: TextMeasurer, style: ChartStyle, text: String, x: Float, yCenter: Float, align: Int = 0) {
    val r = measurer.measure(text, style.axisText)
    val left = when (align) { -1 -> x; 1 -> x - r.size.width; else -> x - r.size.width / 2f }
    drawText(r, topLeft = Offset(left, yCenter - r.size.height / 2f))
}

internal fun Stroke.Companion.round(width: Float) = Stroke(width = width, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
