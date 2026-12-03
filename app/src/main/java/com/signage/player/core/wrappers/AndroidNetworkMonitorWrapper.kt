package com.signage.player.core.wrappers

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import com.signage.player.domain.model.NetworkType
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.Inet4Address
import java.net.NetworkInterface
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AndroidNetworkMonitorWrapper @Inject constructor(
    @ApplicationContext private val context: Context,
) : NetworkMonitorWrapper {

    override fun currentSnapshot(): NetworkSnapshot {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val network = cm?.activeNetwork
        val caps = if (network != null) cm.getNetworkCapabilities(network) else null

        val isConnected = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        val type = when {
            caps == null -> NetworkType.UNKNOWN
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkType.ETHERNET
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkType.WIFI
            else -> NetworkType.UNKNOWN
        }

        val rssi = if (type == NetworkType.WIFI) readWifiRssiDbm() else null
        val (ip, mac) = readLocalAddresses(preferEthernet = type == NetworkType.ETHERNET)

        return NetworkSnapshot(
            isConnected = isConnected,
            networkType = type,
            ipAddress = ip,
            wifiRssiDbm = rssi,
            macAddress = mac,
        )
    }

    @Suppress("DEPRECATION")
    private fun readWifiRssiDbm(): Int? = runCatching {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val rssi = wm?.connectionInfo?.rssi
        if (rssi != null && rssi > -127 && rssi < 0) rssi else null
    }.getOrNull()

    private fun readLocalAddresses(preferEthernet: Boolean): Pair<String?, String?> = runCatching {
        val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { it.isUp && !it.isLoopback }
            .sortedByDescending { iface ->
                val name = iface.name.lowercase()
                when {
                    preferEthernet && name.startsWith("eth") -> 3
                    name.startsWith("eth") -> 2
                    name.startsWith("wlan") -> 1
                    else -> 0
                }
            }

        var foundIp: String? = null
        var foundMac: String? = null

        for (iface in interfaces) {
            if (foundIp == null) {
                foundIp = iface.inetAddresses.toList()
                    .filterIsInstance<Inet4Address>()
                    .firstOrNull { !it.isLoopbackAddress }
                    ?.hostAddress
            }
            if (foundMac == null) {
                val hw = iface.hardwareAddress
                if (hw != null && hw.size == 6) {
                    foundMac = hw.joinToString(":") { "%02X".format(it) }
                }
            }
            if (foundIp != null && foundMac != null) break
        }
        foundIp to foundMac
    }.getOrDefault(null to null)
}

