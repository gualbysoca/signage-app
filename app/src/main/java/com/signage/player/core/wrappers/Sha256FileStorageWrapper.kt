package com.signage.player.core.wrappers

import android.content.Context
import android.os.Environment
import android.os.StatFs
import com.signage.player.core.config.AppConfig
import com.signage.player.core.config.AppLogger
import com.signage.player.domain.model.StorageStats
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileInputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class Sha256FileStorageWrapper @Inject constructor(
    @ApplicationContext private val context: Context,
    private val logger: AppLogger,
) : FileHashStorageWrapper {

    private val storageSelection: Pair<File, Boolean> by lazy { selectBestStorageRoot() }
    private val storageRoot: File get() = storageSelection.first
    private val isExternalUsb: Boolean get() = storageSelection.second

    private val mediaDir: File
        get() = File(storageRoot, "media").apply { if (!exists()) mkdirs() }

    private val stagingDir: File
        get() = File(storageRoot, "staging").apply { if (!exists()) mkdirs() }

    override fun getMediaFile(sha256: String, extension: String): File {
        val cleanExt = extension.trim().trimStart('.').lowercase().ifEmpty { "bin" }
        return File(mediaDir, "${sha256.lowercase()}.$cleanExt")
    }

    override fun getStagingFile(sha256: String): File =
        File(stagingDir, "${sha256.lowercase()}.part")

    override fun computeSha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(STREAM_BUFFER_BYTES)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    override fun promoteStagingToMedia(stagingFile: File, targetMediaFile: File): Boolean {
        targetMediaFile.parentFile?.mkdirs()
        return try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                Files.move(
                    stagingFile.toPath(),
                    targetMediaFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
                true
            } else {
                if (targetMediaFile.exists()) targetMediaFile.delete()
                stagingFile.renameTo(targetMediaFile)
            }
        } catch (t: Throwable) {
            logger.w(TAG, "ATOMIC_MOVE_FALLBACK", "Falling back to renameTo for ${targetMediaFile.name}", t)
            if (targetMediaFile.exists()) targetMediaFile.delete()
            stagingFile.renameTo(targetMediaFile)
        }
    }

    override fun deleteFileQuietly(file: File): Boolean {
        if (!file.exists()) return false
        return try {
            file.delete()
        } catch (t: Throwable) {
            logger.e(TAG, "FILE_DELETE_ERROR", "Cannot delete ${file.absolutePath}: ${t.message}", t)
            false
        }
    }

    override fun getStorageStats(): StorageStats {
        val stat = StatFs(storageRoot.absolutePath)
        val freeBytes = stat.availableBytes
        val totalBytes = stat.totalBytes
        val mediaUsed = mediaDir.listFiles()?.sumOf { if (it.isFile) it.length() else 0L } ?: 0L
        return StorageStats(
            freeBytes = freeBytes,
            totalBytes = totalBytes,
            mediaUsedBytes = mediaUsed,
            storageRootPath = storageRoot.absolutePath,
            isExternalUsb = isExternalUsb,
        )
    }

    override fun listMediaFiles(): List<File> =
        mediaDir.listFiles()?.filter { it.isFile }?.toList() ?: emptyList()

    override fun resolveExtension(fileName: String, mimeType: String): String {
        val fromName = fileName.substringAfterLast('.', "").lowercase()
        if (fromName.isNotBlank() && fromName.length <= 6) return fromName
        return when (mimeType.lowercase()) {
            "video/mp4" -> "mp4"
            "video/webm" -> "webm"
            "video/x-matroska" -> "mkv"
            "image/jpeg", "image/jpg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            else -> "dat"
        }
    }

    private fun selectBestStorageRoot(): Pair<File, Boolean> {
        val externalCandidates = runCatching { context.getExternalFilesDirs(null) }
            .getOrElse { emptyArray() }
            .filterNotNull()
            .drop(1) // Index 0 is emulated internal external-files; indices >=1 are removable USB/SD

        val bestUsb = externalCandidates
            .filter { dir ->
                val state = Environment.getExternalStorageState(dir)
                state == Environment.MEDIA_MOUNTED && dir.canWrite()
            }
            .maxByOrNull { dir ->
                runCatching { StatFs(dir.absolutePath).availableBytes }.getOrDefault(0L)
            }

        if (bestUsb != null) {
            val usbFree = runCatching { StatFs(bestUsb.absolutePath).availableBytes }.getOrDefault(0L)
            if (usbFree >= AppConfig.PREFERRED_EXTERNAL_USB_MIN_FREE_BYTES) {
                logger.i(TAG, "Using external USB storage root: ${bestUsb.absolutePath}")
                return bestUsb to true
            }
        }

        return context.filesDir to false
    }

    private companion object {
        const val TAG = "FileHashStorage"
        const val STREAM_BUFFER_BYTES = 64 * 1024
    }
}

