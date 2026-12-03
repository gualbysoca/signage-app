package com.signage.player.core.wrappers

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowManager
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AndroidSystemMetricsWrapper @Inject constructor(
    @ApplicationContext private val context: Context,
) : SystemMetricsWrapper {

    @SuppressLint("HardwareIds")
    override fun getDeviceInfo(persistedHardwareIdFallback: String?): SystemDeviceInfo {
        val androidId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull()?.takeIf { it.isNotBlank() && it != "9774d56d682e549c" }

        val hardwareId = androidId ?: persistedHardwareIdFallback ?: "tv-${UUID.randomUUID()}"
        val model = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "Android TV" }
        val osVersion = "Android ${Build.VERSION.RELEASE} / SDK ${Build.VERSION.SDK_INT}"
        val resolution = resolvePhysicalResolution()

        return SystemDeviceInfo(
            hardwareId = hardwareId,
            model = model,
            osVersion = osVersion,
            screenResolution = resolution,
        )
    }

    override fun getRuntimeMetrics(): SystemRuntimeMetrics {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        val ramFreeMb = if (am != null) {
            am.getMemoryInfo(memInfo)
            (memInfo.availMem / (1024L * 1024L)).toInt().coerceAtLeast(0)
        } else {
            0
        }

        val uptimeSeconds = (SystemClock.elapsedRealtime() / 1000L).coerceAtLeast(0L)
        val cpuTemp = readCpuThermalCelsius()

        return SystemRuntimeMetrics(
            ramFreeMb = ramFreeMb,
            cpuTempCelsius = cpuTemp,
            uptimeSeconds = uptimeSeconds,
        )
    }

    override fun elapsedRealtimeMs(): Long = SystemClock.elapsedRealtime()

    @Suppress("DEPRECATION")
    private fun resolvePhysicalResolution(): String = runCatching {
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
        if (display != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val mode = display.mode
            return "${mode.physicalWidth}x${mode.physicalHeight}"
        }
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        val metrics = DisplayMetrics()
        wm?.defaultDisplay?.getRealMetrics(metrics)
        if (metrics.widthPixels > 0 && metrics.heightPixels > 0) {
            "${metrics.widthPixels}x${metrics.heightPixels}"
        } else {
            "1920x1080"
        }
    }.getOrDefault("1920x1080")

    private fun readCpuThermalCelsius(): Double? {
        // Xiaomi TV Box S (Amlogic) often exposes thermal_zone0 in millidegrees Celsius; SELinux may deny -> null
        for (zoneIdx in 0..3) {
            val file = File("/sys/class/thermal/thermal_zone$zoneIdx/temp")
            val parsed = runCatching {
                if (!file.exists() || !file.canRead()) return@runCatching null
                val raw = file.readText().trim().toDoubleOrNull() ?: return@runCatching null
                val celsius = if (raw > 1000.0) raw / 1000.0 else raw
                if (celsius in 5.0..120.0) celsius else null
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }
}

