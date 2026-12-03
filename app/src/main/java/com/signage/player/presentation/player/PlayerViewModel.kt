package com.signage.player.presentation.player

import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.signage.player.core.config.AppConfig
import com.signage.player.core.config.AppLogger
import com.signage.player.core.config.TrustedClock
import com.signage.player.core.wrappers.ImageLoaderWrapper
import com.signage.player.core.wrappers.MediaPlaybackWrapper
import com.signage.player.core.wrappers.NetworkMonitorWrapper
import com.signage.player.core.wrappers.PlaybackWrapperEvent
import com.signage.player.domain.model.DeviceRuntimeConfig
import com.signage.player.domain.model.DeviceSession
import com.signage.player.domain.model.MediaAssetType
import com.signage.player.domain.model.OperatingMode
import com.signage.player.domain.model.PlayerOperationalStatus
import com.signage.player.domain.model.PlaylistManifest
import com.signage.player.domain.model.ProofOfPlayEvent
import com.signage.player.domain.model.ScheduledMediaItem
import com.signage.player.domain.model.ScreenOrientation
import com.signage.player.domain.model.TickerConfig
import com.signage.player.domain.model.TransitionEffect
import com.signage.player.domain.repository.DeviceConfigRepository
import com.signage.player.domain.repository.MediaCacheRepository
import com.signage.player.domain.repository.PlaylistRepository
import com.signage.player.domain.usecase.EvaluateOperatingHoursUseCase
import com.signage.player.domain.usecase.RecordProofOfPlayUseCase
import com.signage.player.domain.usecase.ResolveActiveScheduleUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.time.format.DateTimeFormatter
import java.util.UUID
import javax.inject.Inject

enum class ActiveStageLayer {
    STANDBY,
    VIDEO,
    IMAGE,
    WEB_URL,
}

data class IdentifyCardInfo(
    val deviceName: String,
    val storeName: String,
    val ipAddress: String,
    val orientationDegrees: Int,
    val playlistVersion: Int,
    val appVersion: String,
)

data class PlayerUiState(
    val isSleeping: Boolean = false,
    val orientation: ScreenOrientation = ScreenOrientation.DEG_0,
    val activeLayer: ActiveStageLayer = ActiveStageLayer.STANDBY,
    val showImageLayerOnTop: Boolean = false,
    val imageBufferA: ImageBitmap? = null,
    val imageBufferB: ImageBitmap? = null,
    val useBufferA: Boolean = true,
    val activeTransition: TransitionEffect = TransitionEffect.CUT,
    val activeWebUrl: String? = null,
    val tickerConfig: TickerConfig = TickerConfig(),
    val clockLabel: String = "",
    val identifyInfo: IdentifyCardInfo? = null,
    val standbyDeviceName: String = "",
    val standbyStoreName: String = "",
)

@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val playlistRepository: PlaylistRepository,
    private val mediaCacheRepository: MediaCacheRepository,
    private val deviceConfigRepository: DeviceConfigRepository,
    private val resolveActiveSchedule: ResolveActiveScheduleUseCase,
    private val evaluateOperatingHours: EvaluateOperatingHoursUseCase,
    private val recordProofOfPlay: RecordProofOfPlayUseCase,
    val mediaPlayback: MediaPlaybackWrapper,
    private val imageLoader: ImageLoaderWrapper,
    private val networkMonitor: NetworkMonitorWrapper,
    private val trustedClock: TrustedClock,
    private val runtimeBridge: PlaybackRuntimeBridge,
    private val logger: AppLogger,
) : ViewModel() {

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private var currentManifest: PlaylistManifest? = null
    private var currentConfig: DeviceRuntimeConfig = DeviceRuntimeConfig()
    private var currentSession: DeviceSession? = null
    private var readyHashes: Set<String> = emptySet()
    private var quarantinedHashes: Set<String> = emptySet()

    private var activeScheduleId: String? = null
    private var activePlaylistId: String? = null
    private var activeScheduleName: String? = null
    private var activePlayableItems: List<ScheduledMediaItem> = emptyList()
    private var currentIndex: Int = -1
    private var currentItem: ScheduledMediaItem? = null
    private var currentItemStartedIso: String? = null
    private var currentItemStartedElapsedMs: Long = 0L

    private var preloadedNextItemKey: String? = null
    private var preloadedNextBitmap: ImageBitmap? = null

    private var schedulerLoopJob: Job? = null
    private var itemTimerJob: Job? = null
    private var firstFrameTimeoutJob: Job? = null
    private var identifyHideJob: Job? = null
    private var awaitingFirstVideoFrame: Boolean = false

    init {
        observeInputs()
        observeExoPlayerEvents()
        observeIdentifyOverlay()
        startClockAndOperatingHoursLoop()
    }

    private fun observeInputs() {
        viewModelScope.launch {
            combine(
                deviceConfigRepository.observeSession(),
                deviceConfigRepository.observeConfig(),
                playlistRepository.observeActiveManifest(),
                mediaCacheRepository.observeReadyAssets(),
            ) { session, config, manifest, readyAssets ->
                Quad(session, config, manifest, readyAssets.mapTo(mutableSetOf()) { it.sha256 })
            }.collect { (session, config, manifest, readySet) ->
                val previousConfig = currentConfig
                currentSession = session
                currentConfig = config
                currentManifest = manifest
                readyHashes = readySet
                quarantinedHashes = deviceConfigRepository.getQuarantinedHashes()

                mediaPlayback.setVolumePercent(config.volume)
                _uiState.update {
                    it.copy(
                        orientation = config.orientation,
                        tickerConfig = manifest?.tickerConfig ?: TickerConfig(),
                        standbyDeviceName = session?.deviceName ?: "",
                        standbyStoreName = session?.storeName ?: "",
                    )
                }

                val scheduleChanged = manifest?.effectivePlaylistVersion != previousManifestVersion ||
                    config.timezone != previousConfig.timezone ||
                    currentItem == null
                previousManifestVersion = manifest?.effectivePlaylistVersion ?: -1

                evaluateAndEnsurePlayback(forceReevaluate = scheduleChanged)
            }
        }
    }

    private var previousManifestVersion: Int = -1

    private fun observeExoPlayerEvents() {
        viewModelScope.launch {
            mediaPlayback.events.collect { event ->
                when (event) {
                    is PlaybackWrapperEvent.FirstFrameRendered -> {
                        if (awaitingFirstVideoFrame) {
                            awaitingFirstVideoFrame = false
                            firstFrameTimeoutJob?.cancel()
                            // Zero-Flash Gate: only now hide the overlapping image layer
                            _uiState.update {
                                it.copy(
                                    activeLayer = ActiveStageLayer.VIDEO,
                                    showImageLayerOnTop = false,
                                )
                            }
                        }
                    }
                    is PlaybackWrapperEvent.VideoEnded -> {
                        if (!_uiState.value.isSleeping && currentItem?.assetType == MediaAssetType.VIDEO) {
                            completeCurrentItemAndAdvance(completed = true)
                        }
                    }
                    is PlaybackWrapperEvent.PlaybackError -> {
                        logger.e(TAG, event.code, "Playback error on item ${currentItem?.fileName}: ${event.message}")
                        if (!_uiState.value.isSleeping) {
                            completeCurrentItemAndAdvance(completed = false)
                        }
                    }
                }
            }
        }
    }

    private fun observeIdentifyOverlay() {
        viewModelScope.launch {
            runtimeBridge.identifyOverlayRequests.collect {
                val net = networkMonitor.currentSnapshot()
                val session = currentSession
                val info = IdentifyCardInfo(
                    deviceName = session?.deviceName ?: "Sin Vincular",
                    storeName = session?.storeName ?: "---",
                    ipAddress = net.ipAddress ?: "Sin IP",
                    orientationDegrees = currentConfig.orientation.degrees,
                    playlistVersion = currentManifest?.effectivePlaylistVersion ?: 0,
                    appVersion = AppConfig.appVersion,
                )
                _uiState.update { it.copy(identifyInfo = info) }
                identifyHideJob?.cancel()
                identifyHideJob = viewModelScope.launch {
                    delay(AppConfig.IDENTIFY_OVERLAY_DURATION_MS)
                    _uiState.update { it.copy(identifyInfo = null) }
                }
            }
        }
    }

    private fun startClockAndOperatingHoursLoop() {
        schedulerLoopJob?.cancel()
        schedulerLoopJob = viewModelScope.launch {
            val timeFormatter = DateTimeFormatter.ofPattern("HH:mm")
            while (isActive) {
                val zoned = trustedClock.nowZoned(currentConfig.timezone)
                _uiState.update { it.copy(clockLabel = zoned.format(timeFormatter)) }
                evaluateAndEnsurePlayback(forceReevaluate = false)
                delay(5_000L)
            }
        }
    }

    private suspend fun evaluateAndEnsurePlayback(forceReevaluate: Boolean) {
        val mode = evaluateOperatingHours(currentConfig)
        if (mode == OperatingMode.SLEEPING) {
            enterSleepingMode()
            return
        }

        if (_uiState.value.isSleeping) {
            _uiState.update { it.copy(isSleeping = false) }
        }

        val resolved = resolveActiveSchedule(
            manifest = currentManifest,
            timezoneId = currentConfig.timezone,
            readyHashes = readyHashes,
            quarantinedHashes = quarantinedHashes,
        )

        if (resolved == null) {
            enterStandbyMode()
            return
        }

        val scheduleSwitched = resolved.schedule.scheduleId != activeScheduleId ||
            resolved.playableItems.map { it.itemId } != activePlayableItems.map { it.itemId }

        activeScheduleId = resolved.schedule.scheduleId
        activePlaylistId = resolved.schedule.playlistId
        activeScheduleName = resolved.schedule.playlistName
        activePlayableItems = resolved.playableItems

        if (currentItem == null || forceReevaluate || scheduleSwitched) {
            if (scheduleSwitched) {
                currentIndex = 0
                startItemAtIndex(0)
            } else if (currentItem == null) {
                currentIndex = 0
                startItemAtIndex(0)
            }
        }
    }

    private fun enterSleepingMode() {
        if (!_uiState.value.isSleeping) {
            itemTimerJob?.cancel()
            firstFrameTimeoutJob?.cancel()
            awaitingFirstVideoFrame = false
            mediaPlayback.stopAndReleaseDecoders()
            currentItem = null
            _uiState.update {
                it.copy(
                    isSleeping = true,
                    activeLayer = ActiveStageLayer.STANDBY,
                    showImageLayerOnTop = false,
                    activeWebUrl = null,
                )
            }
            runtimeBridge.updatePlaybackTelemetry(
                status = PlayerOperationalStatus.SLEEPING,
                playlistVersion = currentManifest?.effectivePlaylistVersion ?: 0,
                assetId = null,
                sha256 = null,
                scheduleName = null,
            )
        }
    }

    private fun enterStandbyMode() {
        itemTimerJob?.cancel()
        firstFrameTimeoutJob?.cancel()
        awaitingFirstVideoFrame = false
        mediaPlayback.stopAndReleaseDecoders()
        currentItem = null
        activeScheduleId = null
        activePlayableItems = emptyList()

        _uiState.update {
            it.copy(
                isSleeping = false,
                activeLayer = ActiveStageLayer.STANDBY,
                showImageLayerOnTop = false,
                activeWebUrl = null,
            )
        }
        runtimeBridge.updatePlaybackTelemetry(
            status = PlayerOperationalStatus.IDLE,
            playlistVersion = currentManifest?.effectivePlaylistVersion ?: 0,
            assetId = null,
            sha256 = null,
            scheduleName = null,
        )
    }

    private suspend fun startItemAtIndex(index: Int) {
        if (activePlayableItems.isEmpty()) {
            enterStandbyMode()
            return
        }
        val safeIdx = index.mod(activePlayableItems.size)
        currentIndex = safeIdx
        val item = activePlayableItems[safeIdx]
        val previousItem = currentItem
        currentItem = item
        currentItemStartedIso = trustedClock.nowIsoUtc()
        currentItemStartedElapsedMs = System.currentTimeMillis()

        deviceConfigRepository.setLastPlayingAssetHash(item.sha256.takeIf { it.isNotBlank() })
        runtimeBridge.updatePlaybackTelemetry(
            status = PlayerOperationalStatus.PLAYING,
            playlistVersion = currentManifest?.effectivePlaylistVersion ?: 0,
            assetId = item.assetId,
            sha256 = item.sha256.takeIf { it.isNotBlank() },
            scheduleName = activeScheduleName,
        )

        when (item.assetType) {
            MediaAssetType.VIDEO -> startVideoItem(item, previousItem)
            MediaAssetType.IMAGE -> startImageItem(item, previousItem)
            MediaAssetType.WEB_URL -> startWebItem(item)
        }

        schedulePreloadNext(safeIdx)
    }

    private suspend fun startVideoItem(item: ScheduledMediaItem, previousItem: ScheduledMediaItem?) {
        val cached = mediaCacheRepository.getReadyAssetByHash(item.sha256)
        val file = cached?.let { File(it.localPath) }
        if (file == null || !file.exists()) {
            logger.w(TAG, "MISSING_VIDEO_CACHE", "Video file missing locally for ${item.sha256}")
            completeCurrentItemAndAdvance(completed = false)
            return
        }

        val hadImageOnTop = previousItem?.assetType == MediaAssetType.IMAGE
        awaitingFirstVideoFrame = true
        _uiState.update {
            it.copy(
                activeTransition = item.transition,
                showImageLayerOnTop = hadImageOnTop,
                activeWebUrl = null,
            )
        }

        // Loop single video natively inside ExoPlayer if it's the only item in the active schedule
        val singleItemLoop = activePlayableItems.size == 1
        mediaPlayback.prepareAndPlayLocalVideo(file, currentConfig.volume, loopSingle = singleItemLoop)

        // Fallback safety in case decoder already had frame or callback takes >1.5s
        firstFrameTimeoutJob?.cancel()
        firstFrameTimeoutJob = viewModelScope.launch {
            delay(AppConfig.FIRST_FRAME_TIMEOUT_MS)
            if (awaitingFirstVideoFrame) {
                awaitingFirstVideoFrame = false
                _uiState.update {
                    it.copy(
                        activeLayer = ActiveStageLayer.VIDEO,
                        showImageLayerOnTop = false,
                    )
                }
            }
        }

        // For single-item looping video, emit periodic Proof-of-Play on nominal duration
        if (singleItemLoop) {
            scheduleSingleLoopVideoPoP(item)
        }
    }

    private suspend fun startImageItem(item: ScheduledMediaItem, previousItem: ScheduledMediaItem?) {
        val itemKey = "${item.itemId}:${item.sha256}"
        val decodedBitmap = if (preloadedNextItemKey == itemKey && preloadedNextBitmap != null) {
            preloadedNextBitmap.also {
                preloadedNextItemKey = null
                preloadedNextBitmap = null
            }
        } else {
            val cached = mediaCacheRepository.getReadyAssetByHash(item.sha256)
            val file = cached?.let { File(it.localPath) }
            if (file != null && file.exists()) {
                imageLoader.preloadImageBitmap(file)
            } else {
                null
            }
        }

        if (decodedBitmap == null) {
            logger.w(TAG, "IMAGE_DECODE_FAIL", "Cannot decode local image ${item.fileName}")
            completeCurrentItemAndAdvance(completed = false)
            return
        }

        val currentState = _uiState.value
        val nextUseA = !currentState.useBufferA
        awaitingFirstVideoFrame = false
        firstFrameTimeoutJob?.cancel()

        // Draw new image into standby slot on top BEFORE stopping previous ExoPlayer video
        _uiState.update { state ->
            state.copy(
                activeLayer = ActiveStageLayer.IMAGE,
                showImageLayerOnTop = true,
                activeTransition = item.transition,
                useBufferA = nextUseA,
                imageBufferA = if (nextUseA) decodedBitmap else state.imageBufferA,
                imageBufferB = if (!nextUseA) decodedBitmap else state.imageBufferB,
                activeWebUrl = null,
            )
        }

        if (previousItem?.assetType == MediaAssetType.VIDEO) {
            // Brief settle delay guarantees Compose renders the image layer over SurfaceView before decoder release
            delay(60L)
            mediaPlayback.stopAndReleaseDecoders()
        }

        val durationMs = item.durationMs.coerceAtLeast(1_000L)
        itemTimerJob?.cancel()
        itemTimerJob = viewModelScope.launch {
            delay(durationMs)
            completeCurrentItemAndAdvance(completed = true)
        }
    }

    private fun startWebItem(item: ScheduledMediaItem) {
        awaitingFirstVideoFrame = false
        firstFrameTimeoutJob?.cancel()
        mediaPlayback.stopAndReleaseDecoders()
        _uiState.update {
            it.copy(
                activeLayer = ActiveStageLayer.WEB_URL,
                showImageLayerOnTop = false,
                activeWebUrl = item.downloadUrl,
                activeTransition = item.transition,
            )
        }
        val durationMs = item.durationMs.coerceAtLeast(3_000L)
        itemTimerJob?.cancel()
        itemTimerJob = viewModelScope.launch {
            delay(durationMs)
            completeCurrentItemAndAdvance(completed = true)
        }
    }

    private fun schedulePreloadNext(currentIdx: Int) {
        if (activePlayableItems.size <= 1) return
        val nextIdx = (currentIdx + 1).mod(activePlayableItems.size)
        val nextItem = activePlayableItems[nextIdx]
        if (nextItem.assetType != MediaAssetType.IMAGE) return

        val itemDuration = activePlayableItems[currentIdx].durationMs.coerceAtLeast(3_500L)
        val leadDelay = (itemDuration - AppConfig.PRELOAD_LEAD_TIME_MS).coerceAtLeast(250L)

        viewModelScope.launch {
            delay(leadDelay)
            val cached = mediaCacheRepository.getReadyAssetByHash(nextItem.sha256) ?: return@launch
            val bmp = imageLoader.preloadImageBitmap(File(cached.localPath)) ?: return@launch
            preloadedNextItemKey = "${nextItem.itemId}:${nextItem.sha256}"
            preloadedNextBitmap = bmp
        }
    }

    private fun scheduleSingleLoopVideoPoP(item: ScheduledMediaItem) {
        itemTimerJob?.cancel()
        val durationMs = item.durationMs.coerceAtLeast(5_000L)
        itemTimerJob = viewModelScope.launch {
            while (isActive && currentItem?.itemId == item.itemId) {
                delay(durationMs)
                if (currentItem?.itemId != item.itemId) break
                val nowIso = trustedClock.nowIsoUtc()
                recordProofOfPlay(
                    ProofOfPlayEvent(
                        eventId = UUID.randomUUID().toString(),
                        assetId = item.assetId,
                        playlistId = activePlaylistId ?: "",
                        scheduleId = activeScheduleId,
                        startedAtIso = currentItemStartedIso ?: nowIso,
                        endedAtIso = nowIso,
                        durationPlayedMs = durationMs,
                        completed = true,
                    )
                )
                currentItemStartedIso = nowIso
            }
        }
    }

    private suspend fun completeCurrentItemAndAdvance(completed: Boolean) {
        val callerJob = currentCoroutineContext()[Job]
        val activeTimer = itemTimerJob
        if (activeTimer != null && activeTimer !== callerJob) {
            activeTimer.cancel()
        }
        itemTimerJob = null
        val item = currentItem
        val playlistId = activePlaylistId
        if (item != null && !playlistId.isNullOrBlank()) {
            val nowIso = trustedClock.nowIsoUtc()
            val playedMs = (System.currentTimeMillis() - currentItemStartedElapsedMs)
                .coerceAtLeast(0L)
                .let { if (completed && item.durationMs > 0L && it == 0L) item.durationMs else it }

            recordProofOfPlay(
                ProofOfPlayEvent(
                    eventId = UUID.randomUUID().toString(),
                    assetId = item.assetId,
                    playlistId = playlistId,
                    scheduleId = activeScheduleId,
                    startedAtIso = currentItemStartedIso ?: nowIso,
                    endedAtIso = nowIso,
                    durationPlayedMs = playedMs,
                    completed = completed,
                )
            )
        }

        // Re-evaluate Dayparting/Vigency every item transition!
        val resolved = resolveActiveSchedule(
            manifest = currentManifest,
            timezoneId = currentConfig.timezone,
            readyHashes = readyHashes,
            quarantinedHashes = quarantinedHashes,
        )
        if (resolved == null) {
            enterStandbyMode()
            return
        }

        val scheduleChanged = resolved.schedule.scheduleId != activeScheduleId
        activeScheduleId = resolved.schedule.scheduleId
        activePlaylistId = resolved.schedule.playlistId
        activeScheduleName = resolved.schedule.playlistName
        activePlayableItems = resolved.playableItems

        val nextIdx = if (scheduleChanged) 0 else (currentIndex + 1).mod(activePlayableItems.size)
        startItemAtIndex(nextIdx)
    }

    override fun onCleared() {
        super.onCleared()
        mediaPlayback.releaseCompletely()
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    private companion object {
        const val TAG = "PlayerVM"
    }
}

