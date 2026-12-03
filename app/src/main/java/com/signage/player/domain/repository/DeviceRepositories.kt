package com.signage.player.domain.repository

import com.signage.player.domain.model.DeviceRuntimeConfig
import com.signage.player.domain.model.DeviceSession
import com.signage.player.domain.model.PairingPollResult
import com.signage.player.domain.model.PairingSession
import com.signage.player.domain.model.ScreenOrientation
import kotlinx.coroutines.flow.Flow

interface PairingRepository {
    suspend fun requestPairing(): PairingSession
    suspend fun pollPairing(pairingCode: String): PairingPollResult
}

interface DeviceConfigRepository {
    fun observeSession(): Flow<DeviceSession?>
    fun observeConfig(): Flow<DeviceRuntimeConfig>
    fun observeCmsBaseUrl(): Flow<String>
    suspend fun getSession(): DeviceSession?
    suspend fun getConfig(): DeviceRuntimeConfig
    suspend fun getCmsBaseUrl(): String
    suspend fun saveSession(session: DeviceSession)
    suspend fun updateConfig(config: DeviceRuntimeConfig)
    suspend fun updateLocalOrientationPreview(orientation: ScreenOrientation)
    suspend fun updateCmsBaseUrl(url: String)
    suspend fun clearSession()
    suspend fun getActivePlaylistVersion(): Int
    suspend fun setActivePlaylistVersion(version: Int)
    suspend fun getQuarantinedHashes(): Set<String>
    suspend fun addQuarantinedHash(sha256: String)
    suspend fun setLastPlayingAssetHash(sha256: String?)
    suspend fun getLastPlayingAssetHash(): String?
}

