package com.vrp.downloader.data

/**
 * VRP游戏数据模型 - 兼容VRP和vrSrc两种数据源
 */
data class VrpGame(
    val name: String,
    val releaseName: String,
    val packageName: String,
    val versionCode: String,
    val lastUpdated: String = "",
    val sizeMB: String = "0",
    val downloads: String = "0",
    val rating: String = "0",
    val folderHash: String = "",
    val thumbnailUrl: String = "",
    val isReleased: Boolean = true,
    val isOutdated: Boolean = false,
    val storeRating: Double = 0.0,
    val source: String = "vrp"
) {
    val displayThumbnail: String get() = thumbnailUrl

    val downloadHash: String get() = folderHash.ifEmpty {
        val input = "$releaseName\n".toByteArray(Charsets.UTF_8)
        val md5 = java.security.MessageDigest.getInstance("MD5").digest(input)
        md5.joinToString("") { "%02x".format(it) }
    }
}

/**
 * 游戏详情（来自qloader API缓存）
 */
data class GameDetail(
    val packageName: String,
    val description: String,
    val languages: List<String>,
    val genres: List<String>,
    val rating: Double,
    val ratingCount: Int,
    val developerName: String,
    val totalSize: Long,
    val price: String
) {
    val supportsChinese: Boolean
        get() = languages.any { it.contains("Chinese", ignoreCase = true) }

    val languageSummary: String
        get() {
            if (languages.isEmpty()) return "语言未知"
            val count = languages.size
            return if (supportsChinese) "✅ 中文 (${count}种)" else "❌ 无中文 (${count}种)"
        }

    val formattedSize: String
        get() {
            if (totalSize <= 0) return "未知"
            val mb = totalSize / (1024.0 * 1024.0)
            return if (mb > 1024) "%.1f GB".format(mb / 1024.0) else "%.0f MB".format(mb)
        }
}

/**
 * 下载任务状态 - 使用普通class避免data class的var字段问题
 */
class DownloadTask(
    val game: VrpGame,
    val hash: String
) {
    @Volatile var state: State = State.QUEUED
    @Volatile var progress: Int = 0
    @Volatile var message: String = "等待中..."
    @Volatile var cancelled: Boolean = false
    @Volatile var process: Process? = null

    enum class State { QUEUED, DOWNLOADING, EXTRACTING, INSTALLING, DONE, FAILED }

    fun snapshot() = TaskSnapshot(game, hash, state, progress, message)
}

/**
 * 不可变快照，用于UI展示
 */
data class TaskSnapshot(
    val game: VrpGame,
    val hash: String,
    val state: DownloadTask.State,
    val progress: Int,
    val message: String
)
