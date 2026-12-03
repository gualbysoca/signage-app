package com.signage.player

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.signage.player.core.config.AndroidAppLogger
import com.signage.player.core.config.DiagnosticErrorSink
import com.signage.player.data.local.DevicePreferencesDataSource
import com.signage.player.domain.repository.MediaCacheRepository
import com.signage.player.domain.repository.TelemetryRepository
import com.signage.player.service.CrashRecoveryHandler
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class SignageApplication : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var androidAppLogger: AndroidAppLogger
    @Inject lateinit var devicePrefs: DevicePreferencesDataSource
    @Inject lateinit var mediaCacheRepository: MediaCacheRepository
    @Inject lateinit var telemetryRepository: TelemetryRepository

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sinkReentrancyGuard = ThreadLocal<Boolean>()

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()

        androidAppLogger.attachDiagnosticSink(
            DiagnosticErrorSink { code, message ->
                if (sinkReentrancyGuard.get() == true) return@DiagnosticErrorSink
                appScope.launch {
                    sinkReentrancyGuard.set(true)
                    try {
                        telemetryRepository.enqueueDiagnosticError(code, message)
                    } catch (_: Throwable) {
                        // Avoid infinite recursion if Room itself failed
                    } finally {
                        sinkReentrancyGuard.set(false)
                    }
                }
            }
        )

        Thread.setDefaultUncaughtExceptionHandler(
            CrashRecoveryHandler(
                context = this,
                prefs = devicePrefs,
                mediaCacheRepository = mediaCacheRepository,
                telemetryRepository = telemetryRepository,
            )
        )
    }
}

