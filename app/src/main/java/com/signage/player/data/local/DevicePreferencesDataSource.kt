package com.signage.player.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.signage.player.core.config.AppConfig
import com.signage.player.core.config.CmsBaseUrlNormalizer
import com.signage.player.core.wrappers.CryptoStorageWrapper
import com.signage.player.data.remote.SessionRuntimeState
import com.signage.player.domain.model.DeviceRuntimeConfig
import com.signage.player.domain.model.DeviceSession
import com.signage.player.domain.model.ScreenOrientation
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.signageDataStore: DataStore<Preferences> by preferencesDataStore(name = "signage_device_prefs")

@Singleton
class DevicePreferencesDataSource @Inject constructor(
    @ApplicationContext private val context: Context,
    private val cryptoStorage: CryptoStorageWrapper,
    private val sessionRuntimeState: SessionRuntimeState,
) {
    private val dataStore = context.signageDataStore

    fun observeSession(): Flow<DeviceSession?> = dataStore.data.map { prefs ->
        val deviceId = prefs[KEY_DEVICE_ID] ?: return@map null
        val encryptedToken = prefs[KEY_ENCRYPTED_API_TOKEN] ?: return@map null
        val plainToken = cryptoStorage.decrypt(encryptedToken) ?: return@map null
        if (deviceId.isBlank() || plainToken.isBlank()) return@map null

        sessionRuntimeState.setToken(plainToken)
        sessionRuntimeState.setBaseUrl(resolveActiveBaseUrl(prefs))

        DeviceSession(
            deviceId = deviceId,
            deviceName = prefs[KEY_DEVICE_NAME] ?: "Android TV",
            storeId = prefs[KEY_STORE_ID] ?: "",
            storeName = prefs[KEY_STORE_NAME] ?: "",
            apiToken = plainToken,
            config = readConfigFromPrefs(prefs),
        )
    }

    fun observeConfig(): Flow<DeviceRuntimeConfig> = dataStore.data.map { readConfigFromPrefs(it) }

    fun observeCmsBaseUrl(): Flow<String> = dataStore.data.map { prefs ->
        val url = resolveActiveBaseUrl(prefs)
        sessionRuntimeState.setBaseUrl(url)
        url
    }

    suspend fun getSession(): DeviceSession? = observeSession().first()

    suspend fun getConfig(): DeviceRuntimeConfig = observeConfig().first()

    suspend fun getCmsBaseUrl(): String = observeCmsBaseUrl().first()

    suspend fun getOrPersistHardwareId(generatedId: String): String {
        val current = dataStore.data.first()[KEY_HARDWARE_ID_BACKUP]
        if (!current.isNullOrBlank()) return current
        dataStore.edit { it[KEY_HARDWARE_ID_BACKUP] = generatedId }
        return generatedId
    }

    suspend fun saveSession(session: DeviceSession) {
        val encrypted = cryptoStorage.encrypt(session.apiToken)
        sessionRuntimeState.setToken(session.apiToken)
        dataStore.edit { prefs ->
            prefs[KEY_DEVICE_ID] = session.deviceId
            prefs[KEY_DEVICE_NAME] = session.deviceName
            prefs[KEY_STORE_ID] = session.storeId
            prefs[KEY_STORE_NAME] = session.storeName
            prefs[KEY_ENCRYPTED_API_TOKEN] = encrypted
            writeConfigToPrefs(prefs, session.config)
        }
    }

    suspend fun updateConfig(config: DeviceRuntimeConfig) {
        dataStore.edit { prefs -> writeConfigToPrefs(prefs, config) }
    }

    suspend fun updateLocalOrientationPreview(orientation: ScreenOrientation) {
        dataStore.edit { prefs -> prefs[KEY_ORIENTATION] = orientation.degrees }
    }

    suspend fun updateCmsBaseUrl(url: String) {
        val normalized = CmsBaseUrlNormalizer.normalizeBaseUrl(url)
        sessionRuntimeState.setBaseUrl(normalized)
        dataStore.edit { prefs -> prefs[KEY_CMS_BASE_URL] = normalized }
    }

    suspend fun clearSession() {
        sessionRuntimeState.setToken(null)
        dataStore.edit { prefs ->
            prefs.remove(KEY_DEVICE_ID)
            prefs.remove(KEY_DEVICE_NAME)
            prefs.remove(KEY_STORE_ID)
            prefs.remove(KEY_STORE_NAME)
            prefs.remove(KEY_ENCRYPTED_API_TOKEN)
            prefs[KEY_ACTIVE_PLAYLIST_VERSION] = 0
        }
    }

    suspend fun getActivePlaylistVersion(): Int =
        dataStore.data.first()[KEY_ACTIVE_PLAYLIST_VERSION] ?: 0

    suspend fun setActivePlaylistVersion(version: Int) {
        dataStore.edit { prefs -> prefs[KEY_ACTIVE_PLAYLIST_VERSION] = version }
    }

    suspend fun getQuarantinedHashes(): Set<String> =
        dataStore.data.first()[KEY_QUARANTINED_HASHES] ?: emptySet()

    suspend fun addQuarantinedHash(sha256: String) {
        if (sha256.isBlank()) return
        dataStore.edit { prefs ->
            val current = prefs[KEY_QUARANTINED_HASHES] ?: emptySet()
            prefs[KEY_QUARANTINED_HASHES] = current + sha256
        }
    }

    suspend fun clearQuarantinedHashes() {
        dataStore.edit { prefs -> prefs.remove(KEY_QUARANTINED_HASHES) }
    }

    suspend fun setLastPlayingAssetHash(sha256: String?) {
        dataStore.edit { prefs ->
            if (sha256.isNullOrBlank()) {
                prefs.remove(KEY_LAST_PLAYING_SHA256)
            } else {
                prefs[KEY_LAST_PLAYING_SHA256] = sha256
            }
        }
    }

    suspend fun getLastPlayingAssetHash(): String? =
        dataStore.data.first()[KEY_LAST_PLAYING_SHA256]

    private fun readConfigFromPrefs(prefs: Preferences): DeviceRuntimeConfig = DeviceRuntimeConfig(
        orientation = ScreenOrientation.fromDegrees(prefs[KEY_ORIENTATION] ?: 0),
        volume = prefs[KEY_VOLUME] ?: 80,
        heartbeatIntervalSeconds = prefs[KEY_HEARTBEAT_INTERVAL] ?: AppConfig.DEFAULT_HEARTBEAT_INTERVAL_SECONDS,
        operatingHoursEnabled = prefs[KEY_OPERATING_HOURS_ENABLED] ?: true,
        operatingStartTime = prefs[KEY_OPERATING_START_TIME] ?: "07:30",
        operatingEndTime = prefs[KEY_OPERATING_END_TIME] ?: "22:30",
        timezone = prefs[KEY_TIMEZONE] ?: "America/La_Paz",
        technicianPin = prefs[KEY_TECHNICIAN_PIN] ?: "2580",
    )

    private fun writeConfigToPrefs(
        prefs: androidx.datastore.preferences.core.MutablePreferences,
        config: DeviceRuntimeConfig,
    ) {
        prefs[KEY_ORIENTATION] = config.orientation.degrees
        prefs[KEY_VOLUME] = config.volume
        prefs[KEY_HEARTBEAT_INTERVAL] = config.heartbeatIntervalSeconds
        prefs[KEY_OPERATING_HOURS_ENABLED] = config.operatingHoursEnabled
        prefs[KEY_OPERATING_START_TIME] = config.operatingStartTime
        prefs[KEY_OPERATING_END_TIME] = config.operatingEndTime
        prefs[KEY_TIMEZONE] = config.timezone
        prefs[KEY_TECHNICIAN_PIN] = config.technicianPin
    }

    private fun resolveActiveBaseUrl(prefs: Preferences): String {
        val stored = prefs[KEY_CMS_BASE_URL]
        if (stored.isNullOrBlank() || stored.equals(LEGACY_DEV_CMS_URL, ignoreCase = true)) {
            return AppConfig.defaultCmsBaseUrl
        }
        return stored
    }

    private companion object {
        const val LEGACY_DEV_CMS_URL = "https://signage-dev.simpler.bo/"
        val KEY_DEVICE_ID = stringPreferencesKey("device_id")
        val KEY_DEVICE_NAME = stringPreferencesKey("device_name")
        val KEY_STORE_ID = stringPreferencesKey("store_id")
        val KEY_STORE_NAME = stringPreferencesKey("store_name")
        val KEY_ENCRYPTED_API_TOKEN = stringPreferencesKey("encrypted_api_token")
        val KEY_HARDWARE_ID_BACKUP = stringPreferencesKey("hardware_id_backup")
        val KEY_CMS_BASE_URL = stringPreferencesKey("cms_base_url")
        val KEY_ACTIVE_PLAYLIST_VERSION = intPreferencesKey("active_playlist_version")
        val KEY_ORIENTATION = intPreferencesKey("config_orientation")
        val KEY_VOLUME = intPreferencesKey("config_volume")
        val KEY_HEARTBEAT_INTERVAL = intPreferencesKey("config_heartbeat_interval_sec")
        val KEY_OPERATING_HOURS_ENABLED = booleanPreferencesKey("config_operating_hours_enabled")
        val KEY_OPERATING_START_TIME = stringPreferencesKey("config_operating_start_time")
        val KEY_OPERATING_END_TIME = stringPreferencesKey("config_operating_end_time")
        val KEY_TIMEZONE = stringPreferencesKey("config_timezone")
        val KEY_TECHNICIAN_PIN = stringPreferencesKey("config_technician_pin")
        val KEY_QUARANTINED_HASHES = stringSetPreferencesKey("quarantined_hashes")
        val KEY_LAST_PLAYING_SHA256 = stringPreferencesKey("last_playing_asset_sha256")
    }
}

