package com.signage.player.core.config

import com.signage.player.BuildConfig

/**
 * Typed immutable application configuration constants tuned for Xiaomi TV Box S (~2GB RAM, ~5GB free disk).
 */
object AppConfig {
    val defaultCmsBaseUrl: String = CmsBaseUrlNormalizer.normalizeBaseUrl(BuildConfig.DEFAULT_CMS_BASE_URL)
    val releasesBaseUrl: String = BuildConfig.RELEASES_BASE_URL.trimEnd('/') + "/"
    val appVersion: String = BuildConfig.VERSION_NAME
    val appVersionCode: Int = BuildConfig.VERSION_CODE

    // Autoactualización OTA desde releases/version.json
    const val RELEASE_MANIFEST_FILE_NAME = "version.json"
    const val UPDATES_CACHE_SUBDIR = "updates"
    const val APK_MIME_TYPE = "application/vnd.android.package-archive"
    const val UPDATE_CHECK_INTERVAL_MS = 6L * 60L * 60L * 1_000L

    const val DEFAULT_HEARTBEAT_INTERVAL_SECONDS = 60
    const val DEFAULT_POLL_INTERVAL_SECONDS = 5
    const val PAIRING_CODE_TTL_FALLBACK_SECONDS = 900

    // Zero-Flash & 2GB RAM optimization
    const val PRELOAD_LEAD_TIME_MS = 3_000L
    const val FIRST_FRAME_TIMEOUT_MS = 1_500L
    const val CROSSFADE_DURATION_MS = 300
    const val IDENTIFY_OVERLAY_DURATION_MS = 10_000L

    // Storage & Telemetry Safety
    const val MIN_FREE_STORAGE_RESERVE_BYTES = 256L * 1024L * 1024L
    const val PREFERRED_EXTERNAL_USB_MIN_FREE_BYTES = 512L * 1024L * 1024L
    const val PROOF_OF_PLAY_BATCH_SIZE = 100
    const val MAX_PROOF_OF_PLAY_QUEUE_SIZE = 50_000
    const val MAX_DIAGNOSTIC_ERRORS_PER_HEARTBEAT = 25

    // Watchdog & Anti-Boot-Loop
    const val WATCHDOG_POLL_INTERVAL_MS = 15_000L
    const val WATCHDOG_RESTART_DELAY_MS = 2_000L
    const val CRASH_LOOP_THRESHOLD_COUNT = 5
    const val CRASH_LOOP_WINDOW_MS = 60_000L
}

