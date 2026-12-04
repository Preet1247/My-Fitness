package org.openband.companion.core.bluetooth.discovery

/**
 * Xiaomi "MiBeacon" frame: the payload of the 0xFE95 service-data AD structure. Mi Fitness identifies bands by
 * [productId] from this frame, not by name (DEVICE_DISCOVERY.md 2.2-2.4, 3, 4.1; VERIFIED statically in
 * `BeaconRecognizer$Companion#parse`). Layout below is relative to Android's `ScanRecord.serviceData` value, which
 * already excludes the 2 UUID bytes (the REA report counts offsets from the UUID, so subtract 2):
 *
 * - [0] frame control low: bit2 bondNew, bit3 encrypted, bit4 withMac, bit5 withCapability, bit6 withEvent, bit7 withMesh
 * - [1] frame control high: bit0 registered, bit1 bindingCfm, bits2-3 authMode, bits4-7 version
 * - [2..3] productId, u16 little-endian
 * - [4] frame counter
 * - then MAC (6 bytes, reversed) if withMac, capability (1 byte) if withCapability, ... (not needed for discovery)
 *
 * Only read-only interpretation for display and identification; the product ids of Band 10/11 are UNKNOWN.
 */
data class MiBeacon(
    val productId: Int,
    val frameCounter: Int,
    val version: Int,
    val bondNew: Boolean,
    val encrypted: Boolean,
    val registered: Boolean,
    val bindingConfirmed: Boolean,
    val authMode: Int,
    val hasMac: Boolean,
    val hasCapability: Boolean,
) {
    /**
     * Mi Fitness hides a device that is registered (bound to an account) and not announcing a new bond
     * (DEVICE_DISCOVERY.md 4.1, VERIFIED). OpenBand still lists it, with this flag, so the user understands why
     * pairing would not start.
     */
    val boundElsewhere: Boolean get() = registered && !bondNew

    companion object {
        /** Parses [data] (service-data payload for 0xFE95, without UUID); null if too short. */
        fun parse(data: ByteArray?): MiBeacon? {
            if (data == null || data.size < 5) return null
            val lo = data[0].toInt() and 0xFF
            val hi = data[1].toInt() and 0xFF
            fun bit(v: Int, i: Int) = (v shr i) and 1 == 1
            return MiBeacon(
                productId = (data[2].toInt() and 0xFF) or ((data[3].toInt() and 0xFF) shl 8),
                frameCounter = data[4].toInt() and 0xFF,
                version = (hi shr 4) and 0x0F,
                bondNew = bit(lo, 2),
                encrypted = bit(lo, 3),
                registered = bit(hi, 0),
                bindingConfirmed = bit(hi, 1),
                authMode = (hi shr 2) and 0x03,
                hasMac = bit(lo, 4),
                hasCapability = bit(lo, 5),
            )
        }
    }
}
