package org.openband.companion.core.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import org.openband.companion.core.bluetooth.discovery.Advertisement
import org.openband.companion.core.bluetooth.discovery.Transport

/**
 * Bluetooth Classic inquiry (`BluetoothAdapter.startDiscovery`). Needed because Smart Band 9 and 10 are reported to use
 * Bluetooth Classic SPP rather than BLE (BAND10_11_PUBLIC_RESEARCH.md), so a BLE-only scan may never see them.
 * Read-only: inquiry does not connect, bond or write anything. Runs only while collected (the Add device screen);
 * each inquiry lasts about 12 s and is restarted until the collector cancels. Same permissions as BLE scanning
 * (BLUETOOTH_SCAN on Android 12+, location on Android 11 and older).
 */
class ClassicDiscovery(context: Context, private val clockMs: () -> Long = System::currentTimeMillis) : AdvertisementSource {
    private val app = context.applicationContext

    @SuppressLint("MissingPermission") // checked via BlePermissions before use
    override fun advertisements(): Flow<Advertisement> = callbackFlow {
        if (!BlePermissions.hasAll(app)) throw SecurityException("Bluetooth permissions missing")
        val adapter = (app.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
        if (adapter == null || !adapter.isEnabled) throw ScanException("Bluetooth is off or unavailable")

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    BluetoothDevice.ACTION_FOUND -> {
                        val device = intent.deviceExtra() ?: return
                        val rssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE).toInt()
                        trySend(
                            Advertisement(
                                address = device.address,
                                name = intent.getStringExtra(BluetoothDevice.EXTRA_NAME),
                                rssi = if (rssi == Short.MIN_VALUE.toInt()) -100 else rssi,
                                seenAtMs = clockMs(),
                                transport = Transport.CLASSIC,
                            ),
                        )
                    }
                    // One inquiry is ~12 s; keep inquiring until the caller stops collecting.
                    BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> runCatching { if (adapter.isEnabled) adapter.startDiscovery() }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        }
        // System broadcasts are delivered to non-exported receivers.
        ContextCompat.registerReceiver(app, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        if (adapter.isDiscovering) adapter.cancelDiscovery()
        if (!adapter.startDiscovery()) BleLog.d("classic discovery could not start")
        awaitClose {
            runCatching { adapter.cancelDiscovery() }
            runCatching { app.unregisterReceiver(receiver) }
        }
    }

    private fun Intent.deviceExtra(): BluetoothDevice? =
        if (Build.VERSION.SDK_INT >= 33) getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        else @Suppress("DEPRECATION") getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
}

/** BLE scan and Classic inquiry together; failure of one transport does not stop the other unless both fail. */
class CombinedDiscovery(private vararg val sources: AdvertisementSource) : AdvertisementSource {
    override fun advertisements(): Flow<Advertisement> = channelFlow {
        val failures = AtomicInteger(0)
        var first: Throwable? = null
        sources.forEach { src ->
            launch {
                try {
                    src.advertisements().collect { send(it) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    synchronized(failures) { if (first == null) first = e }
                    if (failures.incrementAndGet() == sources.size) close(first)
                }
            }
        }
    }
}
