package com.vrp.downloader.download

import android.util.Log
import com.vrp.downloader.data.Config
import net.sf.sevenzipjbinding.ExtractAskMode
import net.sf.sevenzipjbinding.ExtractOperationResult
import net.sf.sevenzipjbinding.IArchiveExtractCallback
import net.sf.sevenzipjbinding.IArchiveOpenVolumeCallback
import net.sf.sevenzipjbinding.ICryptoGetTextPassword
import net.sf.sevenzipjbinding.IInArchive
import net.sf.sevenzipjbinding.IInStream
import net.sf.sevenzipjbinding.ISequentialOutStream
import net.sf.sevenzipjbinding.PropID
import net.sf.sevenzipjbinding.SevenZip
import net.sf.sevenzipjbinding.SevenZipException
import net.sf.sevenzipjbinding.SevenZipNativeInitializationException
import net.sf.sevenzipjbinding.impl.RandomAccessFileInStream
import net.sf.sevenzipjbinding.impl.VolumedArchiveInStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.io.RandomAccessFile

class SevenZipBindingExtractor {
    companion object {
        private const val TAG = "SevenZipBindingExtractor"

        fun isAvailable(): Boolean {
            return try {
                ensureInitialized()
                true
            } catch (e: Throwable) {
                Log.w(TAG, "SevenZipJBinding unavailable: ${e.message}")
                false
            }
        }

        private fun ensureInitialized() {
            if (SevenZip.isInitializedSuccessfully()) return
            try {
                SevenZip.initSevenZipFromPlatformJAR()
            } catch (_: SevenZipNativeInitializationException) {
                System.loadLibrary("7-Zip-JBinding")
                SevenZip.initLoadedLibraries()
            }
        }
    }

    fun extract(firstArchivePart: File, outputDir: File, onProgress: (Int, String) -> Unit): Boolean {
        ensureInitialized()

        val volumeCallback = VolumeCallback(firstArchivePart.parentFile)
        var archive: IInArchive? = null
        return try {
            val input = if (firstArchivePart.name.endsWith(".7z.001")) {
                VolumedArchiveInStream(firstArchivePart.name, volumeCallback)
            } else {
                RandomAccessFileInStream(volumeCallback.open(firstArchivePart.name))
            }
            archive = SevenZip.openInArchive(null, input, Config.ARCHIVE_PASSWORD)
            val callback = ExtractCallback(archive, outputDir, Config.ARCHIVE_PASSWORD, onProgress)
            onProgress(35, "原生7z解压中: 0%")
            archive.extract(null, false, callback)
            if (callback.hasError) {
                onProgress(0, "解压失败: ${callback.errorMessage ?: "未知错误"}")
                false
            } else {
                onProgress(79, "解压完成")
                true
            }
        } catch (e: Exception) {
            Log.e(TAG, "SevenZipJBinding extract failed: ${e.message}", e)
            onProgress(0, "原生7z解压失败: ${e.message}")
            false
        } finally {
            try {
                archive?.close()
            } catch (_: Exception) {
            }
            volumeCallback.close()
        }
    }

    private class VolumeCallback(private val parentDir: File?) : IArchiveOpenVolumeCallback {
        private val openedFiles = LinkedHashMap<String, RandomAccessFile>()

        override fun getProperty(propID: PropID?): Any? = null

        override fun getStream(filename: String?): IInStream? {
            if (filename == null) return null
            return try {
                RandomAccessFileInStream(open(filename))
            } catch (e: Exception) {
                Log.w(TAG, "Open volume failed: $filename, ${e.message}")
                null
            }
        }

        fun open(filename: String): RandomAccessFile {
            openedFiles[filename]?.let {
                it.seek(0L)
                return it
            }
            val file = File(parentDir, File(filename).name)
            val raf = RandomAccessFile(file, "r")
            openedFiles[filename] = raf
            return raf
        }

        fun close() {
            openedFiles.values.forEach {
                try {
                    it.close()
                } catch (_: Exception) {
                }
            }
            openedFiles.clear()
        }
    }

    private class ExtractCallback(
        private val archive: IInArchive,
        private val outputDir: File,
        private val password: String,
        private val onProgress: (Int, String) -> Unit
    ) : IArchiveExtractCallback, ICryptoGetTextPassword {
        private var totalBytes = 0L
        private var lastProgress = -1
        private var currentIndex = -1
        private var currentOutputStream: OutputStream? = null
        var hasError = false
            private set
        var errorMessage: String? = null
            private set

        override fun cryptoGetTextPassword(): String = password

        override fun setTotal(total: Long) {
            totalBytes = total
        }

        override fun setCompleted(completeValue: Long) {
            if (hasError) return
            val progress = ArchiveProgressTracker.extractPercent(completeValue, totalBytes)
            if (progress > lastProgress) {
                lastProgress = progress
                val pct = ArchiveProgressTracker.displayPercent(completeValue, totalBytes)
                val name = currentEntryName().takeLast(36)
                onProgress(progress, if (name.isBlank()) "原生7z解压中: $pct%" else "原生7z解压中: $pct% · $name")
            }
        }

        override fun getStream(index: Int, extractAskMode: ExtractAskMode): ISequentialOutStream? {
            currentIndex = index
            if (extractAskMode != ExtractAskMode.EXTRACT || isFolder(index)) return null

            val outFile = safeOutputFile(currentEntryName())
            outFile.parentFile?.mkdirs()
            closeCurrentStream()
            currentOutputStream = FileOutputStream(outFile)
            return ISequentialOutStream { data ->
                try {
                    currentOutputStream?.write(data)
                    data.size
                } catch (e: Exception) {
                    throw SevenZipException("写入解压文件失败: ${e.message}", e)
                }
            }
        }

        override fun prepareOperation(extractAskMode: ExtractAskMode) = Unit

        override fun setOperationResult(extractOperationResult: ExtractOperationResult) {
            closeCurrentStream()
            if (extractOperationResult != ExtractOperationResult.OK) {
                hasError = true
                errorMessage = when (extractOperationResult) {
                    ExtractOperationResult.WRONG_PASSWORD -> "密码错误"
                    ExtractOperationResult.UNEXPECTED_END -> "压缩包不完整"
                    ExtractOperationResult.CRCERROR -> "压缩包校验失败"
                    else -> "7z解压错误: $extractOperationResult"
                }
            }
        }

        private fun currentEntryName(): String {
            if (currentIndex < 0) return ""
            return archive.getStringProperty(currentIndex, PropID.PATH) ?: ""
        }

        private fun isFolder(index: Int): Boolean {
            return archive.getProperty(index, PropID.IS_FOLDER) as? Boolean ?: false
        }

        private fun safeOutputFile(entryName: String): File {
            val target = File(outputDir, entryName)
            val basePath = outputDir.canonicalPath + File.separator
            val targetPath = target.canonicalPath
            if (!targetPath.startsWith(basePath)) {
                throw SevenZipException("压缩包路径非法: $entryName")
            }
            return target
        }

        private fun closeCurrentStream() {
            try {
                currentOutputStream?.flush()
                currentOutputStream?.close()
            } catch (e: Exception) {
                Log.w(TAG, "Close extracted stream failed: ${e.message}")
            } finally {
                currentOutputStream = null
            }
        }
    }
}
