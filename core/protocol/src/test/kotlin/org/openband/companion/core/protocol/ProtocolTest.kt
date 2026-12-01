package org.openband.companion.core.protocol

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Test-only checksum. NOT the band's algorithm (which is UNKNOWN). */
private object FakeCrc16 : Crc16 {
    override fun compute(data: ByteArray, offset: Int, length: Int): Int {
        var s = 0x1234
        for (i in offset until offset + length) s = ((s * 31) + (data[i].toInt() and 0xFF)) and 0xFFFF
        return s
    }
}

class L1HeaderTest {
    @Test fun `header bytes are laid out as documented`() {
        val bytes = L1Header(frx = true, type = L1PacketType.DATA, seq = 7, payloadLength = 0x0102, crc = 0xBEEF).encode()
        assertContentEquals(
            byteArrayOf(0xA5.toByte(), 0xA5.toByte(), 0x13, 0x07, 0x02, 0x01, 0xEF.toByte(), 0xBE.toByte()),
            bytes,
        )
    }

    @Test fun `header round trip for all types`() {
        for (t in L1PacketType.entries) for (frx in listOf(false, true)) {
            val h = L1Header(frx, t, 255, 0xFFFF, 0xFFFF)
            assertEquals(h, L1Header.decode(h.encode()))
        }
    }

    @Test fun `bad magic, short and unknown type are rejected`() {
        assertEquals(L1Error.TOO_SHORT, assertFailsWith<L1DecodeException> { L1Header.decode(ByteArray(7)) }.error)
        assertEquals(L1Error.BAD_MAGIC, assertFailsWith<L1DecodeException> { L1Header.decode(ByteArray(8)) }.error)
        val b = L1Header(false, L1PacketType.ACK, 0, 0, 0).encode().also { it[2] = 0x0F }
        assertEquals(L1Error.BAD_TYPE, assertFailsWith<L1DecodeException> { L1Header.decode(b) }.error)
    }
}

class L1PacketTest {
    @Test fun `packet round trip with crc`() {
        val p = L1Packet(false, L1PacketType.DATA, 9, byteArrayOf(1, 2, 3, 4, 5))
        val wire = p.encode(FakeCrc16)
        assertEquals(8 + 5, wire.size)
        assertEquals(p, L1Packet.decode(wire, FakeCrc16))
    }

    @Test fun `crc mismatch and truncation are detected`() {
        val wire = L1Packet(false, L1PacketType.DATA, 1, byteArrayOf(1, 2, 3)).encode(FakeCrc16)
        val corrupt = wire.copyOf().also { it[9] = 0x55 }
        assertEquals(L1Error.BAD_CRC, assertFailsWith<L1DecodeException> { L1Packet.decode(corrupt, FakeCrc16) }.error)
        // Without a CRC implementation the corruption is accepted (analysis mode).
        assertNotNull(L1Packet.decode(corrupt, null))
        assertEquals(
            L1Error.INCOMPLETE_PAYLOAD,
            assertFailsWith<L1DecodeException> { L1Packet.decode(wire.copyOf(wire.size - 1), FakeCrc16) }.error,
        )
    }

    @Test fun `command and config tlv round trip`() {
        val cmd = L1Command(
            L1CommandCode.L1START_RSP,
            listOf(
                ConfigItem(ConfigType.MPS, byteArrayOf(0x00, 0xFC.toByte())),
                ConfigItem(ConfigType.DEVICE_NAME, "band".toByteArray()),
                ConfigItem(0x77, byteArrayOf()), // unknown type survives
            ),
        )
        val bytes = cmd.encode()
        assertEquals(2, bytes[0].toInt())
        // MPS tlv: type=2, length=2 (LE), value
        assertContentEquals(byteArrayOf(2, 2, 0, 0x00, 0xFC.toByte()), bytes.copyOfRange(1, 6))
        assertEquals(cmd, L1Command.decode(bytes))
        assertEquals(ConfigType.MPS, L1Command.decode(bytes)!!.items[0].type)
        assertNull(L1Command.decode(byteArrayOf(2, 1, 5, 0))) // TLV claims 5 value bytes, none present
        assertNull(L1Command.decode(byteArrayOf()))
        assertNull(L1Command.decode(byteArrayOf(9)))
    }

    @Test fun `command codes match documented values`() {
        assertEquals(listOf(1, 2, 3, 4), L1CommandCode.entries.map { it.code })
        assertEquals(listOf(1, 2, 3, 4, 5, 6), ConfigType.entries.map { it.code })
        assertEquals(listOf(0, 1, 2, 3), L1PacketType.entries.map { it.code })
    }

    @Test fun `l2 round trip and bounds`() {
        for (c in L2Channel.entries) for (o in L2OpCode.entries) {
            val p = L2Packet(c, o, byteArrayOf(0x10, 0x20))
            assertEquals(p, L2Packet.decode(p.encode()))
        }
        assertEquals((1..9).toList(), L2Channel.entries.map { it.code })
        assertNull(L2Packet.decode(byteArrayOf(0, 1)))
        assertNull(L2Packet.decode(byteArrayOf(1, 4)))
        assertNull(L2Packet.decode(byteArrayOf(1)))
    }
}

class L1StreamReassemblerTest {
    private fun wire(seq: Int, vararg payload: Int) =
        L1Packet(false, L1PacketType.DATA, seq, ByteArray(payload.size) { payload[it].toByte() }).encode(FakeCrc16)

    @Test fun `two packets in one chunk`() {
        val r = L1StreamReassembler(FakeCrc16)
        val out = r.feed(wire(1, 1, 2) + wire(2, 3))
        assertEquals(listOf(1, 2), out.map { it.seq })
        assertEquals(0, r.pendingBytes)
    }

    @Test fun `partial delivery byte by byte`() {
        val r = L1StreamReassembler(FakeCrc16)
        val all = wire(5, 9, 8, 7, 6)
        val got = mutableListOf<L1Packet>()
        for (b in all) got += r.feed(byteArrayOf(b))
        assertEquals(1, got.size)
        assertContentEquals(byteArrayOf(9, 8, 7, 6), got[0].payload)
    }

    @Test fun `waits for full length before emitting`() {
        val r = L1StreamReassembler(FakeCrc16)
        val all = wire(1, 1, 2, 3)
        assertTrue(r.feed(all.copyOf(all.size - 1)).isEmpty())
        assertEquals(1, r.feed(byteArrayOf(all.last())).size)
    }

    @Test fun `resync on garbage and lone magic byte`() {
        val r = L1StreamReassembler(FakeCrc16)
        val garbage = byteArrayOf(0x01, 0xA5.toByte(), 0x33, 0x44, 0xA5.toByte())
        val out = r.feed(garbage + wire(3, 1) + byteArrayOf(0x00) + wire(4, 2))
        assertEquals(listOf(3, 4), out.map { it.seq })
        assertTrue(r.droppedBytes >= 6)
    }

    @Test fun `corrupted packet is skipped and the next one survives`() {
        val r = L1StreamReassembler(FakeCrc16)
        val bad = wire(1, 1, 2, 3).also { it[10] = 0x7F }
        val out = r.feed(bad + wire(2, 4))
        assertEquals(listOf(2), out.map { it.seq })
        assertEquals(1, r.crcErrors)
    }

    @Test fun `magic split across chunks`() {
        val r = L1StreamReassembler(FakeCrc16)
        val w = wire(8, 5)
        assertTrue(r.feed(byteArrayOf(0x00, w[0])).isEmpty())
        assertEquals(1, r.feed(w.copyOfRange(1, w.size)).size)
    }
}
