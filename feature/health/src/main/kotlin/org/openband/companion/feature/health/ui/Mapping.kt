package org.openband.companion.feature.health.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import org.openband.companion.core.designsystem.health
import org.openband.companion.feature.health.ColorRole
import org.openband.companion.feature.health.Metric
import org.openband.companion.feature.health.YFormat

@Composable
fun ColorRole.color(): Color {
    val h = MaterialTheme.health
    return when (this) {
        ColorRole.HEART -> h.heart
        ColorRole.SLEEP -> h.sleep
        ColorRole.SPO2 -> h.spo2
        ColorRole.STRESS -> h.stress
        ColorRole.STEPS -> h.steps
        ColorRole.CALORIES -> h.calories
        ColorRole.ACTIVE -> h.activeMinutes
        ColorRole.WORKOUT -> h.workout
        ColorRole.AWAKE -> h.stageAwake
        ColorRole.REM -> h.stageRem
        ColorRole.LIGHT -> h.stageLight
        ColorRole.DEEP -> h.stageDeep
        ColorRole.RELAXED -> h.stressRelaxed
        ColorRole.NORMAL -> h.stressNormal
        ColorRole.MEDIUM -> h.stressMedium
        ColorRole.HIGH -> h.stressHigh
        ColorRole.ZONE1 -> h.spo2
        ColorRole.ZONE2 -> h.steps
        ColorRole.ZONE3 -> h.stress
        ColorRole.ZONE4 -> h.calories
        ColorRole.ZONE5 -> h.heart
        ColorRole.NEUTRAL -> MaterialTheme.colorScheme.outline
    }
}

fun Metric.role(): ColorRole = when (this) {
    Metric.STEPS -> ColorRole.STEPS
    Metric.DISTANCE -> ColorRole.ACTIVE
    Metric.CALORIES -> ColorRole.CALORIES
    Metric.HEART_RATE -> ColorRole.HEART
    Metric.SLEEP -> ColorRole.SLEEP
    Metric.SPO2 -> ColorRole.SPO2
    Metric.STRESS -> ColorRole.STRESS
}

fun Metric.icon(): ImageVector = when (this) {
    Metric.STEPS -> Icons.AutoMirrored.Rounded.DirectionsWalk
    Metric.DISTANCE -> Icons.Rounded.Straighten
    Metric.CALORIES -> Icons.Rounded.LocalFireDepartment
    Metric.HEART_RATE -> Icons.Rounded.FavoriteBorder
    Metric.SLEEP -> Icons.Rounded.Bedtime
    Metric.SPO2 -> Icons.Rounded.Air
    Metric.STRESS -> Icons.Rounded.SelfImprovement
}

val WorkoutIcon: ImageVector get() = Icons.Rounded.FitnessCenter

fun YFormat.formatter(): (Float) -> String = when (this) {
    YFormat.PLAIN -> { v -> org.openband.companion.core.designsystem.axisNumber(v) }
    YFormat.HOURS -> { v -> "${(v / 60f).toInt()}h" }
    YFormat.PERCENT -> { v -> "${v.toInt()}%" }
}
