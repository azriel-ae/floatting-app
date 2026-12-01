package com.example.dualnet.p2p

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.BufferedWriter
import java.io.BufferedInputStream
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.InetSocketAddress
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
                Socket().use { s ->
                    s.connect(InetSocketAddress(address, port), CONNECT_TIMEOUT_MS)
                    s.soTimeout = 12000
                    val w = BufferedWriter(OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8))
                    val encoded = payload.toString()
                    if (encoded.length > MAX_FRAME_CHARS) {
                        throw IllegalArgumentException("Payload terlalu besar")
                    }
                    w.write(encoded); w.newLine(); w.flush()
                }
                onStatus("Pesan terkirim")
            } catch (e: Exception) { onStatus("Koneksi langsung gagal: ${e.message}") }
        }
    }
    private fun read(socket: Socket) {
        socket.use { s ->
            s.soTimeout = 30000
            val line = readBoundedFrame(s) ?: return
            runCatching { JSONObject(line) }
                .fold(
                    onSuccess = { payload -> onMessage(payload) },
                    onFailure = { onStatus("Format pesan tidak valid") }
                )
        }
    }

    private fun readBoundedFrame(socket: Socket): String? {
        val input = BufferedInputStream(socket.getInputStream())
        val bytes = ByteArrayOutputStream(MAX_FRAME_BYTES)
        while (bytes.size() <= MAX_FRAME_BYTES) {
            val next = input.read()
            if (next == -1) return if (bytes.size() == 0) null else bytes.toString(Charsets.UTF_8.name())
            if (next == '\n'.code) return bytes.toString(Charsets.UTF_8.name()).trimEnd('\r')
            bytes.write(next)
        }
        onStatus("Pesan terlalu besar")
        return null
    }
    fun close() { running.set(false); runCatching { server?.close() }; server = null; executor.shutdownNow() }

    companion object {
        private const val MAX_FRAME_CHARS = 65536
        private const val MAX_FRAME_BYTES = 65536
        private const val CONNECT_TIMEOUT_MS = 12000
    }
}
