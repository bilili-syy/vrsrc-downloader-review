package com.vrp.downloader.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class MainTabTest {
    @Test
    fun bottomNavigationHasGamesTasksAndDownloadedTabs() {
        assertEquals(listOf("游戏", "任务", "已下载"), MainTab.entries.map { it.label })
    }
}
