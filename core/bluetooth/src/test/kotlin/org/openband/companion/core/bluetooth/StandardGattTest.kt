package org.openband.companion.core.bluetooth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StandardGattTest {
    @Test fun batteryAcceptsOnlyOneByteZeroToHundred() {
        assertEquals(0, StandardGatt.parseBattery(byteArrayOf(0)))
        assertEquals(100, StandardGatt.parseBattery(byteArrayOf(100)))
        assertNull(StandardGatt.parseBattery(byteArrayOf(101)))
        assertNull(StandardGatt.parseBattery(byteArrayOf(-1)))
        assertNull(StandardGatt.parseBattery(byteArrayOf()))
        assertNull(StandardGatt.parseBattery(byteArrayOf(50, 0)))
    }

    @Test fun textIsTrimmedAndRestrictedToPrintable() {
        assertEquals("3.2.7", StandardGatt.parseText("3.2.7\u0000".toByteArray()))
        assertNull(StandardGatt.parseText(ByteArray(0)))
        assertNull(StandardGatt.parseText(byteArrayOf(0x01, 0x41)))
        assertNull(StandardGatt.parseText("x".repeat(33).toByteArray()))
    }
}
