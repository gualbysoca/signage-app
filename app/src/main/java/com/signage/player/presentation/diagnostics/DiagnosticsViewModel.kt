package com.signage.player.presentation.diagnostics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.signage.player.core.config.AppConfig
import com.signage.player.core.config.TrustedClock
import com.signage.player.core.wrappers.NetworkMonitorWrapper
import com.signage.player.core.wrappers.SystemMetricsWrapper
import com.signage.player.domain.model.AppRelease
import com.signage.player.domain.model.AppUpdateStatus
import com.signage.player.domain.model.CachedMediaAsset
import com.signage.player.domain.model.DiagnosticError
import com.signage.player.domain.model.NetworkType
import com.signage.player.domain.model.ScreenOrientation
import com.signage.player.domain.model.StorageStats
import com.signage.player.domain.repository.AppUpdateRepository
import com.signage.player.domain.repository.DeviceConfigRepository
import com.signage.player.domain.repository.MediaCacheRepository
import com.signage.player.domain.repository.PlaylistRepository
import com.signage.player.domain.repository.TelemetryRepository
import com.signage.player.domain.usecase.GarbageCollectAndVerifyCacheUseCase
import com.signage.player.domain.usecase.SyncPlaylistResult
import com.signage.player.domain.usecase.SyncPlaylistTransactionalUseCase
import com.signage.player.presentation.player.PlaybackRuntimeBridge
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject

data class DiagnosticsUiState(
    val showPinPrompt: Boolean = false,
    val pinError: String? = null,
    val showDiagnosticsPanel: Boolean = false,
    val isBusy: Boolean = false,
    val actionFeedback: String? = null,
    val deviceName: String = "---",
    val storeName: String = "---",
    val networkType: NetworkType = NetworkType.UNKNOWN,
    val ipAddress: String = "Sin IP",
    val wifiRssiDbm: Int? = null,
    val cmsLatencyMs: Long? = null,
    val isClockSynced: Boolean = false,
    val trustedStoreTime: String = "---",
    val systemTime: String = "---",
    val storageStats: StorageStats = StorageStats(0L, 1L, 0L, "", false),
    val ramFreeMb: Int = 0,
    val cpuTempCelsius: Double? = null,
    val orientation: ScreenOrientation = ScreenOrientation.DEG_0,
    val playlistVersion: Int = 0,
    val activeScheduleName: String = "Ninguna",
    val cachedAssets: List<CachedMediaAsset> = emptyList(),
    val recentErrors: List<DiagnosticError> = emptyList(),
    val appVersion: String = AppConfig.appVersion,
    val updateStatus: AppUpdateStatus = AppUpdateStatus.UpToDate,
)

@HiltViewModel
class DiagnosticsViewModel @Inject constructor(
    private val deviceConfigRepository: DeviceConfigRepository,
    private val playlistRepository: PlaylistRepository,
    private val mediaCacheRepository: MediaCacheRepository,
    private val telemetryRepository: TelemetryRepository,
    private val appUpdateRepository: AppUpdateRepository,
    private val syncPlaylistUseCase: SyncPlaylistTransactionalUseCase,
    private val gcAndVerifyCacheUseCase: GarbageCollectAndVerifyCacheUseCase,
    private val networkMonitor: NetworkMonitorWrapper,
    private val systemMetrics: SystemMetricsWrapper,
    private val trustedClock: TrustedClock,
    private val runtimeBridge: PlaybackRuntimeBridge,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DiagnosticsUiState())
    val uiState: StateFlow<DiagnosticsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                deviceConfigRepository.observeSession(),
                deviceConfigRepository.observeConfig(),
                mediaCacheRepository.observeReadyAssets(),
                telemetryRepository.observeRecentErrors(15),
                runtimeBridge.telemetryState,
            ) { session, config, assets, errors, playback ->
                _uiState.value.copy(
                    deviceName = session?.deviceName ?: "Sin Vincular",
                    storeName = session?.storeName ?: "---",
                    orientation = config.orientation,
                    playlistVersion = playback.currentPlaylistVersion,
                    activeScheduleName = playback.activeScheduleName ?: "Standby / Ninguna",
                    cachedAssets = assets,
                    recentErrors = errors,
                )
            }.collect { updated ->
                _uiState.value = updated
            }
        }
        viewModelScope.launch {
            appUpdateRepository.updateStatus.collect { status ->
                _uiState.update { it.copy(updateStatus = status) }
            }
        }
    }

    fun onSecretSequenceTriggered() {
        viewModelScope.launch {
            val config = deviceConfigRepository.getConfig()
            if (config.technicianPin.isBlank()) {
                openDiagnosticsPanel()
            } else {
                _uiState.update {
                    it.copy(
                        showPinPrompt = true,
                        pinError = null,
                    )
                }
            }
        }
    }

    fun submitTechnicianPin(enteredPin: String) {
        viewModelScope.launch {
            val expectedPin = deviceConfigRepository.getConfig().technicianPin
            if (enteredPin == expectedPin) {
                _uiState.update { it.copy(showPinPrompt = false, pinError = null) }
                openDiagnosticsPanel()
            } else {
                _uiState.update { it.copy(pinError = "PIN incorrecto. Intenta nuevamente.") }
            }
        }
    }

    fun dismissPinPrompt() {
        _uiState.update { it.copy(showPinPrompt = false, pinError = null) }
    }

    fun closeDiagnosticsPanel() {
        _uiState.update { it.copy(showDiagnosticsPanel = false, actionFeedback = null) }
    }

    fun refreshLiveTelemetry() {
        viewModelScope.launch {
            val net = networkMonitor.currentSnapshot()
            val metrics = systemMetrics.getRuntimeMetrics()
            val storage = mediaCacheRepository.getStorageStats()
            val config = deviceConfigRepository.getConfig()
            val latency = telemetryRepository.pingCmsLatencyMs()

            val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            val trustedFormatted = trustedClock.nowZoned(config.timezone).format(formatter)
            val systemFormatted = Instant.ofEpochMilli(System.currentTimeMillis())
                .atZone(ZoneId.systemDefault())
                .format(formatter)

            _uiState.update {
                it.copy(
                    networkType = net.networkType,
                    ipAddress = net.ipAddress ?: "Sin IP",
                    wifiRssiDbm = net.wifiRssiDbm,
                    cmsLatencyMs = latency,
                    isClockSynced = trustedClock.isTimeSynced(),
                    trustedStoreTime = "$trustedFormatted (${config.timezone})",
                    systemTime = systemFormatted,
                    storageStats = storage,
                    ramFreeMb = metrics.ramFreeMb,
                    cpuTempCelsius = metrics.cpuTempCelsius,
                )
            }
        }
    }

    fun syncNow() {
        viewModelScope.launch {
            val session = deviceConfigRepository.getSession()
            if (session == null) {
                _uiState.update { it.copy(actionFeedback = "Dispositivo no vinculado") }
                return@launch
            }
            _uiState.update { it.copy(isBusy = true, actionFeedback = "Sincronizando playlist...") }
            val result = syncPlaylistUseCase(
                deviceId = session.deviceId,
                currentlyPlayingSha256 = runtimeBridge.telemetryState.value.currentlyPlayingSha256,
                forceRefresh = true,
            )
            val feedback = when (result) {
                is SyncPlaylistResult.Activated ->
                    "Sincronizado v${result.version} (${result.totalAssets} activos, GC=${result.gcRemovedCount})"
                is SyncPlaylistResult.UpToDate ->
                    "Playlist al día (v${result.version})"
                is SyncPlaylistResult.Failed ->
                    "Error al sincronizar: ${result.reason}"
            }
            _uiState.update { it.copy(isBusy = false, actionFeedback = feedback) }
            refreshLiveTelemetry()
        }
    }

    fun cycleRotationPreview() {
        viewModelScope.launch {
            val current = deviceConfigRepository.getConfig().orientation
            val next = current.nextClockwise()
            deviceConfigRepository.updateLocalOrientationPreview(next)
            _uiState.update {
                it.copy(actionFeedback = "Rotación de prueba aplicada: ${next.degrees}°")
            }
        }
    }

    fun cleanUnreferencedCache() {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, actionFeedback = "Limpiando y verificando SHA-256...") }
            val (removed, corrupted) = gcAndVerifyCacheUseCase(
                currentlyPlayingSha256 = runtimeBridge.telemetryState.value.currentlyPlayingSha256,
            )
            _uiState.update {
                it.copy(
                    isBusy = false,
                    actionFeedback = "Caché limpiada: $removed eliminados, $corrupted corruptos purgados",
                )
            }
            refreshLiveTelemetry()
        }
    }

    fun prepareSystemWifiNavigation() {
        runtimeBridge.setSystemSettingsNavigationAllowed(true)
    }

    fun unpairDevice() {
        viewModelScope.launch {
            _uiState.update { it.copy(isBusy = true, showDiagnosticsPanel = false) }
            deviceConfigRepository.clearSession()
            playlistRepository.clearAllManifests()
            mediaCacheRepository.garbageCollectUnreferenced(emptySet())
            _uiState.update { it.copy(isBusy = false) }
        }
    }

    fun checkForAppUpdate() {
        viewModelScope.launch {
            appUpdateRepository.checkForUpdate(silentOnNetworkError = false)
        }
    }

    fun installAppUpdate(release: AppRelease) {
        viewModelScope.launch {
            appUpdateRepository.downloadAndInstall(release)
        }
    }

    private fun openDiagnosticsPanel() {
        _uiState.update { it.copy(showDiagnosticsPanel = true, actionFeedback = null) }
        refreshLiveTelemetry()
        viewModelScope.launch {
            appUpdateRepository.checkForUpdate(silentOnNetworkError = true)
        }
    }
}

