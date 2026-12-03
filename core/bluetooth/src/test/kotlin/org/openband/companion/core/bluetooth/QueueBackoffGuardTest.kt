package org.openband.companion.core.bluetooth

import kotlin.random.Random
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class QueueBackoffGuardTest {
    @Test fun opsRunOneAtATimeInFifoOrder() = runTest {
        val q = GattOpQueue()
        val log = mutableListOf<String>()
        val a = async { q.run("a", 5_000) { log += "a-start"; delay(100); log += "a-end" } }
        val b = async { q.run("b", 5_000) { log += "b-start"; delay(100); log += "b-end" } }
        runCurrent()
        assertEquals(listOf("a-start"), log)
        a.await(); b.await()
        assertEquals(listOf("a-start", "a-end", "b-start", "b-end"), log)
        assertEquals(200, currentTime)
    }

    @Test fun timeoutThrowsNamedExceptionAndReleasesTheQueue() = runTest {
        val q = GattOpQueue()
        val slow = async { runCatching { q.run("connect", 15_000) { awaitCancellation() } } }
        val next = async { q.run("read", 5_000) { "ok" } }
        advanceTimeBy(14_999); runCurrent()
        assertFalse(slow.isCompleted)
        advanceTimeBy(2); runCurrent()
        val ex = slow.await().exceptionOrNull() as OpTimeoutException
        assertEquals("connect", ex.op)
        assertEquals(15_000, ex.timeoutMs)
        assertEquals("ok", next.await())
    }

    @Test fun defaultTimeoutsMatchSpec() {
        val t = BleTimeouts()
        assertEquals(15_000, t.connectMs); assertEquals(10_000, t.discoveryMs); assertEquals(5_000, t.mtuMs); assertEquals(5_000, t.readMs)
    }

    @Test fun nominalScheduleDoublesAndCapsAtFiveMinutes() {
        val p = BackoffPolicy()
        assertEquals(listOf(2_000L, 4_000, 8_000, 16_000, 32_000, 64_000, 128_000, 256_000, 300_000, 300_000), (0..9).map { p.nominalDelayMs(it) })
    }

    @Test fun jitterStaysWithinBoundsAndNeverExceedsCap() {
        val p = BackoffPolicy()
        val r = Random(42)
        repeat(500) { attempt ->
            val n = p.nominalDelayMs(attempt % 12)
            val d = p.delayMs(attempt % 12, r)
            assertTrue("d=$d n=$n", d >= (n * 0.8).toLong() && d <= minOf(p.maxMs, (n * 1.2).toLong() + 1))
        }
    }

    @Test fun exhaustsAfterMaxAttempts() {
        val p = BackoffPolicy(maxAttempts = 3)
        assertFalse(p.exhausted(2)); assertTrue(p.exhausted(3))
    }

    @Test fun inboundGuardBounds() {
        assertFalse(InboundGuard.acceptNotification(null))
        assertFalse(InboundGuard.acceptNotification(ByteArray(0)))
        assertTrue(InboundGuard.acceptNotification(ByteArray(512)))
        assertFalse(InboundGuard.acceptNotification(ByteArray(513)))
        assertNull(InboundGuard.formatVersion(byteArrayOf(1, 2)))
        assertNull(InboundGuard.formatVersion(ByteArray(33)))
        assertEquals("1.2.255", InboundGuard.formatVersion(byteArrayOf(1, 2, -1, 9)))
    }

    @Test fun logRedaction() {
        assertEquals("XX:XX:XX:XX:EE:FF", BleLog.redactAddress("AA:BB:CC:DD:EE:FF"))
        assertEquals("<none>", BleLog.redactAddress(null))
        assertEquals("<4 bytes>", BleLog.describeBytes(byteArrayOf(1, 2, 3, 4)))
        try { BleLog.describeBytes(byteArrayOf(9)).also { assertFalse(it.contains("9")) } } catch (e: Exception) { fail() }
    }
}
