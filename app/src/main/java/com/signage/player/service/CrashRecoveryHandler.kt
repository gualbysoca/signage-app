package com.signage.player.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.util.Log
import com.signage.player.core.config.AppConfig
import com.signage.player.data.local.DevicePreferencesDataSource
import com.signage.player.domain.repository.MediaCacheRepository
import com.signage.player.domain.repository.TelemetryRepository
import com.signage.player.presentation.MainActivity
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import java.io.PrintWriter
import java.io.StringWriter
import kotlin.system.exitProcess

/**
 * Global UncaughtExceptionHandler providing:
 * 1) Persistent crash stacktrace saved to Room for the next Heartbeat.
 * 2) Anti-Boot-Loop protection: if >5 crashes occur within 60 seconds, quarantines and deletes
 *    the last playing media file so the player boots safely into Fallback content.
 * 3) Automatic Activity relaunch in 2 seconds via AlarmManager.
 */
class CrashRecoveryHandler(
    private val context: Context,
    private val prefs: DevicePreferencesDataSource,
    private val mediaCacheRepository: MediaCacheRepository,
    private val telemetryRepository: TelemetryRepository,
) : Thread.UncaughtExceptionHandler {

    private val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
    private val crashPrefs = context.getSharedPreferences(CRASH_PREFS, Context.MODE_PRIVATE)

    override fun uncaughtException(thread: Thread, throwable: Throwable) {
        val stack = StringWriter().also { sw ->
            throwable.printStackTrace(PrintWriter(sw))
        }.toString().take(480)

        Log.e(TAG, "Uncaught exception on ${thread.name}: $stack", throwable)

        runBlocking {
            withTimeoutOrNull(1_500L) {
                runCatching {
                    telemetryRepository.enqueueDiagnosticError("UNCAUGHT_CRASH", stack)
                }
                handleAntiBootLoopProtection()
            }
        }

        scheduleRelaunchInTwoSeconds()

        // Allow system termination cleanly without ANR hang
        defaultHandler?.uncaughtException(thread, throwable) ?: run {
            android.os.Process.killProcess(android.os.Process.myPid())
            exitProcess(10)
        }
    }

    private suspend fun handleAntiBootLoopProtection() {
        val now = System.currentTimeMillis()
        val rawHistory = crashPrefs.getString(KEY_CRASH_TIMESTAMPS, "[]") ?: "[]"
        val arr = runCatching { JSONArray(rawHistory) }.getOrDefault(JSONArray())
        val recentTimestamps = mutableListOf<Long>()
        for (i in 0 until arr.length()) {
            val ts = arr.optLong(i, 0L)
            if (now - ts <= AppConfig.CRASH_LOOP_WINDOW_MS) {
                recentTimestamps.add(ts)
            }
        }
        recentTimestamps.add(now)

        val updatedArr = JSONArray().apply {
            recentTimestamps.forEach { put(it) }
        }
        crashPrefs.edit().putString(KEY_CRASH_TIMESTAMPS, updatedArr.toString()).commit()

        if (recentTimestamps.size > AppConfig.CRASH_LOOP_THRESHOLD_COUNT) {
            val suspectHash = prefs.getLastPlayingAssetHash()
            if (!suspectHash.isNullOrBlank()) {
                Log.w(TAG, "Anti-boot-loop triggered (>5 crashes in 60s). Quarantining $suspectHash")
                prefs.addQuarantinedHash(suspectHash)
                mediaCacheRepository.purgeAsset(suspectHash)
                telemetryRepository.enqueueDiagnosticError(
                    "ANTI_BOOT_LOOP_QUARANTINE",
                    "Quarantined suspect corrupted asset $suspectHash after repeated crashes",
                )
            }
            crashPrefs.edit().putString(KEY_CRASH_TIMESTAMPS, "[]").commit()
        }
    }

    private fun scheduleRelaunchInTwoSeconds() {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_ONE_SHOT
        }
        val pending = PendingIntent.getActivity(context, 9001, intent, flags)
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val triggerAt = SystemClock.elapsedRealtime() + AppConfig.WATCHDOG_RESTART_DELAY_MS
        runCatching {
            alarm.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pending)
        }
    }

    private companion object {
        const val TAG = "CrashRecovery"
        const val CRASH_PREFS = "signage_crash_watchdog"
        const val KEY_CRASH_TIMESTAMPS = "crash_timestamps_json"
    }
}

