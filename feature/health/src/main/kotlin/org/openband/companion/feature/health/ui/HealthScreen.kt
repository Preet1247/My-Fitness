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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.openband.companion.core.designsystem.InfoBanner
import org.openband.companion.core.designsystem.OBCard
import org.openband.companion.core.designsystem.ScreenPadding
import org.openband.companion.core.designsystem.StatusChip
import org.openband.companion.feature.health.Metric
import org.openband.companion.feature.health.R
import org.openband.companion.feature.health.dashboard.DashboardBlock
import org.openband.companion.feature.health.dashboard.DashboardCard
import org.openband.companion.feature.health.dashboard.DashboardLayout
import org.openband.companion.feature.health.dashboard.DashboardUi
import org.openband.companion.feature.health.dashboard.DayPart
import org.openband.companion.feature.health.dashboard.DeviceOverviewUi
import org.openband.companion.feature.health.dashboard.blocks

/** Outcome of a pull-to-refresh / "Sync now" request, decided by the app. */
enum class RefreshResult { SYNC_REQUESTED, NO_BAND }

/** Everything the Health tab can do besides showing data. All no-ops by default (tests and screenshots). */
class DashboardActions(
    val onOpenMetric: (Metric) -> Unit = {},
    val onOpenWorkouts: () -> Unit = {},
    val onOpenDevice: () -> Unit = {},
    val onRefresh: () -> RefreshResult = { RefreshResult.NO_BAND },
    val onMoveCard: (DashboardCard, Int) -> Unit = { _, _ -> },
    val onToggleCard: (DashboardCard) -> Unit = {},
    val onResetLayout: () -> Unit = {},
)

/**
 * Health tab: the dashboard (control centre).
 * @param offlineText text of the privacy pill, e.g. "Offline" (from the privacy state)
 * @param columns number of tile columns (2 on phones, 3-4 on tablets)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HealthScreen(
    ui: DashboardUi?,
    layout: DashboardLayout,
    device: DeviceOverviewUi,
    offlineText: String,
    modifier: Modifier = Modifier,
    actions: DashboardActions = DashboardActions(),
    columns: Int = 2,
    zone: ZoneId = ZoneId.systemDefault(),
    initialEditing: Boolean = false,
) {
    var editing by rememberSaveable { mutableStateOf(initialEditing) }
    var refreshing by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val refreshNoBand = stringResource(R.string.dash_refresh_no_band)
    val refreshRequested = stringResource(R.string.dash_refresh_requested)

    fun refresh() {
        when (actions.onRefresh()) {
            RefreshResult.NO_BAND -> scope.launch { snackbar.showSnackbar(refreshNoBand) }
            RefreshResult.SYNC_REQUESTED -> scope.launch {
                refreshing = true
                delay(900)
                refreshing = false
                snackbar.showSnackbar(refreshRequested)
            }
        }
    }

    Surface(modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
        Box(Modifier.fillMaxSize()) {
            PullToRefreshBox(isRefreshing = refreshing, onRefresh = ::refresh, modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = ScreenPadding).padding(top = 12.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (editing) {
                        EditHeader(onDone = { editing = false })
                        EditList(layout, actions)
                    } else {
                        Header(ui, offlineText, onEdit = { editing = true })
                        Body(ui, layout, device, actions, columns, zone, onSync = ::refresh)
                    }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(16.dp))
        }
    }
}

@Composable
private fun Header(ui: DashboardUi?, offlineText: String, onEdit: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(ui?.let { greeting(it) } ?: stringResource(R.string.dash_card_activity), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                Text(
                    ui?.date?.let { java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMMM", java.util.Locale.getDefault()).format(it) }.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onEdit) { Icon(Icons.Rounded.Tune, stringResource(R.string.dash_edit)) }
        }
        StatusChip(offlineText, Icons.Rounded.CloudOff, MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun greeting(ui: DashboardUi): String {
    val base = stringResource(
        when (ui.dayPart) {
            DayPart.NIGHT -> R.string.dash_greeting_night
            DayPart.MORNING -> R.string.dash_greeting_morning
            DayPart.AFTERNOON -> R.string.dash_greeting_afternoon
            DayPart.EVENING -> R.string.dash_greeting_evening
        },
    )
    return if (ui.nickname.isNotBlank()) stringResource(R.string.dash_greeting_named, base, ui.nickname) else base
}

@Composable
private fun Body(
    ui: DashboardUi?,
    layout: DashboardLayout,
    device: DeviceOverviewUi,
    actions: DashboardActions,
    columns: Int,
    zone: ZoneId,
    onSync: () -> Unit,
) {
    if (ui == null) return
    if (ui.demo) InfoBanner(stringResource(R.string.dash_demo_banner), Icons.Rounded.Science, MaterialTheme.colorScheme.tertiary)
    val blocks = layout.blocks()
    if (blocks.isEmpty()) {
        OBCard(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.dash_all_hidden_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.dash_all_hidden_body), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    blocks.forEach { block ->
        when (block) {
            is DashboardBlock.Wide -> when (block.card) {
                DashboardCard.DEVICE -> DeviceCard(device, zone, onOpen = actions.onOpenDevice, onSync = onSync)
                else -> ActivityCard(ui.activity)
            }
            is DashboardBlock.Tiles -> block.cards.chunked(columns.coerceAtLeast(1)).forEach { rowCards ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    rowCards.forEach { c -> Box(Modifier.weight(1f).fillMaxHeight()) { Tile(c, ui, zone, actions) } }
                    repeat(columns - rowCards.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
    if (!ui.hasAnyData) EmptyCard()
}

@Composable
private fun EmptyCard() {
    OBCard(Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.dash_empty_title), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.dash_empty_body),
            Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
