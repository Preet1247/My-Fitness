package org.openband.companion.feature.devices

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.openband.companion.core.bluetooth.BandScanner
import org.openband.companion.core.bluetooth.GattConnection
import org.openband.companion.core.bluetooth.InspectionOutcome
import org.openband.companion.core.bluetooth.ScannedBand

data class DevicesUiState(
    val scanning: Boolean = false,
    val bands: List<ScannedBand> = emptyList(),
    val message: String? = null,
    /** Address currently being inspected, if any. */
    val inspecting: String? = null,
    val inspectedAddress: String? = null,
    val inspection: InspectionOutcome? = null,
)

/** Scan results and the read-only "Inspect" action. No writes, no notifications. */
class DevicesViewModel(
    private val scanner: BandScanner,
    private val gatt: GattConnection,
    /** Shared with the privacy dashboard: name of the band while a connection is open. */
    private val connectedDevice: MutableStateFlow<String?>,
) : ViewModel() {
    private val _state = MutableStateFlow(DevicesUiState())
    val state: StateFlow<DevicesUiState> = _state

    private var scanJob: Job? = null

    fun startScan() {
        if (scanJob?.isActive == true) return
        _state.update { it.copy(scanning = true, bands = emptyList(), message = null) }
        scanJob = viewModelScope.launch {
            scanner.scan()
                .catch { e -> _state.update { it.copy(message = e.message ?: "Scan failed") } }
                .collect { list -> _state.update { it.copy(bands = list) } }
            _state.update { it.copy(scanning = false) }
        }
    }

    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
        _state.update { it.copy(scanning = false) }
    }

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

    override fun onCleared() { scanJob?.cancel() }

    companion object {
        fun factory(scanner: BandScanner, gatt: GattConnection, connectedDevice: MutableStateFlow<String?>) =
            viewModelFactory { initializer { DevicesViewModel(scanner, gatt, connectedDevice) } }
    }
}
