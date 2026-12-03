package org.openband.companion.feature.health

import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.openband.companion.core.database.DemoDataGenerator
import org.openband.companion.core.database.DemoDataSet
import org.openband.companion.core.designsystem.TrendDirection

class RangeShapingTest {
    private val zone = ZoneOffset.UTC
    private val now = ZonedDateTime.of(2026, 12, 2, 18, 30, 0, 0, zone).toInstant().toEpochMilli()
    private val env = Environment(zone) { now }
    private val repo = InMemoryHealthRepository(DemoDataGenerator.generate(now, zone, days = 90))
    private val empty = InMemoryHealthRepository(DemoDataSet(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList()))
    private val today = env.today()

    @Before fun locale() = Locale.setDefault(Locale.US)

    private fun ui(metric: Metric, q: QuickRange, r: HealthRepository = repo, custom: DateRange? = null) =
        runBlocking { detailUi(metric, PeriodSelection.quick(q, today, custom), r, env).first() }

    // ---- selection / ranges ----

    @Test fun quickRangesResolveToTheRightDays() {
        val s7 = PeriodSelection.quick(QuickRange.LAST_7, today)
        assertEquals(7, s7.range.dayCount); assertEquals(today, s7.range.endExclusive.minusDays(1))
        assertEquals(30, PeriodSelection.quick(QuickRange.LAST_30, today).range.dayCount)
        assertEquals(90, PeriodSelection.quick(QuickRange.LAST_90, today).range.dayCount)
        assertEquals(today, PeriodSelection.quick(QuickRange.TODAY, today).range.start)
        assertEquals(today.minusDays(1), PeriodSelection.quick(QuickRange.YESTERDAY, today).range.start)
        val c = PeriodSelection.quick(QuickRange.CUSTOM, today, DateRange(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 11)))
        assertEquals(10, c.range.dayCount); assertEquals(QuickRange.CUSTOM, c.quick(today))
        assertEquals(QuickRange.LAST_30, PeriodSelection.quick(QuickRange.LAST_30, today).quick(today))
        assertNull(PeriodSelection(Period.WEEK, today).quick(today))
    }

    @Test fun pagerStepsByRangeLength() {
        val s = PeriodSelection.quick(QuickRange.LAST_30, today)
        assertEquals(s.range.start.minusDays(30), s.shift(-1).range.start)
        assertEquals(30, s.shift(-1).range.dayCount)
        assertFalse(s.canGoNext(today))
        assertTrue(s.shift(-1).canGoNext(today))
        val c = PeriodSelection.quick(QuickRange.CUSTOM, today, DateRange(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 11)))
        assertEquals(LocalDate.of(2026, 10, 22), c.shift(-1).range.start)
        assertEquals(10, c.shift(-1).range.dayCount)
        // previous period of a 30 day range is the 30 days before it
        assertEquals(DateRange(s.range.start.minusDays(30), s.range.start), s.previousRange())
    }

    // ---- shaping ----

    @Test fun stepsRangeHasBarsGoalCompareTrendAndSections() {
        val u = ui(Metric.STEPS, QuickRange.LAST_30)
        val c = u.chart as ChartUi.Bars
        assertEquals(30, c.bars.size)
        assertTrue(c.bars.any { it.compareValue != null }) // previous 30 days exist in the 90 day demo set
        assertNotNull(u.trend)
        assertTrue(u.hasData)
        assertTrue(u.sections.any { it.title == "Daily activity distribution" })
        assertTrue(u.sections.any { it.title == "Weekly comparison" })
        val cal = u.sections.first { it.title == "Activity calendar" }.chart as ChartUi.Calendar
        assertEquals(30, cal.cells.size)
        assertEquals("Previous 30 days", u.compareLabel)
        assertTrue(u.demo)
    }

    @Test fun missingDaysAreNotZeroValues() {
        val u = ui(Metric.STEPS, QuickRange.LAST_90)
        val c = u.chart as ChartUi.Bars
        // days without samples have value 0 AND the tooltip says "No data" (never "0 steps")
        c.bars.filter { it.value == 0f }.forEach { assertEquals("No data", it.tooltipValue) }
        assertFalse(c.bars.any { it.tooltipValue.startsWith("0 ") })
    }

    @Test fun distanceIsLabelledEstimated() {
        val u = ui(Metric.DISTANCE, QuickRange.LAST_7)
        assertNotNull(u.estimateNote)
        assertTrue(u.estimateNote!!.contains("Estimated"))
        assertTrue((u.chart as ChartUi.Bars).bars.filter { it.value > 0 }.all { it.tooltipValue.contains("est.") })
        assertTrue(u.explainer.contains("estimated"))
    }

    @Test fun caloriesAreLabelledEstimated() {
        val u = ui(Metric.CALORIES, QuickRange.LAST_7)
        assertTrue(u.estimateNote!!.contains("Estimated"))
        assertTrue((u.chart as ChartUi.Bars).bars.filter { it.value > 0 }.all { it.tooltipValue.contains("est.") })
    }

    @Test fun heartRateRangeHasRestingTrendSection() {
        val u = ui(Metric.HEART_RATE, QuickRange.LAST_30)
        val line = u.chart as ChartUi.Line
        assertEquals(TooltipKind.DAILY, line.tooltipKind)
        assertTrue(line.points.isNotEmpty() && line.compare != null)
        val resting = u.sections.first { it.title.startsWith("Resting heart rate") }
        assertTrue(resting.title.contains("estimated"))
        assertNotNull(resting.trend)
        assertTrue(resting.note!!.contains("Estimated"))
        assertTrue(u.sections.any { it.chart is ChartUi.Ranges })
    }

    @Test fun sleepRangeHasDurationTrendAndStageDistribution() {
        val u = ui(Metric.SLEEP, QuickRange.LAST_30)
        val bars = u.chart as ChartUi.Bars
        assertEquals(30, bars.bars.size)
        assertEquals(480f, bars.goal!!, 0f)
        val stages = u.sections.single { it.title == "Sleep stages" }
        val sc = stages.chart as ChartUi.Bars
        assertTrue(sc.bars.any { it.segments?.size == 4 })
        val parts = stages.distribution!!.parts
        assertEquals(4, parts.size)
        assertEquals(1f, parts.sumOf { it.fraction.toDouble() }.toFloat(), 0.01f)
        assertTrue(parts.all { it.text.contains("%") })
    }

    @Test fun stackedSegmentsSumToTheBarValue() {
        val bars = (ui(Metric.SLEEP, QuickRange.LAST_30).sections.single { it.title == "Sleep stages" }.chart as ChartUi.Bars).bars
        bars.filter { it.value > 0 }.forEach { assertEquals(it.value, it.segments!!.sum(), 0.5f) }
    }

    @Test fun spo2AndStressRanges() {
        val s = ui(Metric.SPO2, QuickRange.LAST_30)
        assertTrue(s.hasData); assertEquals("%", s.headline.unit)
        val st = ui(Metric.STRESS, QuickRange.LAST_30)
        assertTrue(st.hasData); assertNotNull(st.distribution)
    }

    @Test fun metricWithoutDataGetsAReasonNotZeros() {
        for (m in Metric.entries) {
            val u = ui(m, QuickRange.LAST_30, empty)
            assertFalse("$m", u.hasData)
            assertNotNull("$m", u.emptyReason)
            assertEquals("--", u.headline.value)
        }
    }

    @Test fun todayAndYesterdayAreSingleDay() {
        val y = ui(Metric.STEPS, QuickRange.YESTERDAY)
        assertEquals(24, (y.chart as ChartUi.Bars).bars.size) // hourly bars for a single day
        assertEquals(today.minusDays(1), y.selection.range.start)
    }

    @Test fun customRangeShapes() {
        val r = DateRange(today.minusDays(20), today.minusDays(9))
        val u = ui(Metric.STEPS, QuickRange.CUSTOM, custom = r)
        assertEquals(11, (u.chart as ChartUi.Bars).bars.size)
        assertTrue(u.rangeLabel.contains("–"))
    }

    @Test fun trendDirectionMatchesData() {
        // steps this week vs previous: compute independently
        val sel = PeriodSelection.quick(QuickRange.LAST_7, today)
        val cur = runBlocking { repo.daily(Metric.STEPS, sel.range, zone).first() }.map { it.total.toDouble() }.average()
        val prev = runBlocking { repo.daily(Metric.STEPS, sel.previousRange(), zone).first() }.map { it.total.toDouble() }.average()
        val u = ui(Metric.STEPS, QuickRange.LAST_7)
        val expected = if (kotlin.math.abs(cur - prev) / prev < 0.005) TrendDirection.FLAT else if (cur > prev) TrendDirection.UP else TrendDirection.DOWN
        assertEquals(expected, u.trend!!.trend.direction)
        assertEquals((cur - prev) / prev * 100.0, u.trend!!.trend.percent!!, 1e-6)
    }

    @Test fun calendarPeriodsStillWork() {
        for (m in Metric.entries) for (p in listOf(Period.DAY, Period.WEEK, Period.MONTH)) {
            val u = runBlocking { detailUi(m, PeriodSelection(p, today), repo, env).first() }
            assertEquals("$m $p", m, u.metric)
        }
    }
}
