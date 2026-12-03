package org.openband.companion.feature.health

import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.openband.companion.core.database.UserProfile
import org.openband.companion.core.designsystem.lttbIndices

/**
 * Synthetic 2 years of MINUTE-level samples (steps and heart rate, 1,051,200 rows each) held in memory as primitive
 * arrays, like the database layer would hand them over. Measures the aggregation the detail screens do for the 7, 30,
 * 90 day and 2 year ranges (current range + previous range for the comparison), the shaping on top, and chart
 * downsampling. Target: < 200 ms each on this machine. Numbers are printed and written to build/reports/perf.txt.
 */
class PerformanceTest {
    private val zone = ZoneId.of("Europe/Berlin") // has DST changes inside the 2 years
    private val end = ZonedDateTime.of(2026, 12, 2, 0, 0, 0, 0, zone).plusDays(1)
    private val startDate = end.toLocalDate().minusDays(730)
    private val startMs = startDate.atStartOfDay(zone).toInstant().toEpochMilli()
    private val n = 730 * 24 * 60
    private val ts = LongArray(n) { startMs + it * 60_000L }
    private val steps = IntArray(n).also { a -> val r = Random(1); for (i in a.indices) { val h = (ts[i] / 3_600_000L % 24).toInt(); a[i] = if (h in 8..20 && r.nextInt(4) == 0) r.nextInt(1, 40) else 0 } }
    private val hr = IntArray(n).also { a -> val r = Random(2); for (i in a.indices) a[i] = 55 + r.nextInt(60) }

    private fun lower(t: Long): Int { var lo = 0; var hi = n; while (lo < hi) { val m = (lo + hi) ushr 1; if (ts[m] < t) lo = m + 1 else hi = m }; return lo }

    private fun slice(range: DateRange): Pair<Int, Int> = lower(range.startMs(zone)) to lower(range.endMs(zone))

    private fun median(block: () -> Unit): Double {
        repeat(3) { block() } // warm up the JIT
        val t = DoubleArray(7) { val s = System.nanoTime(); block(); (System.nanoTime() - s) / 1e6 }
        t.sort()
        return t[3]
    }

    private fun aggregate(range: DateRange, values: IntArray): List<DayAgg> {
        val (a, b) = slice(range)
        return Aggregation.dailyFromSorted(ts, values, zone, a, b)
    }

    @Test fun twoYearsOfMinuteDataAggregatesQuickly() {
        val today = end.toLocalDate().minusDays(1)
        val ctx = ShapeContext(zone, end.toInstant().toEpochMilli(), UserProfile(), Locale.US)
        val report = StringBuilder("Aggregation performance, $n minute-level samples per metric (steps + HR), zone ${zone.id}\n")
        val limits = ArrayList<Pair<String, Double>>()
        fun record(name: String, ms: Double) { report.append("%-52s %8.1f ms%n".format(name, ms)); limits += name to ms }
        val cases = listOf("7 days" to 7, "30 days" to 30, "90 days" to 90, "2 years" to 730)
        for ((label, days) in cases) {
            val sel = PeriodSelection(Period.RANGE, today, days)
            val cur = sel.range
            val prev = sel.previousRange().let { if (it.start < startDate) DateRange(startDate, startDate) else it }
            // steps: aggregate current + previous range
            record("steps daily aggregation $label (+ previous)", median { aggregate(cur, steps); if (prev.dayCount > 0) aggregate(prev, steps) })
            // heart rate: same, then shaping into the detail model
            val hrCur = aggregate(cur, hr)
            val stepCur = aggregate(cur, steps)
            record("heart-rate daily aggregation $label (+ previous)", median { aggregate(cur, hr); if (prev.dayCount > 0) aggregate(prev, hr) })
            record("shape steps detail model $label", median { RangeShaping.shape(Metric.STEPS, RangeInput(sel, stepCur, emptyList(), hourly = HourlyProfile.EMPTY), ctx) })
            record("shape heart-rate detail model $label", median { RangeShaping.shape(Metric.HEART_RATE, RangeInput(sel, hrCur, emptyList()), ctx) })
        }
        // chart downsampling of every HR sample of the 2 years to ~1000 points (LTTB on primitives)
        val xs = FloatArray(n) { it.toFloat() }
        val ys = FloatArray(n) { hr[it].toFloat() }
        record("LTTB downsample 2 years of HR (1.05M -> 1000 pts)", median { lttbIndices(xs, ys, threshold = 1000) })
        // local-day regroup of 15-minute database buckets for 2 years (what Room returns)
        val buckets = ts.indices.groupBy { ts[it] / QUARTER_HOUR_MS }.toSortedMap().map { (b, idx) ->
            org.openband.companion.core.database.Bucket(b, idx.sumOf { steps[it].toLong() }, idx.minOf { steps[it] }, idx.maxOf { steps[it] }, idx.map { steps[it] }.average(), idx.size)
        }
        record("regroup ${buckets.size} quarter-hour buckets -> local days (2 y)", median { Aggregation.regroupBuckets(buckets, QUARTER_HOUR_MS, zone) })
        report.append("Target: < 200 ms each.\n")
        println(report)
        File("build/reports").mkdirs()
        File("build/reports/perf.txt").writeText(report.toString())
        limits.forEach { (name, ms) -> assertTrue("$name took $ms ms (target < 200)", ms < 200.0) }
        // sanity: the 2-year aggregation covers every day
        assertEquals(730, aggregate(PeriodSelection(Period.RANGE, today, 730).range, hr).size)
        assertTrue(LocalDate.now().year > 2000)
    }
}
