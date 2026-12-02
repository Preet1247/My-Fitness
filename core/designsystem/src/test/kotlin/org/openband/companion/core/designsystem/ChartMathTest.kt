package org.openband.companion.core.designsystem

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartMathTest {
    @Test fun niceScaleSnapsToTidySteps() {
        val s = niceScale(0f, 8_730f, 5, includeZero = true)
        assertEquals(0f, s.min, 0f)
        assertEquals(10_000f, s.max, 0f)
        assertEquals(listOf(0f, 5_000f, 10_000f), s.ticks)
        assertTrue(s.ticks.zipWithNext().all { (a, b) -> b > a })
    }

    @Test fun niceScaleHandlesFlatData() {
        val s = niceScale(60f, 60f)
        assertTrue(s.min < 60f && s.max > 60f)
    }

    @Test fun niceScaleCoversData() {
        val s = niceScale(47f, 133f, 5)
        assertTrue(s.min <= 47f && s.max >= 133f)
    }

    @Test fun axisNumberIsCompact() {
        assertEquals("12k", axisNumber(12_000f))
        assertEquals("2.5k", axisNumber(2_500f))
        assertEquals("80", axisNumber(80f))
    }
}
