package org.openband.companion.core.bluetooth

import kotlin.random.Random
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeLink(private val script: Script) : BandLink {
    private val _dropped = CompletableDeferred<Int>()
    override val dropped: Deferred<Int> get() = _dropped
    var closeCount = 0
    var closedWithRefresh = false
    override suspend fun connect() = script.connect(this)
    override suspend fun discoverServices(): DiscoveryResult = script.discover(this)
    override suspend fun requestMtu(mtu: Int): Int = script.mtu(this, mtu)
    override suspend fun readCharacteristic(shortUuid: Int): ByteArray = script.read(this)
    val standardReads = mutableListOf<Pair<Int, Int>>()
    override suspend fun readStandard(service: Int, characteristic: Int): ByteArray {
        standardReads += service to characteristic
        return script.std(service, characteristic)
    }
    override fun close(refresh: Boolean) { closeCount++; closedWithRefresh = closedWithRefresh || refresh }
    fun dropRemotely(status: Int) { _dropped.complete(status) }
}

private class Script(
    val connect: suspend FakeLink.() -> Unit = {},
    val discover: suspend FakeLink.() -> DiscoveryResult = { DiscoveryResult(true, setOf(0x50, 0x5E, 0x5F)) },
    val mtu: suspend FakeLink.(Int) -> Int = { it },
    val read: suspend FakeLink.() -> ByteArray = { byteArrayOf(1, 2, 3, 4) },
    val std: (Int, Int) -> ByteArray = { _, _ -> throw GattException(5) },
)

private class FakeFactory(private val next: () -> Script) : BandLinkFactory {
    val links = mutableListOf<FakeLink>()
    override fun create(address: String): BandLink = FakeLink(next()).also { links += it }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectionManagerTest {
    private val noJitter = BackoffPolicy(baseMs = 2_000, maxMs = 10_000, jitter = 0.0, maxAttempts = 4)

    private class Rig(
        scope: CoroutineScope,
        testScope: TestScope,
        script: () -> Script,
        policy: BackoffPolicy,
        val adapterOn: MutableStateFlow<Boolean> = MutableStateFlow(true),
        val foreground: MutableStateFlow<Boolean> = MutableStateFlow(true),
        val scanResult: () -> Boolean = { true },
        backgroundLimitMs: Long = 600_000,
    ) {
        val factory = FakeFactory(script)
        var scans = 0
        val manager = ConnectionManager(
            scope, factory, { _, _ -> scans++; scanResult() },
            ConnectionEnvironment(adapterOn, foreground, clockMs = { testScope.currentTime }, random = Random(1)),
            timeouts = BleTimeouts(), backoff = policy, backgroundLimitMs = backgroundLimitMs,
        )
        val kinds = mutableListOf<String>()
        init { scope.launch(UnconfinedTestDispatcher(testScope.testScheduler)) { manager.events.collect { kinds += it.kind } } }
        val state get() = manager.state.value
    }

    @Test fun happyPathWalksTheStateMachineAndStaysReadOnly() = runTest {
        val rig = Rig(backgroundScope, this, { Script() }, noJitter)
        rig.manager.connect("AA:BB:CC:DD:EE:FF", autoReconnect = true)
        runCurrent()
        assertEquals(listOf("Connecting", "DiscoveringServices", "Negotiating", "StandardRead", "Authenticating", "Connected"), rig.kinds)
        val s = rig.state as ConnectionState.Connected
        assertEquals(247, s.mtu)
        assertEquals(AuthStatus.NOT_SUPPORTED, s.authStatus)
        assertEquals("1.2.3", s.protocolVersion)
        assertTrue(s.readOnly)
        assertEquals("Authentication not yet supported for this band", AUTH_UNSUPPORTED_MESSAGE)
    }

    @Test fun userDisconnectClosesLinkAndEndsIdle() = runTest {
        val rig = Rig(backgroundScope, this, { Script() }, noJitter)
        rig.manager.connect("AA:BB:CC:DD:EE:FF", true)
        runCurrent()
        rig.manager.disconnect()
        runCurrent()
        assertEquals(ConnectionState.Idle, rig.state)
        assertEquals(1, rig.factory.links.size)
        assertEquals(1, rig.factory.links[0].closeCount)
        assertTrue(rig.kinds.containsAll(listOf("Disconnecting", "Idle")))
    }

    @Test fun connectTimeoutAfter15sWithoutAutoReconnectIsTerminal() = runTest {
        val rig = Rig(backgroundScope, this, { Script(connect = { awaitCancellation() }) }, noJitter)
        rig.manager.connect("AA:BB:CC:DD:EE:FF", autoReconnect = false)
        advanceTimeBy(14_999); runCurrent()
        assertEquals(ConnectionState.Connecting, rig.state)
        advanceTimeBy(2); runCurrent()
        val e = rig.state as ConnectionState.Error
        assertEquals(ErrorKind.CONNECT_TIMEOUT, e.error.kind)
        assertNull(e.retry)
        assertEquals(1, rig.factory.links[0].closeCount)
    }

    @Test fun discoveryTimeoutIs10s() = runTest {
        val rig = Rig(backgroundScope, this, { Script(discover = { awaitCancellation() }) }, noJitter)
        rig.manager.connect("AA:BB:CC:DD:EE:FF", false)
        advanceTimeBy(9_999); runCurrent()
        assertEquals(ConnectionState.DiscoveringServices, rig.state)
        advanceTimeBy(2); runCurrent()
        assertEquals(ErrorKind.DISCOVERY_TIMEOUT, (rig.state as ConnectionState.Error).error.kind)
    }

    @Test fun mtuTimeoutIsNonFatal() = runTest {
        val rig = Rig(backgroundScope, this, { Script(mtu = { awaitCancellation() }) }, noJitter)
        rig.manager.connect("AA:BB:CC:DD:EE:FF", false)
        advanceTimeBy(5_001); runCurrent()
        val s = rig.state as ConnectionState.Connected
        assertNull(s.mtu)
    }

    @Test fun gatt133ClosesWithRefreshAndSchedulesRetry() = runTest {
        val rig = Rig(backgroundScope, this, { Script(connect = { throw GattException(133) }) }, noJitter)
        rig.manager.connect("AA:BB:CC:DD:EE:FF", true)
        runCurrent()
        val e = rig.state as ConnectionState.Error
        assertEquals(ErrorKind.GATT_ERROR_133, e.error.kind)
        assertEquals(133, e.error.gattStatus)
        assertEquals(RetryInfo(atMs = 2_000, attempt = 1), e.retry)
        assertTrue(rig.factory.links[0].closedWithRefresh)
        assertEquals(1, rig.factory.links[0].closeCount)
    }

    @Test fun statuses8_19_22MapToLinkLostAndOnly8And133Refresh() {
        for (s in listOf(8, 19, 22)) assertEquals(ErrorKind.LINK_LOST, GattStatus.toError(s, ErrorKind.GATT_FAILURE).kind)
        assertTrue(GattStatus.needsRefresh(8)); assertTrue(GattStatus.needsRefresh(133))
        assertFalse(GattStatus.needsRefresh(19)); assertFalse(GattStatus.needsRefresh(22))
        assertEquals(ErrorKind.BOND_OR_AUTH, GattStatus.toError(5, ErrorKind.GATT_FAILURE).kind)
    }

    @Test fun backoffScheduleThenGiveUp() = runTest {
        val rig = Rig(backgroundScope, this, { Script(connect = { throw GattException(133) }) }, noJitter)
        rig.manager.connect("AA:BB:CC:DD:EE:FF", true)
        runCurrent()
        val retryTimes = mutableListOf<Long>()
        var guard = 0
        while (guard++ < 10) {
            val s = rig.state
            if (s is ConnectionState.Error && s.retry != null) {
                if (s.retry!!.atMs !in retryTimes) retryTimes += s.retry!!.atMs
                advanceTimeBy(s.retry!!.atMs - currentTime + 1); runCurrent()
            } else break
        }
        // initial attempt fails at t=0 -> retry at 2s; fails -> +4s=6s; -> +8s=14s; -> +10s(cap)=24s; then give up
        assertEquals(listOf(2_000L, 6_000L, 14_000L, 24_000L), retryTimes)
        assertEquals(ErrorKind.GAVE_UP, (rig.state as ConnectionState.Error).error.kind)
        assertNull((rig.state as ConnectionState.Error).retry)
        assertEquals(5, rig.factory.links.size) // initial attempt + maxAttempts(4) retries
        assertTrue(rig.factory.links.all { it.closeCount == 1 })
        assertEquals(4, rig.scans) // every retry scans first; the initial attempt does not
    }

    @Test fun retryScansFirstAndReportsNotFound() = runTest {
        val rig = Rig(backgroundScope, this, { Script(connect = { throw GattException(133) }) }, noJitter, scanResult = { false })
        rig.manager.connect("AA:BB:CC:DD:EE:FF", true)
        runCurrent()
        advanceTimeBy(2_001); runCurrent()
        val e = rig.state as ConnectionState.Error
        assertEquals(ErrorKind.BAND_NOT_FOUND, e.error.kind)
        assertEquals(1, rig.factory.links.size) // no blind connect when the band was not seen
    }

    @Test fun userDisconnectDuringBackoffStopsRetries() = runTest {
        val rig = Rig(backgroundScope, this, { Script(connect = { throw GattException(133) }) }, noJitter)
        rig.manager.connect("AA:BB:CC:DD:EE:FF", true)
        runCurrent()
        rig.manager.disconnect()
        advanceTimeBy(60_000); runCurrent()
        assertEquals(ConnectionState.Idle, rig.state)
        assertEquals(1, rig.factory.links.size)
    }

    @Test fun unexpectedDropReconnectsAndResetsAttempts() = runTest {
        var n = 0
        val rig = Rig(backgroundScope, this, { Script().also { n++ } }, noJitter)
        rig.manager.connect("AA:BB:CC:DD:EE:FF", true)
        runCurrent()
        rig.factory.links[0].dropRemotely(19)
        runCurrent()
        val e = rig.state as ConnectionState.Error
        assertEquals(ErrorKind.LINK_LOST, e.error.kind)
        assertEquals(1, e.retry!!.attempt)
        advanceTimeBy(2_001); runCurrent()
        assertTrue(rig.state is ConnectionState.Connected)
        assertEquals(2, rig.factory.links.size)
        assertEquals(1, rig.factory.links[0].closeCount)
    }

    @Test fun bluetoothOffAbortsAndResumesWhenBackOn() = runTest {
        val rig = Rig(backgroundScope, this, { Script() }, noJitter)
        rig.manager.connect("AA:BB:CC:DD:EE:FF", true)
        runCurrent()
        rig.adapterOn.value = false
        runCurrent()
        assertEquals(ErrorKind.BLUETOOTH_OFF, (rig.state as ConnectionState.Error).error.kind)
        assertEquals(1, rig.factory.links[0].closeCount)
        advanceTimeBy(120_000); runCurrent()
        assertEquals(1, rig.factory.links.size) // paused: no attempts while off
        rig.adapterOn.value = true
        runCurrent()
        assertTrue(rig.state is ConnectionState.Connected)
        assertEquals(2, rig.factory.links.size)
    }

    @Test fun connectWhileBluetoothOffWithoutAutoReconnectStops() = runTest {
        val rig = Rig(backgroundScope, this, { Script() }, noJitter, adapterOn = MutableStateFlow(false))
        rig.manager.connect("AA:BB:CC:DD:EE:FF", false)
        runCurrent()
        assertEquals(ErrorKind.BLUETOOTH_OFF, (rig.state as ConnectionState.Error).error.kind)
        assertEquals(0, rig.factory.links.size)
    }

    @Test fun missingServiceIsTerminal() = runTest {
        val rig = Rig(backgroundScope, this, { Script(discover = { DiscoveryResult(false, emptySet()) }) }, noJitter)
        rig.manager.connect("AA:BB:CC:DD:EE:FF", true)
        runCurrent()
        val e = rig.state as ConnectionState.Error
        assertEquals(ErrorKind.SERVICE_MISSING, e.error.kind)
        assertNull(e.retry)
        assertEquals(1, rig.factory.links[0].closeCount)
    }

    @Test fun retriesPauseWhenAppStaysInBackgroundTooLong() = runTest {
        val rig = Rig(
            backgroundScope, this, { Script(connect = { throw GattException(133) }) },
            BackoffPolicy(baseMs = 2_000, maxMs = 10_000, jitter = 0.0, maxAttempts = 50), backgroundLimitMs = 30_000,
        )
        rig.manager.connect("AA:BB:CC:DD:EE:FF", true)
        runCurrent()
        rig.foreground.value = false
        runCurrent()
        advanceTimeBy(120_000); runCurrent()
        val created = rig.factory.links.size
        advanceTimeBy(300_000); runCurrent()
        assertEquals(created, rig.factory.links.size) // paused
        rig.foreground.value = true
        runCurrent()
        assertTrue(rig.factory.links.size > created)
    }

    @Test fun missingPermissionStopsBeforeAnyLinkIsCreated() = runTest {
        val factory = FakeFactory { Script() }
        val m = ConnectionManager(
            backgroundScope, factory, { _, _ -> true },
            ConnectionEnvironment(MutableStateFlow(true), MutableStateFlow(true), permissionsGranted = { false }),
        )
        m.connect("AA:BB:CC:DD:EE:FF", true)
        runCurrent()
        assertEquals(ErrorKind.PERMISSION_MISSING, (m.state.value as ConnectionState.Error).error.kind)
        assertEquals(0, factory.links.size)
    }

    @Test fun readsStandardBatteryAndDeviceInfoWhenOffered() = runTest {
        val rig = Rig(backgroundScope, this, {
            Script(
                discover = { DiscoveryResult(true, setOf(0x50), setOf(0x1800, 0xFE95, 0x180F, 0x180A)) },
                std = { _, c -> when (c) { 0x2A19 -> byteArrayOf(87); 0x2A24 -> "M2459B1".toByteArray(); 0x2A26 -> "3.2.7".toByteArray(); else -> throw GattException(1) } },
            )
        }, noJitter)
        rig.manager.connect("AA:BB:CC:DD:EE:FF", autoReconnect = false)
        runCurrent()
        val s = rig.state as ConnectionState.Connected
        assertEquals(StandardInfo(87, "M2459B1", "3.2.7"), s.standard)
        assertTrue(s.readOnly)
        assertFalse(rig.factory.links.single().standardReads.any { it.second == 0x2A25 }) // serial number never read
    }

    @Test fun standardReadFailuresAreNonFatalAndSkippedWhenServiceAbsent() = runTest {
        val rig = Rig(backgroundScope, this, { Script(discover = { DiscoveryResult(true, setOf(0x50), setOf(0xFE95, 0x180F)) }) }, noJitter)
        rig.manager.connect("AA:BB:CC:DD:EE:FF", autoReconnect = false)
        runCurrent()
        val s = rig.state as ConnectionState.Connected
        assertTrue(s.standard.isEmpty)
        assertEquals(listOf(0x180F to 0x2A19), rig.factory.links.single().standardReads)
        assertTrue("StandardRead" in rig.kinds)
    }
}
