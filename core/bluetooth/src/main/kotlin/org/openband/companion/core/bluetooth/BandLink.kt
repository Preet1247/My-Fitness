package org.openband.companion.core.bluetooth

import kotlinx.coroutines.Deferred

/** Result of service discovery, reduced to what OpenBand needs. */
data class DiscoveryResult(
    val servicePresent: Boolean,
    val characteristics: Set<Int>,
    /** 16-bit UUIDs of all primary services in the Bluetooth base range (e.g. 0x180F battery). */
    val standardServices: Set<Int> = emptySet(),
)

/**
 * One GATT connection attempt to one band. Operations are suspending and must be called through
 * [GattOpQueue]. The interface is READ-ONLY by construction: there is no write, no notification
 * enabling and no descriptor access. Any such capability must be added only after the read paths are
 * VERIFIED on a real band (CLAUDE.md), and then behind an explicit `@Unverified` gate.
 */
interface BandLink {
    /** Completes with the GATT status when the link drops after (or during) connection. Never fails. */
    val dropped: Deferred<Int>

    suspend fun connect()
    suspend fun discoverServices(): DiscoveryResult
    suspend fun requestMtu(mtu: Int): Int

    /** Reads one characteristic of service 0xFE95 by its 16-bit id. Caller must pass the value through [InboundGuard]. */
    suspend fun readCharacteristic(shortUuid: Int): ByteArray

    /**
     * Reads a characteristic of a standard Bluetooth SIG service (see [StandardGatt]). Read-only. The default throws, so
     * links that do not support it simply report nothing.
     */
    suspend fun readStandard(service: Int, characteristic: Int): ByteArray = throw GattException(-1, "not supported")

    /** Always safe to call, any number of times. Releases the GATT object ([refresh] clears Android's attribute cache first). */
    fun close(refresh: Boolean)
}

fun interface BandLinkFactory { fun create(address: String): BandLink }

/** Targeted, time-limited scan for one known address (used only to reconnect). */
fun interface AddressScanner { suspend fun find(address: String, timeoutMs: Long): Boolean }

/** Pluggable authentication. The only implementation today reports "not supported". */
fun interface BandAuthenticator { suspend fun authenticate(link: BandLink): AuthStatus }

/**
 * AUTH_AND_PAIRING.md describes the miwear-auth exchange, but it is not implemented: the bind/auth
 * message fields are not verified from a capture, and we never bypass authentication.
 */
object UnsupportedAuthenticator : BandAuthenticator {
    override suspend fun authenticate(link: BandLink): AuthStatus = AuthStatus.NOT_SUPPORTED
}
