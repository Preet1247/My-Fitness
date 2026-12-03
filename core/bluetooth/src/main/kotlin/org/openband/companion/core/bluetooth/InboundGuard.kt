package org.openband.companion.core.bluetooth

/**
 * Length bounds applied to every byte array that arrives from the band BEFORE any parser sees it.
 * CRC checking of framed packets lives in :core:protocol (frames with a bad CRC are dropped there).
 */
object InboundGuard {
    /** ATT attribute values are at most 512 bytes; anything larger cannot be legitimate. */
    const val MAX_NOTIFICATION_BYTES = 512
    /** Characteristic 0x50 holds a short version value (>= 3 bytes, REA BLE_PROTOCOL section 2). */
    const val MIN_VERSION_BYTES = 3
    const val MAX_VERSION_BYTES = 32

    fun acceptNotification(bytes: ByteArray?): Boolean = bytes != null && bytes.isNotEmpty() && bytes.size <= MAX_NOTIFICATION_BYTES

    fun acceptVersionValue(bytes: ByteArray?): Boolean = bytes != null && bytes.size in MIN_VERSION_BYTES..MAX_VERSION_BYTES

    /** "a.b.c" from the first three bytes (INFERRED meaning: protocol/interface version, not firmware). */
    fun formatVersion(bytes: ByteArray): String? =
        if (!acceptVersionValue(bytes)) null else bytes.take(3).joinToString(".") { (it.toInt() and 0xFF).toString() }
}
