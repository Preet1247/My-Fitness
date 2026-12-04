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
import org.openband.companion.core.bluetooth.AdvertisementSource
import org.openband.companion.core.bluetooth.GattConnection
import org.openband.companion.core.bluetooth.InspectionOutcome
import org.openband.companion.core.bluetooth.discovery.BandCatalog
import org.openband.companion.core.bluetooth.discovery.BandIdentifier
import org.openband.companion.core.bluetooth.discovery.DiscoveredDevice
import org.openband.companion.core.bluetooth.discovery.DiscoveryAggregator
import org.openband.companion.core.bluetooth.discovery.ScanStartGuard

/** How long one scan runs before it stops by itself (no continuous scanning). */
const val SCAN_TIMEOUT_SECONDS = 20

enum class ScanPhase { IDLE, SCANNING, FINISHED, FAILED, THROTTLED }

data class DevicesUiState(
    val phase: ScanPhase = ScanPhase.IDLE,
    val secondsLeft: Int = 0,
    /** Every device seen in this scan session, de-duplicated by address; see [candidates] etc. */
    val devices: List<DiscoveredDevice> = emptyList(),
    val showOtherDevices: Boolean = false,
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
) {
    val scanning: Boolean get() = phase == ScanPhase.SCANNING
    /** Known band models (or advertisers of the wearable service): shown with "Add". */
    val candidates: List<DiscoveredDevice> get() = devices.filter { it.identification.isCandidate }
    /** Xiaomi-related advertisers that are not a recognised band. */
    val unrecognisedXiaomi: List<DiscoveredDevice> get() = devices.filter { it.identification.isUnrecognisedXiaomi }
    /** Everything else nearby (headphones, TVs, ...), hidden unless the user expands it. */
    val others: List<DiscoveredDevice> get() = devices.filter { !it.identification.isCandidate && !it.identification.isUnrecognisedXiaomi }
}

/**
 * Discovery (de-duplicated, with stale detection and the Android scan-rate limit handled), saving device profiles,
 * and the read-only "Inspect" action. No writes to the band, no notifications enabled.
 */
class DevicesViewModel(
    private val scanner: AdvertisementSource,
    private val gatt: GattConnection?,
    /** Shared with the privacy dashboard: name of the band while a connection is open. */
    private val connectedDevice: MutableStateFlow<String?>,
    private val repository: DeviceRepository? = null,
    private val onSeen: (String) -> Unit = {},
    companionSupported: Boolean = false,
    private val scanTimeoutSeconds: Int = SCAN_TIMEOUT_SECONDS,
    private val clockMs: () -> Long = System::currentTimeMillis,
    identifier: BandIdentifier = BandIdentifier(),
) : ViewModel() {
    private val _state = MutableStateFlow(DevicesUiState(companionSupported = companionSupported))
    val state: StateFlow<DevicesUiState> = _state

    /** True when a repository exists, i.e. "Add" can save a profile. */
    val canSave: Boolean = repository != null

    private val aggregator = DiscoveryAggregator(identifier)
    private val guard = ScanStartGuard()
    private val reported = HashSet<String>()
    private var scanJob: Job? = null
    private var timerJob: Job? = null

    init {
        repository?.let { repo ->
            viewModelScope.launch {
                runCatching { repo.allDevices.collect { list -> _state.update { it.copy(savedAddresses = list.map { d -> d.address.uppercase() }.toSet()) } } }
            }
        }
    }

    fun startScan() {
        if (scanJob?.isActive == true) return
        val wait = guard.tryStart(clockMs())
        if (wait > 0) {
            val secs = ((wait + 999) / 1000).toInt()
            _state.update { it.copy(phase = ScanPhase.THROTTLED, message = "Android allows only 5 scans per 30 seconds. You can scan again in $secs s.") }
            return
        }
        aggregator.clear(); reported.clear()
        _state.update { it.copy(phase = ScanPhase.SCANNING, secondsLeft = scanTimeoutSeconds, devices = emptyList(), message = null, addedDeviceId = null) }
        scanJob = viewModelScope.launch {
            scanner.advertisements()
                .catch { e ->
                    val text = when (e) {
                        is SecurityException -> "Allow the Nearby devices permission to scan."
                        else -> e.message ?: "Scan failed"
                    }
                    _state.update { it.copy(phase = ScanPhase.FAILED, message = text) }
                }
                .collect { ad ->
                    aggregator.update(ad)
                    publish()
                }
        }
        timerJob = viewModelScope.launch {
            var left = scanTimeoutSeconds
            while (left > 0) {
                delay(1_000)
                left--
                _state.update { it.copy(secondsLeft = left) }
                publish() // refreshes "not seen for a while" even when nothing advertises
            }
            finish()
        }
    }

    private fun publish() {
        val list = aggregator.snapshot(clockMs())
        list.forEach { d -> if (d.isCandidate && reported.add(d.address)) onSeen(d.address) }
        _state.update { it.copy(devices = list) }
    }

    /** Stops the scan, keeping the results on screen. */
    fun stopScan() = finish()

    private fun finish() {
        scanJob?.cancel(); scanJob = null
        timerJob?.cancel(); timerJob = null
        _state.update { s ->
            if (s.phase != ScanPhase.SCANNING) return@update s.copy(secondsLeft = 0)
            val msg = when {
                s.candidates.isNotEmpty() -> null
                s.unrecognisedXiaomi.isNotEmpty() -> "Xiaomi devices were found, but none was recognised as a supported band. See below."
                else -> "No band found. Wake the band, keep it close, close Mi Fitness, and check the troubleshooting steps."
            }
            s.copy(phase = ScanPhase.FINISHED, secondsLeft = 0, message = s.message ?: msg)
        }
    }

    fun setShowOtherDevices(show: Boolean) = _state.update { it.copy(showOtherDevices = show) }

    /** Saves a profile for [device] (needs the repository); the identified model id is stored with it. */
    fun add(device: DiscoveredDevice) = save(device.name, device.address, device.identification.model?.id)

    /** Saves a profile for a band chosen in the system companion-device picker. */
    fun addFromPicker(name: String?, address: String) {
        val model = name?.let { n -> BandCatalog.models.firstOrNull { it.matchesName(n.trim()) } }
        save(name, address, model?.id)
    }

    private fun save(name: String?, address: String, modelId: String?) {
        val repo = repository ?: return
        stopScan()
        viewModelScope.launch {
            val d = repo.add(name, address, modelId)
            _state.update { it.copy(addedDeviceId = d.id) }
        }
    }

    fun consumeAdded() { _state.update { it.copy(addedDeviceId = null) } }

    fun inspect(device: DiscoveredDevice) {
        val g = gatt ?: return
        if (_state.value.inspecting != null) return
        stopScan()
        _state.update { it.copy(inspecting = device.address, inspection = null, inspectedAddress = device.address) }
        viewModelScope.launch {
            connectedDevice.value = device.name ?: "Band"
            val outcome = try {
                g.inspect(device.address)
            } finally {
                connectedDevice.value = null
            }
            _state.update { it.copy(inspecting = null, inspection = outcome) }
        }
    }

    override fun onCleared() { scanJob?.cancel(); timerJob?.cancel() }

    companion object {
        fun factory(
            scanner: AdvertisementSource,
            gatt: GattConnection?,
            connectedDevice: MutableStateFlow<String?>,
            repository: DeviceRepository? = null,
            onSeen: (String) -> Unit = {},
            companionSupported: Boolean = false,
        ) = viewModelFactory { initializer { DevicesViewModel(scanner, gatt, connectedDevice, repository, onSeen, companionSupported) } }
    }
}
