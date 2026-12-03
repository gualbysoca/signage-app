package com.signage.player.domain.repository

import com.signage.player.domain.model.CachedMediaAsset
import com.signage.player.domain.model.DiagnosticError
import com.signage.player.domain.model.HeartbeatInput
import com.signage.player.domain.model.HeartbeatOutcome
import com.signage.player.domain.model.PlaylistManifest
import com.signage.player.domain.model.ProofOfPlayEvent
import com.signage.player.domain.model.RemoteCommand
import com.signage.player.domain.model.StorageStats
import kotlinx.coroutines.flow.Flow

interface PlaylistRepository {
    fun observeActiveManifest(): Flow<PlaylistManifest?>
    suspend fun getActiveManifest(): PlaylistManifest?
    suspend fun fetchRemoteManifest(deviceId: String): PlaylistManifest
    suspend fun activateManifestTransactionally(manifest: PlaylistManifest)
    suspend fun clearAllManifests()
}

interface MediaCacheRepository {
    fun observeReadyAssets(): Flow<List<CachedMediaAsset>>
    suspend fun getReadyAssetByHash(sha256: String): CachedMediaAsset?
    suspend fun getAllReadyHashes(): Set<String>
    suspend fun ensureAssetCached(
        downloadUrl: String,
        sha256: String,
        expectedSizeBytes: Long,
        mimeType: String,
        fileName: String,
        onProgressPercent: suspend (Int) -> Unit,
    ): CachedMediaAsset
    suspend fun verifyActiveAssetsIntegrity(requiredHashes: Set<String>): Int
    suspend fun garbageCollectUnreferenced(pinnedHashes: Set<String>): Int
    suspend fun purgeAsset(sha256: String)
    suspend fun getStorageStats(): StorageStats
}

interface TelemetryRepository {
    suspend fun sendHeartbeat(deviceId: String, input: HeartbeatInput): HeartbeatOutcome
    suspend fun acknowledgeCommand(deviceId: String, command: RemoteCommand, success: Boolean, detail: String?)
    suspend fun uploadSnapshotBase64(deviceId: String, base64Jpeg: String)
    suspend fun enqueueProofOfPlay(event: ProofOfPlayEvent)
    suspend fun flushProofOfPlayBatch(deviceId: String): Int
    suspend fun enqueueDiagnosticError(code: String, message: String)
    fun observeRecentErrors(limit: Int = 20): Flow<List<DiagnosticError>>
    suspend fun pingCmsLatencyMs(): Long?
}

