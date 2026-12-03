package org.openband.companion.feature.health

import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.openband.companion.core.database.Bucket

class AggregationTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private val kolkata = ZoneId.of("Asia/Kolkata")

    private fun ms(z: ZoneId, y: Int, mo: Int, d: Int, h: Int, mi: Int) = ZonedDateTime.of(y, mo, d, h, mi, 0, 0, z).toInstant().toEpochMilli()

    private fun agg(z: ZoneId, vararg times: Long, value: Int = 10) =
        Aggregation.dailyFromSorted(times.sortedArray(), IntArray(times.size) { value }, z)

    @Test fun springForwardDayIsStillOneLocalDay() {
        // 2026-03-29 in Berlin has 23 hours (02:00 -> 03:00). Samples at the very start and end of that local day.
        val a = ms(berlin, 2026, 3, 28, 23, 30)
        val b = ms(berlin, 2026, 3, 29, 0, 30)
        val c = ms(berlin, 2026, 3, 29, 23, 30)
        val d = ms(berlin, 2026, 3, 30, 0, 30)
        val days = agg(berlin, a, b, c, d)
        assertEquals(listOf(LocalDate.of(2026, 3, 28), LocalDate.of(2026, 3, 29), LocalDate.of(2026, 3, 30)), days.map { it.date })
        assertEquals(listOf(1, 2, 1), days.map { it.count })
    }

    @Test fun fixedOffsetOfRangeStartWouldMisassignAfterDst() {
        // The old code applied the offset at the range start (+01:00 in winter) to every sample. A sample at 23:30 local on
        // 31 March (+02:00) is 21:30 UTC; with +01:00 it would land at 22:30 on the same date, but 00:30 local on 1 April is
        // 22:30 UTC and the old code put it at 23:30 on 31 March: wrong day.
        val t = ms(berlin, 2026, 4, 1, 0, 30)
        val old = java.time.Instant.ofEpochMilli(t).plusSeconds(3600).atZone(ZoneOffset.UTC).toLocalDate()
        assertEquals(LocalDate.of(2026, 3, 31), old) // the bug
        assertEquals(LocalDate.of(2026, 4, 1), agg(berlin, t).single().date) // fixed
    }

    @Test fun fallBackDayHas25HoursAndKeepsBothRepeatedHours() {
        // 2026-10-25: 03:00 -> 02:00, 02:30 happens twice.
        val first = ZonedDateTime.of(2026, 10, 25, 2, 30, 0, 0, berlin).withEarlierOffsetAtOverlap().toInstant().toEpochMilli()
        val second = ZonedDateTime.of(2026, 10, 25, 2, 30, 0, 0, berlin).withLaterOffsetAtOverlap().toInstant().toEpochMilli()
        assertEquals(3_600_000L, second - first)
        val start = ms(berlin, 2026, 10, 25, 0, 5)
        val end = ms(berlin, 2026, 10, 25, 23, 55)
        val next = ms(berlin, 2026, 10, 26, 0, 5)
        val days = agg(berlin, start, first, second, end, next)
        assertEquals(LocalDate.of(2026, 10, 25), days[0].date)
        assertEquals(4, days[0].count)
        assertEquals(1, days[1].count)
    }

    @Test fun halfHourOffsetZone() {
        // 00:10 local in Kolkata (+05:30) is 18:40 UTC of the previous UTC day.
        val t = ms(kolkata, 2026, 6, 15, 0, 10)
        assertEquals(LocalDate.of(2026, 6, 15), agg(kolkata, t).single().date)
        val u = ms(kolkata, 2026, 6, 14, 23, 50)
        assertEquals(LocalDate.of(2026, 6, 14), agg(kolkata, u).single().date)
    }

    @Test fun sumMinMaxMean() {
        val t0 = ms(berlin, 2026, 5, 5, 8, 0)
        val r = Aggregation.dailyFromSorted(longArrayOf(t0, t0 + 60_000, t0 + 120_000), intArrayOf(60, 90, 75), berlin).single()
        assertEquals(225L, r.total); assertEquals(60, r.min); assertEquals(90, r.max); assertEquals(75.0, r.mean, 1e-9); assertEquals(3, r.count)
    }

    @Test(expected = IllegalArgumentException::class) fun unsortedInputIsRejected() {
        Aggregation.dailyFromSorted(longArrayOf(10, 5), intArrayOf(1, 1), ZoneOffset.UTC)
    }

    /** Quarter-hour UTC buckets regrouped into local days must equal direct aggregation, also across a DST change. */
    @Test fun bucketRegroupMatchesDirectAggregation() {
        val start = ms(berlin, 2026, 3, 27, 0, 0)
        val ts = LongArray(5 * 24 * 12) { start + it * 300_000L } // 5-minute samples over 5 days spanning the DST change
        val vs = IntArray(ts.size) { 1 + it % 7 }
        val direct = Aggregation.dailyFromSorted(ts, vs, berlin)
        val buckets = ts.indices.groupBy { ts[it] / QUARTER_HOUR_MS }.toSortedMap().map { (b, idx) ->
            Bucket(b, idx.sumOf { vs[it].toLong() }, idx.minOf { vs[it] }, idx.maxOf { vs[it] }, idx.map { vs[it] }.average(), idx.size)
        }
        val regrouped = Aggregation.regroupBuckets(buckets, QUARTER_HOUR_MS, berlin)
        assertEquals(direct.map { it.date }, regrouped.map { it.date })
        assertEquals(direct.map { it.total }, regrouped.map { it.total })
        assertEquals(direct.map { it.count }, regrouped.map { it.count })
        assertEquals(direct.map { it.min }, regrouped.map { it.min })
        assertTrue(direct.any { it.date == LocalDate.of(2026, 3, 29) })
    }

    @Test fun hourlyProfileUsesLocalHours() {
        // 22:10 UTC on 6 Jun is 00:10 local (+02:00 in Berlin summer) of 7 Jun.
        val t = ms(ZoneOffset.UTC, 2026, 6, 6, 22, 10)
        val p = Aggregation.hourlyProfileFromSamples(listOf(TimedValue(t, 40), TimedValue(t + 3_600_000, 25)), berlin)
        assertEquals(40L, p.totals[0]); assertEquals(25L, p.totals[1]); assertEquals(1, p.days)
        val b = Aggregation.hourlyProfile(listOf(Bucket(t / QUARTER_HOUR_MS, 40, 40, 40, 40.0, 1)), QUARTER_HOUR_MS, kolkata)
        assertEquals(40L, b.totals[3]) // bucket 22:00 UTC = 03:30 local (+05:30): hour 3
    }

    @Test fun restingPerDayUsesLowestReadings() {
        val d1 = ms(berlin, 2026, 6, 1, 6, 0)
        val samples = (0 until 40).map { TimedValue(d1 + it * 600_000L, if (it < 4) 52 else 80) } + (0 until 3).map { TimedValue(ms(berlin, 2026, 6, 2, 12, 0) + it * 60_000L, 70) }
        val r = Aggregation.restingPerDay(samples, berlin)
        assertEquals(2, r.size)
        assertEquals(52.0, r[0].value, 0.01)
        assertEquals(70.0, r[1].value, 0.01)
        assertNotNull(r.firstOrNull { it.date == LocalDate.of(2026, 6, 2) })
    }

    @Test fun tooFewReadingsGiveNoResting() {
        val t = ms(berlin, 2026, 6, 1, 6, 0)
        assertTrue(Aggregation.restingPerDay(listOf(TimedValue(t, 60), TimedValue(t + 1000, 61)), berlin).isEmpty())
    }
}
