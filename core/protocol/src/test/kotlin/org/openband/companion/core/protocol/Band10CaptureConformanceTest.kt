package org.openband.companion.core.protocol

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

private fun hx(s: String): ByteArray = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

/**
 * Packets copied from a user-supplied HCI snoop log of Mi Fitness talking to Smart Band 10 (firmware 3.2.7) over
 * Bluetooth Classic SPP (RFCOMM channel 5, UUID 0x1101). See docs/REA/CAPTURES/BAND10_CAPTURE_2026-12-04.md.
 * Only packets WITHOUT key material, nonces, identifiers or health data are used here.
 * In the full log 184 of 184 L1 packets matched CRC-16/ARC over the payload.
 */
class Band10CaptureConformanceTest {
    @Test fun `ack packet decodes and re-encodes byte for byte`() {
        val raw = hx("a5a5010000000000")
        val p = L1Packet.decode(raw)
        assertEquals(L1PacketType.ACK, p.type)
        assertEquals(0, p.seq)
        assertEquals(0, p.payload.size)
        assertContentEquals(raw, p.encode())
    }

    @Test fun `session config from phone and band decode as CMD with valid CRC`() {
        val phone = hx("a5a5020016001d4d0101030001000002020000fc03020020000402001027")
        val band = hx("a5a50200160015190201030003004102020000800302000300040200803e")
        for (raw in listOf(phone, band)) {
            val p = L1Packet.decode(raw)
            assertEquals(L1PacketType.CMD, p.type)
            assertEquals(22, p.payload.size)
            assertContentEquals(raw, p.encode())
        }
    }

    @Test fun `plain protobuf command on the PB channel`() {
        // Command{type=1, subtype=25, auth{field3=5}} — the phone aborting a failed bind (no secrets).
        val raw = hx("a5a503040a003eba0101080110191a021805")
        val l1 = L1Packet.decode(raw)
        assertEquals(L1PacketType.DATA, l1.type)
        assertEquals(4, l1.seq)
        val l2 = assertNotNull(L2Packet.decode(l1.payload))
        assertEquals(L2Channel.PB, l2.channel)
        assertEquals(L2OpCode.WRITE, l2.opCode)
        assertContentEquals(hx("080110191a021805"), l2.payload)
        assertContentEquals(raw, l1.encode())
    }

    @Test fun `stream reassembler splits an ack followed by a data packet`() {
        val stream = hx("a5a5010300000000" + "a5a503030a00feb90101080110191a021800")
        val packets = L1StreamReassembler().feed(stream)
        assertEquals(listOf(L1PacketType.ACK, L1PacketType.DATA), packets.map { it.type })
        assertEquals(listOf(3, 3), packets.map { it.seq })
    }
}
