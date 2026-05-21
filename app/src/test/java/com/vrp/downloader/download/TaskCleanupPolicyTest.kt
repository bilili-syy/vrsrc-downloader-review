package com.vrp.downloader.download

import com.vrp.downloader.data.DownloadTask
import com.vrp.downloader.data.TaskSnapshot
import com.vrp.downloader.data.VrpGame
import org.junit.Assert.assertEquals
import org.junit.Test

class TaskCleanupPolicyTest {
    @Test
    fun keepsOnlyActiveTasksWhenCleaningFinishedEntries() {
        val game = VrpGame("Game", "Release", "pkg", "1")
        val active = TaskSnapshot(game, "hash1", DownloadTask.State.DOWNLOADING, 50, "下载中")
        val done = TaskSnapshot(game, "hash2", DownloadTask.State.DONE, 100, "完成")
        val failed = TaskSnapshot(game, "hash3", DownloadTask.State.FAILED, 100, "失败")

        val kept = TaskCleanupPolicy.keepActiveTasks(listOf(active, done, failed))

        assertEquals(listOf(active), kept)
    }
}
