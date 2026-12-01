package com.example.dualnet.p2p

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.NetworkInfo
import android.net.wifi.p2p.*
import android.os.Build
import android.os.Looper

/** Wi-Fi Direct discovery/connection controller. Android may elect a temporary
 * Group Owner for radio management; DualNet has no permanent application host. */
class WifiDirectManager(context: Context, private val callbacks: Callbacks) {
    interface Callbacks {
        fun onPeers(peers: List<WifiP2pDevice>)
        fun onConnection(info: WifiP2pInfo)
        fun onDisconnected()
        fun onState(enabled: Boolean)
        fun onError(message: String)
    }
    private val app = context.applicationContext
    private val manager = app.getSystemService(Context.WIFI_P2P_SERVICE) as WifiP2pManager
    private val channel = manager.initialize(app, Looper.getMainLooper(), null)
    private var registered = false
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> callbacks.onState(
                    intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1) == WifiP2pManager.WIFI_P2P_STATE_ENABLED)
                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> requestPeers()
                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                    @Suppress("DEPRECATION")
                    val ni = intent.getParcelableExtra<NetworkInfo>(WifiP2pManager.EXTRA_NETWORK_INFO)
                    if (ni?.isConnected == true) manager.requestConnectionInfo(channel) { if (it.groupFormed) callbacks.onConnection(it) }
                    else callbacks.onDisconnected()
                }
            }
        }
    }
    fun register() {
        if (registered) return
        val f = IntentFilter().apply {
            addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
        }
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(receiver, f, Context.RECEIVER_NOT_EXPORTED)
        else @Suppress("DEPRECATION") app.registerReceiver(receiver, f)
        registered = true
    }
    fun unregister() { if (registered) { runCatching { app.unregisterReceiver(receiver) }; registered = false } }
    fun discover() = manager.discoverPeers(channel, action("Discovery dimulai"))
    fun requestPeers() = manager.requestPeers(channel) { callbacks.onPeers(it.deviceList.toList()) }
    fun connect(device: WifiP2pDevice) = manager.connect(channel, WifiP2pConfig().apply { deviceAddress = device.deviceAddress }, action("Koneksi diminta"))
    fun disconnect() = manager.removeGroup(channel, action("Koneksi diputus"))
    private fun action(label: String) = object : WifiP2pManager.ActionListener {
        override fun onSuccess() = Unit
        override fun onFailure(reason: Int) = callbacks.onError("$label gagal (kode $reason)")
    }
}
