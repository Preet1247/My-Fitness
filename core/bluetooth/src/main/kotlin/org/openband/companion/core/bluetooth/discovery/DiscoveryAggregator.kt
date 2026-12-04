package org.openband.companion.core.bluetooth.discovery

/** A device seen during one scan session, merged over all of its advertisements. */
data class DiscoveredDevice(
    val address: String,
    val name: String?,
    val rssi: Int,
    val identification: Identification,
    val firstSeenMs: Long,
    val lastSeenMs: Long,
    val advertisementCount: Int,
    /** True when the device has not advertised for [DiscoveryAggregator.staleAfterMs]: out of range, asleep or connected elsewhere. */
    val stale: Boolean,
    /** Every transport this device was seen on (a dual-mode band can appear on both). */
    val transports: Set<Transport> = setOf(Transport.BLE),
) {
    val isCandidate: Boolean get() = identification.isCandidate
}

/**
 * Merges raw advertisements into one entry per Bluetooth address (no duplicates), keeps the best name seen
 * (many devices put the name only in the scan response), smooths RSSI, and marks devices that stopped advertising.
 * Pure and thread-confined: call from one thread or synchronise externally.
 */
class DiscoveryAggregator(
    private val identifier: BandIdentifier = BandIdentifier(),
    /** Classic inquiry reports a device about once per ~12 s inquiry, so allow more than one cycle. */
    val staleAfterMs: Long = 15_000,
) {
    private class Entry(var ad: Advertisement, var name: String?, var rssi: Double, val firstSeen: Long, var count: Int, var id: Identification, val transports: MutableSet<Transport>)

    private val entries = LinkedHashMap<String, Entry>()

    /** Records [ad]; returns true if the visible list may have changed. */
    fun update(ad: Advertisement): Boolean {
        val key = ad.address.uppercase()
        val e = entries[key]
        if (e == null) {
            entries[key] = Entry(ad, ad.name?.takeIf { it.isNotBlank() }, ad.rssi.toDouble(), ad.seenAtMs, 1, identifier.identify(ad), mutableSetOf(ad.transport))
            return true
        }
        val newName = ad.name?.takeIf { it.isNotBlank() } ?: e.name
        // Re-identify with the merged name and the union of payloads (scan responses carry different AD types).
        val merged = Advertisement(
            address = ad.address, name = newName, rssi = ad.rssi,
            serviceUuids = (e.ad.serviceUuids + ad.serviceUuids).distinct(),
            serviceData = e.ad.serviceData + ad.serviceData,
            manufacturerData = e.ad.manufacturerData + ad.manufacturerData,
            connectable = ad.connectable ?: e.ad.connectable, seenAtMs = ad.seenAtMs, transport = ad.transport,
        )
        e.transports += ad.transport
        e.ad = merged
        e.name = newName
        e.rssi = e.rssi * 0.6 + ad.rssi * 0.4
        e.count++
        e.id = identifier.identify(merged)
        return true
    }

    /** Current list: identified candidates first (by confidence), then by signal strength. */
    fun snapshot(nowMs: Long): List<DiscoveredDevice> = entries.values.map { e ->
        DiscoveredDevice(
            address = e.ad.address, name = e.name, rssi = e.rssi.toInt(), identification = e.id,
            firstSeenMs = e.firstSeen, lastSeenMs = e.ad.seenAtMs, advertisementCount = e.count,
            stale = nowMs - e.ad.seenAtMs > staleAfterMs, transports = e.transports.toSet(),
        )
    }.sortedWith(compareByDescending<DiscoveredDevice> { it.identification.confidence.ordinal }.thenBy { it.stale }.thenByDescending { it.rssi })

    fun clear() = entries.clear()
}

/**
 * Android silently stops delivering results to an app that starts more than 5 scans in 30 s
 * (platform behaviour since Android 7). This guard lets the UI explain the wait instead of showing an empty list.
 */
class ScanStartGuard(private val maxStarts: Int = 5, private val windowMs: Long = 30_000) {
    private val starts = ArrayDeque<Long>()

    /** Milliseconds to wait before another scan may start; 0 = start now (and the start is recorded). */
    fun tryStart(nowMs: Long): Long {
        while (starts.isNotEmpty() && nowMs - starts.first() >= windowMs) starts.removeFirst()
        if (starts.size >= maxStarts) return windowMs - (nowMs - starts.first())
        starts.addLast(nowMs)
        return 0
    }
}
