package com.vrp.downloader.download

import com.vrp.downloader.data.VrSrcServerConfig

object RcloneCommandBuilder {
    fun buildCopyCommand(
        rclonePath: String,
        folderHash: String,
        outputDir: String,
        serverConfig: VrSrcServerConfig
    ): MutableList<String> {
        val remotePath = ":http:/$folderHash/"
        return mutableListOf(
            rclonePath, "copy", remotePath, outputDir,
            "--http-url", serverConfig.normalizedDownloadBaseUrl,
            "--transfers", "1",
            "--multi-thread-streams", "2",
            "--buffer-size", "8M",
            "--low-level-retries", "3", "--retries", "2",
            "--contimeout", "30s", "--timeout", "600s",
            "--stats", "5s", "--stats-log-level", "NOTICE", "-v"
        ).apply {
            addAll(serverConfig.rcloneHeaderArgs())
        }
    }
}
