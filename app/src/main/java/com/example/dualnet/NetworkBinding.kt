package com.example.dualnet

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest

/**
 * Bind the CURRENT PROCESS to Wi-Fi. This does not bind other app processes.
 * Keep the callback registered while the Activity/process needs this binding.
 */
class NetworkBinding(context: Context) {
    private val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private var callback: ConnectivityManager.NetworkCallback? = null

    fun requestWifi(onReady: (Network) -> Unit, onUnavailable: () -> Unit = {}) {
        callback?.let { runCatching { cm.unregisterNetworkCallback(it) } }

        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            // Deliberately do not require VALIDATED: the Wi-Fi may have no internet.
            .build()

        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                // This is executed in the process that owns this NetworkBinding.
                val bound = cm.bindProcessToNetwork(network)
                if (bound) onReady(network) else onUnavailable.invoke()
            }

            override fun onUnavailable() {
                onUnavailable.invoke()
            }

            override fun onLost(network: Network) {
                cm.bindProcessToNetwork(null)
                onUnavailable.invoke()
            }
        }
        callback = cb
        cm.requestNetwork(request, cb)
    }

    fun release() {
        callback?.let { runCatching { cm.unregisterNetworkCallback(it) } }
        callback = null
        cm.bindProcessToNetwork(null)
    }
}
