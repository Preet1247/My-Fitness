package org.openband.companion.core.protocol

/** L1 packet type, low nibble of header byte 2. */
@Verified("BLE_PROTOCOL.md 3.1; L1Packet\$DataType")
enum class L1PacketType(val code: Int) {
    NAK(0), ACK(1), CMD(2), DATA(3);

    companion object {
        fun fromCode(code: Int): L1PacketType? = entries.firstOrNull { it.code == code }
    }
}

/** Why a byte sequence is not a valid L1 packet. */
enum class L1Error { TOO_SHORT, BAD_MAGIC, BAD_TYPE, INCOMPLETE_PAYLOAD, BAD_CRC }

class L1DecodeException(val error: L1Error) : Exception("L1 decode failed: $error")

/**
 * 8-byte L0/L1 header, all multi-byte fields little-endian.
 *
 * | off | size | field |
 * |---|---|---|
 * | 0 | 2 | magic 0xA5A5 |
 * | 2 | 1 | (frx << 4) or type |
 * | 3 | 1 | seq |
 * | 4 | 2 | payload length |
 * | 6 | 2 | crc16 |
 *
 * Source: BLE_PROTOCOL.md 9.2 (`L1Packet#getBytes`, `L1Packet$Header$Companion#get`):
 * seq is an unsigned byte at offset 3, length (payload only, header excluded) a u16 LE at 4-5.
 */
@Verified("BLE_PROTOCOL.md 9.2 (L1Packet#getBytes ev_9d1303d3, L1Packet\$Header\$Companion#get ev_7f839ef0); static analysis only, not checked on a band")
data class L1Header(
    /**
     * Bit 4 of byte 2 (`HEADER_FRX`=1 / `HEADER_NRX`=0); bits 5-7 are ignored on read, zero on write.
     * The meaning of the flag is UNKNOWN, but its position is verified.
     */
    @Verified("BLE_PROTOCOL.md 9.2 (frx = (b >> 4) & 1)")
    val frx: Boolean,
    val type: L1PacketType,
    val seq: Int,
    val payloadLength: Int,
    @Verified("BLE_PROTOCOL.md 9.1: CRC-16/ARC over payload bytes only, u16 LE")
    val crc: Int,
) {
    init {
        require(seq in 0..0xFF) { "seq out of range" }
        require(payloadLength in 0..MAX_PAYLOAD) { "payloadLength out of range" }
        require(crc in 0..0xFFFF) { "crc out of range" }
    }

    fun encodeInto(out: ByteArray, offset: Int = 0) {
        out[offset] = MAGIC_0
        out[offset + 1] = MAGIC_1
        out[offset + 2] = (((if (frx) 1 else 0) shl 4) or type.code).toByte()
        out[offset + 3] = seq.toByte()
        out[offset + 4] = payloadLength.toByte()
        out[offset + 5] = (payloadLength ushr 8).toByte()
        out[offset + 6] = crc.toByte()
        out[offset + 7] = (crc ushr 8).toByte()
    }

    fun encode(): ByteArray = ByteArray(SIZE).also { encodeInto(it) }

    companion object {
        const val SIZE = 8
        const val MAX_PAYLOAD = 0xFFFF
        const val MAGIC = 0xA5A5
        internal const val MAGIC_0: Byte = 0xA5.toByte()
        internal const val MAGIC_1: Byte = 0xA5.toByte()

        /** Decodes a header at [offset]; returns the header or throws [L1DecodeException]. */
        fun decode(data: ByteArray, offset: Int = 0): L1Header {
            if (data.size - offset < SIZE) throw L1DecodeException(L1Error.TOO_SHORT)
            if (data[offset] != MAGIC_0 || data[offset + 1] != MAGIC_1) {
                throw L1DecodeException(L1Error.BAD_MAGIC)
            }
            val flags = data[offset + 2].toInt() and 0xFF
            val type = L1PacketType.fromCode(flags and 0x0F) ?: throw L1DecodeException(L1Error.BAD_TYPE)
            return L1Header(
                frx = (flags and 0x10) != 0,
                type = type,
                seq = data[offset + 3].toInt() and 0xFF,
                payloadLength = u16(data, offset + 4),
                crc = u16(data, offset + 6),
            )
        }

        private fun u16(d: ByteArray, o: Int) = (d[o].toInt() and 0xFF) or ((d[o + 1].toInt() and 0xFF) shl 8)
    }
}

/** A full L1 packet: header plus payload. */
class L1Packet(
    val frx: Boolean,
    val type: L1PacketType,
    val seq: Int,
    val payload: ByteArray,
    /** CRC as read from the wire (set by [decode]); ignored by [encode], which recomputes it. */
    val crc: Int = 0,
) {
    /**
     * Serialises header and payload; the header CRC is computed over the payload only with [crc16]
     * (default [Crc16Arc]). For CMD packets the payload includes the command byte.
     */
    fun encode(crc16: Crc16 = Crc16Arc): ByteArray {
        require(payload.size <= L1Header.MAX_PAYLOAD) { "payload too large" }
        val out = ByteArray(L1Header.SIZE + payload.size)
        L1Header(frx, type, seq, payload.size, crc16.compute(payload)).encodeInto(out)
        payload.copyInto(out, L1Header.SIZE)
        return out
    }

    override fun equals(other: Any?) = other is L1Packet && frx == other.frx && type == other.type &&
        seq == other.seq && payload.contentEquals(other.payload)

    override fun hashCode() = ((frx.hashCode() * 31 + type.hashCode()) * 31 + seq) * 31 + payload.contentHashCode()

    override fun toString() = "L1Packet(type=$type, seq=$seq, frx=$frx, payload=${payload.size}B)"

    companion object {
        /**
         * Decodes exactly one packet from the start of [data] (extra trailing bytes are ignored).
         * The CRC is verified with [verifyWith] (default [Crc16Arc]); null skips the check
         * (use only for offline analysis).
         */
        fun decode(data: ByteArray, verifyWith: Crc16? = Crc16Arc): L1Packet {
            val h = L1Header.decode(data)
            val end = L1Header.SIZE + h.payloadLength
            if (data.size < end) throw L1DecodeException(L1Error.INCOMPLETE_PAYLOAD)
            val payload = data.copyOfRange(L1Header.SIZE, end)
            if (verifyWith != null && verifyWith.compute(payload) != h.crc) {
                throw L1DecodeException(L1Error.BAD_CRC)
            }
            return L1Packet(h.frx, h.type, h.seq, payload, h.crc)
        }
    }
}
