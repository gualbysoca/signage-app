package com.signage.player.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.Process
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.signage.player.R
import com.signage.player.core.config.AppConfig
import com.signage.player.core.config.AppLogger
import com.signage.player.core.wrappers.ApkInstallerWrapper
import com.signage.player.core.wrappers.MediaPlaybackWrapper
import com.signage.player.core.wrappers.SnapshotCaptureWrapper
import com.signage.player.domain.model.HeartbeatInput
import com.signage.player.domain.model.PlayerOperationalStatus
import com.signage.player.domain.model.RemoteCommand
import com.signage.player.domain.model.RemoteCommandType
import com.signage.player.domain.repository.AppUpdateRepository
import com.signage.player.domain.repository.DeviceConfigRepository
import com.signage.player.domain.repository.TelemetryRepository
import com.signage.player.domain.usecase.FlushProofOfPlayUseCase
import com.signage.player.domain.usecase.GarbageCollectAndVerifyCacheUseCase
import com.signage.player.domain.usecase.SendHeartbeatUseCase
import com.signage.player.domain.usecase.SyncPlaylistTransactionalUseCase
import com.signage.player.presentation.MainActivity
import com.signage.player.presentation.player.PlaybackRuntimeBridge
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * 24/7 Foreground Heartbeat, Remote Command Executor, Proof-of-Play Flusher & Activity Watchdog.
 * Configured for Android 14 (targetSdk 34) with `mediaPlayback | specialUse` foreground service types.
 */
@AndroidEntryPoint
class WatchdogForegroundService : Service() {

    @Inject lateinit var deviceConfigRepository: DeviceConfigRepository
    @Inject lateinit var telemetryRepository: TelemetryRepository
    @Inject lateinit var sendHeartbeatUseCase: SendHeartbeatUseCase
    @Inject lateinit var syncPlaylistUseCase: SyncPlaylistTransactionalUseCase
    @Inject lateinit var flushProofOfPlayUseCase: FlushProofOfPlayUseCase
    @Inject lateinit var gcAndVerifyCacheUseCase: GarbageCollectAndVerifyCacheUseCase
    @Inject lateinit var snapshotCapture: SnapshotCaptureWrapper
    @Inject lateinit var mediaPlayback: MediaPlaybackWrapper
    @Inject lateinit var appUpdateRepository: AppUpdateRepository
    @Inject lateinit var apkInstaller: ApkInstallerWrapper
    @Inject lateinit var runtimeBridge: PlaybackRuntimeBridge
    @Inject lateinit var logger: AppLogger

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loopsStarted = false
    private var heartbeatJob: Job? = null
    private var popFlushJob: Job? = null
    private var watchdogJob: Job? = null
    private var otaCheckJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundSafely()
        if (!loopsStarted) {
            loopsStarted = true
            startHeartbeatLoop()
            startProofOfPlayLoop()
            startActivityWatchdogLoop()
            startOtaUpdateCheckLoop()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }

    private fun startForegroundSafely() {
        ensureNotificationChannel()
        val notification = buildNotification()
        val fgsTypes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK or
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsTypes)
    }

    private fun startHeartbeatLoop() {
        heartbeatJob?.cancel()
        heartbeatJob = serviceScope.launch {
            while (isActive) {
                val config = deviceConfigRepository.getConfig()
                val intervalMs = config.heartbeatIntervalSeconds
                    .coerceIn(10, 3600) * 1000L

                val session = deviceConfigRepository.getSession()
                if (session != null) {
                    val telemetry = runtimeBridge.telemetryState.value
                    try {
                        val outcome = sendHeartbeatUseCase(
                            HeartbeatInput(
                                status = telemetry.status,
                                currentPlaylistVersion = telemetry.currentPlaylistVersion,
                                currentAssetId = telemetry.currentAssetId,
                                downloadProgressPercent = telemetry.downloadProgressPercent,
                            )
                        )
                        if (outcome != null) {
                            if (outcome.requirePlaylistRefresh ||
                                outcome.expectedPlaylistVersion > telemetry.currentPlaylistVersion
                            ) {
                                triggerPlaylistSync(session.deviceId, forceRefresh = false)
                            }
                            outcome.remoteCommand?.let { cmd ->
                                handleRemoteCommand(session.deviceId, cmd)
                            }
                        }
                    } catch (t: Throwable) {
                        logger.w(TAG, "HEARTBEAT_NETWORK_ERR", "Heartbeat failed (offline-safe): ${t.message}", t)
                    }
                }
                delay(intervalMs)
            }
        }
    }

    private fun startProofOfPlayLoop() {
        popFlushJob?.cancel()
        popFlushJob = serviceScope.launch {
            while (isActive) {
                delay(60_000L)
                try {
                    val accepted = flushProofOfPlayUseCase()
                    if (accepted > 0) {
                        logger.d(TAG, "Flushed $accepted Proof-of-Play events")
                    }
                } catch (t: Throwable) {
                    logger.w(TAG, "POP_FLUSH_DEFERRED", "PoP flush deferred: ${t.message}", t)
                }
            }
        }
    }

    private fun startActivityWatchdogLoop() {
        watchdogJob?.cancel()
        watchdogJob = serviceScope.launch {
            while (isActive) {
                delay(AppConfig.WATCHDOG_POLL_INTERVAL_MS)
                val session = deviceConfigRepository.getSession()
                val allowedBackground = runtimeBridge.allowBackgroundForSystemSettings.value
                if (session == null || allowedBackground) continue

                val isForeground = withContext(Dispatchers.Main) {
                    ProcessLifecycleOwner.get().lifecycle.currentState
                        .isAtLeast(Lifecycle.State.STARTED)
                }

                if (!isForeground) {
                    logger.w(TAG, "WATCHDOG_RECOVER", "PlayerActivity backgrounded; bringing back to front")
                    val relaunch = Intent(this@WatchdogForegroundService, MainActivity::class.java).apply {
                        addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP
                        )
                    }
                    runCatching { startActivity(relaunch) }
                }
            }
        }
    }

    private fun startOtaUpdateCheckLoop() {
        otaCheckJob?.cancel()
        otaCheckJob = serviceScope.launch {
            while (isActive) {
                val release = appUpdateRepository.checkForUpdate(silentOnNetworkError = true)
                // Unattended silent upgrade ONLY in Kiosk Device Owner mode during night SLEEPING window
                if (release != null &&
                    apkInstaller.isDeviceOwner() &&
                    runtimeBridge.telemetryState.value.status == PlayerOperationalStatus.SLEEPING
                ) {
                    appUpdateRepository.downloadAndInstall(release)
                }
                delay(AppConfig.UPDATE_CHECK_INTERVAL_MS)
            }
        }
    }

    private suspend fun triggerPlaylistSync(deviceId: String, forceRefresh: Boolean) {
        runtimeBridge.updateDownloadProgress(0, isDownloading = true)
        syncPlaylistUseCase(
            deviceId = deviceId,
            currentlyPlayingSha256 = runtimeBridge.telemetryState.value.currentlyPlayingSha256,
            forceRefresh = forceRefresh,
            onDownloadProgressPercent = { pct ->
                runtimeBridge.updateDownloadProgress(pct, isDownloading = pct < 100)
            },
        )
        runtimeBridge.updateDownloadProgress(100, isDownloading = false)
    }

    private suspend fun handleRemoteCommand(deviceId: String, command: RemoteCommand) {
        logger.i(TAG, "Executing remote command ${command.type} (${command.commandId})")
        var success = true
        var detail: String? = null

        try {
            when (command.type) {
                RemoteCommandType.REFRESH_PLAYLIST -> {
                    triggerPlaylistSync(deviceId, forceRefresh = true)
                    detail = "Playlist sync executed"
                }
                RemoteCommandType.IDENTIFY_SCREEN -> {
                    runtimeBridge.triggerIdentifyScreen()
                    detail = "Identify overlay shown for 10s"
                }
                RemoteCommandType.TAKE_SCREENSHOT -> {
                    val activeSurface = withContext(Dispatchers.Main) {
                        mediaPlayback.currentSurfaceView()
                    }
                    val base64 = snapshotCapture.captureScreenJpegBase64(activeSurface)
                    if (base64.isNullOrBlank()) {
                        success = false
                        detail = "Snapshot capture unavailable on current surface"
                    } else {
                        telemetryRepository.uploadSnapshotBase64(deviceId, base64)
                        detail = "Snapshot uploaded"
                    }
                }
                RemoteCommandType.CLEAR_CACHE -> {
                    val (removed, corrupted) = gcAndVerifyCacheUseCase(
                        currentlyPlayingSha256 = runtimeBridge.telemetryState.value.currentlyPlayingSha256,
                    )
                    detail = "Removed=$removed, Corrupted=$corrupted"
                }
                RemoteCommandType.REBOOT_APP -> {
                    telemetryRepository.acknowledgeCommand(deviceId, command, true, "Restarting player")
                    performCleanRebootOrRestart()
                    return
                }
            }
        } catch (t: Throwable) {
            success = false
            detail = t.message?.take(500) ?: "Command execution failed"
            logger.e(TAG, "REMOTE_CMD_FAIL", "Command ${command.type} failed: $detail", t)
        }

        runCatching {
            telemetryRepository.acknowledgeCommand(deviceId, command, success, detail)
        }
    }

    private fun performCleanRebootOrRestart() {
        val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && dpm?.isDeviceOwnerApp(packageName) == true) {
            val admin = ComponentName(this, SignageDeviceAdminReceiver::class.java)
            val rebooted = runCatching { dpm.reboot(admin) }.isSuccess
            if (rebooted) return
        }

        val restartIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        startActivity(restartIntent)
        Process.killProcess(Process.myPid())
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Digital Signage Watchdog",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Mantiene la reproducción continua 24/7 y el Heartbeat con el CMS"
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_signage)
            .setContentTitle("Digital Signage Player Activo")
            .setContentText("Supervisión 24/7 y sincronización offline-first en ejecución")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

    companion object {
        private const val TAG = "WatchdogService"
        private const val CHANNEL_ID = "signage_watchdog_channel"
        private const val NOTIFICATION_ID = 4102

        fun start(context: Context) {
            val intent = Intent(context, WatchdogForegroundService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }
    }
}

