package com.signage.player.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.signage.player.core.config.AppLogger
import com.signage.player.domain.usecase.FlushProofOfPlayUseCase
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class ProofOfPlaySyncWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val flushProofOfPlayUseCase: FlushProofOfPlayUseCase,
    private val logger: AppLogger,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = try {
        flushProofOfPlayUseCase()
        Result.success()
    } catch (t: Throwable) {
        logger.w("PopSyncWorker", "POP_WORKER_RETRY", "Deferred PoP batch: ${t.message}", t)
        Result.retry()
    }
}

