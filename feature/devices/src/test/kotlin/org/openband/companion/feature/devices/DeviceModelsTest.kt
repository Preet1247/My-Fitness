package org.openband.companion.feature.devices

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.openband.companion.core.bluetooth.AuthStatus
import org.openband.companion.core.bluetooth.ConnectionError
import org.openband.companion.core.bluetooth.ConnectionState
import org.openband.companion.core.bluetooth.ErrorKind
import org.openband.companion.core.bluetooth.RetryInfo
import org.openband.companion.core.bluetooth.sync.SyncProgress
import org.openband.companion.core.database.Device
import org.openband.companion.core.privacy.BluetoothStatus

class DeviceModelsTest {
    private val now = 1_000_000_000L
    private fun input(
        bt: BluetoothStatus = BluetoothStatus.READY, missing: List<String> = emptyList(), state: ConnectionState = ConnectionState.Idle,
        err: ConnectionError? = null, discovered: Long? = null, location: Boolean? = null,
    ) = DiagnosticsInput(bt, missing, location, state, discovered, null, SyncProgress.Idle, null, err, now)

    @Test fun signalBarsBuckets() {
        assertEquals(4, signalBars(-45)); assertEquals(4, signalBars(-60)); assertEquals(3, signalBars(-61)); assertEquals(3, signalBars(-70))
        assertEquals(2, signalBars(-80)); assertEquals(1, signalBars(-90)); assertEquals(0, signalBars(-91))
    }

    @Test fun addressShowsOnlyLastFourHexDigits() {
        val m = maskAddressLast4("AA:BB:CC:DD:4F:2A")
        assertTrue(m.endsWith("4F:2A"))
        assertFalse(m.contains("AA")); assertFalse(m.contains("BB")); assertFalse(m.contains("CC")); assertFalse(m.contains("DD"))
    }

    @Test fun relativeTimeBuckets() {
        assertEquals("Never", relativeTime(null, now))
        assertEquals("Just now", relativeTime(now - 10_000, now))
        assertEquals("5 min ago", relativeTime(now - 5 * 60_000, now))
        assertEquals("3 h ago", relativeTime(now - 3 * 3_600_000L, now))
    }

    @Test fun authenticationIsAlwaysReportedAsNotSupported() {
        val connected = ConnectionState.Connected(247, AuthStatus.NOT_SUPPORTED, "1.2.3")
        for (s in listOf(ConnectionState.Idle, connected)) {
            val row = buildDiagnostics(input(state = s)).rows.first { it.label == "Authentication" }
            assertEquals("Not supported yet", row.value)
            assertTrue(row.hint!!.contains("Authentication not yet supported for this band"))
        }
    }

    @Test fun bluetoothOffAndMissingPermissionAreFlagged() {
        val d = buildDiagnostics(input(bt = BluetoothStatus.DISABLED, missing = listOf("Nearby devices")))
        assertEquals(Tone.BAD, d.rows.first { it.label == "Bluetooth" }.tone)
        assertTrue(d.rows.first { it.label == "Permissions" }.value.contains("Nearby devices"))
    }

    @Test fun locationRowOnlyWhenRelevant() {
        assertTrue(buildDiagnostics(input(location = null)).rows.none { it.label == "Location services" })
        assertEquals(Tone.WARN, buildDiagnostics(input(location = false)).rows.first { it.label == "Location services" }.tone)
    }

    @Test fun lastErrorGetsAHumanExplanation() {
        val d = buildDiagnostics(input(err = ConnectionError(ErrorKind.GATT_ERROR_133, 133)))
        assertEquals("Gatt error 133", d.lastErrorTitle)
        assertTrue(d.lastErrorExplanation!!.contains("133"))
        assertNull(buildDiagnostics(input()).lastErrorTitle)
    }

    @Test fun everyErrorKindHasAnExplanation() = ErrorKind.entries.forEach { assertTrue(it.explanation.length > 20) }

    @Test fun capabilitiesAreUnknownByDefaultAndVerifiedOnlyWhenListed() {
        assertTrue(capabilityRows(null).none { it.verified })
        val d = Device("d", "Band", "AA:BB:CC:DD:EE:FF", null, 1, capabilities = "HEART_RATE, STEPS")
        assertEquals(setOf("Heart rate", "Steps"), capabilityRows(d).filter { it.verified }.map { it.title }.toSet())
    }

    @Test fun detailNeverInventsFirmwareOrBattery() {
        val d = Device("d", "Band", "AA:BB:CC:DD:EE:FF", null, now - 1000)
        val ui = buildDetailUi(d, ConnectionState.Idle, true, buildDiagnostics(input()), null, emptyList(), now)
        assertEquals("Not read from band", ui.info.first { it.label == "Firmware" }.value)
        assertTrue(ui.batteryText.startsWith("Unknown"))
        assertTrue(ui.canConnect); assertFalse(ui.canDisconnect)
    }

    @Test fun detailReflectsStateOnlyForTheTargetDevice() {
        val d = Device("d", "Band", "AA:BB:CC:DD:EE:FF", null, 1, nickname = "Wrist")
        val connected = ConnectionState.Connected(247, AuthStatus.NOT_SUPPORTED, null)
        assertEquals(ConnectionTone.CONNECTED, buildDetailUi(d, connected, true, buildDiagnostics(input()), null, emptyList(), now).tone)
        assertEquals(ConnectionTone.IDLE, buildDetailUi(d, connected, false, buildDiagnostics(input()), null, emptyList(), now).tone)
        val retry = ConnectionState.Error(ConnectionError(ErrorKind.LINK_LOST), RetryInfo(5, 1))
        val ui = buildDetailUi(d, retry, true, buildDiagnostics(input()), null, emptyList(), now)
        assertEquals("Reconnecting…", ui.stateLabel)
        assertEquals("Wrist", ui.title)
        assertTrue(ui.canConnect && ui.canDisconnect)
    }

    @Test fun logTextDoesNotContainAddresses() {
        assertEquals("Connected, read-only", describeLogEntry("Connected", "auth=NOT_SUPPORTED"))
        assertEquals("Error (LINK_LOST status=19)", describeLogEntry("Error", "LINK_LOST status=19"))
    }
}
