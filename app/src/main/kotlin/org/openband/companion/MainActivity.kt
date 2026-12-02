package org.openband.companion

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.text.DateFormat
import java.util.Date
import org.openband.companion.core.database.UnitSystem
import org.openband.companion.core.designsystem.OpenBandTheme
import org.openband.companion.core.privacy.PrivacyStatus
import org.openband.companion.feature.backup.BackupScreen
import org.openband.companion.feature.backup.BackupViewModel
import org.openband.companion.feature.dashboard.PrivacyDashboardScreen
import org.openband.companion.feature.dashboard.privacyPillText
import org.openband.companion.feature.devices.BandSetting
import org.openband.companion.feature.devices.ComingSoonScreen
import org.openband.companion.feature.devices.DeviceHomeScreen
import org.openband.companion.feature.devices.DeviceHomeUi
import org.openband.companion.feature.devices.DevicesScreen
import org.openband.companion.feature.devices.DevicesViewModel
import org.openband.companion.feature.health.HealthViewModel
import org.openband.companion.feature.health.Metric
import org.openband.companion.feature.health.MetricDetailViewModel
import org.openband.companion.feature.health.WorkoutViewModel
import org.openband.companion.feature.health.healthViewModelFactory
import org.openband.companion.feature.health.ui.HealthScreen
import org.openband.companion.feature.health.ui.MetricDetailScreen
import org.openband.companion.feature.health.ui.WorkoutDetailScreen
import org.openband.companion.feature.health.ui.WorkoutScreen
import org.openband.companion.feature.settings.AboutScreen
import org.openband.companion.feature.settings.DemoDataScreen
import org.openband.companion.feature.settings.DemoDataViewModel
import org.openband.companion.feature.settings.GoalsScreen
import org.openband.companion.feature.settings.MeScreen
import org.openband.companion.feature.settings.ProfileEditScreen
import org.openband.companion.feature.settings.ProfileViewModel
import org.openband.companion.feature.settings.SettingsScreen
import org.openband.companion.feature.settings.SettingsViewModel

private enum class Tab(val label: String, val icon: ImageVector) {
    Health("Health", Icons.Rounded.FavoriteBorder),
    Workout("Workout", Icons.Rounded.FitnessCenter),
    Device("Device", Icons.Rounded.Watch),
    Me("Me", Icons.Rounded.Person),
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as OpenBandApp).container
        setContent { OpenBandTheme { OpenBandRoot(container) } }
    }

    override fun onResume() {
        super.onResume()
        (application as OpenBandApp).container.refreshBluetooth()
    }
}

/**
 * Tiny back stack of string routes on top of the four tabs (no navigation library, to keep dependencies minimal):
 * "metric:STEPS", "workout:12", "band:ALARMS", "adddevice", "privacy", "backup", "data", "demo", "profile", "goals", "about".
 */
@Composable
private fun OpenBandRoot(container: AppContainer) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var stack by rememberSaveable { mutableStateOf(ArrayList<String>()) }
    fun push(route: String) { stack = ArrayList(stack + route) }
    fun pop() { if (stack.isNotEmpty()) stack = ArrayList(stack.dropLast(1)) }
    BackHandler(enabled = stack.isNotEmpty()) { pop() }

    val status by container.privacyStatus.collectAsStateWithLifecycle(PrivacyStatus())
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (stack.isEmpty()) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    Tab.entries.forEachIndexed { i, t ->
                        NavigationBarItem(
                            selected = tab == i,
                            onClick = { tab = i },
                            icon = { Icon(t.icon, contentDescription = null) },
                            label = { Text(t.label) },
                            colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primaryContainer),
                        )
                    }
                }
            }
        },
    ) { padding ->
        val modifier = Modifier.padding(padding)
        val route = stack.lastOrNull()
        if (route == null) {
            when (Tab.entries[tab]) {
                Tab.Health -> {
                    val vm: HealthViewModel = viewModel(factory = healthViewModelFactory(container.healthRepository))
                    val ui by vm.ui.collectAsStateWithLifecycle()
                    HealthScreen(
                        ui, offlineText = privacyPillText(status),
                        syncText = status.lastSyncMs?.let { "Last sync ${formatTime(it)}" } ?: "No band synced yet",
                        onOpenMetric = { push("metric:${it.name}") }, onOpenWorkouts = { tab = Tab.Workout.ordinal }, modifier = modifier,
                    )
                }
                Tab.Workout -> {
                    val vm: WorkoutViewModel = viewModel(factory = WorkoutViewModel.factory(container.healthRepository))
                    val ui by vm.ui.collectAsStateWithLifecycle()
                    WorkoutScreen(ui, onOpenWorkout = { push("workout:$it") }, modifier = modifier)
                }
                Tab.Device -> {
                    val name by container.connectedDevice.collectAsStateWithLifecycle()
                    DeviceHomeScreen(
                        DeviceHomeUi(
                            name = name, connected = name != null, batteryPercent = status.batteryPercent,
                            lastSyncText = status.lastSyncMs?.let(::formatTime) ?: "Never",
                            statusText = if (name != null) "Connected" else "Not connected",
                        ),
                        onFindDevice = {}, onSyncNow = {}, onOpenSetting = { push("band:${it.name}") }, onAddDevice = { push("adddevice") }, modifier = modifier,
                    )
                }
                Tab.Me -> {
                    val pvm: ProfileViewModel = viewModel(factory = ProfileViewModel.factory(container.profileRepository))
                    val dvm: DemoDataViewModel = viewModel(factory = DemoDataViewModel.factory { container.demoStore })
                    val profile by pvm.profile.collectAsStateWithLifecycle()
                    val demo by dvm.hasDemo.collectAsStateWithLifecycle()
                    MeScreen(
                        profile, demo,
                        onEditProfile = { push("profile") }, onEditGoals = { push("goals") },
                        onUnits = { u: UnitSystem -> pvm.update { copy(units = u) } },
                        onPrivacy = { push("privacy") }, onBackup = { push("backup") }, onData = { push("data") },
                        onDemo = { push("demo") }, onAbout = { push("about") }, modifier = modifier,
                    )
                }
            }
            return@Scaffold
        }
        when {
            route.startsWith("metric:") -> {
                val metric = Metric.parse(route.removePrefix("metric:")) ?: Metric.STEPS
                val vm: MetricDetailViewModel = viewModel(key = route, factory = MetricDetailViewModel.factory(metric, container.healthRepository))
                MetricDetailScreen(vm, onBack = ::pop, modifier = modifier)
            }
            route.startsWith("workout:") -> {
                val id = route.removePrefix("workout:").toLongOrNull() ?: -1L
                val vm: WorkoutViewModel = viewModel(factory = WorkoutViewModel.factory(container.healthRepository))
                val detail by androidx.compose.runtime.remember(vm, id) { vm.detail(id) }.collectAsStateWithLifecycle(null)
                WorkoutDetailScreen(detail, onBack = ::pop, modifier = modifier)
            }
            route.startsWith("band:") -> {
                val s = BandSetting.entries.firstOrNull { it.name == route.removePrefix("band:") } ?: BandSetting.NOTIFICATIONS
                ComingSoonScreen(s.title, s.icon, onBack = ::pop, modifier = modifier)
            }
            route == "adddevice" -> {
                val vm: DevicesViewModel = viewModel(factory = DevicesViewModel.factory(container.scanner, container.gattConnection, container.connectedDevice))
                DevicesScreen(vm, onPermissionResult = container::refreshBluetooth, modifier = modifier, onBack = ::pop)
            }
            route == "privacy" -> PrivacyDashboardScreen(status, onBack = ::pop, modifier = modifier)
            route == "backup" -> {
                val backupVm: BackupViewModel = viewModel(factory = BackupViewModel.factory(LocalContext.current) { container.vault })
                Box(modifier.background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
                    BackupScreen(backupVm, onBack = ::pop)
                }
            }
            route == "data" -> {
                val vm: SettingsViewModel = viewModel(
                    factory = SettingsViewModel.factory(container.networkModeRepository, vault = { container.vault }, networkSelectable = container.flavor.internetCapable),
                )
                SettingsScreen(vm, onOpenBackup = { push("backup") }, modifier = modifier, onBack = ::pop)
            }
            route == "demo" -> {
                val dvm: DemoDataViewModel = viewModel(factory = DemoDataViewModel.factory { container.demoStore })
                val demo by dvm.hasDemo.collectAsStateWithLifecycle()
                val busy by dvm.busy.collectAsStateWithLifecycle()
                val message by dvm.message.collectAsStateWithLifecycle()
                DemoDataScreen(demo, busy, message, onLoad = dvm::load, onRemove = dvm::remove, onBack = ::pop, modifier = modifier)
            }
            route == "profile" || route == "goals" -> {
                val pvm: ProfileViewModel = viewModel(factory = ProfileViewModel.factory(container.profileRepository))
                val profile by pvm.profile.collectAsStateWithLifecycle()
                if (route == "profile") ProfileEditScreen(profile, pvm::update, ::pop, modifier) else GoalsScreen(profile, pvm::update, ::pop, modifier)
            }
            route == "about" -> AboutScreen(BuildConfig.VERSION_NAME, onBack = ::pop, modifier = modifier)
            else -> pop()
        }
    }
}

private fun formatTime(ms: Long): String = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ms))
