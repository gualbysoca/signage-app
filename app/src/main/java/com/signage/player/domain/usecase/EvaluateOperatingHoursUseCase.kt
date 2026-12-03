package com.signage.player.domain.usecase

import com.signage.player.core.config.TrustedClock
import com.signage.player.domain.model.DeviceRuntimeConfig
import com.signage.player.domain.model.OperatingMode
import java.time.LocalTime
import javax.inject.Inject

/**
 * Evaluates CMS operating hours in the store's timezone to protect the TV panel overnight (SLEEPING mode).
 */
class EvaluateOperatingHoursUseCase @Inject constructor(
    private val trustedClock: TrustedClock,
) {
    operator fun invoke(config: DeviceRuntimeConfig): OperatingMode {
        if (!config.operatingHoursEnabled) return OperatingMode.ACTIVE

        val start = parseLocalTimeOrNull(config.operatingStartTime) ?: return OperatingMode.ACTIVE
        val end = parseLocalTimeOrNull(config.operatingEndTime) ?: return OperatingMode.ACTIVE
        val nowTime = trustedClock.nowZoned(config.timezone).toLocalTime()

        val isInsideOperatingWindow = if (!end.isBefore(start)) {
            !nowTime.isBefore(start) && !nowTime.isAfter(end)
        } else {
            // Overnight operating schedule (e.g., 18:00 -> 04:00)
            !nowTime.isBefore(start) || !nowTime.isAfter(end)
        }

        return if (isInsideOperatingWindow) OperatingMode.ACTIVE else OperatingMode.SLEEPING
    }

    private fun parseLocalTimeOrNull(value: String): LocalTime? =
        runCatching { LocalTime.parse(value.trim()) }.getOrNull()
}

