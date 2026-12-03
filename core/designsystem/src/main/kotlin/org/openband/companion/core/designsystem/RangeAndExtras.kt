package org.openband.companion.core.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/** "↑ 12% vs previous 30 days". Arrow colour is neutral: more is not always better (e.g. resting heart rate). */
@Composable
fun TrendBadge(trend: Trend, caption: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    val dir = when (trend.direction) { TrendDirection.UP -> "Up"; TrendDirection.DOWN -> "Down"; TrendDirection.FLAT -> "Unchanged" }
    val spoken = trend.percent?.let { "$dir ${"%.0f".format(kotlin.math.abs(it))} percent $caption" } ?: "$dir $caption"
    Surface(modifier.semantics(mergeDescendants = true) { contentDescription = spoken }, shape = CircleShape, color = color.copy(alpha = 0.12f)) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(trend.text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(caption, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Scrollable row of quick-range chips (Today, Yesterday, 7 days, ...). */
@Composable
fun RangeChips(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { i, label ->
            FilterChip(selected == i, { onSelect(i) }, { Text(label, style = MaterialTheme.typography.labelLarge) })
        }
    }
}

private fun LocalDate.utcMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
private fun Long.utcDate(): LocalDate = java.time.Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

/** Body of the custom range picker (Material 3 DateRangePicker); selectable dates end at [maxDate]. Inclusive end. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomRangePickerBody(
    initialStart: LocalDate?,
    initialEnd: LocalDate?,
    maxDate: LocalDate,
    onChange: (LocalDate?, LocalDate?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val max = maxDate.utcMillis()
    val state = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initialStart?.utcMillis(),
        initialSelectedEndDateMillis = initialEnd?.utcMillis(),
        initialDisplayedMonthMillis = (initialEnd ?: maxDate).utcMillis(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= max
            override fun isSelectableYear(year: Int) = year <= maxDate.year
        },
    )
    androidx.compose.runtime.LaunchedEffect(state.selectedStartDateMillis, state.selectedEndDateMillis) {
        onChange(state.selectedStartDateMillis?.utcDate(), state.selectedEndDateMillis?.utcDate())
    }
    DateRangePicker(state, modifier, title = { Text("Select range", Modifier.padding(start = 24.dp, top = 16.dp), style = MaterialTheme.typography.labelLarge) }, showModeToggle = false)
}

/** Dialog around [CustomRangePickerBody]. [onConfirm] gets an inclusive start and end date. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomRangeDialog(initialStart: LocalDate?, initialEnd: LocalDate?, maxDate: LocalDate, onConfirm: (LocalDate, LocalDate) -> Unit, onDismiss: () -> Unit) {
    var start by remember { androidx.compose.runtime.mutableStateOf(initialStart) }
    var end by remember { androidx.compose.runtime.mutableStateOf(initialEnd) }
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton({ val s = start; val e = end ?: s; if (s != null && e != null) onConfirm(minOf(s, e), maxOf(s, e)) }, enabled = start != null) { Text("Apply") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    ) {
        CustomRangePickerBody(initialStart, initialEnd, maxDate, { s, e -> start = s; end = e }, Modifier.height(520.dp))
    }
}

// ---------------------------------------------------------------- activity calendar heat-map

/** One calendar day: [value] null = no recorded data (drawn as an outlined empty cell, never as zero). */
data class CalendarCell(val date: LocalDate, val value: Float?, val description: String)

/**
 * Month grids (Monday first) with one cell per day, coloured in 5 steps relative to [goal] (or the largest value when
 * no goal). Days without data are outlined, days reaching the goal get a dot. Tap a day for its value.
 */
@Composable
fun ActivityCalendar(
    cells: List<CalendarCell>,
    color: Color,
    goal: Float?,
    modifier: Modifier = Modifier,
    unitLabel: String = "steps",
    selectedDate: LocalDate? = null,
    onSelect: (LocalDate?) -> Unit = {},
    locale: Locale = Locale.getDefault(),
) {
    val byDate = remember(cells) { cells.associateBy { it.date } }
    val months = remember(cells) { cells.map { it.date.withDayOfMonth(1) }.distinct().sorted() }
    val peak = remember(cells, goal) { goal ?: (cells.mapNotNull { it.value }.maxOrNull() ?: 1f) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth()) {
            DayOfWeek.entries.forEach { d ->
                Text(d.getDisplayName(TextStyle.NARROW, locale), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        months.forEach { m ->
            Text("${m.month.getDisplayName(TextStyle.FULL, locale)} ${m.year}", style = MaterialTheme.typography.titleSmall)
            val lead = m.dayOfWeek.value - 1
            val days = m.lengthOfMonth()
            val rows = (lead + days + 6) / 7
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (r in 0 until rows) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (c in 0 until 7) {
                            val dayNo = r * 7 + c - lead + 1
                            if (dayNo < 1 || dayNo > days) { Spacer(Modifier.weight(1f).aspectRatio(1f)); continue }
                            val date = m.withDayOfMonth(dayNo)
                            val cell = byDate[date]
                            val v = cell?.value
                            val level = if (v == null) -1 else levelOf(v, peak)
                            val bg = when (level) { -1 -> Color.Transparent; 0 -> color.copy(alpha = 0.14f); 1 -> color.copy(alpha = 0.32f); 2 -> color.copy(alpha = 0.52f); 3 -> color.copy(alpha = 0.75f); else -> color }
                            val onBg = if (level >= 3) Color.White else MaterialTheme.colorScheme.onSurface
                            val spoken = cell?.description ?: "${date.dayOfMonth} ${date.month.getDisplayName(TextStyle.FULL, locale)}: no data"
                            Box(
                                Modifier.weight(1f).aspectRatio(1f)
                                    .background(bg, RoundedCornerShape(6.dp))
                                    .border(
                                        if (date == selectedDate) BorderStroke(2.dp, MaterialTheme.colorScheme.onSurface) else if (level == -1) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else BorderStroke(0.dp, Color.Transparent),
                                        RoundedCornerShape(6.dp),
                                    )
                                    .clickable { onSelect(if (date == selectedDate) null else date) }
                                    .semantics { contentDescription = spoken },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(dayNo.toString(), style = MaterialTheme.typography.labelSmall, color = if (level == -1) MaterialTheme.colorScheme.onSurfaceVariant else onBg)
                                if (goal != null && v != null && v >= goal) Box(Modifier.align(Alignment.TopEnd).padding(3.dp).size(5.dp).background(if (level >= 3) Color.White else color, CircleShape))
                            }
                        }
                    }
                }
            }
        }
        val sel = selectedDate?.let { byDate[it] }
        Text(
            sel?.description ?: if (selectedDate != null) "No data recorded for that day" else "Tap a day to see its $unitLabel",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Less", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            listOf(0.14f, 0.32f, 0.52f, 0.75f, 1f).forEach { a -> Box(Modifier.size(14.dp).background(color.copy(alpha = a), RoundedCornerShape(3.dp))) }
            Text("More", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Box(Modifier.padding(start = 12.dp).size(14.dp).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(3.dp)))
            Text("No data", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (goal != null) { Box(Modifier.padding(start = 12.dp).size(6.dp).background(color, CircleShape)); Text("Goal met", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/** Intensity step 0..4 of [v] relative to [peak]: <25%, <50%, <75%, <100%, >=100%. */
fun levelOf(v: Float, peak: Float): Int {
    if (peak <= 0f) return 0
    val r = v / peak
    return when { r < 0.25f -> 0; r < 0.5f -> 1; r < 0.75f -> 2; r < 1f -> 3; else -> 4 }
}

// ---------------------------------------------------------------- route canvas

/** A GPS sample. Only drawn if a route source exists; the app has none yet. */
data class GeoPoint(val lat: Double, val lon: Double)

/**
 * Projects lat/lon to a padded box (equirectangular, longitude scaled by cos(latitude) so shapes are not stretched).
 * Returns x,y pairs, or empty for fewer than 2 points. Pure; unit-tested.
 */
fun projectRoute(points: List<GeoPoint>, width: Float, height: Float, pad: Float): FloatArray {
    if (points.size < 2 || width <= 2 * pad || height <= 2 * pad) return FloatArray(0)
    val latMid = points.sumOf { it.lat } / points.size
    val kx = cos(Math.toRadians(latMid))
    val xsRaw = DoubleArray(points.size) { points[it].lon * kx }
    val ysRaw = DoubleArray(points.size) { -points[it].lat }
    val minX = xsRaw.min(); val maxX = xsRaw.max(); val minY = ysRaw.min(); val maxY = ysRaw.max()
    val w = max(maxX - minX, 1e-9); val h = max(maxY - minY, 1e-9)
    val scale = min((width - 2 * pad) / w, (height - 2 * pad) / h)
    val ox = pad + ((width - 2 * pad) - w * scale) / 2
    val oy = pad + ((height - 2 * pad) - h * scale) / 2
    val out = FloatArray(points.size * 2)
    for (i in points.indices) {
        out[2 * i] = (ox + (xsRaw[i] - minX) * scale).toFloat()
        out[2 * i + 1] = (oy + (ysRaw[i] - minY) * scale).toFloat()
    }
    return out
}

/** Draws a workout route as a polyline with start/end markers. No map tiles, no network. */
@Composable
fun RouteCanvas(points: List<GeoPoint>, color: Color, modifier: Modifier = Modifier, height: Dp = 220.dp, startColor: Color = Color(0xFF2E9E5B)) {
    val outline = MaterialTheme.colorScheme.outlineVariant
    Spacer(
        modifier.fillMaxWidth().height(height)
            .semantics { contentDescription = "Route outline with ${points.size} GPS points, no map background" }
            .drawWithCache {
                val pad = 16f * density
                val xy = projectRoute(points, size.width, size.height, pad)
                val path = Path()
                for (i in 0 until xy.size / 2) if (i == 0) path.moveTo(xy[0], xy[1]) else path.lineTo(xy[2 * i], xy[2 * i + 1])
                onDrawBehind {
                    drawRoundRect(outline.copy(alpha = 0.25f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(16f * density))
                    if (xy.isEmpty()) return@onDrawBehind
                    drawPath(path, color, style = Stroke(3.5f * density, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    drawCircle(Color.White, 8f * density, Offset(xy[0], xy[1])); drawCircle(startColor, 5.5f * density, Offset(xy[0], xy[1]))
                    val n = xy.size / 2 - 1
                    drawCircle(Color.White, 8f * density, Offset(xy[2 * n], xy[2 * n + 1])); drawCircle(color, 5.5f * density, Offset(xy[2 * n], xy[2 * n + 1]))
                }
            },
    )
}

