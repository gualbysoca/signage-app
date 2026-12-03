package com.signage.player.domain.model

enum class ScreenOrientation(val degrees: Int) {
    DEG_0(0),
    DEG_90(90),
    DEG_180(180),
    DEG_270(270);

    fun nextClockwise(): ScreenOrientation = when (this) {
        DEG_0 -> DEG_90
        DEG_90 -> DEG_180
        DEG_180 -> DEG_270
        DEG_270 -> DEG_0
    }

    companion object {
        fun fromDegrees(degrees: Int): ScreenOrientation =
            entries.firstOrNull { it.degrees == degrees } ?: DEG_0
    }
}

data class DeviceRuntimeConfig(
    val orientation: ScreenOrientation = ScreenOrientation.DEG_0,
    val volume: Int = 80,
    val heartbeatIntervalSeconds: Int = 60,
    val operatingHoursEnabled: Boolean = true,
    val operatingStartTime: String = "07:30",
    val operatingEndTime: String = "22:30",
    val timezone: String = "America/La_Paz",
    val technicianPin: String = "2580",
)

data class DeviceSession(
    val deviceId: String,
    val deviceName: String,
    val storeId: String,
    val storeName: String,
    val apiToken: String,
    val config: DeviceRuntimeConfig,
)

sealed interface PairingPollResult {
    data object Pending : PairingPollResult
    data class Paired(val session: DeviceSession) : PairingPollResult
    data class ExpiredOrInvalid(val message: String) : PairingPollResult
}

data class PairingSession(
    val pairingCode: String,
    val expiresAtIso: String,
    val pollIntervalSeconds: Int,
)

