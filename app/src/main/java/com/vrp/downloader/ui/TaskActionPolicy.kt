package com.vrp.downloader.ui

import com.vrp.downloader.data.DownloadTask

object TaskActionPolicy {
    fun showCancelAction(state: DownloadTask.State): Boolean = when (state) {
        DownloadTask.State.QUEUED,
        DownloadTask.State.DOWNLOADING,
        DownloadTask.State.EXTRACTING,
        DownloadTask.State.INSTALLING -> true
        DownloadTask.State.DONE,
        DownloadTask.State.FAILED -> false
    }
}
