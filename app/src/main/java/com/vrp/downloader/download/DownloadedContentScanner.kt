package com.vrp.downloader.download

import java.io.File

object DownloadedContentScanner {
    private const val EXTRACTION_MARKER = ".extract.ok"

    fun shouldExtractArchives(downloadDir: File): Boolean {
        val archiveParts = archiveStartFiles(downloadDir)
        if (archiveParts.isEmpty()) return false
        val marker = File(downloadDir, EXTRACTION_MARKER)
        val extractedDir = File(downloadDir, "extracted")
        if (!marker.exists() || !extractedDir.exists()) return true
        return marker.readText() != archiveFingerprint(archiveParts)
    }

    fun markExtractionComplete(downloadDir: File) {
        File(downloadDir, EXTRACTION_MARKER).writeText(archiveFingerprint(archiveStartFiles(downloadDir)))
    }

    fun clearExtractionMarker(downloadDir: File) {
        File(downloadDir, EXTRACTION_MARKER).delete()
    }

    fun archiveStartFiles(downloadDir: File): List<File> {
        return downloadDir.listFiles()?.filter {
            it.isFile && (it.name.endsWith(".7z.001") || (it.name.endsWith(".7z") && !it.name.contains(".7z.")))
        }?.sortedBy { it.name } ?: emptyList()
    }

    private fun archiveFingerprint(parts: List<File>): String {
        return parts.joinToString("\n") { "${it.name}:${it.length()}:${it.lastModified()}" }
    }
}
