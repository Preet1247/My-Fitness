package org.openband.companion.core.bluetooth

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BluetoothTest {
    @Test fun serviceUuidIsFe95InBaseForm() {
        assertEquals(UUID.fromString("0000fe95-0000-1000-8000-00805f9b34fb"), BandUuids.SERVICE)
        assertEquals("0000005e-0000-1000-8000-00805f9b34fb", BandUuids.fromShort(0x5E).toString())
    }

    @Test fun shortUuidExtraction() {
        assertEquals(0x5F, BandUuids.shortOf(BandUuids.fromShort(0x5F)))
        assertNull(BandUuids.shortOf(UUID.fromString("6217ff49-ac7b-547e-eecf-016a06970ba9")))
    }

    @Test fun permissionsPerApiLevel() {
        for (api in listOf(26, 28, 30)) {
            assertEquals(listOf("android.permission.ACCESS_FINE_LOCATION"), BlePermissions.required(api))
            assertTrue(BlePermissions.locationServicesNeeded(api))
        }
        for (api in listOf(31, 33, 35)) {
            assertEquals(
                listOf("android.permission.BLUETOOTH_SCAN", "android.permission.BLUETOOTH_CONNECT"),
                BlePermissions.required(api),
            )
            assertFalse(BlePermissions.locationServicesNeeded(api))
        }
    }
}
