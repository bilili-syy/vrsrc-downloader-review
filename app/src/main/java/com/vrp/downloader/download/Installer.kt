package com.vrp.downloader.download

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.content.FileProvider
import com.vrp.downloader.data.Config
import com.vrp.downloader.data.DownloadTask
import kotlinx.coroutines.delay
import java.io.*

class Installer(private val context: Context) {

    companion object {
        private const val TAG = "Installer"
        private const val COPY_MAX_ATTEMPTS = 3
        private const val COPY_RETRY_DELAY_MS = 500L
    }

    private data class GameDataResult(
        val required: Boolean,
        val success: Boolean,
        val message: String
    )

    private var cachedAdbTarget: CachedAdbTarget? = null

    enum class AdbStatus { UNKNOWN, CONNECTED, NO_BINARY, CONNECT_FAILED }

    fun checkAdbConnection(): AdbStatus {
        val adbPath = getAdbPath() ?: return AdbStatus.NO_BINARY
        return if (resolveAdbTarget(adbPath) != null) AdbStatus.CONNECTED else AdbStatus.CONNECT_FAILED
    }

    suspend fun extractAndInstall(
        task: DownloadTask,
        onProgress: (Int, String) -> Unit
    ): String {
        val downloadDir = File(Config.DOWNLOAD_DIR, task.game.name)
        if (!downloadDir.exists()) return "❌ 下载目录不存在"

        var index = InstallContentScanner.scan(downloadDir)

        if (DownloadedContentScanner.shouldExtractArchives(downloadDir)) {
            onProgress(20, "正在解压数据包...")
            val extracted = extract7z(downloadDir, onProgress)
            if (!extracted) {
                DownloadedContentScanner.clearExtractionMarker(downloadDir)
                return "❌ 解压失败，已停止安装"
            }
            DownloadedContentScanner.markExtractionComplete(downloadDir)
            index = InstallContentScanner.scan(downloadDir)
        }

        val apkFiles = index.apkFiles

        if (apkFiles.isEmpty()) return "❌ 未找到APK文件"

        val dataDir = findDataDir(downloadDir, index)

        val prefs = context.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
        val useAdb = prefs.getBoolean(Config.PREF_USE_ADB, true)

        if (useAdb) {
            val adbResult = tryAdbInstall(apkFiles, onProgress)
            if (adbResult != null) {
                return appendGameDataResult(adbResult, handleGameData(task.game.packageName, index, dataDir, onProgress), alreadyInstalled = true)
            }
            val pmResult = tryPmInstall(apkFiles, onProgress)
            if (pmResult != null) {
                return appendGameDataResult(pmResult, handleGameData(task.game.packageName, index, dataDir, onProgress), alreadyInstalled = true)
            }
        }

        val hasExtraData = index.obbFiles.isNotEmpty() || dataDir != null
        if (hasExtraData) {
            val dataResult = handleGameData(task.game.packageName, index, dataDir, onProgress)
            if (!dataResult.success) return "❌ 数据文件复制失败，已停止打开APK安装\n${dataResult.message}"
            val intentResult = tryIntentInstall(apkFiles, onProgress)
            return "$intentResult\n${dataResult.message}\n⚠️ 请安装完APK后再启动游戏"
        }
        return tryIntentInstall(apkFiles, onProgress)
    }

    private fun appendGameDataResult(installResult: String, dataResult: GameDataResult, alreadyInstalled: Boolean): String {
        if (!dataResult.required) return installResult
        if (dataResult.success) return "$installResult\n${dataResult.message}"
        return if (alreadyInstalled) {
            "❌ APK已安装，但数据文件复制失败，游戏可能无法运行\n${dataResult.message}"
        } else {
            "❌ 数据文件复制失败\n${dataResult.message}"
        }
    }

    private suspend fun tryAdbInstall(apkFiles: List<File>, onProgress: (Int, String) -> Unit): String? {
        val adbPath = getAdbPath() ?: return null
        onProgress(80, "ADB连接中...")
        val target = resolveAdbTarget(adbPath) ?: return null
        delay(300)
        var success = false
        for (apk in apkFiles) {
            onProgress(85, "安装: ${apk.name}")
            val result = runCmd(listOf(adbPath, "-s", target, "install", "-r", "-g", apk.absolutePath))
            if (result.contains("Success")) success = true
            else if (result.contains("not found")) return null
        }
        return if (success) "✅ 安装成功" else null
    }

    private fun tryPmInstall(apkFiles: List<File>, onProgress: (Int, String) -> Unit): String? {
        var success = false
        for (apk in apkFiles) {
            onProgress(85, "pm安装: ${apk.name}")
            val result = runCmd(listOf("pm", "install", "-r", "-g", apk.absolutePath))
            if (result.contains("Success")) success = true
        }
        return if (success) "✅ 安装成功" else null
    }

    private fun tryIntentInstall(apkFiles: List<File>, onProgress: (Int, String) -> Unit): String {
        for (apk in apkFiles) {
            try {
                onProgress(90, "打开安装界面...")
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
                    val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
                    } else Uri.fromFile(apk)
                    setDataAndType(uri, "application/vnd.android.package-archive")
                }
                context.startActivity(intent)
            } catch (e: Exception) {
                return "❌ ${e.message}"
            }
        }
        return "📦 请确认安装"
    }

    private fun handleGameData(packageName: String, index: InstallContentIndex, dataDir: File?, onProgress: (Int, String) -> Unit): GameDataResult {
        val obb = handleObb(index.obbFiles, packageName, onProgress)
        val data = handleDataDir(dataDir, packageName, onProgress)
        val required = obb.required || data.required
        if (!required) return GameDataResult(required = false, success = true, message = "")
        val messages = listOf(obb.message, data.message).filter { it.isNotBlank() }
        return GameDataResult(
            required = true,
            success = obb.success && data.success,
            message = messages.joinToString("\n")
        )
    }

    private fun handleObb(obbFiles: List<File>, packageName: String, onProgress: (Int, String) -> Unit): GameDataResult {
        if (obbFiles.isEmpty()) return GameDataResult(required = false, success = true, message = "")
        val targetDir = File("/sdcard/Android/obb/$packageName")

        var copiedCount = 0
        for (obb in obbFiles) {
            onProgress(95, "复制OBB: ${obb.name}")
            val targetFile = File(targetDir, obb.name)
            val copied = copyWithFallback(obb, targetFile, targetDir.absolutePath)
            if (copied) {
                copiedCount++
            } else {
                Log.e(TAG, "OBB copy failed: ${obb.name} -> ${targetFile.absolutePath}")
                onProgress(95, "⚠️ OBB复制失败: ${obb.name}")
            }
        }
        return if (copiedCount == obbFiles.size) {
            GameDataResult(required = true, success = true, message = "✅ OBB已复制 (${copiedCount}/${obbFiles.size})")
        } else {
            GameDataResult(required = true, success = false, message = "⚠️ OBB复制不完整 ($copiedCount/${obbFiles.size})")
        }
    }

    private fun handleDataDir(dataDir: File?, packageName: String, onProgress: (Int, String) -> Unit): GameDataResult {
        dataDir ?: return GameDataResult(required = false, success = true, message = "")
        val targetDir = File("/sdcard/Android/data/$packageName")
        onProgress(95, "复制数据文件...")

        val allFiles = mutableListOf<File>()
        collectFiles(dataDir, allFiles)
        if (allFiles.isEmpty()) return GameDataResult(required = false, success = true, message = "")

        var copiedCount = 0
        for (file in allFiles) {
            val relativePath = file.relativeTo(dataDir).path
            val targetFile = File(targetDir, relativePath)
            onProgress(95, "复制: $relativePath")
            if (copyWithFallback(file, targetFile, targetFile.parentFile!!.absolutePath)) {
                copiedCount++
            }
        }
        if (copiedCount < allFiles.size) {
            Log.e(TAG, "Data copy incomplete: $copiedCount/${allFiles.size}")
            onProgress(95, "⚠️ 数据文件复制不完整 ($copiedCount/${allFiles.size})")
        }
        return if (copiedCount == allFiles.size) {
            GameDataResult(required = true, success = true, message = "✅ 数据文件已复制 (${copiedCount}/${allFiles.size})")
        } else {
            GameDataResult(required = true, success = false, message = "⚠️ 数据文件复制不完整 ($copiedCount/${allFiles.size})")
        }
    }

    private fun findDataDir(downloadDir: File, index: InstallContentIndex): File? {
        val candidates = listOf("data", "Android/data", "files")
        for (name in candidates) {
            val dir = File(downloadDir, "extracted/$name")
            if (dir.exists() && dir.isDirectory && dir.listFiles()?.isNotEmpty() == true) return dir
        }
        val extracted = File(downloadDir, "extracted")
        if (!extracted.exists()) return null
        extracted.listFiles()?.forEach { f ->
            if (f.isDirectory && f.name != "." && f.name != ".." &&
                !index.containsApkOrObbUnder(f)) {
                val hasFiles = f.listFiles()?.any { it.isFile } == true
                if (hasFiles) return f
            }
        }
        return null
    }

    private fun InstallContentIndex.containsApkOrObbUnder(dir: File): Boolean {
        val prefix = dir.absolutePath + File.separator
        return apkFiles.any { it.absolutePath.startsWith(prefix) } ||
            obbFiles.any { it.absolutePath.startsWith(prefix) }
    }

    private fun collectFiles(dir: File, result: MutableList<File>) {
        dir.listFiles()?.forEach { f ->
            if (f.isFile) result.add(f)
            else if (f.isDirectory) collectFiles(f, result)
        }
    }

    private fun copyWithFallback(source: File, target: File, targetDirPath: String): Boolean {
        return RetryingFileCopier.run(COPY_MAX_ATTEMPTS, COPY_RETRY_DELAY_MS) {
            copyOnceWithFallback(source, target, targetDirPath)
        }
    }

    private fun copyOnceWithFallback(source: File, target: File, targetDirPath: String): Boolean {
        val adbPath = getAdbPath()
        if (adbPath != null) {
            val adbTarget = resolveAdbTarget(adbPath)
            if (adbTarget != null) {
                runCmd(listOf(adbPath, "-s", adbTarget, "shell", "mkdir", "-p", targetDirPath))
                val result = runCmd(listOf(
                    adbPath, "-s", adbTarget,
                    "push", source.absolutePath, target.absolutePath
                ))
                if (result.contains("pushed") || result.contains("file pushed")) {
                    if (verifyAdbCopy(adbPath, adbTarget, source, target.absolutePath)) return true
                    if (verifyCopy(source, target)) return true
                }
            }
        }

        try {
            target.parentFile?.mkdirs()
            source.copyTo(target, overwrite = true)
            if (verifyCopy(source, target)) return true
        } catch (_: Exception) {}

        runCmd(listOf("mkdir", "-p", targetDirPath))
        runCmd(listOf("cp", source.absolutePath, target.absolutePath))
        return verifyCopy(source, target)
    }

    private fun verifyAdbCopy(adbPath: String, adbTarget: String, source: File, targetPath: String): Boolean {
        val result = runCmd(listOf(adbPath, "-s", adbTarget, "shell", "stat", "-c", "%s", targetPath))
        val copiedSize = Regex("(\\d+)").find(result)?.value?.toLongOrNull()
        return copiedSize == source.length()
    }

    private fun verifyCopy(source: File, target: File): Boolean {
        if (!target.exists()) return false
        return target.length() == source.length()
    }

    private fun extract7z(downloadDir: File, onProgress: (Int, String) -> Unit): Boolean {
        // 清理上次残留的临时文件
        downloadDir.listFiles()?.filter { it.name.endsWith(".merged") }?.forEach { it.delete() }
        val extractDir = File(downloadDir, "extracted")
        if (extractDir.exists()) extractDir.deleteRecursively()
        extractDir.mkdirs()

        val parts = downloadDir.listFiles()?.filter {
            it.name.endsWith(".7z.001") || (it.name.endsWith(".7z") && !it.name.contains(".7z."))
        }?.sortedBy { it.name } ?: return false
        if (parts.isEmpty()) return false

        val plan = ArchiveExtractionPlanner.plan(
            hasSevenZipBinding = SevenZipBindingExtractor.isAvailable(),
            archiveParts = parts
        )
        if (plan.engine == ArchiveExtractionEngine.SEVEN_ZIP_BINDING) {
            val extractor = SevenZipBindingExtractor()
            for (firstPart in parts) {
                val allParts = collectArchiveParts(downloadDir, firstPart)
                val invalidPart = allParts.firstOrNull { it.length() == 0L }
                if (invalidPart != null) {
                    Log.e(TAG, "Corrupt part: ${invalidPart.name} (0 bytes)")
                    onProgress(0, "❌ 分卷损坏: ${invalidPart.name}")
                    return false
                }

                onProgress(20, "使用原生7z解压，无需合并分卷")
                if (extractor.extract(firstPart, extractDir, onProgress)) return true
                extractDir.deleteRecursively()
                extractDir.mkdirs()
            }
            onProgress(20, "原生7z失败，切换兼容解压")
        }

        for (firstPart in parts) {
            try {
                val baseName = firstPart.name.replace(".001", "").replace(".7z", "")
                val allParts = collectArchiveParts(downloadDir, firstPart)
                if (allParts.isEmpty()) continue

                // 验证分卷完整性：所有分卷大小应 > 0
                val invalidPart = allParts.firstOrNull { it.length() == 0L }
                if (invalidPart != null) {
                    Log.e(TAG, "Corrupt part: ${invalidPart.name} (0 bytes)")
                    onProgress(0, "❌ 分卷损坏: ${invalidPart.name}")
                    return false
                }

                val mergedFile: File
                if (allParts.size == 1 && allParts[0].name.endsWith(".7z")) {
                    mergedFile = allParts[0]
                } else {
                    onProgress(20, "合并分卷: 0%")
                    mergedFile = File(downloadDir, "$baseName.7z.merged")
                    val totalMergeBytes = allParts.sumOf { it.length() }
                    var mergedBytes = 0L
                    var lastMergeProgress = -1
                    FileOutputStream(mergedFile).use { out ->
                        for (part in allParts) {
                            FileInputStream(part).use { input ->
                                val buf = ByteArray(65536)
                                var len = input.read(buf)
                                while (len != -1) {
                                    out.write(buf, 0, len)
                                    mergedBytes += len
                                    val progress = ArchiveProgressTracker.mergePercent(mergedBytes, totalMergeBytes)
                                    if (progress != lastMergeProgress) {
                                        lastMergeProgress = progress
                                        val pct = ArchiveProgressTracker.displayPercent(mergedBytes, totalMergeBytes)
                                        onProgress(progress, "合并分卷: $pct%")
                                    }
                                    len = input.read(buf)
                                }
                            }
                        }
                    }
                }

                val totalExtractBytes = estimateArchiveSize(mergedFile)
                var extractedBytes = 0L
                var lastExtractProgress = -1
                onProgress(ArchiveProgressTracker.extractPercent(0, totalExtractBytes), "解压中: 0%")
                val archive = org.apache.commons.compress.archivers.sevenz.SevenZFile(
                    mergedFile, Config.ARCHIVE_PASSWORD.toCharArray()
                )
                archive.use { sz ->
                    var entry = sz.nextEntry
                    while (entry != null) {
                        val outFile = File(extractDir, entry.name)
                        if (entry.isDirectory) {
                            outFile.mkdirs()
                        } else {
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { out ->
                                val buf = ByteArray(65536)
                                var len = sz.read(buf)
                                while (len != -1) {
                                    out.write(buf, 0, len)
                                    extractedBytes += len
                                    val progress = ArchiveProgressTracker.extractPercent(extractedBytes, totalExtractBytes)
                                    if (progress != lastExtractProgress) {
                                        lastExtractProgress = progress
                                        val pct = ArchiveProgressTracker.displayPercent(extractedBytes, totalExtractBytes)
                                        onProgress(progress, "解压中: $pct% · ${entry.name.takeLast(36)}")
                                    }
                                    len = sz.read(buf)
                                }
                            }
                        }
                        entry = sz.nextEntry
                    }
                }
                onProgress(79, "解压完成")
                if (mergedFile.name.endsWith(".merged")) mergedFile.delete()
                return true
            } catch (e: Exception) {
                Log.e(TAG, "Extract failed: ${e.message}", e)
                onProgress(0, "解压失败: ${e.message}")
                // 清理失败的临时文件
                downloadDir.listFiles()?.filter { it.name.endsWith(".merged") }?.forEach { it.delete() }
            }
        }
        return false
    }

    private fun estimateArchiveSize(archiveFile: File): Long {
        return try {
            org.apache.commons.compress.archivers.sevenz.SevenZFile(
                archiveFile, Config.ARCHIVE_PASSWORD.toCharArray()
            ).use { sz ->
                var total = 0L
                var entry = sz.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.size > 0L) total += entry.size
                    entry = sz.nextEntry
                }
                total
            }
        } catch (e: Exception) {
            Log.w(TAG, "Estimate archive size failed: ${e.message}")
            0L
        }
    }

    private fun collectArchiveParts(downloadDir: File, firstPart: File): List<File> {
        val baseName = firstPart.name.replace(".001", "").replace(".7z", "")
        return downloadDir.listFiles()?.filter {
            it.name.startsWith(baseName) &&
                it.name.contains(".7z") &&
                !it.name.endsWith(".merged")
        }?.sortedBy { it.name } ?: emptyList()
    }

    private fun runCmd(cmd: List<String>): String {
        var process: Process? = null
        return try {
            val pb = ProcessBuilder(cmd).redirectErrorStream(true)
            pb.environment()["HOME"] = context.filesDir.absolutePath
            pb.environment()["TMPDIR"] = context.cacheDir.absolutePath
            pb.environment()["ANDROID_DATA"] = "/data"
            pb.environment()["ANDROID_ROOT"] = "/system"
            process = pb.start()
            val out = process.inputStream.bufferedReader().use { it.readText() }
            process.waitFor()
            out.trim()
        } catch (e: Exception) {
            "Error: ${e.message}"
        } finally {
            process?.destroy()
        }
    }

    private fun getAdbPath(): String? {
        val path = "${context.applicationInfo.nativeLibraryDir}/libadb.so"
        if (File(path).exists()) return path
        listOf("com.pipi.pipi520x", "com.pipi.pico520").forEach { pkg ->
            try {
                val info = context.packageManager.getApplicationInfo(pkg, 0)
                val p = "${info.nativeLibraryDir}/libadb.so"
                if (File(p).exists()) return p
            } catch (_: Exception) {}
        }
        return null
    }

    private fun resolveAdbTarget(adbPath: String): String? {
        val nowMs = System.currentTimeMillis()
        val cached = cachedAdbTarget
        if (AdbConnectionCache.shouldReuse(cached, nowMs, cached?.let { isAdbTargetAlive(adbPath, it.target) } == true)) {
            return cached?.target
        }

        val ports = mutableListOf(5555)
        try {
            val sysPort = android.provider.Settings.Global.getInt(context.contentResolver, "adb_wifi_port", 5555)
            if (sysPort != 5555) ports.add(0, sysPort)
        } catch (_: Exception) {}

        for (port in ports.distinct()) {
            val target = "127.0.0.1:$port"
            val result = runCmd(listOf(adbPath, "connect", target))
            if (result.contains("connected") || result.contains("already")) {
                cachedAdbTarget = CachedAdbTarget(target, nowMs)
                return target
            }
        }
        cachedAdbTarget = null
        return null
    }

    private fun isAdbTargetAlive(adbPath: String, target: String): Boolean {
        val result = runCmd(listOf(adbPath, "-s", target, "get-state"))
        return result.contains("device")
    }
}
