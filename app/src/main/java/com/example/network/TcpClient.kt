package com.example.network

import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Cliente TCP minimalista para una única conexión activa hacia el servidor Python.
 *
 * Configura `TCP_NODELAY = true` para baja latencia y `keepAlive = true` para detectar
 * desconexiones incluso cuando la pantalla permanece estática.
 * No es seguro para múltiples escrituras concurrentes por sí solo; debe invocarse bajo
 * el `Mutex` de [ConnectionManager].
 */
class TcpClient : Closeable {
    private var socket: Socket? = null
    private var outputStream: BufferedOutputStream? = null

    val isConnected: Boolean
        get() {
            val s = socket ?: return false
            return s.isConnected && !s.isClosed && !s.isOutputShutdown
        }

    @Throws(IOException::class)
    fun connect(
        host: String,
        port: Int,
        connectTimeoutMs: Int = DEFAULT_CONNECT_TIMEOUT_MS,
    ) {
        // Garantiza que cualquier socket anterior quede liberado antes de abrir uno nuevo.
        close()

        val newSocket = Socket()
        try {
            newSocket.tcpNoDelay = true
            newSocket.keepAlive = true
            newSocket.sendBufferSize = SEND_BUFFER_BYTES
            newSocket.connect(InetSocketAddress(host, port), connectTimeoutMs)
            socket = newSocket
            outputStream = BufferedOutputStream(newSocket.getOutputStream(), STREAM_BUFFER_BYTES)
        } catch (error: Exception) {
            runCatching { newSocket.close() }
            socket = null
            outputStream = null
            throw error
        }
    }

    @Throws(IOException::class)
    fun sendFrame(jpegBytes: ByteArray) {
        val out = outputStream ?: throw IOException("Socket TCP no conectado.")
        StreamProtocol.writeFrame(out, jpegBytes)
    }

    @Throws(IOException::class)
    fun sendHeartbeat() {
        val out = outputStream ?: throw IOException("Socket TCP no conectado.")
        StreamProtocol.writeHeartbeat(out)
    }

    override fun close() {
        val out = outputStream
        val s = socket
        outputStream = null
        socket = null
        if (out != null) {
            runCatching { out.close() }
        }
        if (s != null) {
            runCatching { s.close() }
        }
    }

    companion object {
        const val DEFAULT_CONNECT_TIMEOUT_MS = 5_000
        private const val SEND_BUFFER_BYTES = 256 * 1024
        private const val STREAM_BUFFER_BYTES = 64 * 1024
    }
}
