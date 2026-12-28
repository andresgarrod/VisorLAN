package com.example

import com.example.capture.ImageProcessor
import com.example.data.NetworkValidator
import com.example.data.PreferencesManager
import com.example.data.StreamConfig
import com.example.data.ValidationResult
import com.example.network.ConnectionManager
import com.example.network.StreamProtocol
import com.example.network.TcpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.DataInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class VisorLanLogicTest {

    @Test
    fun `NetworkValidator accepts valid IPv4 and LAN hostnames`() {
        assertTrue(NetworkValidator.isValidHost("192.168.1.42"))
        assertTrue(NetworkValidator.isValidHost("10.0.0.1"))
        assertTrue(NetworkValidator.isValidHost("mi-pc.local"))
        assertTrue(NetworkValidator.isValidHost("DESKTOP-DEV"))

        assertEquals(
            ValidationResult.Valid("192.168.1.42", 5000),
            NetworkValidator.validate(" 192.168.1.42 ", "5000"),
        )
    }

    @Test
    fun `NetworkValidator rejects malformed hosts and out of range ports`() {
        assertFalse(NetworkValidator.isValidHost(""))
        assertFalse(NetworkValidator.isValidHost("999.168.1.1"))
        assertFalse(NetworkValidator.isValidHost("192.168.1"))
        assertFalse(NetworkValidator.isValidHost("http://192.168.1.1"))
        assertFalse(NetworkValidator.isValidHost("192.168.1.1/test"))

        assertTrue(NetworkValidator.validate("192.168.1.1", "0") is ValidationResult.InvalidPort)
        assertTrue(NetworkValidator.validate("192.168.1.1", "65536") is ValidationResult.InvalidPort)
        assertTrue(NetworkValidator.validate("192.168.1.1", "abc") is ValidationResult.InvalidPort)
    }

    @Test
    fun `progressive reconnect backoff follows 1 2 5 10 seconds`() {
        val manager = ConnectionManager()
        assertEquals(1, manager.getBackoffDelaySeconds(1))
        assertEquals(2, manager.getBackoffDelaySeconds(2))
        assertEquals(5, manager.getBackoffDelaySeconds(3))
        assertEquals(10, manager.getBackoffDelaySeconds(4))
        assertEquals(10, manager.getBackoffDelaySeconds(5))
        assertEquals(10, manager.getBackoffDelaySeconds(99))
    }

    @Test
    fun `computeTargetDimensions preserves portrait and landscape aspect ratio with even values`() {
        // Portrait 1080x2400 -> width 720 => height 1600
        assertEquals(720 to 1600, ImageProcessor.computeTargetDimensions(1080, 2400, 720))
        // Landscape 2400x1080 -> width 960 => height 432
        assertEquals(960 to 432, ImageProcessor.computeTargetDimensions(2400, 1080, 960))
        // Never upscales when target exceeds source width
        assertEquals(640 to 360, ImageProcessor.computeTargetDimensions(640, 360, 1280))
    }

    @Test
    fun `recent IPs encoding deduplicates and caps at max size`() {
        val rawList = listOf("192.168.1.1", "192.168.1.2", "192.168.1.1", "192.168.1.3", "192.168.1.4", "192.168.1.5", "192.168.1.6", "192.168.1.7")
        val decoded = PreferencesManager.decodeRecentIps(PreferencesManager.encodeRecentIps(rawList))
        assertEquals(StreamConfig.MAX_RECENT_IPS, decoded.size)
        assertEquals(
            listOf("192.168.1.1", "192.168.1.2", "192.168.1.3", "192.168.1.4", "192.168.1.5", "192.168.1.6"),
            decoded,
        )
    }

    @Test
    fun `TcpClient sends heartbeat and jpeg frame over real loopback TCP socket`() {
        val server = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        val port = server.localPort
        val executor = Executors.newSingleThreadExecutor()
        val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x01, 0x02, 0xFF.toByte(), 0xD9.toByte())

        val future = executor.submit<Pair<Int, ByteArray>> {
            server.accept().use { accepted ->
                val input = DataInputStream(accepted.getInputStream())
                val hbHeader = ByteArray(4)
                input.readFully(hbHeader)
                val hbLen = StreamProtocol.decodeHeader(hbHeader)

                val frameHeader = ByteArray(4)
                input.readFully(frameHeader)
                val frameLen = StreamProtocol.decodeHeader(frameHeader)
                val frameBody = ByteArray(frameLen)
                input.readFully(frameBody)
                hbLen to frameBody
            }
        }

        TcpClient().use { client ->
            client.connect("127.0.0.1", port)
            assertTrue(client.isConnected)
            client.sendHeartbeat()
            client.sendFrame(fakeJpeg)
        }

        val (receivedHbLen, receivedBody) = future.get(3, TimeUnit.SECONDS)
        server.close()
        executor.shutdown()

        assertEquals(0, receivedHbLen)
        assertTrue(fakeJpeg.contentEquals(receivedBody))
    }
}
