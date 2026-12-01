package org.openband.companion.core.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** A band advertisement. [address] is the Bluetooth address (sensitive: keep it out of logs). */
data class ScannedBand(val name: String?, val address: String, val rssi: Int)

class ScanException(message: String) : Exception(message)

/**
 * Passive BLE scan filtered on the Mi Wear service UUID 0xFE95 (BLE_PROTOCOL.md section 2).
 * Collecting [scan] starts the scan; cancelling the collector stops it. No connection is made.
 */
class BandScanner(context: Context) {
    private val app = context.applicationContext

    /** Emits the list of distinct bands seen so far, strongest signal first. */
    @SuppressLint("MissingPermission") // checked via BlePermissions before use
    fun scan(): Flow<List<ScannedBand>> = callbackFlow {
        if (!BlePermissions.hasAll(app)) throw SecurityException("Bluetooth permissions missing")
        val adapter = (app.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
        if (adapter == null || !adapter.isEnabled) throw ScanException("Bluetooth is off or unavailable")
        val scanner = adapter.bluetoothLeScanner ?: throw ScanException("BLE scanner unavailable")

        val found = LinkedHashMap<String, ScannedBand>()
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) = publish(result)
            override fun onBatchScanResults(results: MutableList<ScanResult>) = results.forEach(::publish)
            override fun onScanFailed(errorCode: Int) { close(ScanException("scan failed, code $errorCode")) }

            private fun publish(r: ScanResult) {
                synchronized(found) {
                    // Name from the advertisement: reading BluetoothDevice.name would need BLUETOOTH_CONNECT.
                    found[r.device.address] = ScannedBand(r.scanRecord?.deviceName, r.device.address, r.rssi)
                    trySend(found.values.sortedByDescending { it.rssi })
                }
            }
        }
        val filters = listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(BandUuids.SERVICE)).build())
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_BALANCED).build()
        scanner.startScan(filters, settings, callback)
        trySend(emptyList())
        awaitClose { runCatching { scanner.stopScan(callback) } }
    }
}
