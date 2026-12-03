package org.openband.companion.feature.analytics

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.openband.companion.core.database.DemoDataGenerator
import org.openband.companion.core.database.UserProfile
import org.openband.companion.core.designsystem.CustomRangePickerBody
import org.openband.companion.core.designsystem.OpenBandTheme
import org.openband.companion.feature.health.DateRange
import org.openband.companion.feature.health.Environment
import org.openband.companion.feature.health.InMemoryHealthRepository
import org.openband.companion.feature.health.Metric
import org.openband.companion.feature.health.PeriodSelection
import org.openband.companion.feature.health.QuickRange
import org.openband.companion.feature.health.detailUi
import org.openband.companion.feature.health.ui.MetricDetailContent
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Light and dark phone screenshots of the chart and analytics screens, demo data (fixed clock, UTC).
 * `./gradlew :feature:analytics:recordRoborazziDebug` writes the PNGs to docs/screenshots/charts/{light,dark};
 * a normal `test` run only composes the screens (smoke test).
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-420dpi")
class ChartScreenshotTest(private val dark: Boolean) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "dark={0}")
        fun params(): List<Boolean> = listOf(false, true)

        private val NOW = ZonedDateTime.of(2026, 12, 2, 18, 30, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()
        private val env = Environment(ZoneOffset.UTC) { NOW }
        private val profile = UserProfile(heightCm = 175, weightKg = 72, age = 34)
        private val repo = InMemoryHealthRepository(DemoDataGenerator.generate(NOW, ZoneOffset.UTC, days = 90), profile)
        private val today = env.today()
        private fun <T> get(f: Flow<T>): T = runBlocking { f.first() }
        private fun detail(m: Metric, q: QuickRange) = get(detailUi(m, PeriodSelection.quick(q, today), repo, env))
    }

    @get:Rule val rule = createComposeRule()

    @Before fun locale() = Locale.setDefault(Locale.US)

    private fun shoot(name: String, content: @Composable () -> Unit) {
        rule.setContent { OpenBandTheme(darkTheme = dark) { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { content() } } }
        rule.mainClock.advanceTimeBy(2_000)
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("../../docs/screenshots/charts/${if (dark) "dark" else "light"}/$name.png")
    }

    private fun detailShot(name: String, m: Metric, q: QuickRange, selected: Int? = null) {
        val ui = detail(m, q)
        shoot(name) { MetricDetailContent(m, ui, {}, {}, {}, {}, initialSelectedBar = selected, onQuick = {}, onCustom = { _, _ -> }, today = today) }
    }

    @Test fun steps30d() = detailShot("steps_30d", Metric.STEPS, QuickRange.LAST_30, selected = 24)
    @Test fun heartRate7dCompare() = detailShot("heart_rate_7d_with_comparison", Metric.HEART_RATE, QuickRange.LAST_7)
    @Test fun sleep30dStages() = detailShot("sleep_30d_stages", Metric.SLEEP, QuickRange.LAST_30)

    @Test fun workoutStats() {
        val rows = get(repo.workoutsWithHr())
        val ui = workoutStats(rows, WorkoutFilter(), null, env.context(profile))
        shoot("workout_stats") { WorkoutStatsScreen(ui, WorkoutFilter(), today, ui.sports.map { it.sport }, {}, { _, _ -> }, {}) }
    }

    @Test fun personalRecords() {
        val ui = get(recordsFlow(repo, env))
        shoot("personal_records") { PersonalRecordsScreen(ui, {}) }
    }

    @Test fun activityCalendar() {
        val ui = get(calendarFlow(repo, env, 3))
        shoot("activity_calendar") { ActivityCalendarScreen(ui, 3, {}, {}, initialSelected = today.minusDays(5)) }
    }

    @Test fun customRangePicker() = shoot("custom_range_picker") {
        Box(Modifier.padding(top = 24.dp)) {
            CustomRangePickerBody(today.minusDays(20), today.minusDays(9), today, { _, _ -> })
        }
    }
}
