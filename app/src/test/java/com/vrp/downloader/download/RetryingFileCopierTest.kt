package com.vrp.downloader.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class RetryingFileCopierTest {
    @Test
    fun retriesUntilOperationSucceeds() {
        val attempts = AtomicInteger(0)

        val result = RetryingFileCopier.run(maxAttempts = 3, retryDelayMs = 0L) {
            attempts.incrementAndGet() >= 3
        }

        assertTrue(result)
        assertEquals(3, attempts.get())
    }

    @Test
    fun failsAfterMaxAttempts() {
        val attempts = AtomicInteger(0)

        val result = RetryingFileCopier.run(maxAttempts = 2, retryDelayMs = 0L) {
            attempts.incrementAndGet()
            false
        }

        assertFalse(result)
        assertEquals(2, attempts.get())
    }
}
