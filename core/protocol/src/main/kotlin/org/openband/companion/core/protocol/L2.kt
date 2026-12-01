package org.openband.companion.core.protocol

/** L2 channel (first byte of an L1 DATA payload). */
@Verified("BLE_PROTOCOL.md 3.3; L2Packet\$Channel")
enum class L2Channel(val code: Int) {
    PB(1), MASS(2), MASS_VOICE(3), FILE_SENSOR(4), FILE_FITNESS(5), OTA(6), NETWORK(7), LYRA(8), RESEARCH(9);

    companion object {
        fun fromCode(code: Int): L2Channel? = entries.firstOrNull { it.code == code }
    }
}

/** L2 opcode (second byte). WRITE_ENC means the payload is encrypted (key schedule: AUTH_AND_PAIRING.md). */
@Verified("BLE_PROTOCOL.md 3.3; L2Packet\$OpCode")
enum class L2OpCode(val code: Int) {
    WRITE(1), WRITE_ENC(2), READ(3);

    companion object {
        fun fromCode(code: Int): L2OpCode? = entries.firstOrNull { it.code == code }
    }
}

/** L2 packet carried inside an L1 DATA payload: 2-byte header (`HEADER_SIZE`=2) then payload. */
@Verified("BLE_PROTOCOL.md 3.3 (L2Packet)")
class L2Packet(val channel: L2Channel, val opCode: L2OpCode, val payload: ByteArray) {

    fun encode(): ByteArray {
        val out = ByteArray(HEADER_SIZE + payload.size)
        out[0] = channel.code.toByte()
        out[1] = opCode.code.toByte()
        payload.copyInto(out, HEADER_SIZE)
        return out
    }

    override fun equals(other: Any?) =
        other is L2Packet && channel == other.channel && opCode == other.opCode && payload.contentEquals(other.payload)

    override fun hashCode() = (channel.hashCode() * 31 + opCode.hashCode()) * 31 + payload.contentHashCode()
    override fun toString() = "L2Packet($channel, $opCode, ${payload.size}B)"

    companion object {
        const val HEADER_SIZE = 2

        /** Returns null when too short or when the channel/opcode byte is unknown. */
        fun decode(data: ByteArray): L2Packet? {
            if (data.size < HEADER_SIZE) return null
            val ch = L2Channel.fromCode(data[0].toInt() and 0xFF) ?: return null
            val op = L2OpCode.fromCode(data[1].toInt() and 0xFF) ?: return null
            return L2Packet(ch, op, data.copyOfRange(HEADER_SIZE, data.size))
        }
    }
}
