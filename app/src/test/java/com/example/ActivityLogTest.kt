package com.example

import com.example.diagnostics.ActivityLogStore
import com.example.diagnostics.LogCategory
import com.example.diagnostics.LogLevel
import com.example.network.ConnectionManager
import com.example.network.EncodedFrame
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException
import java.net.InetAddress
import java.net.NoRouteToHostException
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class ActivityLogTest {

    @Test
    fun `log store enforces 1000 entry chronological limit`() {
        var now = 1_000_000L
        val store = ActivityLogStore(maxEntries = 1_000, clockMs = { now++ }, dedupWindowMs = 0L)

        for (i in 1..1_050) {
            store.info(LogCategory.SISTEMA, "TEST", "Evento #$i")
        }

        val entries = store.entries.value
        assertEquals(1_000, entries.size)
        assertEquals("Evento #51", entries.first().message)
        assertEquals("Evento #1050", entries.last().message)
    }

    @Test
    fun `log store deduplicates identical exception instances and recent duplicate messages`() {
        var now = 10_000L
        val store = ActivityLogStore(clockMs = { now }, dedupWindowMs = 1_000L)

        val sharedError = ConnectException("Connection refused")
        store.error(LogCategory.CONEXION, "CONEXIÓN_RECHAZADA", "Fallo 1", sharedError)
        store.error(LogCategory.CONEXION, "CONEXIÓN_RECHAZADA", "Fallo 1", sharedError)
        // Even with a different stage, exact same Throwable instance is skipped.
        store.error(LogCategory.TRANSMISION, "OTRA_ETAPA", "Fallo duplicado", sharedError)
        assertEquals(1, store.entries.value.size)

        // Same message within dedup window is skipped.
        store.info(LogCategory.RED, "CAMBIO_RED", "Wi-Fi activo")
        now += 200L
        store.info(LogCategory.RED, "CAMBIO_RED", "Wi-Fi activo")
        assertEquals(2, store.entries.value.size)

        // After dedup window expires, it logs again.
        now += 1_500L
        store.info(LogCategory.RED, "CAMBIO_RED", "Wi-Fi activo")
        assertEquals(3, store.entries.value.size)
    }

    @Test
    fun `log store redacts sensitive keys and exports readable plain text`() {
        val store = ActivityLogStore(clockMs = { 1_700_000_000_000L })
        store.warning(
            category = LogCategory.CONEXION,
            stage = "TIMEOUT",
            message = "token=abc123 password=secreto intentando conectar",
            throwable = SocketTimeoutException("connect timed out"),
        )

        val exported = store.exportPlainText(headerSummary = "Wi-Fi: Conectado\nIP local: 192.168.1.10")
        assertFalse(exported.contains("abc123"))
        assertFalse(exported.contains("secreto"))
        assertTrue(exported.contains("[OCULTO]"))
        assertTrue(exported.contains("[WARNING]"))
        assertTrue(exported.contains("[CONEXIÓN]"))
        assertTrue(exported.contains("[TIMEOUT]"))
        assertTrue(exported.contains("SocketTimeoutException: connect timed out"))
        assertTrue(exported.contains("IP local: 192.168.1.10"))
    }

    @Test
    fun `classifyConnectionFailure distinguishes DNS, no route, timeout, refused, and unreachable`() {
        val dns = ConnectionManager.classifyConnectionFailure(
            UnknownHostException("host.invalid"),
            "host.invalid",
            5000,
            12,
        )
        assertEquals(LogCategory.RED, dns.first)
        assertEquals("RESOLUCIÓN_DNS", dns.second)

        val noRoute = ConnectionManager.classifyConnectionFailure(
            NoRouteToHostException("No route to host"),
            "192.168.1.250",
            5000,
            40,
        )
        assertEquals(LogCategory.RED, noRoute.first)
        assertEquals("SIN_RUTA", noRoute.second)

        val timeout = ConnectionManager.classifyConnectionFailure(
            SocketTimeoutException("failed to connect"),
            "192.168.1.250",
            5000,
            5000,
        )
        assertEquals(LogCategory.CONEXION, timeout.first)
        assertEquals("TIMEOUT", timeout.second)

        val refused = ConnectionManager.classifyConnectionFailure(
            ConnectException("Connection refused"),
            "192.168.1.50",
            5001,
            8,
        )
        assertEquals(LogCategory.CONEXION, refused.first)
        assertEquals("CONEXIÓN_RECHAZADA", refused.second)

        val unreachable = ConnectionManager.classifyConnectionFailure(
            ConnectException("Network is unreachable"),
            "10.20.30.40",
            5000,
            15,
        )
        assertEquals(LogCategory.RED, unreachable.first)
        assertEquals("HOST_INACCESIBLE", unreachable.second)
    }

    @Test
    fun `ConnectionManager logs full successful TCP stages and first frame milestone`() = runTest {
        val logStore = ActivityLogStore()
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val port = server.localPort
        val executor = Executors.newSingleThreadExecutor()
        val readerFuture = executor.submit<Int> {
            server.accept().use { socket ->
                val buffer = ByteArray(16)
                socket.getInputStream().read(buffer)
            }
        }

        val manager = ConnectionManager(activityLog = logStore)
        val result = manager.connect("127.0.0.1", port)
        assertTrue(result.isSuccess)
        assertTrue(manager.lastConnectLatencyMs.value != null)

        manager.offerFrame(EncodedFrame(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x01, 0xFF.toByte(), 0xD9.toByte()), 720, 1280))
        readerFuture.get(3, TimeUnit.SECONDS)
        // Wait briefly for IO coroutine to record first frame milestone.
        Thread.sleep(150L)
        manager.disconnect()
        server.close()
        executor.shutdown()

        val stages = logStore.entries.value.map { it.stage }
        assertTrue(stages.contains("INICIO"))
        assertTrue(stages.contains("PARÁMETROS"))
        assertTrue(stages.contains("TCP_CONNECT"))
        assertTrue(stages.contains("CONECTADO"))
        assertTrue(stages.contains("PRIMER_FRAME"))
        assertTrue(stages.contains("DESCONEXIÓN"))
    }

    @Test
    fun `ConnectionManager logs exact exception when connecting to refused local port`() = runTest {
        val logStore = ActivityLogStore()
        val ephemeral = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val closedPort = ephemeral.localPort
        ephemeral.close()

        val manager = ConnectionManager(activityLog = logStore)
        val result = manager.connect("127.0.0.1", closedPort)
        assertTrue(result.isFailure)

        val errorEntries = logStore.entries.value.filter { it.level == LogLevel.ERROR }
        assertTrue(errorEntries.isNotEmpty())
        val lastError = errorEntries.last()
        assertEquals("ConnectException", lastError.exceptionType)
        assertEquals("CONEXIÓN_RECHAZADA", lastError.stage)
    }
}
