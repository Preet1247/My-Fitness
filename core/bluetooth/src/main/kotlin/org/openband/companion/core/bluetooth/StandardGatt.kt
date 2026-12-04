package org.openband.companion.core.bluetooth

/**
 * Standard Bluetooth SIG GATT services that Smart Band 10 exposes next to Xiaomi's 0xFE95 service.
 *
 * Evidence: service discovery in a user-supplied HCI snoop log of Smart Band 10 (firmware 3.2.7) lists 0x1800, 0x1801,
 * 0xFE95, 0xFDAB, 0x180F (Battery), 0x1812 (HID), 0x180A (Device Information), 0x180D (Heart Rate) — VERIFIED
 * (docs/REA/CAPTURES/BAND10_CAPTURE_2026-12-04.md). Whether the band answers reads of these without Xiaomi's session
 * authentication is UNVERIFIED: no read of them appears in the log. Reads only; nothing here writes to the band.
 * The serial-number characteristic (0x2A25) is deliberately never read (privacy).
 */
object StandardGatt {
    const val BATTERY_SERVICE = 0x180F
    const val BATTERY_LEVEL = 0x2A19
    const val DEVICE_INFO_SERVICE = 0x180A
    const val MODEL_NUMBER = 0x2A24
    const val FIRMWARE_REVISION = 0x2A26

    /** Battery Level is one byte 0..100 (Bluetooth Battery Service 1.0); anything else is rejected. */
    fun parseBattery(raw: ByteArray): Int? = raw.singleOrNull()?.toInt()?.and(0xFF)?.takeIf { it in 0..100 }

    /** UTF-8 string characteristic: printable ASCII only, trimmed, max 32 chars; null if empty or invalid. */
    fun parseText(raw: ByteArray): String? {
        if (raw.isEmpty() || raw.size > 64) return null
        val s = raw.toString(Charsets.UTF_8).trimEnd('\u0000').trim()
        return s.takeIf { it.isNotEmpty() && it.length <= 32 && it.all { c -> c in ' '..'~' } }
    }
}

/** Values read from the standard services during one connection; null where not offered, refused or invalid. */
data class StandardInfo(val batteryPercent: Int? = null, val model: String? = null, val firmware: String? = null) {
    val isEmpty: Boolean get() = batteryPercent == null && model == null && firmware == null
}
