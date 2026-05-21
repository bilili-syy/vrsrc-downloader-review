package com.vrp.downloader.util

import android.content.Context
import android.os.Build
import java.io.File

object RcloneHelper {

    fun getRclonePath(context: Context): String? {
        val primaryAbi = Build.SUPPORTED_ABIS.firstOrNull() ?: ""
        if (primaryAbi == "x86_64") {
            val x64 = "/data/local/tmp/rclone172x64"
            if (File(x64).canExecute()) return x64
        }
        val libPath = "${context.applicationInfo.nativeLibraryDir}/librclone.so"
        if (File(libPath).exists()) return libPath
        try {
            val info = context.packageManager.getApplicationInfo("com.pipi.pipi520x", 0)
            val path = "${info.nativeLibraryDir}/librclone.so"
            if (File(path).exists()) return path
        } catch (_: Exception) {}
        return null
    }
}
