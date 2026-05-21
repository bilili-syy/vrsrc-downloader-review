package com.vrp.downloader.ui

enum class MainTab(val id: String, val label: String) {
    GAMES("games", "游戏"),
    TASKS("tasks", "任务"),
    DOWNLOADED("downloaded", "已下载");

    companion object {
        fun fromId(id: String): MainTab {
            return entries.firstOrNull { it.id == id } ?: GAMES
        }
    }
}
