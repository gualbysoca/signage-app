package com.signage.player.core.config

import android.content.Context
import android.os.SystemClock
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persistent monotonic ServerTimeSync solving Xiaomi TV Box S missing CMOS/RTC battery.
 * Tracks server UTC epoch + elapsedRealtime baseline across offline outages and reboots.
 */
@Singleton
class ServerTimeSyncClock @Inject constructor(
    @ApplicationContext context: Context,
) : TrustedClock {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val synced = AtomicBoolean(false)
    private val baseServerEpochMs = AtomicLong(0L)
    private val baseElapsedRealtimeMs = AtomicLong(0L)
    private val persistedLastKnownEpochMs = AtomicLong(prefs.getLong(KEY_LAST_KNOWN_EPOCH_MS, 0L))

    init {
        val savedServer = prefs.getLong(KEY_SERVER_EPOCH_MS, 0L)
        val savedElapsed = prefs.getLong(KEY_ELAPSED_REALTIME_MS, 0L)
        val currentElapsed = SystemClock.elapsedRealtime()
        // If device has NOT rebooted since last sync (elapsedRealtime >= savedElapsed), anchor stays exact
        if (savedServer > MIN_VALID_EPOCH_MS && savedElapsed > 0L && currentElapsed >= savedElapsed) {
            baseServerEpochMs.set(savedServer)
            baseElapsedRealtimeMs.set(savedElapsed)
            synced.set(true)
        }
    }

    override fun isTimeSynced(): Boolean = synced.get()

    override fun syncFromServerIso(serverTimeUtcIso: String) {
        val parsedMs = runCatching { Instant.parse(serverTimeUtcIso).toEpochMilli() }.getOrNull() ?: return
        if (parsedMs < MIN_VALID_EPOCH_MS) return

        val elapsed = SystemClock.elapsedRealtime()
        baseServerEpochMs.set(parsedMs)
        baseElapsedRealtimeMs.set(elapsed)
        persistedLastKnownEpochMs.set(parsedMs)
        synced.set(true)

        prefs.edit()
            .putLong(KEY_SERVER_EPOCH_MS, parsedMs)
            .putLong(KEY_ELAPSED_REALTIME_MS, elapsed)
            .putLong(KEY_LAST_KNOWN_EPOCH_MS, parsedMs)
            .apply()
    }

    override fun nowEpochMs(): Long {
        val currentElapsed = SystemClock.elapsedRealtime()
        if (synced.get()) {
            val delta = (currentElapsed - baseElapsedRealtimeMs.get()).coerceAtLeast(0L)
            val computed = baseServerEpochMs.get() + delta
            // Periodically checkpoint lastKnownEpochMs so reboot-without-network starts near real time
            val lastSaved = persistedLastKnownEpochMs.get()
            if (computed - lastSaved > CHECKPOINT_INTERVAL_MS) {
                persistedLastKnownEpochMs.set(computed)
                prefs.edit().putLong(KEY_LAST_KNOWN_EPOCH_MS, computed).apply()
            }
            return computed
        }

        val systemNow = System.currentTimeMillis()
        val lastKnown = persistedLastKnownEpochMs.get()
        // If system clock reset to 1970 (no CMOS battery + offline boot), advance from lastKnown
        return if (systemNow < MIN_VALID_EPOCH_MS && lastKnown >= MIN_VALID_EPOCH_MS) {
            lastKnown + currentElapsed
        } else {
            maxOf(systemNow, lastKnown)
        }
    }

    private companion object {
        const val PREFS_NAME = "signage_trusted_clock_prefs"
        const val KEY_SERVER_EPOCH_MS = "server_epoch_ms"
        const val KEY_ELAPSED_REALTIME_MS = "elapsed_realtime_ms"
        const val KEY_LAST_KNOWN_EPOCH_MS = "last_known_epoch_ms"
        const val MIN_VALID_EPOCH_MS = 1_700_000_000_000L // ~2023-11-14
        const val CHECKPOINT_INTERVAL_MS = 60_000L
    }
}

