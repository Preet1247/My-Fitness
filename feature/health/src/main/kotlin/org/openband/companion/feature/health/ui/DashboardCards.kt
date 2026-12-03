package org.openband.companion.feature.health.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import org.openband.companion.core.database.StressLevel
import org.openband.companion.core.designsystem.IconBadge
import org.openband.companion.core.designsystem.OBCard
import org.openband.companion.core.designsystem.RingProgress
import org.openband.companion.core.designsystem.RingSpec
import org.openband.companion.core.designsystem.SparkStyle
import org.openband.companion.core.designsystem.Sparkline
import org.openband.companion.core.designsystem.health
import org.openband.companion.feature.health.Metric
import org.openband.companion.feature.health.R
import org.openband.companion.feature.health.dashboard.ActivityUi
import org.openband.companion.feature.health.dashboard.ConnectionState
import org.openband.companion.feature.health.dashboard.DashboardCard
import org.openband.companion.feature.health.dashboard.DashboardLayout
import org.openband.companion.feature.health.dashboard.DashboardUi
import org.openband.companion.feature.health.dashboard.DeviceOverviewUi
import org.openband.companion.feature.health.formatDistance
import org.openband.companion.feature.health.formatInt

// ---------------------------------------------------------------- helpers

@Composable
private fun cardName(c: DashboardCard): String = stringResource(
    when (c) {
        DashboardCard.DEVICE -> R.string.dash_card_device
        DashboardCard.ACTIVITY -> R.string.dash_card_activity
        DashboardCard.HEART_RATE -> R.string.dash_card_hr
        DashboardCard.RESTING_HR -> R.string.dash_card_resting_hr
        DashboardCard.SLEEP -> R.string.dash_card_sleep
        DashboardCard.SPO2 -> R.string.dash_card_spo2
        DashboardCard.STRESS -> R.string.dash_card_stress
        DashboardCard.WORKOUTS -> R.string.dash_card_workouts
    },
)

private fun cardIcon(c: DashboardCard): ImageVector = when (c) {
    DashboardCard.DEVICE -> Icons.Rounded.Watch
    DashboardCard.ACTIVITY -> Icons.AutoMirrored.Rounded.DirectionsWalk
    DashboardCard.HEART_RATE -> Icons.Rounded.FavoriteBorder
    DashboardCard.RESTING_HR -> Icons.Rounded.MonitorHeart
    DashboardCard.SLEEP -> Icons.Rounded.Bedtime
    DashboardCard.SPO2 -> Icons.Rounded.Air
    DashboardCard.STRESS -> Icons.Rounded.SelfImprovement
    DashboardCard.WORKOUTS -> Icons.Rounded.FitnessCenter
}

@Composable
private fun cardColor(c: DashboardCard): Color {
    val h = MaterialTheme.health
    return when (c) {
        DashboardCard.DEVICE -> MaterialTheme.colorScheme.primary
        DashboardCard.ACTIVITY -> h.steps
        DashboardCard.HEART_RATE, DashboardCard.RESTING_HR -> h.heart
        DashboardCard.SLEEP -> h.sleep
        DashboardCard.SPO2 -> h.spo2
        DashboardCard.STRESS -> h.stress
        DashboardCard.WORKOUTS -> h.workout
    }
}

@Composable
private fun duration(minutes: Int): String {
    val m = minutes.coerceAtLeast(0)
    return when {
        m / 60 == 0 -> stringResource(R.string.dash_duration_m, m % 60)
        m % 60 == 0 -> stringResource(R.string.dash_duration_h, m / 60)
        else -> stringResource(R.string.dash_duration_hm, m / 60, m % 60)
    }
}

private fun clock(ms: Long, zone: ZoneId): String = Instant.ofEpochMilli(ms).atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm"))

private fun dateTime(ms: Long, zone: ZoneId): String {
    val f = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
    f.timeZone = java.util.TimeZone.getTimeZone(zone)
    return f.format(Date(ms))
}

@Composable
private fun Heading(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}

// ---------------------------------------------------------------- device card

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DeviceCard(device: DeviceOverviewUi, zone: ZoneId, onOpen: () -> Unit, onSync: () -> Unit) {
    val unknown = stringResource(R.string.dash_device_unknown)
    val connectionText = stringResource(
        when (device.connection) {
            ConnectionState.CONNECTED -> R.string.dash_device_connected
            ConnectionState.NOT_CONNECTED -> R.string.dash_device_not_connected
            ConnectionState.UNKNOWN -> R.string.dash_device_unknown
        },
    )
    val statusColor = when (device.connection) {
        ConnectionState.CONNECTED -> MaterialTheme.health.success
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    OBCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BandIllustration(Modifier.size(width = 56.dp, height = 72.dp), device.connection == ConnectionState.CONNECTED)
            Column(Modifier.padding(start = 16.dp).weight(1f)) {
                Heading(device.name ?: stringResource(if (device.paired) R.string.dash_card_device else R.string.dash_device_no_band))
                Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(statusColor, CircleShape))
                    Text(connectionText, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium, color = statusColor)
                }
                if (device.model != null) {
                    Text(device.model, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else if (!device.paired) {
                    Text(stringResource(R.string.dash_device_no_band_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        FlowRow(
            Modifier.fillMaxWidth().padding(top = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            InfoCell(stringResource(R.string.dash_device_battery), device.batteryPercent?.let { stringResource(R.string.dash_device_battery_value, it) } ?: unknown)
            InfoCell(stringResource(R.string.dash_device_last_sync), device.lastSyncMs?.let { dateTime(it, zone) } ?: stringResource(R.string.dash_device_never))
            InfoCell(stringResource(R.string.dash_device_firmware), device.firmwareVersion ?: unknown)
        }
        FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onSync, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), modifier = Modifier.heightIn(min = 48.dp)) {
                Icon(Icons.Rounded.Sync, null, Modifier.size(18.dp))
                Text(stringResource(R.string.dash_device_sync_now), Modifier.padding(start = 8.dp))
            }
            OutlinedButton(onClick = onOpen, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.dash_device_open))
            }
        }
    }
}

@Composable
private fun InfoCell(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall)
    }
}

/** Generic band drawing (own artwork): a rounded screen on a strap. Decorative apart from its description. */
@Composable
internal fun BandIllustration(modifier: Modifier = Modifier, active: Boolean = false) {
    val strap = MaterialTheme.colorScheme.surfaceVariant
    val body = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
    val screen = MaterialTheme.colorScheme.surface
    val accent = if (active) MaterialTheme.health.success else MaterialTheme.colorScheme.outline
    val cd = stringResource(R.string.dash_device_illustration)
    Canvas(modifier.semantics { contentDescription = cd }) {
        val w = size.width
        val h = size.height
        drawRoundRect(strap, Offset(w * 0.22f, 0f), Size(w * 0.56f, h), CornerRadius(w * 0.12f))
        val bw = w * 0.82f
        val bh = h * 0.52f
        val left = (w - bw) / 2
        val top = (h - bh) / 2
        drawRoundRect(body, Offset(left, top), Size(bw, bh), CornerRadius(w * 0.22f))
        drawRoundRect(screen, Offset(left + bw * 0.1f, top + bh * 0.08f), Size(bw * 0.8f, bh * 0.84f), CornerRadius(w * 0.16f))
        drawCircle(accent, radius = w * 0.1f, center = Offset(w / 2, top + bh * 0.5f))
    }
}

// ---------------------------------------------------------------- activity card

@Composable
internal fun ActivityCard(a: ActivityUi) {
    val h = MaterialTheme.health
    val noData = stringResource(R.string.dash_value_dash)
    val steps = a.steps
    val stepsText = steps?.let { formatInt(it) } ?: noData
    val kcalText = a.kcal?.let { stringResource(R.string.dash_value_kcal, formatInt(it)) } ?: noData
    val activeText = a.activeMinutes?.let { stringResource(R.string.dash_value_min, it) } ?: noData
    val distanceText = a.distanceMeters?.let { m -> formatDistance(m, a.units).let { stringResource(R.string.dash_value_distance, it.first, it.second) } } ?: noData

    val stepsLabel = stringResource(R.string.dash_steps)
    val ringDescription = if (steps == null) stringResource(R.string.dash_ring_no_data, stepsLabel)
    else stringResource(R.string.dash_ring_description, stepsLabel, stepsText, stringResource(R.string.dash_goal_of, formatInt(a.stepGoal)))
    val stacked = LocalDensity.current.fontScale > 1.3f

    OBCard(Modifier.fillMaxWidth()) {
        Heading(stringResource(R.string.dash_card_activity), Modifier.padding(bottom = 12.dp))
        val ring: @Composable () -> Unit = {
            Box(Modifier.clearAndSetSemantics { contentDescription = ringDescription }) {
                RingProgress(
                    listOf(
                        RingSpec(a.progress(steps, a.stepGoal), h.steps),
                        RingSpec(a.progress(a.kcal, a.kcalGoal), h.calories),
                        RingSpec(a.progress(a.activeMinutes, a.activeGoal), h.activeMinutes),
                    ),
                    size = (140 * LocalDensity.current.fontScale.coerceIn(1f, 1.6f)).dp, stroke = 11.dp, gap = 4.dp,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(stepsText, style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.dash_steps_unit), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        val lines: @Composable (Modifier) -> Unit = { m ->
            Column(m, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                StatLine(h.steps, stringResource(R.string.dash_steps), stepsText, if (steps != null) stringResource(R.string.dash_goal_of, formatInt(a.stepGoal)) else null)
                StatLine(h.calories, stringResource(R.string.dash_calories_estimated), kcalText, if (a.kcal != null) stringResource(R.string.dash_goal_of_kcal, formatInt(a.kcalGoal)) else null)
                StatLine(h.activeMinutes, stringResource(R.string.dash_active_estimated), activeText, if (a.activeMinutes != null) stringResource(R.string.dash_goal_of_min, a.activeGoal) else null)
                StatLine(MaterialTheme.colorScheme.outline, stringResource(R.string.dash_distance_estimated), distanceText, null)
            }
        }
        if (stacked) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                ring()
                lines(Modifier.fillMaxWidth())
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ring()
                lines(Modifier.padding(start = 20.dp).weight(1f))
            }
        }
        Text(
            stringResource(if (steps == null) R.string.dash_no_steps else R.string.dash_activity_note),
            Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun StatLine(color: Color, label: String, value: String, goal: String?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(4.dp).height(36.dp).background(color, CircleShape))
        Column(Modifier.padding(start = 10.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(value, style = MaterialTheme.typography.titleMedium)
                if (goal != null) Text(" $goal", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 2.dp))
            }
        }
    }
}

// ---------------------------------------------------------------- tiles

@Composable
internal fun Tile(card: DashboardCard, ui: DashboardUi, zone: ZoneId, actions: DashboardActions) {
    when (card) {
        DashboardCard.HEART_RATE -> {
            val v = ui.heart
            TileCard(
                card, v.latestBpm?.toString(), stringResource(R.string.dash_unit_bpm),
                if (v.latestBpm != null && v.latestAtMs != null) stringResource(R.string.dash_hr_latest, clock(v.latestAtMs, zone)) else stringResource(R.string.dash_hr_none),
                v.spark, false, onClick = { actions.onOpenMetric(Metric.HEART_RATE) },
            )
        }
        DashboardCard.RESTING_HR -> {
            val v = ui.heart
            TileCard(
                card, v.restingBpm?.toString(), stringResource(R.string.dash_unit_bpm),
                stringResource(if (v.restingBpm != null) R.string.dash_resting_estimated else R.string.dash_resting_none),
                emptyList(), false, estimated = true, onClick = { actions.onOpenMetric(Metric.HEART_RATE) },
            )
        }
        DashboardCard.SLEEP -> {
            val v = ui.sleep
            val label = v.score?.let { s ->
                stringResource(R.string.dash_sleep_score, s, stringResource(if (s >= 80) R.string.dash_score_good else if (s >= 60) R.string.dash_score_fair else R.string.dash_score_low))
            }
            TileCard(card, v.sleepMin?.let { duration(it) }, null, label ?: stringResource(R.string.dash_sleep_none), v.spark, true, onClick = { actions.onOpenMetric(Metric.SLEEP) })
        }
        DashboardCard.SPO2 -> {
            val v = ui.spo2
            TileCard(
                card, v.percent?.toString(), stringResource(R.string.dash_unit_percent),
                if (v.percent != null && v.atMs != null) stringResource(R.string.dash_spo2_latest, clock(v.atMs, zone)) else stringResource(R.string.dash_spo2_none),
                v.spark, false, onClick = { actions.onOpenMetric(Metric.SPO2) },
            )
        }
        DashboardCard.STRESS -> {
            val v = ui.stress
            val level = v.level?.let { stringResource(stressLabel(it)) }
            TileCard(card, v.score?.toString(), null, level ?: stringResource(R.string.dash_stress_none), v.spark, false, onClick = { actions.onOpenMetric(Metric.STRESS) })
        }
        DashboardCard.WORKOUTS -> {
            val v = ui.workouts
            val caption = if (v.countThisWeek == 0) stringResource(R.string.dash_workouts_none) else duration(v.totalMinutes).let { stringResource(R.string.dash_workouts_total, it) }
            val title = if (v.countThisWeek == 0) null else pluralStringResource(R.plurals.dash_workouts_this_week, v.countThisWeek, v.countThisWeek)
            TileCard(card, if (v.countThisWeek == 0) null else v.countThisWeek.toString(), null, title?.let { "$it · $caption" } ?: caption, v.spark, true, onClick = actions.onOpenWorkouts)
        }
        else -> Unit
    }
}

private fun stressLabel(l: StressLevel): Int = when (l) {
    StressLevel.RELAXED -> R.string.dash_stress_relaxed
    StressLevel.NORMAL -> R.string.dash_stress_normal
    StressLevel.MEDIUM -> R.string.dash_stress_medium
    StressLevel.HIGH -> R.string.dash_stress_high
}

@Composable
private fun TileCard(
    card: DashboardCard,
    value: String?,
    unit: String?,
    caption: String,
    spark: List<Float?>,
    bars: Boolean,
    onClick: () -> Unit,
    estimated: Boolean = false,
) {
    val accent = cardColor(card)
    OBCard(Modifier.fillMaxSize(), onClick = onClick, contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            IconBadge(cardIcon(card), accent, size = 30.dp)
            Text(cardName(card), Modifier.padding(start = 10.dp).weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleSmall)
        }
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.Bottom) {
            Text(value ?: stringResource(R.string.dash_value_dash), style = MaterialTheme.typography.headlineLarge, color = if (value == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
            if (unit != null && value != null) Text(unit, Modifier.padding(start = 4.dp, bottom = 4.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (estimated && value != null) {
            Text(stringResource(R.string.dash_estimated), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(caption, Modifier.padding(top = 2.dp, bottom = 10.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (spark.isNotEmpty()) Sparkline(spark, accent, style = if (bars) SparkStyle.BARS else SparkStyle.LINE)
    }
}

// ---------------------------------------------------------------- edit mode

@Composable
internal fun EditHeader(onDone: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.dash_edit_title), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            Button(onClick = onDone, modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.dash_done)) }
        }
        Text(stringResource(R.string.dash_edit_hint), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun EditList(layout: DashboardLayout, actions: DashboardActions) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        layout.order.forEach { card ->
            val name = cardName(card)
            val hidden = layout.isHidden(card)
            val shown = stringResource(R.string.dash_state_shown)
            val hiddenText = stringResource(R.string.dash_state_hidden)
            OBCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(cardIcon(card), if (hidden) MaterialTheme.colorScheme.outline else cardColor(card), size = 32.dp)
                    Text(
                        name, Modifier.padding(horizontal = 12.dp).weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (hidden) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    )
                    IconButton(onClick = { actions.onMoveCard(card, -1) }, enabled = layout.canMove(card, -1)) {
                        Icon(Icons.Rounded.ArrowUpward, stringResource(R.string.dash_move_up, name))
                    }
                    IconButton(onClick = { actions.onMoveCard(card, 1) }, enabled = layout.canMove(card, 1)) {
                        Icon(Icons.Rounded.ArrowDownward, stringResource(R.string.dash_move_down, name))
                    }
                    val toggleDescription = stringResource(R.string.dash_toggle_card, name)
                    Switch(
                        checked = !hidden, onCheckedChange = { actions.onToggleCard(card) },
                        modifier = Modifier.padding(start = 4.dp).semantics {
                            contentDescription = toggleDescription
                            stateDescription = if (hidden) hiddenText else shown
                        },
                    )
                }
            }
        }
        OutlinedButton(onClick = actions.onResetLayout, modifier = Modifier.padding(top = 8.dp).height(48.dp)) {
            Text(stringResource(R.string.dash_reset))
        }
    }
}
