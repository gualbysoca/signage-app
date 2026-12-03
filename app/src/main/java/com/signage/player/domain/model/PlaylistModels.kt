package com.signage.player.domain.model

enum class SchedulePriority(val rank: Int) {
    EMERGENCY_OVERRIDE(3),
    SCHEDULED_CAMPAIGN(2),
    FALLBACK_BASE(1);

    companion object {
        fun fromWire(value: String): SchedulePriority =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: FALLBACK_BASE
    }
}

enum class MediaAssetType {
    VIDEO,
    IMAGE,
    WEB_URL;

    companion object {
        fun fromWire(value: String): MediaAssetType =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: IMAGE
    }
}

enum class TransitionEffect {
    CUT,
    CROSSFADE;

    companion object {
        fun fromWire(value: String): TransitionEffect =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: CUT
    }
}

data class TickerConfig(
    val enabled: Boolean = false,
    val messages: List<String> = emptyList(),
    val speedPxPerSec: Int = 60,
    val showClock: Boolean = false,
)

data class ScheduledMediaItem(
    val itemId: String,
    val orderIndex: Int,
    val assetId: String,
    val assetType: MediaAssetType,
    val fileName: String,
    val mimeType: String,
    val downloadUrl: String,
    val sha256: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val transition: TransitionEffect,
    val validFromIso: String?,
    val validUntilIso: String?,
)

data class CompiledSchedule(
    val scheduleId: String,
    val playlistId: String,
    val playlistName: String,
    val priority: SchedulePriority,
    val priorityWeight: Int,
    val startDate: String?,
    val endDate: String?,
    val daysOfWeek: List<Int>,
    val startTime: String,
    val endTime: String,
    val items: List<ScheduledMediaItem>,
)

data class PlaylistManifest(
    val deviceId: String,
    val effectivePlaylistVersion: Int,
    val generatedAtIso: String,
    val tickerConfig: TickerConfig,
    val schedules: List<CompiledSchedule>,
)

data class ActiveScheduleResolution(
    val schedule: CompiledSchedule,
    val playableItems: List<ScheduledMediaItem>,
)

