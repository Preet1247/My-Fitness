package org.openband.companion

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.catch
import org.openband.companion.core.designsystem.OpenBandTheme
import org.openband.companion.core.privacy.prefs.ThemeMode

class MainActivity : ComponentActivity() {
    /** The splash screen stays up until the saved theme is known, so the app never flashes the wrong theme. */
    private var themeLoaded by mutableStateOf(false)

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        splash.setKeepOnScreenCondition { !themeLoaded }
        val container = (application as OpenBandApp).container
        val themeFlow = container.userPreferences.themeMode.catch { emit(ThemeMode.SYSTEM) }
        setContent {
            val mode by themeFlow.collectAsStateWithLifecycle(initialValue = null)
            val systemDark = isSystemInDarkTheme()
            val dark = when (mode ?: ThemeMode.SYSTEM) {
                ThemeMode.SYSTEM -> systemDark
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            if (mode != null) themeLoaded = true
            // Bar icon colours follow the in-app theme, not only the system one.
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(Color.argb(0xe6, 0xFF, 0xFF, 0xFF), Color.argb(0x80, 0x1b, 0x1b, 0x1b)) { dark },
                )
                onDispose {}
            }
            val widthClass = calculateWindowSizeClass(this).widthSizeClass
            OpenBandTheme(darkTheme = dark) { OpenBandRoot(container, widthClass) }
        }
    }

    override fun onResume() {
        super.onResume()
        (application as OpenBandApp).container.refreshBluetooth()
    }
}
