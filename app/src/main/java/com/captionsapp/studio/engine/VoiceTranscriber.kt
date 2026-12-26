package com.captionsapp.studio.engine

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.captionsapp.studio.model.TimedWord
import dev.ffmpegkit.whisper.Whisper
import dev.ffmpegkit.whisper.WhisperConfig
import dev.ffmpegkit.whisper.WhisperModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

// 100% On-Device Offline Whisper Speech-to-Text Engine (whisper.cpp `ggml-base.en.bin`):
// - Zero profanity filter or NSFW censoring; handles slang, whispers, punctuation & capitalization naturally.
// - Decodes ANY audio OR video file (MP4, MOV, M4A, MP3, AAC, WAV, Opus) to 16kHz mono PCM WAV natively.
// - Downloads `ggml-base.en.bin` (~148 MB) once, then runs completely offline.
// - Includes LCS Script Lock aligner for mapping exact voice timing onto user-edited scripts.
object VoiceTranscriber {

    private const val MODEL_FILE_NAME = "ggml-base.en.bin"
    private const val MODEL_DOWNLOAD_URL =
        "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-base.en.bin"
    private const val MIN_VALID_MODEL_BYTES = 120_000_000L
    private const val TARGET_SAMPLE_RATE = 16_000

    fun getModelFile(context: Context): File {
        return File(File(context.filesDir, "whisper_models"), MODEL_FILE_NAME)
    }

    fun isModelReady(context: Context): Boolean {
        val f = getModelFile(context)
        return f.isFile && f.length() >= MIN_VALID_MODEL_BYTES
    }

    suspend fun ensureModelDownloaded(
        context: Context,
        onProgress: (Float, String) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val targetFile = getModelFile(context)
        if (isModelReady(context)) {
            onProgress(1f, "Whisper base.en ready")
            return@withContext targetFile
        }

        // Reclaim space from any legacy Vosk model folder if present
        try {
            File(context.filesDir, "vosk_models").deleteRecursively()
        } catch (_: Throwable) {
        }

        val modelsDir = targetFile.parentFile?.apply { mkdirs() } ?: context.filesDir
        val tempFile = File(modelsDir, "$MODEL_FILE_NAME.tmp")
        if (tempFile.exists()) tempFile.delete()
        if (targetFile.exists()) targetFile.delete()

        try {
            onProgress(0.02f, "Downloading Whisper base.en (~148 MB)…")
            val conn = openFollowingRedirects(MODEL_DOWNLOAD_URL)
            try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("Download failed (HTTP $code)")
                }
                val totalBytes = conn.contentLengthLong.takeIf { it > 0L } ?: 147_964_211L
                var downloaded = 0L
                var lastPctReport = 0f

                BufferedInputStream(conn.inputStream, 65536).use { input ->
                    BufferedOutputStream(FileOutputStream(tempFile), 65536).use { output ->
                        val buf = ByteArray(32768)
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            output.write(buf, 0, n)
                            downloaded += n
                            val pct = (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                            if (pct - lastPctReport >= 0.01f || downloaded >= totalBytes) {
                                lastPctReport = pct
                                val mb = downloaded / (1024f * 1024f)
                                val totMb = totalBytes / (1024f * 1024f)
                                onProgress(pct * 0.96f, "Downloading Whisper (${"%.1f".format(mb)} / ${"%.0f".format(totMb)} MB)…")
                            }
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }

            if (tempFile.length() < MIN_VALID_MODEL_BYTES) {
                throw IllegalStateException("Model download incomplete (${tempFile.length() / (1024 * 1024)} MB). Please retry.")
            }
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            onProgress(1f, "Whisper base.en ready!")
            targetFile
        } finally {
            if (tempFile.exists()) tempFile.delete()
        }
    }

    private fun openFollowingRedirects(initialUrl: String): HttpURLConnection {
        var currentUrl = initialUrl
        repeat(6) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 25_000
                readTimeout = 45_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "CaptionsAPP-Android")
            }
            val code = conn.responseCode
            if (code in listOf(
                    HttpURLConnection.HTTP_MOVED_PERM,
                    HttpURLConnection.HTTP_MOVED_TEMP,
                    HttpURLConnection.HTTP_SEE_OTHER,
                    307,
                    308
                )
            ) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) throw IllegalStateException("Redirect missing Location header")
                currentUrl = URL(URL(currentUrl), loc).toString()
            } else {
                return conn
            }
        }
        throw IllegalStateException("Too many HTTP redirects while downloading Whisper model")
    }

    data class TranscriptionResult(
        val words: List<TimedWord>,
        val transcriptText: String,
        val audioDurationMs: Long
    )

    // Extracts 16kHz mono PCM WAV from ANY audio/video URI, runs offline Whisper base.en, and returns word timings.
    suspend fun transcribeMediaUri(
        context: Context,
        uri: Uri,
        onProgress: (Float, String) -> Unit
    ): TranscriptionResult = withContext(Dispatchers.IO) {
        val modelFile = ensureModelDownloaded(context) { p, msg ->
            onProgress(p * 0.30f, msg)
        }

        val tmpDir = File(context.cacheDir, "whisper_tmp").apply { mkdirs() }
        val wavFile = File(tmpDir, "voice_${System.currentTimeMillis()}.wav")
        var model: WhisperModel? = null

        try {
            onProgress(0.32f, "Extracting 16kHz audio track…")
            val audioDurMs = decodeUriToMono16kWav(context, uri, wavFile) { decodeFrac ->
                val p = 0.32f + decodeFrac.coerceIn(0f, 1f) * 0.14f
                onProgress(p, "Preparing audio (${(decodeFrac * 100f).roundToInt()}%)…")
            }

            onProgress(0.48f, "Loading Whisper base.en…")
            model = Whisper.loadModel(context, modelFile.absolutePath)

            val cpuThreads = (Runtime.getRuntime().availableProcessors() - 1).coerceIn(2, 6)
            onProgress(0.52f, "Transcribing offline with Whisper…")

            // Smooth progress ticker while native Whisper runs on CPU
            val whisperResult = coroutineScope {
                val ticker = launch {
                    val estMs = max(2500L, (audioDurMs * 0.45f).roundToLong())
                    val startedAt = System.currentTimeMillis()
                    while (true) {
                        delay(250L)
                        val elapsed = System.currentTimeMillis() - startedAt
                        val frac = (elapsed.toFloat() / estMs.toFloat()).coerceIn(0f, 0.92f)
                        val pct = 0.52f + frac * 0.43f
                        onProgress(pct, "Transcribing with Whisper base.en (${(frac * 100f).roundToInt()}%)…")
                    }
                }
                try {
                    Whisper.transcribe(
                        model = model,
                        audioPath = wavFile.absolutePath,
                        config = WhisperConfig(
                            language = "en",
                            translate = false,
                            threads = cpuThreads,
                            printTimestamps = true
                        )
                    )
                } finally {
                    ticker.cancel()
                }
            }

            onProgress(0.97f, "Building word-level sync…")
            val timedWords = mutableListOf<TimedWord>()

            whisperResult.segments.forEach { seg ->
                val cleanedSeg = cleanWhisperText(seg.text)
                if (cleanedSeg.isBlank()) return@forEach
                val tokens = cleanedSeg.split(Regex("\\s+")).filter { it.isNotEmpty() }
                if (tokens.isEmpty()) return@forEach

                val segStart = seg.startMs.coerceAtLeast(0L)
                val segEnd = max(segStart + tokens.size * 70L, seg.endMs)
                val span = (segEnd - segStart).toDouble()

                // Weight word durations by spoken character length + small punctuation pause bonus
                val weights = tokens.map { tok ->
                    val letters = tok.count { it.isLetterOrDigit() }.coerceAtLeast(2)
                    val punctBonus = when {
                        tok.endsWith(".") || tok.endsWith("!") || tok.endsWith("?") -> 2.4
                        tok.endsWith(",") || tok.endsWith(";") || tok.endsWith(":") -> 1.4
                        else -> 0.0
                    }
                    letters.toDouble() + punctBonus
                }
                val weightSum = weights.sum().coerceAtLeast(1.0)
                var cursor = segStart.toDouble()

                tokens.forEachIndexed { idx, tok ->
                    val wDur = (weights[idx] / weightSum) * span
                    val s = cursor.roundToLong().coerceAtLeast(0L)
                    val e = (cursor + wDur).roundToLong().coerceAtLeast(s + 60L)
                    timedWords.add(
                        TimedWord(
                            index = timedWords.size,
                            text = tok,
                            startMs = s,
                            endMs = e
                        )
                    )
                    cursor += wDur
                }
            }

            // Fallback if Whisper returned text without segment breakdown
            if (timedWords.isEmpty()) {
                val cleanedFull = cleanWhisperText(whisperResult.text)
                val tokens = cleanedFull.split(Regex("\\s+")).filter { it.isNotEmpty() }
                if (tokens.isNotEmpty()) {
                    val span = max(500L, audioDurMs).toDouble()
                    val step = span / tokens.size.toDouble()
                    tokens.forEachIndexed { idx, tok ->
                        val s = (idx * step).roundToLong()
                        val e = ((idx + 1) * step).roundToLong().coerceAtLeast(s + 60L)
                        timedWords.add(TimedWord(idx, tok, s, e))
                    }
                }
            }

            val resolvedDurMs = max(audioDurMs, timedWords.lastOrNull()?.endMs ?: 0L)
            val transcript = timedWords.joinToString(" ") { it.text }
            onProgress(1f, "Whisper detected ${timedWords.size} words")
            TranscriptionResult(timedWords, transcript, resolvedDurMs)
        } finally {
            model?.let {
                try {
                    Whisper.releaseModel(it)
                } catch (_: Throwable) {
                }
            }
            if (wavFile.exists()) wavFile.delete()
        }
    }

    private fun cleanWhisperText(raw: String): String {
        return raw
            // Strip non-speech bracket markers like [BLANK_AUDIO], [MUSIC], (laughter)
            .replace(Regex("\\[[^\\]]*]"), " ")
            .replace(Regex("\\((music|applause|laughter|silence|blank audio|inaudible)\\)", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private suspend fun decodeUriToMono16kWav(
        context: Context,
        uri: Uri,
        outWav: File,
        onProgress: (Float) -> Unit
    ): Long {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var pcmByteCount = 0L
        var maxSeenPtsUs = 0L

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
            val resampler = StreamingPcmResampler(srcSampleRate, srcChannels, TARGET_SAMPLE_RATE)
            var lastPct = 0f

            BufferedOutputStream(FileOutputStream(outWav), 65536).use { fos ->
                // Write 44-byte placeholder WAV header; patched after PCM streaming completes
                fos.write(ByteArray(44))

                fun writePcm(bytes: ByteArray) {
                    if (bytes.isEmpty()) return
                    fos.write(bytes)
                    pcmByteCount += bytes.size
                }

                if (mime == MediaFormat.MIMETYPE_AUDIO_RAW) {
                    val rawBuf = ByteBuffer.allocate(32768).order(ByteOrder.LITTLE_ENDIAN)
                    while (true) {
                        coroutineContext.ensureActive()
                        rawBuf.clear()
                        val sampleSize = extractor.readSampleData(rawBuf, 0)
                        if (sampleSize < 0) break
                        val ptsUs = extractor.sampleTime
                        if (ptsUs > maxSeenPtsUs) maxSeenPtsUs = ptsUs
                        rawBuf.limit(sampleSize)
                        writePcm(resampler.process(rawBuf, sampleSize))
                        extractor.advance()

                        if (totalDurUs > 0L && ptsUs > 0L) {
                            val frac = (ptsUs.toFloat() / totalDurUs.toFloat()).coerceIn(0f, 1f)
                            if (frac - lastPct >= 0.05f) {
                                lastPct = frac
                                onProgress(frac)
                            }
                        }
                    }
                } else {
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
                                    writePcm(resampler.process(outBuf, bufferInfo.size))
                                }
                                if (bufferInfo.presentationTimeUs > maxSeenPtsUs) {
                                    maxSeenPtsUs = bufferInfo.presentationTimeUs
                                }
                                val isEos = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                                codec.releaseOutputBuffer(outIdx, false)
                                if (isEos) sawOutputEos = true

                                if (totalDurUs > 0L && bufferInfo.presentationTimeUs > 0L) {
                                    val frac = (bufferInfo.presentationTimeUs.toFloat() / totalDurUs.toFloat()).coerceIn(0f, 1f)
                                    if (frac - lastPct >= 0.05f) {
                                        lastPct = frac
                                        onProgress(frac)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (pcmByteCount <= 0L) {
                throw IllegalStateException("Audio track decoded to zero samples.")
            }

            writeWavHeader(outWav, pcmByteCount, TARGET_SAMPLE_RATE, channels = 1, bitsPerSample = 16)
            onProgress(1f)

            val pcmDurMs = (pcmByteCount / 2L) * 1000L / TARGET_SAMPLE_RATE
            return max(pcmDurMs, max(totalDurUs / 1000L, maxSeenPtsUs / 1000L))
        } finally {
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

    private fun writeWavHeader(
        wavFile: File,
        pcmDataBytes: Long,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int
    ) {
        val byteRate = sampleRate * channels * (bitsPerSample / 8)
        val blockAlign = (channels * (bitsPerSample / 8)).toShort()
        val dataSizeInt = pcmDataBytes.coerceAtMost(Int.MAX_VALUE.toLong() - 36L).toInt()
        val chunkSize = 36 + dataSizeInt

        val hdr = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(chunkSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1.toShort()) // PCM
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort(blockAlign)
            putShort(bitsPerSample.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSizeInt)
        }.array()

        RandomAccessFile(wavFile, "rw").use { raf ->
            raf.seek(0L)
            raf.write(hdr)
        }
    }

    // Script Lock Aligner: maps exact voice timestamps onto the user's clean edited script tokens.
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
            val span = max(300L, detectedWords.last().endMs - totalStartMs)
            val step = span.toDouble() / n.toDouble()
            return rawTokens.mapIndexed { idx, tok ->
                val s = totalStartMs + (idx * step).roundToLong()
                val e = totalStartMs + ((idx + 1) * step).roundToLong()
                TimedWord(idx, tok, s, max(s + 60L, e))
            }
        }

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
