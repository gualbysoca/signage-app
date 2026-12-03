package com.signage.player.core.wrappers

import com.signage.player.domain.model.StorageStats
import java.io.File

/**
 * Agnostic content-addressable storage & SHA-256 verification wrapper.
 */
interface FileHashStorageWrapper {
    fun getMediaFile(sha256: String, extension: String): File
    fun getStagingFile(sha256: String): File
    fun computeSha256Hex(file: File): String
    fun promoteStagingToMedia(stagingFile: File, targetMediaFile: File): Boolean
    fun deleteFileQuietly(file: File): Boolean
    fun getStorageStats(): StorageStats
    fun listMediaFiles(): List<File>
    fun resolveExtension(fileName: String, mimeType: String): String
}

