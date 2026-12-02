package org.openband.companion.feature.health

import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.openband.companion.core.database.DemoDataGenerator
import org.openband.companion.core.database.DemoDataSet

class ShapingTest {
    private val zone = ZoneOffset.UTC
    private val now = ZonedDateTime.of(2026, 12, 2, 18, 30, 0, 0, zone).toInstant().toEpochMilli()
    private val env = Environment(zone) { now }
    private val set = DemoDataGenerator.generate(now, zone)
    private val repo = InMemoryHealthRepository(set)
    private val empty = InMemoryHealthRepository(DemoDataSet(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList()))

    @Before fun locale() = Locale.setDefault(Locale.US)

    private fun ui(metric: Metric, period: Period, r: HealthRepository = repo, anchor: LocalDate = env.today()) =
        runBlocking { detailUi(metric, PeriodSelection(period, anchor), r, env).first() }

    @Test fun periodRanges() {
        val d = LocalDate.of(2026, 12, 2) // Wednesday
        assertEquals(LocalDate.of(2026, 11, 30), PeriodSelection(Period.WEEK, d).range.start)
        assertEquals(7, PeriodSelection(Period.WEEK, d).range.dayCount)
        assertEquals(31, PeriodSelection(Period.MONTH, d).range.dayCount)
        assertEquals(365, PeriodSelection(Period.YEAR, d).range.dayCount)
        assertFalse(PeriodSelection(Period.DAY, d).canGoNext(d))
        assertTrue(PeriodSelection(Period.DAY, d.minusDays(1)).canGoNext(d))
    }

    @Test fun stepsDayHasHourlyBars() {
        val u = ui(Metric.STEPS, Period.DAY)
        val bars = (u.chart as ChartUi.Bars).bars
        assertEquals(24, bars.size)
        assertTrue(u.hasData)
        val total = set.steps.filter { it.timestampMs >= now - now % 86_400_000L }.sumOf { it.steps }
        assertEquals(formatInt(total), u.headline.value)
    }

    @Test fun stepsWeekHasSevenBarsAndGoal() {
        val c = ui(Metric.STEPS, Period.WEEK).chart as ChartUi.Bars
        assertEquals(7, c.bars.size)
        assertEquals(8000f, c.goal)
    }

    @Test fun monthAndYearBarCounts() {
        assertEquals(31, ((ui(Metric.STEPS, Period.MONTH).chart) as ChartUi.Bars).bars.size)
        assertEquals(12, ((ui(Metric.CALORIES, Period.YEAR).chart) as ChartUi.Bars).bars.size)
    }

    @Test fun heartRateDayLineAndWeekRanges() {
        val day = ui(Metric.HEART_RATE, Period.DAY)
        assertTrue((day.chart as ChartUi.Line).points.size > 100)
        assertTrue(day.distribution!!.parts.sumOf { it.fraction.toDouble() } in 0.99..1.01)
        val week = ui(Metric.HEART_RATE, Period.WEEK).chart as ChartUi.Ranges
        assertEquals(7, week.items.size)
        assertTrue(week.items.filter { it.hasData }.all { it.min <= it.max })
    }

    @Test fun restingHrUsesLowestReadings() {
        assertEquals(50, Shaping.restingHr(listOf(50, 50, 50, 90, 100, 120, 110, 95, 80, 85)))
        assertNull(Shaping.restingHr(listOf(60, 70)))
    }

    @Test fun sleepDayHypnogramAndScore() {
        val u = ui(Metric.SLEEP, Period.DAY)
        val h = u.chart as ChartUi.Hypnogram
        assertTrue(h.segments.isNotEmpty())
        assertTrue(h.segments.all { it.lane in 0..3 })
        assertTrue(u.headline.badge!!.startsWith("Score"))
        assertEquals(100, Shaping.sleepScore(480, 500, 90, 110, 20, 480).coerceAtMost(100))
        assertTrue(Shaping.sleepScore(240, 500, 10, 10, 200, 480) < 50)
    }

    @Test fun sleepWeekIsStacked() {
        val c = ui(Metric.SLEEP, Period.WEEK).chart as ChartUi.Stacked
        assertEquals(7, c.bars.size)
        assertEquals(4, c.bars.first().segments.size)
    }

    @Test fun stressDistributionSumsToOne() {
        val d = ui(Metric.STRESS, Period.DAY).distribution!!
        assertEquals(1.0, d.parts.sumOf { it.fraction.toDouble() }, 0.001)
    }

    @Test fun emptyDataIsFlaggedNotCrashing() {
        for (m in Metric.entries) for (p in Period.entries) {
            val u = ui(m, p, empty)
            assertFalse("$m $p", u.hasData)
        }
    }

    @Test fun todayCardsAndRings() {
        val t = runBlocking { todayUi(repo, env).first() }
        assertEquals(3, t.rings.size)
        assertEquals(7, t.cards.size)
        assertTrue(t.demo && t.hasAnyData)
        val none = runBlocking { todayUi(empty, env).first() }
        assertFalse(none.hasAnyData)
    }

    @Test fun workoutListGroupsByMonth() {
        val l = runBlocking { workoutListUi(repo, env).first() }
        assertTrue(l.groups.isNotEmpty())
        assertEquals(10, l.groups.sumOf { it.items.size })
        val d = runBlocking { workoutDetailUi(repo, env, 1).first() }!!
        assertTrue(d.tiles.any { it.label == "Duration" })
        assertNull(runBlocking { workoutDetailUi(repo, env, 999).first() })
    }

    @Test fun formatting() {
        assertEquals("7h 24m", formatDuration(444))
        assertEquals("45m", formatDuration(45))
        assertEquals("1:02:03", formatClock(3723))
    }
}
