package com.captionsapp.studio.viewmodel

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.captionsapp.studio.engine.EmojiCache
import com.captionsapp.studio.engine.FontManager
import com.captionsapp.studio.engine.VideoExporter
import com.captionsapp.studio.model.AspectRatioOption
import com.captionsapp.studio.model.COLOR_WHITE_ARGB
import com.captionsapp.studio.model.EditorUiState
import com.captionsapp.studio.model.ExportProgressState
import com.captionsapp.studio.model.FocusMode
import com.captionsapp.studio.model.PaintMode
import com.captionsapp.studio.model.SplitMode
import com.captionsapp.studio.model.TextCaseMode
import com.captionsapp.studio.model.TransitionType
import com.captionsapp.studio.model.VideoClip
import com.captionsapp.studio.model.buildTimeline
import com.captionsapp.studio.model.computeCoverBaseScales
import com.captionsapp.studio.model.effectiveTrim
import com.captionsapp.studio.model.parseCaptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.random.Random

class EditorViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(EditorUiState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    private val _focusEmojiBitmap = MutableStateFlow<Bitmap?>(null)
    val focusEmojiBitmap: StateFlow<Bitmap?> = _focusEmojiBitmap.asStateFlow()

    private val _seekRequestMs = MutableStateFlow<Long?>(null)
    val seekRequestMs: StateFlow<Long?> = _seekRequestMs.asStateFlow()

    private var exportJob: Job? = null

    init {
        preloadFocusEmoji(_uiState.value.focus.emoji)
    }

    fun consumeSeekRequest() {
        _seekRequestMs.value = null
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    private fun postStatus(msg: String) {
        _uiState.update { it.copy(statusMessage = msg) }
    }

    private fun preloadFocusEmoji(emoji: String) {
        viewModelScope.launch {
            val bmp = EmojiCache.loadIosEmojiBitmap(getApplication(), emoji)
            _focusEmojiBitmap.value = bmp
        }
    }

    // ---------- Multi-Clip Native Import + Stream & Frozen-Frame Diagnostics ----------
    fun importVideos(uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (_uiState.value.isImporting) return

        viewModelScope.launch {
            _uiState.update { it.copy(isImporting = true, importStatus = "Importing 0 / ${uris.size}…") }
            val appCtx = getApplication<Application>()
            val newClips = mutableListOf<VideoClip>()
            var failedCount = 0

            withContext(Dispatchers.IO) {
                uris.forEachIndexed { idx, uri ->
                    _uiState.update { it.copy(importStatus = "Importing ${idx + 1} / ${uris.size}…") }
                    try {
                        try {
                            appCtx.contentResolver.takePersistableUriPermission(
                                uri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION
                            )
                        } catch (_: Throwable) {
                        }

                        val clip = probeClip(uri, isNormalized = false)
                        if (clip != null) {
                            newClips.add(clip)
                        } else {
                            failedCount += 1
                        }
                    } catch (_: Throwable) {
                        failedCount += 1
                    }
                }
            }

            _uiState.update { st ->
                st.copy(
                    clips = st.clips + newClips,
                    isImporting = false,
                    importStatus = "",
                    statusMessage = if (failedCount > 0) {
                        "Imported ${newClips.size} clips ($failedCount unsupported)"
                    } else {
                        "Imported ${newClips.size} clip${if (newClips.size == 1) "" else "s"}"
                    }
                )
            }
        }
    }

    // One-tap hardware normalization for any clip that still pauses/stutters (VFR, sparse GOP,
    // edit-list offset, embedded cover track, or open-GOP HEVC). Updates all duplicates too.
    fun normalizeClip(clipId: String) {
        val current = _uiState.value
        if (current.normalizingClipId != null) return
        val target = current.clips.firstOrNull { it.id == clipId } ?: return

        viewModelScope.launch {
            _uiState.update { it.copy(normalizingClipId = clipId, normalizingProgress = 0.02f) }
            try {
                val cleanFile = VideoExporter.normalizeSingleClip(
                    context = getApplication(),
                    sourceUri = target.uri,
                    onProgress = { pct ->
                        _uiState.update { it.copy(normalizingProgress = pct.coerceIn(0.02f, 0.98f)) }
                    }
                )
                val cleanUri = Uri.fromFile(cleanFile)
                val cleanMeta = withContext(Dispatchers.IO) { probeClip(cleanUri, isNormalized = true) }
                    ?: throw IllegalStateException("Could not read normalized clip")

                _uiState.update { st ->
                    val updated = st.clips.map { c ->
                        if (c.sourceKey != target.sourceKey) c
                        else {
                            val newDur = cleanMeta.durationMs
                            val effDur = effectiveTrim(c.copy(durationMs = newDur), st.globalTrimEnabled, st.globalTrimMs).trimDurationMs
                            val maxStart = max(0L, newDur - effDur)
                            c.copy(
                                uri = cleanUri,
                                durationMs = newDur,
                                width = cleanMeta.width,
                                height = cleanMeta.height,
                                trimStartMs = c.trimStartMs.coerceIn(0L, maxStart),
                                codecLabel = "H.264 30fps",
                                diagnosticNote = null,
                                isNormalized = true
                            )
                        }
                    }
                    st.copy(
                        clips = updated,
                        normalizingClipId = null,
                        normalizingProgress = 0f,
                        statusMessage = "Fixed ${target.baseName} → clean 30fps H.264!"
                    )
                }
            } catch (err: Throwable) {
                _uiState.update {
                    it.copy(
                        normalizingClipId = null,
                        normalizingProgress = 0f,
                        statusMessage = "Could not normalize clip: ${err.localizedMessage ?: "error"}"
                    )
                }
            }
        }
    }

    private data class StreamAnalysis(
        val usableDurationMs: Long,
        val safeStartMs: Long,
        val codecLabel: String,
        val diagnosticNote: String?
    )

    private fun extractTinySample(retriever: MediaMetadataRetriever, timeUs: Long): Bitmap? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST, 24, 24)
            } else {
                retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)?.let { bmp ->
                    val scaled = Bitmap.createScaledBitmap(bmp, 24, 24, false)
                    if (scaled !== bmp) bmp.recycle()
                    scaled
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun frameMeanAbsDiff(a: Bitmap, b: Bitmap): Float {
        val w = min(a.width, b.width)
        val h = min(a.height, b.height)
        if (w <= 0 || h <= 0) return 999f
        var diffSum = 0L
        var count = 0
        for (y in 0 until h) {
            for (x in 0 until w) {
                val pa = a.getPixel(x, y)
                val pb = b.getPixel(x, y)
                diffSum += abs(Color.red(pa) - Color.red(pb)) +
                    abs(Color.green(pa) - Color.green(pb)) +
                    abs(Color.blue(pa) - Color.blue(pb))
                count += 3
            }
        }
        return if (count == 0) 999f else diffSum.toFloat() / count.toFloat()
    }

    // Deep per-clip stream & visual freeze analysis:
    // 1. Measures true video-track start PTS & end PTS via MediaExtractor (catches audio-longer-than-video
    //    tails and delayed video starts that freeze in both ExoPlayer and Media3 Transformer).
    // 2. Compares tiny 24x24 pixels at the opening & closing edges to catch baked-in frozen thumbnail frames.
    private fun analyzeClipStream(
        uri: Uri,
        retriever: MediaMetadataRetriever,
        containerDurMs: Long,
        targetTrimDurMs: Long,
        skipVisualFreezeScan: Boolean
    ): StreamAnalysis {
        val notes = mutableListOf<String>()
        var codecLabel = ""
        var usableDurMs = containerDurMs
        var safeStartMs = 0L

        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(getApplication(), uri, null)
            var videoTrackIdx = -1
            var videoTrackCount = 0
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("video/")) {
                    videoTrackCount += 1
                    if (videoTrackIdx < 0) {
                        videoTrackIdx = i
                        codecLabel = when {
                            mime.contains("avc", ignoreCase = true) -> "H.264"
                            mime.contains("hevc", ignoreCase = true) -> "HEVC"
                            mime.contains("vp9", ignoreCase = true) -> "VP9"
                            mime.contains("av01", ignoreCase = true) -> "AV1"
                            else -> mime.substringAfter("/").uppercase()
                        }
                    }
                }
            }

            if (videoTrackCount > 1) {
                notes.add("Multiple video/cover tracks ($videoTrackCount)")
            }

            if (videoTrackIdx >= 0) {
                extractor.selectTrack(videoTrackIdx)

                data class SampleInfo(val ptsUs: Long, val sizeBytes: Long)
                val opening = mutableListOf<SampleInfo>()
                repeat(24) {
                    val ts = extractor.sampleTime
                    if (ts < 0L) return@repeat
                    opening.add(SampleInfo(ts, extractor.sampleSize))
                    if (!extractor.advance()) return@repeat
                }

                if (opening.isNotEmpty()) {
                    val sorted = opening.sortedBy { it.ptsUs }
                    val firstPtsMs = (sorted.first().ptsUs / 1000L).coerceAtLeast(0L)
                    if (firstPtsMs in 45L..1200L) {
                        safeStartMs = max(safeStartMs, firstPtsMs)
                        notes.add("Video track starts late (+${firstPtsMs}ms)")
                    }
                    for (i in 0 until min(6, sorted.lastIndex)) {
                        val gapMs = (sorted[i + 1].ptsUs - sorted[i].ptsUs) / 1000L
                        val nextMs = sorted[i + 1].ptsUs / 1000L
                        if (gapMs > 85L && nextMs <= 1200L) {
                            safeStartMs = max(safeStartMs, nextMs)
                            notes.add("Opening frame gap (${gapMs}ms)")
                        }
                    }
                }

                // Seek near end of file to find the TRUE last video frame PTS
                extractor.seekTo(max(0L, (containerDurMs - 1500L) * 1000L), MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                var maxVideoPtsUs = -1L
                var prevTailPtsUs = -1L
                var maxTailGapMs = 0L
                var steps = 0
                while (steps < 600) {
                    val ts = extractor.sampleTime
                    if (ts < 0L) break
                    if (ts > maxVideoPtsUs) maxVideoPtsUs = ts
                    if (prevTailPtsUs >= 0L && ts > prevTailPtsUs) {
                        val gap = (ts - prevTailPtsUs) / 1000L
                        if (gap > maxTailGapMs) maxTailGapMs = gap
                    }
                    prevTailPtsUs = ts
                    if (!extractor.advance()) break
                    steps += 1
                }

                if (maxVideoPtsUs > 250_000L) {
                    val trueVideoEndMs = (maxVideoPtsUs / 1000L) + 33L
                    if (trueVideoEndMs < containerDurMs - 65L) {
                        val diff = containerDurMs - trueVideoEndMs
                        usableDurMs = max(250L, trueVideoEndMs)
                        notes.add("Video ends ${diff}ms before audio/container (clamped)")
                    }
                }
                if (maxTailGapMs > 120L) {
                    notes.add("Ending frame gap (${maxTailGapMs}ms)")
                }
            }
        } catch (_: Throwable) {
        } finally {
            try {
                extractor.release()
            } catch (_: Throwable) {
            }
        }

        // Visual pixel-diff check for baked-in frozen thumbnail frames at the start/end of source clip
        if (!skipVisualFreezeScan && usableDurMs >= 900L) {
            // Opening frozen-thumbnail scan (0ms..650ms)
            val probeStartTimesMs = listOf(safeStartMs, safeStartMs + 180L, safeStartMs + 360L, safeStartMs + 560L)
                .filter { it < usableDurMs - 250L }
            val startFrames = probeStartTimesMs.map { t -> t to extractTinySample(retriever, t * 1000L) }
            try {
                val baseBmp = startFrames.firstOrNull()?.second
                if (baseBmp != null) {
                    var frozenUntilMs = safeStartMs
                    for (i in 1 until startFrames.size) {
                        val (tMs, bmp) = startFrames[i]
                        if (bmp != null && frameMeanAbsDiff(baseBmp, bmp) < 2.8f) {
                            frozenUntilMs = tMs
                        } else {
                            break
                        }
                    }
                    if (frozenUntilMs > safeStartMs) {
                        safeStartMs = frozenUntilMs + 50L
                        notes.add("Skipped baked-in frozen intro (${frozenUntilMs}ms)")
                    }
                }
            } finally {
                startFrames.forEach { (_, bmp) -> bmp?.recycle() }
            }

            // Closing frozen-frame scan (last 450ms)
            val tailA = extractTinySample(retriever, max(0L, usableDurMs - 40L) * 1000L)
            val tailB = extractTinySample(retriever, max(0L, usableDurMs - 240L) * 1000L)
            val tailC = extractTinySample(retriever, max(0L, usableDurMs - 440L) * 1000L)
            try {
                if (tailA != null && tailB != null && frameMeanAbsDiff(tailA, tailB) < 2.8f) {
                    val trimBack = if (tailC != null && frameMeanAbsDiff(tailA, tailC) < 2.8f) 440L else 240L
                    if (usableDurMs - trimBack >= 350L) {
                        usableDurMs -= trimBack
                        notes.add("Trimmed frozen outro (${trimBack}ms)")
                    }
                }
            } finally {
                tailA?.recycle()
                tailB?.recycle()
                tailC?.recycle()
            }
        }

        val maxStart = max(0L, usableDurMs - min(targetTrimDurMs, usableDurMs))
        val clampedStart = safeStartMs.coerceIn(0L, maxStart)

        return StreamAnalysis(
            usableDurationMs = usableDurMs,
            safeStartMs = clampedStart,
            codecLabel = codecLabel,
            diagnosticNote = if (notes.isEmpty()) null else notes.joinToString(" • ")
        )
    }

    private fun probeClip(uri: Uri, isNormalized: Boolean): VideoClip? {
        val appCtx = getApplication<Application>()
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(appCtx, uri)
            val containerDurMs = (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 1000L).coerceAtLeast(250L)
            val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val (w, h) = if (rot == 90 || rot == 270) rawH to rawW else rawW to rawH

            if (w <= 0 || h <= 0) return null

            val defaultDur = min(_uiState.value.globalTrimMs, containerDurMs)
            val analysis = analyzeClipStream(
                uri = uri,
                retriever = retriever,
                containerDurMs = containerDurMs,
                targetTrimDurMs = defaultDur,
                skipVisualFreezeScan = isNormalized
            )

            val usableDur = analysis.usableDurationMs
            val finalDefaultDur = min(_uiState.value.globalTrimMs, usableDur)

            val sampleUs = max(analysis.safeStartMs * 1000L, min(300_000L, usableDur * 250L))
            val rawThumb = retriever.getFrameAtTime(sampleUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(0L)
            val thumb = rawThumb?.let { scaleDownThumb(it, 144) }
            if (rawThumb != null && rawThumb !== thumb) rawThumb.recycle()

            val fileName = queryFileName(uri) ?: "clip_${System.currentTimeMillis() % 10000}.mp4"

            VideoClip(
                id = UUID.randomUUID().toString(),
                sourceKey = uri.toString(),
                baseName = fileName,
                displayName = fileName,
                uri = uri,
                durationMs = usableDur,
                width = w,
                height = h,
                trimStartMs = analysis.safeStartMs,
                trimDurationMs = finalDefaultDur,
                customDurationMs = null,
                zoom = 1f,
                panX = 0f,
                panY = 0f,
                thumbnail = thumb,
                codecLabel = analysis.codecLabel,
                diagnosticNote = analysis.diagnosticNote,
                isNormalized = isNormalized
            )
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun scaleDownThumb(src: Bitmap, maxDim: Int): Bitmap {
        val maxSide = max(src.width, src.height)
        if (maxSide <= maxDim) return src
        val ratio = maxDim.toFloat() / maxSide.toFloat()
        val dstW = max(1, (src.width * ratio).toInt())
        val dstH = max(1, (src.height * ratio).toInt())
        return Bitmap.createScaledBitmap(src, dstW, dstH, true)
    }

    private fun queryFileName(uri: Uri): String? {
        return try {
            getApplication<Application>().contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameCol = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameCol >= 0 && cursor.moveToFirst()) cursor.getString(nameCol) else null
            }
        } catch (_: Throwable) {
            null
        }
    }

    // ---------- Clip Ordering, Per-Clip Length, Trimming, Framing & Smart Duplication ----------
    fun setGlobalTrimEnabled(enabled: Boolean) {
        _uiState.update { it.copy(globalTrimEnabled = enabled) }
    }

    fun setGlobalTrimMs(ms: Long) {
        val clamped = ms.coerceIn(200L, 10_000L)
        _uiState.update { it.copy(globalTrimMs = clamped) }
    }

    fun setLoopClipsToCaptions(loop: Boolean) {
        _uiState.update { it.copy(loopClipsToCaptions = loop) }
    }

    fun resetAllClipsToGlobalTrim() {
        _uiState.update { st ->
            val updated = st.clips.map { clip ->
                val dur = min(st.globalTrimMs, clip.durationMs).coerceAtLeast(200L)
                val maxStart = max(0L, clip.durationMs - dur)
                clip.copy(
                    trimDurationMs = dur,
                    customDurationMs = null,
                    trimStartMs = clip.trimStartMs.coerceIn(0L, maxStart)
                )
            }
            st.copy(clips = updated, statusMessage = "Reset all clips to ${"%.1f".format(st.globalTrimMs / 1000f)}s")
        }
    }

    fun updateClipTrimStart(clipId: String, newStartMs: Long, jumpPreview: Boolean = true) {
        var targetGlobalMs: Long? = null
        _uiState.update { st ->
            val updated = st.clips.map { clip ->
                if (clip.id != clipId) clip
                else {
                    val trim = effectiveTrim(clip, st.globalTrimEnabled, st.globalTrimMs)
                    clip.copy(trimStartMs = newStartMs.coerceIn(0L, trim.maxStartMs))
                }
            }
            val next = st.copy(clips = updated)
            if (jumpPreview) {
                val tl = buildTimeline(next)
                val idx = updated.indexOfFirst { it.id == clipId }
                targetGlobalMs = tl.entries.firstOrNull { it.clipIndex == idx }?.startTimeMs
            }
            next
        }
        targetGlobalMs?.let { _seekRequestMs.value = it }
    }

    fun updateClipCustomDuration(clipId: String, newDurationMs: Long) {
        _uiState.update { st ->
            val updated = st.clips.map { clip ->
                if (clip.id != clipId) clip
                else {
                    val clamped = newDurationMs.coerceIn(200L, clip.durationMs)
                    val maxStart = max(0L, clip.durationMs - clamped)
                    clip.copy(
                        trimDurationMs = clamped,
                        customDurationMs = clamped,
                        trimStartMs = clip.trimStartMs.coerceIn(0L, maxStart)
                    )
                }
            }
            st.copy(clips = updated)
        }
    }

    fun clearClipCustomDuration(clipId: String) {
        _uiState.update { st ->
            val updated = st.clips.map { clip ->
                if (clip.id != clipId) clip
                else {
                    val fallbackDur = min(st.globalTrimMs, clip.durationMs).coerceAtLeast(200L)
                    val maxStart = max(0L, clip.durationMs - fallbackDur)
                    clip.copy(
                        customDurationMs = null,
                        trimDurationMs = fallbackDur,
                        trimStartMs = clip.trimStartMs.coerceIn(0L, maxStart)
                    )
                }
            }
            st.copy(clips = updated)
        }
    }

    fun updateClipFraming(clipId: String, zoom: Float, panX: Float, panY: Float) {
        val clampedZoom = zoom.coerceIn(0.25f, 4.0f)
        val clampedPanX = panX.coerceIn(-1.5f, 1.5f)
        val clampedPanY = panY.coerceIn(-1.5f, 1.5f)
        _uiState.update { st ->
            st.copy(
                clips = st.clips.map { c ->
                    if (c.id == clipId) c.copy(zoom = clampedZoom, panX = clampedPanX, panY = clampedPanY) else c
                }
            )
        }
    }

    fun fitClipInFrame(clipId: String) {
        _uiState.update { st ->
            val targetRatio = st.aspectRatio.floatRatio
            st.copy(
                clips = st.clips.map { c ->
                    if (c.id != clipId) c
                    else {
                        val (baseX, baseY) = computeCoverBaseScales(c.width, c.height, targetRatio)
                        val fitZoom = (1f / max(baseX, baseY)).coerceIn(0.25f, 1.0f)
                        c.copy(zoom = fitZoom, panX = 0f, panY = 0f)
                    }
                }
            )
        }
    }

    fun resetClipFraming(clipId: String) {
        updateClipFraming(clipId, zoom = 1f, panX = 0f, panY = 0f)
    }

    fun moveClip(index: Int, delta: Int) {
        reorderClip(index, index + delta)
    }

    fun reorderClip(fromIndex: Int, toIndex: Int) {
        _uiState.update { st ->
            if (fromIndex !in st.clips.indices || toIndex !in st.clips.indices || fromIndex == toIndex) {
                return@update st
            }
            val list = st.clips.toMutableList()
            val item = list.removeAt(fromIndex)
            list.add(toIndex, item)
            st.copy(clips = list)
        }
    }

    fun removeClip(clipId: String) {
        _uiState.update { st ->
            st.copy(clips = st.clips.filterNot { it.id == clipId })
        }
    }

    fun clearAllClips() {
        _uiState.update { it.copy(clips = emptyList(), statusMessage = "Cleared all clips") }
    }

    fun jumpToClipIndex(clipIndex: Int) {
        val tl = buildTimeline(_uiState.value)
        val entry = tl.entries.firstOrNull { it.clipIndex == clipIndex } ?: return
        _seekRequestMs.value = entry.startTimeMs
    }

    private fun computeSmartNextTrimStart(orig: VideoClip, pool: List<VideoClip>, st: EditorUiState): Long {
        val trim = effectiveTrim(orig, st.globalTrimEnabled, st.globalTrimMs)
        if (trim.maxStartMs <= 50L) return 0L

        val usedStarts = pool.filter { it.sourceKey == orig.sourceKey }.map { it.trimStartMs }
        fun overlaps(pos: Long): Boolean = usedStarts.any { abs(it - pos) < (trim.trimDurationMs * 0.72f).roundToLong() }

        val stepCandidate = trim.trimStartMs + trim.trimDurationMs
        if (stepCandidate <= trim.maxStartMs && !overlaps(stepCandidate)) {
            return stepCandidate
        }

        val step = max(200L, trim.trimDurationMs)
        var pos = 0L
        while (pos <= trim.maxStartMs) {
            if (!overlaps(pos)) return pos
            pos += step
        }

        val sorted = usedStarts.sorted()
        var bestPos = (trim.trimStartMs + trim.trimDurationMs) % max(1L, trim.maxStartMs)
        var bestGap = -1L
        if (sorted.isNotEmpty()) {
            if (sorted.first() > bestGap) {
                bestGap = sorted.first()
                bestPos = 0L
            }
            for (i in 0 until sorted.lastIndex) {
                val gap = sorted[i + 1] - sorted[i]
                if (gap > bestGap) {
                    bestGap = gap
                    bestPos = (sorted[i] + sorted[i + 1]) / 2L
                }
            }
            if (trim.maxStartMs - sorted.last() > bestGap) {
                bestPos = trim.maxStartMs
            }
        }
        return bestPos.coerceIn(0L, trim.maxStartMs)
    }

    fun duplicateClip(index: Int, count: Int = 1) {
        var jumpMs: Long? = null
        _uiState.update { st ->
            val orig = st.clips.getOrNull(index) ?: return@update st
            val pool = st.clips.toMutableList()
            val copies = mutableListOf<VideoClip>()
            var anchor = orig

            repeat(count) {
                val nextStart = computeSmartNextTrimStart(anchor, pool, st)
                val copyNum = pool.count { it.sourceKey == orig.sourceKey } + 1
                val copy = orig.copy(
                    id = UUID.randomUUID().toString(),
                    displayName = "${orig.baseName} #$copyNum",
                    trimStartMs = nextStart
                )
                copies.add(copy)
                pool.add(copy)
                anchor = copy
            }

            val updated = st.clips.toMutableList().apply { addAll(index + 1, copies) }
            val nextState = st.copy(
                clips = updated,
                statusMessage = if (count == 1) {
                    "Duplicated ${orig.baseName} → starts at ${"%.1f".format(copies.first().trimStartMs / 1000f)}s"
                } else {
                    "Added $count staggered copies of ${orig.baseName}"
                }
            )
            jumpMs = buildTimeline(nextState).entries.firstOrNull { it.clipIndex == index + 1 }?.startTimeMs
            nextState
        }
        jumpMs?.let { _seekRequestMs.value = it }
    }

    fun duplicateAllClips() {
        _uiState.update { st ->
            if (st.clips.isEmpty()) return@update st
            val pool = st.clips.toMutableList()
            val added = mutableListOf<VideoClip>()
            st.clips.forEach { orig ->
                val nextStart = computeSmartNextTrimStart(orig, pool, st)
                val copyNum = pool.count { it.sourceKey == orig.sourceKey } + 1
                val copy = orig.copy(
                    id = UUID.randomUUID().toString(),
                    displayName = "${orig.baseName} #$copyNum",
                    trimStartMs = nextStart
                )
                added.add(copy)
                pool.add(copy)
            }
            st.copy(
                clips = st.clips + added,
                statusMessage = "Duplicated all → ${st.clips.size + added.size} clips"
            )
        }
    }

    fun fillClipsToMatchCaptions() {
        _uiState.update { st ->
            if (st.clips.isEmpty()) return@update st
            val (_, segments) = parseCaptions(st.captionText, st.splitMode, st.textCase, st.wordColors, st.accentColorArgb)
            if (segments.size <= st.clips.size) {
                return@update st.copy(statusMessage = "Clips already match ${segments.size} caption segments")
            }
            val base = st.clips
            val pool = st.clips.toMutableList()
            val added = mutableListOf<VideoClip>()
            val needed = segments.size - st.clips.size
            for (i in 0 until needed) {
                val orig = base[i % base.size]
                val nextStart = computeSmartNextTrimStart(orig, pool, st)
                val copyNum = pool.count { it.sourceKey == orig.sourceKey } + 1
                val copy = orig.copy(
                    id = UUID.randomUUID().toString(),
                    displayName = "${orig.baseName} #$copyNum",
                    trimStartMs = nextStart
                )
                added.add(copy)
                pool.add(copy)
            }
            st.copy(
                clips = st.clips + added,
                statusMessage = "Expanded to ${st.clips.size + added.size} editable clips"
            )
        }
    }

    fun spreadDuplicateTrims() {
        _uiState.update { st ->
            if (st.clips.isEmpty()) return@update st
            val grouped = st.clips.groupBy { it.sourceKey }
            val newStarts = mutableMapOf<String, Long>()
            grouped.values.forEach { group ->
                if (group.size == 1) {
                    val c = group.first()
                    val maxStart = effectiveTrim(c, st.globalTrimEnabled, st.globalTrimMs).maxStartMs
                    newStarts[c.id] = if (maxStart > 200L) Random.nextLong(0L, maxStart) else 0L
                } else {
                    group.forEachIndexed { i, c ->
                        val maxStart = effectiveTrim(c, st.globalTrimEnabled, st.globalTrimMs).maxStartMs
                        val frac = i.toFloat() / (group.size - 1).toFloat()
                        newStarts[c.id] = (frac * maxStart).roundToLong()
                    }
                }
            }
            st.copy(
                clips = st.clips.map { it.copy(trimStartMs = newStarts[it.id] ?: it.trimStartMs) },
                statusMessage = "Spread trim windows evenly across all clips"
            )
        }
    }

    fun shuffleClipsNoAdjacent() {
        _uiState.update { st ->
            if (st.clips.size < 2) return@update st
            val pool = st.clips.shuffled().toMutableList()
            val result = mutableListOf<VideoClip>()
            while (pool.isNotEmpty()) {
                val prevKey = result.lastOrNull()?.sourceKey
                val pickIdx = if (prevKey != null) {
                    pool.indexOfFirst { it.sourceKey != prevKey }.takeIf { it >= 0 } ?: 0
                } else 0
                result.add(pool.removeAt(pickIdx))
            }
            st.copy(clips = result, statusMessage = "Shuffled clip order")
        }
        _seekRequestMs.value = 0L
    }

    // ---------- Format, Transitions, Captions & Word Styling ----------
    fun setAspectRatio(ratio: AspectRatioOption) {
        _uiState.update { it.copy(aspectRatio = ratio) }
    }

    fun setTransitionType(type: TransitionType) {
        _uiState.update { it.copy(transitionType = type) }
    }

    fun setTransitionDurationMs(ms: Long) {
        _uiState.update { it.copy(transitionDurationMs = ms.coerceIn(60L, 600L)) }
    }

    fun setCaptionText(text: String) {
        _uiState.update { it.copy(captionText = text) }
    }

    fun setSplitMode(mode: SplitMode) {
        _uiState.update { it.copy(splitMode = mode) }
    }

    fun setTextCase(mode: TextCaseMode) {
        _uiState.update { it.copy(textCase = mode) }
    }

    fun setPaintMode(mode: PaintMode) {
        _uiState.update { it.copy(paintMode = mode) }
    }

    fun selectBrushColor(colorArgb: Int) {
        _uiState.update { st ->
            st.copy(
                brushColorArgb = colorArgb,
                accentColorArgb = if (colorArgb != COLOR_WHITE_ARGB) colorArgb else st.accentColorArgb,
                paintMode = PaintMode.BRUSH
            )
        }
    }

    fun onWordChipClick(wordIndex: Int, segmentIndex: Int) {
        _uiState.update { st ->
            val currentMap = st.wordColors.toMutableMap()
            val (words, _) = parseCaptions(st.captionText, st.splitMode, st.textCase, st.wordColors, st.accentColorArgb)
            val currentColor = words.firstOrNull { it.index == wordIndex }?.colorArgb ?: COLOR_WHITE_ARGB

            val nextColor = when (st.paintMode) {
                PaintMode.TOGGLE_ACCENT -> if (currentColor == COLOR_WHITE_ARGB) st.accentColorArgb else COLOR_WHITE_ARGB
                PaintMode.BRUSH -> st.brushColorArgb
            }
            currentMap[wordIndex] = nextColor
            st.copy(wordColors = currentMap)
        }
        val tl = buildTimeline(_uiState.value)
        tl.entries.getOrNull(segmentIndex)?.let { _seekRequestMs.value = it.startTimeMs + 40L }
    }

    fun setAllWordsWhite() {
        _uiState.update { st ->
            val (words, _) = parseCaptions(st.captionText, st.splitMode, st.textCase, emptyMap(), st.accentColorArgb)
            val map = words.associate { it.index to COLOR_WHITE_ARGB }
            st.copy(wordColors = map)
        }
    }

    fun setAlternateWordsPink() {
        _uiState.update { st ->
            val (words, _) = parseCaptions(st.captionText, st.splitMode, st.textCase, emptyMap(), st.accentColorArgb)
            val map = words.associate { w ->
                w.index to if (w.index % 2 == 1) st.accentColorArgb else COLOR_WHITE_ARGB
            }
            st.copy(wordColors = map)
        }
    }

    // ---------- Typography & Custom Font Import ----------
    fun setFontId(fontId: String) {
        _uiState.update { it.copy(style = it.style.copy(fontId = fontId)) }
    }

    fun setBold(bold: Boolean) {
        _uiState.update { it.copy(style = it.style.copy(isBold = bold)) }
    }

    fun setItalic(italic: Boolean) {
        _uiState.update { it.copy(style = it.style.copy(isItalic = italic)) }
    }

    fun setFontSize(sizePx: Float) {
        _uiState.update { it.copy(style = it.style.copy(fontSizePx = sizePx.coerceIn(48f, 240f))) }
    }

    fun setPosY(percent: Float) {
        _uiState.update { it.copy(style = it.style.copy(posYPercent = percent.coerceIn(15f, 85f))) }
    }

    fun setShadowStrength(strength: Float) {
        _uiState.update { it.copy(style = it.style.copy(shadowStrength = strength.coerceIn(0f, 100f))) }
    }

    fun setLetterSpacing(em: Float) {
        _uiState.update { it.copy(style = it.style.copy(letterSpacingEm = em.coerceIn(-0.08f, 0.25f))) }
    }

    fun setPopAnim(enabled: Boolean) {
        _uiState.update { it.copy(style = it.style.copy(popAnim = enabled)) }
    }

    fun setDimBackground(enabled: Boolean) {
        _uiState.update { it.copy(style = it.style.copy(dimBackground = enabled)) }
    }

    fun importCustomFont(uri: Uri) {
        viewModelScope.launch {
            val name = queryFileName(uri) ?: "CustomFont.ttf"
            val fontOpt = withContext(Dispatchers.IO) {
                FontManager.importCustomFont(getApplication(), uri, name)
            }
            if (fontOpt != null) {
                _uiState.update { st ->
                    st.copy(
                        availableFonts = st.availableFonts + fontOpt,
                        style = st.style.copy(fontId = fontOpt.id),
                        statusMessage = "Loaded font: ${fontOpt.displayName}"
                    )
                }
            } else {
                postStatus("Could not load font file. Please pick a valid .ttf or .otf file.")
            }
        }
    }

    // ---------- Center Focus Point ----------
    fun setFocusEnabled(enabled: Boolean) {
        _uiState.update { it.copy(focus = it.focus.copy(enabled = enabled)) }
        if (enabled && _uiState.value.focus.mode == FocusMode.EMOJI) {
            preloadFocusEmoji(_uiState.value.focus.emoji)
        }
    }

    fun setFocusMode(mode: FocusMode) {
        _uiState.update { it.copy(focus = it.focus.copy(mode = mode)) }
        if (mode == FocusMode.EMOJI) {
            preloadFocusEmoji(_uiState.value.focus.emoji)
        }
    }

    fun setFocusEmoji(rawInput: String, autoEnable: Boolean = false) {
        val primary = EmojiCache.extractPrimaryEmoji(rawInput)
        _uiState.update { st ->
            st.copy(
                focus = st.focus.copy(
                    enabled = if (autoEnable) true else st.focus.enabled,
                    mode = if (autoEnable) FocusMode.EMOJI else st.focus.mode,
                    emoji = primary
                )
            )
        }
        preloadFocusEmoji(primary)
    }

    fun setFocusSize(sizePx: Float) {
        _uiState.update { it.copy(focus = it.focus.copy(sizePx = sizePx.coerceIn(48f, 240f))) }
    }

    fun setFocusCaptionGap(gapPx: Float) {
        _uiState.update { it.copy(focus = it.focus.copy(captionGapPx = gapPx.coerceIn(12f, 200f))) }
    }

    fun setFocusPulse(pulse: Boolean) {
        _uiState.update { it.copy(focus = it.focus.copy(pulse = pulse)) }
    }

    fun setFocusGlow(glow: Boolean) {
        _uiState.update { it.copy(focus = it.focus.copy(glow = glow)) }
    }

    fun setFocusGlowColor(colorArgb: Int) {
        _uiState.update { it.copy(focus = it.focus.copy(glowColorArgb = colorArgb)) }
    }

    // ---------- Export Settings & Media3 Hardware MP4 Export ----------
    fun setExportQuality(shortSidePx: Int) {
        _uiState.update { it.copy(exportConfig = it.exportConfig.copy(shortSidePx = shortSidePx)) }
    }

    fun setKeepClipAudio(keep: Boolean) {
        _uiState.update { it.copy(exportConfig = it.exportConfig.copy(keepClipAudio = keep)) }
    }

    fun startExport() {
        val current = _uiState.value
        if (current.clips.isEmpty()) {
            postStatus("Import at least one video clip before exporting.")
            return
        }
        if (current.exportState is ExportProgressState.Running) return

        exportJob = viewModelScope.launch {
            _uiState.update { it.copy(exportState = ExportProgressState.Running(0.01f, "Starting hardware encoder…")) }
            try {
                val result = VideoExporter.exportToGallery(
                    context = getApplication(),
                    state = current,
                    onProgress = { pct, label ->
                        _uiState.update { it.copy(exportState = ExportProgressState.Running(pct, label)) }
                    }
                )
                _uiState.update {
                    it.copy(
                        exportState = ExportProgressState.Success(result.savedDisplayPath, result.durationMs),
                        statusMessage = "Exported to ${result.savedDisplayPath}"
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        exportState = ExportProgressState.Idle,
                        statusMessage = "Export cancelled"
                    )
                }
            } catch (err: Throwable) {
                _uiState.update {
                    it.copy(
                        exportState = ExportProgressState.Error(err.localizedMessage ?: "Export failed")
                    )
                }
            }
        }
    }

    fun cancelExport() {
        exportJob?.cancel()
        exportJob = null
    }

    fun dismissExportDialog() {
        _uiState.update { it.copy(exportState = ExportProgressState.Idle) }
    }
}
