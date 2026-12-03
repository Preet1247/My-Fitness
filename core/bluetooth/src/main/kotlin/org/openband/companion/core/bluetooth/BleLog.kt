package org.openband.companion.core.bluetooth

import android.util.Log

/**
 * The only logger Bluetooth code may use. Disabled in release builds ([enabled] = BuildConfig.DEBUG)
 * and redacting even in debug: never pass raw packets, keys or full addresses; use [redactAddress]
 * and [describeBytes] (length only).
 */
object BleLog {
    @Volatile var enabled: Boolean = BuildConfig.DEBUG
    private const val TAG = "OpenBandBle"

    fun d(message: String) { if (enabled) Log.d(TAG, message) }
    fun w(message: String) { if (enabled) Log.w(TAG, message) }

    /** `XX:XX:XX:XX:AB:CD`: only the last two octets survive. */
    fun redactAddress(address: String?): String =
        if (address.isNullOrBlank()) "<none>" else address.split(':').takeLast(2).joinToString(":", prefix = "XX:XX:XX:XX:")

    /** Describes a payload without revealing it. */
    fun describeBytes(bytes: ByteArray?): String = if (bytes == null) "<null>" else "<${bytes.size} bytes>"
}
