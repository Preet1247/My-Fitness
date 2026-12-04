package org.openband.companion.core.bluetooth.discovery

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Identification and de-duplication logic. Inputs are synthetic advertisements built from the documented name
 * patterns; they test OpenBand's logic and are NOT evidence that a real band advertises this way.
 */
class DiscoveryTest {
    private val fe95 = BandIdentifier.XIAOMI_SERVICE
    private val id = BandIdentifier()

    private fun ad(
        name: String?, address: String = "AA:BB:CC:DD:EE:01", rssi: Int = -60, t: Long = 1_000,
        uuids: List<UUID> = emptyList(), data: Map<UUID, ByteArray> = emptyMap(), mfr: Map<Int, ByteArray> = emptyMap(),
        transport: Transport = Transport.BLE,
    ) = Advertisement(address, name, rssi, uuids, data, mfr, null, t, transport)

    // ---------- root cause regression: 0.4 required 0xFE95 in the service-UUID list ----------

    @Test fun band10AdvertisingOnlyItsNameIsFound() {
        val r = id.identify(ad("Xiaomi Smart Band 10 4F2A"))
        assertEquals(BandCatalog.BAND_10, r.model)
        assertTrue(r.isCandidate)
        assertEquals(Confidence.LIKELY, r.confidence)
    }

    @Test fun band11AdvertisingOnlyItsNameIsFound() {
        val r = id.identify(ad("Xiaomi Smart Band 11 910C"))
        assertEquals(BandCatalog.BAND_11, r.model)
        assertTrue(r.isCandidate)
    }

    @Test fun nameSeenOverBluetoothClassicIsFound() {
        val r = id.identify(ad("Xiaomi Smart Band 10 0A1B", transport = Transport.CLASSIC))
        assertEquals(BandCatalog.BAND_10, r.model)
    }

    @Test fun nameAndXiaomiServiceDataAgreeGivesConfirmed() {
        val r = id.identify(ad("Xiaomi Smart Band 11 910C", data = mapOf(fe95 to byteArrayOf(1, 2))))
        assertEquals(Confidence.CONFIRMED, r.confidence)
        assertEquals(setOf(Signal.NAME_PATTERN, Signal.SERVICE_DATA_FE95), r.signals)
    }

    @Test fun xiaomiManufacturerDataIsASupportingSignal() {
        val r = id.identify(ad("Xiaomi Smart Band 10 4F2A", mfr = mapOf(0x038F to byteArrayOf(0))))
        assertEquals(Confidence.CONFIRMED, r.confidence)
        assertTrue(Signal.XIAOMI_MANUFACTURER in r.signals)
    }

    // ---------- Band 10 and 11 are separate models ----------

    @Test fun band10AndBand11NeverCrossMatch() {
        assertFalse(BandCatalog.BAND_10.matchesName("Xiaomi Smart Band 11 910C"))
        assertFalse(BandCatalog.BAND_11.matchesName("Xiaomi Smart Band 10 4F2A"))
    }

    @Test fun nameVariants() {
        assertTrue(BandCatalog.BAND_10.matchesName("xiaomi smart band 10 4f2a")) // case
        assertTrue(BandCatalog.BAND_10.matchesName("Xiaomi Smart Band 10"))      // no suffix
        assertFalse(BandCatalog.BAND_10.matchesName("Xiaomi Smart Band 100"))
        assertFalse(BandCatalog.BAND_10.matchesName("Xiaomi Smart Band 10 Pro 4F2A"))
        assertFalse(BandCatalog.BAND_10.matchesName("Xiaomi Smart Band 10 ZZZZ"))
    }

    @Test fun otherXiaomiBandNamesFallBackToTheGenericEntry() {
        assertEquals(BandCatalog.GENERIC, id.identify(ad("Xiaomi Smart Band 10 Pro 4F2A")).model)
        assertEquals(BandCatalog.GENERIC, id.identify(ad("Redmi Smart Band 3")).model)
        assertEquals(BandCatalog.GENERIC, id.identify(ad("Mi Band 7")).model)
    }

    // ---------- non-bands ----------

    @Test fun unrelatedDevicesAreNotCandidates() {
        val r = id.identify(ad("Living room TV"))
        assertEquals(Identification.NONE, r)
        assertFalse(r.isCandidate)
        assertFalse(id.identify(ad(null)).isCandidate)
        assertFalse(id.identify(ad("Bandit speaker")).isCandidate)
    }

    @Test fun xiaomiServiceDataWithoutABandNameIsOnlyPossible() {
        val r = id.identify(ad(null, data = mapOf(fe95 to byteArrayOf(0x50, 0x20))))
        assertEquals(Confidence.POSSIBLE, r.confidence)
        assertFalse(r.isCandidate)
        assertTrue(r.isUnrecognisedXiaomi)
    }

    @Test fun wearableServiceInUuidListKeepsPre05Behaviour() {
        val r = id.identify(ad(null, uuids = listOf(fe95)))
        assertTrue(r.isCandidate)
        assertNull(r.model)
    }

    // ---------- aggregator: duplicates, scan responses, stale devices ----------

    @Test fun oneEntryPerAddressCaseInsensitive() {
        val agg = DiscoveryAggregator()
        repeat(5) { agg.update(ad("Xiaomi Smart Band 10 4F2A", address = "aa:bb:cc:dd:ee:01", t = 1_000L + it)) }
        agg.update(ad("Xiaomi Smart Band 10 4F2A", address = "AA:BB:CC:DD:EE:01", t = 2_000))
        val list = agg.snapshot(2_000)
        assertEquals(1, list.size)
        assertEquals(6, list.single().advertisementCount)
    }

    @Test fun nameFromScanResponseIsKeptAndUsedForIdentification() {
        val agg = DiscoveryAggregator()
        agg.update(ad(null, data = mapOf(fe95 to byteArrayOf(1)), t = 1_000))       // advertising packet: no name
        agg.update(ad("Xiaomi Smart Band 11 910C", t = 1_100))                       // scan response: name only
        agg.update(ad(null, t = 1_200))                                               // later packet without name
        val d = agg.snapshot(1_200).single()
        assertEquals("Xiaomi Smart Band 11 910C", d.name)
        assertEquals(BandCatalog.BAND_11, d.identification.model)
        assertEquals(Confidence.CONFIRMED, d.identification.confidence)
    }

    @Test fun dualModeBandSeenOnBothTransportsIsOneEntry() {
        val agg = DiscoveryAggregator()
        agg.update(ad("Xiaomi Smart Band 10 4F2A", transport = Transport.BLE))
        agg.update(ad("Xiaomi Smart Band 10 4F2A", transport = Transport.CLASSIC))
        val d = agg.snapshot(1_000).single()
        assertEquals(setOf(Transport.BLE, Transport.CLASSIC), d.transports)
    }

    @Test fun deviceThatStopsAdvertisingIsMarkedStaleNotRemoved() {
        val agg = DiscoveryAggregator(staleAfterMs = 8_000)
        agg.update(ad("Xiaomi Smart Band 10 4F2A", t = 0))
        assertFalse(agg.snapshot(5_000).single().stale)
        assertTrue(agg.snapshot(9_000).single().stale)
        agg.update(ad("Xiaomi Smart Band 10 4F2A", t = 9_500)) // came back
        assertFalse(agg.snapshot(9_600).single().stale)
    }

    @Test fun candidatesSortFirstThenStrongerSignal() {
        val agg = DiscoveryAggregator()
        agg.update(ad("Living room TV", address = "00:00:00:00:00:01", rssi = -30))
        agg.update(ad("Xiaomi Smart Band 11 910C", address = "00:00:00:00:00:02", rssi = -80))
        agg.update(ad("Xiaomi Smart Band 10 4F2A", address = "00:00:00:00:00:03", rssi = -50, data = mapOf(fe95 to byteArrayOf(1))))
        val names = agg.snapshot(1_000).map { it.name }
        assertEquals(listOf("Xiaomi Smart Band 10 4F2A", "Xiaomi Smart Band 11 910C", "Living room TV"), names)
    }

    // ---------- Android scan-rate limit ----------

    @Test fun scanGuardAllowsFiveStartsPer30Seconds() {
        val g = ScanStartGuard()
        repeat(5) { assertEquals(0L, g.tryStart(it * 1_000L)) }
        val wait = g.tryStart(5_000)
        assertEquals(25_000L, wait)
        assertEquals(0L, g.tryStart(30_000))
    }

    // ---------- catalogue honesty ----------

    @Test fun catalogueDescribesEveryStageAndClaimsNothingUnverified() {
        assertEquals(listOf(BandCatalog.BAND_10, BandCatalog.BAND_11), BandCatalog.featured)
        BandCatalog.models.forEach { m ->
            assertEquals(Stage.entries.toSet(), m.stages.map { it.stage }.toSet())
            // SUPPORTED is allowed only for a stage confirmed on a real band, and the note must say so.
            assertTrue("${m.id} claims support without a hardware confirmation",
                m.stages.filter { it.support == Support.SUPPORTED }.all { "confirmed on a real" in it.note })
            assertTrue(m.evidence.isNotEmpty())
            assertEquals(Support.BLOCKED, m.status(Stage.AUTHENTICATION).support)
        }
        assertNotNull(BandCatalog.byId("xiaomi-smart-band-10"))
        assertNull(BandCatalog.byId("nope"))
    }

    @Test fun maskedAddressHidesAllButLastTwoOctets() {
        assertEquals("XX:XX:XX:XX:EE:01", ad("x").maskedAddress)
        assertFalse(ad("x").toString().contains("AA:BB"))
    }

    // ---------- MiBeacon frame (layout from DEVICE_DISCOVERY.md, payload without the UUID bytes) ----------

    @Test fun miBeaconFrameControlAndProductIdAreDecoded() {
        // FC low 0x34 = bondNew(bit2) + withMac(bit4) + withCapability(bit5); FC high 0x51 = registered(bit0), version 5
        val b = MiBeacon.parse(byteArrayOf(0x34, 0x51, 0x34, 0x12, 0x07))!!
        assertEquals(0x1234, b.productId)
        assertEquals(7, b.frameCounter)
        assertEquals(5, b.version)
        assertTrue(b.bondNew); assertTrue(b.registered); assertTrue(b.hasMac); assertTrue(b.hasCapability)
        assertFalse(b.encrypted)
        assertFalse(b.boundElsewhere) // registered but announcing a new bond: Mi Fitness shows it
    }

    @Test fun registeredWithoutBondNewIsBoundElsewhere() {
        val b = MiBeacon.parse(byteArrayOf(0x00, 0x01, 0x01, 0x00, 0x00))!!
        assertTrue(b.boundElsewhere)
    }

    @Test fun shortOrMissingFramesAreIgnored() {
        assertNull(MiBeacon.parse(null))
        assertNull(MiBeacon.parse(byteArrayOf(1, 2, 3, 4)))
    }

    @Test fun productIdIdentifiesAModelWithoutAName() {
        // Synthetic catalogue entry: real Band 10/11 product ids are UNKNOWN and deliberately absent from BandCatalog.
        val test = BandCatalog.BAND_11.copy(id = "test", productIds = setOf(0x1234))
        val r = BandIdentifier(listOf(test)).identify(ad(null, data = mapOf(fe95 to byteArrayOf(0x00, 0x00, 0x34, 0x12, 0x00))))
        assertEquals(test, r.model)
        assertEquals(Confidence.CONFIRMED, r.confidence)
        assertTrue(Signal.PRODUCT_ID in r.signals)
        assertEquals(0x1234, r.beacon!!.productId)
    }

    @Test fun catalogueHasNoInventedProductIds() {
        BandCatalog.models.forEach { assertTrue("${it.id}: product ids must come from a capture", it.productIds.isEmpty()) }
    }
}
