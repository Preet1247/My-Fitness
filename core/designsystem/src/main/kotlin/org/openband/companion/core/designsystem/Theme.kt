package org.openband.companion.core.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** OpenBand's own metric palette. Light and dark variants; dynamic colour is deliberately not used. */
@Immutable
data class HealthColors(
    val heart: Color,
    val sleep: Color,
    val spo2: Color,
    val stress: Color,
    val steps: Color,
    val calories: Color,
    val activeMinutes: Color,
    val workout: Color,
    val stageAwake: Color,
    val stageRem: Color,
    val stageLight: Color,
    val stageDeep: Color,
    val stressRelaxed: Color,
    val stressNormal: Color,
    val stressMedium: Color,
    val stressHigh: Color,
    val success: Color,
    val warning: Color,
)

private val LightHealth = HealthColors(
    heart = Color(0xFFE8574D),
    sleep = Color(0xFF5B5FC7),
    spo2 = Color(0xFF1E9BE0),
    stress = Color(0xFFF0A020),
    steps = Color(0xFF2FA85A),
    calories = Color(0xFFF2762E),
    activeMinutes = Color(0xFF12B5A5),
    workout = Color(0xFF7A5AF0),
    stageAwake = Color(0xFFF2A65A),
    stageRem = Color(0xFFA48BE8),
    stageLight = Color(0xFF7C86DE),
    stageDeep = Color(0xFF3B3FA8),
    stressRelaxed = Color(0xFF3DB89A),
    stressNormal = Color(0xFF8CC152),
    stressMedium = Color(0xFFF0A020),
    stressHigh = Color(0xFFE5604F),
    success = Color(0xFF2FA85A),
    warning = Color(0xFFD9822B),
)

private val DarkHealth = HealthColors(
    heart = Color(0xFFFF7A70),
    sleep = Color(0xFF8E94F2),
    spo2 = Color(0xFF53BDF5),
    stress = Color(0xFFFFBE4D),
    steps = Color(0xFF58D183),
    calories = Color(0xFFFF9457),
    activeMinutes = Color(0xFF3DD9C8),
    workout = Color(0xFFA68CFF),
    stageAwake = Color(0xFFFFB878),
    stageRem = Color(0xFFBBA5F5),
    stageLight = Color(0xFF8E98EA),
    stageDeep = Color(0xFF5659D6),
    stressRelaxed = Color(0xFF55D3B3),
    stressNormal = Color(0xFFA5D86A),
    stressMedium = Color(0xFFFFBE4D),
    stressHigh = Color(0xFFFF7F6E),
    success = Color(0xFF58D183),
    warning = Color(0xFFFFB067),
)

val LocalHealthColors = staticCompositionLocalOf { LightHealth }

/** Metric colours for the current theme: `MaterialTheme.health.heart` etc. */
val MaterialTheme.health: HealthColors
    @Composable @ReadOnlyComposable get() = LocalHealthColors.current

private val LightScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF00796B),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCFEFE9),
    onPrimaryContainer = Color(0xFF00352E),
    secondary = Color(0xFF4A635E),
    secondaryContainer = Color(0xFFDDEBE7),
    onSecondaryContainer = Color(0xFF16302B),
    tertiary = Color(0xFFE8574D),
    background = Color(0xFFF2F6F5),
    onBackground = Color(0xFF10201E),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF10201E),
    surfaceVariant = Color(0xFFE3ECEA),
    onSurfaceVariant = Color(0xFF51635F),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7FAF9),
    surfaceContainer = Color(0xFFEDF3F2),
    surfaceContainerHigh = Color(0xFFE5EEEC),
    outline = Color(0xFF8A9C98),
    outlineVariant = Color(0xFFD3DFDC),
    error = Color(0xFFBA2B22),
)

private val DarkScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFF4FD6C2),
    onPrimary = Color(0xFF00382F),
    primaryContainer = Color(0xFF0B4F46),
    onPrimaryContainer = Color(0xFFBCF3EA),
    secondary = Color(0xFFB1CCC5),
    secondaryContainer = Color(0xFF2B403B),
    onSecondaryContainer = Color(0xFFD5EAE4),
    tertiary = Color(0xFFFF7A70),
    background = Color(0xFF0B1211),
    onBackground = Color(0xFFE3EEEB),
    surface = Color(0xFF141E1D),
    onSurface = Color(0xFFE3EEEB),
    surfaceVariant = Color(0xFF26352F),
    onSurfaceVariant = Color(0xFF9FB3AE),
    surfaceContainerLowest = Color(0xFF0B1211),
    surfaceContainerLow = Color(0xFF111A19),
    surfaceContainer = Color(0xFF182322),
    surfaceContainerHigh = Color(0xFF202D2B),
    outline = Color(0xFF6C7F7A),
    outlineVariant = Color(0xFF2C3B38),
    error = Color(0xFFFFB4AB),
)

private const val TNUM = "tnum"

private fun TextStyle.tab(weight: FontWeight? = null, size: Float? = null, tracking: Float? = null) = copy(
    fontFeatureSettings = TNUM,
    fontWeight = weight ?: fontWeight,
    fontSize = size?.sp ?: fontSize,
    letterSpacing = tracking?.sp ?: letterSpacing,
)

/** Typography with tabular figures everywhere, so numbers do not jitter when values change. */
private fun openBandTypography(): Typography {
    val d = Typography()
    return d.copy(
        displayLarge = d.displayLarge.tab(FontWeight.SemiBold, 56f),
        displayMedium = d.displayMedium.tab(FontWeight.SemiBold, 44f),
        displaySmall = d.displaySmall.tab(FontWeight.SemiBold, 36f),
        headlineLarge = d.headlineLarge.tab(FontWeight.SemiBold),
        headlineMedium = d.headlineMedium.tab(FontWeight.SemiBold),
        headlineSmall = d.headlineSmall.tab(FontWeight.SemiBold),
        titleLarge = d.titleLarge.tab(FontWeight.SemiBold),
        titleMedium = d.titleMedium.tab(FontWeight.SemiBold),
        titleSmall = d.titleSmall.tab(FontWeight.SemiBold),
        bodyLarge = d.bodyLarge.tab(),
        bodyMedium = d.bodyMedium.tab(),
        bodySmall = d.bodySmall.tab(),
        labelLarge = d.labelLarge.tab(FontWeight.SemiBold),
        labelMedium = d.labelMedium.tab(FontWeight.Medium),
        labelSmall = d.labelSmall.tab(FontWeight.Medium),
    )
}

private val OpenBandShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun OpenBandTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalHealthColors provides if (darkTheme) DarkHealth else LightHealth) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkScheme else LightScheme,
            typography = openBandTypography(),
            shapes = OpenBandShapes,
            content = content,
        )
    }
}
