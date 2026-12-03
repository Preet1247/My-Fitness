package org.openband.companion.core.designsystem

import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartInteractionMathTest {
    private fun series(n: Int) = List(n) { LinePoint(it.toFloat(), (60 + 30 * sin(it / 50.0)).toFloat() + if (it == n / 2) 80f else 0f) }

    @Test fun lttbKeepsEndpointsAndThreshold() {
        val pts = series(10_000)
        val d = downsampleLttb(pts, 300)
        assertEquals(300, d.size)
        assertEquals(pts.first(), d.first())
        assertEquals(pts.last(), d.last())
        assertTrue(d.zipWithNext().all { (a, b) -> b.x > a.x })
    }

    @Test fun lttbKeepsTheSpike() {
        val pts = series(10_000)
        val d = downsampleLttb(pts, 200)
        assertTrue("spike preserved", d.any { it.y == pts[5000].y })
    }

    @Test fun lttbReturnsInputWhenSmall() {
        val pts = series(50)
        assertEquals(pts, downsampleLttb(pts, 100))
    }

    @Test fun lttbIndicesOnSlice() {
        val xs = FloatArray(1000) { it.toFloat() }
        val ys = FloatArray(1000) { (it % 17).toFloat() }
        val idx = lttbIndices(xs, ys, 100, 900, 50)
        assertEquals(50, idx.size)
        assertEquals(100, idx.first())
        assertEquals(899, idx.last())
    }

    @Test fun minMaxKeepsExtremesPerBucket() {
        val pts = series(10_000)
        val d = downsampleMinMax(pts, 100)
        assertTrue(d.size <= 200)
        assertEquals(pts.maxOf { it.y }, d.maxOf { it.y }, 0f)
        assertEquals(pts.minOf { it.y }, d.minOf { it.y }, 0f)
        assertTrue(d.zipWithNext().all { (a, b) -> b.x >= a.x })
    }

    @Test fun statsIgnoreMissing() {
        val s = seriesStats(listOf(null, 10f, 30f, null, 20f))!!
        assertEquals(10f, s.min, 0f); assertEquals(30f, s.max, 0f); assertEquals(20f, s.mean, 0.001f)
        assertEquals(1, s.minIndex); assertEquals(2, s.maxIndex); assertEquals(3, s.count)
        assertNull(seriesStats(listOf(null, null)))
    }

    @Test fun trendPercentAndDirection() {
        val up = trendOf(110.0, 100.0)!!
        assertEquals(TrendDirection.UP, up.direction); assertEquals(10.0, up.percent!!, 1e-9); assertEquals("↑ 10%", up.text)
        val down = trendOf(75.0, 100.0)!!
        assertEquals(TrendDirection.DOWN, down.direction); assertEquals("↓ 25%", down.text)
        assertEquals(TrendDirection.FLAT, trendOf(100.2, 100.0)!!.direction)
        assertEquals("↓ 3.5%", trendOf(96.5, 100.0)!!.text)
    }

    @Test fun trendIsNullWithoutBaseline() {
        assertNull(trendOf(5.0, 0.0)); assertNull(trendOf(null, 5.0)); assertNull(trendOf(5.0, null))
        assertNotNull(trendOf(5.0, 4.0))
    }

    @Test fun labelStrideThinsWithWidth() {
        assertEquals(1, labelStride(60f, 40f))
        assertEquals(2, labelStride(30f, 40f))
        assertEquals(4, labelStride(12f, 40f)) // need ceil(48/12)=4
        assertEquals(5, labelStride(10f, 40f)) // need 5
        assertTrue(labelStride(2f, 40f) >= 20)
    }

    @Test fun viewportZoomKeepsFocusAndClamps() {
        val v = Viewport(0f, 90f)
        val z = v.zoom(3f, 0.5f, 90f, 7f)
        assertEquals(30f, z.span, 0.001f)
        assertEquals(30f, z.start, 0.001f) // centre stays at 45
        val tiny = v.zoom(1000f, 0.5f, 90f, 7f)
        assertEquals(7f, tiny.span, 0.001f)
        val out = z.zoom(0.01f, 0.5f, 90f, 7f)
        assertEquals(90f, out.span, 0.001f); assertEquals(0f, out.start, 0.001f)
    }

    @Test fun viewportPanClampsToData() {
        val v = Viewport(10f, 30f)
        assertEquals(0f, v.panBy(-100f, 90f).start, 0f)
        assertEquals(60f, v.panBy(1000f, 90f).start, 0f)
    }

    @Test fun viewportSnapsToWholeDays() {
        val s = Viewport(12.4f, 29.6f).snapped(90f, 1f)
        assertEquals(12f, s.start, 0f); assertEquals(30f, s.span, 0f)
        val late = Viewport(59.7f, 30.4f).snapped(90f, 1f)
        assertTrue(late.end <= 90f + 1e-3f)
        assertEquals(60f, late.start, 0f)
    }

    @Test fun latestWindowShowsTheEnd() {
        val v = Viewport.latest(90f, 30f)
        assertEquals(60f, v.start, 0f); assertEquals(30f, v.span, 0f)
        assertEquals(10f, Viewport.latest(10f, 30f).span, 0f)
    }

    @Test fun calendarLevels() {
        assertEquals(0, levelOf(100f, 1000f)); assertEquals(1, levelOf(400f, 1000f)); assertEquals(2, levelOf(600f, 1000f))
        assertEquals(3, levelOf(999f, 1000f)); assertEquals(4, levelOf(1000f, 1000f)); assertEquals(0, levelOf(5f, 0f))
    }

    @Test fun routeProjectionStaysInsideAndKeepsAspect() {
        val pts = listOf(GeoPoint(52.0, 13.0), GeoPoint(52.01, 13.0), GeoPoint(52.01, 13.02))
        val xy = projectRoute(pts, 400f, 200f, 10f)
        assertEquals(6, xy.size)
        assertTrue(xy.indices.all { i -> if (i % 2 == 0) xy[i] in 10f..390f else xy[i] in 10f..190f })
        // north is up: higher latitude -> smaller y
        assertTrue(xy[3] < xy[1])
        assertEquals(0, projectRoute(listOf(GeoPoint(1.0, 1.0)), 100f, 100f, 5f).size)
    }
}
