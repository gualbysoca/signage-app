package com.signage.player.core.wrappers

import android.net.Uri
import android.view.SurfaceView
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

sealed interface PlaybackWrapperEvent {
    data object FirstFrameRendered : PlaybackWrapperEvent
    data object VideoEnded : PlaybackWrapperEvent
    data class PlaybackError(val code: String, val message: String) : PlaybackWrapperEvent
}

/**
 * Agnostic single-decoder media playback wrapper (Media3 ExoPlayer underneath).
 * Strictly enforces local `file://` URIs to prevent live remote streaming.
 */
interface MediaPlaybackWrapper {
    val events: SharedFlow<PlaybackWrapperEvent>
    val isPlaying: StateFlow<Boolean>
    val firstFrameCounter: StateFlow<Long>

    fun attachPlayerView(playerView: PlayerView)
    fun detachPlayerView(playerView: PlayerView)
    fun currentSurfaceView(): SurfaceView?

    fun prepareAndPlayLocalVideo(file: File, volumePercent: Int, loopSingle: Boolean = false)
    fun prepareLocalVideoQueue(files: List<File>, startIndex: Int, volumePercent: Int)
    fun setVolumePercent(volumePercent: Int)
    fun stopAndReleaseDecoders()
    fun releaseCompletely()
}

