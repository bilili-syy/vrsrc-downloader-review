package com.vrp.downloader.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

class GameRepository(private val context: Context) {

    companion object {
        private const val TAG = "GameRepository"
    }

    @Volatile private var gameList: List<VrpGame> = emptyList()
    private val detailCache = java.util.concurrent.ConcurrentHashMap<String, GameDetail>()
    private val cnNameCache = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val installedPackages = java.util.Collections.newSetFromMap(
        java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    )

    val gameCount get() = gameList.size
    val detailCount get() = detailCache.size

    fun getAllGames(): List<VrpGame> = gameList
    fun getDetail(pkg: String): GameDetail? = detailCache[pkg]
    fun isInstalled(pkg: String): Boolean = installedPackages.contains(pkg)

    fun getChineseName(englishName: String): String? {
        val lower = englishName.lowercase().trim()
        cnNameCache[lower]?.let { return it }
        val cleaned = lower.replace(Regex("\\s+[-v].*$"), "").trim()
        if (cleaned != lower) cnNameCache[cleaned]?.let { return it }
        val noSuffix = cleaned.replace(Regex("\\s+(vr|quest|demo|beta|dlc)$"), "").trim()
        if (noSuffix != cleaned) cnNameCache[noSuffix]?.let { return it }
        return null
    }

    suspend fun loadGameList(onProgress: (String) -> Unit): Boolean = withContext(Dispatchers.IO) {
        loadFromVrSrc(onProgress)
    }

    private fun loadFromVrSrc(onProgress: (String) -> Unit): Boolean {
        var conn: HttpURLConnection? = null
        return try {
            onProgress("正在从 vrSrc 加载游戏列表...")
            val url = URL(Config.VRSRC_API)
            conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 20000
            conn.readTimeout = 120000
            conn.setRequestProperty("User-Agent", "vrSrcDownloader/1.0 (+open-source-review)")
            conn.setRequestProperty("Accept", "application/json")
            VrSrcServerConfigProvider.current().applyTo(conn)

            val code = conn.responseCode
            if (code == 401 || code == 403) {
                Log.w(TAG, "vrSrc authorization failed: HTTP $code")
                onProgress("vrSrc 需要授权 API Key")
                return false
            }
            if (code != 200) {
                Log.w(TAG, "vrSrc API returned HTTP $code")
                onProgress("vrSrc 返回 HTTP $code")
                return false
            }

            val contentType = conn.contentType ?: ""
            if (contentType.contains("text/html", ignoreCase = true)) {
                Log.w(TAG, "vrSrc returned HTML instead of JSON")
                onProgress("vrSrc 返回内容不是 JSON")
                return false
            }

            onProgress("正在下载游戏数据...")
            val jsonStr = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            if (jsonStr.length < 100) {
                Log.w(TAG, "vrSrc response too short: $jsonStr")
                onProgress("vrSrc 数据为空")
                return false
            }

            onProgress("正在解析数据...")
            val jsonArray = org.json.JSONArray(jsonStr)
            val games = mutableListOf<VrpGame>()
            for (i in 0 until jsonArray.length()) {
                val obj = jsonArray.getJSONObject(i)
                val isReleased = obj.optInt("isreleased", 0) == 1 || obj.optBoolean("isreleased", false)
                if (!isReleased) continue

                val hash = obj.optString("folderhash", "")
                if (hash.isEmpty() || hash == "null") continue

                val sizeBytes = obj.optLong("sizebytes", 0)
                val sizeMB = if (sizeBytes > 0) (sizeBytes / 1024 / 1024).toString() else "0"

                games.add(
                    VrpGame(
                        name = obj.optString("gamename", obj.optString("friendlyname", "")),
                        releaseName = obj.optString("releasename", ""),
                        packageName = obj.optString("packagename", ""),
                        versionCode = obj.optString("versioncode", ""),
                        lastUpdated = obj.optString("releasedutc", ""),
                        sizeMB = sizeMB,
                        downloads = obj.optString("store_rating", "0"),
                        rating = "0",
                        folderHash = hash,
                        thumbnailUrl = obj.optString("thumbnail_url", ""),
                        isReleased = true,
                        isOutdated = obj.optBoolean("isoutdated", false),
                        storeRating = obj.optDouble("store_rating", 0.0),
                        source = "vrsrc"
                    )
                )

                if (i % 5000 == 0 && i > 0) onProgress("解析中: $i 个游戏...")
            }

            gameList = games
            onProgress("共 ${games.size} 个游戏 (vrSrc)")
            Log.d(TAG, "Loaded ${games.size} games from vrSrc")
            true
        } catch (e: Exception) {
            Log.e(TAG, "vrSrc load failed: ${e.message}", e)
            onProgress("vrSrc 加载失败: ${e.message}")
            false
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun loadDetails(onProgress: (String) -> Unit): Boolean = withContext(Dispatchers.IO) {
        try {
            onProgress("加载游戏详情...")
            val json = readAssetText(Config.ASSET_GAME_DETAILS)
            if (json == null) {
                onProgress("使用 vrSrc 基础数据")
                return@withContext true
            }

            val root = JSONObject(json)
            val keys = root.keys()
            while (keys.hasNext()) {
                val pkg = keys.next()
                val obj = root.getJSONObject(pkg)
                val languages = mutableListOf<String>()
                obj.optJSONArray("l")?.let { arr ->
                    for (i in 0 until arr.length()) languages.add(arr.getString(i))
                }
                val genres = mutableListOf<String>()
                obj.optJSONArray("g")?.let { arr ->
                    for (i in 0 until arr.length()) genres.add(arr.getString(i))
                }
                detailCache[pkg] = GameDetail(
                    packageName = pkg,
                    description = obj.optString("desc", ""),
                    languages = languages,
                    genres = genres,
                    rating = obj.optDouble("r", 0.0),
                    ratingCount = obj.optInt("rc", 0),
                    developerName = obj.optString("d", ""),
                    totalSize = obj.optLong("s", 0),
                    price = obj.optString("p", "N/A")
                )
            }
            onProgress("详情已加载 (${detailCache.size})")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Load details failed: ${e.message}")
            false
        }
    }

    fun loadChineseNames() {
        try {
            val json = readAssetText(Config.ASSET_CN_NAMES) ?: return
            val obj = JSONObject(json)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                cnNameCache[key] = obj.getString(key)
            }
            Log.d(TAG, "Loaded ${cnNameCache.size} Chinese names")
        } catch (e: Exception) {
            Log.e(TAG, "Load CN names failed: ${e.message}")
        }
    }

    private fun readAssetText(name: String): String? {
        return try {
            context.assets.open(name).bufferedReader().use { it.readText() }
        } catch (_: Exception) {
            null
        }
    }

    fun refreshInstalledPackages() {
        try {
            val pm = context.packageManager
            val packages = pm.getInstalledPackages(0)
            installedPackages.clear()
            packages.forEach { installedPackages.add(it.packageName) }
            Log.d(TAG, "Installed packages: ${installedPackages.size}")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to get installed packages: ${e.message}")
        }
    }

    fun getLocalThumbnail(packageName: String): File? = null
}
