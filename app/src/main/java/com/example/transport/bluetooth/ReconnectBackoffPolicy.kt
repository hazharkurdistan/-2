package com.example.transport.bluetooth

import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

/**
 * Exponential backoff with full jitter for BLE reconnection.
 * Uses a fast bounded retry for transient first-connection errors, then widens smoothly
 * to prevent battery drain or locking the Android Bluetooth stack.
 */
class ReconnectBackoffPolicy(
    private val initialDelayMs: Long = 1_000L,
    private val maxDelayMs: Long = 30_000L,
    private val multiplier: Double = 1.8,
    private val maxAttempts: Int = 12,
    private val jitterFraction: Double = 0.25,
    private val random: Random = Random.Default
) {
    private var attempt: Int = 0

    val currentAttempt: Int get() = attempt

    fun nextDelayMs(): Long? {
        if (attempt >= maxAttempts) return null
        val exp = initialDelayMs * multiplier.pow(attempt.toDouble())
        val capped = min(exp.toLong(), maxDelayMs)
        val jitterRange = (capped * jitterFraction).toLong().coerceAtLeast(1L)
        val jitter = random.nextLong(-jitterRange, jitterRange + 1)
        attempt++
        return (capped + jitter).coerceIn(500L, maxDelayMs)
    }

    fun reset() {
        attempt = 0
    }
}
