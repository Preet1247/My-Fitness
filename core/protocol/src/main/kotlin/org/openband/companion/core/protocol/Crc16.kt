package org.openband.companion.core.protocol

/**
 * CRC16 over the L1 payload.
 *
 * The polynomial, seed and reflection of the reference implementation are UNKNOWN
 * (BLE_PROTOCOL.md 3.1: "Poly/seed not extracted"), so this module ships NO concrete algorithm.
 * A real implementation may only be added once it is checked against captured packets.
 */
@Unverified("BLE_PROTOCOL.md 3.1 (CRCUtil#CRC16, poly/seed UNKNOWN)")
interface Crc16 {
    /** Returns the 16-bit CRC (0..0xFFFF) of `data[offset until offset + length]`. */
    fun compute(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): Int
}
