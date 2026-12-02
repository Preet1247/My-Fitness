package org.openband.companion

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import org.openband.companion.core.bluetooth.BandScanner
import org.openband.companion.core.bluetooth.BluetoothAvailability
import org.openband.companion.core.bluetooth.GattConnection
import org.openband.companion.core.database.AppDatabase
import org.openband.companion.core.database.DataVault
import org.openband.companion.core.database.DemoDataStore
import org.openband.companion.core.database.ProfileRepository
import org.openband.companion.core.database.SecureDatabase
import org.openband.companion.core.privacy.BluetoothStatus
import org.openband.companion.core.privacy.DatabaseStatus
import org.openband.companion.core.privacy.NetworkModeRepository
import org.openband.companion.core.privacy.PrivacyLog
import org.openband.companion.core.privacy.PrivacyStatus
import org.openband.companion.core.privacy.PrivacyStatusProvider
import org.openband.companion.feature.health.HealthRepository
import org.openband.companion.feature.health.RoomHealthRepository

class AppContainer(private val context: Context) {
    val privacyLog = PrivacyLog()
    val networkModeRepository = NetworkModeRepository(context)
    val flavor = FlavorExtras(networkModeRepository, privacyLog)

    val scanner = BandScanner(context)
    val gattConnection = GattConnection(context)
    val bluetoothAvailability = BluetoothAvailability(context)

    /** Name of the band while a connection is open, else null. */
    val connectedDevice = MutableStateFlow<String?>(null)

    /** Opened lazily (Keystore + SQLCipher), only when data is exported or wiped. */
    val database: AppDatabase by lazy { SecureDatabase.get(context) }
    val vault: DataVault by lazy { DataVault(database) }
    val healthRepository: HealthRepository by lazy { RoomHealthRepository(database) }
    val profileRepository: ProfileRepository by lazy { ProfileRepository(database.settingDao()) }
    val demoStore: DemoDataStore by lazy { DemoDataStore(database) }

    private val bluetoothRefresh = MutableStateFlow(0)

    @OptIn(ExperimentalCoroutinesApi::class)
    private val bluetoothStatus: Flow<BluetoothStatus> =
        bluetoothRefresh.flatMapLatest { bluetoothAvailability.observe() }

    /** Re-reads Bluetooth state, e.g. after a permission dialog. */
    fun refreshBluetooth() { bluetoothRefresh.value++ }

    private val databaseStatus: Flow<DatabaseStatus> = flow {
        emit(
            try {
                SecureDatabase.get(context)
                DatabaseStatus.ENCRYPTED
            } catch (e: Exception) {
                DatabaseStatus.UNAVAILABLE
            },
        )
    }.flowOn(Dispatchers.IO)

    val privacyStatus: Flow<PrivacyStatus> = PrivacyStatusProvider(
        modeRepository = networkModeRepository,
        log = privacyLog,
        internetCapableBuild = flavor.internetCapable,
        bluetooth = bluetoothStatus,
        connectedDevice = connectedDevice,
        database = databaseStatus,
    ).status
}
