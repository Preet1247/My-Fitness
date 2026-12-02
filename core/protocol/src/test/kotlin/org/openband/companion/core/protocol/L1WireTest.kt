package org.openband.companion.core.protocol

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun hex(s: String): ByteArray = s.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()

class Crc16ArcTest {
    @Test fun `catalogue check value`() {
        assertEquals(0xBB3D, Crc16Arc.compute("123456789".toByteArray(Charsets.US_ASCII)))
    }

    @Test fun `edge cases`() {
        assertEquals(0, Crc16Arc.compute(ByteArray(0)))
        assertEquals(0, Crc16Arc.compute(ByteArray(5)))
        assertEquals(0xC0C1, Crc16Arc.compute(byteArrayOf(1))) // TABLE_16[1]
        assertEquals(0xA001, Crc16Arc.compute(byteArrayOf(0x80.toByte()))) // TABLE_16[128]
        // offset/length window equals the copied slice
        val d = "xx123456789yy".toByteArray()
        assertEquals(0xBB3D, Crc16Arc.compute(d, 2, 9))
    }
}

class L1CrcWireTest {
    @Test fun `encode uses crc16 arc over payload only, little endian`() {
        val p = L1Packet(false, L1PacketType.DATA, 3, "123456789".toByteArray())
        val w = p.encode()
        assertContentEquals(hex("A5 A5 03 03 09 00 3D BB"), w.copyOfRange(0, 8))
        assertEquals(p, L1Packet.decode(w))
    }

    @Test fun `cmd crc covers the command byte`() {
        val payload = L1Start.buildRequest()
        val w = L1Packet(false, L1PacketType.CMD, 0, payload).encode()
        assertEquals(0x16, w[4].toInt()); assertEquals(0, w[5].toInt())
        val crc = (w[6].toInt() and 0xFF) or ((w[7].toInt() and 0xFF) shl 8)
        assertEquals(Crc16Arc.compute(payload), crc)
    }

    @Test fun `frx bit and seq wrap`() {
        val h = L1Header.decode(hex("A5 A5 12 FF 00 00 00 00"))
        assertTrue(h.frx); assertEquals(L1PacketType.CMD, h.type); assertEquals(255, h.seq)
        // bits 5-7 ignored on read
        assertEquals(L1PacketType.DATA, L1Header.decode(hex("A5 A5 E3 00 00 00 00 00")).type)
    }

    @Test fun `reassembler drops crc mismatch and reports it`() {
        val seen = mutableListOf<L1Header>()
        val r = L1StreamReassembler(onCrcError = { seen += it })
        val good = L1Packet(false, L1PacketType.DATA, 2, byteArrayOf(9, 9)).encode()
        val bad = L1Packet(false, L1PacketType.DATA, 1, byteArrayOf(1, 2, 3)).encode().also { it[9] = 0x55 }
        val out = r.feed(bad + good)
        assertEquals(listOf(2), out.map { it.seq })
        assertEquals(1, r.crcErrors)
        assertEquals(1, seen.size); assertEquals(1, seen[0].seq)
    }
}

class L1StartTest {
    @Test fun `request is exactly 22 bytes as documented`() {
        val req = L1Start.buildRequest()
        assertEquals(22, req.size)
        assertContentEquals(hex("01 01 03 00 01 00 00  02 02 00 00 FC  03 02 00 20 00  04 02 00 10 27"), req)
        val cmd = assertNotNull(L1Command.decode(req))
        assertEquals(L1CommandCode.L1START_REQ, cmd.code)
        assertEquals(listOf(1, 2, 3, 4), cmd.items.map { it.typeCode })
    }

    @Test fun `response parser extracts mps and tx window and keeps the rest`() {
        val rsp = L1Command(
            L1CommandCode.L1START_RSP,
            listOf(
                ConfigItem(ConfigType.VERSION, byteArrayOf(1, 0, 0)),
                ConfigItem(ConfigType.MPS, byteArrayOf(0x00, 0x10)),
                ConfigItem(ConfigType.TX_WIN, byteArrayOf(8, 0)),
                ConfigItem(ConfigType.SEND_TIMEOUT, byteArrayOf(0x10, 0x27)),
                ConfigItem(0x42, byteArrayOf(7)),
            ),
        ).encode()
        val r = assertNotNull(L1Start.parseResponse(rsp))
        assertEquals(0x1000, r.mps)
        assertEquals(8, r.txWindow)
        assertEquals(5, r.items.size)
        assertEquals(0x42, r.items[4].typeCode)
    }

    @Test fun `parser rejects other commands and malformed values`() {
        assertNull(L1Start.parseResponse(L1Start.buildRequest()))
        assertNull(L1Start.parseResponse(byteArrayOf()))
        val r = assertNotNull(L1Start.parseResponse(hex("02 02 01 00 05")))
        assertNull(r.mps); assertNull(r.txWindow)
    }
}
