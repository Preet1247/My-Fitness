package org.openband.companion

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.openband.companion.core.database.DemoDataGenerator
import org.openband.companion.core.database.UserProfile
import org.openband.companion.core.designsystem.OpenBandTheme
import org.openband.companion.core.privacy.BluetoothStatus
import org.openband.companion.core.privacy.DatabaseStatus
import org.openband.companion.core.privacy.PrivacyStatus
import org.openband.companion.feature.dashboard.PrivacyDashboardScreen
import org.openband.companion.feature.devices.DeviceHomeScreen
import org.openband.companion.feature.devices.DeviceHomeUi
import org.openband.companion.feature.health.Environment
import org.openband.companion.feature.health.InMemoryHealthRepository
import org.openband.companion.feature.health.Metric
import org.openband.companion.feature.health.Period
import org.openband.companion.feature.health.PeriodSelection
import org.openband.companion.feature.health.detailUi
import org.openband.companion.feature.health.todayUi
import org.openband.companion.feature.health.workoutDetailUi
import org.openband.companion.feature.health.workoutListUi
import org.openband.companion.feature.health.ui.HealthScreen
import org.openband.companion.feature.health.ui.MetricDetailContent
import org.openband.companion.feature.health.ui.WorkoutDetailScreen
import org.openband.companion.feature.health.ui.WorkoutScreen
import org.openband.companion.feature.settings.MeScreen
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the main screens with synthetic demo data (fixed clock, UTC) in light and dark themes at
 * 1080x2400 / 420 dpi. Run `./gradlew :app:recordRoborazziOfflineDebug` to (re)write the PNGs under docs/screenshots (light and dark folders).
 * In a normal `test` run the screens are still composed (smoke test) but no files are written.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-420dpi")
class ScreenshotTest(private val dark: Boolean) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "dark={0}")
        fun params(): List<Boolean> = listOf(false, true)

        private val NOW = ZonedDateTime.of(2026, 12, 2, 18, 30, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()
        private val env = Environment(ZoneOffset.UTC) { NOW }
        private val profile = UserProfile(nickname = "Alex", heightCm = 175, weightKg = 72, age = 34)
        private val repo = InMemoryHealthRepository(DemoDataGenerator.generate(NOW, ZoneOffset.UTC), profile)
        private fun <T> get(f: kotlinx.coroutines.flow.Flow<T>): T = runBlocking { f.first() }
        private fun detail(metric: Metric, period: Period) = get(detailUi(metric, PeriodSelection(period, env.today()), repo, env))
    }

    @get:Rule val rule = createComposeRule()

    @Before fun locale() = Locale.setDefault(Locale.US)

    private fun shoot(name: String, content: @Composable () -> Unit) {
        rule.setContent {
            OpenBandTheme(darkTheme = dark) { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { content() } }
        }
        rule.mainClock.advanceTimeBy(2_000)
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("../docs/screenshots/${if (dark) "dark" else "light"}/$name.png")
    }

    private fun detailShot(name: String, metric: Metric, period: Period, selected: Int? = null) {
        val ui = detail(metric, period)
        shoot(name) { MetricDetailContent(metric, ui, {}, {}, {}, {}, initialSelectedBar = selected) }
    }

    @Test fun health() { val ui = get(todayUi(repo, env)); shoot("health") { HealthScreen(ui, "Offline", "No band synced yet", {}, {}) } }
    @Test fun heartRateDay() = detailShot("heart_rate_day", Metric.HEART_RATE, Period.DAY, selected = 150)
    @Test fun heartRateWeek() = detailShot("heart_rate_week", Metric.HEART_RATE, Period.WEEK, selected = 3)
    @Test fun sleepDay() = detailShot("sleep_day", Metric.SLEEP, Period.DAY, selected = 12)
    @Test fun sleepWeek() = detailShot("sleep_week", Metric.SLEEP, Period.WEEK, selected = 4)
    @Test fun spo2Day() = detailShot("spo2_day", Metric.SPO2, Period.DAY, selected = 2)
    @Test fun stressDay() = detailShot("stress_day", Metric.STRESS, Period.DAY, selected = 24)
    @Test fun stepsWeek() = detailShot("steps_week", Metric.STEPS, Period.WEEK, selected = 5)
    @Test fun caloriesMonth() = detailShot("calories_month", Metric.CALORIES, Period.MONTH)

    @Test fun workoutTab() { val ui = get(workoutListUi(repo, env)); shoot("workout_tab") { WorkoutScreen(ui, {}) } }
    @Test fun workoutDetail() { val ui = get(workoutDetailUi(repo, env, 2)); shoot("workout_detail") { WorkoutDetailScreen(ui, {}) } }

    @Test fun deviceTab() = shoot("device_tab") {
        DeviceHomeScreen(DeviceHomeUi("Demo band", true, 78, "Today, 17:42", "Connected"), {}, {}, {}, {})
    }

    @Test fun deviceTabNotConnected() = shoot("device_tab_not_connected") {
        DeviceHomeScreen(DeviceHomeUi(null, false, null, "Never", "Not connected"), {}, {}, {}, {})
    }

    @Test fun meTab() = shoot("me_tab") { MeScreen(profile, true, {}, {}, {}, {}, {}, {}, {}, {}) }

    @Test fun privacy() = shoot("privacy") {
        PrivacyDashboardScreen(PrivacyStatus(bluetooth = BluetoothStatus.READY, database = DatabaseStatus.ENCRYPTED), {})
    }
}
