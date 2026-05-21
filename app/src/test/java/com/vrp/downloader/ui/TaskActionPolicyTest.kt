package com.vrp.downloader.ui

import com.vrp.downloader.data.DownloadTask
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskActionPolicyTest {
    @Test
    fun activeTasksShowCancelAction() {
        listOf(
            DownloadTask.State.QUEUED,
            DownloadTask.State.DOWNLOADING,
            DownloadTask.State.EXTRACTING,
            DownloadTask.State.INSTALLING
        ).forEach { state ->
            assertTrue(TaskActionPolicy.showCancelAction(state))
        }
    }

    @Test
    fun finishedTasksHideItemAction() {
        listOf(
            DownloadTask.State.DONE,
            DownloadTask.State.FAILED
        ).forEach { state ->
            assertFalse(TaskActionPolicy.showCancelAction(state))
        }
    }
}
