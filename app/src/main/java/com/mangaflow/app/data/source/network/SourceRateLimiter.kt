package com.mangaflow.app.data.source.network

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Lightweight coroutine-friendly per-source interval rate limiter that spaces out rapid requests
 * (such as catalog pagination or quick detail opens) before hitting remote HTTP 429 limits.
 */
class SourceRateLimiter(
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
    private val delayFn: suspend (Long) -> Unit = { ms -> delay(ms) }
) {
    private class Bucket {
        val mutex = Mutex()
        var lastRequestAtMillis: Long = 0L
    }

    private val buckets = ConcurrentHashMap<String, Bucket>()

    suspend fun acquire(sourceKey: String, minIntervalMillis: Long) {
        if (minIntervalMillis <= 0L) return
        val bucket = buckets.computeIfAbsent(sourceKey) { Bucket() }
        bucket.mutex.withLock {
            val now = clockMillis()
            if (bucket.lastRequestAtMillis > 0L) {
                val elapsed = now - bucket.lastRequestAtMillis
                val waitMs = minIntervalMillis - elapsed
                if (waitMs > 0L) {
                    delayFn(waitMs)
                }
            }
            bucket.lastRequestAtMillis = clockMillis()
        }
    }

    companion object {
        /** Global shared rate limiter used across default connector instances. */
        val Shared: SourceRateLimiter = SourceRateLimiter()
    }
}
