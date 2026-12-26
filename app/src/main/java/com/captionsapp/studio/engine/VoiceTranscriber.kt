package com.captionsapp.studio.engine

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.captionsapp.studio.model.TimedWord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipInputStream
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

// 100% On-Device Offline English Speech-to-Text Engine (Vosk 0.3.75 + Native Android MediaCodec):
// - Extracts and resamples audio from ANY video file OR separate audio file to 16kHz 16-bit mono PCM.
// - Downloads the compact (~40 MB) official English Vosk model once and runs fully offline thereafter.
// - Supports Script Lock alignment (mapping detected word timestamps onto a user-edited clean script).
object VoiceTranscriber {

    private const val MODEL_FOLDER_NAME = "vosk-model-small-en-us-0.15"
    private const val MODEL_DOWNLOAD_URL =
        "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"
    private const val TARGET_SAMPLE_RATE = 16_000

    fun getModelDir(context: Context): File {
        return File(File(context.filesDir, "vosk_models"), MODEL_FOLDER_NAME)
    }

    fun isModelReady(context: Context): Boolean {
        val dir = getModelDir(context)
        return dir.isDirectory &&
            File(dir, "am/final.mdl").exists() &&
            File(dir, "conf/model.conf").exists()
    }

    // One-time download (~40 MB) + safe extraction of official offline English Vosk model.
    suspend fun ensureModelDownloaded(
        context: Context,
        onProgress: (Float, String) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val targetDir = getModelDir(context)
        if (isModelReady(context)) {
            onProgress(1f, "Offline English AI ready")
            return@withContext targetDir
        }

        val modelsRoot = File(context.filesDir, "vosk_models").apply { mkdirs() }
        val tempZip = File(modelsRoot, "$MODEL_FOLDER_NAME.zip.tmp")
        if (tempZip.exists()) tempZip.delete()
        if (targetDir.exists()) targetDir.deleteRecursively()

        try {
            onProgress(0.02f, "Downloading offline English AI (~40 MB)…")
            val conn = (URL(MODEL_DOWNLOAD_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "CaptionsAPP-Android")
            }

            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("Download failed (HTTP $code)")
                }
                val totalBytes = conn.contentLengthLong.takeIf { it > 0L } ?: 41_200_000L
                var downloaded = 0L

                BufferedInputStream(conn.inputStream, 32768).use { input ->
                    FileOutputStream(tempZip).use { output ->
                        val buf = ByteArray(16384)
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            output.write(buf, 0, n)
                            downloaded += n
                            val dlPct = (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                            val mb = downloaded / (1024f * 1024f)
                            onProgress(dlPct * 0.80f, "Downloading AI (${"%.1f".format(mb)} MB)…")
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }

            onProgress(0.84f, "Unpacking offline English model…")
            val canonicalRoot = modelsRoot.canonicalPath + File.separator
            ZipInputStream(BufferedInputStream(tempZip.inputStream(), 32768)).use { zis ->
                val buf = ByteArray(16384)
                while (true) {
                    coroutineContext.ensureActive()
                    val entry = zis.nextEntry ?: break
                    val outFile = File(modelsRoot, entry.name)
                    val canonicalDest = outFile.canonicalPath
                    if (!canonicalDest.startsWith(canonicalRoot)) {
                        throw SecurityException("Invalid zip entry path: ${entry.name}")
                    }
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { fos ->
                            while (true) {
                                val r = zis.read(buf)
                                if (r < 0) break
                                fos.write(buf, 0, r)
                            }
                        }
                    }
                    zis.closeEntry()
                }
            }

            if (!isModelReady(context)) {
                throw IllegalStateException("Model unpacked but required files are missing.")
            }
            onProgress(1f, "Offline English AI ready!")
            targetDir
        } finally {
            if (tempZip.exists()) tempZip.delete()
        }
    }

    data class TranscriptionResult(
        val words: List<TimedWord>,
        val transcriptText: String,
        val audioDurationMs: Long
    )

    // Transcribes any audio OR video URI (mp3, wav, m4a, mp4, mov, etc.) offline with word timestamps.
    suspend fun transcribeMediaUri(
        context: Context,
        uri: Uri,
        onProgress: (Float, String) -> Unit
    ): TranscriptionResult = withContext(Dispatchers.IO) {
        val modelDir = ensureModelDownloaded(context) { p, msg ->
            onProgress(p * 0.35f, msg)
        }

        onProgress(0.38f, "Loading offline speech engine…")
        try {
            LibVosk.setLogLevel(LogLevel.WARNINGS)
        } catch (_: Throwable) {
        }

        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var model: Model? = null
        var recognizer: Recognizer? = null

        try {
            extractor.setDataSource(context, uri, null)
            var audioTrackIdx = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIdx = i
                    audioFormat = fmt
                    break
                }
            }

            if (audioTrackIdx < 0 || audioFormat == null) {
                throw IllegalStateException("No audio track found in the selected file.")
            }

            extractor.selectTrack(audioTrackIdx)
            val mime = audioFormat.getString(MediaFormat.KEY_MIME) ?: ""
            var srcSampleRate = audioFormat.getIntegerOrDefault(MediaFormat.KEY_SAMPLE_RATE, 44_100)
            var srcChannels = audioFormat.getIntegerOrDefault(MediaFormat.KEY_CHANNEL_COUNT, 1)
            val totalDurUs = audioFormat.getLongOrDefault(MediaFormat.KEY_DURATION, 0L)

            model = Model(modelDir.absolutePath)
            recognizer = Recognizer(model, TARGET_SAMPLE_RATE.toFloat()).apply {
                setWords(true)
            }

            val collectedWords = mutableListOf<TimedWord>()
            val resampler = StreamingPcmResampler(srcSampleRate, srcChannels, TARGET_SAMPLE_RATE)
            var lastReportedPct = 0.40f
            var maxSeenPtsUs = 0L

            fun ingestVoskJson(rawJson: String) {
                if (rawJson.isBlank()) return
                val obj = try {
                    JSONObject(rawJson)
                } catch (_: Throwable) {
                    return
                }
                val arr = obj.optJSONArray("result") ?: return
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val wordText = item.optString("word", "").trim()
                    if (wordText.isEmpty()) continue
                    val startMs = (item.optDouble("start", 0.0) * 1000.0).roundToLong().coerceAtLeast(0L)
                    val endMs = (item.optDouble("end", startMs / 1000.0 + 0.12) * 1000.0)
                        .roundToLong()
                        .coerceAtLeast(startMs + 60L)
                    collectedWords.add(
                        TimedWord(
                            index = collectedWords.size,
                            text = wordText,
                            startMs = startMs,
                            endMs = endMs
                        )
                    )
                }
            }

            fun feedPcm16MonoBytes(pcmBytes: ByteArray, len: Int) {
                if (len <= 0) return
                val rec = recognizer ?: return
                if (rec.acceptWaveForm(pcmBytes, len)) {
                    ingestVoskJson(rec.result)
                }
            }

            onProgress(0.42f, "Transcribing speech offline…")

            if (mime == MediaFormat.MIMETYPE_AUDIO_RAW) {
                // Direct raw PCM (e.g. uncompressed WAV) — no MediaCodec needed
                val rawBuf = ByteBuffer.allocate(32768).order(ByteOrder.LITTLE_ENDIAN)
                while (true) {
                    coroutineContext.ensureActive()
                    rawBuf.clear()
                    val sampleSize = extractor.readSampleData(rawBuf, 0)
                    if (sampleSize < 0) break
                    val ptsUs = extractor.sampleTime
                    if (ptsUs > maxSeenPtsUs) maxSeenPtsUs = ptsUs
                    rawBuf.limit(sampleSize)
                    val outBytes = resampler.process(rawBuf, sampleSize)
                    feedPcm16MonoBytes(outBytes, outBytes.size)
                    extractor.advance()

                    if (totalDurUs > 0L && ptsUs > 0L) {
                        val p = 0.42f + (ptsUs.toFloat() / totalDurUs.toFloat()).coerceIn(0f, 1f) * 0.54f
                        if (p - lastReportedPct >= 0.03f) {
                            lastReportedPct = p
                            onProgress(p, "Transcribing (${((ptsUs * 100L) / totalDurUs).coerceIn(0L, 100L)}%)…")
                        }
                    }
                }
            } else {
                // Compressed audio (AAC / MP3 / Opus / Vorbis / FLAC / inside MP4/MOV/MKV)
                codec = MediaCodec.createDecoderByType(mime).apply {
                    configure(audioFormat, null, null, 0)
                    start()
                }
                val bufferInfo = MediaCodec.BufferInfo()
                var sawInputEos = false
                var sawOutputEos = false

                while (!sawOutputEos) {
                    coroutineContext.ensureActive()

                    if (!sawInputEos) {
                        val inIdx = codec.dequeueInputBuffer(10_000L)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)
                            if (inBuf != null) {
                                val size = extractor.readSampleData(inBuf, 0)
                                if (size < 0) {
                                    codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    sawInputEos = true
                                } else {
                                    val ptsUs = extractor.sampleTime.coerceAtLeast(0L)
                                    if (ptsUs > maxSeenPtsUs) maxSeenPtsUs = ptsUs
                                    codec.queueInputBuffer(inIdx, 0, size, ptsUs, 0)
                                    extractor.advance()
                                }
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val newFmt = codec.outputFormat
                            srcSampleRate = newFmt.getIntegerOrDefault(MediaFormat.KEY_SAMPLE_RATE, srcSampleRate)
                            srcChannels = newFmt.getIntegerOrDefault(MediaFormat.KEY_CHANNEL_COUNT, srcChannels)
                            resampler.updateInputFormat(srcSampleRate, srcChannels)
                        }

                        outIdx >= 0 -> {
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null && bufferInfo.size > 0) {
                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                val converted = resampler.process(outBuf, bufferInfo.size)
                                feedPcm16MonoBytes(converted, converted.size)
                            }
                            if (bufferInfo.presentationTimeUs > maxSeenPtsUs) {
                                maxSeenPtsUs = bufferInfo.presentationTimeUs
                            }
                            val isEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                            codec.releaseOutputBuffer(outIdx, false)
                            if (isEos) sawOutputEos = true

                            if (totalDurUs > 0L && bufferInfo.presentationTimeUs > 0L) {
                                val frac = (bufferInfo.presentationTimeUs.toFloat() / totalDurUs.toFloat()).coerceIn(0f, 1f)
                                val p = 0.42f + frac * 0.54f
                                if (p - lastReportedPct >= 0.03f) {
                                    lastReportedPct = p
                                    onProgress(p, "Transcribing (${(frac * 100).roundToInt()}%)…")
                                }
                            }
                        }
                    }
                }
            }

            onProgress(0.98f, "Finalizing word timestamps…")
            ingestVoskJson(recognizer.finalResult)

            val resolvedDurMs = max(
                totalDurUs / 1000L,
                max(maxSeenPtsUs / 1000L, collectedWords.lastOrNull()?.endMs ?: 0L)
            )
            val transcript = collectedWords.joinToString(" ") { it.text }
            onProgress(1f, "Detected ${collectedWords.size} spoken words")
            TranscriptionResult(collectedWords, transcript, resolvedDurMs)
        } finally {
            try {
                recognizer?.close()
            } catch (_: Throwable) {
            }
            try {
                model?.close()
            } catch (_: Throwable) {
            }
            try {
                codec?.stop()
                codec?.release()
            } catch (_: Throwable) {
            }
            try {
                extractor.release()
            } catch (_: Throwable) {
            }
        }
    }

    // Script Lock Aligner:
    // Maps exact Vosk spoken timestamps onto the user's clean edited script tokens (preserving punctuation,
    // *pink*, and _italic_ markers) using LCS anchor matching + smooth monotonic interpolation between anchors.
    fun alignScriptToTimedWords(
        scriptText: String,
        detectedWords: List<TimedWord>,
        fallbackDurationMs: Long
    ): List<TimedWord> {
        val rawTokens = scriptText.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (rawTokens.isEmpty()) return emptyList()
        if (detectedWords.isEmpty()) return emptyList()

        fun normalizeWord(raw: String): String {
            return raw.trim('*', '_', '"', '\'', '.', ',', '!', '?', ';', ':', '(', ')')
                .lowercase()
                .replace(Regex("[^a-z0-9']"), "")
        }

        val scriptNorm = rawTokens.map { normalizeWord(it) }
        val detNorm = detectedWords.map { normalizeWord(it.text) }

        val n = scriptNorm.size
        val m = detNorm.size

        // Dynamic programming LCS table to find exact/fuzzy matching word anchors in order
        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) {
            for (j in m - 1 downTo 0) {
                dp[i][j] = if (wordsRoughlyMatch(scriptNorm[i], detNorm[j])) {
                    1 + dp[i + 1][j + 1]
                } else {
                    max(dp[i + 1][j], dp[i][j + 1])
                }
            }
        }

        val anchorScriptToDet = IntArray(n) { -1 }
        var i = 0
        var j = 0
        while (i < n && j < m) {
            if (wordsRoughlyMatch(scriptNorm[i], detNorm[j]) && dp[i][j] == 1 + dp[i + 1][j + 1]) {
                anchorScriptToDet[i] = j
                i += 1
                j += 1
            } else if (dp[i + 1][j] >= dp[i][j + 1]) {
                i += 1
            } else {
                j += 1
            }
        }

        val totalStartMs = detectedWords.first().startMs
        val totalEndMs = max(detectedWords.last().endMs, max(totalStartMs + 300L, fallbackDurationMs))

        val outStarts = LongArray(n)
        val outEnds = LongArray(n)

        // Fill anchored words first
        val anchorIndices = mutableListOf<Int>()
        for (k in 0 until n) {
            val dIdx = anchorScriptToDet[k]
            if (dIdx >= 0) {
                outStarts[k] = detectedWords[dIdx].startMs
                outEnds[k] = detectedWords[dIdx].endMs
                anchorIndices.add(k)
            }
        }

        if (anchorIndices.isEmpty()) {
            // Fallback proportional distribution across detected speech span
            val span = max(300L, detectedWords.last().endMs - totalStartMs)
            val step = span.toDouble() / n.toDouble()
            return rawTokens.mapIndexed { idx, tok ->
                val s = totalStartMs + (idx * step).roundToLong()
                val e = totalStartMs + ((idx + 1) * step).roundToLong()
                TimedWord(idx, tok, s, max(s + 60L, e))
            }
        }

        // Interpolate unanchored spans smoothly between consecutive anchors (weighted by character length)
        fun fillSpan(fromIdx: Int, toIdxExclusive: Int, windowStartMs: Long, windowEndMs: Long) {
            val count = toIdxExclusive - fromIdx
            if (count <= 0) return
            val safeEnd = max(windowStartMs + count * 60L, windowEndMs)
            val weights = (fromIdx until toIdxExclusive).map { max(2, scriptNorm[it].length).toDouble() }
            val weightSum = weights.sum().coerceAtLeast(1.0)
            var cursor = windowStartMs.toDouble()
            val span = (safeEnd - windowStartMs).toDouble()
            for (offset in 0 until count) {
                val idx = fromIdx + offset
                val wDur = (weights[offset] / weightSum) * span
                val s = cursor.roundToLong()
                val e = (cursor + wDur).roundToLong()
                outStarts[idx] = s
                outEnds[idx] = max(s + 60L, e)
                cursor += wDur
            }
        }

        val firstAnchor = anchorIndices.first()
        if (firstAnchor > 0) {
            val firstDetIdx = anchorScriptToDet[firstAnchor]
            val startBound = if (firstDetIdx > 0) detectedWords.first().startMs else max(0L, outStarts[firstAnchor] - firstAnchor * 240L)
            fillSpan(0, firstAnchor, startBound, outStarts[firstAnchor])
        }

        for (a in 0 until anchorIndices.lastIndex) {
            val left = anchorIndices[a]
            val right = anchorIndices[a + 1]
            if (right - left > 1) {
                fillSpan(left + 1, right, outEnds[left], outStarts[right])
            }
        }

        val lastAnchor = anchorIndices.last()
        if (lastAnchor < n - 1) {
            val endBound = max(outEnds[lastAnchor] + (n - 1 - lastAnchor) * 240L, detectedWords.last().endMs)
            fillSpan(lastAnchor + 1, n, outEnds[lastAnchor], min(totalEndMs, endBound))
        }

        return rawTokens.mapIndexed { idx, tok ->
            TimedWord(
                index = idx,
                text = tok,
                startMs = outStarts[idx].coerceAtLeast(0L),
                endMs = max(outStarts[idx] + 60L, outEnds[idx])
            )
        }
    }

    private fun wordsRoughlyMatch(a: String, b: String): Boolean {
        if (a.isEmpty() || b.isEmpty()) return false
        if (a == b) return true
        if (a.length >= 4 && b.length >= 4 && (a.startsWith(b) || b.startsWith(a))) return true
        return false
    }

    private fun MediaFormat.getIntegerOrDefault(key: String, default: Int): Int {
        return if (containsKey(key)) getInteger(key) else default
    }

    private fun MediaFormat.getLongOrDefault(key: String, default: Long): Long {
        return if (containsKey(key)) getLong(key) else default
    }

    // Streaming multi-channel PCM-16 -> 16kHz Mono PCM-16 linear resampler (keeps fractional phase across buffers)
    private class StreamingPcmResampler(
        private var srcRate: Int,
        private var srcChannels: Int,
        private val dstRate: Int
    ) {
        private var step: Double = srcRate.toDouble() / dstRate.toDouble()
        private var phase: Double = 0.0

        fun updateInputFormat(newRate: Int, newChannels: Int) {
            srcRate = max(8000, newRate)
            srcChannels = max(1, newChannels)
            step = srcRate.toDouble() / dstRate.toDouble()
        }

        fun process(input: ByteBuffer, byteCount: Int): ByteArray {
            val ch = max(1, srcChannels)
            val bytesPerFrame = ch * 2
            val frameCount = byteCount / bytesPerFrame
            if (frameCount <= 0) return ByteArray(0)

            val dup = input.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            val mono = ShortArray(frameCount)
            for (f in 0 until frameCount) {
                var sum = 0
                for (c in 0 until ch) {
                    sum += dup.short.toInt()
                }
                mono[f] = (sum / ch).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }

            if (srcRate == dstRate) {
                val out = ByteArray(frameCount * 2)
                var bp = 0
                for (s in mono) {
                    val v = s.toInt()
                    out[bp++] = (v and 0xFF).toByte()
                    out[bp++] = ((v shr 8) and 0xFF).toByte()
                }
                return out
            }

            val estOutFrames = ((frameCount - phase) / step).toInt().coerceAtLeast(0) + 2
            val out = ByteArray(estOutFrames * 2)
            var outFrames = 0
            var pos = phase

            while (pos < frameCount - 1) {
                val idx = pos.toInt()
                val frac = (pos - idx).toFloat()
                val s0 = mono[idx].toFloat()
                val s1 = mono[idx + 1].toFloat()
                val interp = (s0 + (s1 - s0) * frac).roundToInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                val bp = outFrames * 2
                if (bp + 1 < out.size) {
                    out[bp] = (interp and 0xFF).toByte()
                    out[bp + 1] = ((interp shr 8) and 0xFF).toByte()
                    outFrames += 1
                }
                pos += step
            }

            phase = (pos - (frameCount - 1)).coerceAtLeast(0.0)
            return if (outFrames * 2 == out.size) out else out.copyOf(outFrames * 2)
        }
    }
}
