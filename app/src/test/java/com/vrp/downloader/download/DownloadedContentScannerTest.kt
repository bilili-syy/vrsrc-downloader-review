package com.vrp.downloader.download

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DownloadedContentScannerTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun requiresExtractionWhenArchiveExistsEvenIfApkAlreadyPresent() {
        val dir = temp.newFolder("game")
        File(dir, "game.apk").writeText("apk")
        File(dir, "game.7z.001").writeText("archive-part")

        assertTrue(DownloadedContentScanner.shouldExtractArchives(dir))
    }

    @Test
    fun skipsExtractionWhenArchiveMarkerMatchesCurrentArchiveParts() {
        val dir = temp.newFolder("game")
        File(dir, "game.7z.001").writeText("archive-part")
        File(dir, "extracted").mkdirs()

        DownloadedContentScanner.markExtractionComplete(dir)

        assertFalse(DownloadedContentScanner.shouldExtractArchives(dir))
    }

    @Test
    fun requiresExtractionAgainWhenArchivePartChangesAfterMarker() {
        val dir = temp.newFolder("game")
        val part = File(dir, "game.7z.001")
        part.writeText("archive-part")
        File(dir, "extracted").mkdirs()
        DownloadedContentScanner.markExtractionComplete(dir)

        part.appendText("changed")

        assertTrue(DownloadedContentScanner.shouldExtractArchives(dir))
    }
}
