package com.signage.player.domain.usecase

import com.signage.player.core.config.TrustedClock
import com.signage.player.domain.model.ActiveScheduleResolution
import com.signage.player.domain.model.CompiledSchedule
import com.signage.player.domain.model.MediaAssetType
import com.signage.player.domain.model.PlaylistManifest
import com.signage.player.domain.model.ScheduledMediaItem
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import javax.inject.Inject

/**
 * Pure offline Dayparting & Priority resolver (`EMERGENCY_OVERRIDE` > `SCHEDULED_CAMPAIGN` > `FALLBACK_BASE`).
 * Filters out expired assets and assets missing from local SHA-256 cache.
 */
class ResolveActiveScheduleUseCase @Inject constructor(
    private val trustedClock: TrustedClock,
) {
    operator fun invoke(
        manifest: PlaylistManifest?,
        timezoneId: String,
        readyHashes: Set<String>,
        quarantinedHashes: Set<String> = emptySet(),
    ): ActiveScheduleResolution? {
        if (manifest == null || manifest.schedules.isEmpty()) return null

        val nowInstant = trustedClock.nowInstant()
        val zonedNow = trustedClock.nowZoned(timezoneId)
        val today = zonedNow.toLocalDate()
        val nowTime = zonedNow.toLocalTime()
        // CMS uses JS Day Index: 0 = Sunday, 1 = Monday, ..., 6 = Saturday
        val cmsDayOfWeek = zonedNow.dayOfWeek.value % 7

        val matchingCandidates = manifest.schedules
            .asSequence()
            .filter { schedule ->
                isScheduleActiveNow(schedule, today, nowTime, cmsDayOfWeek)
            }
            .mapNotNull { schedule ->
                val playable = schedule.items
                    .sortedBy { it.orderIndex }
                    .filter { item ->
                        isItemValidNow(item, nowInstant) &&
                            isItemPlayableLocally(item, readyHashes, quarantinedHashes)
                    }
                if (playable.isEmpty()) {
                    null
                } else {
                    ActiveScheduleResolution(schedule = schedule, playableItems = playable)
                }
            }
            .sortedWith(
                compareByDescending<ActiveScheduleResolution> { it.schedule.priority.rank }
                    .thenByDescending { it.schedule.priorityWeight }
            )
            .toList()

        return matchingCandidates.firstOrNull()
    }

    private fun isScheduleActiveNow(
        schedule: CompiledSchedule,
        today: LocalDate,
        nowTime: LocalTime,
        cmsDayOfWeek: Int,
    ): Boolean {
        if (schedule.daysOfWeek.isNotEmpty() && !schedule.daysOfWeek.contains(cmsDayOfWeek)) {
            return false
        }

        val startDate = schedule.startDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        if (startDate != null && today.isBefore(startDate)) return false

        val endDate = schedule.endDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        if (endDate != null && today.isAfter(endDate)) return false

        val startTime = runCatching { LocalTime.parse(schedule.startTime) }.getOrElse { LocalTime.MIN }
        val endTime = runCatching { LocalTime.parse(schedule.endTime) }.getOrElse { LocalTime.MAX }

        return if (!endTime.isBefore(startTime)) {
            !nowTime.isBefore(startTime) && !nowTime.isAfter(endTime)
        } else {
            // Overnight dayparting window (e.g., 22:00 -> 05:00)
            !nowTime.isBefore(startTime) || !nowTime.isAfter(endTime)
        }
    }

    private fun isItemValidNow(item: ScheduledMediaItem, nowInstant: Instant): Boolean {
        val validFrom = item.validFromIso?.let { runCatching { Instant.parse(it) }.getOrNull() }
        if (validFrom != null && nowInstant.isBefore(validFrom)) return false

        val validUntil = item.validUntilIso?.let { runCatching { Instant.parse(it) }.getOrNull() }
        if (validUntil != null && nowInstant.isAfter(validUntil)) return false

        return true
    }

    private fun isItemPlayableLocally(
        item: ScheduledMediaItem,
        readyHashes: Set<String>,
        quarantinedHashes: Set<String>,
    ): Boolean {
        if (item.assetType == MediaAssetType.WEB_URL) {
            return item.downloadUrl.isNotBlank()
        }
        if (item.sha256.isBlank() || quarantinedHashes.contains(item.sha256)) {
            return false
        }
        return readyHashes.contains(item.sha256)
    }
}

