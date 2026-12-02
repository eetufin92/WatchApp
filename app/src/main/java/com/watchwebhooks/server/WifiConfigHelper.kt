package com.watchwebhooks.server

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import java.net.Inet4Address
import java.net.NetworkInterface

class WifiConfigHelper(context: Context) {

    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private var callback: ConnectivityManager.NetworkCallback? = null

    fun requestTemporaryWifi(onNetworkUpdated: (String?) -> Unit) {
        onNetworkUpdated(findWifiIpv4())
        if (callback != null) return

        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()

        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                onNetworkUpdated(findWifiIpv4())
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                onNetworkUpdated(findWifiIpv4())
            }

            override fun onLost(network: Network) {
                onNetworkUpdated(findWifiIpv4())
            }
        }
        callback = cb
        runCatching {
            connectivityManager.requestNetwork(request, cb)
        }
    }

    fun releaseTemporaryWifi() {
        callback?.let { cb ->
            runCatching { connectivityManager.unregisterNetworkCallback(cb) }
        }
        callback = null
    }

    companion object {
        fun findWifiIpv4(): String? {
            return runCatching {
                val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
                val candidates = mutableListOf<Pair<String, String>>()
                while (interfaces.hasMoreElements()) {
                    val iface = interfaces.nextElement()
                    if (!iface.isUp || iface.isLoopback) continue
                    val addrs = iface.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            val host = addr.hostAddress ?: continue
                            candidates.add(iface.name to host)
                        }
                    }
                }
                candidates.firstOrNull { it.first.startsWith("wlan") }?.second
                    ?: candidates.firstOrNull()?.second
            }.getOrNull()
        }
    }
}
