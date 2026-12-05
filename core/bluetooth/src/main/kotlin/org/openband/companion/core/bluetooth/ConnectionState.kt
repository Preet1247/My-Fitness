package org.openband.companion.core.bluetooth

/** Why a connection is not (or no longer) usable. [explanation] is shown to the user as-is. */
enum class ErrorKind(val explanation: String, val retriable: Boolean) {
    BLUETOOTH_OFF("Bluetooth is turned off. Turn it on and OpenBand will reconnect.", true),
    PERMISSION_MISSING("OpenBand does not have the Bluetooth permission. Grant it in the app's system settings.", false),
    BAND_NOT_FOUND(
        "The band was not seen nearby. It may be busy with another app (Mi Fitness or Gadgetbridge): close those apps " +
            "and tap Connect. Otherwise move it closer to the phone and make sure it is awake.",
        true,
    ),
    CONNECT_TIMEOUT("The band did not answer in time. It may be out of range or connected to another phone or app (such as Mi Fitness).", true),
    DISCOVERY_TIMEOUT("The band connected but did not list its services in time.", true),
    GATT_ERROR_133("Android reported a generic Bluetooth error (133). This usually clears after toggling Bluetooth or moving closer.", true),
    LINK_LOST("The connection to the band dropped (out of range, band restarted or connected elsewhere).", true),
    SERVICE_MISSING("This device does not offer the Xiaomi band service (0xFE95), so OpenBand cannot talk to it.", false),
    GATT_FAILURE("Bluetooth reported an error while talking to the band.", true),
    BOND_OR_AUTH("The band refused the connection. It may be paired to another app.", true),
    GAVE_UP("OpenBand stopped retrying after repeated failures. Tap Connect to try again.", false),
    UNEXPECTED("An unexpected error occurred while connecting.", true),
}

data class ConnectionError(val kind: ErrorKind, val gattStatus: Int? = null) {
    val message: String get() = kind.explanation
}

/** When the next automatic attempt happens (epoch ms) and which consecutive attempt that will be. */
data class RetryInfo(val atMs: Long, val attempt: Int)

/** Authentication progress of the current link. Only [NOT_SUPPORTED] is reachable today. */
enum class AuthStatus { NOT_STARTED, NOT_SUPPORTED, AUTHENTICATED }

const val AUTH_UNSUPPORTED_MESSAGE = "Authentication not yet supported for this band"

sealed interface ConnectionState {
    data object Idle : ConnectionState
    data object Scanning : ConnectionState
    data object Connecting : ConnectionState
    data object DiscoveringServices : ConnectionState
    data class Negotiating(val requestedMtu: Int) : ConnectionState
    data object Authenticating : ConnectionState

    /**
     * Link is up and service 0xFE95 was found, but there is no authenticated session: only read-only,
     * unauthenticated operations are possible (none of which return health data yet).
     */
    data class Connected(
        val mtu: Int?,
        val authStatus: AuthStatus,
        /** Version string of characteristic 0x50 if it was read (protocol interface version, INFERRED; not firmware). */
        val protocolVersion: String?,
        val readOnly: Boolean = true,
        /** Battery / model / firmware from the standard Bluetooth services, if the band answered (no Xiaomi session needed). */
        val standard: StandardInfo = StandardInfo(),
    ) : ConnectionState

    data object Disconnecting : ConnectionState
    data class Error(val error: ConnectionError, val retry: RetryInfo? = null) : ConnectionState

    val label: String get() = when (this) {
        Idle -> "Not connected"
        Scanning -> "Searching for band"
        Connecting -> "Connecting"
        DiscoveringServices -> "Discovering services"
        is Negotiating -> "Negotiating"
        Authenticating -> "Authenticating"
        is Connected -> "Connected (read-only)"
        Disconnecting -> "Disconnecting"
        is Error -> "Error"
    }
}

/** One state transition, for the connection log. Contains no addresses and no payloads. */
data class ConnectionEvent(val timeMs: Long, val kind: String, val detail: String?)
