package org.openband.companion.feature.devices

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.openband.companion.core.designsystem.health

@Composable
fun toneColor(tone: Tone): Color = when (tone) {
    Tone.OK -> MaterialTheme.health.success
    Tone.WARN -> MaterialTheme.health.warning
    Tone.BAD -> MaterialTheme.colorScheme.error
    Tone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
}

/** Four ascending bars; [bars] of them are filled. Has a content description for accessibility. */
@Composable
fun SignalBars(bars: Int, modifier: Modifier = Modifier) {
    val on = MaterialTheme.colorScheme.primary
    val off = MaterialTheme.colorScheme.outlineVariant
    Row(
        modifier.semantics { contentDescription = "Signal strength $bars of 4" },
        horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom,
    ) {
        for (i in 1..4) Box(Modifier.width(5.dp).height((5 + i * 4).dp).clip(RoundedCornerShape(2.dp)).background(if (i <= bars) on else off))
    }
}

/**
 * Radar-style pulse: three rings expand and fade, offset in phase. One float animation drives all of them,
 * so it costs one invalidation per frame. When [active] is false (or [animate] is false) a static ring is drawn.
 */
@Composable
fun RadarPulse(active: Boolean, modifier: Modifier = Modifier, animate: Boolean = true, staticPhase: Float = 0.35f) {
    val color = MaterialTheme.colorScheme.primary
    val phase: Float = if (active && animate) {
        val t = rememberInfiniteTransition(label = "radar")
        val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart), label = "phase")
        p
    } else staticPhase
    Box(modifier.size(200.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(200.dp)) {
            val maxR = size.minDimension / 2f
            val c = Offset(size.width / 2f, size.height / 2f)
            if (active) {
                for (k in 0 until 3) {
                    val p = (phase + k / 3f) % 1f
                    drawCircle(color.copy(alpha = (1f - p) * 0.55f), radius = maxR * (0.28f + 0.72f * p), center = c, style = Stroke(width = 3.dp.toPx()))
                }
            } else {
                drawCircle(color.copy(alpha = 0.25f), radius = maxR * 0.62f, center = c, style = Stroke(width = 2.dp.toPx()))
            }
            drawCircle(color.copy(alpha = 0.12f), radius = maxR * 0.28f, center = c)
        }
        Icon(Icons.Rounded.Watch, null, Modifier.size(40.dp), tint = color)
    }
}

/** Label on the left, value on the right; the optional hint wraps below in a smaller style. */
@Composable
fun KeyValueRow(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = MaterialTheme.colorScheme.onSurface, dot: Color? = null, hint: String? = null) {
    Column(modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (dot != null) Box(Modifier.padding(end = 8.dp).size(8.dp).clip(CircleShape).background(dot))
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            // Long values share the width with the label instead of squeezing it to a few letters per line.
            Text(
                value, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium, color = valueColor,
                fontWeight = FontWeight.Medium, textAlign = androidx.compose.ui.text.style.TextAlign.End,
            )
        }
        if (hint != null) Text(hint, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Numbered step list used by the troubleshooting and pairing screens. */
@Composable
fun NumberedSteps(steps: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        steps.forEachIndexed { i, (title, body) ->
            Row(verticalAlignment = Alignment.Top) {
                Box(Modifier.size(28.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                    Text("${i + 1}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall)
                    Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
