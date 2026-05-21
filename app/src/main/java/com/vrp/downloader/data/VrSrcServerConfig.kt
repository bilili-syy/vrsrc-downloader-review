package com.vrp.downloader.data

import com.vrp.downloader.BuildConfig
import java.net.HttpURLConnection

data class VrSrcServerConfig(
    val apiKey: String,
    val apiHeader: String,
    val downloadBaseUrl: String
) {
    val normalizedDownloadBaseUrl: String
        get() = downloadBaseUrl.trim().trimEnd('/') + "/"

    val canDownloadProtectedContent: Boolean
        get() = apiKey.trim().isNotEmpty() && apiHeader.trim().isNotEmpty() && downloadBaseUrl.trim().isNotEmpty()

    fun applyTo(connection: HttpURLConnection) {
        val headerName = apiHeader.trim()
        val headerValue = apiKey.trim()
        if (headerName.isNotEmpty() && headerValue.isNotEmpty()) {
            connection.setRequestProperty(headerName, headerValue)
        }
    }

    fun rcloneHeaderArgs(): List<String> {
        if (!canDownloadProtectedContent) return emptyList()
        return listOf("--http-headers", "${apiHeader.trim()},${apiKey.trim()}")
    }
}

object VrSrcServerConfigProvider {
    fun current(): VrSrcServerConfig = VrSrcServerConfig(
        apiKey = BuildConfig.VRSRC_API_KEY,
        apiHeader = BuildConfig.VRSRC_API_HEADER,
        downloadBaseUrl = BuildConfig.VRSRC_DOWNLOAD_BASE_URL
    )
}
