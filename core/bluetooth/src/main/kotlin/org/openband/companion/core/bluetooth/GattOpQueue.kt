package org.openband.companion.core.bluetooth

import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout

/** An operation exceeded its time budget. [op] is a short name such as "connect"; never contains addresses. */
class OpTimeoutException(val op: String, val timeoutMs: Long) : Exception("GATT operation '$op' timed out after $timeoutMs ms")

/** A GATT call failed with a platform status (133, 8, 19, 22 ...). */
class GattException(val status: Int, message: String = "GATT status $status") : Exception(message)

/** Per-operation time budgets. */
data class BleTimeouts(
    val connectMs: Long = 15_000,
    val discoveryMs: Long = 10_000,
    val mtuMs: Long = 5_000,
    val readMs: Long = 5_000,
    /** Targeted scan-by-address used before a reconnection attempt. */
    val scanMs: Long = 10_000,
)

/**
 * Android allows exactly one outstanding GATT operation per connection. This queue serialises them
 * (FIFO; [Mutex] is fair) and gives each a timeout. A timed-out or cancelled operation releases the
 * queue; the caller is expected to close the link, which fails any late callback harmlessly.
 */
class GattOpQueue {
    private val mutex = Mutex()

    suspend fun <T> run(name: String, timeoutMs: Long, block: suspend () -> T): T = mutex.withLock {
        try {
            withTimeout(timeoutMs) { block() }
        } catch (e: TimeoutCancellationException) {
            throw OpTimeoutException(name, timeoutMs)
        }
    }
}
