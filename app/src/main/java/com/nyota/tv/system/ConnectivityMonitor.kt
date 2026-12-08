package com.nyota.tv.system

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper

class ConnectivityMonitor(context: Context) {

    enum class NetworkType(val label: String) {
        WIFI("Wi-Fi"),
        ETHERNET("Ethernet"),
        OFFLINE("Offline")
    }

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val main = Handler(Looper.getMainLooper())
    private var callback: ConnectivityManager.NetworkCallback? = null

    fun start(onChanged: (NetworkType) -> Unit) {
        stop()
        onChanged(currentType())
        val networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                main.post {
                    onChanged(typeFor(connectivityManager.getNetworkCapabilities(network)))
                }
            }

            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities
            ) {
                main.post { onChanged(typeFor(networkCapabilities)) }
            }

            override fun onLost(network: Network) {
                main.post { onChanged(currentType()) }
            }
        }
        callback = networkCallback
        connectivityManager.registerDefaultNetworkCallback(networkCallback)
    }

    fun stop() {
        callback?.let { networkCallback ->
            runCatching { connectivityManager.unregisterNetworkCallback(networkCallback) }
        }
        callback = null
    }

    private fun currentType(): NetworkType {
        val network = connectivityManager.activeNetwork ?: return NetworkType.OFFLINE
        return typeFor(connectivityManager.getNetworkCapabilities(network))
    }

    private fun typeFor(capabilities: NetworkCapabilities?): NetworkType = when {
        capabilities == null -> NetworkType.OFFLINE
        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkType.WIFI
        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkType.ETHERNET
        else -> NetworkType.OFFLINE
    }
}
