package org.openband.companion.feature.devices

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import java.util.Locale
import java.util.TimeZone
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.openband.companion.core.bluetooth.AuthStatus
import org.openband.companion.core.bluetooth.ConnectionError
import org.openband.companion.core.bluetooth.ConnectionState
import org.openband.companion.core.bluetooth.ErrorKind
import org.openband.companion.core.bluetooth.discovery.Advertisement
import org.openband.companion.core.bluetooth.discovery.BandIdentifier
import org.openband.companion.core.bluetooth.discovery.DiscoveryAggregator
import org.openband.companion.core.bluetooth.discovery.Transport
import org.openband.companion.core.bluetooth.sync.SyncProgress
import org.openband.companion.core.database.Device
import org.openband.companion.core.designsystem.OpenBandTheme
import org.openband.companion.core.privacy.BluetoothStatus
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the device screens with synthetic data (addresses and names are made up) in light and dark.
 * `./gradlew :feature:devices:recordRoborazziDebug` writes PNGs to docs/screenshots/devices; a normal test run only smoke-composes.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-420dpi")
class DevicesScreenshotTest(private val dark: Boolean) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "dark={0}")
        fun params(): List<Boolean> = listOf(false, true)

        private const val NOW = 1_796_000_000_000L // fixed clock
    }

    @get:Rule val rule = createComposeRule()

    @Before fun fixLocale() { Locale.setDefault(Locale.US); TimeZone.setDefault(TimeZone.getTimeZone("UTC")) }

    private fun shoot(name: String, content: @Composable () -> Unit) {
        rule.mainClock.autoAdvance = false
        rule.setContent { OpenBandTheme(darkTheme = dark) { Box(Modifier.fillMaxSize()) { content() } } }
        rule.mainClock.advanceTimeBy(900) // freeze the radar mid-pulse
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("../../docs/screenshots/devices/${name}_${if (dark) "dark" else "light"}.png")
    }

    private val device = Device(
        id = "d1", name = "Smart Band", address = "AA:BB:CC:DD:4F:2A", model = "Smart Band (model not verified)", addedAtMs = NOW - 3 * 86_400_000L,
        lastConnectedMs = NOW - 4 * 60_000L, nickname = "My band", protocolVersion = "1.2.3", autoReconnect = true,
    )

    private val log = listOf(
        LogRow(NOW - 4 * 60_000L, "Connected, read-only"),
        LogRow(NOW - 4 * 60_000L - 1_500, "Authentication step (not supported yet)"),
        LogRow(NOW - 4 * 60_000L - 2_000, "Negotiating MTU"),
        LogRow(NOW - 4 * 60_000L - 3_100, "Discovering services"),
        LogRow(NOW - 4 * 60_000L - 6_000, "Connecting"),
        LogRow(NOW - 9 * 60_000L, "Error (LINK_LOST status=19 retry#1)"),
    )

    private fun diagnostics(state: ConnectionState, error: ConnectionError? = ConnectionError(ErrorKind.LINK_LOST, 19)) = buildDiagnostics(
        DiagnosticsInput(
            BluetoothStatus.READY, emptyList(), null, state, lastDiscoveredMs = NOW - 4 * 60_000L, lastConnectedMs = device.lastConnectedMs,
            sync = SyncProgress.Idle, lastSyncMs = null, lastError = error, nowMs = NOW,
        ),
    )

    private val connected = ConnectionState.Connected(247, AuthStatus.NOT_SUPPORTED, "1.2.3")

    @Test @Config(qualifiers = "w411dp-h2700dp-420dpi")
    fun deviceDetail() = shoot("device_detail") {
        DeviceDetailScreen(buildDetailUi(device, connected, true, diagnostics(connected), null, log, NOW), DeviceDetailActions(), onBack = {})
    }

    @Test @Config(qualifiers = "w411dp-h2900dp-420dpi")
    fun deviceDetailWithKey() = shoot("device_detail_key_stored") {
        DeviceDetailScreen(
            buildDetailUi(device.copy(model = "xiaomi-smart-band-10"), connected, true, diagnostics(connected), 77, log, NOW, KeyStatus.STORED, "3F9A0C"),
            DeviceDetailActions(), onBack = {},
        )
    }

    @Test fun diagnostics() = shoot("diagnostics") { DiagnosticsScreen(diagnostics(connected), onBack = {}) }

    @Test fun diagnosticsProblem() = shoot("diagnostics_problem") {
        val bad = DiagnosticsInput(
            BluetoothStatus.DISABLED, listOf("Nearby devices"), null, ConnectionState.Error(ConnectionError(ErrorKind.BLUETOOTH_OFF)), null, null,
            SyncProgress.Idle, null, ConnectionError(ErrorKind.BLUETOOTH_OFF), NOW,
        )
        DiagnosticsScreen(buildDiagnostics(bad), onBack = {})
    }

    /** Screenshot fixtures only (fake addresses): they show the UI, they are not evidence of hardware compatibility. */
    private fun fixtureDevices(): List<org.openband.companion.core.bluetooth.discovery.DiscoveredDevice> {
        val agg = DiscoveryAggregator()
        val fe95 = BandIdentifier.XIAOMI_SERVICE
        agg.update(Advertisement("AA:BB:CC:DD:4F:2A", "Xiaomi Smart Band 10 4F2A", -48, seenAtMs = NOW, transport = Transport.CLASSIC))
        agg.update(Advertisement("AA:BB:CC:DD:91:0C", "Xiaomi Smart Band 11 910C", -63, serviceData = mapOf(fe95 to byteArrayOf(0x30, 0x58)), seenAtMs = NOW))
        agg.update(Advertisement("AA:BB:CC:DD:07:E5", null, -88, serviceData = mapOf(fe95 to byteArrayOf(0x50, 0x20)), seenAtMs = NOW))
        agg.update(Advertisement("AA:BB:CC:DD:33:10", "Living room TV", -70, seenAtMs = NOW))
        agg.update(Advertisement("AA:BB:CC:DD:12:9B", "Earbuds", -80, seenAtMs = NOW - 20_000))
        return agg.snapshot(NOW)
    }

    @Test fun addDeviceScanning() = shoot("add_device_scanning") {
        val state = DevicesUiState(
            phase = ScanPhase.SCANNING, secondsLeft = 14, devices = fixtureDevices(),
            savedAddresses = setOf("AA:BB:CC:DD:4F:2A"), companionSupported = true,
        )
        AddDeviceScreen(state, {}, {}, {}, {}, {}, onHelp = {}, onBack = {}, animate = true)
    }

    @Test fun addDeviceFinishedWithOthers() = shoot("add_device_others") {
        val state = DevicesUiState(phase = ScanPhase.FINISHED, devices = fixtureDevices(), showOtherDevices = true)
        AddDeviceScreen(state, {}, {}, {}, {}, {}, onHelp = {}, onBack = {}, animate = false)
    }

    @Test fun addDeviceNothingFound() = shoot("add_device_none") {
        val state = DevicesUiState(
            phase = ScanPhase.FINISHED,
            message = "No band found. Wake the band, keep it close, close Mi Fitness, and check the troubleshooting steps.",
        )
        AddDeviceScreen(state, {}, {}, {}, {}, {}, onHelp = {}, onBack = {}, animate = false)
    }

    @Test fun supportedModels() = shoot("supported_models") {
        androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            androidx.compose.foundation.layout.Column(
                Modifier.padding(16.dp).verticalScroll(androidx.compose.foundation.rememberScrollState()),
            ) { SupportedModelsCard(initiallyExpanded = true) }
        }
    }

    @Test fun savedDevices() = shoot("saved_devices") {
        SavedDevicesScreen(listOf(device), connectedId = "d1", onOpen = {}, onAdd = {}, onHelp = {}, onBack = {})
    }

    @Test fun troubleshooting() = shoot("troubleshooting") { TroubleshootingScreen(onBack = {}) }

    @Test fun pairing() = shoot("pairing") { PairingInstructionsScreen(onBack = {}) }

    @Suppress("unused") private val keep = MaterialTheme
}
