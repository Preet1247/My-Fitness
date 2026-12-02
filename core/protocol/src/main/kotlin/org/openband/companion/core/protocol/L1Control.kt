package org.openband.companion.core.protocol

/** Payload byte 0 of an L1 CMD packet. */
@Verified("BLE_PROTOCOL.md 3.2; CMDPacket\$CMD")
enum class L1CommandCode(val code: Int) {
    L1START_REQ(1), L1START_RSP(2), L1STOP_REQ(3), L1STOP_RSP(4);

    companion object {
        fun fromCode(code: Int): L1CommandCode? = entries.firstOrNull { it.code == code }
    }
}

/** Config item types carried by CMD packets. */
@Verified("BLE_PROTOCOL.md 3.2; TransportL1\$ConfigType")
enum class ConfigType(val code: Int) {
    VERSION(1), MPS(2), TX_WIN(3), SEND_TIMEOUT(4), DEVICE_TYPE(5), DEVICE_NAME(6);

    companion object {
        fun fromCode(code: Int): ConfigType? = entries.firstOrNull { it.code == code }
    }
}

/**
 * One config TLV: type byte, 2-byte little-endian length, value.
 * The type is kept as a raw code so unknown types survive a decode/encode round trip.
 * The internal encoding of values (e.g. VERSION, MPS byte order) is UNKNOWN and left as raw bytes.
 */
@Verified("BLE_PROTOCOL.md 3.2 (TransportL1#handleConfig); value encodings UNKNOWN")
class ConfigItem(val typeCode: Int, val value: ByteArray) {
    constructor(type: ConfigType, value: ByteArray) : this(type.code, value)

    val type: ConfigType? get() = ConfigType.fromCode(typeCode)

    override fun equals(other: Any?) = other is ConfigItem && typeCode == other.typeCode && value.contentEquals(other.value)
    override fun hashCode() = typeCode * 31 + value.contentHashCode()
    override fun toString() = "ConfigItem(type=${type ?: typeCode}, ${value.size}B)"
}

/**
 * Payload of an L1 CMD packet: command code followed by config TLVs.
 * Whether a trailing partial TLV can occur is UNKNOWN; decoding rejects it.
 */
@Verified("BLE_PROTOCOL.md 3.2 (CMDPacket, TransportL1#configTypeProcess)")
class L1Command(val code: L1CommandCode, val items: List<ConfigItem> = emptyList()) {

    fun encode(): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        out.write(code.code)
        for (item in items) {
            require(item.typeCode in 0..0xFF) { "config type out of range" }
            require(item.value.size <= 0xFFFF) { "config value too long" }
            out.write(item.typeCode)
            out.write(item.value.size and 0xFF)
            out.write(item.value.size ushr 8)
            out.write(item.value)
        }
        return out.toByteArray()
    }

    override fun equals(other: Any?) = other is L1Command && code == other.code && items == other.items
    override fun hashCode() = code.hashCode() * 31 + items.hashCode()
    override fun toString() = "L1Command($code, $items)"

    companion object {
        /** Returns null if the payload is empty, has an unknown command code or a truncated TLV. */
        fun decode(payload: ByteArray): L1Command? {
            if (payload.isEmpty()) return null
            val code = L1CommandCode.fromCode(payload[0].toInt() and 0xFF) ?: return null
            val items = ArrayList<ConfigItem>()
            var i = 1
            while (i < payload.size) {
                if (payload.size - i < 3) return null
                val type = payload[i].toInt() and 0xFF
                val len = (payload[i + 1].toInt() and 0xFF) or ((payload[i + 2].toInt() and 0xFF) shl 8)
                i += 3
                if (payload.size - i < len) return null
                items += ConfigItem(type, payload.copyOfRange(i, i + len))
                i += len
            }
            return L1Command(code, items)
        }
    }
}

/** Negotiated values from an L1START_RSP; [items] preserves every TLV (also VERSION, SEND_TIMEOUT, unknown). */
class L1StartResponse(
    /** MPS (u16 LE) the band announced, or null if absent or not 2 bytes. */
    @Unverified("BLE_PROTOCOL.md 9.4: band-side RSP values UNKNOWN until captured")
    val mps: Int?,
    /** TX window (u16 LE) the band announced, or null if absent or not 2 bytes. */
    @Unverified("BLE_PROTOCOL.md 9.4: band-side RSP values UNKNOWN until captured")
    val txWindow: Int?,
    val items: List<ConfigItem>,
)

/**
 * L1START_REQ builder and L1START_RSP parser (BLE_PROTOCOL.md 9.4).
 * The request is 22 payload bytes: `01 | 01 03 00 01 00 00 | 02 02 00 00 FC | 03 02 00 20 00 | 04 02 00 10 27`
 * (cmd byte, then TLVs: type u8, length u16 LE, value; the CRC covers all 22 bytes).
 */
object L1Start {
    const val DEFAULT_MPS = 0xFC00
    const val DEFAULT_TX_WINDOW = 0x20
    const val DEFAULT_SEND_TIMEOUT_MS = 10_000

    /** The app's request payload (the L1 CMD packet payload; wrap it in a CMD [L1Packet]). */
    @Verified("BLE_PROTOCOL.md 9.4 (CMDPacket\$Companion#createCmdData ev_5539af10, TransportV2#sendCmd ev_8a3fabd9)")
    fun buildRequest(
        mps: Int = DEFAULT_MPS,
        txWindow: Int = DEFAULT_TX_WINDOW,
        sendTimeoutMs: Int = DEFAULT_SEND_TIMEOUT_MS,
    ): ByteArray {
        require(mps in 0..0xFFFF && txWindow in 0..0xFFFF && sendTimeoutMs in 0..0xFFFF) { "value must fit u16" }
        return L1Command(
            L1CommandCode.L1START_REQ,
            listOf(
                ConfigItem(ConfigType.VERSION, byteArrayOf(1, 0, 0)),
                ConfigItem(ConfigType.MPS, u16(mps)),
                ConfigItem(ConfigType.TX_WIN, u16(txWindow)),
                ConfigItem(ConfigType.SEND_TIMEOUT, u16(sendTimeoutMs)),
            ),
        ).encode()
    }

    /**
     * Parses an L1START_RSP payload. Returns null if it is not a well-formed L1START_RSP command.
     * Only MPS and TX_WIN are interpreted (the reference applies just those two); the rest is preserved.
     */
    @Verified("BLE_PROTOCOL.md 9.4 (TransportL1#onReceiveL1StartRSP ev_d4ded227, #handleConfig ev_4b7bad24, #configTypeProcess ev_26790aa8)")
    fun parseResponse(payload: ByteArray): L1StartResponse? {
        val cmd = L1Command.decode(payload) ?: return null
        if (cmd.code != L1CommandCode.L1START_RSP) return null
        fun u16Of(t: ConfigType): Int? = cmd.items.lastOrNull { it.typeCode == t.code }
            ?.value?.takeIf { it.size == 2 }
            ?.let { (it[0].toInt() and 0xFF) or ((it[1].toInt() and 0xFF) shl 8) }
        return L1StartResponse(u16Of(ConfigType.MPS), u16Of(ConfigType.TX_WIN), cmd.items)
    }

    private fun u16(v: Int) = byteArrayOf(v.toByte(), (v ushr 8).toByte())
}
