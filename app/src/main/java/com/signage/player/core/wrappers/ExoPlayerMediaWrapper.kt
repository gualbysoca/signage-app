package com.signage.player.core.wrappers

import android.content.Context
import android.media.AudioManager
import android.net.Uri
import android.view.SurfaceView
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.signage.player.core.config.AppLogger
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
@OptIn(UnstableApi::class)
class ExoPlayerMediaWrapper @Inject constructor(
    @ApplicationContext private val context: Context,
    private val logger: AppLogger,
) : MediaPlaybackWrapper {

    private val _events = MutableSharedFlow<PlaybackWrapperEvent>(extraBufferCapacity = 32)
    override val events: SharedFlow<PlaybackWrapperEvent> = _events.asSharedFlow()

    private val _isPlaying = MutableStateFlow(false)
    override val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _firstFrameCounter = MutableStateFlow(0L)
    override val firstFrameCounter: StateFlow<Long> = _firstFrameCounter.asStateFlow()

    private var playerRef: ExoPlayer? = null
    private var attachedViewRef: WeakReference<PlayerView>? = null
    private val hasActiveVideo = AtomicBoolean(false)

    private val playerListener = object : Player.Listener {
        override fun onRenderedFirstFrame() {
            _firstFrameCounter.value = _firstFrameCounter.value + 1L
            _events.tryEmit(PlaybackWrapperEvent.FirstFrameRendered)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _isPlaying.value = isPlaying
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                _events.tryEmit(PlaybackWrapperEvent.VideoEnded)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val code = "EXO_${error.errorCodeName}"
            logger.e(TAG, code, "ExoPlayer playback error: ${error.message}", error)
            _events.tryEmit(PlaybackWrapperEvent.PlaybackError(code, error.message ?: "Playback error"))
        }
    }

    private fun getOrCreatePlayer(): ExoPlayer {
        playerRef?.let { return it }

        // Tuned for local disk playback on Xiaomi TV Box S (2GB RAM, Amlogic 4K hardware codecs)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                2_000, // minBufferMs
                8_000, // maxBufferMs
                500,   // bufferForPlaybackMs
                1_000, // bufferForPlaybackAfterRebufferMs
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val renderersFactory = DefaultRenderersFactory(context)
            .setEnableDecoderFallback(true)

        return ExoPlayer.Builder(context, renderersFactory)
            .setLoadControl(loadControl)
            .build()
            .apply {
                addListener(playerListener)
                playWhenReady = true
                playerRef = this
            }
    }

    override fun attachPlayerView(playerView: PlayerView) {
        attachedViewRef = WeakReference(playerView)
        playerView.player = getOrCreatePlayer()
    }

    override fun detachPlayerView(playerView: PlayerView) {
        if (playerView.player === playerRef) {
            playerView.player = null
        }
        if (attachedViewRef?.get() === playerView) {
            attachedViewRef = null
        }
    }

    override fun currentSurfaceView(): SurfaceView? {
        if (!hasActiveVideo.get()) return null
        return attachedViewRef?.get()?.videoSurfaceView as? SurfaceView
    }

    override fun prepareAndPlayLocalVideo(file: File, volumePercent: Int, loopSingle: Boolean) {
        require(file.exists() && file.isFile) {
            "Offline-First invariant violation: local video missing at ${file.absolutePath}"
        }
        val uri = Uri.fromFile(file)
        require(uri.scheme == "file") {
            "Streaming prohibited: URI must use file:// scheme"
        }

        val player = getOrCreatePlayer()
        attachedViewRef?.get()?.let { view ->
            if (view.player !== player) view.player = player
        }
        applyVolumeInternal(player, volumePercent)
        player.repeatMode = if (loopSingle) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
        player.setMediaItem(MediaItem.fromUri(uri))
        player.prepare()
        player.playWhenReady = true
        hasActiveVideo.set(true)
    }

    override fun prepareLocalVideoQueue(files: List<File>, startIndex: Int, volumePercent: Int) {
        if (files.isEmpty()) return
        val items = files.map { file ->
            require(file.exists() && file.isFile) { "Missing local media file: ${file.absolutePath}" }
            MediaItem.fromUri(Uri.fromFile(file))
        }
        val player = getOrCreatePlayer()
        applyVolumeInternal(player, volumePercent)
        player.repeatMode = Player.REPEAT_MODE_OFF
        player.setMediaItems(items, startIndex.coerceIn(0, items.lastIndex), 0L)
        player.prepare()
        player.playWhenReady = true
        hasActiveVideo.set(true)
    }

    override fun setVolumePercent(volumePercent: Int) {
        playerRef?.let { applyVolumeInternal(it, volumePercent) }
    }

    override fun stopAndReleaseDecoders() {
        hasActiveVideo.set(false)
        playerRef?.let { player ->
            player.playWhenReady = false
            player.stop()
            player.clearMediaItems()
        }
        _isPlaying.value = false
    }

    override fun releaseCompletely() {
        hasActiveVideo.set(false)
        attachedViewRef?.get()?.player = null
        playerRef?.removeListener(playerListener)
        playerRef?.release()
        playerRef = null
        _isPlaying.value = false
    }

    private fun applyVolumeInternal(player: ExoPlayer, volumePercent: Int) {
        val clamped = volumePercent.coerceIn(0, 100)
        player.volume = clamped / 100f
        runCatching {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (audioManager != null) {
                val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                val targetVol = ((clamped / 100f) * maxVol).toInt().coerceIn(0, maxVol)
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
            }
        }
    }

    private companion object {
        const val TAG = "ExoPlayerWrapper"
    }
}

