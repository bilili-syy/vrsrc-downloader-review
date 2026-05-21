package com.vrp.downloader.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ArchiveExtractionPlannerTest {
    @Test
    fun prefersSevenZipBindingAndSkipsMergeForSplitArchive() {
        val parts = listOf(
            File("game.7z.001"),
            File("game.7z.002")
        )

        val plan = ArchiveExtractionPlanner.plan(
            hasSevenZipBinding = true,
            archiveParts = parts
        )

        assertEquals(ArchiveExtractionEngine.SEVEN_ZIP_BINDING, plan.engine)
        assertFalse(plan.mergeSplitArchive)
    }

    @Test
    fun fallsBackToCommonsAndKeepsSplitMergeWhenBindingMissing() {
        val parts = listOf(
            File("game.7z.001"),
            File("game.7z.002")
        )

        val plan = ArchiveExtractionPlanner.plan(
            hasSevenZipBinding = false,
            archiveParts = parts
        )

        assertEquals(ArchiveExtractionEngine.COMMONS_COMPRESS, plan.engine)
        assertTrue(plan.mergeSplitArchive)
    }
}
