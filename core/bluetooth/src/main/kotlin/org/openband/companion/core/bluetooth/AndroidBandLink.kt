package org.openband.companion.core.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** [BandLinkFactory] backed by the platform GATT API. */
class AndroidBandLinkFactory(context: Context) : BandLinkFactory {
    private val app = context.applicationContext
    override fun create(address: String): BandLink = AndroidBandLink(app, address)
}

/**
 * One [BluetoothGatt] connection. Read-only: exposes connect, discovery, MTU and characteristic READ only.
 * Exactly one operation is outstanding at a time because [ConnectionManager] serialises calls through [GattOpQueue].
 * Not exercised against a real band yet (UNVERIFIED on hardware).
 */
@SuppressLint("MissingPermission") // permissions are checked by ConnectionManager (ConnectionEnvironment.permissionsGranted)
class AndroidBandLink(private val app: Context, private val address: String) : BandLink {
    private val _dropped = CompletableDeferred<Int>()
    override val dropped: Deferred<Int> get() = _dropped

    @Volatile private var gatt: BluetoothGatt? = null
    private val closed = AtomicBoolean(false)

    private var connectD: CompletableDeferred<Unit>? = null
    private var discoverD: CompletableDeferred<Int>? = null
    private var mtuD: CompletableDeferred<Int>? = null
    private var readD: CompletableDeferred<ByteArray>? = null

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            BleLog.d("conn state=$newState status=$status ${BleLog.redactAddress(address)}")
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                connectD?.complete(Unit)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED || status != BluetoothGatt.GATT_SUCCESS) {
                val ex = GattException(status)
                connectD?.completeExceptionally(ex)
                discoverD?.completeExceptionally(ex)
                mtuD?.completeExceptionally(ex)
                readD?.completeExceptionally(ex)
                _dropped.complete(status)
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) discoverD?.complete(status) else discoverD?.completeExceptionally(GattException(status))
        }

        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) mtuD?.complete(mtu) else mtuD?.completeExceptionally(GattException(status))
        }

        @Deprecated("Used on API < 33")
        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            deliverRead(c.value, status)
        }

        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
            deliverRead(value, status)
        }

        private fun deliverRead(value: ByteArray?, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS && value != null) readD?.complete(value.copyOf())
            else readD?.completeExceptionally(GattException(status))
        }
    }

    override suspend fun connect() {
        val adapter = (app.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter ?: throw GattException(-1, "no adapter")
        val device = try { adapter.getRemoteDevice(address) } catch (e: IllegalArgumentException) { throw GattException(-1, "invalid address") }
        val d = CompletableDeferred<Unit>().also { connectD = it }
        gatt = device.connectGatt(app, false, callback, BluetoothDevice.TRANSPORT_LE) ?: throw GattException(-1, "connectGatt returned null")
        d.await()
    }

    override suspend fun discoverServices(): DiscoveryResult {
        val g = gatt ?: throw GattException(-1, "not connected")
        val d = CompletableDeferred<Int>().also { discoverD = it }
        if (!g.discoverServices()) throw GattException(-1, "discoverServices rejected")
        d.await()
        val standard = g.services.mapNotNull { BandUuids.shortOf(it.uuid) }.toSet()
        val service = g.getService(BandUuids.SERVICE) ?: return DiscoveryResult(false, emptySet(), standard)
        return DiscoveryResult(true, service.characteristics.mapNotNull { BandUuids.shortOf(it.uuid) }.toSet(), standard)
    }

    override suspend fun requestMtu(mtu: Int): Int {
        val g = gatt ?: throw GattException(-1, "not connected")
        val d = CompletableDeferred<Int>().also { mtuD = it }
        if (!g.requestMtu(mtu)) throw GattException(-1, "requestMtu rejected")
        return d.await()
    }

    override suspend fun readCharacteristic(shortUuid: Int): ByteArray {
        val g = gatt ?: throw GattException(-1, "not connected")
        val c = g.getService(BandUuids.SERVICE)?.getCharacteristic(BandUuids.fromShort(shortUuid)) ?: throw GattException(-1, "characteristic missing")
        val d = CompletableDeferred<ByteArray>().also { readD = it }
        if (!g.readCharacteristic(c)) throw GattException(-1, "read rejected")
        return d.await()
    }

    override suspend fun readStandard(service: Int, characteristic: Int): ByteArray {
        val g = gatt ?: throw GattException(-1, "not connected")
        val c = g.getService(BandUuids.fromShort(service))?.getCharacteristic(BandUuids.fromShort(characteristic))
            ?: throw GattException(-1, "characteristic missing")
        val d = CompletableDeferred<ByteArray>().also { readD = it }
        if (!g.readCharacteristic(c)) throw GattException(-1, "read rejected")
        return d.await()
    }

    override fun close(refresh: Boolean) {
        if (!closed.compareAndSet(false, true)) return
        val g = gatt ?: run { _dropped.complete(-1); return }
        if (refresh) runCatching { g.javaClass.getMethod("refresh").invoke(g) } // hidden API; best effort
        runCatching { g.disconnect() }
        runCatching { g.close() }
        gatt = null
        _dropped.complete(GattStatus.LOCAL_TERMINATED)
    }
}

/** Finds a specific band address with a time-limited, address-filtered scan. */
@SuppressLint("MissingPermission")
class AndroidAddressScanner(context: Context) : AddressScanner {
    private val app = context.applicationContext

    override suspend fun find(address: String, timeoutMs: Long): Boolean {
        val adapter = (app.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter ?: return false
        if (!adapter.isEnabled) return false
        val scanner = adapter.bluetoothLeScanner ?: return false
        val filter = try { ScanFilter.Builder().setDeviceAddress(address).build() } catch (e: IllegalArgumentException) { return false }
        var callback: ScanCallback? = null
        try {
            return withTimeoutOrNull(timeoutMs) {
                suspendCancellableCoroutine { cont ->
                    val cb = object : ScanCallback() {
                        override fun onScanResult(callbackType: Int, result: ScanResult) { if (cont.isActive) cont.resume(true) }
                        override fun onScanFailed(errorCode: Int) { if (cont.isActive) cont.resume(false) }
                    }
                    callback = cb
                    scanner.startScan(listOf(filter), ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_POWER).build(), cb)
                }
            } ?: false
        } finally {
            callback?.let { runCatching { scanner.stopScan(it) } }
        }
    }
}
