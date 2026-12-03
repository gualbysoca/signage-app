package com.signage.player.core.config

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Compensates for Xiaomi TV Box S lacking an RTC/CMOS battery.
 * Combines the latest CMS `server_time_utc` with monotonic `elapsedRealtime` deltas.
 */
interface TrustedClock {
    fun isTimeSynced(): Boolean
    fun syncFromServerIso(serverTimeUtcIso: String)
    fun nowEpochMs(): Long
    fun nowInstant(): Instant = Instant.ofEpochMilli(nowEpochMs())
    fun nowIsoUtc(): String = nowInstant().toString()
    fun nowZoned(timezoneId: String): ZonedDateTime {
        val zone = runCatching { ZoneId.of(timezoneId) }.getOrElse { ZoneId.of("UTC") }
        return nowInstant().atZone(zone)
    }
}

