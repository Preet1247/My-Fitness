package org.openband.companion.core.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import org.openband.companion.core.bluetooth.discovery.Advertisement

/** A band advertisement. [address] is the Bluetooth address (sensitive: keep it out of logs). */
data class ScannedBand(val name: String?, val address: String, val rssi: Int)

class ScanException(message: String, val code: Int? = null) : Exception(message)

/** Source of raw advertisements; the Android scanner in the app, a fake in tests. */
fun interface AdvertisementSource {
    /** Collecting starts a scan; cancelling the collector stops it. */
    fun advertisements(): Flow<Advertisement>
}

/**
 * Foreground BLE discovery scan. Since 0.5 it uses **no hardware ScanFilter**: 0.4 filtered on the 0xFE95 service UUID
 * list, which would drop a band that sends 0xFE95 only as service data or advertises only its name (BAND10_11_COMPATIBILITY.md).
 * Identification happens in software ([org.openband.companion.core.bluetooth.discovery.BandIdentifier]).
 * Battery: the scan only runs while the Add device screen is open and is stopped by the caller after a timeout;
 * Android pauses unfiltered scans when the screen is off, which is fine for a foreground-only scan.
 * No connection is made and nothing is stored here.
 */
class BandScanner(context: Context, private val clockMs: () -> Long = System::currentTimeMillis) : AdvertisementSource {
    private val app = context.applicationContext

    @SuppressLint("MissingPermission") // checked via BlePermissions before use
    override fun advertisements(): Flow<Advertisement> = callbackFlow {
        if (!BlePermissions.hasAll(app)) throw SecurityException("Bluetooth permissions missing")
        val adapter = (app.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
        if (adapter == null || !adapter.isEnabled) throw ScanException("Bluetooth is off or unavailable")
        val scanner = adapter.bluetoothLeScanner ?: throw ScanException("BLE scanner unavailable")

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) { trySend(result.toAdvertisement(clockMs())) }
            override fun onBatchScanResults(results: MutableList<ScanResult>) { results.forEach { trySend(it.toAdvertisement(clockMs())) } }
            override fun onScanFailed(errorCode: Int) { close(ScanException(scanFailureText(errorCode), errorCode)) }
        }
        // Short, user-started, foreground scan: low latency finds a band within seconds; the caller stops it after 20 s.
        val builder = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).setReportDelay(0)
        // Bluetooth 5 extended advertising (Band 10/11 are BT 5.4): legacy-only scans never see it. Mi Fitness most likely
        // scans with legacy=false too (DEVICE_DISCOVERY.md 1.6, INFERRED). Only where the chip supports it.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && adapter.isLeExtendedAdvertisingSupported) {
            builder.setLegacy(false).setPhy(ScanSettings.PHY_LE_ALL_SUPPORTED)
        }
        val settings = builder.build()
        scanner.startScan(null, settings, callback)
        awaitClose { runCatching { scanner.stopScan(callback) } }
    }

    companion object {
        /** User-readable text for `ScanCallback.SCAN_FAILED_*` codes. */
        fun scanFailureText(code: Int): String = when (code) {
            1 -> "A scan is already running. Wait a moment and try again."
            2 -> "Android could not register the scan. Turn Bluetooth off and on, then try again."
            3 -> "Bluetooth scanning hit an internal error. Turn Bluetooth off and on, then try again."
            4 -> "This phone does not support the requested scan."
            5 -> "The Bluetooth chip has no free scan slots (other apps are scanning). Try again shortly."
            6 -> "Android blocked the scan: too many scans in a short time. Wait 30 seconds and try again."
            else -> "Scan failed (code $code)."
        }
    }
}

internal fun ScanResult.toAdvertisement(nowMs: Long): Advertisement {
    val rec = scanRecord
    val mfr = buildMap {
        val sparse = rec?.manufacturerSpecificData
        if (sparse != null) for (i in 0 until sparse.size()) put(sparse.keyAt(i), sparse.valueAt(i))
    }
    return Advertisement(
        address = device.address,
        // Name from the advertisement: reading BluetoothDevice.name would need BLUETOOTH_CONNECT.
        name = rec?.deviceName,
        rssi = rssi,
        serviceUuids = rec?.serviceUuids?.map { it.uuid }.orEmpty(),
        serviceData = rec?.serviceData?.mapKeys { it.key.uuid }.orEmpty(),
        manufacturerData = mfr,
        connectable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) isConnectable else null,
        seenAtMs = nowMs,
    )
}
