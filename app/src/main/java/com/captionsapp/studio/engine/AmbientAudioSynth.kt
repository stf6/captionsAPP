package com.captionsapp.studio.engine

import android.content.Context
import com.captionsapp.studio.model.AmbientPreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

// Fast 48kHz Stereo Procedural Meditative & Binaural Audio Synthesizer.
// Uses a 4096-entry sine lookup table so generating 30s of lush stereo audio takes ~50ms.
object AmbientAudioSynth {

    private const val SAMPLE_RATE = 48_000
    private const val CHANNELS = 2
    private const val LUT_SIZE = 4096
    private const val LUT_MASK = LUT_SIZE - 1

    private val sinLut: FloatArray = FloatArray(LUT_SIZE) { i ->
        sin(2.0 * PI * i / LUT_SIZE).toFloat()
    }

    private fun fastSin(phaseTurns: Double): Float {
        val norm = phaseTurns - kotlin.math.floor(phaseTurns)
        val scaled = norm * LUT_SIZE
        val idx = scaled.toInt() and LUT_MASK
        val next = (idx + 1) and LUT_MASK
        val frac = (scaled - idx).toFloat()
        return sinLut[idx] + (sinLut[next] - sinLut[idx]) * frac
    }

    // Generates a cached 16s seamless loopable WAV for instant live preview & Test Audio auditioning.
    suspend fun getOrGeneratePreviewLoopWav(context: Context, preset: AmbientPreset): File? =
        withContext(Dispatchers.IO) {
            if (preset == AmbientPreset.NONE || preset == AmbientPreset.CUSTOM) return@withContext null
            val dir = File(context.cacheDir, "ambient_preview").apply { mkdirs() }
            val file = File(dir, "preview_${preset.name.lowercase()}_v1.wav")
            if (file.exists() && file.length() > 4096) return@withContext file

            writeSynthWav(
                outFile = file,
                preset = preset,
                durationMs = 16_000L,
                volumeLinear = 0.85f, // Live ExoPlayer scales actual user volume dynamically
                fadeEdges = false,
                seamlessLoopCrossfade = true
            )
            file
        }

    // Generates an exact-duration WAV with final volume & smooth fade-in/out baked cleanly for MP4 export.
    suspend fun generateExportWav(
        context: Context,
        preset: AmbientPreset,
        durationMs: Long,
        volumePercent: Float,
        fadeEdges: Boolean
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "ambient_${System.currentTimeMillis()}.wav")
        if (file.exists()) file.delete()

        val vol = (volumePercent / 100f).coerceIn(0.02f, 1.0f)
        writeSynthWav(
            outFile = file,
            preset = preset,
            durationMs = max(1000L, durationMs),
            volumeLinear = vol,
            fadeEdges = fadeEdges,
            seamlessLoopCrossfade = false
        )
        file
    }

    private fun writeSynthWav(
        outFile: File,
        preset: AmbientPreset,
        durationMs: Long,
        volumeLinear: Float,
        fadeEdges: Boolean,
        seamlessLoopCrossfade: Boolean
    ) {
        val totalFrames = ((durationMs.toDouble() / 1000.0) * SAMPLE_RATE).toInt().coerceAtLeast(SAMPLE_RATE)
        val dataBytes = totalFrames * CHANNELS * 2
        val sr = SAMPLE_RATE.toDouble()

        val fadeInFrames = if (fadeEdges) min(totalFrames / 4, (SAMPLE_RATE * 1.4).toInt()) else 0
        val fadeOutFrames = if (fadeEdges) min(totalFrames / 3, (SAMPLE_RATE * 1.8).toInt()) else 0
        val loopFadeFrames = if (seamlessLoopCrossfade) min(totalFrames / 6, (SAMPLE_RATE * 0.45).toInt()) else 0

        // Pink noise filter state (Paul Kellet) for PINK_RAIN
        var b0L = 0.0; var b1L = 0.0; var b2L = 0.0; var b3L = 0.0; var b4L = 0.0; var b5L = 0.0; var b6L = 0.0
        var b0R = 0.0; var b1R = 0.0; var b2R = 0.0; var b3R = 0.0; var b4R = 0.0; var b5R = 0.0; var b6R = 0.0
        val rng = Random(432108)

        // Bowl strike pitches (432Hz sacred harmonic series)
        val bowlNotes = doubleArrayOf(432.0, 528.0, 648.0, 324.0, 576.0, 864.0)
        val strikeIntervalFrames = (SAMPLE_RATE * 3.2).toInt()

        BufferedOutputStream(FileOutputStream(outFile), 65536).use { out ->
            writeWavHeader(out, dataBytes, SAMPLE_RATE, CHANNELS, 16)

            val chunkFrames = 4096
            val byteBuf = ByteArray(chunkFrames * CHANNELS * 2)
            var frame = 0

            while (frame < totalFrames) {
                val n = min(chunkFrames, totalFrames - frame)
                var bp = 0

                for (i in 0 until n) {
                    val idx = frame + i
                    val t = idx / sr
                    var left: Float
                    var right: Float

                    when (preset) {
                        AmbientPreset.PAD_432 -> {
                            // Warm 432Hz harmonic chord pad (A2=108, E3=162, A3=216, C#4=272.1, E4=324) with slow breath LFO
                            val lfo1 = 0.72f + 0.28f * fastSin(t * 0.12)
                            val lfo2 = 0.75f + 0.25f * fastSin(t * 0.08 + 0.25)
                            val sub = fastSin(t * 108.0) * 0.34f
                            val lMid = fastSin(t * 216.0) * 0.24f + fastSin(t * 323.6) * 0.14f + fastSin(t * 432.0) * 0.12f
                            val rMid = fastSin(t * 216.4) * 0.24f + fastSin(t * 324.2) * 0.14f + fastSin(t * 431.6) * 0.12f
                            val airL = fastSin(t * 540.0) * 0.06f * lfo2
                            val airR = fastSin(t * 540.6) * 0.06f * lfo1
                            left = (sub + lMid * lfo1 + airL) * 0.85f
                            right = (sub + rMid * lfo2 + airR) * 0.85f
                        }

                        AmbientPreset.THETA_6HZ -> {
                            // True Stereo Theta 6Hz Binaural Drone: 136.1Hz (Om) left, 142.1Hz right -> 6.0Hz difference
                            val breath = 0.78f + 0.22f * fastSin(t * 0.10)
                            val carrierL = fastSin(t * 136.1) * 0.42f + fastSin(t * 272.2) * 0.14f
                            val carrierR = fastSin(t * 142.1) * 0.42f + fastSin(t * 278.2) * 0.14f
                            val warmBed = fastSin(t * 68.05) * 0.22f * breath
                            left = (carrierL * breath + warmBed) * 0.88f
                            right = (carrierR * breath + warmBed) * 0.88f
                        }

                        AmbientPreset.ALPHA_10HZ -> {
                            // Stereo Alpha 10Hz Relaxed Focus: 174Hz left, 184Hz right -> 10.0Hz difference
                            val breath = 0.80f + 0.20f * fastSin(t * 0.14)
                            val cL = fastSin(t * 174.0) * 0.38f + fastSin(t * 348.0) * 0.14f
                            val cR = fastSin(t * 184.0) * 0.38f + fastSin(t * 358.0) * 0.14f
                            val pad = fastSin(t * 87.0) * 0.20f * breath
                            left = (cL * breath + pad) * 0.86f
                            right = (cR * breath + pad) * 0.86f
                        }

                        AmbientPreset.CRYSTAL_BOWLS -> {
                            val strikeNum = idx / strikeIntervalFrames
                            val localSec = (idx % strikeIntervalFrames) / sr
                            val f0 = bowlNotes[strikeNum % bowlNotes.size]
                            val attack = min(1.0, localSec / 0.045)
                            val env = (attack * exp(-localSec * 0.78)).toFloat()
                            val shimmer = 0.85f + 0.15f * fastSin(t * 3.1)
                            val toneL = (fastSin(t * f0) * 0.48f + fastSin(t * f0 * 2.003) * 0.20f + fastSin(t * f0 * 2.997) * 0.08f) * env * shimmer
                            val toneR = (fastSin(t * (f0 * 1.0015)) * 0.48f + fastSin(t * f0 * 1.997) * 0.20f + fastSin(t * f0 * 3.004) * 0.08f) * env * shimmer
                            // Gentle underlying harmonic drone so there is never dead silence between strikes
                            val bed = fastSin(t * 108.0) * 0.16f + fastSin(t * 216.0) * 0.08f
                            left = (toneL + bed) * 0.85f
                            right = (toneR + bed) * 0.85f
                        }

                        AmbientPreset.PINK_RAIN -> {
                            val wL = rng.nextDouble() * 2.0 - 1.0
                            b0L = 0.99886 * b0L + wL * 0.0555179
                            b1L = 0.99332 * b1L + wL * 0.0750759
                            b2L = 0.96900 * b2L + wL * 0.1538520
                            b3L = 0.86650 * b3L + wL * 0.3104856
                            b4L = 0.55000 * b4L + wL * 0.5329522
                            b5L = -0.7616 * b5L - wL * 0.0168980
                            val pinkL = ((b0L + b1L + b2L + b3L + b4L + b5L + b6L + wL * 0.5362) * 0.055).toFloat()
                            b6L = wL * 0.115926

                            val wR = rng.nextDouble() * 2.0 - 1.0
                            b0R = 0.99886 * b0R + wR * 0.0555179
                            b1R = 0.99332 * b1R + wR * 0.0750759
                            b2R = 0.96900 * b2R + wR * 0.1538520
                            b3R = 0.86650 * b3R + wR * 0.3104856
                            b4R = 0.55000 * b4R + wR * 0.5329522
                            b5R = -0.7616 * b5R - wR * 0.0168980
                            val pinkR = ((b0R + b1R + b2R + b3R + b4R + b5R + b6R + wR * 0.5362) * 0.055).toFloat()
                            b6R = wR * 0.115926

                            val rainSwirl = 0.82f + 0.18f * fastSin(t * 0.18)
                            val drone = fastSin(t * 108.0) * 0.18f + fastSin(t * 216.0) * 0.09f
                            left = (pinkL * rainSwirl + drone) * 0.88f
                            right = (pinkR * rainSwirl + drone) * 0.88f
                        }

                        AmbientPreset.NONE, AmbientPreset.CUSTOM -> {
                            left = 0f
                            right = 0f
                        }
                    }

                    // Apply smooth edge fades (or micro loop-boundary taper)
                    var gain = volumeLinear
                    if (fadeInFrames > 0 && idx < fadeInFrames) {
                        gain *= idx.toFloat() / fadeInFrames.toFloat()
                    }
                    if (fadeOutFrames > 0 && idx > totalFrames - fadeOutFrames) {
                        gain *= max(0f, (totalFrames - idx).toFloat() / fadeOutFrames.toFloat())
                    }
                    if (loopFadeFrames > 0) {
                        if (idx < loopFadeFrames) gain *= idx.toFloat() / loopFadeFrames.toFloat()
                        else if (idx > totalFrames - loopFadeFrames) gain *= max(0f, (totalFrames - idx).toFloat() / loopFadeFrames.toFloat())
                    }

                    val sL = (left * gain * 32767f).toInt().coerceIn(-32768, 32767)
                    val sR = (right * gain * 32767f).toInt().coerceIn(-32768, 32767)

                    byteBuf[bp++] = (sL and 0xFF).toByte()
                    byteBuf[bp++] = ((sL shr 8) and 0xFF).toByte()
                    byteBuf[bp++] = (sR and 0xFF).toByte()
                    byteBuf[bp++] = ((sR shr 8) and 0xFF).toByte()
                }

                out.write(byteBuf, 0, bp)
                frame += n
            }
        }
    }

    private fun writeWavHeader(
        out: BufferedOutputStream,
        dataBytes: Int,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int
    ) {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = channels * bitsPerSample / 8
        val riffChunkSize = 36 + dataBytes

        fun writeAscii(s: String) {
            for (ch in s) out.write(ch.code)
        }

        fun writeIntLE(v: Int) {
            out.write(v and 0xFF)
            out.write((v shr 8) and 0xFF)
            out.write((v shr 16) and 0xFF)
            out.write((v shr 24) and 0xFF)
        }

        fun writeShortLE(v: Int) {
            out.write(v and 0xFF)
            out.write((v shr 8) and 0xFF)
        }

        writeAscii("RIFF")
        writeIntLE(riffChunkSize)
        writeAscii("WAVE")
        writeAscii("fmt ")
        writeIntLE(16) // PCM fmt chunk size
        writeShortLE(1) // PCM format
        writeShortLE(channels)
        writeIntLE(sampleRate)
        writeIntLE(byteRate)
        writeShortLE(blockAlign)
        writeShortLE(bitsPerSample)
        writeAscii("data")
        writeIntLE(dataBytes)
    }
}
