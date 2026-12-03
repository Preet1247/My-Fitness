package org.openband.companion.feature.devices

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.openband.companion.core.bluetooth.BandScanner
import org.openband.companion.core.bluetooth.GattConnection
import org.openband.companion.core.bluetooth.InspectionOutcome
import org.openband.companion.core.bluetooth.ScannedBand

/** How long one scan runs before it stops by itself (no continuous scanning). */
const val SCAN_TIMEOUT_SECONDS = 20

data class DevicesUiState(
    val scanning: Boolean = false,
    val secondsLeft: Int = 0,
    val bands: List<ScannedBand> = emptyList(),
    val message: String? = null,
    /** Addresses already saved as device profiles. */
    val savedAddresses: Set<String> = emptySet(),
    /** Address currently being inspected, if any. */
    val inspecting: String? = null,
    val inspectedAddress: String? = null,
    val inspection: InspectionOutcome? = null,
    /** Set right after a device was saved, so the UI can open its detail screen. */
    val addedDeviceId: String? = null,
    val companionSupported: Boolean = false,
)

/**
 * Scan results, saving device profiles, and the read-only "Inspect" action. No writes, no notifications.
 * [repository] and [onSeen] are optional so older wiring (without the device repository) keeps working.
 */
class DevicesViewModel(
    private val scanner: BandScanner,
    private val gatt: GattConnection,
    /** Shared with the privacy dashboard: name of the band while a connection is open. */
    private val connectedDevice: MutableStateFlow<String?>,
    private val repository: DeviceRepository? = null,
    private val onSeen: (String) -> Unit = {},
    companionSupported: Boolean = false,
    private val scanTimeoutSeconds: Int = SCAN_TIMEOUT_SECONDS,
) : ViewModel() {
    private val _state = MutableStateFlow(DevicesUiState(companionSupported = companionSupported))
    val state: StateFlow<DevicesUiState> = _state

    /** True when a repository exists, i.e. "Add" can save a profile. */
    val canSave: Boolean = repository != null

    private var scanJob: Job? = null
    private var timerJob: Job? = null

    init {
        repository?.let { repo ->
            viewModelScope.launch {
                runCatching { repo.allDevices.collect { list -> _state.update { it.copy(savedAddresses = list.map { d -> d.address }.toSet()) } } }
            }
        }
    }

    fun startScan() {
        if (scanJob?.isActive == true) return
        _state.update { it.copy(scanning = true, secondsLeft = scanTimeoutSeconds, bands = emptyList(), message = null, addedDeviceId = null) }
        scanJob = viewModelScope.launch {
            scanner.scan()
                .catch { e -> _state.update { it.copy(message = e.message ?: "Scan failed") } }
                .collect { list ->
                    list.forEach { onSeen(it.address) }
                    _state.update { it.copy(bands = list) }
                }
            finishScan()
        }
        timerJob = viewModelScope.launch {
            var left = scanTimeoutSeconds
            while (left > 0) {
                delay(1_000)
                left--
                _state.update { it.copy(secondsLeft = left) }
            }
            stopScan()
            _state.update { s ->
                if (s.bands.isEmpty() && s.message == null) s.copy(message = "No band found. Check the troubleshooting steps and try again.") else s
            }
        }
    }

    fun stopScan() {
        scanJob?.cancel(); scanJob = null
        timerJob?.cancel(); timerJob = null
        finishScan()
    }

    private fun finishScan() { _state.update { it.copy(scanning = false, secondsLeft = 0) } }

    /** Saves a profile for [band] (needs the repository). */
    fun add(band: ScannedBand) {
        val repo = repository ?: return
        stopScan()
        viewModelScope.launch {
            val d = repo.add(band.name, band.address)
            _state.update { it.copy(addedDeviceId = d.id) }
        }
    }

    /** Saves a profile for a band chosen in the system companion-device picker. */
    fun addFromPicker(name: String?, address: String) = add(ScannedBand(name, address, rssi = 0))

    fun consumeAdded() { _state.update { it.copy(addedDeviceId = null) } }

    fun inspect(band: ScannedBand) {
        if (_state.value.inspecting != null) return
        stopScan()
        _state.update { it.copy(inspecting = band.address, inspection = null, inspectedAddress = band.address) }
        viewModelScope.launch {
            connectedDevice.value = band.name ?: "Band"
            val outcome = try {
                gatt.inspect(band.address)
            } finally {
                connectedDevice.value = null
            }
            _state.update { it.copy(inspecting = null, inspection = outcome) }
        }
    }

    override fun onCleared() { scanJob?.cancel(); timerJob?.cancel() }

    companion object {
        fun factory(
            scanner: BandScanner,
            gatt: GattConnection,
            connectedDevice: MutableStateFlow<String?>,
            repository: DeviceRepository? = null,
            onSeen: (String) -> Unit = {},
            companionSupported: Boolean = false,
        ) = viewModelFactory { initializer { DevicesViewModel(scanner, gatt, connectedDevice, repository, onSeen, companionSupported) } }
    }
}
