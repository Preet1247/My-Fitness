package org.openband.companion.core.bluetooth

import java.util.UUID

/** GATT identifiers from BLE_PROTOCOL.md section 2 (smali-derived, VERIFIED statically; not yet seen on a band). */
object BandUuids {
    /** 16-bit value in the Bluetooth base UUID `0000xxxx-0000-1000-8000-00805f9b34fb`. */
    fun fromShort(short: Int): UUID = UUID.fromString("0000%04x-0000-1000-8000-00805f9b34fb".format(short))

    /** Primary service of the Mi Wear protocol (0xFE95). */
    val SERVICE: UUID = fromShort(0xFE95)

    /** 0x50: read-only protocol/firmware-interface version. */
    const val CHAR_VERSION = 0x50

    /** 0x5E: V2 SAR notify characteristic (device to phone). */
    const val CHAR_SAR_NOTIFY = 0x5E

    /** 0x5F: V2 SAR write characteristic (phone to device). */
    const val CHAR_SAR_WRITE = 0x5F

    val EXPECTED: Map<Int, String> = linkedMapOf(
        CHAR_VERSION to "version (read)",
        CHAR_SAR_NOTIFY to "SAR notify",
        CHAR_SAR_WRITE to "SAR write",
    )

    /** Returns the 16-bit value if [uuid] is in the Bluetooth base range, else null. */
    fun shortOf(uuid: UUID): Int? {
        val s = uuid.toString().lowercase()
        return if (s.startsWith("0000") && s.endsWith("-0000-1000-8000-00805f9b34fb")) s.substring(4, 8).toInt(16) else null
    }
}
