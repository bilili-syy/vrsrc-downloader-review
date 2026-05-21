package com.vrp.downloader

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.vrp.downloader.data.Config
import com.vrp.downloader.data.DownloadTask
import com.vrp.downloader.data.VrpGame
import com.vrp.downloader.download.DownloadedFilesManager
import com.vrp.downloader.download.DownloadedFolder
import com.vrp.downloader.ui.DownloadedFilesAdapter
import com.vrp.downloader.ui.DownloadAdapter
import com.vrp.downloader.ui.GameAdapter
import com.vrp.downloader.ui.GameViewModel
import com.vrp.downloader.ui.MainTab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private lateinit var vm: GameViewModel
    private lateinit var gameAdapter: GameAdapter
    private lateinit var downloadAdapter: DownloadAdapter
    private lateinit var downloadedAdapter: DownloadedFilesAdapter
    private lateinit var gamesContainer: View
    private lateinit var tasksContainer: View
    private lateinit var downloadedContainer: View
    private lateinit var recyclerView: RecyclerView
    private lateinit var downloadList: RecyclerView
    private lateinit var downloadedList: RecyclerView
    private lateinit var searchEdit: EditText
    private lateinit var statusText: TextView
    private lateinit var filterInfo: TextView
    private lateinit var categoryChips: LinearLayout
    private lateinit var sortSpinner: Spinner
    private lateinit var tabGamesLabel: TextView
    private lateinit var tabTasksLabel: TextView
    private lateinit var tabDownloadedLabel: TextView
    private lateinit var taskHeaderText: TextView
    private lateinit var downloadedInfo: TextView

    private var currentTab = MainTab.GAMES
    private var downloadedRefreshJob: kotlinx.coroutines.Job? = null
    private var currentDownloadedFolders: List<DownloadedFolder> = emptyList()

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* no-op, best effort */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        checkPermissions()

        vm = ViewModelProvider(this)[GameViewModel::class.java]

        gamesContainer = findViewById(R.id.gamesContainer)
        tasksContainer = findViewById(R.id.tasksContainer)
        downloadedContainer = findViewById(R.id.downloadedContainer)
        recyclerView = findViewById(R.id.recyclerView)
        downloadList = findViewById(R.id.downloadList)
        downloadedList = findViewById(R.id.downloadedList)
        searchEdit = findViewById(R.id.searchEdit)
        statusText = findViewById(R.id.statusText)
        filterInfo = findViewById(R.id.filterInfo)
        categoryChips = findViewById(R.id.categoryChips)
        sortSpinner = findViewById(R.id.sortSpinner)
        tabGamesLabel = findViewById(R.id.tabGamesLabel)
        tabTasksLabel = findViewById(R.id.tabTasksLabel)
        tabDownloadedLabel = findViewById(R.id.tabDownloadedLabel)
        taskHeaderText = findViewById(R.id.taskHeaderText)
        downloadedInfo = findViewById(R.id.downloadedInfo)

        gameAdapter = GameAdapter(vm.repository,
            onClick = { showGameDetail(it) },
            onDownload = { startDownload(it) }
        )
        recyclerView.layoutManager = GridLayoutManager(this, 2)
        recyclerView.adapter = gameAdapter

        downloadAdapter = DownloadAdapter { task -> showCancelDialog(task.game.packageName) }
        downloadList.layoutManager = LinearLayoutManager(this)
        downloadList.adapter = downloadAdapter

        downloadedAdapter = DownloadedFilesAdapter { folder -> confirmDeleteDownloadedFolder(folder) }
        downloadedList.layoutManager = LinearLayoutManager(this)
        downloadedList.adapter = downloadedAdapter

        val sortOptions = arrayOf("🔥 热门", "⭐ 评分", "📦 大小", "🆕 最新", "🔤 名称")
        sortSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, sortOptions)
        var sortInitialized = false
        sortSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (!sortInitialized) { sortInitialized = true; return }
                vm.setSortMode(GameViewModel.SortMode.entries[pos])
                recyclerView.scrollToPosition(0)
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }

        val sortOrderBtn = findViewById<TextView>(R.id.sortOrderBtn)
        sortOrderBtn.setOnClickListener {
            vm.setSortMode(vm.sortMode)
            sortOrderBtn.text = if (vm.sortAscending) "↑" else "↓"
            recyclerView.scrollToPosition(0)
        }

        searchEdit.addTextChangedListener(object : TextWatcher {
            private var job: kotlinx.coroutines.Job? = null
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                job?.cancel()
                job = lifecycleScope.launch {
                    kotlinx.coroutines.delay(300)
                    vm.setSearch(s?.toString() ?: "")
                }
            }
        })

        findViewById<View>(R.id.tabGames).setOnClickListener { switchTab(MainTab.GAMES) }
        findViewById<View>(R.id.tabTasks).setOnClickListener { switchTab(MainTab.TASKS) }
        findViewById<View>(R.id.tabDownloaded).setOnClickListener { switchTab(MainTab.DOWNLOADED) }

        findViewById<View>(R.id.clearFinishedTasksBtn).setOnClickListener {
            val removed = vm.downloadManager.clearFinishedTasks()
            Toast.makeText(this, if (removed > 0) "已清理 $removed 条任务记录" else "没有可清理的任务记录", Toast.LENGTH_SHORT).show()
        }
        findViewById<View>(R.id.downloadedRefreshBtn).setOnClickListener { refreshDownloadedFolders(force = true) }
        findViewById<View>(R.id.downloadedClearAllBtn).setOnClickListener { confirmDeleteAllDownloadedFiles(currentDownloadedFolders) }

        findViewById<View>(R.id.settingsBtn).setOnClickListener { showSettings() }

        lifecycleScope.launch {
            vm.status.collectLatest { statusText.text = it }
        }
        lifecycleScope.launch {
            vm.adbStatus.collectLatest { status ->
                val adbText = findViewById<TextView>(R.id.adbStatusText)
                val prefs = getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE)
                val useAdb = prefs.getBoolean(Config.PREF_USE_ADB, true)
                if (!useAdb) {
                    adbText?.visibility = View.GONE
                } else {
                    adbText?.visibility = View.VISIBLE
                    when (status) {
                        com.vrp.downloader.download.Installer.AdbStatus.CONNECTED -> {
                            adbText?.text = "ADB:已连接"
                            adbText?.setTextColor(getColor(R.color.tab_active))
                        }
                        com.vrp.downloader.download.Installer.AdbStatus.NO_BINARY -> {
                            adbText?.text = "ADB:无程序"
                            adbText?.setTextColor(0xFFFF5722.toInt())
                        }
                        com.vrp.downloader.download.Installer.AdbStatus.CONNECT_FAILED -> {
                            adbText?.text = "ADB:未连接"
                            adbText?.setTextColor(0xFFFF5722.toInt())
                        }
                        com.vrp.downloader.download.Installer.AdbStatus.UNKNOWN -> {
                            adbText?.visibility = View.GONE
                        }
                    }
                }
            }
        }
        lifecycleScope.launch {
            vm.filteredGames.collectLatest { games ->
                gameAdapter.submitList(games.toList())
                filterInfo.visibility = if (games.size < vm.repository.gameCount) View.VISIBLE else View.GONE
                filterInfo.text = "${games.size}/${vm.repository.gameCount}"
                val emptyGames = findViewById<TextView>(R.id.emptyGamesText)
                if (currentTab == MainTab.GAMES && games.isEmpty() && !vm.isLoading.value) {
                    emptyGames?.visibility = View.VISIBLE
                } else {
                    emptyGames?.visibility = View.GONE
                }
            }
        }
        lifecycleScope.launch {
            vm.downloadManager.tasks.collectLatest { tasks ->
                downloadAdapter.submitList(tasks)
                val active = tasks.count {
                    it.state != DownloadTask.State.DONE && it.state != DownloadTask.State.FAILED
                }
                taskHeaderText.text = if (active > 0) "下载任务（$active）" else "下载任务"
                tabTasksLabel.text = if (active > 0) "任务($active)" else "任务"
                val emptyDl = findViewById<TextView>(R.id.emptyDownloadsText)
                if (currentTab == MainTab.TASKS && tasks.isEmpty()) {
                    emptyDl?.visibility = View.VISIBLE
                } else {
                    emptyDl?.visibility = View.GONE
                }
                if (currentTab == MainTab.DOWNLOADED) {
                    refreshDownloadedFolders()
                }
            }
        }
        lifecycleScope.launch {
            vm.isLoading.collectLatest { loading ->
                findViewById<View>(R.id.loadingContainer)?.visibility =
                    if (loading) View.VISIBLE else View.GONE
            }
        }
        lifecycleScope.launch {
            vm.metaProgress.collectLatest { pct ->
                val bar = findViewById<ProgressBar>(R.id.metaProgressBar)
                val text = findViewById<TextView>(R.id.metaProgressText)
                if (pct >= 0) {
                    bar?.visibility = View.VISIBLE
                    text?.visibility = View.VISIBLE
                    bar?.progress = pct
                    text?.text = statusText.text
                } else {
                    bar?.visibility = View.GONE
                    text?.visibility = View.GONE
                }
            }
        }

        setupCategories()
    }

    private fun checkPermissions() {
        // Storage permission for Android 11+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                AlertDialog.Builder(this)
                    .setTitle("需要存储权限")
                    .setMessage("下载游戏需要文件管理权限，请在设置中授予。")
                    .setPositiveButton("去设置") { _, _ ->
                        val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                            data = Uri.parse("package:$packageName")
                        }
                        startActivity(intent)
                    }
                    .setNegativeButton("稍后", null)
                    .show()
            }
        }

        // Notification permission for Android 13+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun switchTab(tab: MainTab) {
        currentTab = tab
        val activeColor = getColor(R.color.tab_active)
        val inactiveColor = getColor(R.color.tab_inactive)
        val emptyGames = findViewById<TextView>(R.id.emptyGamesText)
        val emptyDl = findViewById<TextView>(R.id.emptyDownloadsText)
        val emptyDownloaded = findViewById<TextView>(R.id.emptyDownloadedText)

        gamesContainer.visibility = if (tab == MainTab.GAMES) View.VISIBLE else View.GONE
        tasksContainer.visibility = if (tab == MainTab.TASKS) View.VISIBLE else View.GONE
        downloadedContainer.visibility = if (tab == MainTab.DOWNLOADED) View.VISIBLE else View.GONE

        emptyGames?.visibility = if (tab == MainTab.GAMES && gameAdapter.itemCount == 0 && !vm.isLoading.value) View.VISIBLE else View.GONE
        emptyDl?.visibility = if (tab == MainTab.TASKS && downloadAdapter.itemCount == 0) View.VISIBLE else View.GONE
        emptyDownloaded?.visibility = if (tab == MainTab.DOWNLOADED && downloadedAdapter.itemCount == 0) View.VISIBLE else View.GONE

        tabGamesLabel.setTextColor(if (tab == MainTab.GAMES) activeColor else inactiveColor)
        tabTasksLabel.setTextColor(if (tab == MainTab.TASKS) activeColor else inactiveColor)
        tabDownloadedLabel.setTextColor(if (tab == MainTab.DOWNLOADED) activeColor else inactiveColor)

        if (tab == MainTab.DOWNLOADED) {
            refreshDownloadedFolders()
        }
    }

    private fun setupCategories() {
        categoryChips.removeAllViews()
        val chipColor = getColor(R.color.chip_text)
        val chipSelectedColor = getColor(R.color.chip_text_selected)
        val cats = listOf("全部", "中文", "VRP")
        cats.forEach { cat ->
            val btn = TextView(this).apply {
                text = cat
                textSize = 11f
                setTextColor(chipColor)
                setPadding(24, 8, 24, 8)
                setBackgroundResource(R.drawable.chip_bg)
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = 6 }
                layoutParams = lp
                setOnClickListener {
                    if (cat == "中文") {
                        vm.toggleChineseOnly()
                        isSelected = vm.showChineseOnly
                        setTextColor(if (vm.showChineseOnly) chipSelectedColor else chipColor)
                    } else {
                        val newCat = if (cat == "全部") "" else cat
                        vm.setCategory(newCat)
                        for (i in 0 until categoryChips.childCount) {
                            val child = categoryChips.getChildAt(i) as? TextView ?: continue
                            if (child.text != "中文") {
                                child.isSelected = false
                                child.setTextColor(chipColor)
                            }
                        }
                        isSelected = true
                        setTextColor(chipSelectedColor)
                    }
                }
            }
            if (cat == "全部") { btn.isSelected = true; btn.setTextColor(chipSelectedColor) }
            categoryChips.addView(btn)
        }
    }

    private fun startDownload(game: VrpGame) {
        vm.download(game)
        Toast.makeText(this, "已加入下载: ${game.name}", Toast.LENGTH_SHORT).show()
        switchTab(MainTab.TASKS)
    }

    private fun showGameDetail(game: VrpGame) {
        val detail = vm.repository.getDetail(game.packageName)
        val cnName = vm.repository.getChineseName(game.name)
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_game_detail, null)

        dialogView.findViewById<ImageView>(R.id.detailCover).load(game.displayThumbnail) {
            placeholder(R.drawable.ic_game_placeholder)
        }
        dialogView.findViewById<TextView>(R.id.detailName).text = cnName?.let { "$it\n${game.name}" } ?: game.name
        dialogView.findViewById<TextView>(R.id.detailDeveloper).text = detail?.developerName?.ifEmpty { "未知" } ?: "未知"
        dialogView.findViewById<TextView>(R.id.detailRating).text = if (detail != null && detail.rating > 0) "★ %.1f".format(detail.rating) else "N/A"
        dialogView.findViewById<TextView>(R.id.detailSize).text = detail?.formattedSize ?: "${game.sizeMB} MB"
        dialogView.findViewById<TextView>(R.id.detailPrice).text = detail?.price ?: "免费"
        dialogView.findViewById<TextView>(R.id.detailLanguages).text = if (detail != null && detail.languages.isNotEmpty()) {
            buildString {
                appendLine(detail.languageSummary)
                append(detail.languages.joinToString(", "))
            }
        } else "未知"
        dialogView.findViewById<TextView>(R.id.detailGenres).text = detail?.genres?.joinToString(" · ") ?: "未知"
        dialogView.findViewById<TextView>(R.id.detailDescription).text = if (detail?.description?.isNotEmpty() == true) {
            "${detail.description}\n\n(原文为英文)"
        } else "暂无描述"
        dialogView.findViewById<TextView>(R.id.detailExtra).text = "包名: ${game.packageName}\n版本: v${game.versionCode}" +
            if (vm.repository.isInstalled(game.packageName)) "\n✅ 已安装" else ""

        val installed = vm.repository.isInstalled(game.packageName)
        val builder = AlertDialog.Builder(this, R.style.DarkDialog)
            .setView(dialogView)
            .setNegativeButton("关闭", null)
        if (!installed) {
            builder.setPositiveButton("下载") { _, _ -> startDownload(game) }
        }
        builder.show()
    }

    private fun showCancelDialog(packageName: String) {
        AlertDialog.Builder(this)
            .setTitle("取消下载")
            .setMessage("是否删除已下载的文件？")
            .setPositiveButton("删除文件") { _, _ ->
                vm.downloadManager.cancel(packageName, deleteFiles = true)
                Toast.makeText(this, "已取消并删除", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("保留文件") { _, _ ->
                vm.downloadManager.cancel(packageName, deleteFiles = false)
                Toast.makeText(this, "已取消（文件保留）", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("不取消", null)
            .show()
    }

    private fun showSettings() {
        val prefs = getSharedPreferences(Config.PREFS_NAME, MODE_PRIVATE)
        val useAdb = prefs.getBoolean(Config.PREF_USE_ADB, true)

        val adbLabel = when (vm.adbStatus.value) {
            com.vrp.downloader.download.Installer.AdbStatus.CONNECTED -> "ADB静默 ✓已连接"
            com.vrp.downloader.download.Installer.AdbStatus.NO_BINARY -> "ADB静默 ✗无程序"
            com.vrp.downloader.download.Installer.AdbStatus.CONNECT_FAILED -> "ADB静默 ✗未连接"
            else -> "ADB静默"
        }

        val labels = mutableListOf<String>()
        val actions = mutableListOf<() -> Unit>()
        fun addAction(label: String, action: () -> Unit) {
            labels.add(label)
            actions.add(action)
        }

        addAction("安装方式: ${if (useAdb) adbLabel else "对话框"}") {
            prefs.edit().putBoolean(Config.PREF_USE_ADB, !useAdb).apply()
            vm.checkAdb()
            Toast.makeText(this, "已切换: ${if (!useAdb) "ADB静默" else "对话框"}", Toast.LENGTH_SHORT).show()
        }
        addAction("下载历史") { showDownloadHistory() }
        addAction("刷新列表") { vm.refresh(); Toast.makeText(this, "刷新中...", Toast.LENGTH_SHORT).show() }

        AlertDialog.Builder(this)
            .setTitle("设置")
            .setItems(labels.toTypedArray()) { _, which -> actions[which].invoke() }
            .setNegativeButton("关闭", null)
            .show()
    }

    private fun refreshDownloadedFolders(force: Boolean = false) {
        if (force) DownloadedFilesManager.clearCache()
        downloadedInfo.text = "正在统计本地文件..."
        downloadedRefreshJob?.cancel()
        downloadedRefreshJob = lifecycleScope.launch {
            val folders = withContext(Dispatchers.IO) { DownloadedFilesManager.listFolders() }
            currentDownloadedFolders = folders
            downloadedAdapter.submitList(folders)

            val totalSize = folders.sumOf { it.sizeBytes }
            downloadedInfo.text = if (folders.isEmpty()) {
                "本地文件：0"
            } else {
                "本地文件：${folders.size} 个 · ${DownloadedFilesManager.formatBytes(totalSize)}"
            }

            val empty = findViewById<TextView>(R.id.emptyDownloadedText)
            val showEmpty = currentTab == MainTab.DOWNLOADED && folders.isEmpty()
            empty?.visibility = if (showEmpty) View.VISIBLE else View.GONE
            downloadedList.visibility = if (folders.isEmpty()) View.GONE else View.VISIBLE
        }
    }

    private fun confirmDeleteDownloadedFolder(folder: DownloadedFolder) {
        AlertDialog.Builder(this)
            .setTitle("删除下载文件")
            .setMessage("删除 ${folder.name}\n大小：${DownloadedFilesManager.formatBytes(folder.sizeBytes)}")
            .setPositiveButton("删除") { _, _ ->
                lifecycleScope.launch {
                    val ok = withContext(Dispatchers.IO) { DownloadedFilesManager.deleteFolder(folder) }
                    Toast.makeText(this@MainActivity, if (ok) "已删除" else "删除失败", Toast.LENGTH_SHORT).show()
                    if (ok) refreshDownloadedFolders(force = true)
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun confirmDeleteAllDownloadedFiles(folders: List<DownloadedFolder>) {
        if (folders.isEmpty()) {
            Toast.makeText(this, "暂无已下载文件", Toast.LENGTH_SHORT).show()
            return
        }
        val totalSize = folders.sumOf { it.sizeBytes }
        AlertDialog.Builder(this)
            .setTitle("全部删除")
            .setMessage("删除全部 ${folders.size} 个下载目录，释放约 ${DownloadedFilesManager.formatBytes(totalSize)}？")
            .setPositiveButton("删除") { _, _ ->
                lifecycleScope.launch {
                    val deleted = withContext(Dispatchers.IO) { folders.count { DownloadedFilesManager.deleteFolder(it) } }
                    Toast.makeText(this@MainActivity, "已删除 $deleted/${folders.size} 个目录", Toast.LENGTH_SHORT).show()
                    refreshDownloadedFolders(force = true)
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showDownloadHistory() {
        val history = vm.getDownloadHistory()
        if (history.isEmpty()) { Toast.makeText(this, "暂无记录", Toast.LENGTH_SHORT).show(); return }
        val names = history.map { g ->
            val cn = vm.repository.getChineseName(g.name)
            "${cn ?: g.name}${if (vm.repository.isInstalled(g.packageName)) " ✅" else ""}"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("下载历史 (${history.size})")
            .setItems(names) { _, i -> showGameDetail(history[i]) }
            .setNegativeButton("关闭", null)
            .show()
    }
}
