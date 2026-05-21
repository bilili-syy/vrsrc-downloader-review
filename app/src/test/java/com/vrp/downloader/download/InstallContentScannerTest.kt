package com.vrp.downloader.download

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class InstallContentScannerTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun scansArchiveApkAndObbInOnePass() {
        val root = temp.newFolder("game")
        File(root, "base.7z.001").writeText("archive")
        File(root, "base.apk").writeText("apk")
        val nested = File(root, "extracted/assets")
        nested.mkdirs()
        File(nested, "main.obb").writeText("obb")

        val index = InstallContentScanner.scan(root)

        assertEquals(1, index.archiveParts.size)
        assertEquals(1, index.apkFiles.size)
        assertEquals(1, index.obbFiles.size)
    }
}
