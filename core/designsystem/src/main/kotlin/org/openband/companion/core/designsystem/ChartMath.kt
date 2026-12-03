package org.openband.companion.core.designsystem

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// Pure chart maths (no Compose): downsampling, statistics, trend, axis density, viewport. Unit-tested in ChartMathTest.

/**
 * Largest-Triangle-Three-Buckets downsampling over xs/ys[from, to). Returns the indices (ascending) of at most
 * [threshold] points that best preserve the visual shape. Primitive arrays keep it fast for 1M+ points.
 */
fun lttbIndices(xs: FloatArray, ys: FloatArray, from: Int = 0, to: Int = xs.size, threshold: Int): IntArray {
    val n = to - from
    if (n <= 0) return IntArray(0)
    if (threshold >= n) return IntArray(n) { from + it }
    if (threshold < 3) return if (n == 1) intArrayOf(from) else intArrayOf(from, to - 1)
    val out = IntArray(threshold)
    var outN = 0
    out[outN++] = from
    val every = (n - 2).toDouble() / (threshold - 2)
    var a = from
    for (i in 0 until threshold - 2) {
        val nStart = (floor((i + 1) * every) + 1).toInt() + from
        val nEnd = min((floor((i + 2) * every) + 1).toInt() + from, to)
        var avgX = 0.0
        var avgY = 0.0
        var cnt = 0
        for (j in nStart until nEnd) { avgX += xs[j]; avgY += ys[j]; cnt++ }
        if (cnt == 0) { avgX = xs[to - 1].toDouble(); avgY = ys[to - 1].toDouble() } else { avgX /= cnt; avgY /= cnt }
        val cStart = (floor(i * every) + 1).toInt() + from
        val cEnd = min((floor((i + 1) * every) + 1).toInt() + from, to)
        var best = -1.0
        var bestIdx = cStart
        val ax = xs[a].toDouble()
        val ay = ys[a].toDouble()
        for (j in cStart until cEnd) {
            val area = abs((ax - avgX) * (ys[j] - ay) - (ax - xs[j]) * (avgY - ay))
            if (area > best) { best = area; bestIdx = j }
        }
        out[outN++] = bestIdx
        a = bestIdx
    }
    out[outN] = to - 1
    return out
}

/** LTTB over [LinePoint]s. Returns the input when it is already small enough. */
fun downsampleLttb(points: List<LinePoint>, threshold: Int): List<LinePoint> {
    if (points.size <= threshold || threshold < 3) return points
    val xs = FloatArray(points.size) { points[it].x }
    val ys = FloatArray(points.size) { points[it].y }
    return lttbIndices(xs, ys, threshold = threshold).map { points[it] }
}

/**
 * Min/max bucket downsampling: for each of [buckets] equal-count buckets keep the lowest and highest point, in x
 * order. Preserves peaks exactly (important for heart rate) with up to 2 points per bucket.
 */
fun downsampleMinMax(points: List<LinePoint>, buckets: Int): List<LinePoint> {
    if (buckets < 1 || points.size <= buckets * 2) return points
    val out = ArrayList<LinePoint>(buckets * 2)
    val per = points.size.toDouble() / buckets
    for (b in 0 until buckets) {
        val s = (b * per).toInt()
        val e = min(points.size, ((b + 1) * per).toInt()).coerceAtLeast(s + 1)
        var lo = s
        var hi = s
        for (i in s until e) { if (points[i].y < points[lo].y) lo = i; if (points[i].y > points[hi].y) hi = i }
        when {
            lo == hi -> out += points[lo]
            lo < hi -> { out += points[lo]; out += points[hi] }
            else -> { out += points[hi]; out += points[lo] }
        }
    }
    return out
}

/** Min / max / mean of a series ignoring null entries; null when the series has no values. */
data class SeriesStats(val min: Float, val max: Float, val mean: Float, val minIndex: Int, val maxIndex: Int, val count: Int)

fun seriesStats(values: List<Float?>): SeriesStats? {
    var lo = Float.MAX_VALUE
    var hi = -Float.MAX_VALUE
    var sum = 0.0
    var n = 0
    var li = -1
    var hiI = -1
    values.forEachIndexed { i, v ->
        if (v == null || v.isNaN()) return@forEachIndexed
        if (v < lo) { lo = v; li = i }
        if (v > hi) { hi = v; hiI = i }
        sum += v; n++
    }
    return if (n == 0) null else SeriesStats(lo, hi, (sum / n).toFloat(), li, hiI, n)
}

enum class TrendDirection { UP, DOWN, FLAT }

/** Change of a period versus the previous one. [percent] is signed; null only when no percentage is defined. */
data class Trend(val direction: TrendDirection, val percent: Double?) {
    val arrow: String get() = when (direction) { TrendDirection.UP -> "↑"; TrendDirection.DOWN -> "↓"; TrendDirection.FLAT -> "→" }

    /** "↑ 12%" / "↓ 3.5%" / "→ 0.2%". */
    val text: String
        get() = percent?.let { p ->
            val a = abs(p)
            arrow + " " + (if (a >= 10) "${a.roundToInt()}%" else String.format(java.util.Locale.US, "%.1f%%", a))
        } ?: arrow
}

/** Percentage change current vs previous; null when either is missing or previous is 0. Within 0.5% counts as FLAT. */
fun trendOf(current: Double?, previous: Double?): Trend? {
    if (current == null || previous == null || previous == 0.0 || current.isNaN() || previous.isNaN()) return null
    val pct = (current - previous) / abs(previous) * 100.0
    val dir = when { abs(pct) < 0.5 -> TrendDirection.FLAT; pct > 0 -> TrendDirection.UP; else -> TrendDirection.DOWN }
    return Trend(dir, pct)
}

private val NICE_STRIDES = intArrayOf(1, 2, 3, 4, 5, 7, 10, 14, 15, 20, 30, 60, 90, 100, 180, 365)

/**
 * How many label candidates to skip between drawn labels. [slotPx] = width of one candidate slot, [labelPx] = widest
 * label. Returns 1 when everything fits; strides come from a fixed list so labels stay put while panning.
 */
fun labelStride(slotPx: Float, labelPx: Float, gapPx: Float = 8f): Int {
    if (slotPx <= 0f) return NICE_STRIDES.last()
    val need = ceil((labelPx + gapPx) / slotPx).toInt().coerceAtLeast(1)
    return NICE_STRIDES.firstOrNull { it >= need } ?: need
}

/**
 * Visible window over a series of `total` units (bars or days). Pure data + functions so it is testable; the Compose
 * state holder wraps it. [start] and [span] are in data units.
 */
data class Viewport(val start: Float, val span: Float) {
    val end: Float get() = start + span
    fun isZoomed(total: Float): Boolean = span < total - 0.001f

    /** Zoom by [factor] (>1 zooms in) keeping the data under [focus] (0..1 across the window) fixed. */
    fun zoom(factor: Float, focus: Float, total: Float, minSpan: Float): Viewport {
        val newSpan = (span / factor).coerceIn(min(minSpan, total), total)
        val anchor = start + span * focus
        return Viewport(anchor - newSpan * focus, newSpan).clamp(total)
    }

    fun panBy(delta: Float, total: Float): Viewport = Viewport(start + delta, span).clamp(total)

    fun clamp(total: Float): Viewport {
        val s = min(span, total)
        return Viewport(start.coerceIn(0f, max(0f, total - s)), s)
    }

    /** Snap to whole units (day boundaries); the span is at least one unit. */
    fun snapped(total: Float, unit: Float = 1f): Viewport {
        if (unit <= 0f) return clamp(total)
        val sp = (span / unit).roundToInt().coerceAtLeast(1) * unit
        val st = (start / unit).roundToInt() * unit
        return Viewport(st, min(sp, total)).clamp(total)
    }

    companion object {
        /** Initial window: the most recent [visible] units of [total]. */
        fun latest(total: Float, visible: Float): Viewport = Viewport(max(0f, total - visible), min(total, visible))
    }
}
