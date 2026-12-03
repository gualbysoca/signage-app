package com.signage.player.data.repository

import com.signage.player.core.config.AppConfig
import com.signage.player.core.wrappers.NetworkMonitorWrapper
import com.signage.player.core.wrappers.SystemMetricsWrapper
import com.signage.player.data.local.DevicePreferencesDataSource
import com.signage.player.domain.model.DeviceRuntimeConfig
import com.signage.player.domain.model.DeviceSession
import com.signage.player.domain.model.PairingPollResult
import com.signage.player.domain.model.PairingSession
import com.signage.player.domain.model.ScreenOrientation
import com.signage.player.domain.repository.PairingRepository
import com.signage.player.generated.api.DevicesAndroidTVPlayerApi
import com.signage.player.generated.model.DeviceRuntimeConfigDto
import com.signage.player.generated.model.PairDeviceRequestDto
import com.signage.player.generated.model.PairingRequestDto
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PairingRepositoryImpl @Inject constructor(
    private val api: DevicesAndroidTVPlayerApi,
    private val prefs: DevicePreferencesDataSource,
    private val networkMonitor: NetworkMonitorWrapper,
    private val systemMetrics: SystemMetricsWrapper,
) : PairingRepository {

    override suspend fun requestPairing(): PairingSession {
        val rawInfo = systemMetrics.getDeviceInfo(null)
        val hardwareId = prefs.getOrPersistHardwareId(rawInfo.hardwareId)
        val net = networkMonitor.currentSnapshot()

        val response = api.requestDevicePairing(
            PairingRequestDto(
                hardwareId = hardwareId,
                macAddress = net.macAddress,
                model = rawInfo.model,
                osVersion = rawInfo.osVersion,
                appVersion = AppConfig.appVersion,
                screenResolution = rawInfo.screenResolution,
            )
        )

        if (!response.isSuccessful) {
            throw IOException("HTTP ${response.code()} requesting pairing session")
        }
        val body = response.body() ?: throw IOException("Empty response from /pairing/request")
        return PairingSession(
            pairingCode = body.pairingCode,
            expiresAtIso = body.expiresAt,
            pollIntervalSeconds = body.pollIntervalSeconds.coerceAtLeast(3),
        )
    }

    override suspend fun pollPairing(pairingCode: String): PairingPollResult {
        val rawInfo = systemMetrics.getDeviceInfo(null)
        val hardwareId = prefs.getOrPersistHardwareId(rawInfo.hardwareId)
        val net = networkMonitor.currentSnapshot()

        val response = api.pairDevice(
            PairDeviceRequestDto(
                pairingCode = pairingCode,
                hardwareId = hardwareId,
                macAddress = net.macAddress,
                appVersion = AppConfig.appVersion,
                model = rawInfo.model,
            )
        )

        return when (response.code()) {
            202 -> PairingPollResult.Pending
            200 -> {
                val dto = response.body()
                    ?: return PairingPollResult.Pending
                PairingPollResult.Paired(
                    DeviceSession(
                        deviceId = dto.deviceId,
                        deviceName = dto.deviceName,
                        storeId = dto.storeId,
                        storeName = dto.storeName,
                        apiToken = dto.apiToken,
                        config = dto.config.toDomain(),
                    )
                )
            }
            404, 410 -> PairingPollResult.ExpiredOrInvalid(
                "Pairing code expired or invalid (HTTP ${response.code()})"
            )
            else -> throw IOException("Unexpected HTTP ${response.code()} polling /devices/pair")
        }
    }
}

internal fun DeviceRuntimeConfigDto.toDomain(): DeviceRuntimeConfig = DeviceRuntimeConfig(
    orientation = ScreenOrientation.fromDegrees(orientation),
    volume = volume.coerceIn(0, 100),
    heartbeatIntervalSeconds = heartbeatIntervalSeconds.coerceIn(10, 3600),
    operatingHoursEnabled = operatingHoursEnabled,
    operatingStartTime = operatingStartTime,
    operatingEndTime = operatingEndTime,
    timezone = timezone,
    technicianPin = technicianPin,
)

