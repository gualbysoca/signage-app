package com.signage.player.domain.repository

import com.signage.player.domain.model.AppRelease
import com.signage.player.domain.model.AppUpdateStatus
import kotlinx.coroutines.flow.StateFlow

interface AppUpdateRepository {
    val updateStatus: StateFlow<AppUpdateStatus>
    suspend fun checkForUpdate(silentOnNetworkError: Boolean = true): AppRelease?
    suspend fun downloadAndInstall(release: AppRelease)
}

