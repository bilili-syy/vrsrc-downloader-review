package com.vrp.downloader.data

import com.vrp.downloader.BuildConfig

/**
 * 集中管理所有配置常量
 */
object Config {
    // Only vrSrc endpoints are used in the public review build.
    const val VRSRC_BASE_URL = "https://vrsrc.fyi"
    const val VRSRC_API = "https://vrsrc.fyi/api/games"

    // Download
    val ARCHIVE_PASSWORD: String = BuildConfig.VRSRC_ARCHIVE_PASSWORD
    const val DOWNLOAD_DIR = "/storage/emulated/0/download/VRP_Downloads"

    // Assets (language/detail supplement)
    const val ASSET_GAME_DETAILS = "game_details.json"
    const val ASSET_CN_NAMES = "cn_names.json"

    // Preferences
    const val PREFS_NAME = "vrp_settings"
    const val PREF_USE_ADB = "use_adb_install"
    const val PREF_LANGUAGE = "language"
}
