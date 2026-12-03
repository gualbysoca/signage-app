package com.signage.player.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.signage.player.domain.repository.DeviceConfigRepository
import com.signage.player.domain.usecase.SyncPlaylistResult
import com.signage.player.domain.usecase.SyncPlaylistTransactionalUseCase
import com.signage.player.presentation.player.PlaybackRuntimeBridge
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class MediaSyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val deviceConfigRepository: DeviceConfigRepository,
    private val syncPlaylistUseCase: SyncPlaylistTransactionalUseCase,
    private val runtimeBridge: PlaybackRuntimeBridge,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val session = deviceConfigRepository.getSession() ?: return Result.success()
        val force = inputData.getBoolean(KEY_FORCE_REFRESH, false)

        runtimeBridge.updateDownloadProgress(0, isDownloading = true)
        val result = syncPlaylistUseCase(
            deviceId = session.deviceId,
            currentlyPlayingSha256 = runtimeBridge.telemetryState.value.currentlyPlayingSha256,
            forceRefresh = force,
            onDownloadProgressPercent = { pct ->
                runtimeBridge.updateDownloadProgress(pct, isDownloading = pct < 100)
            },
        )
        runtimeBridge.updateDownloadProgress(100, isDownloading = false)

        return when (result) {
            is SyncPlaylistResult.Activated,
            is SyncPlaylistResult.UpToDate -> Result.success()
            is SyncPlaylistResult.Failed -> Result.retry()
        }
    }

    companion object {
        const val KEY_FORCE_REFRESH = "force_refresh"
    }
}

