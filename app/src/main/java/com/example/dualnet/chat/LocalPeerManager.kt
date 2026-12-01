package com.example.dualnet.chat

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Prototype LAN peer discovery and direct TCP messaging.
 *
 * Each running installation advertises a TCP endpoint and also discovers peers.
 * No chat server/host device is designated. The Wi-Fi access point only provides
 * local IP connectivity; it does not store or relay messages.
 *
 * Call start() only after this process has been bound to the Wi-Fi Network.
 */
class LocalPeerManager(
    context: Context,
    private val username: String,
    private val listener: Listener
) {
    interface Listener {
        fun onPeerFound(peerName: String, host: InetAddress, port: Int)
        fun onPeerLost(serviceName: String)
        fun onMessage(fromUsername: String, text: String)
        fun onStatus(message: String)
    }

    private val appContext = context.applicationContext
    private val nsd = appContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifiManager = appContext.applicationContext
        .getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val executor = Executors.newCachedThreadPool()
    private val running = AtomicBoolean(false)
    private val peers = CopyOnWriteArraySet<String>()
    private var serverSocket: ServerSocket? = null
    private var multicastLock: WifiManager.MulticastLock? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null

    private val serviceType = "_dualnetchat._tcp."

    fun start() {
        if (!running.compareAndSet(false, true)) return

        try {
            multicastLock = wifiManager.createMulticastLock("dualnet-chat-mdns").apply {
                setReferenceCounted(false)
                acquire()
            }

            executor.execute {
                try {
                    // The process must already be bound to Wi-Fi. Binding to the
                    // Wi-Fi interface address keeps the listener on the LAN.
                    val ip = wifiManager.connectionInfo.ipAddress
                    if (ip == 0) {
                        notifyStatus("Wi-Fi belum memiliki alamat IP")
                        return@execute
                    }
                    val address = InetAddress.getByAddress(
                        byteArrayOf(
                            (ip and 0xff).toByte(),
                            (ip shr 8 and 0xff).toByte(),
                            (ip shr 16 and 0xff).toByte(),
                            (ip shr 24 and 0xff).toByte()
                        )
                    )
                    serverSocket = ServerSocket(0, 32, address)
                    val port = serverSocket!!.localPort
                    registerService(port)
                    acceptLoop()
                } catch (e: Exception) {
                    notifyStatus("Local chat gagal dimulai: ${e.message}")
                }
            }
            discoverServices()
        } catch (e: Exception) {
            notifyStatus("Tidak dapat memulai discovery: ${e.message}")
            stop()
        }
    }

    private fun registerService(port: Int) {
        val info = NsdServiceInfo().apply {
            serviceName = "DualNet-${safeName(username)}-${android.os.Build.MODEL.take(12)}"
            serviceType = this@LocalPeerManager.serviceType
            setPort(port)
        }
        val callback = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                notifyStatus("Terlihat di jaringan lokal")
            }
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                notifyStatus("Registrasi perangkat gagal: $errorCode")
            }
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {}
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                notifyStatus("Gagal menghentikan publikasi: $errorCode")
            }
        }
        registrationListener = callback
        nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, callback)
    }

    private fun discoverServices() {
        val callback = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {
                notifyStatus("Mencari teman di Wi-Fi lokal")
            }
            override fun onServiceFound(service: NsdServiceInfo) {
                if (!service.serviceType.contains("_dualnetchat")) return
                if (service.serviceName.startsWith("DualNet-${safeName(username)}-")) return
                @Suppress("DEPRECATION")
                nsd.resolveService(service, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                        notifyStatus("Tidak dapat menemukan alamat ${info.serviceName}")
                    }
                    override fun onServiceResolved(info: NsdServiceInfo) {
                        val host = info.host ?: return
                        val port = info.port
                        val key = "${host.hostAddress}:$port"
                        if (peers.add(key)) {
                            val peerName = info.serviceName
                                .removePrefix("DualNet-")
                                .substringBeforeLast("-")
                            listener.onPeerFound(peerName, host, port)
                        }
                    }
                })
            }
            override fun onServiceLost(service: NsdServiceInfo) {
                listener.onPeerLost(service.serviceName)
            }
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                notifyStatus("Discovery gagal: $errorCode")
                runCatching { nsd.stopServiceDiscovery(this) }
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                runCatching { nsd.stopServiceDiscovery(this) }
            }
        }
        discoveryListener = callback
        nsd.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, callback)
    }

    private fun acceptLoop() {
        while (running.get()) {
            try {
                val socket = serverSocket?.accept() ?: break
                executor.execute { readIncoming(socket) }
            } catch (e: Exception) {
                if (running.get()) notifyStatus("Koneksi lokal terputus")
            }
        }
    }

    private fun readIncoming(socket: Socket) {
        socket.use { s ->
            s.soTimeout = 30_000
            val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
            val line = reader.readLine() ?: return
            val json = JSONObject(line)
            if (json.optString("type") == "message") {
                listener.onMessage(
                    json.optString("from", "unknown"),
                    json.optString("text", "")
                )
            }
        }
    }

    fun sendMessage(host: InetAddress, port: Int, text: String) {
        if (!running.get()) {
            notifyStatus("Local chat belum aktif")
            return
        }
        executor.execute {
            try {
                Socket(host, port).use { socket ->
                    socket.soTimeout = 10_000
                    val writer = BufferedWriter(
                        OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8)
                    )
                    val payload = JSONObject()
                        .put("type", "message")
                        .put("from", username)
                        .put("text", text)
                        .toString()
                    writer.write(payload)
                    writer.newLine()
                    writer.flush()
                }
            } catch (e: Exception) {
                notifyStatus("Pesan belum terkirim: ${e.message}")
            }
        }
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        runCatching { discoveryListener?.let { nsd.stopServiceDiscovery(it) } }
        runCatching { registrationListener?.let { nsd.unregisterService(it) } }
        runCatching { serverSocket?.close() }
        serverSocket = null
        runCatching { multicastLock?.release() }
        multicastLock = null
        peers.clear()
        executor.shutdownNow()
    }

    private fun notifyStatus(message: String) {
        listener.onStatus(message)
    }

    private fun safeName(value: String): String =
        value.replace(Regex("[^A-Za-z0-9_-]"), "_").take(20).ifBlank { "User" }
}
