package com.vrp.downloader.download

import com.vrp.downloader.data.DownloadTask
import com.vrp.downloader.data.TaskSnapshot

object TaskCleanupPolicy {
    fun isFinished(state: DownloadTask.State): Boolean {
        return state == DownloadTask.State.DONE || state == DownloadTask.State.FAILED
    }

    fun keepActiveTasks(tasks: List<TaskSnapshot>): List<TaskSnapshot> {
        return tasks.filterNot { isFinished(it.state) }
    }
}
