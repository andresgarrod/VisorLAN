package com.example

import com.example.network.StreamProtocol
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class StreamProtocolTest {

    @Test
    fun `encode and decode zero length heartbeat header`() {
        val header = StreamProtocol.encodeHeader(0)
        assertArrayEquals(byteArrayOf(0, 0, 0, 0), header)
        assertEquals(0, StreamProtocol.decodeHeader(header))
    }

    @Test
    fun `encode and decode big endian uint32 sizes`() {
        val samples = listOf(1, 255, 256, 65_535, 1_048_576, StreamProtocol.MAX_FRAME_SIZE_BYTES)
        for (size in samples) {
            val header = StreamProtocol.encodeHeader(size)
            assertEquals(4, header.size)
            assertEquals(size, StreamProtocol.decodeHeader(header))
        }
        // 0x00010203 = 66051
        assertArrayEquals(
            byteArrayOf(0x00, 0x01, 0x02, 0x03),
            StreamProtocol.encodeHeader(66_051),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `encode rejects frame exceeding 5 MB`() {
        StreamProtocol.encodeHeader(StreamProtocol.MAX_FRAME_SIZE_BYTES + 1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `decode rejects header exceeding 5 MB`() {
        val oversize = byteArrayOf(0x00, 0x50, 0x00, 0x01) // 5,242,881 bytes
        StreamProtocol.decodeHeader(oversize)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `encode rejects negative length`() {
        StreamProtocol.encodeHeader(-1)
    }

    @Test
    fun `isValidFrameSize enforces bounds`() {
        assertFalse(StreamProtocol.isValidFrameSize(0))
        assertFalse(StreamProtocol.isValidFrameSize(-5))
        assertTrue(StreamProtocol.isValidFrameSize(1))
        assertTrue(StreamProtocol.isValidFrameSize(StreamProtocol.MAX_FRAME_SIZE_BYTES))
        assertFalse(StreamProtocol.isValidFrameSize(StreamProtocol.MAX_FRAME_SIZE_BYTES + 1))
    }

    @Test
    fun `writeHeartbeat writes exactly four zero bytes`() {
        val out = ByteArrayOutputStream()
        StreamProtocol.writeHeartbeat(out)
        assertArrayEquals(byteArrayOf(0, 0, 0, 0), out.toByteArray())
    }

    @Test
    fun `writeFrame writes big endian length followed by payload`() {
        val payload = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x11)
        val out = ByteArrayOutputStream()
        StreamProtocol.writeFrame(out, payload)

        val bytes = out.toByteArray()
        assertEquals(4 + payload.size, bytes.size)
        val header = bytes.copyOfRange(0, 4)
        val body = bytes.copyOfRange(4, bytes.size)
        assertEquals(payload.size, StreamProtocol.decodeHeader(header))
        assertArrayEquals(payload, body)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `writeFrame rejects empty payload`() {
        StreamProtocol.writeFrame(ByteArrayOutputStream(), ByteArray(0))
    }
}
