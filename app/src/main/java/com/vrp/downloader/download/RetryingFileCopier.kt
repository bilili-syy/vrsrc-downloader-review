package com.vrp.downloader.download

object RetryingFileCopier {
    fun run(maxAttempts: Int, retryDelayMs: Long, operation: () -> Boolean): Boolean {
        repeat(maxAttempts.coerceAtLeast(1)) { attempt ->
            if (operation()) return true
            if (attempt < maxAttempts - 1 && retryDelayMs > 0L) {
                Thread.sleep(retryDelayMs)
            }
        }
        return false
    }
}
