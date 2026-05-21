package com.vrp.downloader.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DownloadedFilesManagerTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun listsDownloadedGameFoldersWithRecursiveSize() {
        val root = temp.newFolder("downloads")
        val gameDir = File(root, "Game One")
        val nested = File(gameDir, "extracted")
        nested.mkdirs()
        File(gameDir, "base.apk").writeBytes(ByteArray(12))
        File(nested, "main.1.pkg.obb").writeBytes(ByteArray(34))

        val folders = DownloadedFilesManager.listFolders(root)

        assertEquals(1, folders.size)
        assertEquals("Game One", folders.first().name)
        assertEquals(46, folders.first().sizeBytes)
    }

    @Test
    fun deletesSelectedDownloadedFolder() {
        val root = temp.newFolder("downloads")
        val gameDir = File(root, "Game One")
        gameDir.mkdirs()
        File(gameDir, "base.apk").writeText("apk")
        val folder = DownloadedFolder(gameDir.name, gameDir.absolutePath, 3, gameDir.lastModified())

        assertTrue(DownloadedFilesManager.deleteFolder(folder))
        assertFalse(gameDir.exists())
    }

    @Test
    fun cacheInvalidatesWhenDownloadedFolderIsDeleted() {
        val root = temp.newFolder("downloads")
        val gameDir = File(root, "Game One")
        gameDir.mkdirs()
        File(gameDir, "base.apk").writeText("apk")

        assertEquals(1, DownloadedFilesManager.listFolders(root).size)
        assertTrue(gameDir.deleteRecursively())

        assertEquals(0, DownloadedFilesManager.listFolders(root).size)
    }
}
