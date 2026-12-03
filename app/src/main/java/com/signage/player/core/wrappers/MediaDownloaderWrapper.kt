package com.signage.player.core.wrappers

import java.io.File

class HashMismatchException(
    val expectedSha256: String,
    val actualSha256: String,
) : IllegalStateException("SHA-256 mismatch: expected=$expectedSha256 actual=$actualSha256")

class InsufficientStorageException(
    val requiredBytes: Long,
    val freeBytes: Long,
) : IllegalStateException("Insufficient disk space: required=$requiredBytes free=$freeBytes")

/**
 * Agnostic streaming downloader with Range resume and cryptographic SHA-256 verification.
 */
interface MediaDownloaderWrapper {
    suspend fun downloadAndVerify(
        url: String,
        expectedSha256: String,
        expectedSizeBytes: Long,
        stagingFile: File,
        targetFile: File,
        onProgressPercent: suspend (Int) -> Unit,
    ): File
}

