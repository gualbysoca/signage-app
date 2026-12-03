package com.signage.player.domain.model

enum class CachedAssetStatus {
    STAGING,
    READY,
    CORRUPTED,
}

data class CachedMediaAsset(
    val sha256: String,
    val localPath: String,
    val extension: String,
    val mimeType: String,
    val sizeBytes: Long,
    val status: CachedAssetStatus,
    val verifiedAtEpochMs: Long,
)

data class StorageStats(
    val freeBytes: Long,
    val totalBytes: Long,
    val mediaUsedBytes: Long,
    val storageRootPath: String,
    val isExternalUsb: Boolean,
)

enum class PlayerOperationalStatus {
    PLAYING,
    DOWNLOADING,
    IDLE,
    SLEEPING,
    ERROR,
}

enum class NetworkType {
    ETHERNET,
    WIFI,
    UNKNOWN,
}

enum class RemoteCommandType {
    REFRESH_PLAYLIST,
    TAKE_SCREENSHOT,
    IDENTIFY_SCREEN,
    REBOOT_APP,
    CLEAR_CACHE;

    companion object {
        fun fromWire(value: String): RemoteCommandType? =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) }
    }
}

data class RemoteCommand(
    val commandId: String,
    val type: RemoteCommandType,
    val payload: Map<String, String>,
)

data class DiagnosticError(
    val id: Long = 0L,
    val code: String,
    val message: String,
    val occurredAtIso: String,
)

data class ProofOfPlayEvent(
    val eventId: String,
    val assetId: String,
    val playlistId: String,
    val scheduleId: String?,
    val startedAtIso: String,
    val endedAtIso: String,
    val durationPlayedMs: Long,
    val completed: Boolean,
)

data class HeartbeatInput(
    val status: PlayerOperationalStatus,
    val currentPlaylistVersion: Int,
    val currentAssetId: String?,
    val downloadProgressPercent: Int,
)

data class HeartbeatOutcome(
    val serverTimeUtcIso: String,
    val requirePlaylistRefresh: Boolean,
    val expectedPlaylistVersion: Int,
    val config: DeviceRuntimeConfig,
    val remoteCommand: RemoteCommand?,
)

enum class OperatingMode {
    ACTIVE,
    SLEEPING,
}

