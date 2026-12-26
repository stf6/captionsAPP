package com.captionsapp.studio.viewmodel

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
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

    // ---------- Multi-Clip Native Import ----------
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

                        val clip = probeClip(uri)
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

    // Detects BOTH opening PTS gaps AND baked-in static/thumbnail skip-frame holds (common in
    // downloaded social-media clips where frames 1..N are tiny identical poster frames).
    private fun detectSafeStartMs(uri: Uri, totalDurationMs: Long, targetTrimDurMs: Long): Long {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(getApplication(), uri, null)
            var videoTrackIdx = -1
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("video/")) {
                    videoTrackIdx = i
                    break
                }
            }
            if (videoTrackIdx < 0) return 0L
            extractor.selectTrack(videoTrackIdx)

            data class SampleInfo(val ptsUs: Long, val sizeBytes: Long)
            val samples = mutableListOf<SampleInfo>()
            repeat(24) {
                val ts = extractor.sampleTime
                if (ts < 0L) return@repeat
                val sz = extractor.sampleSize
                samples.add(SampleInfo(ts, sz))
                if (!extractor.advance()) return@repeat
            }

            if (samples.isEmpty()) return 0L
            val sorted = samples.sortedBy { it.ptsUs }
            val firstMs = (sorted.first().ptsUs / 1000L).coerceAtLeast(0L)
            val maxAllowedStart = max(0L, totalDurationMs - targetTrimDurMs)

            var safeStart = if (firstMs in 40L..700L) firstMs else 0L

            // 1. Check for opening timestamp gaps > 85ms
            for (i in 0 until min(5, sorted.lastIndex)) {
                val gapMs = (sorted[i + 1].ptsUs - sorted[i].ptsUs) / 1000L
                val nextMs = sorted[i + 1].ptsUs / 1000L
                if (gapMs > 85L && nextMs <= 900L) {
                    safeStart = max(safeStart, nextMs)
                }
            }

            // 2. Check for opening frozen-thumbnail skip-frame run (frame 0 is an I-frame,
            //    followed by multiple tiny < 550B identical-frame P-slices before motion begins)
            var skipRunEndMs = 0L
            var skipCount = 0
            for (i in 1 until sorted.size) {
                val s = sorted[i]
                val sMs = s.ptsUs / 1000L
                if (sMs > 900L) break
                if (s.sizeBytes in 1L..550L) {
                    skipCount += 1
                    skipRunEndMs = sMs
                } else {
                    if (skipCount >= 3 && s.sizeBytes >= 1400L) {
                        safeStart = max(safeStart, sMs)
                    }
                    break
                }
            }
            if (skipCount >= 3 && skipRunEndMs > safeStart) {
                safeStart = max(safeStart, skipRunEndMs)
            }

            safeStart.coerceIn(0L, maxAllowedStart)
        } catch (_: Throwable) {
            0L
        } finally {
            try {
                extractor.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun probeClip(uri: Uri): VideoClip? {
        val appCtx = getApplication<Application>()
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(appCtx, uri)
            val durMs = (retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 1000L).coerceAtLeast(250L)
            val rawW = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val rawH = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val (w, h) = if (rot == 90 || rot == 270) rawH to rawW else rawW to rawH

            if (w <= 0 || h <= 0) return null

            val defaultDur = min(_uiState.value.globalTrimMs, durMs)
            val safeStartMs = detectSafeStartMs(uri, durMs, defaultDur)

            val sampleUs = max(safeStartMs * 1000L, min(300_000L, durMs * 250L))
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
                durationMs = durMs,
                width = w,
                height = h,
                trimStartMs = safeStartMs,
                trimDurationMs = defaultDur,
                customDurationMs = null,
                zoom = 1f,
                panX = 0f,
                panY = 0f,
                thumbnail = thumb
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

    // Adjusts an individual clip's length directly — works even when global Auto-Trim All is ON!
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

    // Sets zoom so the ENTIRE video fits cleanly inside the current aspect ratio without cropping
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

    // ---------- Center Focus Point (iOS Style Emoji / Dot / Ring) ----------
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
