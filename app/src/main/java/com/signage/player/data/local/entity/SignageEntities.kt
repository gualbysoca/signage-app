package com.signage.player.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "manifests")
data class ManifestEntity(
    @PrimaryKey val version: Int,
    val deviceId: String,
    val generatedAtIso: String,
    val tickerEnabled: Boolean,
    val tickerMessagesJson: String,
    val tickerSpeedPxPerSec: Int,
    val tickerShowClock: Boolean,
    val isActive: Boolean,
    val savedAtEpochMs: Long,
)

@Entity(
    tableName = "schedules",
    indices = [Index(value = ["manifestVersion"])],
)
data class ScheduleEntity(
    @PrimaryKey val scheduleKey: String, // "$manifestVersion:$scheduleId"
    val manifestVersion: Int,
    val scheduleId: String,
    val playlistId: String,
    val playlistName: String,
    val priority: String,
    val priorityWeight: Int,
    val startDate: String?,
    val endDate: String?,
    val daysOfWeekCsv: String,
    val startTime: String,
    val endTime: String,
)

@Entity(
    tableName = "schedule_items",
    indices = [Index(value = ["scheduleKey"])],
)
data class ScheduleItemEntity(
    @PrimaryKey val itemKey: String, // "$manifestVersion:$scheduleId:$itemId:$orderIndex"
    val scheduleKey: String,
    val manifestVersion: Int,
    val itemId: String,
    val orderIndex: Int,
    val assetId: String,
    val assetType: String,
    val fileName: String,
    val mimeType: String,
    val downloadUrl: String,
    val sha256: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val transition: String,
    val validFromIso: String?,
    val validUntilIso: String?,
)

@Entity(tableName = "cached_media")
data class CachedMediaEntity(
    @PrimaryKey val sha256: String,
    val localPath: String,
    val extension: String,
    val mimeType: String,
    val sizeBytes: Long,
    val status: String, // READY, STAGING, CORRUPTED
    val verifiedAtEpochMs: Long,
)

@Entity(
    tableName = "proof_of_play_queue",
    indices = [Index(value = ["createdAtEpochMs"])],
)
data class ProofOfPlayEntity(
    @PrimaryKey val eventId: String,
    val assetId: String,
    val playlistId: String,
    val scheduleId: String?,
    val startedAtIso: String,
    val endedAtIso: String,
    val durationPlayedMs: Long,
    val completed: Boolean,
    val createdAtEpochMs: Long,
)

@Entity(tableName = "diagnostic_errors")
data class DiagnosticErrorEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val code: String,
    val message: String,
    val occurredAtIso: String,
)

