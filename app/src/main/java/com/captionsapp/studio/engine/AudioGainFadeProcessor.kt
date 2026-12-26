package com.captionsapp.studio.engine

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min

// Lightweight Media3 BaseAudioProcessor applying volume scaling + optional smooth edge fade-in/out
// to custom imported background music tracks during MP4 export.
@OptIn(UnstableApi::class)
class AudioGainFadeProcessor(
    private val volumeLinear: Float,
    private val fadeEdges: Boolean,
    private val totalDurationMs: Long
) : BaseAudioProcessor() {

    private var sampleRateHz: Int = 48_000
    private var channelCount: Int = 2
    private var processedFrames: Long = 0L

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        sampleRateHz = max(8000, inputAudioFormat.sampleRate)
        channelCount = max(1, inputAudioFormat.channelCount)
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val outputBuffer = replaceOutputBuffer(remaining)
        val totalFrames = max(1L, (totalDurationMs * sampleRateHz) / 1000L)
        val fadeInFrames = if (fadeEdges) min(totalFrames / 4L, (sampleRateHz * 1.4f).toLong()) else 0L
        val fadeOutFrames = if (fadeEdges) min(totalFrames / 3L, (sampleRateHz * 1.8f).toLong()) else 0L

        val bytesPerFrame = channelCount * 2
        val frameCount = remaining / bytesPerFrame

        for (f in 0 until frameCount) {
            var gain = volumeLinear
            if (fadeInFrames > 0L && processedFrames < fadeInFrames) {
                gain *= processedFrames.toFloat() / fadeInFrames.toFloat()
            }
            if (fadeOutFrames > 0L && processedFrames > totalFrames - fadeOutFrames) {
                gain *= max(0f, (totalFrames - processedFrames).toFloat() / fadeOutFrames.toFloat())
            }

            for (ch in 0 until channelCount) {
                val sample = inputBuffer.short
                val scaled = (sample * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                outputBuffer.putShort(scaled.toShort())
            }
            processedFrames += 1L
        }

        // Copy any stray trailing bytes untouched
        while (inputBuffer.hasRemaining()) {
            outputBuffer.put(inputBuffer.get())
        }

        outputBuffer.flip()
    }

    override fun onReset() {
        processedFrames = 0L
    }
}
