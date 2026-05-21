# Keep rclone native library
-keep class com.vrp.downloader.util.RcloneHelper { *; }

# Keep data models (used with JSON parsing)
-keep class com.vrp.downloader.data.VrpGame { *; }
-keep class com.vrp.downloader.data.GameDetail { *; }
-keep class com.vrp.downloader.data.DownloadTask { *; }
-keep class com.vrp.downloader.data.TaskSnapshot { *; }

# Apache Commons Compress
-keep class org.apache.commons.compress.** { *; }
-keep class org.tukaani.xz.** { *; }
-dontwarn com.github.luben.zstd.**
-dontwarn org.brotli.dec.**
-dontwarn org.objectweb.asm.**

# Coil
-dontwarn coil.**

# Kotlin coroutines
-dontwarn kotlinx.coroutines.**
