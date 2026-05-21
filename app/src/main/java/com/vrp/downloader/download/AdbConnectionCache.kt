package com.vrp.downloader.download

data class CachedAdbTarget(
    val target: String,
    val cachedAtMs: Long
)

object AdbConnectionCache {
    private const val CACHE_TTL_MS = 15_000L

    fun shouldReuse(cache: CachedAdbTarget?, nowMs: Long, isTargetAlive: Boolean): Boolean {
        if (cache == null) return false
        return isTargetAlive && nowMs - cache.cachedAtMs <= CACHE_TTL_MS
    }
}
