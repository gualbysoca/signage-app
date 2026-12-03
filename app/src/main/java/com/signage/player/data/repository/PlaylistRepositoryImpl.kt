package com.signage.player.data.repository

import com.signage.player.core.config.CmsBaseUrlNormalizer
import com.signage.player.core.config.TrustedClock
import com.signage.player.data.local.DevicePreferencesDataSource
import com.signage.player.data.local.dao.ManifestDao
import com.signage.player.data.local.entity.ManifestEntity
import com.signage.player.data.local.entity.ScheduleEntity
import com.signage.player.data.local.entity.ScheduleItemEntity
import com.signage.player.domain.model.CompiledSchedule
import com.signage.player.domain.model.MediaAssetType
import com.signage.player.domain.model.PlaylistManifest
import com.signage.player.domain.model.SchedulePriority
import com.signage.player.domain.model.ScheduledMediaItem
import com.signage.player.domain.model.TickerConfig
import com.signage.player.domain.model.TransitionEffect
import com.signage.player.domain.repository.PlaylistRepository
import com.signage.player.generated.api.DevicesAndroidTVPlayerApi
import com.signage.player.generated.model.DevicePlaylistManifestDto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.mapLatest
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlaylistRepositoryImpl @Inject constructor(
    private val api: DevicesAndroidTVPlayerApi,
    private val manifestDao: ManifestDao,
    private val prefs: DevicePreferencesDataSource,
    private val trustedClock: TrustedClock,
    private val json: Json,
) : PlaylistRepository {

    override fun observeActiveManifest(): Flow<PlaylistManifest?> =
        manifestDao.observeActiveManifest().mapLatest { entity ->
            entity?.let { assembleDomainManifest(it) }
        }

    override suspend fun getActiveManifest(): PlaylistManifest? {
        val entity = manifestDao.getActiveManifest() ?: return null
        return assembleDomainManifest(entity)
    }

    override suspend fun fetchRemoteManifest(deviceId: String): PlaylistManifest {
        val response = api.getDevicePlaylist(deviceId)
        if (!response.isSuccessful) {
            throw IOException("HTTP ${response.code()} fetching device playlist")
        }
        val dto = response.body() ?: throw IOException("Empty playlist response")
        val cmsBaseUrl = prefs.getCmsBaseUrl()
        return dto.toDomain(cmsBaseUrl)
    }

    override suspend fun activateManifestTransactionally(manifest: PlaylistManifest) {
        val messagesJson = json.encodeToString(
            ListSerializer(String.serializer()),
            manifest.tickerConfig.messages,
        )
        val manifestEntity = ManifestEntity(
            version = manifest.effectivePlaylistVersion,
            deviceId = manifest.deviceId,
            generatedAtIso = manifest.generatedAtIso,
            tickerEnabled = manifest.tickerConfig.enabled,
            tickerMessagesJson = messagesJson,
            tickerSpeedPxPerSec = manifest.tickerConfig.speedPxPerSec,
            tickerShowClock = manifest.tickerConfig.showClock,
            isActive = true,
            savedAtEpochMs = trustedClock.nowEpochMs(),
        )

        val scheduleEntities = mutableListOf<ScheduleEntity>()
        val itemEntities = mutableListOf<ScheduleItemEntity>()

        for (sc in manifest.schedules) {
            val scheduleKey = "${manifest.effectivePlaylistVersion}:${sc.scheduleId}"
            scheduleEntities += ScheduleEntity(
                scheduleKey = scheduleKey,
                manifestVersion = manifest.effectivePlaylistVersion,
                scheduleId = sc.scheduleId,
                playlistId = sc.playlistId,
                playlistName = sc.playlistName,
                priority = sc.priority.name,
                priorityWeight = sc.priorityWeight,
                startDate = sc.startDate,
                endDate = sc.endDate,
                daysOfWeekCsv = sc.daysOfWeek.joinToString(","),
                startTime = sc.startTime,
                endTime = sc.endTime,
            )

            for (item in sc.items) {
                itemEntities += ScheduleItemEntity(
                    itemKey = "$scheduleKey:${item.itemId}:${item.orderIndex}",
                    scheduleKey = scheduleKey,
                    manifestVersion = manifest.effectivePlaylistVersion,
                    itemId = item.itemId,
                    orderIndex = item.orderIndex,
                    assetId = item.assetId,
                    assetType = item.assetType.name,
                    fileName = item.fileName,
                    mimeType = item.mimeType,
                    downloadUrl = item.downloadUrl,
                    sha256 = item.sha256,
                    sizeBytes = item.sizeBytes,
                    durationMs = item.durationMs,
                    transition = item.transition.name,
                    validFromIso = item.validFromIso,
                    validUntilIso = item.validUntilIso,
                )
            }
        }

        manifestDao.activateManifestTransactionally(manifestEntity, scheduleEntities, itemEntities)
    }

    override suspend fun clearAllManifests() {
        manifestDao.clearAll()
    }

    private suspend fun assembleDomainManifest(entity: ManifestEntity): PlaylistManifest {
        val scheduleRows = manifestDao.getSchedulesForVersion(entity.version)
        val itemRows = manifestDao.getItemsForVersion(entity.version)
        val itemsBySchedule = itemRows.groupBy { it.scheduleKey }

        val messages = runCatching {
            json.decodeFromString(ListSerializer(String.serializer()), entity.tickerMessagesJson)
        }.getOrDefault(emptyList())

        val compiledSchedules = scheduleRows.map { row ->
            val items = itemsBySchedule[row.scheduleKey].orEmpty()
                .sortedBy { it.orderIndex }
                .map { item ->
                    ScheduledMediaItem(
                        itemId = item.itemId,
                        orderIndex = item.orderIndex,
                        assetId = item.assetId,
                        assetType = MediaAssetType.fromWire(item.assetType),
                        fileName = item.fileName,
                        mimeType = item.mimeType,
                        downloadUrl = item.downloadUrl,
                        sha256 = item.sha256,
                        sizeBytes = item.sizeBytes,
                        durationMs = item.durationMs,
                        transition = TransitionEffect.fromWire(item.transition),
                        validFromIso = item.validFromIso,
                        validUntilIso = item.validUntilIso,
                    )
                }

            val days = row.daysOfWeekCsv
                .split(',')
                .mapNotNull { it.trim().toIntOrNull() }

            CompiledSchedule(
                scheduleId = row.scheduleId,
                playlistId = row.playlistId,
                playlistName = row.playlistName,
                priority = SchedulePriority.fromWire(row.priority),
                priorityWeight = row.priorityWeight,
                startDate = row.startDate,
                endDate = row.endDate,
                daysOfWeek = days,
                startTime = row.startTime,
                endTime = row.endTime,
                items = items,
            )
        }

        return PlaylistManifest(
            deviceId = entity.deviceId,
            effectivePlaylistVersion = entity.version,
            generatedAtIso = entity.generatedAtIso,
            tickerConfig = TickerConfig(
                enabled = entity.tickerEnabled,
                messages = messages,
                speedPxPerSec = entity.tickerSpeedPxPerSec,
                showClock = entity.tickerShowClock,
            ),
            schedules = compiledSchedules,
        )
    }

    private fun DevicePlaylistManifestDto.toDomain(cmsBaseUrl: String): PlaylistManifest =
        PlaylistManifest(
            deviceId = deviceId,
            effectivePlaylistVersion = effectivePlaylistVersion,
            generatedAtIso = generatedAt,
            tickerConfig = TickerConfig(
                enabled = tickerConfig.enabled,
                messages = tickerConfig.messages,
                speedPxPerSec = tickerConfig.speedPxPerSec,
                showClock = tickerConfig.showClock,
            ),
            schedules = schedules.map { sc ->
                CompiledSchedule(
                    scheduleId = sc.scheduleId,
                    playlistId = sc.playlistId,
                    playlistName = sc.playlistName,
                    priority = SchedulePriority.fromWire(sc.priority.value),
                    priorityWeight = sc.priorityWeight,
                    startDate = sc.startDate,
                    endDate = sc.endDate,
                    daysOfWeek = sc.daysOfWeek,
                    startTime = sc.startTime,
                    endTime = sc.endTime,
                    items = sc.items.map { item ->
                        ScheduledMediaItem(
                            itemId = item.itemId,
                            orderIndex = item.orderIndex,
                            assetId = item.assetId,
                            assetType = MediaAssetType.fromWire(item.assetType.value),
                            fileName = item.fileName,
                            mimeType = item.mimeType,
                            downloadUrl = CmsBaseUrlNormalizer.resolveDownloadUrl(item.downloadUrl, cmsBaseUrl),
                            sha256 = item.sha256,
                            sizeBytes = item.sizeBytes,
                            durationMs = item.durationMs,
                            transition = TransitionEffect.fromWire(item.transition.value),
                            validFromIso = item.validFrom,
                            validUntilIso = item.validUntil,
                        )
                    },
                )
            },
        )
}

