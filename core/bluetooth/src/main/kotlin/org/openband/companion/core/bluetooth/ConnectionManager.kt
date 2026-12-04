package org.openband.companion.core.bluetooth

import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select

/** Environment the manager reacts to; all injectable so the state machine runs on a fake clock in tests. */
class ConnectionEnvironment(
    val adapterOn: StateFlow<Boolean>,
    val appForeground: StateFlow<Boolean>,
    val permissionsGranted: () -> Boolean = { true },
    val clockMs: () -> Long = System::currentTimeMillis,
    val random: Random = Random.Default,
)

/**
 * Explicit connection state machine for one band at a time:
 *
 * Idle -> [Scanning] -> Connecting -> DiscoveringServices -> Negotiating(MTU) -> Authenticating
 *      -> Connected(ReadOnly) | Error(reason, retry?) ; Disconnecting -> Idle on user request.
 *
 * Policy:
 * - Every GATT call goes through one [GattOpQueue] with per-op timeouts ([BleTimeouts]).
 * - Failures that are [ErrorKind.retriable] are retried with [BackoffPolicy] while `autoReconnect` is set,
 *   at most `maxAttempts` times; a user disconnect cancels everything.
 * - Retries (attempt > 0) first scan for the address for a bounded time instead of blind connecting.
 * - Bluetooth switched off: link is torn down, retries pause, and resume (attempt counter reset) when the adapter returns.
 * - App in the background for longer than [backgroundLimitMs]: retries pause until the app is foregrounded.
 * - Every attempt ends with `BandLink.close()` (plus attribute-cache refresh after status 133/8) so no BluetoothGatt leaks.
 *
 * Authentication is NOT implemented ([UnsupportedAuthenticator]); the link then stays in
 * `Connected(readOnly = true, authStatus = NOT_SUPPORTED)`. Nothing is ever written to the band.
 */
class ConnectionManager(
    private val scope: CoroutineScope,
    private val links: BandLinkFactory,
    private val addressScanner: AddressScanner,
    private val env: ConnectionEnvironment,
    private val authenticator: BandAuthenticator = UnsupportedAuthenticator,
    private val timeouts: BleTimeouts = BleTimeouts(),
    private val backoff: BackoffPolicy = BackoffPolicy(),
    private val requestedMtu: Int = 247,
    private val backgroundLimitMs: Long = 10 * 60_000L,
) {
    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Idle)
    val state: StateFlow<ConnectionState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<ConnectionEvent>(extraBufferCapacity = 128)
    /** State transitions for the connection log. */
    val events: SharedFlow<ConnectionEvent> = _events.asSharedFlow()

    private val lock = Any()
    private var job: Job? = null
    private var generation = 0
    @Volatile private var backgroundSinceMs: Long? = null

    init {
        scope.launch { env.appForeground.collect { fg -> backgroundSinceMs = if (fg) null else env.clockMs() } }
    }

    /** Connect (or switch) to [address]. [autoReconnect] enables the retry/backoff loop. */
    fun connect(address: String, autoReconnect: Boolean) {
        synchronized(this.lock) {
            job?.cancel()
            val gen = ++generation
            job = scope.launch { supervise(address, autoReconnect, gen) }
        }
    }

    /** User disconnect: cancels retries, closes the link, ends in Idle. */
    fun disconnect() {
        val old: Job?
        val gen: Int
        synchronized(this.lock) {
            old = job
            job = null
            gen = ++generation
        }
        if (old == null && _state.value == ConnectionState.Idle) return
        setState(ConnectionState.Disconnecting)
        old?.cancel()
        scope.launch {
            old?.join()
            if (generation == gen) setState(ConnectionState.Idle)
        }
    }

    private fun setState(s: ConnectionState) {
        if (_state.value == s) return
        _state.value = s
        val detail = when (s) {
            is ConnectionState.Error -> s.error.kind.name + (s.error.gattStatus?.let { " status=$it" } ?: "") + (s.retry?.let { " retry#${it.attempt}" } ?: "")
            is ConnectionState.Connected -> "auth=${s.authStatus}"
            is ConnectionState.Negotiating -> "mtu=${s.requestedMtu}"
            else -> null
        }
        _events.tryEmit(ConnectionEvent(env.clockMs(), s::class.simpleName ?: "State", detail))
        BleLog.d("state -> ${s.label} ${detail ?: ""}")
    }

    private class SessionEnd(val error: ConnectionError, val reachedConnected: Boolean)

    private suspend fun supervise(address: String, autoReconnect: Boolean, gen: Int) {
        var attempt = 0
        while (true) {
            if (!env.permissionsGranted()) { setState(ConnectionState.Error(ConnectionError(ErrorKind.PERMISSION_MISSING))); return }
            if (!env.adapterOn.value) {
                setState(ConnectionState.Error(ConnectionError(ErrorKind.BLUETOOTH_OFF)))
                if (!autoReconnect) return
                env.adapterOn.first { it }
                attempt = 0
                continue
            }
            val end: SessionEnd? = runRaced(address, scanFirst = attempt > 0)
            if (end == null) { // Bluetooth went off mid-session; wait at top of loop
                setState(ConnectionState.Error(ConnectionError(ErrorKind.BLUETOOTH_OFF)))
                if (!autoReconnect) return
                env.adapterOn.first { it }
                attempt = 0
                continue
            }
            if (end.reachedConnected) attempt = 0
            val err = end.error
            if (!autoReconnect || !err.kind.retriable) { setState(ConnectionState.Error(err)); return }
            if (backoff.exhausted(attempt)) { setState(ConnectionState.Error(ConnectionError(ErrorKind.GAVE_UP, err.gattStatus))); return }
            val wait = backoff.delayMs(attempt, env.random)
            attempt++
            setState(ConnectionState.Error(err, RetryInfo(env.clockMs() + wait, attempt)))
            delay(wait)
            // Background limit: do not keep retrying forever while the app is not in use.
            val bg = backgroundSinceMs
            if (bg != null && env.clockMs() - bg >= backgroundLimitMs) {
                setState(ConnectionState.Error(err)) // paused: no retry scheduled
                env.appForeground.first { it }
                attempt = 0
            }
        }
    }

    /** Runs one session, aborting it (returns null) if the adapter is switched off. */
    private suspend fun runRaced(address: String, scanFirst: Boolean): SessionEnd? = coroutineScope {
        val watch = async { env.adapterOn.first { !it }; null as SessionEnd? }
        val session = async { runSession(address, scanFirst) as SessionEnd? }
        val result = select<SessionEnd?> {
            watch.onAwait { it }
            session.onAwait { it }
        }
        watch.cancel()
        session.cancel()
        // Make sure runSession's finally (link.close) has run before we continue.
        runCatching { session.join() }
        result
    }

    private suspend fun readStandardInfo(l: BandLink, queue: GattOpQueue, services: Set<Int>): StandardInfo {
        // Diagnostics only: which standard services the band listed, and how each read ended (status codes, never values).
        val listed = listOf(StandardGatt.BATTERY_SERVICE, StandardGatt.DEVICE_INFO_SERVICE).filter { it in services }
        val outcomes = mutableListOf<String>()
        suspend fun read(service: Int, ch: Int, name: String): ByteArray? {
            if (service !in services) { outcomes += "$name: service not listed"; return null }
            return try {
                queue.run("read-std", timeouts.readMs) { l.readStandard(service, ch) }.also { outcomes += "$name: read" }
            } catch (e: OpTimeoutException) { outcomes += "$name: no answer"; null }
            catch (e: GattException) { outcomes += "$name: refused (status ${e.status})"; null }
        }
        val info = StandardInfo(
            batteryPercent = read(StandardGatt.BATTERY_SERVICE, StandardGatt.BATTERY_LEVEL, "battery")?.let(StandardGatt::parseBattery),
            model = read(StandardGatt.DEVICE_INFO_SERVICE, StandardGatt.MODEL_NUMBER, "model")?.let(StandardGatt::parseText),
            firmware = read(StandardGatt.DEVICE_INFO_SERVICE, StandardGatt.FIRMWARE_REVISION, "firmware")?.let(StandardGatt::parseText),
        )
        val servicesText = if (listed.isEmpty()) "standard services not listed" else "listed " + listed.joinToString { "0x%04X".format(it) }
        _events.tryEmit(ConnectionEvent(env.clockMs(), "StandardRead", "$servicesText; " + outcomes.joinToString("; ")))
        return info
    }

    private suspend fun runSession(address: String, scanFirst: Boolean): SessionEnd {
        var link: BandLink? = null
        val queue = GattOpQueue()
        var reached = false
        var refresh = false
        var statusSeen: Int? = null
        try {
            if (scanFirst) {
                setState(ConnectionState.Scanning)
                if (!addressScanner.find(address, timeouts.scanMs)) return SessionEnd(ConnectionError(ErrorKind.BAND_NOT_FOUND), false)
            }
            val l = links.create(address).also { link = it }
            setState(ConnectionState.Connecting)
            queue.run("connect", timeouts.connectMs) { l.connect() }

            setState(ConnectionState.DiscoveringServices)
            val discovery = queue.run("discovery", timeouts.discoveryMs) { l.discoverServices() }
            if (!discovery.servicePresent) return SessionEnd(ConnectionError(ErrorKind.SERVICE_MISSING), false)

            setState(ConnectionState.Negotiating(requestedMtu))
            val mtu = try {
                queue.run("mtu", timeouts.mtuMs) { l.requestMtu(requestedMtu) }
            } catch (e: OpTimeoutException) { null } catch (e: GattException) { null } // non-fatal: ATT default 23

            // Read-only: characteristic 0x50 (protocol interface version). Failure is non-fatal.
            val version = if (BandUuids.CHAR_VERSION in discovery.characteristics) {
                try {
                    val raw = queue.run("read-version", timeouts.readMs) { l.readCharacteristic(BandUuids.CHAR_VERSION) }
                    InboundGuard.formatVersion(raw)
                } catch (e: OpTimeoutException) { null } catch (e: GattException) { null }
            } else null

            // Read-only: standard Battery / Device Information services, if offered. Every read is best effort.
            val standard = readStandardInfo(l, queue, discovery.standardServices)

            setState(ConnectionState.Authenticating)
            val auth = authenticator.authenticate(l)
            setState(ConnectionState.Connected(mtu = mtu, authStatus = auth, protocolVersion = version, standard = standard))
            reached = true

            val status = l.dropped.await()
            statusSeen = status
            refresh = GattStatus.needsRefresh(status)
            return SessionEnd(GattStatus.toError(status, default = ErrorKind.LINK_LOST), true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: OpTimeoutException) {
            val kind = when (e.op) { "connect" -> ErrorKind.CONNECT_TIMEOUT; "discovery" -> ErrorKind.DISCOVERY_TIMEOUT; else -> ErrorKind.GATT_FAILURE }
            return SessionEnd(ConnectionError(kind), reached)
        } catch (e: GattException) {
            refresh = GattStatus.needsRefresh(e.status)
            return SessionEnd(GattStatus.toError(e.status, default = ErrorKind.GATT_FAILURE), reached)
        } catch (e: SecurityException) {
            return SessionEnd(ConnectionError(ErrorKind.PERMISSION_MISSING), reached)
        } catch (e: Exception) {
            BleLog.w("unexpected ${e::class.simpleName}")
            return SessionEnd(ConnectionError(ErrorKind.UNEXPECTED), reached)
        } finally {
            link?.close(refresh || statusSeen?.let { GattStatus.needsRefresh(it) } == true)
        }
    }
}

/** Mapping of platform GATT status codes (BluetoothGatt / HCI). Only codes seen in the wild are special-cased. */
object GattStatus {
    const val SUCCESS = 0
    const val CONN_TIMEOUT = 8
    const val INSUFFICIENT_AUTHENTICATION = 5
    const val INSUFFICIENT_ENCRYPTION = 15
    const val REMOTE_TERMINATED = 19
    const val LOCAL_TERMINATED = 22
    const val ERROR_133 = 133

    /** Stale attribute cache is a known cause after 133 and supervision timeout (8); refresh before close. */
    fun needsRefresh(status: Int): Boolean = status == ERROR_133 || status == CONN_TIMEOUT

    fun toError(status: Int, default: ErrorKind): ConnectionError = ConnectionError(
        when (status) {
            ERROR_133 -> ErrorKind.GATT_ERROR_133
            CONN_TIMEOUT, REMOTE_TERMINATED, LOCAL_TERMINATED, SUCCESS -> ErrorKind.LINK_LOST
            INSUFFICIENT_AUTHENTICATION, INSUFFICIENT_ENCRYPTION -> ErrorKind.BOND_OR_AUTH
            else -> default
        },
        status.takeIf { it != SUCCESS },
    )
}
