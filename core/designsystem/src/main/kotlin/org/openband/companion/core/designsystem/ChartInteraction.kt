package org.openband.companion.core.designsystem

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** Compose state holder around the pure [Viewport]: the visible window of a zoomable / scrollable chart. */
@Stable
class ChartViewportState(
    /** Total data extent in data units (bars or days). */
    val total: Float,
    /** Smallest allowed visible span. */
    val minSpan: Float,
    /** Day-boundary snapping unit (0 = free). */
    val snapUnit: Float,
    initial: Viewport,
) {
    var vp: Viewport by mutableStateOf(initial.clamp(total))
        private set

    val zoomable: Boolean get() = total > minSpan + 0.001f
    val isZoomed: Boolean get() = vp.isZoomed(total)

    fun zoom(factor: Float, focus: Float = 0.5f) { vp = vp.zoom(factor, focus, total, minSpan) }
    fun panBy(delta: Float) { vp = vp.panBy(delta, total) }
    fun snap() { vp = vp.snapped(total, snapUnit) }
    fun showAll() { vp = Viewport(0f, total) }
}

/**
 * Chart gestures: tap/drag selects; when [state] is zoomed, a one-finger horizontal drag pans (tap still selects);
 * two fingers pinch-zoom around the centroid. Releasing snaps to day boundaries. [onSelect] gets x in px.
 * [plotWidth] returns the plot width in px given the full width.
 */
internal fun Modifier.chartGestures(
    key: Any?,
    state: ChartViewportState?,
    plotWidth: (Float) -> Float,
    onSelect: (Float) -> Unit,
): Modifier = pointerInput(key, state) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        onSelect(down.position.x)
        var mode = 0 // 0 undecided, 1 scrub, 2 pan, 3 pinch
        var accum = 0f
        val slop = viewConfiguration.touchSlop
        while (true) {
            val ev: PointerEvent = awaitPointerEvent()
            val pressed = ev.changes.filter { it.pressed }
            if (pressed.isEmpty()) break
            val pw = plotWidth(size.width.toFloat()).coerceAtLeast(1f)
            if (pressed.size >= 2 && state != null && state.zoomable) {
                mode = 3
                val zoom = ev.calculateZoom()
                val pan = ev.calculatePan()
                val c = ev.calculateCentroid()
                if (zoom != 1f) state.zoom(zoom, (c.x / pw).coerceIn(0f, 1f))
                if (pan.x != 0f) state.panBy(-pan.x / pw * state.vp.span)
                ev.changes.forEach { if (it.positionChanged()) it.consume() }
                continue
            }
            if (mode == 3) continue // ignore the remaining finger after a pinch
            val ch = pressed[0]
            if (ch.isConsumed) break
            val dx = ch.position.x - ch.previousPosition.x
            val dy = ch.position.y - ch.previousPosition.y
            if (mode == 0) {
                accum += dx
                if (abs(accum) > slop && abs(dx) >= abs(dy)) mode = if (state?.isZoomed == true) 2 else 1
            }
            when (mode) {
                1 -> { ch.consume(); onSelect(ch.position.x) }
                2 -> { ch.consume(); state!!.panBy(-dx / pw * state.vp.span) }
            }
        }
        state?.snap()
    }
}

private fun androidx.compose.ui.input.pointer.PointerInputChange.positionChanged() = position != previousPosition

/** Row of toggles above a chart: min/max/avg lines, previous-period comparison, data table, zoom buttons. */
@Composable
internal fun ChartToolbar(
    statsOn: Boolean,
    onStats: (Boolean) -> Unit,
    compareAvailable: Boolean,
    compareOn: Boolean,
    onCompare: (Boolean) -> Unit,
    compareLabel: String,
    tableOn: Boolean,
    onTable: (Boolean) -> Unit,
    zoom: ChartViewportState?,
    caption: String?,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(statsOn, { onStats(!statsOn) }, { Text("Min / max / avg", style = MaterialTheme.typography.labelMedium) })
            if (compareAvailable) FilterChip(compareOn, { onCompare(!compareOn) }, { Text(compareLabel, style = MaterialTheme.typography.labelMedium) })
            FilterChip(tableOn, { onTable(!tableOn) }, { Text("Data table", style = MaterialTheme.typography.labelMedium) })
            if (zoom != null && zoom.zoomable && !tableOn) {
                IconButton({ zoom.zoom(1.6f); zoom.snap() }) { Icon(Icons.Rounded.ZoomIn, "Zoom in") }
                IconButton({ zoom.zoom(1f / 1.6f); zoom.snap() }) { Icon(Icons.Rounded.ZoomOut, "Zoom out") }
            }
        }
        if (caption != null && !tableOn) {
            Text(caption, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** One row of the accessible "data table" view of a chart. */
data class TableRow(val title: String, val value: String, val previous: String? = null)

/** Plain list of the chart's values for screen-reader and precision use. Each row reads as one sentence. */
@Composable
fun ChartDataTable(rows: List<TableRow>, valueHeader: String, previousHeader: String? = null, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Text("Date", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(valueHeader, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (previousHeader != null) Text(previousHeader, Modifier.padding(start = 16.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        rows.forEach { r ->
            val desc = r.title + ": " + r.value + (r.previous?.let { ", previous period $it" } ?: "")
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).semantics(mergeDescendants = true) { contentDescription = desc }) {
                Text(r.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text(r.value, style = MaterialTheme.typography.bodyMedium)
                if (previousHeader != null) Text(r.previous ?: "–", Modifier.padding(start = 16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        }
    }
}
