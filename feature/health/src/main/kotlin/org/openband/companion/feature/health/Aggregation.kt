package org.openband.companion.feature.health

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.max
import org.openband.companion.core.database.Bucket

/** Width of the UTC buckets the database aggregates into; all real-world zone offsets and DST shifts are multiples of it. */
const val QUARTER_HOUR_MS = 900_000L

/**
 * Local-day aggregation. All day boundaries come from `java.time` with a [ZoneId], so days that are 23 or 25 hours
 * long (DST changes) and zones with half-hour offsets bucket correctly. The earlier implementation used the zone
 * offset at the start of the range for every day, which mis-assigned samples after a DST change inside the range.
 */
object Aggregation {
    private fun dayEndMs(date: LocalDate, zone: ZoneId): Long = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    private fun dateOf(ms: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

    /**
     * Aggregates samples sorted by time (ascending) into one [DayAgg] per local day with data. Primitive arrays and a
     * single pass: ~1M samples take a few milliseconds. Unsorted input is rejected.
     */
    fun dailyFromSorted(ts: LongArray, vs: IntArray, zone: ZoneId, from: Int = 0, to: Int = ts.size): List<DayAgg> {
        val out = ArrayList<DayAgg>()
        var i = from
        var dayEnd = Long.MIN_VALUE
        var dayStart = Long.MAX_VALUE
        var date: LocalDate = LocalDate.MIN
        var sum = 0L; var lo = Int.MAX_VALUE; var hi = Int.MIN_VALUE; var n = 0
        fun flush() { if (n > 0) out += DayAgg(date, sum, lo, hi, sum.toDouble() / n, n) }
        var prev = Long.MIN_VALUE
        while (i < to) {
            val t = ts[i]
            require(t >= prev) { "samples must be sorted by time" }
            prev = t
            if (t >= dayEnd || t < dayStart) {
                flush()
                date = dateOf(t, zone)
                dayStart = date.atStartOfDay(zone).toInstant().toEpochMilli()
                dayEnd = dayEndMs(date, zone)
                sum = 0; lo = Int.MAX_VALUE; hi = Int.MIN_VALUE; n = 0
            }
            val v = vs[i]
            sum += v; if (v < lo) lo = v; if (v > hi) hi = v; n++
            i++
        }
        flush()
        return out
    }

    fun dailyFromSamples(samples: List<TimedValue>, zone: ZoneId): List<DayAgg> {
        val sorted = if (samples.zipWithNext().all { (a, b) -> a.ms <= b.ms }) samples else samples.sortedBy { it.ms }
        val ts = LongArray(sorted.size) { sorted[it].ms }
        val vs = IntArray(sorted.size) { sorted[it].value }
        return dailyFromSorted(ts, vs, zone)
    }

    /**
     * Merges database buckets (bucket index * [bucketMs] = UTC start, i.e. queried with offset 0) into local days.
     * [bucketMs] must divide 15 minutes' multiples, e.g. [QUARTER_HOUR_MS], so no bucket straddles a local midnight.
     */
    fun regroupBuckets(buckets: List<Bucket>, bucketMs: Long, zone: ZoneId): List<DayAgg> {
        val out = ArrayList<DayAgg>()
        var date: LocalDate? = null
        var dayEnd = Long.MIN_VALUE
        var sum = 0L; var lo = Int.MAX_VALUE; var hi = Int.MIN_VALUE; var n = 0
        fun flush() { val d = date; if (d != null && n > 0) out += DayAgg(d, sum, lo, hi, sum.toDouble() / n, n) }
        for (b in buckets) {
            val startMs = b.bucket * bucketMs
            if (startMs >= dayEnd || date == null) {
                flush()
                date = dateOf(startMs, zone); dayEnd = dayEndMs(date, zone)
                sum = 0; lo = Int.MAX_VALUE; hi = Int.MIN_VALUE; n = 0
            }
            sum += b.total; lo = minOf(lo, b.lo); hi = max(hi, b.hi); n += b.cnt
        }
        flush()
        return out
    }

    /** Steps per local hour of day from UTC buckets; [HourlyProfile.days] counts local days that have data. */
    fun hourlyProfile(buckets: List<Bucket>, bucketMs: Long, zone: ZoneId): HourlyProfile {
        val totals = LongArray(24)
        val days = HashSet<LocalDate>()
        for (b in buckets) {
            val z = Instant.ofEpochMilli(b.bucket * bucketMs).atZone(zone)
            totals[z.hour] += b.total
            days += z.toLocalDate()
        }
        return HourlyProfile(totals, days.size)
    }

    fun hourlyProfileFromSamples(samples: List<TimedValue>, zone: ZoneId): HourlyProfile {
        val totals = LongArray(24)
        val days = HashSet<LocalDate>()
        for (s in samples) {
            val z = Instant.ofEpochMilli(s.ms).atZone(zone)
            totals[z.hour] += s.value.toLong(); days += z.toLocalDate()
        }
        return HourlyProfile(totals, days.size)
    }

    /** Estimated resting heart rate per local day (mean of the lowest 10%, at least 3 readings; see [Shaping.restingHr]). */
    fun restingPerDay(samples: List<TimedValue>, zone: ZoneId): List<DayValue> {
        if (samples.isEmpty()) return emptyList()
        val sorted = if (samples.zipWithNext().all { (a, b) -> a.ms <= b.ms }) samples else samples.sortedBy { it.ms }
        val out = ArrayList<DayValue>()
        var start = 0
        var dayEnd = Long.MIN_VALUE
        var date: LocalDate = LocalDate.MIN
        fun flush(endExclusive: Int) {
            if (endExclusive <= start) return
            val vals = IntArray(endExclusive - start) { sorted[start + it].value }
            Shaping.restingHr(vals.asList())?.let { out += DayValue(date, it.toDouble(), vals.size) }
        }
        for (i in sorted.indices) {
            val t = sorted[i].ms
            if (t >= dayEnd) {
                flush(i); start = i
                date = dateOf(t, zone); dayEnd = dayEndMs(date, zone)
            }
        }
        flush(sorted.size)
        return out
    }
}
