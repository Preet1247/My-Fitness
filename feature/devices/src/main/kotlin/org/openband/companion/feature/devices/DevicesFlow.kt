package org.openband.companion.feature.devices

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.openband.companion.core.bluetooth.BandScanner
import org.openband.companion.core.bluetooth.ClassicDiscovery
import org.openband.companion.core.bluetooth.CombinedDiscovery
import org.openband.companion.core.bluetooth.BlePermissions
import org.openband.companion.core.bluetooth.BluetoothAvailability
import org.openband.companion.core.bluetooth.CompanionAssociation
import org.openband.companion.core.bluetooth.ConnectionState
import org.openband.companion.core.bluetooth.GattConnection
import org.openband.companion.core.bluetooth.sync.SyncProgress
import org.openband.companion.core.database.Device
import org.openband.companion.core.designsystem.OBCard
import org.openband.companion.core.designsystem.OBScaffold
import org.openband.companion.core.privacy.BluetoothStatus

/** Route string the host app may use for this flow; the flow manages its own inner back stack. */
object DevicesRoutes { const val DEVICES = "devices" }

/** Live detail model for one saved device. */
@OptIn(ExperimentalCoroutinesApi::class)
class DeviceDetailViewModel(private val module: DevicesModule, private val appContext: Context, private val deviceId: String) : ViewModel() {
    private val refresh = MutableStateFlow(0)
    fun refresh() { refresh.value++ }

    private val repo get() = module.repository

    private data class A(val device: Device?, val state: ConnectionState, val target: Device?, val lastError: org.openband.companion.core.bluetooth.ConnectionError?)
    private data class B(val bt: BluetoothStatus, val log: List<LogRow>, val battery: Int?, val sync: SyncProgress, val discovered: Long?, val tick: Int)

    val ui: StateFlow<DeviceDetailUi?> = run {
        val a = combine(repo.observe(deviceId), module.manager.state, module.target, module.lastError) { d, s, t, e -> A(d, s, t, e) }
        val b = combine(
            BluetoothAvailability(appContext).observe(), repo.recentLog(deviceId), repo.latestBattery(deviceId), module.sync.progress, refresh,
        ) { bt, log, bat, sync, tick -> B(bt, log, bat, sync, null, tick) }
        combine(a, b, module.discovered, module.keyInfo(deviceId)) { x, y, disc, key ->
            val d = x.device ?: return@combine null
            val now = System.currentTimeMillis()
            val isTarget = x.target?.id == d.id
            val missing = BlePermissions.missing(appContext).map { permissionName(it) }
            val diag = buildDiagnostics(
                DiagnosticsInput(
                    bluetooth = y.bt, missingPermissions = missing,
                    locationServicesOn = if (BlePermissions.locationServicesNeeded()) BlePermissions.locationServicesEnabled(appContext) else null,
                    state = if (isTarget) x.state else ConnectionState.Idle,
                    lastDiscoveredMs = disc[d.address] ?: d.lastConnectedMs, lastConnectedMs = d.lastConnectedMs,
                    sync = y.sync, lastSyncMs = d.lastSyncMs, lastError = if (isTarget) x.lastError else null, nowMs = now,
                ),
            )
            buildDetailUi(d, x.state, isTarget, diag, y.battery, y.log, now, key.first, key.second)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    }

    fun connect() = viewModelScope.launch { repo.get(deviceId)?.let(module::connect) }
    fun disconnect() = module.disconnect()
    fun setAutoReconnect(on: Boolean) = viewModelScope.launch { repo.get(deviceId)?.let { module.setAutoReconnect(it, on) } }
    fun rename(name: String?) = viewModelScope.launch { repo.setNickname(deviceId, name) }
    fun forget() = viewModelScope.launch { repo.get(deviceId)?.let(module::forget) }

    /** Message from the last key save (null = none / success). */
    val keyError = MutableStateFlow<String?>(null)
    fun saveKey(text: String, onSaved: () -> Unit) = viewModelScope.launch {
        val err = module.saveKey(deviceId, text)
        keyError.value = err
        if (err == null) onSaved()
    }
    fun removeKey() = viewModelScope.launch { module.removeKey(deviceId) }

    companion object {
        fun factory(module: DevicesModule, context: Context, id: String) =
            viewModelFactory { initializer { DeviceDetailViewModel(module, context.applicationContext, id) } }
    }
}

internal fun permissionName(permission: String): String = when (permission.substringAfterLast('.')) {
    "BLUETOOTH_SCAN", "BLUETOOTH_CONNECT" -> "Nearby devices"
    "ACCESS_FINE_LOCATION" -> "Location"
    else -> permission.substringAfterLast('.')
}

private enum class Page { LIST, ADD, DETAIL, TROUBLE, PAIRING }

/**
 * The whole device-management UI behind one composable: saved devices, Add device (scan), device detail with
 * diagnostics, troubleshooting and pairing instructions. Self-contained: only needs a Context (via LocalContext).
 * [onExit] is called when the user backs out of the first page.
 */
@Composable
fun DevicesFlow(
    onPermissionResult: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    startAtAdd: Boolean = false,
    connectedDevice: MutableStateFlow<String?> = remember { MutableStateFlow(null) },
) {
    val context = LocalContext.current
    val module = remember { DevicesModule.get(context) }
    var page by rememberSaveable { mutableStateOf(if (startAtAdd) Page.ADD.name else Page.LIST.name) }
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    var helpFrom by rememberSaveable { mutableStateOf(Page.LIST.name) }
    val current = Page.valueOf(page)

    LaunchedEffect(Unit) { module.resumeAutoReconnect() }

    fun go(p: Page) { page = p.name }
    val back: () -> Unit = {
        when (current) {
            Page.LIST -> onExit()
            Page.ADD -> if (startAtAdd) onExit() else go(Page.LIST)
            Page.DETAIL -> go(Page.LIST)
            Page.TROUBLE, Page.PAIRING -> go(Page.valueOf(helpFrom))
        }
    }
    BackHandler(onBack = back)

    when (current) {
        Page.LIST -> {
            val devices by module.repository.allDevices.collectAsStateWithLifecycle(emptyList())
            val target by module.target.collectAsStateWithLifecycle()
            val state by module.manager.state.collectAsStateWithLifecycle()
            SavedDevicesScreen(
                devices = devices, connectedId = target?.id.takeIf { state is ConnectionState.Connected },
                onOpen = { detailId = it.id; go(Page.DETAIL) }, onAdd = { go(Page.ADD) },
                onHelp = { helpFrom = Page.LIST.name; go(Page.PAIRING) }, onBack = back, modifier = modifier,
            )
        }
        Page.ADD -> {
            val vm: DevicesViewModel = viewModel(
                factory = DevicesViewModel.factory(
                    CombinedDiscovery(BandScanner(context), ClassicDiscovery(context)), GattConnection(context), connectedDevice, module.repository, module::noteSeen, CompanionAssociation.isSupported(context),
                ),
            )
            DevicesScreen(
                vm, onPermissionResult, modifier, onBack = back,
                onOpenDevice = { detailId = it; go(Page.DETAIL) },
                onHelp = { helpFrom = Page.ADD.name; go(Page.PAIRING) },
            )
        }
        Page.DETAIL -> {
            val id = detailId
            if (id == null) { go(Page.LIST); return }
            val vm: DeviceDetailViewModel = viewModel(key = "device:$id", factory = DeviceDetailViewModel.factory(module, context, id))
            val ui by vm.ui.collectAsStateWithLifecycle()
            val keyError by vm.keyError.collectAsStateWithLifecycle()
            LaunchedEffect(id) { vm.refresh() }
            val u = ui
            if (u == null) OBScaffold("Device", back, modifier) { Text("Loading…") }
            else DeviceDetailScreen(
                u,
                DeviceDetailActions(
                    onConnect = vm::connect, onDisconnect = vm::disconnect, onAutoReconnect = { vm.setAutoReconnect(it) },
                    onRename = { vm.rename(it) }, onForget = { vm.forget(); go(Page.LIST) },
                    onTroubleshooting = { helpFrom = Page.DETAIL.name; go(Page.TROUBLE) },
                    onPairingHelp = { helpFrom = Page.DETAIL.name; go(Page.PAIRING) },
                    onSaveKey = { text, done -> vm.saveKey(text, done) },
                    onRemoveKey = vm::removeKey,
                    keyError = keyError,
                    onKeyDialogClosed = { vm.keyError.value = null },
                ),
                onBack = back, modifier = modifier,
            )
        }
        Page.TROUBLE -> TroubleshootingScreen(back, modifier)
        Page.PAIRING -> PairingInstructionsScreen(back, modifier)
    }
}

/** List of saved device profiles with an Add button; shows pairing guidance when empty. */
@Composable
fun SavedDevicesScreen(
    devices: List<Device>, connectedId: String?, onOpen: (Device) -> Unit, onAdd: () -> Unit, onHelp: () -> Unit, onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    OBScaffold("My devices", onBack, modifier) {
        if (devices.isEmpty()) {
            OBCard(Modifier.fillMaxWidth()) {
                Text("No band saved yet", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Add your band to see its connection status and diagnostics. OpenBand can only connect read-only for now.",
                    Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        devices.forEach { d ->
            OBCard(Modifier.fillMaxWidth(), onClick = { onOpen(d) }) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    androidx.compose.material3.Icon(Icons.Rounded.Watch, null, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.padding(start = 14.dp).weight(1f)) {
                        Text(d.nickname?.takeIf { it.isNotBlank() } ?: d.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${maskAddressLast4(d.address)}  ·  " + if (d.id == connectedId) "Connected (read-only)" else "Not connected",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        Button(onClick = onAdd, modifier = Modifier.fillMaxWidth()) {
            androidx.compose.material3.Icon(Icons.Rounded.Add, null); Text("Add device", Modifier.padding(start = 8.dp))
        }
        androidx.compose.material3.TextButton(onClick = onHelp) {
            androidx.compose.material3.Icon(Icons.Rounded.HelpOutline, null); Text("Pairing instructions", Modifier.padding(start = 8.dp))
        }
    }
}

