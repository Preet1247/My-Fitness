package org.openband.companion.core.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.companion.AssociationRequest
import android.companion.BluetoothLeDeviceFilter
import android.companion.CompanionDeviceManager
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import java.util.regex.Pattern
import org.openband.companion.core.bluetooth.discovery.BandCatalog

/**
 * Optional pairing path through the system's CompanionDeviceManager picker (Android 8+).
 * Benefits: no location permission for discovery, and the association makes background reconnects more reliable.
 * Read-only: it only returns the chosen band's address; it creates NO bond, writes nothing to the band and
 * does not request presence observation. UNVERIFIED on hardware.
 *
 * Usage: `start(...)` gives an [IntentSender]; launch it with `ActivityResultContracts.StartIntentSenderForResult`
 * and pass the result Intent to [addressFromResult].
 */
object CompanionAssociation {
    fun isSupported(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP)

    /**
     * Device filters are OR-ed by the system. 0.4 offered only "0xFE95 in the service-UUID list", which hides bands that
     * advertise 0xFE95 as service data or only their name. Now: that filter, 0xFE95 service data (empty data = presence),
     * and one name pattern per catalogued model.
     */
    fun buildRequest(): AssociationRequest {
        val b = AssociationRequest.Builder().setSingleDevice(false)
        deviceFilters().forEach { b.addDeviceFilter(it) }
        return b.build()
    }

    internal fun deviceFilters(): List<BluetoothLeDeviceFilter> {
        val uuid = ParcelUuid(BandUuids.SERVICE)
        val scanFilters = listOf(
            ScanFilter.Builder().setServiceUuid(uuid).build(),
            ScanFilter.Builder().setServiceData(uuid, ByteArray(0)).build(),
        )
        val byService = scanFilters.map { BluetoothLeDeviceFilter.Builder().setScanFilter(it).build() }
        val byName = BandCatalog.models.flatMap { m -> m.namePatterns }.map { rx ->
            BluetoothLeDeviceFilter.Builder().setNamePattern(Pattern.compile(rx.pattern, Pattern.CASE_INSENSITIVE)).build()
        }
        return byService + byName
    }

    /** Calls [onPending] with the chooser's IntentSender, or [onFailure] with a user-readable reason. */
    @SuppressLint("NewApi")
    fun start(context: Context, onPending: (IntentSender) -> Unit, onFailure: (String) -> Unit) {
        if (!isSupported(context)) { onFailure("This phone does not support the system device picker."); return }
        val cdm = context.getSystemService(Context.COMPANION_DEVICE_SERVICE) as? CompanionDeviceManager
        if (cdm == null) { onFailure("Companion device service unavailable."); return }
        val callback = object : CompanionDeviceManager.Callback() {
            @Deprecated("API < 33 path")
            override fun onDeviceFound(chooserLauncher: IntentSender) = onPending(chooserLauncher)
            override fun onAssociationPending(intentSender: IntentSender) = onPending(intentSender)
            override fun onFailure(error: CharSequence?) = onFailure(error?.toString() ?: "No band found nearby.")
        }
        try {
            cdm.associate(buildRequest(), callback, null)
        } catch (e: Exception) {
            onFailure("Could not start the system picker.")
        }
    }

    /** Extracts the chosen device's Bluetooth address from the picker result, or null if nothing was chosen. */
    @Suppress("DEPRECATION")
    fun addressFromResult(data: Intent?): Pair<String?, String>? {
        val result = data?.getParcelableExtra<ScanResult>(CompanionDeviceManager.EXTRA_DEVICE) ?: return null
        return result.scanRecord?.deviceName to result.device.address
    }
}
