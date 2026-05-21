package com.vrp.downloader.download

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.StatFs
import android.util.Log
import com.vrp.downloader.data.Config
import com.vrp.downloader.data.DownloadTask
import com.vrp.downloader.data.TaskSnapshot
import com.vrp.downloader.data.VrSrcServerConfigProvider
import com.vrp.downloader.data.VrpGame
import com.vrp.downloader.util.RcloneHelper
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.*
import java.util.regex.Pattern

class DownloadManager(private val context: Context) {

    companion object {
        private const val TAG = "DownloadManager"
        private const val MAX_CONCURRENT = 1
    }

    private val mutex = Mutex()
    private val taskList = mutableListOf<DownloadTask>()
    private val _tasks = MutableStateFlow<List<TaskSnapshot>>(emptyList())
    val tasks: StateFlow<List<TaskSnapshot>> = _tasks

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var processingJob: Job? = null

    fun enqueue(game: VrpGame): DownloadTask {
        val hash = game.downloadHash
        synchronized(taskList) {
            val existing = taskList.find { it.game.packageName == game.packageName }
            if (existing != null) return existing

            val task = DownloadTask(game = game, hash = hash)
            taskList.add(task)
            notifyUpdate()
            startProcessing()
            return task
        }
    }

    fun getAllTasks(): List<DownloadTask> {
        synchronized(taskList) { return taskList.toList() }
    }

    private fun notifyUpdate() {
        synchronized(taskList) {
            _tasks.value = taskList.map { it.snapshot() }
        }
    }

    private fun startProcessing() {
        synchronized(this) {
            if (processingJob?.isActive == true) return
            processingJob = scope.launch {
                while (true) {
                    val next = synchronized(taskList) {
                        taskList.firstOrNull { it.state == DownloadTask.State.QUEUED }
                    } ?: break
                    val activeCount = synchronized(taskList) {
                        taskList.count {
                            it.state == DownloadTask.State.DOWNLOADING || it.state == DownloadTask.State.EXTRACTING
                        }
                    }
                    if (activeCount >= MAX_CONCURRENT) {
                        delay(1000)
                        continue
                    }
                    Log.d(TAG, "Processing task: ${next.game.name}, hash=${next.hash}")
                    processTask(next)
                }
                Log.d(TAG, "Processing queue empty")
            }
        }
    }

    fun cancel(packageName: String, deleteFiles: Boolean) {
        synchronized(taskList) {
            val task = taskList.find { it.game.packageName == packageName } ?: return
            task.cancelled = true
            task.process?.destroy()
            task.state = DownloadTask.State.FAILED
            task.message = "已取消"
            if (deleteFiles) {
                val dir = File(Config.DOWNLOAD_DIR, task.game.name)
                if (dir.exists() && dir.deleteRecursively()) DownloadedFilesManager.clearCache()
            }
            taskList.remove(task)
        }
        notifyUpdate()
        // 取消旧的 processingJob 让它重新启动，确保队列里下一个任务能被处理
        synchronized(this) {
            processingJob?.cancel()
            processingJob = null
        }
        startProcessing()
        val hasActive = synchronized(taskList) {
            taskList.any {
                it.state == DownloadTask.State.DOWNLOADING ||
                it.state == DownloadTask.State.EXTRACTING ||
                it.state == DownloadTask.State.QUEUED
            }
        }
        if (!hasActive) DownloadService.stop(context)
    }

    fun removeTask(packageName: String, deleteFiles: Boolean = false): Boolean {
        val removed = synchronized(taskList) {
            val task = taskList.find { it.game.packageName == packageName } ?: return false
            if (TaskCleanupPolicy.isFinished(task.state)) {
                if (deleteFiles) {
                    val dir = File(Config.DOWNLOAD_DIR, task.game.name)
                    if (dir.exists() && dir.deleteRecursively()) DownloadedFilesManager.clearCache()
                }
                taskList.remove(task)
                true
            } else {
                false
            }
        }
        if (removed) {
            notifyUpdate()
            stopServiceIfIdle()
        }
        return removed
    }

    fun clearFinishedTasks(): Int {
        val removed = synchronized(taskList) {
            val before = taskList.size
            taskList.removeAll { TaskCleanupPolicy.isFinished(it.state) }
            before - taskList.size
        }
        if (removed > 0) {
            notifyUpdate()
            stopServiceIfIdle()
        }
        return removed
    }

    fun shutdown() {
        scope.cancel()
    }

    private fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun getAvailableSpaceMB(): Long {
        return try {
            val stat = StatFs(Config.DOWNLOAD_DIR)
            stat.availableBytes / (1024 * 1024)
        } catch (_: Exception) {
            try {
                val stat = StatFs("/storage/emulated/0")
                stat.availableBytes / (1024 * 1024)
            } catch (_: Exception) { Long.MAX_VALUE }
        }
    }

    private suspend fun processTask(task: DownloadTask) {
        if (!isNetworkAvailable()) {
            task.state = DownloadTask.State.FAILED
            task.message = "❌ 无网络连接"
            notifyUpdate()
            return
        }

        val requiredMB = task.game.sizeMB.toLongOrNull() ?: 0
        if (requiredMB > 0) {
            val availableMB = getAvailableSpaceMB()
            // Need roughly 2x for download + extraction
            if (availableMB < requiredMB * 2) {
                task.state = DownloadTask.State.FAILED
                task.message = "❌ 磁盘空间不足 (需要${requiredMB * 2}MB, 可用${availableMB}MB)"
                notifyUpdate()
                return
            }
        }

        task.state = DownloadTask.State.DOWNLOADING
        task.message = "正在下载..."
        notifyUpdate()

        DownloadService.start(context)

        val pm = context.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
        val wakeLock = pm.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "vrp:download")
        val timeoutMs = maxOf(2L * 60 * 60 * 1000, (requiredMB / 2) * 60 * 1000)
            .coerceAtMost(6L * 60 * 60 * 1000)
        wakeLock.acquire(timeoutMs)

        try {
            val success = download(task)
            if (!success || task.cancelled) {
                if (!task.cancelled) {
                    task.state = DownloadTask.State.FAILED
                    notifyUpdate()
                }
                return
            }

            task.state = DownloadTask.State.EXTRACTING
            task.progress = 0
            task.message = "正在解压..."
            notifyUpdate()

            val installer = Installer(context)
            val result = installer.extractAndInstall(task) { progress, msg ->
                if (task.cancelled) return@extractAndInstall
                task.progress = progress
                task.message = msg
                notifyUpdate()
            }

            task.state = if (result.startsWith("✅")) DownloadTask.State.DONE else DownloadTask.State.FAILED
            task.message = result
            task.progress = 100
            notifyUpdate()

        } finally {
            if (wakeLock.isHeld) wakeLock.release()
            stopServiceIfIdle()
        }
    }

    private fun stopServiceIfIdle() {
        val hasActive = synchronized(taskList) {
            taskList.any {
                it.state == DownloadTask.State.DOWNLOADING ||
                it.state == DownloadTask.State.EXTRACTING ||
                it.state == DownloadTask.State.QUEUED
            }
        }
        if (!hasActive) DownloadService.stop(context)
    }

    private suspend fun download(task: DownloadTask): Boolean = withContext(Dispatchers.IO) {
        val downloadDir = File(Config.DOWNLOAD_DIR, task.game.name)
        downloadDir.mkdirs()

        val rclonePath = RcloneHelper.getRclonePath(context)
        if (rclonePath == null) {
            Log.e(TAG, "rclone not found!")
            task.message = "❌ 找不到 rclone"
            task.state = DownloadTask.State.FAILED
            notifyUpdate()
            return@withContext false
        }

        val serverConfig = VrSrcServerConfigProvider.current()
        if (!serverConfig.canDownloadProtectedContent) {
            task.message = "❌ 需要配置 vrSrc API Key 后才能下载"
            task.state = DownloadTask.State.FAILED
            notifyUpdate()
            return@withContext false
        }

        Log.d(TAG, "Starting download: rclone=$rclonePath, hash=${task.hash}, dir=${downloadDir.absolutePath}")

        val cmd = RcloneCommandBuilder.buildCopyCommand(
            rclonePath = rclonePath,
            folderHash = task.hash,
            outputDir = downloadDir.absolutePath,
            serverConfig = serverConfig
        )

        val pctPattern = Pattern.compile("(\\d+)%")
        val speedPattern = Pattern.compile("([\\d.]+)\\s*[MmKkGg]i?[Bb]?/s")
        val etaPattern = Pattern.compile("ETA\\s*(\\S+)")

        var process: Process? = null
        try {
            process = ProcessBuilder(cmd).redirectErrorStream(true).start()
            task.process = process
            val reader = process.inputStream.bufferedReader()
            reader.use { r ->
                var line = r.readLine()
                while (line != null) {
                    if (task.cancelled) {
                        process.destroy()
                        return@withContext false
                    }
                    if (line.contains("%")) {
                        val pctMatch = pctPattern.matcher(line)
                        if (pctMatch.find()) {
                            val pct = pctMatch.group(1)?.toIntOrNull() ?: 0
                            if (pct in 1..100 && pct >= task.progress) {
                                task.progress = pct
                                val speedMatch = speedPattern.matcher(line)
                                val speed = if (speedMatch.find()) "${speedMatch.group(0)}" else ""
                                val etaMatch = etaPattern.matcher(line)
                                val eta = if (etaMatch.find()) " ETA:${etaMatch.group(1)}" else ""
                                task.message = "下载中: $pct% · $speed$eta"
                                notifyUpdate()
                            }
                        }
                    }
                    line = r.readLine()
                }
            }
            val exitCode = process.waitFor()

            if (exitCode == 0) {
                task.progress = 100
                task.message = "下载完成"
                notifyUpdate()
                true
            } else {
                task.message = "❌ 下载失败 (exit: $exitCode)"
                false
            }
        } catch (e: Exception) {
            task.message = "❌ ${e.message}"
            false
        } finally {
            task.process = null
            process?.destroy()
        }
    }
}
