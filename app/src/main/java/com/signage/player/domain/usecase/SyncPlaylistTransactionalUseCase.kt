package com.signage.player.domain.usecase

import com.signage.player.core.config.AppLogger
import com.signage.player.core.config.TrustedClock
import com.signage.player.domain.model.MediaAssetType
import com.signage.player.domain.model.PlaylistManifest
import com.signage.player.domain.model.ScheduledMediaItem
import com.signage.player.domain.repository.DeviceConfigRepository
import com.signage.player.domain.repository.MediaCacheRepository
import com.signage.player.domain.repository.PlaylistRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

sealed interface SyncPlaylistResult {
    data class Activated(val version: Int, val totalAssets: Int, val gcRemovedCount: Int) : SyncPlaylistResult
    data class UpToDate(val version: Int) : SyncPlaylistResult
    data class Failed(val reason: String, val error: Throwable) : SyncPlaylistResult
}

/**
 * Transactional Offline-First Playlist Synchronizer:
 * 1. Fetches remote manifest without interrupting the currently playing version.
 * 2. Deduplicates assets by SHA-256 and downloads missing assets atomically via `.part` + SHA-256 verification.
 * 3. Only when 100% of required media assets are READY on disk does it switch `current_playlist_version`
 *    and run Garbage Collection (preserving the active manifest + currently playing item).
 */
class SyncPlaylistTransactionalUseCase @Inject constructor(
    private val playlistRepository: PlaylistRepository,
    private val mediaCacheRepository: MediaCacheRepository,
    private val deviceConfigRepository: DeviceConfigRepository,
    private val trustedClock: TrustedClock,
    private val logger: AppLogger,
) {
    private val syncMutex = Mutex()

    suspend operator fun invoke(
        deviceId: String,
        currentlyPlayingSha256: String?,
        forceRefresh: Boolean = false,
        onDownloadProgressPercent: suspend (Int) -> Unit = {},
    ): SyncPlaylistResult = syncMutex.withLock {
        return try {
            val remoteManifest = playlistRepository.fetchRemoteManifest(deviceId)
            trustedClock.syncFromServerIso(remoteManifest.generatedAtIso)

            val activeVersion = deviceConfigRepository.getActivePlaylistVersion()
            val uniqueMediaItems = collectUniqueDownloadableItems(remoteManifest)
            val readyHashes = mediaCacheRepository.getAllReadyHashes()
            val allAlreadyReady = uniqueMediaItems.all { readyHashes.contains(it.sha256) }

            if (!forceRefresh && remoteManifest.effectivePlaylistVersion <= activeVersion && allAlreadyReady) {
                onDownloadProgressPercent(100)
                return SyncPlaylistResult.UpToDate(activeVersion)
            }

            val quarantined = deviceConfigRepository.getQuarantinedHashes()
            val itemsToDownload = uniqueMediaItems.filter {
                !readyHashes.contains(it.sha256) && !quarantined.contains(it.sha256)
            }

            if (itemsToDownload.isEmpty()) {
                onDownloadProgressPercent(100)
            } else {
                downloadAllSequentially(itemsToDownload, onDownloadProgressPercent)
            }

            // Re-verify 100% of required non-quarantined hashes exist as READY before switching
            val verifiedHashes = mediaCacheRepository.getAllReadyHashes()
            val missingRequired = uniqueMediaItems.filter {
                !quarantined.contains(it.sha256) && !verifiedHashes.contains(it.sha256)
            }
            if (missingRequired.isNotEmpty()) {
                val msg = "Missing ${missingRequired.size} verified assets for version ${remoteManifest.effectivePlaylistVersion}"
                logger.w(TAG, "SYNC_INCOMPLETE", msg)
                return SyncPlaylistResult.Failed(msg, IllegalStateException(msg))
            }

            // Atomic Transactional Switch
            playlistRepository.activateManifestTransactionally(remoteManifest)
            deviceConfigRepository.setActivePlaylistVersion(remoteManifest.effectivePlaylistVersion)

            // Active-pinned Garbage Collection
            val pinnedHashes = uniqueMediaItems.mapTo(mutableSetOf()) { it.sha256 }
            if (!currentlyPlayingSha256.isNullOrBlank()) {
                pinnedHashes.add(currentlyPlayingSha256)
            }
            val gcCount = mediaCacheRepository.garbageCollectUnreferenced(pinnedHashes)
            onDownloadProgressPercent(100)

            logger.i(
                TAG,
                "Activated manifest v${remoteManifest.effectivePlaylistVersion} " +
                    "(assets=${uniqueMediaItems.size}, gcRemoved=$gcCount)",
            )
            SyncPlaylistResult.Activated(
                version = remoteManifest.effectivePlaylistVersion,
                totalAssets = uniqueMediaItems.size,
                gcRemovedCount = gcCount,
            )
        } catch (t: Throwable) {
            logger.e(TAG, "PLAYLIST_SYNC_FAILED", "Playlist sync failed: ${t.message}", t)
            SyncPlaylistResult.Failed(t.message ?: "Unknown sync error", t)
        }
    }

    private suspend fun downloadAllSequentially(
        items: List<ScheduledMediaItem>,
        onProgressPercent: suspend (Int) -> Unit,
    ) {
        val total = items.size.coerceAtLeast(1)
        items.forEachIndexed { index, item ->
            mediaCacheRepository.ensureAssetCached(
                downloadUrl = item.downloadUrl,
                sha256 = item.sha256,
                expectedSizeBytes = item.sizeBytes,
                mimeType = item.mimeType,
                fileName = item.fileName,
                onProgressPercent = { itemPercent ->
                    val overall = (((index * 100) + itemPercent) / total).coerceIn(0, 99)
                    onProgressPercent(overall)
                },
            )
        }
    }

    private fun collectUniqueDownloadableItems(manifest: PlaylistManifest): List<ScheduledMediaItem> {
        val seen = HashSet<String>()
        val result = mutableListOf<ScheduledMediaItem>()
        for (schedule in manifest.schedules) {
            for (item in schedule.items) {
                if (item.assetType == MediaAssetType.WEB_URL) continue
                if (item.sha256.isBlank()) continue
                if (seen.add(item.sha256)) {
                    result.add(item)
                }
            }
        }
        return result
    }

    private companion object {
        const val TAG = "SyncPlaylistUC"
    }
}

