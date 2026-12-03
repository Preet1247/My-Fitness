package org.openband.companion.feature.analytics

import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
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
import org.openband.companion.core.database.SportType
import org.openband.companion.core.database.UnitSystem
import org.openband.companion.core.designsystem.TrendDirection
import org.openband.companion.feature.health.DataSource
import org.openband.companion.feature.health.DateRange
import org.openband.companion.feature.health.DayAgg
import org.openband.companion.feature.health.DayValue
import org.openband.companion.feature.health.Environment
import org.openband.companion.feature.health.InMemoryHealthRepository
import org.openband.companion.feature.health.Metric
import org.openband.companion.feature.health.SleepNight
import org.openband.companion.feature.health.SleepSegmentRow
import org.openband.companion.core.database.SleepStage
import org.openband.companion.feature.health.TimedValue
import org.openband.companion.feature.health.WorkoutRow

class AnalyticsLogicTest {
    private val zone = ZoneOffset.UTC
    private val now = ZonedDateTime.of(2026, 12, 2, 18, 30, 0, 0, zone).toInstant().toEpochMilli()
    private val env = Environment(zone) { now }
    private val today = env.today()

    @Before fun locale() = Locale.setDefault(Locale.US)

    private fun d(offset: Int) = today.minusDays(offset.toLong())
    private fun range(days: Int) = DateRange(today.minusDays(days - 1L), today.plusDays(1))
    private fun w(id: Long, type: SportType, daysAgo: Int, minutes: Int, meters: Int?, kcal: Int? = null, hr: Int? = null, demo: Boolean = false): WorkoutRow {
        val start = d(daysAgo).atTime(7, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        return WorkoutRow(id, type, start, start + minutes * 60_000L, kcal, meters, hr, demo)
    }

    // ---------------- goals & streaks ----------------

    @Test fun streaksAndPercent() {
        // goal 100; met on days 9,8,7 ago, missed 6, met 5,4 ago, no data 3, met 2,1,0 ago
        val v = mapOf(9 to 120.0, 8 to 100.0, 7 to 130.0, 6 to 50.0, 5 to 100.0, 4 to 110.0, 2 to 105.0, 1 to 200.0, 0 to 100.0).mapKeys { d(it.key) }
        val s = Goals.stats(v, 100.0, range(10), today)
        assertEquals(9, s.daysTracked)
        assertEquals(8, s.daysMet)
        assertEquals(88, s.percentMet)
        assertEquals(3, s.longestStreak)
        assertEquals(3, s.currentStreak) // today, yesterday, 2 ago; day 3 has no data and breaks it
    }

    @Test fun currentStreakCountsFromYesterdayWhenTodayNotMetYet() {
        val v = mapOf(3 to 100.0, 2 to 100.0, 1 to 100.0, 0 to 20.0).mapKeys { d(it.key) }
        val s = Goals.stats(v, 100.0, range(7), today)
        assertEquals(3, s.currentStreak)
        assertEquals(3, s.longestStreak)
        assertEquals(d(3), s.longestStart); assertEquals(d(1), s.longestEnd)
    }

    @Test fun noDataGivesNullPercentAndZeroStreaks() {
        val s = Goals.stats(emptyMap(), 100.0, range(30), today)
        assertNull(s.percentMet); assertEquals(0, s.currentStreak); assertEquals(0, s.longestStreak); assertEquals(0, s.daysTracked)
    }

    @Test fun futureDaysAreIgnored() {
        val v = mapOf(today to 100.0, today.plusDays(1) to 500.0)
        val s = Goals.stats(v, 100.0, DateRange(today.minusDays(2), today.plusDays(5)), today)
        assertEquals(1, s.daysTracked); assertEquals(1, s.longestStreak)
    }

    // ---------------- personal records ----------------

    @Test fun recordsPickBestDayNightWorkoutAndPacePerSport() {
        val steps = listOf(DayAgg(d(3), 8_000, 1, 40, 5.0, 100), DayAgg(d(2), 15_432, 1, 40, 5.0, 100), DayAgg(d(1), 9_000, 1, 40, 5.0, 100))
        fun night(daysAgo: Int, hours: Int): SleepNight {
            val end = d(daysAgo).atTime(7, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
            val start = end - hours * 3_600_000L
            return SleepNight(start, end, listOf(SleepSegmentRow(start, end, SleepStage.LIGHT)))
        }
        val nights = listOf(night(3, 6), night(2, 9), night(1, 7))
        val resting = listOf(DayValue(d(5), 58.0, 100), DayValue(d(4), 52.0, 100), DayValue(d(3), 55.0, 100))
        val workouts = listOf(
            w(1, SportType.RUNNING, 10, 30, 5000), w(2, SportType.RUNNING, 4, 28, 5000), // 5:36/km is faster than 6:00
            w(3, SportType.CYCLING, 6, 60, 20_000), w(4, SportType.CYCLING, 2, 50, 20_000), // 24 km/h faster than 20
            w(5, SportType.YOGA, 1, 75, null),
        )
        val r = Records.compute(steps, nights, resting, workouts, zone, UnitSystem.METRIC, demo = false)
        fun rec(title: String, sport: SportType? = null) = r.single { it.title == title && it.sport == sport }
        assertEquals("15,432 steps", rec("Most steps in a day").value); assertEquals(d(2), rec("Most steps in a day").date)
        assertEquals("9h", rec("Longest sleep").value); assertEquals(d(2), rec("Longest sleep").date)
        assertEquals("52 bpm", rec("Lowest resting heart rate").value); assertEquals(d(4), rec("Lowest resting heart rate").date)
        assertEquals("1:15:00", rec("Longest workout", SportType.YOGA).value)
        assertEquals(d(4), rec("Fastest average pace", SportType.RUNNING).date)
        assertEquals("5:36 /km", rec("Fastest average pace", SportType.RUNNING).value)
        assertEquals(d(2), rec("Highest average speed", SportType.CYCLING).date)
        assertEquals("24.0 km/h", rec("Highest average speed", SportType.CYCLING).value)
        // yoga has no distance: no pace record
        assertTrue(r.none { it.sport == SportType.YOGA && it.title.contains("pace") })
    }

    @Test fun recordsAreAbsentWithoutData() {
        assertTrue(Records.compute(emptyList(), emptyList(), emptyList(), emptyList(), zone, UnitSystem.METRIC, false).isEmpty())
    }

    @Test fun tinyDistancesProduceNoPace() {
        val r = Records.compute(emptyList(), emptyList(), emptyList(), listOf(w(1, SportType.RUNNING, 1, 5, 120)), zone, UnitSystem.METRIC, false)
        assertTrue(r.none { it.title.contains("pace") })
    }

    @Test fun demoRecordsAreOnlyUsedWhenThereIsNoRealData() {
        val demoRepo = InMemoryHealthRepository(DemoDataGenerator.generate(now, zone, days = 30))
        val ui = runBlocking { recordsFlow(demoRepo, env).first() }
        assertTrue(ui.items.isNotEmpty()); assertTrue(ui.demo)
        assertTrue(ui.items.all { it.demo })
        val none = InMemoryHealthRepository(DemoDataGenerator.generate(now, zone, days = 30), demo = false)
        // rows flagged real (demo = false): demo source yields nothing, real source yields records, shown unflagged
        val real = runBlocking { recordsFlow(none, env).first() }
        assertFalse(real.demo); assertTrue(real.items.isNotEmpty())
    }

    // ---------------- workout statistics ----------------

    @Test fun perSportStatistics() {
        val rows = listOf(
            w(1, SportType.RUNNING, 3, 30, 5000, 300, 150), w(2, SportType.RUNNING, 2, 60, 10_000, 600, 160), w(3, SportType.YOGA, 1, 45, null, 100),
        )
        val s = WorkoutStats.bySport(rows)
        assertEquals(SportType.RUNNING, s[0].sport) // most workouts first
        val run = s[0]
        assertEquals(2, run.count); assertEquals(90 * 60L, run.totalSec); assertEquals(45 * 60L, run.avgSec)
        assertEquals(15_000L, run.totalMeters); assertEquals(7_500L, run.avgMeters); assertEquals(155, run.avgHr); assertEquals(900, run.kcal)
        assertEquals(360.0, run.avgPerf!!, 0.01) // both 6:00 /km
        val yoga = s[1]
        assertNull(yoga.avgMeters); assertNull(yoga.avgHr); assertNull(yoga.avgPerf)
    }

    @Test fun filterBySportAndDate() {
        val rows = listOf(w(1, SportType.RUNNING, 40, 30, 5000), w(2, SportType.RUNNING, 5, 30, 5000), w(3, SportType.YOGA, 4, 30, null, demo = true))
        assertEquals(listOf(2L, 3L), WorkoutFilter(from = d(10), toInclusive = today).apply(rows, zone).map { it.id })
        assertEquals(listOf(1L, 2L), WorkoutFilter(sports = setOf(SportType.RUNNING)).apply(rows, zone).map { it.id })
        assertEquals(listOf(3L), WorkoutFilter(source = DataSource.DEMO).apply(rows, zone).map { it.id })
        assertEquals(listOf(1L, 2L), WorkoutFilter(source = DataSource.REAL).apply(rows, zone).map { it.id })
    }

    @Test fun personalBestsPerSport() {
        val rows = listOf(w(1, SportType.RUNNING, 9, 30, 5000, 300), w(2, SportType.RUNNING, 3, 50, 9000, 520), w(3, SportType.RUNNING, 1, 20, 4000, 200))
        val b = WorkoutStats.bests(rows, SportType.RUNNING, zone, UnitSystem.METRIC).associateBy { it.title }
        assertEquals("50:00", b["Longest workout"]!!.value); assertEquals(d(3), b["Longest workout"]!!.date)
        assertEquals("9.00 km", b["Longest distance"]!!.value)
        assertEquals(d(1), b["Fastest average pace"]!!.date) // 20 min / 4 km = 5:00
        assertEquals("5:00 /km", b["Fastest average pace"]!!.value)
        assertEquals("520 kcal", b["Most calories"]!!.value)
        assertTrue(WorkoutStats.bests(rows, SportType.SWIMMING, zone, UnitSystem.METRIC).isEmpty())
    }

    @Test fun durationTrendComparesWindows() {
        val rows = listOf(w(1, SportType.RUNNING, 40, 30, null), w(2, SportType.RUNNING, 10, 45, null)) // prev window avg 30, current 45
        val t = WorkoutStats.durationTrend(rows, today, zone)!!
        assertEquals(TrendDirection.UP, t.direction); assertEquals(50.0, t.percent!!, 1e-6)
        assertNull(WorkoutStats.durationTrend(listOf(w(1, SportType.RUNNING, 10, 45, null)), today, zone))
    }

    @Test fun swimmingPaceIsPer100m() {
        val sw = w(1, SportType.SWIMMING, 1, 20, 1000)
        assertEquals(PerfKind.PACE_PER_100M, WorkoutMath.kindOf(SportType.SWIMMING))
        assertEquals(120.0, WorkoutMath.perf(sw)!!, 0.01)
        assertEquals("2:00 /100 m", WorkoutMath.perfText(PerfKind.PACE_PER_100M, 120.0, UnitSystem.METRIC))
    }

    @Test fun workoutStatsUiHandlesNoDistanceAndEmpty() {
        val ctx = env.context(org.openband.companion.core.database.UserProfile())
        val yoga = listOf(w(1, SportType.YOGA, 3, 40, null), w(2, SportType.YOGA, 1, 50, null))
        val ui = workoutStats(yoga, WorkoutFilter(), null, ctx)
        assertEquals(SportType.YOGA, ui.selected)
        assertNull(ui.perf); assertNotNull(ui.perfUnavailable)
        assertNull(ui.hr) // no heart-rate samples -> no HR chart, never zeros
        assertEquals(2, ui.durationBars.size)
        val empty = workoutStats(emptyList(), WorkoutFilter(), null, ctx)
        assertTrue(empty.sports.isEmpty())
    }

    // ---------------- search ----------------

    @Test fun searchByThresholdsAndSource() {
        val days = listOf(DayAgg(d(2), 12_000, 1, 40, 5.0, 10), DayAgg(d(1), 4_000, 1, 40, 5.0, 10), DayAgg(d(0), 9_000, 1, 40, 5.0, 10))
        val hits = Search.filterDaily(days, SearchField.STEPS_TOTAL, 8_000.0, null, demo = false)
        assertEquals(listOf(d(0), d(2)), hits.map { it.date }) // newest first
        assertEquals("9,000 steps", hits[0].text)
        assertEquals(1, Search.filterDaily(days, SearchField.STEPS_TOTAL, 5_000.0, 10_000.0, false).size)
        val hrDays = listOf(DayAgg(d(1), 0, 48, 150, 70.4, 10))
        assertEquals("150 bpm", Search.filterDaily(hrDays, SearchField.HR_MAX, 140.0, null, false).single().text)
        assertTrue(Search.filterDaily(hrDays, SearchField.HR_MIN, 50.0, null, false).isEmpty())
        val sleep = Search.filterSleep(mapOf(d(1) to 430, d(2) to 300), 6 * 60.0, null, demo = true)
        assertEquals(1, sleep.size); assertEquals("7h 10m", sleep[0].text); assertTrue(sleep[0].demo)
    }

    @Test fun searchFlowTagsDemoAndFiltersSourceAndDates() {
        val repo = InMemoryHealthRepository(DemoDataGenerator.generate(now, zone, days = 30))
        fun run(source: DataSource, min: String = "") = runBlocking {
            searchFlow(repo, env, SearchState(SearchField.STEPS_TOTAL, org.openband.companion.feature.health.PeriodSelection(org.openband.companion.feature.health.Period.RANGE, today, 30), min, "", source)).first()
        }
        val all = run(DataSource.ALL)
        assertTrue(all.hits.isNotEmpty()); assertTrue(all.hits.all { it.demo }); assertNotNull(all.note)
        assertTrue(run(DataSource.REAL).hits.isEmpty())
        val big = run(DataSource.DEMO, min = "10000")
        assertTrue(big.hits.all { it.value >= 10_000 })
        assertTrue(big.hits.size < all.hits.size)
        // sleep thresholds are typed in hours
        val sleep = runBlocking { searchFlow(repo, env, SearchState(SearchField.SLEEP_MINUTES, org.openband.companion.feature.health.PeriodSelection(org.openband.companion.feature.health.Period.RANGE, today, 30), "7", "", DataSource.ALL)).first() }
        assertTrue(sleep.hits.all { it.value >= 420 })
    }

    // ---------------- export ----------------

    private fun export(route: Boolean): WorkoutExport {
        val wo = w(7, SportType.RUNNING, 2, 30, 5000, 320, demo = true)
        val hr = listOf(TimedValue(wo.startMs, 120), TimedValue(wo.startMs + 60_000, 150))
        val rt = if (route) listOf(RoutePoint(wo.startMs, 52.5200, 13.4050, 34.0), RoutePoint(wo.startMs + 60_000, 52.5210, 13.4060)) else emptyList()
        return WorkoutExport(wo, hr, rt)
    }

    @Test fun csvHasSummaryAndRows() {
        val csv = WorkoutExporter.csv(export(false))
        val lines = csv.lines()
        assertTrue(lines[0].startsWith("# OpenBand"))
        assertTrue(csv.contains("# sport,Running")); assertTrue(csv.contains("# duration_s,1800")); assertTrue(csv.contains("# demo_data,true")); assertTrue(csv.contains("# avg_heart_rate_bpm,135"))
        val header = lines.indexOfFirst { it.startsWith("time_utc") }
        assertEquals("time_utc,elapsed_s,heart_rate_bpm,latitude,longitude,altitude_m", lines[header])
        assertTrue(lines[header + 1].contains(",0,120,,,"))
        assertTrue(lines[header + 2].contains(",60,150,,,"))
    }

    @Test fun csvWithRouteMergesTimes() {
        val csv = WorkoutExporter.csv(export(true))
        assertTrue(csv.contains(",0,120,52.520000,13.405000,34.0"))
    }

    @Test fun jsonIsValidShapedAndEscaped() {
        val j = WorkoutExporter.json(export(true))
        assertTrue(j.contains("\"sport\": \"Running\"")); assertTrue(j.contains("\"durationSeconds\": 1800")); assertTrue(j.contains("\"bpm\":150")); assertTrue(j.contains("\"lat\":52.520000"))
        assertEquals(j.count { it == '{' }, j.count { it == '}' })
        assertEquals(j.count { it == '[' }, j.count { it == ']' })
        val noHr = WorkoutExporter.json(WorkoutExport(export(false).workout, emptyList(), emptyList()))
        assertTrue(noHr.contains("\"heartRate\": []")); assertTrue(noHr.contains("\"route\": []"))
    }

    @Test fun gpxAndTcxAreWellFormedXmlAndOnlyWithRoute() {
        assertNull(WorkoutExporter.gpx(export(false))); assertNull(WorkoutExporter.tcx(export(false)))
        val e = export(true)
        for (xml in listOf(WorkoutExporter.gpx(e)!!, WorkoutExporter.tcx(e)!!)) {
            val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(xml.byteInputStream())
            assertNotNull(doc.documentElement)
        }
        val gpx = WorkoutExporter.gpx(e)!!
        assertTrue(gpx.contains("<trkpt lat=\"52.520000\" lon=\"13.405000\">")); assertTrue(gpx.contains("<ele>34.0</ele>")); assertTrue(gpx.contains("<gpxtpx:hr>120</gpxtpx:hr>"))
        assertTrue(WorkoutExporter.tcx(e)!!.contains("<HeartRateBpm><Value>150</Value></HeartRateBpm>"))
    }

    @Test fun availableFormatsDependOnRoute() {
        assertEquals(listOf(ExportFormat.CSV, ExportFormat.JSON), WorkoutExporter.available(export(false)))
        assertEquals(ExportFormat.entries, WorkoutExporter.available(export(true)))
        assertEquals("openband-workout-running-${today.minusDays(2).toString().replace("-", "")}-0700.csv", WorkoutExporter.fileName(export(false), ExportFormat.CSV))
    }

    @Test fun noRouteSourceHidesRoutes() {
        val ui = runBlocking {
            workoutDetailPlusFlow(InMemoryHealthRepository(DemoDataGenerator.generate(now, zone, days = 30)), env, NoRouteSource, 1).first()
        }!!
        assertTrue(ui.route.isEmpty())
        assertEquals(listOf(ExportFormat.CSV, ExportFormat.JSON), ui.exports)
    }

    // ---------------- summaries & hub ----------------

    @Test fun summariesAreBuiltPerPeriodWithTrends() {
        val repo = InMemoryHealthRepository(DemoDataGenerator.generate(now, zone, days = 60))
        for (k in SummaryKind.entries) {
            val s = runBlocking { summaryFlow(repo, env, k, today).first() }
            assertFalse(k.name, s.isEmpty)
            assertTrue(s.items.any { it.label == "Steps" })
            assertTrue(s.items.filter { it.label == "Distance" || it.label == "Calories" }.all { it.estimated })
        }
        val week = runBlocking { summaryFlow(repo, env, SummaryKind.WEEK, today).first() }
        assertNotNull(week.items.first { it.label == "Steps" }.trend)
    }

    @Test fun emptyRepositoryHidesAllMetricsWithReasons() {
        val empty = InMemoryHealthRepository(org.openband.companion.core.database.DemoDataSet(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList()))
        val hub = runBlocking { hubFlow(empty, env, SummaryKind.WEEK, today).first() }
        assertTrue(hub.summary.isEmpty)
        assertTrue(hub.metrics.none { it.available })
        assertTrue(hub.metrics.all { !it.reason.isNullOrBlank() })
        val full = runBlocking { hubFlow(InMemoryHealthRepository(DemoDataGenerator.generate(now, zone, days = 30)), env, SummaryKind.WEEK, today).first() }
        assertTrue(full.metrics.all { it.available }); assertTrue(full.hasWorkouts)
    }

    @Test fun goalHistoryAndCalendarFromDemoData() {
        val repo = InMemoryHealthRepository(DemoDataGenerator.generate(now, zone, days = 90))
        val g = runBlocking { goalHistoryFlow(repo, env, 90).first() }
        assertTrue(g.cards.map { it.title }.containsAll(listOf("Daily steps", "Sleep", "Calories (estimated)")))
        g.cards.forEach { c -> assertNotNull(c.stats!!.percentMet); assertTrue(c.bars.size == 90) }
        val c = runBlocking { calendarFlow(repo, env, 3).first() }
        assertTrue(c.hasData); assertTrue(c.cells.any { it.value == null } || c.cells.all { it.value != null })
        assertEquals(today, c.cells.last().date)
        assertEquals(Metric.entries.size, runBlocking { metricEntries(repo).first() }.size)
    }

    @Test fun routeAndRouteHelpers() {
        assertEquals(42L, AnalyticsRoutes.workoutIdOf(AnalyticsRoutes.workout(42)))
        assertNull(AnalyticsRoutes.workoutIdOf("analytics:records"))
        assertTrue(AnalyticsRoutes.isAnalytics(AnalyticsRoutes.HUB)); assertTrue(AnalyticsRoutes.isAnalytics(AnalyticsRoutes.SEARCH)); assertFalse(AnalyticsRoutes.isAnalytics("metric:STEPS"))
        assertEquals("metric:DISTANCE", AnalyticsRoutes.metric(Metric.DISTANCE))
        assertTrue(LocalDate.now().year > 2000)
    }
}
