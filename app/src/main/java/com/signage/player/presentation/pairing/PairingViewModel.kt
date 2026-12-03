package com.signage.player.presentation.pairing

import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.signage.player.core.config.AppConfig
import com.signage.player.core.config.AppLogger
import com.signage.player.core.config.CmsBaseUrlNormalizer
import com.signage.player.core.wrappers.NetworkMonitorWrapper
import com.signage.player.core.wrappers.QrCodeGeneratorWrapper
import com.signage.player.core.wrappers.SystemMetricsWrapper
import com.signage.player.data.local.DevicePreferencesDataSource
import com.signage.player.domain.model.AppRelease
import com.signage.player.domain.model.AppUpdateStatus
import com.signage.player.domain.model.NetworkType
import com.signage.player.domain.model.PairingPollResult
import com.signage.player.domain.repository.AppUpdateRepository
import com.signage.player.domain.repository.DeviceConfigRepository
import com.signage.player.domain.repository.PairingRepository
import com.signage.player.domain.usecase.SyncPlaylistTransactionalUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Instant
import javax.inject.Inject
import kotlin.math.min

data class PairingUiState(
    val pairingCodeFormatted: String = "--- · ---",
    val rawCode: String = "",
    val qrBitmap: ImageBitmap? = null,
    val remainingSeconds: Int = 0,
    val isRequestingCode: Boolean = true,
    val isOfflineBackoff: Boolean = false,
    val statusMessage: String = "Solicitando código de vinculación...",
    val isInitialSyncing: Boolean = false,
    val initialSyncProgress: Int = 0,
    val networkType: NetworkType = NetworkType.UNKNOWN,
    val ipAddress: String = "Sin IP",
    val hardwareIdShort: String = "---",
    val appVersion: String = AppConfig.appVersion,
    val cmsBaseUrl: String = AppConfig.defaultCmsBaseUrl,
    val showServerUrlDialog: Boolean = false,
    val updateStatus: AppUpdateStatus = AppUpdateStatus.UpToDate,
)

@HiltViewModel
class PairingViewModel @Inject constructor(
    private val pairingRepository: PairingRepository,
    private val deviceConfigRepository: DeviceConfigRepository,
    private val appUpdateRepository: AppUpdateRepository,
    private val syncPlaylistUseCase: SyncPlaylistTransactionalUseCase,
    private val prefs: DevicePreferencesDataSource,
    private val networkMonitor: NetworkMonitorWrapper,
    private val systemMetrics: SystemMetricsWrapper,
    private val qrCodeGenerator: QrCodeGeneratorWrapper,
    private val logger: AppLogger,
) : ViewModel() {

    private val _uiState = MutableStateFlow(PairingUiState())
    val uiState: StateFlow<PairingUiState> = _uiState.asStateFlow()

    private var pairingLoopJob: Job? = null
    private var countdownJob: Job? = null

    init {
        viewModelScope.launch {
            val rawInfo = systemMetrics.getDeviceInfo(null)
            val hwId = prefs.getOrPersistHardwareId(rawInfo.hardwareId)
            val cmsUrl = deviceConfigRepository.getCmsBaseUrl()
            _uiState.update {
                it.copy(
                    hardwareIdShort = hwId.takeLast(8).uppercase(),
                    cmsBaseUrl = cmsUrl,
                )
            }
            refreshNetworkTelemetry()
            startPairingCycle()
        }
        viewModelScope.launch {
            appUpdateRepository.updateStatus.collect { status ->
                _uiState.update { it.copy(updateStatus = status) }
            }
        }
        viewModelScope.launch {
            appUpdateRepository.checkForUpdate(silentOnNetworkError = true)
        }
    }

    fun installAppUpdate(release: AppRelease) {
        viewModelScope.launch {
            appUpdateRepository.downloadAndInstall(release)
        }
    }

    fun refreshCode() {
        startPairingCycle()
    }

    fun openServerDialog() {
        _uiState.update { it.copy(showServerUrlDialog = true) }
    }

    fun dismissServerDialog() {
        _uiState.update { it.copy(showServerUrlDialog = false) }
    }

    fun saveCmsServerUrl(rawUrl: String) {
        viewModelScope.launch {
            val normalized = CmsBaseUrlNormalizer.normalizeBaseUrl(rawUrl)
            deviceConfigRepository.updateCmsBaseUrl(normalized)
            _uiState.update {
                it.copy(
                    cmsBaseUrl = normalized,
                    showServerUrlDialog = false,
                )
            }
            startPairingCycle()
        }
    }

    private fun startPairingCycle() {
        pairingLoopJob?.cancel()
        countdownJob?.cancel()

        pairingLoopJob = viewModelScope.launch {
            var requestBackoffMs = 3_000L

            while (isActive) {
                refreshNetworkTelemetry()
                _uiState.update {
                    it.copy(
                        isRequestingCode = true,
                        isOfflineBackoff = false,
                        statusMessage = "Conectando con CMS para obtener código...",
                    )
                }

                val session = try {
                    pairingRepository.requestPairing()
                } catch (t: Throwable) {
                    logger.w(TAG, "PAIRING_REQ_FAIL", "Pairing request error: ${t.message}", t)
                    val reason = t.message?.takeIf { it.startsWith("HTTP ") }
                    _uiState.update {
                        it.copy(
                            isRequestingCode = false,
                            isOfflineBackoff = true,
                            statusMessage = if (reason != null) {
                                "Error del servidor CMS ($reason en ${_uiState.value.cmsBaseUrl}). Reintentando en ${requestBackoffMs / 1000}s..."
                            } else {
                                "Sin conexión al CMS (${_uiState.value.cmsBaseUrl}). Reintentando en ${requestBackoffMs / 1000}s..."
                            },
                        )
                    }
                    delay(requestBackoffMs)
                    requestBackoffMs = min(requestBackoffMs * 2L, 30_000L)
                    continue
                }

                requestBackoffMs = 3_000L
                val formatted = formatOtp(session.pairingCode)
                val qrPayload = buildQrPayload(session.pairingCode)
                val qrBitmap = qrCodeGenerator.generateQrBitmap(qrPayload, 420)
                val expiresEpochMs = runCatching { Instant.parse(session.expiresAtIso).toEpochMilli() }
                    .getOrElse { System.currentTimeMillis() + AppConfig.PAIRING_CODE_TTL_FALLBACK_SECONDS * 1000L }

                _uiState.update {
                    it.copy(
                        rawCode = session.pairingCode,
                        pairingCodeFormatted = formatted,
                        qrBitmap = qrBitmap,
                        isRequestingCode = false,
                        isOfflineBackoff = false,
                        statusMessage = "Ingresa este código en el CMS Backoffice para vincular la pantalla",
                    )
                }

                startCountdown(expiresEpochMs)

                val pollResult = pollUntilClaimedOrExpired(
                    code = session.pairingCode,
                    pollIntervalSec = session.pollIntervalSeconds,
                    expiresEpochMs = expiresEpochMs,
                )

                if (pollResult is PairingPollResult.Paired) {
                    countdownJob?.cancel()
                    handlePairedSuccess(pollResult)
                    return@launch
                }
                // If ExpiredOrInvalid -> loop immediately requests a fresh 6-digit OTP
            }
        }
    }

    private suspend fun pollUntilClaimedOrExpired(
        code: String,
        pollIntervalSec: Int,
        expiresEpochMs: Long,
    ): PairingPollResult {
        var pollDelayMs = pollIntervalSec * 1000L
        while (viewModelScope.coroutineContext.isActive) {
            refreshNetworkTelemetry()
            if (System.currentTimeMillis() >= expiresEpochMs) {
                return PairingPollResult.ExpiredOrInvalid("Código expirado")
            }

            try {
                when (val result = pairingRepository.pollPairing(code)) {
                    is PairingPollResult.Pending -> {
                        pollDelayMs = pollIntervalSec * 1000L
                        _uiState.update {
                            it.copy(
                                isOfflineBackoff = false,
                                statusMessage = "Esperando vinculación en CMS Backoffice...",
                            )
                        }
                    }
                    is PairingPollResult.Paired -> return result
                    is PairingPollResult.ExpiredOrInvalid -> return result
                }
            } catch (t: Throwable) {
                logger.w(TAG, "PAIR_POLL_FAIL", "Poll failed: ${t.message}", t)
                pollDelayMs = min(pollDelayMs * 2L, 30_000L)
                _uiState.update {
                    it.copy(
                        isOfflineBackoff = true,
                        statusMessage = "Red interrumpida. Reintentando automáticamente...",
                    )
                }
            }

            delay(pollDelayMs)
        }
        return PairingPollResult.ExpiredOrInvalid("Cancelled")
    }

    private suspend fun handlePairedSuccess(result: PairingPollResult.Paired) {
        _uiState.update {
            it.copy(
                isInitialSyncing = true,
                initialSyncProgress = 5,
                statusMessage = "Pantalla vinculada: ${result.session.deviceName}. Descargando pauta inicial...",
            )
        }

        // Initial manifest download before revealing playback loop
        deviceConfigRepository.saveSession(result.session)
        syncPlaylistUseCase(
            deviceId = result.session.deviceId,
            currentlyPlayingSha256 = null,
            forceRefresh = true,
            onDownloadProgressPercent = { pct ->
                _uiState.update { it.copy(initialSyncProgress = pct.coerceIn(5, 100)) }
            },
        )
        _uiState.update { it.copy(initialSyncProgress = 100) }
    }

    private fun startCountdown(expiresEpochMs: Long) {
        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            while (isActive) {
                val remSec = ((expiresEpochMs - System.currentTimeMillis()) / 1000L)
                    .toInt()
                    .coerceAtLeast(0)
                _uiState.update { it.copy(remainingSeconds = remSec) }
                if (remSec <= 0) break
                delay(1_000L)
            }
        }
    }

    private fun refreshNetworkTelemetry() {
        val net = networkMonitor.currentSnapshot()
        _uiState.update {
            it.copy(
                networkType = net.networkType,
                ipAddress = net.ipAddress ?: "Sin red",
            )
        }
    }

    private fun formatOtp(code: String): String {
        val clean = code.trim()
        return if (clean.length == 6) {
            "${clean.substring(0, 3)} · ${clean.substring(3, 6)}"
        } else {
            clean
        }
    }

    private fun buildQrPayload(code: String): String {
        val cms = _uiState.value.cmsBaseUrl.trimEnd('/')
        return "$cms/monitoring?pairCode=$code&hw=${_uiState.value.hardwareIdShort}"
    }

    private companion object {
        const val TAG = "PairingVM"
    }
}

