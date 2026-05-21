package com.vrp.downloader.download

object ArchiveProgressTracker {
    private const val MERGE_START = 20
    private const val MERGE_END = 35
    private const val EXTRACT_START = 35
    private const val EXTRACT_END = 79

    fun mergePercent(doneBytes: Long, totalBytes: Long): Int {
        return mapRange(MERGE_START, MERGE_END, doneBytes, totalBytes)
    }

    fun extractPercent(doneBytes: Long, totalBytes: Long): Int {
        return mapRange(EXTRACT_START, EXTRACT_END, doneBytes, totalBytes)
    }

    fun displayPercent(doneBytes: Long, totalBytes: Long): Int {
        return mapRange(0, 100, doneBytes, totalBytes)
    }

    private fun mapRange(start: Int, end: Int, doneBytes: Long, totalBytes: Long): Int {
        if (totalBytes <= 0L) return start
        val done = doneBytes.coerceIn(0L, totalBytes)
        val span = end - start
        return start + ((done * span) / totalBytes).toInt()
    }
}
