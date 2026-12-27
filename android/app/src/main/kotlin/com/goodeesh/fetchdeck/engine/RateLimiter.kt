package com.goodeesh.fetchdeck.engine

import kotlinx.coroutines.delay

/**
 * Shared token-bucket bandwidth limiter across HTTP and HLS segment streams.
 * [bytesPerSecond] <= 0 means unlimited.
 */
class RateLimiter(@Volatile var bytesPerSecond: Long = 0L) {
    private val lock = Any()
    private var availableTokens: Double = 0.0
    private var lastRefillNs: Long = System.nanoTime()

    suspend fun acquire(bytes: Int) {
        val limit = bytesPerSecond
        if (limit <= 0L || bytes <= 0) return

        while (true) {
            val waitMs: Long
            synchronized(lock) {
                val now = System.nanoTime()
                val elapsedSec = ((now - lastRefillNs).coerceAtLeast(0L)) / 1_000_000_000.0
                lastRefillNs = now
                val currentLimit = bytesPerSecond
                if (currentLimit <= 0L) return
                availableTokens = (availableTokens + elapsedSec * currentLimit)
                    .coerceAtMost(currentLimit.toDouble())
                if (availableTokens >= bytes) {
                    availableTokens -= bytes
                    return
                }
                val deficit = bytes - availableTokens
                waitMs = ((deficit / currentLimit) * 1000.0).toLong().coerceIn(5L, 250L)
            }
            delay(waitMs)
        }
    }
}
