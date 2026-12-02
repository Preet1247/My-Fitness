package org.openband.companion.core.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Immutable
data class RingSpec(val progress: Float, val color: Color)

/** Concentric activity rings, outermost first. Each ring animates to `progress` (clamped to 0..1). */
@Composable
fun RingProgress(
    rings: List<RingSpec>,
    modifier: Modifier = Modifier,
    size: Dp = 176.dp,
    stroke: Dp = 17.dp,
    gap: Dp = 5.dp,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    val progress = remember(rings) { Animatable(0f) }
    LaunchedEffect(rings) { progress.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    val density = LocalDensity.current.density
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val sw = stroke.toPx()
            rings.forEachIndexed { i, r ->
                val inset = sw / 2 + i * (sw + gap.toPx())
                val d = this.size.width - inset * 2
                if (d <= 0f) return@forEachIndexed
                val tl = Offset(inset, inset)
                drawArc(track.copy(alpha = 0.7f), 0f, 360f, false, tl, Size(d, d), style = Stroke(sw))
                val sweep = 360f * r.progress.coerceIn(0f, 1f) * progress.value
                if (sweep > 0.5f) {
                    drawArc(
                        Brush.sweepGradient(listOf(r.color.copy(alpha = 0.75f), r.color, r.color.copy(alpha = 0.75f)), center = this.center),
                        -90f, sweep, false, tl, Size(d, d), style = Stroke(sw, cap = StrokeCap.Round),
                    )
                }
            }
        }
        content()
    }
}

@Immutable
data class DistributionPart(val label: String, val fraction: Float, val color: Color, val valueText: String)

/** Horizontal segmented bar with a legend row beneath (HR zones, stress levels, sleep stages). */
@Composable
fun DistributionBar(parts: List<DistributionPart>, modifier: Modifier = Modifier, barHeight: Dp = 14.dp, showLegend: Boolean = true) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    val total = parts.sumOf { it.fraction.toDouble() }.toFloat()
    val progress = remember(parts) { Animatable(0f) }
    LaunchedEffect(parts) { progress.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Canvas(Modifier.fillMaxWidth().height(barHeight)) {
            val gapPx = 3.dp.toPx()
            if (total <= 0f) { drawRoundRect(track, Offset.Zero, size, CornerRadius(size.height / 2)); return@Canvas }
            val active = parts.filter { it.fraction > 0f }
            val usable = size.width - gapPx * (active.size - 1)
            var x = 0f
            active.forEachIndexed { i, p ->
                val w = usable * (p.fraction / total) * progress.value
                if (w > 0f) {
                    val r = size.height / 2
                    drawRoundRect(p.color, Offset(x, 0f), Size(w, size.height), CornerRadius(minOf(r, w / 2)))
                }
                x += usable * (p.fraction / total) * progress.value + gapPx
            }
        }
        if (showLegend) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                parts.forEach { p ->
                    Column(horizontalAlignment = Alignment.Start) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).background(p.color, CircleShape))
                            Text(p.label, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(p.valueText, Modifier.padding(start = 14.dp), style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
    }
}

/**
 * Semicircular gauge split into coloured [bands] (each a fraction of the arc) with a marker at [value] (0..1).
 * [content] is drawn in the centre (e.g. the numeric value).
 */
@Composable
fun GaugeChart(
    bands: List<Pair<Float, Color>>,
    value: Float?,
    modifier: Modifier = Modifier,
    size: Dp = 240.dp,
    stroke: Dp = 22.dp,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val track = MaterialTheme.colorScheme.surface
    val ink = MaterialTheme.colorScheme.onSurface
    val progress = remember(value) { Animatable(0f) }
    LaunchedEffect(value) { progress.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    Box(modifier.width(size).height(size * 0.62f), contentAlignment = Alignment.BottomCenter) {
        Canvas(Modifier.width(size).height(size * 0.62f)) {
            val sw = stroke.toPx()
            val d = this.size.width - sw
            val tl = Offset(sw / 2, sw / 2)
            val total = bands.sumOf { it.first.toDouble() }.toFloat()
            val gapDeg = 2.5f
            var start = 180f
            bands.forEach { (frac, color) ->
                val sweep = 180f * frac / total
                drawArc(color, start + gapDeg / 2, (sweep - gapDeg).coerceAtLeast(0.5f), false, tl, Size(d, d), style = Stroke(sw, cap = StrokeCap.Butt))
                start += sweep
            }
            value?.let { v ->
                val ang = (180f + 180f * v.coerceIn(0f, 1f) * progress.value) * (PI / 180f).toFloat()
                val r = d / 2
                val c = Offset(this.size.width / 2, this.size.width / 2)
                val p = Offset(c.x + r * cos(ang), c.y + r * sin(ang))
                drawCircle(track, sw * 0.66f, p)
                drawCircle(ink, sw * 0.34f, p)
            }
        }
        content()
    }
}

/** Small legend chip: coloured dot + text. */
@Composable
fun LegendDot(color: Color, text: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Text(text, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
