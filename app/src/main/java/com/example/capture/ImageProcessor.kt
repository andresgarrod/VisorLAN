package com.example.capture

import android.graphics.Bitmap
import android.media.Image
import android.os.SystemClock
import com.example.data.StreamConfig
import com.example.network.EncodedFrame
import com.example.network.StreamProtocol
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

/**
 * Resultado del procesamiento de un fotograma capturado desde ImageReader.
 */
sealed interface FrameProcessResult {
    data class Ready(val frame: EncodedFrame) : FrameProcessResult
    data object SkippedByFps : FrameProcessResult
    data object TooLarge : FrameProcessResult
    data object Empty : FrameProcessResult
    data class Error(val cause: Throwable) : FrameProcessResult
}

/**
 * Procesador independiente de fotogramas RGBA_8888 -> Bitmap -> JPEG.
 *
 * Garantías:
 * - Respeta `rowStride` y `pixelStride` para evitar distorsiones de imagen.
 * - Mantiene la relación de aspecto original al escalar.
 * - Limita la frecuencia según el FPS configurado en vivo.
 * - Valida que el JPEG resultante no exceda los 5 MB (`StreamProtocol.MAX_FRAME_SIZE_BYTES`).
 * - Cierra siempre el [Image] recibido y libera Bitmaps temporales en `finally`.
 */
class ImageProcessor(
    private val clockMs: () -> Long = { SystemClock.elapsedRealtime() },
) {
    private var lastProcessedTimeMs: Long = 0L
    private var reusableBufferBitmap: Bitmap? = null
    private val outputStream = ByteArrayOutputStream(INITIAL_JPEG_BUFFER_BYTES)

    /**
     * Reinicia el control de ritmo (útil al iniciar o detener una sesión).
     */
    fun resetTiming() {
        lastProcessedTimeMs = 0L
    }

    /**
     * Procesa el fotograma [image] aplicando los ajustes vivos de [config].
     * Siempre cierra [image] antes de retornar.
     */
    fun process(image: Image, config: StreamConfig): FrameProcessResult {
        try {
            val nowMs = clockMs()
            val minIntervalMs = (1_000L / config.fps.fps.coerceAtLeast(1)).coerceAtLeast(1L)
            if (lastProcessedTimeMs != 0L && (nowMs - lastProcessedTimeMs) < minIntervalMs) {
                return FrameProcessResult.SkippedByFps
            }

            val planes = image.planes
            if (planes.isEmpty()) return FrameProcessResult.Empty
            val plane = planes[0]
            val buffer = plane.buffer ?: return FrameProcessResult.Empty
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val imgWidth = image.width
            val imgHeight = image.height
            if (imgWidth <= 0 || imgHeight <= 0 || pixelStride <= 0 || rowStride <= 0) {
                return FrameProcessResult.Empty
            }

            val rowPadding = (rowStride - pixelStride * imgWidth).coerceAtLeast(0)
            val paddedWidth = imgWidth + rowPadding / pixelStride

            val rawBitmap = obtainReusableBitmap(paddedWidth, imgHeight)
            buffer.rewind()
            rawBitmap.copyPixelsFromBuffer(buffer)

            var croppedBitmap: Bitmap? = null
            var scaledBitmap: Bitmap? = null
            return try {
                val contentBitmap = if (paddedWidth != imgWidth) {
                    croppedBitmap = Bitmap.createBitmap(rawBitmap, 0, 0, imgWidth, imgHeight)
                    croppedBitmap
                } else {
                    rawBitmap
                }

                val (targetW, targetH) = computeTargetDimensions(
                    sourceWidth = imgWidth,
                    sourceHeight = imgHeight,
                    targetWidth = config.resolution.widthPx,
                )

                val finalBitmap = if (contentBitmap.width != targetW || contentBitmap.height != targetH) {
                    scaledBitmap = Bitmap.createScaledBitmap(contentBitmap, targetW, targetH, true)
                    scaledBitmap
                } else {
                    contentBitmap
                }

                val clampedQuality = config.jpegQuality.coerceIn(
                    StreamConfig.MIN_JPEG_QUALITY,
                    StreamConfig.MAX_JPEG_QUALITY,
                )

                outputStream.reset()
                val compressed = finalBitmap.compress(Bitmap.CompressFormat.JPEG, clampedQuality, outputStream)
                if (!compressed) return FrameProcessResult.Empty

                val jpegBytes = outputStream.toByteArray()
                if (jpegBytes.isEmpty()) return FrameProcessResult.Empty
                if (!StreamProtocol.isValidFrameSize(jpegBytes.size)) {
                    return FrameProcessResult.TooLarge
                }

                lastProcessedTimeMs = nowMs
                FrameProcessResult.Ready(
                    EncodedFrame(
                        jpegBytes = jpegBytes,
                        width = targetW,
                        height = targetH,
                    )
                )
            } finally {
                if (scaledBitmap != null && scaledBitmap !== croppedBitmap && scaledBitmap !== rawBitmap) {
                    scaledBitmap.recycle()
                }
                if (croppedBitmap != null && croppedBitmap !== rawBitmap) {
                    croppedBitmap.recycle()
                }
            }
        } catch (error: Throwable) {
            return FrameProcessResult.Error(error)
        } finally {
            runCatching { image.close() }
        }
    }

    /**
     * Libera los recursos de memoria retenidos entre fotogramas.
     */
    fun release() {
        reusableBufferBitmap?.let { bitmap ->
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
        reusableBufferBitmap = null
        outputStream.reset()
        lastProcessedTimeMs = 0L
    }

    private fun obtainReusableBitmap(width: Int, height: Int): Bitmap {
        val current = reusableBufferBitmap
        if (current != null && !current.isRecycled && current.width == width && current.height == height) {
            return current
        }
        if (current != null && !current.isRecycled) {
            current.recycle()
        }
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            reusableBufferBitmap = it
        }
    }

    companion object {
        private const val INITIAL_JPEG_BUFFER_BYTES = 128 * 1024

        /**
         * Calcula dimensiones pares manteniendo la relación de aspecto real de la pantalla.
         * Nunca escala hacia arriba si la pantalla es más pequeña que [targetWidth].
         */
        fun computeTargetDimensions(
            sourceWidth: Int,
            sourceHeight: Int,
            targetWidth: Int,
        ): Pair<Int, Int> {
            require(sourceWidth > 0 && sourceHeight > 0 && targetWidth > 0) {
                "Las dimensiones deben ser positivas."
            }
            val effectiveWidth = minOf(sourceWidth, targetWidth)
            val aspectRatio = sourceHeight.toDouble() / sourceWidth.toDouble()
            val rawHeight = (effectiveWidth * aspectRatio).roundToInt()

            // Redondea a número par (mínimo 2 px) para compatibilidad óptima con compresión/display.
            val evenWidth = (effectiveWidth and 1.inv()).coerceAtLeast(2)
            val evenHeight = (rawHeight and 1.inv()).coerceAtLeast(2)
            return evenWidth to evenHeight
        }
    }
}
