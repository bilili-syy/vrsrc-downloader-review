package com.vrp.downloader.download

import java.io.File

data class InstallContentIndex(
    val downloadDir: File,
    val archiveParts: List<File>,
    val apkFiles: List<File>,
    val obbFiles: List<File>
) {
    val hasExtraData: Boolean get() = obbFiles.isNotEmpty()
}

object InstallContentScanner {
    fun scan(downloadDir: File): InstallContentIndex {
        val archiveParts = mutableListOf<File>()
        val apkFiles = mutableListOf<File>()
        val obbFiles = mutableListOf<File>()

        fun visit(file: File) {
            if (file.isDirectory) {
                file.listFiles()?.forEach { visit(it) }
                return
            }
            val name = file.name.lowercase()
            if (file.parentFile?.absolutePath == downloadDir.absolutePath && isArchiveStart(name)) {
                archiveParts.add(file)
            }
            when {
                name.endsWith(".apk") -> apkFiles.add(file)
                name.endsWith(".obb") -> obbFiles.add(file)
            }
        }

        if (downloadDir.exists()) visit(downloadDir)
        return InstallContentIndex(
            downloadDir = downloadDir,
            archiveParts = archiveParts.sortedBy { it.name },
            apkFiles = apkFiles.sortedBy { it.absolutePath },
            obbFiles = obbFiles.sortedBy { it.absolutePath }
        )
    }

    private fun isArchiveStart(name: String): Boolean {
        return name.endsWith(".7z.001") || (name.endsWith(".7z") && !name.contains(".7z."))
    }
}
