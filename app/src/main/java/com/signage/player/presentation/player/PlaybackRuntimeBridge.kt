package com.signage.player.presentation.player

import com.signage.player.domain.model.PlayerOperationalStatus
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

data class PlayerTelemetryState(
    val status: PlayerOperationalStatus = PlayerOperationalStatus.IDLE,
    val currentPlaylistVersion: Int = 0,
    val currentAssetId: String? = null,
    val currentlyPlayingSha256: String? = null,
    val downloadProgressPercent: Int = 100,
    val activeScheduleName: String? = null,
)

@Singleton
class PlaybackRuntimeBridge @Inject constructor() {

    private val _telemetryState = MutableStateFlow(PlayerTelemetryState())
    val telemetryState: StateFlow<PlayerTelemetryState> = _telemetryState.asStateFlow()

    private val _identifyOverlayRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val identifyOverlayRequests: SharedFlow<Unit> = _identifyOverlayRequests.asSharedFlow()

    private val _allowBackgroundForSystemSettings = MutableStateFlow(false)
    val allowBackgroundForSystemSettings: StateFlow<Boolean> = _allowBackgroundForSystemSettings.asStateFlow()

    fun updatePlaybackTelemetry(
        status: PlayerOperationalStatus,
        playlistVersion: Int,
        assetId: String?,
        sha256: String?,
        scheduleName: String?,
    ) {
        _telemetryState.update {
            it.copy(
                status = status,
                currentPlaylistVersion = playlistVersion,
                currentAssetId = assetId,
                currentlyPlayingSha256 = sha256,
                activeScheduleName = scheduleName,
            )
        }
    }

    fun updateDownloadProgress(percent: Int, isDownloading: Boolean) {
        _telemetryState.update { current ->
            current.copy(
                downloadProgressPercent = percent.coerceIn(0, 100),
                status = if (isDownloading && current.status == PlayerOperationalStatus.IDLE) {
                    PlayerOperationalStatus.DOWNLOADING
                } else {
                    current.status
                },
            )
        }
    }

    fun triggerIdentifyScreen() {
        _identifyOverlayRequests.tryEmit(Unit)
    }

    fun setSystemSettingsNavigationAllowed(allowed: Boolean) {
        _allowBackgroundForSystemSettings.value = allowed
    }
}

