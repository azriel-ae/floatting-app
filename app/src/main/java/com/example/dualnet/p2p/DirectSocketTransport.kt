package com.example.dualnet.p2p

import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** Development-only direct TCP transport. Plain TCP is NOT secure. */
class DirectSocketTransport(private val onMessage: (JSONObject) -> Unit, private val onStatus: (String) -> Unit) {
    private val executor = Executors.newCachedThreadPool()
    private val running = AtomicBoolean(false)
    @Volatile private var server: ServerSocket? = null

    fun listen(bindAddress: InetAddress, port: Int = 0, onReady: (Int) -> Unit) {
        if (!running.compareAndSet(false, true)) return
        executor.execute {
            try {
                val listener = ServerSocket(port, 16, bindAddress); server = listener; onReady(listener.localPort)
                while (running.get()) { val socket = listener.accept(); executor.execute { read(socket) } }
            } catch (e: Exception) { if (running.get()) onStatus("Listener berhenti: ${e.message}") }
        }
    }
    fun send(address: InetAddress, port: Int, payload: JSONObject) {
        executor.execute {
            try {
                Socket(address, port).use { s ->
                    s.soTimeout = 12000
                    val w = BufferedWriter(OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8))
                    w.write(payload.toString()); w.newLine(); w.flush()
                }
                onStatus("Pesan terkirim")
            } catch (e: Exception) { onStatus("Koneksi langsung gagal: ${e.message}") }
        }
    }
    private fun read(socket: Socket) {
        socket.use { s ->
            s.soTimeout = 30000
            val line = BufferedReader(
                InputStreamReader(s.getInputStream(), Charsets.UTF_8)
            ).readLine() ?: return
            if (line.length > 65536) {
                onStatus("Pesan terlalu besar")
                return
            }
            runCatching { JSONObject(line) }
                .fold(
                    onSuccess = { payload -> onMessage(payload) },
                    onFailure = { onStatus("Format pesan tidak valid") }
                )
        }
    }
    fun close() { running.set(false); runCatching { server?.close() }; server = null; executor.shutdownNow() }
}
