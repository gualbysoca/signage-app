package com.signage.player.core.wrappers

data class SystemDeviceInfo(
    val hardwareId: String,
    val model: String,
    val osVersion: String,
    val screenResolution: String,
)

data class SystemRuntimeMetrics(
    val ramFreeMb: Int,
    val cpuTempCelsius: Double?,
    val uptimeSeconds: Long,
)

interface SystemMetricsWrapper {
    fun getDeviceInfo(persistedHardwareIdFallback: String?): SystemDeviceInfo
    fun getRuntimeMetrics(): SystemRuntimeMetrics
    fun elapsedRealtimeMs(): Long
}

