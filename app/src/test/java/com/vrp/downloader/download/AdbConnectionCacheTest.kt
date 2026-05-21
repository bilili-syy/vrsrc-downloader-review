package com.vrp.downloader.download

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdbConnectionCacheTest {
    @Test
    fun reusesRecentAliveTarget() {
        val cache = CachedAdbTarget("127.0.0.1:5555", 1_000L)

        assertTrue(AdbConnectionCache.shouldReuse(cache, nowMs = 5_000L, isTargetAlive = true))
    }

    @Test
    fun doesNotReuseExpiredOrDeadTarget() {
        val cache = CachedAdbTarget("127.0.0.1:5555", 1_000L)

        assertFalse(AdbConnectionCache.shouldReuse(cache, nowMs = 30_000L, isTargetAlive = true))
        assertFalse(AdbConnectionCache.shouldReuse(cache, nowMs = 5_000L, isTargetAlive = false))
    }
}
