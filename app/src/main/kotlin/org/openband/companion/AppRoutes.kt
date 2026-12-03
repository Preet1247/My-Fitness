package org.openband.companion

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.text.DateFormat
import java.util.Date
import org.openband.companion.core.privacy.PrivacyStatus
import org.openband.companion.feature.backup.BackupScreen
import org.openband.companion.feature.backup.BackupViewModel
import org.openband.companion.feature.dashboard.PrivacyCentreScreen
import org.openband.companion.feature.dashboard.privacyPillText
import org.openband.companion.feature.devices.BandSetting
import org.openband.companion.feature.devices.ComingSoonScreen
import org.openband.companion.feature.devices.DeviceHomeScreen
import org.openband.companion.feature.devices.DeviceHomeUi
import org.openband.companion.feature.devices.DevicesScreen
import org.openband.companion.feature.devices.DevicesViewModel
import org.openband.companion.feature.analytics.AnalyticsDestination
import org.openband.companion.feature.analytics.AnalyticsRoutes
import org.openband.companion.feature.health.Environment
import org.openband.companion.feature.health.Metric
import org.openband.companion.feature.health.MetricDetailViewModel
import org.openband.companion.feature.health.WorkoutViewModel
import org.openband.companion.feature.health.dashboard.DashboardViewModel
import org.openband.companion.feature.health.ui.DashboardActions
import org.openband.companion.feature.health.ui.HealthScreen
import org.openband.companion.feature.health.ui.MetricDetailScreen
import org.openband.companion.feature.health.ui.WorkoutDetailScreen
import org.openband.companion.feature.health.ui.WorkoutScreen
import org.openband.companion.feature.settings.AboutScreen
import org.openband.companion.feature.settings.DemoDataScreen
import org.openband.companion.feature.settings.DemoDataViewModel
import org.openband.companion.feature.settings.GoalsScreen
import org.openband.companion.feature.settings.MeActions
import org.openband.companion.feature.settings.MeScreen
import org.openband.companion.feature.settings.NOTIFICATIONS_ROUTE
import org.openband.companion.feature.notifications.NotificationsRoute
import org.openband.companion.feature.devices.DevicesFlow
import org.openband.companion.feature.devices.DevicesRoutes
import org.openband.companion.feature.settings.PreferencesViewModel
import org.openband.companion.feature.settings.ProfileEditScreen
import org.openband.companion.feature.settings.ProfileViewModel
import org.openband.companion.feature.settings.SettingsScreen
import org.openband.companion.feature.settings.SettingsViewModel

/** Content of one of the four top-level tabs. */
@Composable
internal fun TabContent(
    tab: Tab,
    container: AppContainer,
    status: PrivacyStatus,
    columns: Int,
    modifier: Modifier,
    onTab: (Int) -> Unit,
    push: (String) -> Unit,
) {
    when (tab) {
        Tab.Health -> {
            val vm: DashboardViewModel = viewModel(
                factory = DashboardViewModel.factory(container.healthRepository, container.dashboardLayoutStore, container.deviceOverview),
            )
            val ui by vm.ui.collectAsStateWithLifecycle()
            val layout by vm.layout.collectAsStateWithLifecycle()
            val device by vm.device.collectAsStateWithLifecycle()
            HealthScreen(
                ui, layout, device, offlineText = privacyPillText(status), modifier = modifier, columns = columns,
                actions = DashboardActions(
                    onOpenMetric = { push("metric:${it.name}") },
                    onOpenWorkouts = { onTab(Tab.Workout.ordinal) },
                    onOpenDevice = { onTab(Tab.Device.ordinal) },
                    onRefresh = container::requestSync,
                    onMoveCard = vm::move, onToggleCard = vm::toggle, onResetLayout = vm::reset,
                ),
            )
        }
        Tab.Workout -> {
            val vm: WorkoutViewModel = viewModel(factory = WorkoutViewModel.factory(container.healthRepository))
            val ui by vm.ui.collectAsStateWithLifecycle()
            WorkoutScreen(ui, onOpenWorkout = { push("workout:$it") }, modifier = modifier, onOpenHistory = { push(AnalyticsRoutes.WORKOUT_HISTORY) })
        }
        Tab.Device -> {
            val name by container.connectedDevice.collectAsStateWithLifecycle()
            DeviceHomeScreen(
                DeviceHomeUi(
                    name = name, connected = name != null, batteryPercent = status.batteryPercent,
                    lastSyncText = status.lastSyncMs?.let(::formatTime) ?: stringResource(R.string.device_never),
                    statusText = stringResource(if (name != null) R.string.device_connected else R.string.device_not_connected),
                ),
                onFindDevice = {}, onSyncNow = { container.requestSync() }, onOpenSetting = { push("band:${it.name}") }, onAddDevice = { push(DevicesRoutes.DEVICES) }, modifier = modifier,
            )
        }
        Tab.Me -> {
            val pvm: ProfileViewModel = viewModel(factory = ProfileViewModel.factory(container.profileRepository))
            val dvm: DemoDataViewModel = viewModel(factory = DemoDataViewModel.factory { container.demoStore })
            val prefs: PreferencesViewModel = viewModel(factory = PreferencesViewModel.factory(container.userPreferences))
            val profile by pvm.profile.collectAsStateWithLifecycle()
            val demo by dvm.hasDemo.collectAsStateWithLifecycle()
            val theme by prefs.themeMode.collectAsStateWithLifecycle()
            val graphs by prefs.graphPrefs.collectAsStateWithLifecycle()
            MeScreen(
                profile, demo, theme, graphs, modifier,
                MeActions(
                    onEditProfile = { push("profile") }, onEditGoals = { push("goals") },
                    onUnits = { u -> pvm.update { copy(units = u) } },
                    onTheme = prefs::setTheme, onGraphRange = prefs::setDefaultRange, onShowAverage = prefs::setShowAverage,
                    onNotifications = { push(NOTIFICATIONS_ROUTE) },
                    onPrivacy = { push("privacy") }, onBackup = { push("backup") }, onData = { push("data") },
                    onDemo = { push("demo") }, onAbout = { push("about") }, onAnalytics = { push(AnalyticsRoutes.HUB) },
                ),
            )
        }
    }
}

/**
 * Content of a pushed route. Routes: "metric:STEPS", "workout:12", "band:ALARMS", "adddevice", "privacy", "backup",
 * "data", "demo", "profile", "goals", "about" and [NOTIFICATIONS_ROUTE]. Add new routes as branches of the `when`.
 */
@Composable
internal fun RouteContent(
    route: String,
    container: AppContainer,
    status: PrivacyStatus,
    modifier: Modifier,
    push: (String) -> Unit,
    pop: () -> Unit,
) {
    when {
        AnalyticsRoutes.isAnalytics(route) -> AnalyticsDestination(
            route, container.healthRepository, Environment(), onNavigate = push, onBack = pop, modifier = modifier,
        )
        route.startsWith("metric:") -> {
            val metric = Metric.parse(route.removePrefix("metric:")) ?: Metric.STEPS
            val vm: MetricDetailViewModel = viewModel(key = route, factory = MetricDetailViewModel.factory(metric, container.healthRepository))
            MetricDetailScreen(vm, onBack = pop, modifier = modifier)
        }
        route.startsWith("workout:") -> {
            val id = route.removePrefix("workout:").toLongOrNull() ?: -1L
            val vm: WorkoutViewModel = viewModel(factory = WorkoutViewModel.factory(container.healthRepository))
            val detail by remember(vm, id) { vm.detail(id) }.collectAsStateWithLifecycle(null)
            WorkoutDetailScreen(detail, onBack = pop, modifier = modifier)
        }
        route.startsWith("band:") -> {
            val s = BandSetting.entries.firstOrNull { it.name == route.removePrefix("band:") } ?: BandSetting.NOTIFICATIONS
            ComingSoonScreen(s.title, s.icon, onBack = pop, modifier = modifier)
        }
        route == NOTIFICATIONS_ROUTE -> {
            val name by container.connectedDevice.collectAsStateWithLifecycle()
            NotificationsRoute(
                bandStatus = name?.let { stringResource(R.string.band_status_connected, it) } ?: stringResource(R.string.band_status_not_connected),
                onBack = pop, modifier = modifier,
            )
        }
        route == DevicesRoutes.DEVICES -> DevicesFlow(onPermissionResult = container::refreshBluetooth, onExit = pop, modifier = modifier, connectedDevice = container.connectedDevice)
        route == "adddevice" -> DevicesFlow(onPermissionResult = container::refreshBluetooth, onExit = pop, modifier = modifier, startAtAdd = true, connectedDevice = container.connectedDevice)
        route == "privacy" -> {
            val ui by container.privacyCentre.collectAsStateWithLifecycle(null)
            val context = LocalContext.current
            ui?.let {
                PrivacyCentreScreen(
                    it, onBack = pop, modifier = modifier,
                    onOpenAppSettings = {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                    },
                )
            }
        }
        route == "backup" -> {
            val backupVm: BackupViewModel = viewModel(factory = BackupViewModel.factory(LocalContext.current) { container.vault })
            Box(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
                BackupScreen(backupVm, onBack = pop)
            }
        }
        route == "data" -> {
            val vm: SettingsViewModel = viewModel(
                factory = SettingsViewModel.factory(container.networkModeRepository, vault = { container.vault }, networkSelectable = container.flavor.internetCapable),
            )
            SettingsScreen(vm, onOpenBackup = { push("backup") }, modifier = modifier, onBack = pop)
        }
        route == "demo" -> {
            val dvm: DemoDataViewModel = viewModel(factory = DemoDataViewModel.factory { container.demoStore })
            val demo by dvm.hasDemo.collectAsStateWithLifecycle()
            val busy by dvm.busy.collectAsStateWithLifecycle()
            val message by dvm.message.collectAsStateWithLifecycle()
            DemoDataScreen(demo, busy, message, onLoad = dvm::load, onRemove = dvm::remove, onBack = pop, modifier = modifier)
        }
        route == "profile" || route == "goals" -> {
            val pvm: ProfileViewModel = viewModel(factory = ProfileViewModel.factory(container.profileRepository))
            val profile by pvm.profile.collectAsStateWithLifecycle()
            if (route == "profile") ProfileEditScreen(profile, pvm::update, pop, modifier) else GoalsScreen(profile, pvm::update, pop, modifier)
        }
        route == "about" -> AboutScreen(BuildConfig.VERSION_NAME, onBack = pop, modifier = modifier)
        else -> pop()
    }
}

internal fun formatTime(ms: Long): String = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ms))
