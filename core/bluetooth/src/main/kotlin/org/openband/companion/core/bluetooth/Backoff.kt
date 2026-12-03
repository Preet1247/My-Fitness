package org.openband.companion.core.bluetooth

import kotlin.random.Random

/**
 * Exponential reconnect schedule: 2 s, 4 s, 8 s ... capped at [maxMs] (5 min), each delay spread by +/- [jitter]
 * so several phones/bands do not retry in lock-step. The original Mi Fitness app's own timings were NOT
 * extracted (class names are obfuscated; UNKNOWN), so these numbers are OpenBand's own choice.
 */
data class BackoffPolicy(
    val baseMs: Long = 2_000,
    val maxMs: Long = 300_000,
    val factor: Double = 2.0,
    val jitter: Double = 0.2,
    /** After this many consecutive failed attempts, stop retrying until the user acts. */
    val maxAttempts: Int = 12,
) {
    init { require(baseMs > 0 && maxMs >= baseMs && factor >= 1.0 && jitter in 0.0..1.0 && maxAttempts > 0) }

    /** Un-jittered delay before retry number [attempt] (0 = first retry). */
    fun nominalDelayMs(attempt: Int): Long {
        var d = baseMs.toDouble()
        repeat(attempt.coerceAtLeast(0)) { d = (d * factor).coerceAtMost(maxMs.toDouble()) }
        return d.toLong().coerceAtMost(maxMs)
    }

    fun delayMs(attempt: Int, random: Random): Long {
        val nominal = nominalDelayMs(attempt)
        if (jitter == 0.0) return nominal
        val spread = (nominal * jitter).toLong()
        val j = if (spread == 0L) 0L else random.nextLong(-spread, spread + 1)
        return (nominal + j).coerceIn(1L, maxMs)
    }

    fun exhausted(attempt: Int): Boolean = attempt >= maxAttempts
}
