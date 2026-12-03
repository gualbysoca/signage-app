package com.signage.player.data.repository

import com.signage.player.data.local.DevicePreferencesDataSource
import com.signage.player.domain.model.DeviceRuntimeConfig
import com.signage.player.domain.model.DeviceSession
import com.signage.player.domain.model.ScreenOrientation
import com.signage.player.domain.repository.DeviceConfigRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DeviceConfigRepositoryImpl @Inject constructor(
    private val prefs: DevicePreferencesDataSource,
) : DeviceConfigRepository {
    override fun observeSession(): Flow<DeviceSession?> = prefs.observeSession()
    override fun observeConfig(): Flow<DeviceRuntimeConfig> = prefs.observeConfig()
    override fun observeCmsBaseUrl(): Flow<String> = prefs.observeCmsBaseUrl()
    override suspend fun getSession(): DeviceSession? = prefs.getSession()
    override suspend fun getConfig(): DeviceRuntimeConfig = prefs.getConfig()
    override suspend fun getCmsBaseUrl(): String = prefs.getCmsBaseUrl()
    override suspend fun saveSession(session: DeviceSession) = prefs.saveSession(session)
    override suspend fun updateConfig(config: DeviceRuntimeConfig) = prefs.updateConfig(config)
    override suspend fun updateLocalOrientationPreview(orientation: ScreenOrientation) =
        prefs.updateLocalOrientationPreview(orientation)
    override suspend fun updateCmsBaseUrl(url: String) = prefs.updateCmsBaseUrl(url)
    override suspend fun clearSession() = prefs.clearSession()
    override suspend fun getActivePlaylistVersion(): Int = prefs.getActivePlaylistVersion()
    override suspend fun setActivePlaylistVersion(version: Int) = prefs.setActivePlaylistVersion(version)
    override suspend fun getQuarantinedHashes(): Set<String> = prefs.getQuarantinedHashes()
    override suspend fun addQuarantinedHash(sha256: String) = prefs.addQuarantinedHash(sha256)
    override suspend fun setLastPlayingAssetHash(sha256: String?) = prefs.setLastPlayingAssetHash(sha256)
    override suspend fun getLastPlayingAssetHash(): String? = prefs.getLastPlayingAssetHash()
}

