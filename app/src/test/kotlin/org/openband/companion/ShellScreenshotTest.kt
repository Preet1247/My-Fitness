package org.openband.companion

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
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
import org.openband.companion.core.database.DemoDataSet
import org.openband.companion.core.database.UserProfile
import org.openband.companion.core.designsystem.OpenBandTheme
import org.openband.companion.core.privacy.BluetoothStatus
import org.openband.companion.core.privacy.DatabaseStatus
import org.openband.companion.core.privacy.PrivacyStatus
import org.openband.companion.core.privacy.prefs.GraphPreferences
import org.openband.companion.core.privacy.prefs.GraphRange
import org.openband.companion.core.privacy.prefs.ThemeMode
import org.openband.companion.feature.dashboard.AutoBackupState
import org.openband.companion.feature.dashboard.BackupStatusUi
import org.openband.companion.feature.dashboard.PermissionKind
import org.openband.companion.feature.dashboard.PermissionUi
import org.openband.companion.feature.dashboard.PrivacyCentreScreen
import org.openband.companion.feature.dashboard.PrivacyCentreUi
import org.openband.companion.feature.dashboard.RecordCount
import org.openband.companion.feature.dashboard.RecordKind
import org.openband.companion.feature.dashboard.privacyPillText
import org.openband.companion.feature.health.Environment
import org.openband.companion.feature.health.InMemoryHealthRepository
import org.openband.companion.feature.health.dashboard.ConnectionState
import org.openband.companion.feature.health.dashboard.DashboardCard
import org.openband.companion.feature.health.dashboard.DashboardLayout
import org.openband.companion.feature.health.dashboard.DeviceOverviewUi
import org.openband.companion.feature.health.dashboard.dashboardUi
import org.openband.companion.feature.health.ui.HealthScreen
import org.openband.companion.feature.settings.MeScreen
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Screenshots of the Health tab (demo data and empty database), the Me tab and the privacy centre, in light and dark,
 * on a 411x914dp phone (docs/screenshots/{light,dark}), a 360x640dp small phone (small/), a 1280x800dp tablet in
 * landscape with the navigation rail (tablet/) and at font scale 1.5 (fontscale/).
 * Run `./gradlew :app:recordRoborazziOfflineDebug` to (re)write the PNGs; a normal `test` run only composes the screens.
 */
@OptIn(androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi::class)
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h914dp-420dpi")
class ShellScreenshotTest(private val dark: Boolean) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "dark={0}")
        fun params(): List<Boolean> = listOf(false, true)

        private val NOW = ZonedDateTime.of(2026, 12, 2, 18, 30, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()
        private val env = Environment(ZoneOffset.UTC) { NOW }
        private val profile = UserProfile(nickname = "Sam", heightCm = 175, weightKg = 72, age = 34)
        private val demoRepo = InMemoryHealthRepository(DemoDataGenerator.generate(NOW, ZoneOffset.UTC), profile)
        private val emptyRepo = InMemoryHealthRepository(DemoDataSet(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList()), profile, demo = false)
        private fun <T> get(f: kotlinx.coroutines.flow.Flow<T>): T = runBlocking { f.first() }

        private val demoUi = get(dashboardUi(demoRepo, env))
        private val emptyUi = get(dashboardUi(emptyRepo, env))

        private val connectedDevice = DeviceOverviewUi(
            name = "Demo band", model = null, connection = ConnectionState.CONNECTED, batteryPercent = null,
            lastSyncMs = NOW - 42 * 60_000L, firmwareVersion = null, paired = true,
        )
        private val noDevice = DeviceOverviewUi()
        private val graphs = GraphPreferences(GraphRange.WEEK, true)

        private val privacyUi = PrivacyCentreUi(
            status = PrivacyStatus(bluetooth = BluetoothStatus.READY, database = DatabaseStatus.ENCRYPTED),
            databaseSizeBytes = 1_245_184,
            recordCounts = listOf(
                RecordCount(RecordKind.STEPS, 8_640), RecordCount(RecordKind.HEART_RATE, 43_200), RecordCount(RecordKind.SPO2, 96),
                RecordCount(RecordKind.STRESS, 1_440), RecordCount(RecordKind.SLEEP, 30), RecordCount(RecordKind.WORKOUTS, 10), RecordCount(RecordKind.DEVICES, 0),
            ),
            demoRecordCount = 53_416,
            permissions = listOf(PermissionUi(PermissionKind.NEARBY_DEVICES, true), PermissionUi(PermissionKind.NOTIFICATIONS, false)),
            storagePath = "/data/user/0/org.openband.companion/databases",
            backup = BackupStatusUi(lastManualMs = NOW - 3 * 86_400_000L, lastAutoMs = null, autoEnabled = false, autoState = AutoBackupState.NEVER),
        )
    }

    @get:Rule val rule = createComposeRule()

    @Before fun locale() = Locale.setDefault(Locale.US)

    private val themeDir get() = if (dark) "dark" else "light"

    /** [folder] is "" for the phone set, otherwise e.g. "small". */
    private fun shoot(folder: String, name: String, qualifiers: String? = null, fontScale: Float = 1f, content: @Composable () -> Unit) {
        if (qualifiers != null) RuntimeEnvironment.setQualifiers(qualifiers)
        RuntimeEnvironment.setFontScale(fontScale)
        rule.setContent {
            OpenBandTheme(darkTheme = dark) { Box(Modifier.fillMaxSize()) { content() } }
        }
        rule.mainClock.advanceTimeBy(2_000)
        rule.waitForIdle()
        val path = if (folder.isEmpty()) "$themeDir/$name.png" else "$folder/$themeDir/$name.png"
        rule.onRoot().captureRoboImage("../docs/screenshots/$path")
    }

    @Composable private fun Health(ui: org.openband.companion.feature.health.dashboard.DashboardUi, device: DeviceOverviewUi, columns: Int = 2, layout: DashboardLayout = DashboardLayout.DEFAULT, edit: Boolean = false) {
        HealthScreen(ui, layout, device, privacyPillText(PrivacyStatus()), columns = columns, zone = ZoneOffset.UTC, initialEditing = edit)
    }

    @Composable private fun Me() = MeScreen(profile, true, if (dark) ThemeMode.DARK else ThemeMode.SYSTEM, graphs)

    private fun wideSize(w: Int, h: Int) = WindowSizeClass.calculateFromSize(DpSize(w.dp, h.dp))

    // ---- phone 411x914 ----
    @Test fun phoneHealth() = shoot("", "health") { Health(demoUi, connectedDevice) }
    @Test fun phoneHealthEmpty() = shoot("", "health_empty") { Health(emptyUi, noDevice) }
    @Test fun phoneHealthEdit() = shoot("", "health_edit") { Health(demoUi, connectedDevice, layout = DashboardLayout.DEFAULT.toggle(DashboardCard.SPO2).move(DashboardCard.SLEEP, -2), edit = true) }
    @Test fun phoneMe() = shoot("", "me_tab") { Me() }
    @Test fun phonePrivacy() = shoot("", "privacy") { PrivacyCentreScreen(privacyUi, {}) }

    // ---- small phone 360x640 ----
    private val small = "w360dp-h640dp-420dpi"
    @Test fun smallHealth() = shoot("small", "health", small) { Health(demoUi, connectedDevice) }
    @Test fun smallHealthEmpty() = shoot("small", "health_empty", small) { Health(emptyUi, noDevice) }
    @Test fun smallMe() = shoot("small", "me_tab", small) { Me() }
    @Test fun smallPrivacy() = shoot("small", "privacy", small) { PrivacyCentreScreen(privacyUi, {}) }

    // ---- tablet landscape 1280x800 (navigation rail + centred content) ----
    private val tablet = "w1280dp-h800dp-land-xhdpi"
    private fun tabletShot(name: String, tab: Tab, content: @Composable () -> Unit) = shoot("tablet", name, tablet) {
        val size = wideSize(1280, 800)
        AppFrame(size.widthSizeClass, tab.ordinal, {}, showNavigation = true) { m ->
            CenteredContent(if (tab == Tab.Health) DashboardMaxWidth else ContentMaxWidth, m) { content() }
        }
    }
    @Test fun tabletHealth() = tabletShot("health", Tab.Health) { Health(demoUi, connectedDevice, columns = dashboardColumns(WindowWidthSizeClass.Expanded)) }
    @Test fun tabletHealthEmpty() = tabletShot("health_empty", Tab.Health) { Health(emptyUi, noDevice, columns = dashboardColumns(WindowWidthSizeClass.Expanded)) }
    @Test fun tabletMe() = tabletShot("me_tab", Tab.Me) { Me() }
    @Test fun tabletPrivacy() = shoot("tablet", "privacy", tablet) {
        AppFrame(WindowWidthSizeClass.Expanded, 3, {}, showNavigation = false) { m -> CenteredContent(ContentMaxWidth, m) { PrivacyCentreScreen(privacyUi, {}) } }
    }

    // ---- font scale 1.5 ----
    @Test fun fontScaleHealth() = shoot("fontscale", "health", fontScale = 1.5f) { Health(demoUi, connectedDevice) }
    @Test fun fontScaleHealthEmpty() = shoot("fontscale", "health_empty", fontScale = 1.5f) { Health(emptyUi, noDevice) }
    @Test fun fontScaleMe() = shoot("fontscale", "me_tab", fontScale = 1.5f) { Me() }
    @Test fun fontScalePrivacy() = shoot("fontscale", "privacy", fontScale = 1.5f) { PrivacyCentreScreen(privacyUi, {}) }
}
