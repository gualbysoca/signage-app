package com.signage.player.core.wrappers

import com.signage.player.core.config.AppConfig
import com.signage.player.core.config.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

@Singleton
class OkHttpMediaDownloaderWrapper @Inject constructor(
    @Named("mediaDownloadClient") private val okHttpClient: OkHttpClient,
    private val fileHashStorage: FileHashStorageWrapper,
    private val logger: AppLogger,
) : MediaDownloaderWrapper {

    override suspend fun downloadAndVerify(
        url: String,
        expectedSha256: String,
        expectedSizeBytes: Long,
        stagingFile: File,
        targetFile: File,
        onProgressPercent: suspend (Int) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val stats = fileHashStorage.getStorageStats()
        val existingBytes = if (stagingFile.exists()) stagingFile.length() else 0L
        val remainingNeeded = (expectedSizeBytes - existingBytes).coerceAtLeast(0L) +
            AppConfig.MIN_FREE_STORAGE_RESERVE_BYTES

        if (stats.freeBytes < remainingNeeded) {
            throw InsufficientStorageException(remainingNeeded, stats.freeBytes)
        }

        stagingFile.parentFile?.mkdirs()

        // If staging already meets/exceeds expected size, verify first before making HTTP call
        if (expectedSizeBytes > 0L && existingBytes == expectedSizeBytes) {
            val existingHash = fileHashStorage.computeSha256Hex(stagingFile)
            if (existingHash.equals(expectedSha256, ignoreCase = true)) {
                if (fileHashStorage.promoteStagingToMedia(stagingFile, targetFile)) {
                    onProgressPercent(100)
                    return@withContext targetFile
                }
            } else {
                fileHashStorage.deleteFileQuietly(stagingFile)
            }
        }

        val resumeOffset = if (stagingFile.exists() && stagingFile.length() > 0L) stagingFile.length() else 0L
        val requestBuilder = Request.Builder().url(url).get()
        if (resumeOffset > 0L) {
            requestBuilder.addHeader("Range", "bytes=$resumeOffset-")
        }

        okHttpClient.newCall(requestBuilder.build()).execute().use { response ->
            if (response.code == 416 && resumeOffset > 0L) {
                // Range not satisfiable: discard partial and retry clean download once
                fileHashStorage.deleteFileQuietly(stagingFile)
                return@withContext downloadFresh(url, expectedSha256, expectedSizeBytes, stagingFile, targetFile, onProgressPercent)
            }
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code} downloading $url")
            }

            val appendMode = response.code == 206 && resumeOffset > 0L
            val body = response.body ?: throw IOException("Empty response body for $url")
            val contentLength = body.contentLength()
            val totalExpected = when {
                appendMode && contentLength > 0L -> resumeOffset + contentLength
                contentLength > 0L -> contentLength
                expectedSizeBytes > 0L -> expectedSizeBytes
                else -> -1L
            }

            streamToFile(
                inputStream = body.byteStream(),
                destination = stagingFile,
                append = appendMode,
                initialWritten = if (appendMode) resumeOffset else 0L,
                totalExpected = totalExpected,
                onProgressPercent = onProgressPercent,
            )
        }

        val computedHash = fileHashStorage.computeSha256Hex(stagingFile)
        if (!computedHash.equals(expectedSha256, ignoreCase = true)) {
            fileHashStorage.deleteFileQuietly(stagingFile)
            logger.e(
                TAG,
                "SHA256_MISMATCH",
                "Corrupted download for $url: expected=$expectedSha256 actual=$computedHash",
            )
            throw HashMismatchException(expectedSha256, computedHash)
        }

        if (!fileHashStorage.promoteStagingToMedia(stagingFile, targetFile)) {
            throw IOException("Failed atomic move from ${stagingFile.absolutePath} to ${targetFile.absolutePath}")
        }
        onProgressPercent(100)
        targetFile
    }

    private suspend fun downloadFresh(
        url: String,
        expectedSha256: String,
        expectedSizeBytes: Long,
        stagingFile: File,
        targetFile: File,
        onProgressPercent: suspend (Int) -> Unit,
    ): File {
        val request = Request.Builder().url(url).get().build()
        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code} downloading fresh $url")
            }
            val body = response.body ?: throw IOException("Empty response body for $url")
            val total = if (body.contentLength() > 0L) body.contentLength() else expectedSizeBytes
            streamToFile(body.byteStream(), stagingFile, append = false, initialWritten = 0L, totalExpected = total, onProgressPercent = onProgressPercent)
        }
        val computedHash = fileHashStorage.computeSha256Hex(stagingFile)
        if (!computedHash.equals(expectedSha256, ignoreCase = true)) {
            fileHashStorage.deleteFileQuietly(stagingFile)
            throw HashMismatchException(expectedSha256, computedHash)
        }
        if (!fileHashStorage.promoteStagingToMedia(stagingFile, targetFile)) {
            throw IOException("Failed promoting ${stagingFile.absolutePath}")
        }
        onProgressPercent(100)
        return targetFile
    }

    private suspend fun streamToFile(
        inputStream: java.io.InputStream,
        destination: File,
        append: Boolean,
        initialWritten: Long,
        totalExpected: Long,
        onProgressPercent: suspend (Int) -> Unit,
    ) {
        val buffer = ByteArray(DOWNLOAD_BUFFER_BYTES)
        var totalWritten = initialWritten
        var lastReportedPercent = -1

        FileOutputStream(destination, append).use { output ->
            inputStream.use { input ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                    totalWritten += read
                    if (totalExpected > 0L) {
                        val percent = ((totalWritten * 100L) / totalExpected).toInt().coerceIn(0, 99)
                        if (percent != lastReportedPercent) {
                            lastReportedPercent = percent
                            onProgressPercent(percent)
                        }
                    }
                }
                output.fd.sync()
            }
        }
    }

    private companion object {
        const val TAG = "MediaDownloader"
        const val DOWNLOAD_BUFFER_BYTES = 64 * 1024
    }
}

