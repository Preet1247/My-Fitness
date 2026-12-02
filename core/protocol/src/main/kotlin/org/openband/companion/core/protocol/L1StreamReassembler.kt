package org.openband.companion.core.protocol

/**
 * Reassembles L1 packets from a BLE notification byte stream (BLE_PROTOCOL.md 3.1: "one L1 packet
 * can span several notifications"; the reference resynchronises on the magic and waits until
 * `size >= header + length`).
 *
 * Behaviour: bytes before a magic are discarded; a header with an unknown type or a packet whose
 * CRC does not match is DROPPED (never delivered) and scanning resumes one byte later (resync).
 * This deliberately differs from the reference, which logs "crc error" but still delivers the packet
 * (BLE_PROTOCOL.md 9.1 "Receive quirk", PM review of 9). Each drop increments [crcErrors] and calls
 * [onCrcError] (header of the rejected packet). With [crc16] == null no CRC check is made
 * (analysis of captures only). Not thread-safe.
 */
@Inferred("BLE_PROTOCOL.md 3.1/9.1 (TransportL0#onDataReceive, packetAssemble/flushHeader); CRC-drop policy is OpenBand's own")
class L1StreamReassembler(
    private val crc16: Crc16? = Crc16Arc,
    private val onCrcError: ((L1Header) -> Unit)? = null,
) {
    private var buf = ByteArray(256)
    private var len = 0

    /** Bytes discarded while resynchronising. */
    var droppedBytes: Long = 0
        private set

    /** Packets dropped because the CRC did not match. */
    var crcErrors: Long = 0
        private set

    /** Bytes buffered but not yet part of an emitted packet. */
    val pendingBytes: Int get() = len

    /** Appends [chunk] and returns every packet that is now complete, in order. */
    fun feed(chunk: ByteArray): List<L1Packet> {
        append(chunk)
        val out = ArrayList<L1Packet>()
        var pos = 0
        while (true) {
            val magic = indexOfMagic(pos)
            if (magic < 0) {
                // Keep a trailing 0xA5 which may be the first half of a magic.
                val keepFrom = if (len > pos && buf[len - 1] == L1Header.MAGIC_0) len - 1 else len
                droppedBytes += keepFrom - pos
                pos = keepFrom
                break
            }
            droppedBytes += magic - pos
            pos = magic
            if (len - pos < L1Header.SIZE) break
            val header = try {
                L1Header.decode(buf, pos)
            } catch (e: L1DecodeException) {
                pos += 1; droppedBytes += 1
                continue
            }
            val end = pos + L1Header.SIZE + header.payloadLength
            if (end > len) break
            val payload = buf.copyOfRange(pos + L1Header.SIZE, end)
            if (crc16 != null && crc16.compute(payload) != header.crc) {
                crcErrors++
                onCrcError?.invoke(header)
                pos += 1; droppedBytes += 1
                continue
            }
            out += L1Packet(header.frx, header.type, header.seq, payload, header.crc)
            pos = end
        }
        if (pos > 0) {
            buf.copyInto(buf, 0, pos, len)
            len -= pos
        }
        return out
    }

    fun reset() { len = 0 }

    private fun indexOfMagic(from: Int): Int {
        var i = from
        while (i + 1 < len) {
            if (buf[i] == L1Header.MAGIC_0 && buf[i + 1] == L1Header.MAGIC_1) return i
            i++
        }
        return -1
    }

    private fun append(chunk: ByteArray) {
        if (len + chunk.size > buf.size) buf = buf.copyOf(maxOf(buf.size * 2, len + chunk.size))
        chunk.copyInto(buf, len)
        len += chunk.size
    }
}
