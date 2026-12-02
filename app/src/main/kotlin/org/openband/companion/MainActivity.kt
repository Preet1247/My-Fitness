package org.openband.companion

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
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
import org.openband.companion.core.privacy.PrivacyStatus
import org.openband.companion.feature.backup.BackupScreen
import org.openband.companion.feature.backup.BackupViewModel
import org.openband.companion.feature.dashboard.DashboardScreen
import org.openband.companion.feature.devices.DevicesScreen
import org.openband.companion.feature.devices.DevicesViewModel
import org.openband.companion.feature.settings.SettingsScreen
import org.openband.companion.feature.settings.SettingsViewModel
import org.openband.companion.ui.OpenBandTheme

private enum class Tab(val label: String, val icon: ImageVector) {
    Dashboard("Dashboard", Icons.Default.Home),
    Devices("Devices", Icons.Default.Search),
    Settings("Settings", Icons.Default.Settings),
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

@Composable
private fun OpenBandRoot(container: AppContainer) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var showBackup by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEachIndexed { i, tab ->
                    NavigationBarItem(
                        selected = selected == i,
                        onClick = { selected = i },
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { padding ->
        val modifier = Modifier.padding(padding)
        when (Tab.entries[selected]) {
            Tab.Dashboard -> {
                val status by container.privacyStatus.collectAsStateWithLifecycle(PrivacyStatus())
                DashboardScreen(status, modifier)
            }
            Tab.Devices -> {
                val vm: DevicesViewModel = viewModel(
                    factory = DevicesViewModel.factory(container.scanner, container.gattConnection, container.connectedDevice),
                )
                DevicesScreen(vm, onPermissionResult = container::refreshBluetooth, modifier = modifier)
            }
            Tab.Settings -> {
                val vm: SettingsViewModel = viewModel(
                    factory = SettingsViewModel.factory(
                        container.networkModeRepository,
                        vault = { container.vault },
                        networkSelectable = container.flavor.internetCapable,
                    ),
                )
                if (showBackup) {
                    BackHandler { showBackup = false }
                    val backupVm: BackupViewModel = viewModel(
                        factory = BackupViewModel.factory(LocalContext.current) { container.vault },
                    )
                    BackupScreen(backupVm, onBack = { showBackup = false }, modifier = modifier)
                } else {
                    SettingsScreen(vm, onOpenBackup = { showBackup = true }, modifier = modifier)
                }
            }
        }
    }
}
