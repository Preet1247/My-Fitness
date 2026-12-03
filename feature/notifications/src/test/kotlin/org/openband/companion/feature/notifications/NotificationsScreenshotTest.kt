package org.openband.companion.feature.notifications

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import java.util.Locale
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.openband.companion.core.designsystem.OpenBandTheme
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** `./gradlew :feature:notifications:recordRoborazziDebug` writes PNGs to docs/screenshots/devices. Synthetic app list. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h2600dp-420dpi")
class NotificationsScreenshotTest(private val dark: Boolean) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "dark={0}")
        fun params(): List<Boolean> = listOf(false, true)
    }

    @get:Rule val rule = createComposeRule()
    @Before fun fixLocale() = Locale.setDefault(Locale.US)

    private fun shoot(name: String, ui: NotificationsUi) {
        rule.mainClock.autoAdvance = false
        rule.setContent { OpenBandTheme(darkTheme = dark) { Box(Modifier.fillMaxSize()) { NotificationSettingsScreen(ui, NotificationActions(), onBack = {}) } } }
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("../../docs/screenshots/devices/${name}_${if (dark) "dark" else "light"}.png")
    }

    private val apps = listOf(
        AppRow("com.example.chat", "Chat", true),
        AppRow("com.example.mail", "Mail", true),
        AppRow("com.example.calendar", "Calendar", false),
        AppRow("com.example.shop", "Shop", false),
    )

    @Test fun settingsEnabled() = shoot(
        "notifications_settings",
        NotificationsUi(
            listenerEnabled = true, bandStatus = "Connected (read-only)",
            settings = NotificationSettings(
                quietHours = QuietHours(true, 22 * 60, 7 * 60), muteKeywords = listOf("promo", "sale"), callAlerts = true, vibration = VibrationPattern.DOUBLE,
            ),
            apps = apps, counts = NotificationStats.Counts(seen = 12, wouldForward = 4, ignored = 8), callPermissionGranted = true,
        ),
    )

    @Test fun settingsListenerOff() = shoot(
        "notifications_listener_off",
        NotificationsUi(false, "No band connected", NotificationSettings(), emptyList(), NotificationStats.Counts(), callPermissionGranted = false),
    )
}
