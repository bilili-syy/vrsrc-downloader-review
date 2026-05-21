package com.vrp.downloader.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VrSrcServerConfigTest {
    @Test
    fun blankKeyDisablesProtectedDownloads() {
        val config = VrSrcServerConfig(
            apiKey = " ",
            apiHeader = "Authorization",
            downloadBaseUrl = "https://download.vrsrc.fyi"
        )

        assertFalse(config.canDownloadProtectedContent)
        assertEquals(emptyList<String>(), config.rcloneHeaderArgs())
    }

    @Test
    fun configuredKeyProducesRcloneHeaderArgs() {
        val config = VrSrcServerConfig(
            apiKey = "Bearer abc123",
            apiHeader = "Authorization",
            downloadBaseUrl = "https://download.vrsrc.fyi"
        )

        assertTrue(config.canDownloadProtectedContent)
        assertEquals("https://download.vrsrc.fyi/", config.normalizedDownloadBaseUrl)
        assertEquals(
            listOf("--http-headers", "Authorization,Bearer abc123"),
            config.rcloneHeaderArgs()
        )
    }
}
