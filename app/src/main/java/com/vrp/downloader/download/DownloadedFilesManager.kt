package com.vrp.downloader.download

import com.vrp.downloader.data.Config
import java.io.File

data class DownloadedFolder(
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val lastModified: Long
)

object DownloadedFilesManager {
    private data class CacheEntry(
        val rootPath: String,
        val signature: String,
        val folders: List<DownloadedFolder>
    )

    private val lock = Any()
    private var cache: CacheEntry? = null

    fun listFolders(root: File = File(Config.DOWNLOAD_DIR)): List<DownloadedFolder> {
        if (!root.exists()) return emptyList()
        val signature = rootSignature(root)
        synchronized(lock) {
            val current = cache
            if (current != null && current.rootPath == root.absolutePath && current.signature == signature) {
                return current.folders
            }
        }

        val folders = root.listFiles()
            ?.filter { it.isDirectory }
            ?.map { dir ->
                DownloadedFolder(
                    name = dir.name,
                    path = dir.absolutePath,
                    sizeBytes = recursiveSize(dir),
                    lastModified = dir.lastModified()
                )
            }
            ?.sortedByDescending { it.lastModified }
            ?: emptyList()

        synchronized(lock) {
            cache = CacheEntry(root.absolutePath, signature, folders)
        }
        return folders
    }

    fun deleteFolder(folder: DownloadedFolder): Boolean {
        val dir = File(folder.path)
        val deleted = !dir.exists() || dir.deleteRecursively()
        if (deleted) clearCache()
        return deleted
    }

    fun deleteGameFolder(gameName: String, root: File = File(Config.DOWNLOAD_DIR)): Boolean {
        return deleteFolder(DownloadedFolder(gameName, File(root, gameName).absolutePath, 0, 0))
    }

    fun formatBytes(bytes: Long): String {
        val gb = bytes / (1024.0 * 1024.0 * 1024.0)
        val mb = bytes / (1024.0 * 1024.0)
        return if (gb >= 1.0) "%.2f GB".format(gb) else "%.1f MB".format(mb)
    }

    fun clearCache() {
        synchronized(lock) { cache = null }
    }

    private fun rootSignature(root: File): String {
        return root.listFiles()
            ?.filter { it.isDirectory }
            ?.sortedBy { it.name }
            ?.joinToString("|") { dir ->
                val childCount = dir.list()?.size ?: 0
                "${dir.name}:${dir.lastModified()}:$childCount"
            }
            ?: ""
    }

    private fun recursiveSize(file: File): Long {
        if (file.isFile) return file.length()
        return file.listFiles()?.sumOf { recursiveSize(it) } ?: 0L
    }
}
