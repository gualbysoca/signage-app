package com.signage.player.data.repository

import com.signage.player.core.config.AppLogger
import com.signage.player.core.config.TrustedClock
import com.signage.player.core.wrappers.FileHashStorageWrapper
import com.signage.player.core.wrappers.MediaDownloaderWrapper
import com.signage.player.data.local.dao.CachedMediaDao
import com.signage.player.data.local.entity.CachedMediaEntity
import com.signage.player.domain.model.CachedAssetStatus
import com.signage.player.domain.model.CachedMediaAsset
import com.signage.player.domain.model.StorageStats
import com.signage.player.domain.repository.MediaCacheRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MediaCacheRepositoryImpl @Inject constructor(
    private val cachedMediaDao: CachedMediaDao,
    private val fileHashStorage: FileHashStorageWrapper,
    private val mediaDownloader: MediaDownloaderWrapper,
    private val trustedClock: TrustedClock,
    private val logger: AppLogger,
) : MediaCacheRepository {

    override fun observeReadyAssets(): Flow<List<CachedMediaAsset>> =
        cachedMediaDao.observeReadyAssets().map { list -> list.map { it.toDomain() } }

    override suspend fun getReadyAssetByHash(sha256: String): CachedMediaAsset? {
        val row = cachedMediaDao.getReadyByHash(sha256.lowercase()) ?: return null
        val file = File(row.localPath)
        if (!file.exists() || !file.isFile) {
            cachedMediaDao.deleteByHash(row.sha256)
            return null
        }
        return row.toDomain()
    }

    override suspend fun getAllReadyHashes(): Set<String> = withContext(Dispatchers.IO) {
        val allRows = cachedMediaDao.getAll()
        val valid = HashSet<String>()
        for (row in allRows) {
            if (row.status == CachedAssetStatus.READY.name && File(row.localPath).exists()) {
                valid.add(row.sha256)
            } else if (row.status == CachedAssetStatus.READY.name) {
                cachedMediaDao.deleteByHash(row.sha256)
            }
        }
        valid
    }

    override suspend fun ensureAssetCached(
        downloadUrl: String,
        sha256: String,
        expectedSizeBytes: Long,
        mimeType: String,
        fileName: String,
        onProgressPercent: suspend (Int) -> Unit,
    ): CachedMediaAsset = withContext(Dispatchers.IO) {
        val normalizedHash = sha256.lowercase()
        val existingRow = cachedMediaDao.getReadyByHash(normalizedHash)
        if (existingRow != null) {
            val existingFile = File(existingRow.localPath)
            if (existingFile.exists() && (expectedSizeBytes <= 0L || existingFile.length() == expectedSizeBytes)) {
                onProgressPercent(100)
                return@withContext existingRow.toDomain()
            }
        }

        val extension = fileHashStorage.resolveExtension(fileName, mimeType)
        val targetFile = fileHashStorage.getMediaFile(normalizedHash, extension)

        // Content-addressable deduplication check on disk
        if (targetFile.exists()) {
            val diskHash = fileHashStorage.computeSha256Hex(targetFile)
            if (diskHash.equals(normalizedHash, ignoreCase = true)) {
                val entity = CachedMediaEntity(
                    sha256 = normalizedHash,
                    localPath = targetFile.absolutePath,
                    extension = extension,
                    mimeType = mimeType,
                    sizeBytes = targetFile.length(),
                    status = CachedAssetStatus.READY.name,
                    verifiedAtEpochMs = trustedClock.nowEpochMs(),
                )
                cachedMediaDao.upsert(entity)
                onProgressPercent(100)
                return@withContext entity.toDomain()
            } else {
                fileHashStorage.deleteFileQuietly(targetFile)
            }
        }

        val stagingFile = fileHashStorage.getStagingFile(normalizedHash)
        val verifiedFile = mediaDownloader.downloadAndVerify(
            url = downloadUrl,
            expectedSha256 = normalizedHash,
            expectedSizeBytes = expectedSizeBytes,
            stagingFile = stagingFile,
            targetFile = targetFile,
            onProgressPercent = onProgressPercent,
        )

        val entity = CachedMediaEntity(
            sha256 = normalizedHash,
            localPath = verifiedFile.absolutePath,
            extension = extension,
            mimeType = mimeType,
            sizeBytes = verifiedFile.length(),
            status = CachedAssetStatus.READY.name,
            verifiedAtEpochMs = trustedClock.nowEpochMs(),
        )
        cachedMediaDao.upsert(entity)
        entity.toDomain()
    }

    override suspend fun verifyActiveAssetsIntegrity(requiredHashes: Set<String>): Int = withContext(Dispatchers.IO) {
        var corruptedCount = 0
        val normalizedRequired = requiredHashes.map { it.lowercase() }.toSet()
        for (hash in normalizedRequired) {
            val row = cachedMediaDao.getReadyByHash(hash) ?: continue
            val file = File(row.localPath)
            if (!file.exists()) {
                cachedMediaDao.deleteByHash(hash)
                corruptedCount++
                continue
            }
            val actual = fileHashStorage.computeSha256Hex(file)
            if (!actual.equals(hash, ignoreCase = true)) {
                logger.e(TAG, "CACHE_INTEGRITY_FAIL", "Hash mismatch during verification for $hash")
                fileHashStorage.deleteFileQuietly(file)
                cachedMediaDao.deleteByHash(hash)
                corruptedCount++
            }
        }
        corruptedCount
    }

    override suspend fun garbageCollectUnreferenced(pinnedHashes: Set<String>): Int = withContext(Dispatchers.IO) {
        val normalizedPinned = pinnedHashes.map { it.lowercase() }.toSet()
        var removedCount = 0

        val rows = cachedMediaDao.getAll()
        for (row in rows) {
            if (!normalizedPinned.contains(row.sha256.lowercase())) {
                fileHashStorage.deleteFileQuietly(File(row.localPath))
                cachedMediaDao.deleteByHash(row.sha256)
                removedCount++
            }
        }

        // Sweep orphan files in media directory not tracked or not pinned
        for (file in fileHashStorage.listMediaFiles()) {
            val fileHash = file.nameWithoutExtension.lowercase()
            if (!normalizedPinned.contains(fileHash)) {
                if (fileHashStorage.deleteFileQuietly(file)) {
                    removedCount++
                }
            }
        }
        removedCount
    }

    override suspend fun purgeAsset(sha256: String) = withContext(Dispatchers.IO) {
        val normalized = sha256.lowercase()
        cachedMediaDao.getReadyByHash(normalized)?.let { row ->
            fileHashStorage.deleteFileQuietly(File(row.localPath))
        }
        cachedMediaDao.deleteByHash(normalized)
    }

    override suspend fun getStorageStats(): StorageStats = withContext(Dispatchers.IO) {
        fileHashStorage.getStorageStats()
    }

    private fun CachedMediaEntity.toDomain(): CachedMediaAsset = CachedMediaAsset(
        sha256 = sha256,
        localPath = localPath,
        extension = extension,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        status = runCatching { CachedAssetStatus.valueOf(status) }.getOrDefault(CachedAssetStatus.READY),
        verifiedAtEpochMs = verifiedAtEpochMs,
    )

    private companion object {
        const val TAG = "MediaCacheRepo"
    }
}

