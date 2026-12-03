package com.signage.player.core.wrappers

import com.signage.player.domain.model.NetworkType

data class NetworkSnapshot(
    val isConnected: Boolean,
    val networkType: NetworkType,
    val ipAddress: String?,
    val wifiRssiDbm: Int?,
    val macAddress: String?,
)

interface NetworkMonitorWrapper {
    fun currentSnapshot(): NetworkSnapshot
}

