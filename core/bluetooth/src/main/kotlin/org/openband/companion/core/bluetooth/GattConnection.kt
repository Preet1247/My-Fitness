package org.openband.companion.core.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** One characteristic of the 0xFE95 service. [shortUuid] is null for non-base UUIDs. */
data class CharacteristicInfo(val shortUuid: Int?, val uuid: String, val properties: Set<String>)

/** What a read-only inspection found. */
data class InspectionResult(
    val mtu: Int?,
    val servicePresent: Boolean,
    /** Every characteristic in the 0xFE95 service. */
    val characteristics: List<CharacteristicInfo>,
    /** Presence of the characteristics the V2 protocol uses: 0x50, 0x5E, 0x5F. */
    val expectedPresent: Map<Int, Boolean>,
)

sealed interface InspectionOutcome {
    data class Found(val result: InspectionResult) : InspectionOutcome
    data class Failed(val reason: String) : InspectionOutcome
}

/**
 * Connects, requests an MTU, discovers services and reports which of characteristics 0x50, 0x5E and
 * 0x5F exist. READ-ONLY by design: it never writes, never reads a characteristic value and never
 * enables notifications. It disconnects as soon as discovery is done.
 *
 * TODO(CLAUDE.md "Never write to the wearable until a read-only operation for that device is
 * VERIFIED"): enabling notifications on 0x5E (CCCD write) and all L1/L2 traffic stay disabled
 * until this inspection has been verified against a real band.
 */
class GattConnection(context: Context, private val requestedMtu: Int = 247) {
    private val app = context.applicationContext

    @SuppressLint("MissingPermission") // checked via BlePermissions before use
    suspend fun inspect(address: String, timeoutMs: Long = 20_000): InspectionOutcome {
        if (!BlePermissions.hasAll(app)) return InspectionOutcome.Failed("Bluetooth permissions missing")
        val adapter = (app.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
        if (adapter == null || !adapter.isEnabled) return InspectionOutcome.Failed("Bluetooth is off or unavailable")
        val device = try {
            adapter.getRemoteDevice(address)
        } catch (e: IllegalArgumentException) {
            return InspectionOutcome.Failed("invalid address")
        }

        val outcome = CompletableDeferred<InspectionOutcome>()
        val negotiatedMtu = java.util.concurrent.atomic.AtomicInteger(0) // 0 = not negotiated

        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                when {
                    newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS ->
                        if (!gatt.requestMtu(requestedMtu)) gatt.discoverServices()
                    newState == BluetoothProfile.STATE_DISCONNECTED || status != BluetoothGatt.GATT_SUCCESS ->
                        outcome.complete(InspectionOutcome.Failed("connection failed or closed (status $status)"))
                }
            }

            override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS) negotiatedMtu.set(mtu)
                gatt.discoverServices()
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    outcome.complete(InspectionOutcome.Failed("service discovery failed (status $status)"))
                    return
                }
                val service = gatt.getService(BandUuids.SERVICE)
                val chars = service?.characteristics.orEmpty().map { c ->
                    CharacteristicInfo(BandUuids.shortOf(c.uuid), c.uuid.toString(), propertyNames(c.properties))
                }
                val present = BandUuids.EXPECTED.keys.associateWith { s -> chars.any { it.shortUuid == s } }
                outcome.complete(InspectionOutcome.Found(InspectionResult(negotiatedMtu.get().takeIf { it > 0 }, service != null, chars, present)))
            }
        }

        val gatt = try {
            device.connectGatt(app, false, callback, android.bluetooth.BluetoothDevice.TRANSPORT_LE)
        } catch (e: SecurityException) {
            return InspectionOutcome.Failed("permission denied")
        } ?: return InspectionOutcome.Failed("could not start connection")

        try {
            return withTimeoutOrNull(timeoutMs) { outcome.await() } ?: InspectionOutcome.Failed("timed out")
        } finally {
            runCatching { gatt.disconnect() }
            runCatching { gatt.close() }
        }
    }

    private fun propertyNames(p: Int): Set<String> = buildSet {
        if (p and BluetoothGattCharacteristic.PROPERTY_READ != 0) add("read")
        if (p and BluetoothGattCharacteristic.PROPERTY_WRITE != 0) add("write")
        if (p and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0) add("write-no-response")
        if (p and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0) add("notify")
        if (p and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0) add("indicate")
    }
}
