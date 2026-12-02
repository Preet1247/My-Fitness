package org.openband.companion.feature.health.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.openband.companion.core.designsystem.InfoBanner
import org.openband.companion.core.designsystem.MetricCard
import org.openband.companion.core.designsystem.OBCard
import org.openband.companion.core.designsystem.RingProgress
import org.openband.companion.core.designsystem.RingSpec
import org.openband.companion.core.designsystem.ScreenPadding
import org.openband.companion.core.designsystem.SectionHeader
import org.openband.companion.core.designsystem.SparkStyle
import org.openband.companion.core.designsystem.Sparkline
import org.openband.companion.core.designsystem.StatusChip
import org.openband.companion.feature.health.CardUi
import org.openband.companion.feature.health.HealthUi
import org.openband.companion.feature.health.Metric

/**
 * Health (Today) tab.
 * @param offlineText text of the privacy pill, e.g. "Offline" (from the privacy state)
 * @param syncText e.g. "No band synced yet"
 */
@Composable
fun HealthScreen(
    ui: HealthUi?,
    offlineText: String,
    syncText: String,
    onOpenMetric: (Metric) -> Unit,
    onOpenWorkouts: () -> Unit,
    modifier: Modifier = Modifier,
) {
    androidx.compose.material3.Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
    Column(
        modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = ScreenPadding).padding(top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(ui?.greeting ?: "Today", style = MaterialTheme.typography.headlineSmall)
                Text(ui?.dateLabel ?: "", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            StatusChip(offlineText, Icons.Rounded.CloudOff, MaterialTheme.colorScheme.primary)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Icon(Icons.Rounded.Sync, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(syncText, Modifier.padding(start = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (ui == null) return@Column
        if (ui.demo) {
            InfoBanner("Demo data is shown. It is synthetic and flagged in the database.", Icons.Rounded.Science, MaterialTheme.colorScheme.tertiary)
        }
        ActivityRingsCard(ui)
        if (!ui.hasAnyData) {
            OBCard(Modifier.fillMaxWidth()) {
                Text("No health data yet", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Connect and sync a band to see your day here. To explore the app first, open Me → Developer → Load demo data.",
                    Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        SectionHeader("Your metrics")
        val cards = ui.cards
        cards.filter { it.metric != null }.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { c -> Box(Modifier.weight(1f).fillMaxHeight()) { MetricTile(c) { onOpenMetric(c.metric!!) } } }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        cards.firstOrNull { it.metric == null }?.let { c ->
            MetricTile(c, Modifier.fillMaxWidth(), onOpenWorkouts)
        }
    }
    }
}

@Composable
private fun MetricTile(c: CardUi, modifier: Modifier = Modifier.fillMaxSize(), onClick: () -> Unit) {
    val role = c.role
    MetricCard(
        title = c.title,
        icon = c.metric?.icon() ?: WorkoutIcon,
        accent = role.color(),
        value = c.value, unit = c.unit, caption = c.caption,
        modifier = modifier, onClick = onClick,
        spark = { Sparkline(c.spark, role.color(), style = if (c.barSpark) SparkStyle.BARS else SparkStyle.LINE) },
    )
}

@Composable
private fun ActivityRingsCard(ui: HealthUi) {
    OBCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val rings = ui.rings.map { RingSpec(it.progress, it.role.color()) }
            RingProgress(rings, size = 168.dp, stroke = 13.dp, gap = 4.dp) {
                val steps = ui.rings.first()
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(steps.value, style = MaterialTheme.typography.titleMedium)
                    Text("steps", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Column(Modifier.padding(start = 20.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                ui.rings.forEach { r ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(4.dp).height(34.dp).background(r.role.color(), CircleShape))
                        Column(Modifier.padding(start = 10.dp)) {
                            Text(r.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(verticalAlignment = Alignment.Bottom) {
                                Text(r.value, style = MaterialTheme.typography.titleMedium)
                                Text(" " + r.goal, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 2.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
