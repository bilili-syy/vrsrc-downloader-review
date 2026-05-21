package com.vrp.downloader.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vrp.downloader.data.Config
import com.vrp.downloader.data.DownloadTask
import com.vrp.downloader.data.GameRepository
import com.vrp.downloader.data.TaskSnapshot
import com.vrp.downloader.data.VrpGame
import com.vrp.downloader.download.DownloadManager
import com.vrp.downloader.download.Installer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class GameViewModel(app: Application) : AndroidViewModel(app) {

    val repository = GameRepository(app)
    val downloadManager = DownloadManager(app)
    val installer = Installer(app)

    private val _status = MutableStateFlow("加载中...")
    val status: StateFlow<String> = _status

    private val _filteredGames = MutableStateFlow<List<VrpGame>>(emptyList())
    val filteredGames: StateFlow<List<VrpGame>> = _filteredGames

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading

    private val _metaProgress = MutableStateFlow(-1)
    val metaProgress: StateFlow<Int> = _metaProgress

    private val _adbStatus = MutableStateFlow(Installer.AdbStatus.UNKNOWN)
    val adbStatus: StateFlow<Installer.AdbStatus> = _adbStatus

    var searchQuery = ""
        private set
    var currentCategory = ""
        private set
    var showChineseOnly = false
        private set
    var sortMode = SortMode.POPULAR
        private set
    var sortAscending = false
        private set

    enum class SortMode { POPULAR, RATING, SIZE_DESC, NEWEST, NAME }

    init {
        checkAdb()
        loadData()
    }

    fun checkAdb() {
        val prefs = getApplication<Application>().getSharedPreferences(Config.PREFS_NAME, Application.MODE_PRIVATE)
        val useAdb = prefs.getBoolean(Config.PREF_USE_ADB, true)
        if (!useAdb) {
            _adbStatus.value = Installer.AdbStatus.UNKNOWN
            return
        }
        viewModelScope.launch {
            val status = withContext(Dispatchers.IO) { installer.checkAdbConnection() }
            _adbStatus.value = status
        }
    }

    private fun loadData() {
        viewModelScope.launch {
            _isLoading.value = true
            _metaProgress.value = -1

            withContext(Dispatchers.IO) { repository.loadChineseNames() }

            repository.loadGameList { msg ->
                _status.value = msg
                val pct = Regex("(\\d+)%").find(msg)?.groupValues?.get(1)?.toIntOrNull()
                _metaProgress.value = pct ?: if (msg.contains("下载")) 0 else -1
            }

            _metaProgress.value = -1
            repository.loadDetails { msg -> _status.value = msg }

            withContext(Dispatchers.IO) { repository.refreshInstalledPackages() }

            _status.value = "共 ${repository.gameCount} 个游戏"
            _isLoading.value = false
            applyFilter()
        }
    }

    fun refresh() {
        loadData()
    }

    fun setSearch(query: String) {
        searchQuery = query
        applyFilter()
    }

    fun setCategory(cat: String) {
        currentCategory = cat
        applyFilter()
    }

    fun toggleChineseOnly() {
        showChineseOnly = !showChineseOnly
        applyFilter()
    }

    fun setSortMode(mode: SortMode) {
        if (sortMode == mode) {
            sortAscending = !sortAscending
        } else {
            sortMode = mode
            sortAscending = false
        }
        applyFilter()
    }

    fun download(game: VrpGame): DownloadTask {
        saveToHistory(game)
        return downloadManager.enqueue(game)
    }

    fun getDownloadHistory(): List<VrpGame> {
        val prefs = getApplication<Application>().getSharedPreferences("download_history", Application.MODE_PRIVATE)
        val json = prefs.getString("history", null) ?: return emptyList()
        return try {
            val arr = org.json.JSONArray(json)
            val list = mutableListOf<VrpGame>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(VrpGame(
                    name = obj.getString("name"),
                    releaseName = obj.optString("releaseName", ""),
                    packageName = obj.getString("pkg"),
                    versionCode = obj.optString("ver", ""),
                    sizeMB = obj.optString("size", "0")
                ))
            }
            list.reversed()
        } catch (_: Exception) { emptyList() }
    }

    private fun saveToHistory(game: VrpGame) {
        val prefs = getApplication<Application>().getSharedPreferences("download_history", Application.MODE_PRIVATE)
        val json = prefs.getString("history", null)
        val arr = if (json != null) org.json.JSONArray(json) else org.json.JSONArray()
        for (i in 0 until arr.length()) {
            if (arr.getJSONObject(i).optString("pkg") == game.packageName) return
        }
        val obj = org.json.JSONObject().apply {
            put("name", game.name)
            put("releaseName", game.releaseName)
            put("pkg", game.packageName)
            put("ver", game.versionCode)
            put("size", game.sizeMB)
            put("time", System.currentTimeMillis())
        }
        arr.put(obj)
        while (arr.length() > 100) arr.remove(0)
        prefs.edit().putString("history", arr.toString()).apply()
    }

    private fun applyFilter() {
        viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                val query = searchQuery.lowercase()
                val all = repository.getAllGames()

                val filtered = all.filter { game ->
                    val cnName = repository.getChineseName(game.name)
                    val matchQuery = query.isEmpty() ||
                        game.name.lowercase().contains(query) ||
                        game.packageName.lowercase().contains(query) ||
                        (cnName?.lowercase()?.contains(query) == true)
                    val matchCat = currentCategory.isEmpty() ||
                        game.releaseName.contains("-$currentCategory")
                    val matchChinese = if (showChineseOnly) {
                        repository.getDetail(game.packageName)?.supportsChinese == true
                    } else true
                    matchQuery && matchCat && matchChinese
                }

                val sorted = when (sortMode) {
                    SortMode.POPULAR -> filtered.sortedByDescending {
                        repository.getDetail(it.packageName)?.ratingCount ?: it.downloads.toIntOrNull() ?: 0
                    }
                    SortMode.RATING -> filtered.sortedByDescending {
                        repository.getDetail(it.packageName)?.rating ?: 0.0
                    }
                    SortMode.SIZE_DESC -> filtered.sortedByDescending {
                        it.sizeMB.toIntOrNull() ?: 0
                    }
                    SortMode.NEWEST -> filtered.sortedByDescending {
                        it.lastUpdated
                    }
                    SortMode.NAME -> filtered.sortedBy {
                        repository.getChineseName(it.name) ?: it.name
                    }
                }

                if (sortAscending) sorted.reversed() else sorted
            }
            _filteredGames.value = result
        }
    }

    override fun onCleared() {
        super.onCleared()
        downloadManager.shutdown()
    }
}
