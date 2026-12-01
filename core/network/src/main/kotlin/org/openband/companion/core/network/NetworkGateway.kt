package org.openband.companion.core.network

import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URI
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.openband.companion.core.privacy.NetworkMode
import org.openband.companion.core.privacy.PrivacyEventKind
import org.openband.companion.core.privacy.PrivacyLog

/** A request is always tagged with the user-visible [feature] that wants it. */
class NetworkRequest(
    val url: String,
    val feature: String,
    val method: String = "GET",
    val headers: Map<String, String> = emptyMap(),
    val body: ByteArray? = null,
)

sealed interface NetworkResult {
    class Success(val status: Int, val body: ByteArray) : NetworkResult
    /** The gateway did not send anything. */
    data class Refused(val reason: String) : NetworkResult
    /** The request was allowed but failed (I/O error). */
    data class Failure(val message: String) : NetworkResult
}

/** The only place in the app that may open a network connection. */
interface NetworkGateway {
    suspend fun execute(request: NetworkRequest): NetworkResult
}

/** Pure decision logic, separated so it can be unit-tested without I/O. */
object NetworkPolicy {
    /** Returns null if the request may proceed, otherwise the refusal reason. */
    fun refusalReason(mode: NetworkMode, allowedFeatures: Set<String>, request: NetworkRequest): String? {
        if (mode == NetworkMode.OFFLINE) return "network mode is OFFLINE"
        if (request.feature !in allowedFeatures) return "feature '${request.feature}' is not enabled"
        val uri = runCatching { URI(request.url) }.getOrNull() ?: return "malformed URL"
        val host = uri.host ?: return "URL has no host"
        return when (mode) {
            NetworkMode.ONLINE ->
                if (uri.scheme.equals("https", ignoreCase = true)) null else "ONLINE mode requires https"
            NetworkMode.LOCAL_NETWORK ->
                if (isLocalHost(host)) null else "host is not on the local network"
            NetworkMode.OFFLINE -> "network mode is OFFLINE"
        }
    }

    /**
     * True for address literals in loopback, link-local or private ranges and for `.local`/`.lan`
     * names. Other hostnames are never resolved here (no DNS lookup before the decision).
     */
    fun isLocalHost(host: String): Boolean {
        val h = host.removePrefix("[").removeSuffix("]").lowercase()
        if (h.endsWith(".local") || h.endsWith(".lan")) return true
        val isLiteral = h.contains(':') || h.matches(Regex("""\d{1,3}(\.\d{1,3}){3}"""))
        if (!isLiteral) return false
        val a = runCatching { InetAddress.getByName(h) }.getOrNull() ?: return false
        return a.isLoopbackAddress || a.isSiteLocalAddress || a.isLinkLocalAddress
    }
}

/**
 * [NetworkGateway] on `HttpURLConnection`. Every attempt, allowed or refused, is written to
 * [PrivacyLog] with the host only (never path, query, headers or body).
 *
 * @param modeProvider current user-selected mode, read per request.
 * @param allowedFeatures feature tags that may use the network when the mode is not OFFLINE.
 * Note: cleartext (http) to LAN hosts additionally needs a network-security-config on API 28+;
 * not added yet because no feature uses LOCAL_NETWORK.
 */
class HttpUrlConnectionGateway(
    private val modeProvider: suspend () -> NetworkMode,
    private val allowedFeatures: Set<String>,
    private val log: PrivacyLog,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val timeoutMs: Int = 15_000,
) : NetworkGateway {

    override suspend fun execute(request: NetworkRequest): NetworkResult {
        val host = runCatching { URI(request.url).host }.getOrNull() ?: "(invalid)"
        val reason = NetworkPolicy.refusalReason(modeProvider(), allowedFeatures, request)
        if (reason != null) {
            log.record(PrivacyEventKind.NETWORK, request.feature, host, allowed = false, detail = "refused: $reason")
            return NetworkResult.Refused(reason)
        }
        return withContext(dispatcher) {
            try {
                val conn = URI(request.url).toURL().openConnection() as HttpURLConnection
                try {
                    conn.requestMethod = request.method
                    conn.connectTimeout = timeoutMs
                    conn.readTimeout = timeoutMs
                    conn.instanceFollowRedirects = false // a redirect could leave the allowed host
                    request.headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
                    request.body?.let { b -> conn.doOutput = true; conn.outputStream.use { it.write(b) } }
                    val status = conn.responseCode
                    val stream = if (status >= 400) conn.errorStream else conn.inputStream
                    val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
                    log.record(PrivacyEventKind.NETWORK, request.feature, host, allowed = true, detail = "HTTP $status")
                    NetworkResult.Success(status, bytes)
                } finally {
                    conn.disconnect()
                }
            } catch (e: java.io.IOException) {
                log.record(PrivacyEventKind.NETWORK, request.feature, host, allowed = true, detail = "failed: ${e.javaClass.simpleName}")
                NetworkResult.Failure(e.javaClass.simpleName)
            }
        }
    }
}
