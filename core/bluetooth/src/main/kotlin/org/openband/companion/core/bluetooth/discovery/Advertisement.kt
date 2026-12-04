package org.openband.companion.core.bluetooth.discovery

import java.util.UUID

/**
 * One BLE advertisement, copied out of the Android `ScanResult` so identification is pure Kotlin and unit-testable.
 * [address] is sensitive: keep it out of logs (use [maskedAddress]).
 */
class Advertisement(
    val address: String,
    val name: String?,
    val rssi: Int,
    val serviceUuids: List<UUID> = emptyList(),
    /** Service-data AD structures keyed by service UUID (16-bit ones expanded to the base UUID). */
    val serviceData: Map<UUID, ByteArray> = emptyMap(),
    /** Manufacturer-specific data keyed by Bluetooth SIG company id. */
    val manufacturerData: Map<Int, ByteArray> = emptyMap(),
    /** Null on API < 26 or when unknown. */
    val connectable: Boolean? = null,
    val seenAtMs: Long,
    /** How it was seen: BLE advertising or Bluetooth Classic inquiry (bands such as Smart Band 9/10 use Classic SPP). */
    val transport: Transport = Transport.BLE,
) {
    val maskedAddress: String get() = maskAddress(address)

    override fun toString(): String = "Advertisement(name=$name, address=$maskedAddress, rssi=$rssi, " +
        "transport=$transport, uuids=${serviceUuids.size}, serviceData=${serviceData.keys}, mfr=${manufacturerData.keys})"
}

enum class Transport(val label: String) { BLE("Bluetooth LE"), CLASSIC("Bluetooth Classic") }

/** Shows only the last two octets of a Bluetooth address. */
fun maskAddress(address: String): String = address.split(':').takeLast(2).joinToString(":", prefix = "XX:XX:XX:XX:")
