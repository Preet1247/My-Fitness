package org.openband.companion.core.network

import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.openband.companion.core.privacy.NetworkMode
import org.openband.companion.core.privacy.PrivacyLog

class NetworkGatewayTest {
    private fun gateway(mode: NetworkMode, log: PrivacyLog, features: Set<String> = setOf("test")) =
        HttpUrlConnectionGateway({ mode }, features, log)

    @Test fun offlineRefusesEverythingAndLogsIt() = runTest {
        val log = PrivacyLog()
        val r = gateway(NetworkMode.OFFLINE, log).execute(NetworkRequest("https://example.invalid/secret?q=1", "test"))
        assertTrue(r is NetworkResult.Refused)
        val e = log.entries.value.single()
        assertFalse(e.allowed)
        assertEquals("example.invalid", e.target) // host only, no path or query
        assertFalse(e.detail.contains("secret"))
    }

    @Test fun unlistedFeatureIsRefusedEvenWhenOnline() = runTest {
        val log = PrivacyLog()
        val r = gateway(NetworkMode.ONLINE, log).execute(NetworkRequest("https://example.invalid/", "other"))
        assertTrue(r is NetworkResult.Refused)
        assertFalse(log.entries.value.single().allowed)
    }

    @Test fun onlineRequiresHttps() {
        val req = NetworkRequest("http://example.invalid/", "test")
        assertEquals("ONLINE mode requires https", NetworkPolicy.refusalReason(NetworkMode.ONLINE, setOf("test"), req))
    }

    @Test fun localNetworkRefusesPublicHostsWithoutDns() {
        val req = NetworkRequest("http://example.com/", "test")
        assertEquals("host is not on the local network", NetworkPolicy.refusalReason(NetworkMode.LOCAL_NETWORK, setOf("test"), req))
        assertTrue(NetworkPolicy.isLocalHost("192.168.1.5"))
        assertTrue(NetworkPolicy.isLocalHost("127.0.0.1"))
        assertTrue(NetworkPolicy.isLocalHost("printer.local"))
        assertFalse(NetworkPolicy.isLocalHost("8.8.8.8"))
    }

    @Test fun localNetworkAllowsLoopbackAndLogsAllowed() = runTest {
        val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val t = thread {
            server.accept().use { c ->
                c.getInputStream().bufferedReader().readLine()
                c.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nok".toByteArray())
            }
        }
        try {
            val log = PrivacyLog()
            val r = gateway(NetworkMode.LOCAL_NETWORK, log)
                .execute(NetworkRequest("http://127.0.0.1:${server.localPort}/x", "test"))
            assertEquals("ok", String((r as NetworkResult.Success).body))
            assertTrue(log.entries.value.single().allowed)
        } finally {
            t.join(2000)
            server.close()
        }
    }

    @Test fun oversizedResponseIsRejectedNotBuffered() = runTest {
        val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        val t = thread {
            server.accept().use { c ->
                c.getInputStream().bufferedReader().readLine()
                c.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Length: 100\r\nConnection: close\r\n\r\n" + "x".repeat(100)).toByteArray())
            }
        }
        try {
            val log = PrivacyLog()
            val gw = HttpUrlConnectionGateway({ NetworkMode.LOCAL_NETWORK }, setOf("test"), log, maxResponseBytes = 10)
            val r = gw.execute(NetworkRequest("http://127.0.0.1:${server.localPort}/x", "test"))
            assertEquals(NetworkResult.Failure("ResponseTooLarge"), r)
        } finally {
            t.join(2000)
            server.close()
        }
    }
}
