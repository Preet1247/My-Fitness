package org.openband.companion

import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.openband.companion.core.privacy.PrivacyStatus

internal enum class Tab(@StringRes val label: Int, val icon: ImageVector) {
    Health(R.string.tab_health, Icons.Rounded.FavoriteBorder),
    Workout(R.string.tab_workout, Icons.Rounded.FitnessCenter),
    Device(R.string.tab_device, Icons.Rounded.Watch),
    Me(R.string.tab_me, Icons.Rounded.Person),
}

/** Widest the content column gets on large screens, so lines and cards stay readable. */
internal val ContentMaxWidth = 840.dp
internal val DashboardMaxWidth = 960.dp

/** Tile columns on the dashboard: 2 on phones, 3 on medium and 4 on expanded widths. */
internal fun dashboardColumns(width: WindowWidthSizeClass): Int = when (width) {
    WindowWidthSizeClass.Compact -> 2
    WindowWidthSizeClass.Medium -> 3
    else -> 4
}

/** True when the user turned animations off (Settings > Accessibility > Remove animations, or developer scale 0). */
@Composable
internal fun rememberAnimationsEnabled(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f }
}

private const val NAV_MS = 250

/**
 * One screen of the app: a bottom-level tab, plus the route stack depth and top route.
 * Equality drives AnimatedContent, so two identical destinations never animate.
 */
private data class Dest(val tab: Int, val route: String?, val depth: Int)

/**
 * Adaptive frame: bottom navigation bar on compact widths, navigation rail on medium and expanded widths.
 * The bar or rail is only shown while [showNavigation] (top-level destinations).
 */
@Composable
internal fun AppFrame(
    widthClass: WindowWidthSizeClass,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    showNavigation: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable (Modifier) -> Unit,
) {
    val navLabel = stringResource(R.string.nav_main_label)
    if (widthClass == WindowWidthSizeClass.Compact) {
        Scaffold(
            modifier = modifier,
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (showNavigation) {
                    NavigationBar(Modifier.semantics { contentDescription = navLabel }, containerColor = MaterialTheme.colorScheme.surface) {
                        Tab.entries.forEachIndexed { i, t ->
                            NavigationBarItem(
                                selected = selectedTab == i, onClick = { onSelectTab(i) },
                                icon = { Icon(t.icon, contentDescription = null) }, label = { Text(stringResource(t.label)) },
                                colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primaryContainer),
                            )
                        }
                    }
                }
            },
        ) { padding ->
            content(Modifier.padding(padding).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)))
        }
    } else {
        Row(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            if (showNavigation) {
                NavigationRail(Modifier.semantics { contentDescription = navLabel }, containerColor = MaterialTheme.colorScheme.surface) {
                    Spacer(Modifier.weight(1f))
                    Tab.entries.forEachIndexed { i, t ->
                        NavigationRailItem(
                            selected = selectedTab == i, onClick = { onSelectTab(i) },
                            icon = { Icon(t.icon, contentDescription = null) }, label = { Text(stringResource(t.label)) },
                            colors = NavigationRailItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primaryContainer),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                }
            }
            val sides = if (showNavigation) WindowInsetsSides.End + WindowInsetsSides.Bottom else WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
            content(Modifier.weight(1f).fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(sides)))
        }
    }
}

/** Keeps wide screens readable: content is centred and at most [maxWidth] wide. */
@Composable
internal fun CenteredContent(maxWidth: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = maxWidth).fillMaxSize()) { content() }
    }
}

/**
 * Root composable. Navigation is a small string-route back stack on top of the four tabs (no navigation library, to
 * keep the dependency list short). Tab and stack are saved across process death. Routes are handled in [RouteContent].
 */
@Composable
internal fun OpenBandRoot(container: AppContainer, widthClass: WindowWidthSizeClass) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var stack by rememberSaveable { mutableStateOf(ArrayList<String>()) }
    fun push(route: String) { stack = ArrayList(stack + route) }
    fun pop() { if (stack.isNotEmpty()) stack = ArrayList(stack.dropLast(1)) }
    // Back: close the top route first, then return to the first tab, and only then leave the app.
    BackHandler(enabled = stack.isNotEmpty()) { pop() }
    BackHandler(enabled = stack.isEmpty() && tab != 0) { tab = 0 }

    val status by container.privacyStatus.collectAsStateWithLifecycle(PrivacyStatus())
    val animate = rememberAnimationsEnabled()
    val dest = Dest(tab, stack.lastOrNull(), stack.size)

    AppFrame(widthClass, tab, { tab = it }, showNavigation = stack.isEmpty()) { frameModifier ->
        AnimatedContent(
            targetState = dest,
            modifier = frameModifier,
            transitionSpec = { navTransition(initialState, targetState, animate) },
            label = "navigation",
        ) { d ->
            val wide = if (d.route == null && d.tab == Tab.Health.ordinal) DashboardMaxWidth else ContentMaxWidth
            CenteredContent(wide) {
                if (d.route == null) {
                    TabContent(Tab.entries[d.tab], container, status, dashboardColumns(widthClass), Modifier, onTab = { tab = it }, push = ::push)
                } else {
                    RouteContent(d.route, container, status, Modifier, push = ::push, pop = ::pop)
                }
            }
        }
    }
}

/** Shared-axis (horizontal) for push/pop, fade-through between tabs. ~250 ms; none when animations are off. */
private fun navTransition(from: Dest, to: Dest, animate: Boolean): ContentTransform {
    if (!animate) return EnterTransition.None togetherWith ExitTransition.None
    val spec = tween<Float>(NAV_MS)
    val move = tween<IntOffset>(NAV_MS)
    return when {
        to.depth > from.depth ->
            (slideInHorizontally(move) { it / 10 } + fadeIn(spec)) togetherWith (slideOutHorizontally(move) { -it / 10 } + fadeOut(tween(NAV_MS / 2)))
        to.depth < from.depth ->
            (slideInHorizontally(move) { -it / 10 } + fadeIn(spec)) togetherWith (slideOutHorizontally(move) { it / 10 } + fadeOut(tween(NAV_MS / 2)))
        else -> fadeIn(tween(NAV_MS, delayMillis = NAV_MS / 5)) togetherWith fadeOut(tween(NAV_MS / 2))
    }
}
