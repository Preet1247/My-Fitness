package org.openband.companion.core.bluetooth

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import org.openband.companion.core.privacy.BluetoothStatus

/** Reads the adapter and permission state; no Bluetooth operation is performed. */
class BluetoothAvailability(context: Context) {
    private val app = context.applicationContext

    fun current(): BluetoothStatus {
        if (!app.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)) return BluetoothStatus.UNSUPPORTED
        val adapter = (app.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
            ?: return BluetoothStatus.UNSUPPORTED
        if (!BlePermissions.hasAll(app)) return BluetoothStatus.PERMISSION_NEEDED
        return if (adapter.isEnabled) BluetoothStatus.READY else BluetoothStatus.DISABLED
    }

    /** Emits the current status and every adapter on/off change. Call [current] after permission changes. */
    fun observe(): Flow<BluetoothStatus> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) { trySend(current()) }
        }
        ContextCompat.registerReceiver(
            app, receiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        trySend(current())
        awaitClose { app.unregisterReceiver(receiver) }
    }.distinctUntilChanged()
}
