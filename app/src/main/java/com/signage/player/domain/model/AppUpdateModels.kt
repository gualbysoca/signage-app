package com.signage.player.domain.model

data class AppRelease(
    val versionCode: Int,
    val versionName: String,
    val apkFileName: String,
    val apkUrl: String,
    val sha256: String,
    val notes: String?,
)

sealed interface AppUpdateStatus {
    data object UpToDate : AppUpdateStatus
    data object Checking : AppUpdateStatus
    data class Available(val release: AppRelease) : AppUpdateStatus
    data class Downloading(val release: AppRelease, val progressPercent: Int) : AppUpdateStatus
    data class Installing(val release: AppRelease) : AppUpdateStatus
    data class PermissionRequired(val release: AppRelease, val message: String) : AppUpdateStatus
    data class Failed(val release: AppRelease?, val message: String) : AppUpdateStatus
}

sealed interface ApkInstallOutcome {
    data object SilentInstallCommitted : ApkInstallOutcome
    data object SystemInstallerLaunched : ApkInstallOutcome
    data class PermissionNeeded(val message: String) : ApkInstallOutcome
    data class Error(val message: String) : ApkInstallOutcome
}

