package com.vrp.downloader.download

import org.junit.Assert.assertEquals
import org.junit.Test

class ArchiveProgressTrackerTest {
    @Test
    fun mapsMergeBytesIntoMergeRange() {
        assertEquals(20, ArchiveProgressTracker.mergePercent(0, 100))
        assertEquals(27, ArchiveProgressTracker.mergePercent(50, 100))
        assertEquals(35, ArchiveProgressTracker.mergePercent(100, 100))
    }

    @Test
    fun mapsExtractBytesIntoExtractRange() {
        assertEquals(35, ArchiveProgressTracker.extractPercent(0, 100))
        assertEquals(46, ArchiveProgressTracker.extractPercent(25, 100))
        assertEquals(79, ArchiveProgressTracker.extractPercent(100, 100))
    }

    @Test
    fun zeroTotalFallsBackToRangeStart() {
        assertEquals(20, ArchiveProgressTracker.mergePercent(10, 0))
        assertEquals(35, ArchiveProgressTracker.extractPercent(10, 0))
    }
}
