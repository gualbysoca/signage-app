package com.signage.player.domain.usecase

import com.signage.player.core.config.AppLogger
import com.signage.player.core.config.TrustedClock
import com.signage.player.domain.model.HeartbeatInput
import com.signage.player.domain.model.HeartbeatOutcome
import com.signage.player.domain.model.MediaAssetType
import com.signage.player.domain.model.ProofOfPlayEvent
import com.signage.player.domain.repository.DeviceConfigRepository
import com.signage.player.domain.repository.MediaCacheRepository
import com.signage.player.domain.repository.PlaylistRepository
import com.signage.player.domain.repository.TelemetryRepository
import javax.inject.Inject

class RecordProofOfPlayUseCase @Inject constructor(
    private val telemetryRepository: TelemetryRepository,
) {
    suspend operator fun invoke(event: ProofOfPlayEvent) {
        telemetryRepository.enqueueProofOfPlay(event)
    }
}

class FlushProofOfPlayUseCase @Inject constructor(
    private val telemetryRepository: TelemetryRepository,
    private val deviceConfigRepository: DeviceConfigRepository,
) {
    suspend operator fun invoke(): Int {
        val session = deviceConfigRepository.getSession() ?: return 0
        return telemetryRepository.flushProofOfPlayBatch(session.deviceId)
    }
}

class SendHeartbeatUseCase @Inject constructor(
    private val telemetryRepository: TelemetryRepository,
    private val deviceConfigRepository: DeviceConfigRepository,
    private val trustedClock: TrustedClock,
    private val logger: AppLogger,
) {
    suspend operator fun invoke(input: HeartbeatInput): HeartbeatOutcome? {
        val session = deviceConfigRepository.getSession() ?: return null
        val outcome = telemetryRepository.sendHeartbeat(session.deviceId, input)
        trustedClock.syncFromServerIso(outcome.serverTimeUtcIso)
        deviceConfigRepository.updateConfig(outcome.config)
        logger.d("HeartbeatUC", "Heartbeat OK; expectedPlaylist=${outcome.expectedPlaylistVersion}")
        return outcome
    }
}

class GarbageCollectAndVerifyCacheUseCase @Inject constructor(
    private val playlistRepository: PlaylistRepository,
    private val mediaCacheRepository: MediaCacheRepository,
) {
    suspend operator fun invoke(currentlyPlayingSha256: String?): Pair<Int, Int> {
        val manifest = playlistRepository.getActiveManifest()
        val pinnedHashes = manifest?.schedules
            ?.flatMap { it.items }
            ?.filter { it.assetType != MediaAssetType.WEB_URL && it.sha256.isNotBlank() }
            ?.mapTo(mutableSetOf()) { it.sha256 }
            ?: mutableSetOf()

        if (!currentlyPlayingSha256.isNullOrBlank()) {
            pinnedHashes.add(currentlyPlayingSha256)
        }

        val removed = mediaCacheRepository.garbageCollectUnreferenced(pinnedHashes)
        val corruptedCount = mediaCacheRepository.verifyActiveAssetsIntegrity(pinnedHashes)
        return removed to corruptedCount
    }
}

