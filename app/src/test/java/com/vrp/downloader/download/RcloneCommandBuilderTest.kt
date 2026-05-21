package com.vrp.downloader.download

import com.vrp.downloader.data.VrSrcServerConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RcloneCommandBuilderTest {
    @Test
    fun commandUsesConservativeBandwidthSettings() {
        val command = RcloneCommandBuilder.buildCopyCommand(
            rclonePath = "/data/local/tmp/rclone",
            folderHash = "abc123",
            outputDir = "/storage/emulated/0/download/VRP_Downloads/Game",
            serverConfig = VrSrcServerConfig(
                apiKey = "Bearer key",
                apiHeader = "Authorization",
                downloadBaseUrl = "https://download.vrsrc.fyi/"
            )
        )

        assertTrue(command.containsAll(listOf("--transfers", "1")))
        assertTrue(command.containsAll(listOf("--multi-thread-streams", "2")))
        assertTrue(command.containsAll(listOf("--buffer-size", "8M")))
        assertTrue(command.containsAll(listOf("--http-headers", "Authorization,Bearer key")))
    }

    @Test
    fun commandPointsOnlyToConfiguredVrSrcDownloadBase() {
        val command = RcloneCommandBuilder.buildCopyCommand(
            rclonePath = "rclone",
            folderHash = "hash",
            outputDir = "/tmp/out",
            serverConfig = VrSrcServerConfig(
                apiKey = "k",
                apiHeader = "X-API-Key",
                downloadBaseUrl = "https://download.vrsrc.fyi/base"
            )
        )

        assertEquals(":http:/hash/", command[2])
        assertEquals("https://download.vrsrc.fyi/base/", command[5])
    }
}
