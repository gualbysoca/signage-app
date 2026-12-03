package com.signage.player.worker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WorkScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val workManager: WorkManager by lazy { WorkManager.getInstance(context) }

    fun schedulePeriodicSync() {
        val networkConstraint = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val mediaSyncRequest = PeriodicWorkRequestBuilder<MediaSyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(networkConstraint)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()

        val popSyncRequest = PeriodicWorkRequestBuilder<ProofOfPlaySyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(networkConstraint)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()

        workManager.enqueueUniquePeriodicWork(
            MEDIA_PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            mediaSyncRequest,
        )
        workManager.enqueueUniquePeriodicWork(
            POP_PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            popSyncRequest,
        )
    }

    fun triggerImmediatePlaylistSync(force: Boolean) {
        val request = OneTimeWorkRequestBuilder<MediaSyncWorker>()
            .setInputData(workDataOf(MediaSyncWorker.KEY_FORCE_REFRESH to force))
            .build()
        workManager.enqueueUniqueWork(
            MEDIA_IMMEDIATE_WORK,
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    private companion object {
        const val MEDIA_PERIODIC_WORK = "signage_periodic_media_sync"
        const val POP_PERIODIC_WORK = "signage_periodic_pop_sync"
        const val MEDIA_IMMEDIATE_WORK = "signage_immediate_media_sync"
    }
}

