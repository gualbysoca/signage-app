package com.signage.player.presentation

import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.signage.player.core.config.AppLogger
import com.signage.player.core.designsystem.SignageColors
import com.signage.player.core.designsystem.SignageTvTheme
import com.signage.player.core.wrappers.SnapshotCaptureWrapper
import com.signage.player.presentation.components.PinPadModal
import com.signage.player.presentation.diagnostics.DiagnosticsViewModel
import com.signage.player.presentation.diagnostics.RemoteKeySequenceDetector
import com.signage.player.presentation.diagnostics.TechnicianDiagnosticsOverlay
import com.signage.player.presentation.pairing.PairingScreen
import com.signage.player.presentation.pairing.PairingViewModel
import com.signage.player.presentation.player.PlaybackRuntimeBridge
import com.signage.player.presentation.player.PlayerScreen
import com.signage.player.presentation.player.PlayerViewModel
import com.signage.player.service.SignageDeviceAdminReceiver
import com.signage.player.service.WatchdogForegroundService
import com.signage.player.worker.WorkScheduler
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val mainViewModel: MainViewModel by viewModels()
    private val pairingViewModel: PairingViewModel by viewModels()
    private val playerViewModel: PlayerViewModel by viewModels()
    private val diagnosticsViewModel: DiagnosticsViewModel by viewModels()

    @Inject lateinit var snapshotCapture: SnapshotCaptureWrapper
    @Inject lateinit var runtimeBridge: PlaybackRuntimeBridge
    @Inject lateinit var workScheduler: WorkScheduler
    @Inject lateinit var logger: AppLogger

    private val secretSequenceDetector = RemoteKeySequenceDetector()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyKioskWindowFlags()
        snapshotCapture.registerHostActivity(this)
        enterLockTaskIfDeviceOwner()

        setContent {
            SignageTvTheme {
                val rootRoute by mainViewModel.route.collectAsStateWithLifecycle()
                val diagState by diagnosticsViewModel.uiState.collectAsStateWithLifecycle()

                LaunchedEffect(rootRoute) {
                    if (rootRoute is RootRoute.Player) {
                        WatchdogForegroundService.start(this@MainActivity)
                        workScheduler.schedulePeriodicSync()
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(SignageColors.SurfaceApp),
                ) {
                    when (rootRoute) {
                        RootRoute.Loading -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(SignageColors.SurfaceApp)
                            )
                        }
                        RootRoute.Pairing -> {
                            val pairingState by pairingViewModel.uiState.collectAsStateWithLifecycle()
                            PairingScreen(
                                uiState = pairingState,
                                onRefreshCode = pairingViewModel::refreshCode,
                                onOpenServerDialog = pairingViewModel::openServerDialog,
                                onDismissServerDialog = pairingViewModel::dismissServerDialog,
                                onSaveCmsUrl = pairingViewModel::saveCmsServerUrl,
                                onInstallUpdate = pairingViewModel::installAppUpdate,
                            )
                        }
                        is RootRoute.Player -> {
                            val playerState by playerViewModel.uiState.collectAsStateWithLifecycle()
                            PlayerScreen(
                                uiState = playerState,
                                mediaPlayback = playerViewModel.mediaPlayback,
                            )
                        }
                    }

                    if (diagState.showPinPrompt) {
                        PinPadModal(
                            errorText = diagState.pinError,
                            onSubmitPin = diagnosticsViewModel::submitTechnicianPin,
                            onDismiss = diagnosticsViewModel::dismissPinPrompt,
                        )
                    }

                    if (diagState.showDiagnosticsPanel) {
                        TechnicianDiagnosticsOverlay(
                            uiState = diagState,
                            onSyncNow = diagnosticsViewModel::syncNow,
                            onTestRotation = diagnosticsViewModel::cycleRotationPreview,
                            onCleanCache = diagnosticsViewModel::cleanUnreferencedCache,
                            onOpenWifiSettings = {
                                diagnosticsViewModel.prepareSystemWifiNavigation()
                                openSystemWifiSettings()
                            },
                            onUnpairDevice = diagnosticsViewModel::unpairDevice,
                            onCheckAppUpdate = diagnosticsViewModel::checkForAppUpdate,
                            onInstallAppUpdate = diagnosticsViewModel::installAppUpdate,
                            onClose = diagnosticsViewModel::closeDiagnosticsPanel,
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        runtimeBridge.setSystemSettingsNavigationAllowed(false)
        applyKioskWindowFlags()
        snapshotCapture.registerHostActivity(this)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyImmersiveSystemBars()
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val diagState = diagnosticsViewModel.uiState.value
        val overlayOpen = diagState.showPinPrompt || diagState.showDiagnosticsPanel

        if (!overlayOpen && secretSequenceDetector.onKeyEvent(event)) {
            diagnosticsViewModel.onSecretSequenceTriggered()
            return true
        }

        if (event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (diagState.showDiagnosticsPanel) {
                diagnosticsViewModel.closeDiagnosticsPanel()
                return true
            }
            if (diagState.showPinPrompt) {
                diagnosticsViewModel.dismissPinPrompt()
                return true
            }
            // Block accidental BACK exit during Kiosk playback
            if (mainViewModel.route.value is RootRoute.Player) {
                return true
            }
        }

        return super.dispatchKeyEvent(event)
    }

    private fun applyKioskWindowFlags() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        applyImmersiveSystemBars()
    }

    private fun applyImmersiveSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun enterLockTaskIfDeviceOwner() {
        val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager ?: return
        if (!dpm.isDeviceOwnerApp(packageName)) return

        runCatching {
            val admin = ComponentName(this, SignageDeviceAdminReceiver::class.java)
            dpm.setLockTaskPackages(admin, arrayOf(packageName))
            val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            if (am?.lockTaskModeState == ActivityManager.LOCK_TASK_MODE_NONE) {
                startLockTask()
            }
        }.onFailure { t ->
            logger.w(TAG, "LOCK_TASK_WARN", "Could not activate LockTask: ${t.message}", t)
        }
    }

    private fun openSystemWifiSettings() {
        val candidates = listOf(
            Intent(Settings.ACTION_WIFI_SETTINGS),
            Intent(Settings.ACTION_WIRELESS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
        for (intent in candidates) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val resolved = intent.resolveActivity(packageManager)
            if (resolved != null) {
                startActivity(intent)
                return
            }
        }
        logger.w(TAG, "WIFI_SETTINGS_MISSING", "No system settings activity resolved")
    }

    private companion object {
        const val TAG = "MainActivity"
    }
}

