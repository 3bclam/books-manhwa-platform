package com.booksmanhwa.platform.core.network

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Per-domain token-bucket rate limiter with an injectable monotonic millisecond
 * clock for deterministic, sleep-free unit testing.
 */
class DomainRateLimiter(
    private val capacity: Int = 5,
    private val refillPerSecond: Double = 2.0,
    private val nowMillis: () -> Long = { System.nanoTime() / 1_000_000L },
    private val sleepMillis: suspend (Long) -> Unit = { delay(it) }
) {
    init {
        require(capacity >= 1) { "capacity must be >= 1" }
        require(refillPerSecond > 0.0) { "refillPerSecond must be > 0" }
    }

    private data class Bucket(var tokens: Double, var lastRefillMs: Long)

    private val mutex = Mutex()
    private val buckets = HashMap<String, Bucket>()

    suspend fun acquire(domain: String) {
        val key = domain.lowercase()
        while (true) {
            val waitMs = mutex.withLock {
                val now = nowMillis()
                val bucket = buckets.getOrPut(key) { Bucket(capacity.toDouble(), now) }
                val elapsedMs = (now - bucket.lastRefillMs).coerceAtLeast(0L)
                val refilled = (elapsedMs / 1000.0) * refillPerSecond
                bucket.tokens = (bucket.tokens + refilled).coerceAtMost(capacity.toDouble())
                bucket.lastRefillMs = now
                if (bucket.tokens >= 1.0) {
                    bucket.tokens -= 1.0
                    0L
                } else {
                    val deficit = 1.0 - bucket.tokens
                    kotlin.math.ceil((deficit / refillPerSecond) * 1000.0).toLong().coerceAtLeast(1L)
                }
            }
            if (waitMs == 0L) return
            sleepMillis(waitMs)
        }
    }
}
