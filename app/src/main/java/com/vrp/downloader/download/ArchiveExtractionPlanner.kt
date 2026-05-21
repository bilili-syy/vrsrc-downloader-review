package com.vrp.downloader.download

import java.io.File

enum class ArchiveExtractionEngine {
    SEVEN_ZIP_BINDING,
    COMMONS_COMPRESS
}

data class ArchiveExtractionPlan(
    val engine: ArchiveExtractionEngine,
    val mergeSplitArchive: Boolean
)

object ArchiveExtractionPlanner {
    fun plan(hasSevenZipBinding: Boolean, archiveParts: List<File>): ArchiveExtractionPlan {
        val isSplitArchive = archiveParts.size > 1 || archiveParts.any { it.name.endsWith(".7z.001") }
        if (hasSevenZipBinding) {
            return ArchiveExtractionPlan(
                engine = ArchiveExtractionEngine.SEVEN_ZIP_BINDING,
                mergeSplitArchive = false
            )
        }
        return ArchiveExtractionPlan(
            engine = ArchiveExtractionEngine.COMMONS_COMPRESS,
            mergeSplitArchive = isSplitArchive
        )
    }
}
