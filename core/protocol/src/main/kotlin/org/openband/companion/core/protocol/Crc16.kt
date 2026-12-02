package org.openband.companion.core.protocol

/** 16-bit checksum over the L1 payload (header excluded). */
@Verified("BLE_PROTOCOL.md 9.1 (CRCUtil#CRC16, ev_deb98714)")
interface Crc16 {
    /** Returns the 16-bit CRC (0..0xFFFF) of `data[offset until offset + length]`. */
    fun compute(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): Int
}

/**
 * CRC-16/ARC (a.k.a. LHA, IBM): width 16, poly 0x8005 (reflected 0xA001), init 0, refin/refout true,
 * xorout 0. Table-driven; `crc = TABLE[(crc ^ b) & 0xFF] ^ (crc >>> 8)`. Check("123456789") = 0xBB3D.
 *
 * It is the algorithm of the reference `CRCUtil#CRC16` (its TABLE_16 equals the table generated from 0xA001,
 * all 256 entries checked; the int argument of the original is the byte count, not a seed).
 * Static analysis only, not yet confirmed against a captured packet.
 */
@Verified("BLE_PROTOCOL.md 9.1 (CRCUtil#CRC16 ev_deb98714, CRCUtil#<clinit> TABLE_16); static analysis only")
object Crc16Arc : Crc16 {
    private val TABLE = IntArray(256) { n ->
        var c = n
        repeat(8) { c = if (c and 1 != 0) (c ushr 1) xor 0xA001 else c ushr 1 }
        c
    }

    override fun compute(data: ByteArray, offset: Int, length: Int): Int {
        require(offset >= 0 && length >= 0 && offset + length <= data.size) { "range out of bounds" }
        var crc = 0
        for (i in offset until offset + length) {
            crc = TABLE[(crc xor data[i].toInt()) and 0xFF] xor (crc ushr 8)
        }
        return crc and 0xFFFF
    }
}
