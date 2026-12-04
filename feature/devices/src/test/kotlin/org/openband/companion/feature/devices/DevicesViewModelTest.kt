package org.openband.companion.feature.devices

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.openband.companion.core.bluetooth.AdvertisementSource
import org.openband.companion.core.bluetooth.discovery.Advertisement
import org.openband.companion.core.bluetooth.discovery.BandCatalog
import org.openband.companion.core.bluetooth.discovery.Transport

/**
 * Add-device logic with a fake advertisement source. This verifies OpenBand's state handling only; it does not
 * simulate or claim compatibility with real hardware.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DevicesViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private var now = 1_000L

    @Before fun setUp() { Dispatchers.setMain(dispatcher) }
    @After fun tearDown() { Dispatchers.resetMain() }

    private fun vm(source: AdvertisementSource) =
        DevicesViewModel(source, gatt = null, connectedDevice = MutableStateFlow(null), scanTimeoutSeconds = 20, clockMs = { now })

    private fun ad(name: String?, address: String, transport: Transport = Transport.BLE) =
        Advertisement(address, name, -60, seenAtMs = now, transport = transport)

    @Test fun band10And11AreListedOnceEachAndOthersAreHidden() = runTest(dispatcher) {
        val ch = Channel<Advertisement>(Channel.UNLIMITED)
        val v = vm { ch.consumeAsFlow() }
        v.startScan()
        repeat(3) { ch.send(ad("Xiaomi Smart Band 10 4F2A", "AA:00:00:00:00:01", Transport.CLASSIC)) }
        ch.send(ad("Xiaomi Smart Band 11 910C", "AA:00:00:00:00:02"))
        ch.send(ad("Headphones", "AA:00:00:00:00:03"))
        runCurrent()
        val s = v.state.value
        assertEquals(ScanPhase.SCANNING, s.phase)
        assertEquals(setOf(BandCatalog.BAND_10, BandCatalog.BAND_11), s.candidates.map { it.identification.model }.toSet())
        assertEquals(2, s.candidates.size)
        assertEquals(1, s.others.size)
        assertEquals(false, s.showOtherDevices)
        v.stopScan()
    }

    @Test fun scanStopsByItselfAndExplainsWhenNothingIsFound() = runTest(dispatcher) {
        val v = vm { flow { kotlinx.coroutines.awaitCancellation() } }
        v.startScan()
        advanceTimeBy(21_000); runCurrent()
        val s = v.state.value
        assertEquals(ScanPhase.FINISHED, s.phase)
        assertTrue(s.message!!.startsWith("No band found"))
    }

    @Test fun missingPermissionIsReportedNotSwallowed() = runTest(dispatcher) {
        val v = vm { flow { throw SecurityException("Bluetooth permissions missing") } }
        v.startScan(); runCurrent()
        assertEquals(ScanPhase.FAILED, v.state.value.phase)
        assertTrue(v.state.value.message!!.contains("Nearby devices"))
        v.stopScan()
    }

    @Test fun sixthScanWithin30SecondsIsThrottledWithAReason() = runTest(dispatcher) {
        val v = vm { flow { kotlinx.coroutines.awaitCancellation() } }
        repeat(5) { v.startScan(); runCurrent(); v.stopScan(); now += 1_000 }
        v.startScan()
        assertEquals(ScanPhase.THROTTLED, v.state.value.phase)
        assertTrue(v.state.value.message!!.contains("5 scans per 30 seconds"))
        now += 30_000
        v.startScan()
        assertEquals(ScanPhase.SCANNING, v.state.value.phase)
        v.stopScan()
    }

    @Test fun rescanStartsWithAnEmptyListButStopKeepsResults() = runTest(dispatcher) {
        var scans = 0
        val v = vm {
            flow {
                scans++
                if (scans == 1) emit(ad("Xiaomi Smart Band 10 4F2A", "AA:00:00:00:00:01"))
                kotlinx.coroutines.awaitCancellation()
            }
        }
        v.startScan(); runCurrent()
        v.stopScan()
        assertEquals(1, v.state.value.candidates.size) // results stay visible after Stop
        now += 1_000
        v.startScan(); runCurrent()
        assertEquals(2, scans)
        assertEquals(0, v.state.value.devices.size)   // "Scan again" starts fresh
        v.stopScan()
    }
}
