package com.example.network

import java.io.IOException
import java.io.OutputStream

/**
 * Protocolo binario compartido entre VisorLAN (Android) y el servidor Python en PC.
 *
 * Estructura de cada mensaje TCP (sin JSON ni Base64):
 * - Cabecera fija: 4 bytes, entero sin signo de 32 bits en big-endian (`>I` en Python).
 * - Si longitud == 0: mensaje HEARTBEAT (0 bytes de carga útil). El servidor Python
 *   lo reconoce, actualiza la actividad del cliente y lo descarta sin decodificar.
 * - Si 1 <= longitud <= 5 242 880 (5 MB): fotograma JPEG exacto de `longitud` bytes.
 * - Si longitud > 5 242 880: cabecera inválida (rechazada en origen y cerrada en servidor).
 */
object StreamProtocol {
    const val HEADER_SIZE_BYTES = 4
    const val MAX_FRAME_SIZE_BYTES = 5 * 1024 * 1024 // 5 MB (5,242,880 bytes)
    const val HEARTBEAT_INTERVAL_MS = 3_000L

    /**
     * Cabecera de heartbeat: 4 bytes en cero (`0x00000000`).
     */
    private val HEARTBEAT_HEADER = byteArrayOf(0, 0, 0, 0)

    /**
     * Codifica la longitud del mensaje como entero sin signo de 32 bits en big-endian.
     *
     * @throws IllegalArgumentException si la longitud es negativa o excede [MAX_FRAME_SIZE_BYTES].
     */
    fun encodeHeader(length: Int): ByteArray {
        require(length >= 0) { "La longitud del mensaje no puede ser negativa: $length" }
        require(length <= MAX_FRAME_SIZE_BYTES) {
            "El fotograma excede el tamaño máximo permitido de $MAX_FRAME_SIZE_BYTES bytes: $length"
        }
        return byteArrayOf(
            ((length ushr 24) and 0xFF).toByte(),
            ((length ushr 16) and 0xFF).toByte(),
            ((length ushr 8) and 0xFF).toByte(),
            (length and 0xFF).toByte(),
        )
    }

    /**
     * Decodifica una cabecera de 4 bytes big-endian y valida sus límites.
     * Devuelve `0` para mensajes heartbeat o `1..MAX_FRAME_SIZE_BYTES` para JPEG válidos.
     *
     * @throws IllegalArgumentException si el tamaño de cabecera o el valor excede los límites.
     */
    fun decodeHeader(header: ByteArray): Int {
        require(header.size == HEADER_SIZE_BYTES) {
            "La cabecera debe medir exactamente $HEADER_SIZE_BYTES bytes (recibido: ${header.size})"
        }
        val unsignedLength =
            ((header[0].toLong() and 0xFFL) shl 24) or
                ((header[1].toLong() and 0xFFL) shl 16) or
                ((header[2].toLong() and 0xFFL) shl 8) or
                (header[3].toLong() and 0xFFL)

        require(unsignedLength <= MAX_FRAME_SIZE_BYTES.toLong()) {
            "Longitud declarada inválida ($unsignedLength bytes > máximo $MAX_FRAME_SIZE_BYTES)"
        }
        return unsignedLength.toInt()
    }

    /**
     * Valida que los bytes de un fotograma JPEG estén dentro de los límites permitidos.
     */
    fun isValidFrameSize(byteCount: Int): Boolean =
        byteCount in 1..MAX_FRAME_SIZE_BYTES

    /**
     * Escribe de forma completa un mensaje heartbeat (`0x00000000`) y fuerza flush.
     */
    @Throws(IOException::class)
    fun writeHeartbeat(outputStream: OutputStream) {
        outputStream.write(HEARTBEAT_HEADER)
        outputStream.flush()
    }

    /**
     * Escribe de forma completa `[4 bytes BE longitud][bytes JPEG]` y fuerza flush.
     *
     * @throws IllegalArgumentException si el fotograma está vacío o supera los 5 MB.
     */
    @Throws(IOException::class)
    fun writeFrame(outputStream: OutputStream, jpegBytes: ByteArray) {
        require(jpegBytes.isNotEmpty()) { "No se puede enviar un fotograma vacío." }
        require(jpegBytes.size <= MAX_FRAME_SIZE_BYTES) {
            "Fotograma de ${jpegBytes.size} bytes supera el límite de 5 MB."
        }
        val header = encodeHeader(jpegBytes.size)
        outputStream.write(header)
        outputStream.write(jpegBytes)
        outputStream.flush()
    }
}
