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
import com.captionsapp.studio.engine.AmbientAudioSynth
import com.captionsapp.studio.engine.EmojiCache
import com.captionsapp.studio.engine.FontManager
import com.captionsapp.studio.engine.PresetStore
import com.captionsapp.studio.engine.VideoExporter
import com.captionsapp.studio.engine.VoiceTranscriber
import androidx.compose.ui.graphics.Color as ComposeColor
import com.captionsapp.studio.model.AmbientPreset
import com.captionsapp.studio.ui.theme.AppAccentState
import com.captionsapp.studio.model.BodyVfxType
import com.captionsapp.studio.model.AspectRatioOption
import com.captionsapp.studio.model.CanvasBackgroundConfig
import com.captionsapp.studio.model.CanvasBackgroundType
import com.captionsapp.studio.model.CaptionStyle
import com.captionsapp.studio.model.DepthMaskConfig
import com.captionsapp.studio.model.FocusPointConfig
import com.captionsapp.studio.model.HypnoOverlayConfig
import com.captionsapp.studio.model.BUILTIN_FONTS
import com.captionsapp.studio.model.BUILTIN_STYLE_PRESETS
import com.captionsapp.studio.model.COLOR_WHITE_ARGB
import com.captionsapp.studio.model.CaptionTimingMode
import com.captionsapp.studio.model.EditorUiState
import com.captionsapp.studio.model.ExportProgressState
import com.captionsapp.studio.model.FocusMode
import com.captionsapp.studio.model.HypnoBlendMode
import com.captionsapp.studio.model.HypnoOverlayType
import com.captionsapp.studio.model.PaintMode
import com.captionsapp.studio.model.SplitMode
import com.captionsapp.studio.model.StylePreset
import com.captionsapp.studio.model.TextAnimationType
import com.captionsapp.studio.model.TextCaseMode
import com.captionsapp.studio.model.TextDesignStyle
import com.captionsapp.studio.model.TextGradientTheme
import com.captionsapp.studio.model.TextTemplatePreset
import com.captionsapp.studio.model.TimedWord
import com.captionsapp.studio.model.TransitionType
import com.captionsapp.studio.model.WatermarkAnimation
import com.captionsapp.studio.model.WatermarkBlendMode
import com.captionsapp.studio.model.WatermarkItem
import com.captionsapp.studio.model.VideoClip
import com.captionsapp.studio.model.buildTimeline
import com.captionsapp.studio.model.computeCoverBaseScales
import com.captionsapp.studio.model.effectiveTrim
import com.captionsapp.studio.model.findEntryAt
import com.captionsapp.studio.model.hasMatchingNormalizedSlice
import com.captionsapp.studio.model.isEligibleForAutoSlice
import com.captionsapp.studio.model.parseCaptions
import com.captionsapp.studio.model.resolveAspectRatioFloat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.random.Random

class EditorViewModel(application: Application) : AndroidViewModel(application) {

    private data class SliceCacheKey(
        val sourceKey: String,
        val startMs: Long,
        val durationMs: Long,
        val keepAudio: Boolean
    )

    private data class AutoSavePayload(
        val snapshot: StylePreset,
        val activePresetId: String?
    )

    private val _uiState = MutableStateFlow(EditorUiState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    private val _focusEmojiBitmap = MutableStateFlow<Bitmap?>(null)
    val focusEmojiBitmap: StateFlow<Bitmap?> = _focusEmojiBitmap.asStateFlow()

    private val _seekRequestMs = MutableStateFlow<Long?>(null)
    val seekRequestMs: StateFlow<Long?> = _seekRequestMs.asStateFlow()

    private data class UndoSnapshot(
        val captionText: String,
        val splitMode: SplitMode,
        val wordsPerClip: Int,
        val textCase: TextCaseMode,
        val wordColors: Map<Int, Int>,
        val accentColorArgb: Int,
        val style: CaptionStyle,
        val focus: FocusPointConfig,
        val hypno: HypnoOverlayConfig,
        val depth: DepthMaskConfig,
        val watermarks: List<WatermarkItem>,
        val transitionType: TransitionType,
        val transitionDurationMs: Long,
        val aspectRatio: AspectRatioOption,
        val canvasBackground: CanvasBackgroundConfig
    )

    private val undoStack = ArrayDeque<UndoSnapshot>()
    private val redoStack = ArrayDeque<UndoSnapshot>()
    private var lastUndoCaptureMs = 0L
    private var lastObservedSnapshot: UndoSnapshot? = null
    private var suppressUndoRecord = false

    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()
    private val _canRedo = MutableStateFlow(false)
    val canRedo: StateFlow<Boolean> = _canRedo.asStateFlow()

    private fun captureUndoSnapshot(st: EditorUiState) = UndoSnapshot(
        captionText = st.captionText,
        splitMode = st.splitMode,
        wordsPerClip = st.wordsPerClip,
        textCase = st.textCase,
        wordColors = st.wordColors,
        accentColorArgb = st.accentColorArgb,
        style = st.style,
        focus = st.focus,
        hypno = st.hypno,
        depth = st.depth,
        watermarks = st.watermarks,
        transitionType = st.transitionType,
        transitionDurationMs = st.transitionDurationMs,
        aspectRatio = st.aspectRatio,
        canvasBackground = st.canvasBackground
    )

    private var exportJob: Job? = null
    private var bgOptimizerJob: Job? = null
    private var voiceJob: Job? = null
    private var isPreviewPlaying: Boolean = false
    private val failedSliceKeys = mutableSetOf<SliceCacheKey>()
    private var rawDetectedVoiceWords: List<TimedWord> = emptyList()

    init {
        clearStaleSliceCacheFiles()
        restorePersistedStyleAndObserveAutoSave()
        observeUndoHistory()
    }

    private fun observeUndoHistory() {
        viewModelScope.launch {
            _uiState.collect { st ->
                val cur = captureUndoSnapshot(st)
                if (suppressUndoRecord) {
                    lastObservedSnapshot = cur
                    return@collect
                }
                val prev = lastObservedSnapshot
                if (prev == null) {
                    lastObservedSnapshot = cur
                    return@collect
                }
                if (prev != cur) {
                    val now = System.currentTimeMillis()
                    if (now - lastUndoCaptureMs >= 420L || undoStack.isEmpty()) {
                        undoStack.addLast(prev)
                        if (undoStack.size > 35) undoStack.removeFirst()
                        redoStack.clear()
                        _canUndo.value = undoStack.isNotEmpty()
                        _canRedo.value = false
                    }
                    lastUndoCaptureMs = now
                    lastObservedSnapshot = cur
                }
            }
        }
    }

    fun undo() {
        val prev = undoStack.removeLastOrNull() ?: return
        val cur = captureUndoSnapshot(_uiState.value)
        redoStack.addLast(cur)
        if (redoStack.size > 35) redoStack.removeFirst()
        suppressUndoRecord = true
        _uiState.update { st ->
            st.copy(
                captionText = prev.captionText,
                splitMode = prev.splitMode,
                wordsPerClip = prev.wordsPerClip,
                textCase = prev.textCase,
                wordColors = prev.wordColors,
                accentColorArgb = prev.accentColorArgb,
                style = prev.style,
                focus = prev.focus,
                hypno = prev.hypno,
                depth = prev.depth,
                watermarks = prev.watermarks,
                transitionType = prev.transitionType,
                transitionDurationMs = prev.transitionDurationMs,
                aspectRatio = prev.aspectRatio,
                canvasBackground = prev.canvasBackground,
                activePresetId = null
            )
        }
        lastObservedSnapshot = prev
        suppressUndoRecord = false
        _canUndo.value = undoStack.isNotEmpty()
        _canRedo.value = redoStack.isNotEmpty()
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        val cur = captureUndoSnapshot(_uiState.value)
        undoStack.addLast(cur)
        if (undoStack.size > 35) undoStack.removeFirst()
        suppressUndoRecord = true
        _uiState.update { st ->
            st.copy(
                captionText = next.captionText,
                splitMode = next.splitMode,
                wordsPerClip = next.wordsPerClip,
                textCase = next.textCase,
                wordColors = next.wordColors,
                accentColorArgb = next.accentColorArgb,
                style = next.style,
                focus = next.focus,
                hypno = next.hypno,
                depth = next.depth,
                watermarks = next.watermarks,
                transitionType = next.transitionType,
                transitionDurationMs = next.transitionDurationMs,
                aspectRatio = next.aspectRatio,
                canvasBackground = next.canvasBackground,
                activePresetId = null
            )
        }
        lastObservedSnapshot = next
        suppressUndoRecord = false
        _canUndo.value = undoStack.isNotEmpty()
        _canRedo.value = redoStack.isNotEmpty()
    }

    private fun extractStyleSnapshot(
        st: EditorUiState,
        id: String = "last_style",
        name: String = "Last Style"
    ): StylePreset {
        val safeAmbientPreset = if (st.ambient.preset == AmbientPreset.CUSTOM) {
            AmbientPreset.NONE
        } else {
            st.ambient.preset
        }
        return StylePreset(
            id = id,
            name = name,
            isBuiltIn = false,
            accentColorArgb = st.accentColorArgb,
            splitMode = st.splitMode,
            wordsPerClip = st.wordsPerClip,
            textCase = st.textCase,
            style = st.style,
            focus = st.focus,
            hypno = st.hypno,
            depth = st.depth,
            transitionType = st.transitionType,
            transitionDurationMs = st.transitionDurationMs,
            ambientPreset = safeAmbientPreset,
            ambientVolume = st.ambient.volume,
            ambientFadeEdges = st.ambient.fadeEdges,
            watermarks = st.watermarks,
            canvasBackground = st.canvasBackground
        )
    }

    private fun restorePersistedStyleAndObserveAutoSave() {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val (customFonts, userPresets, lastStyle) = withContext(Dispatchers.IO) {
                val fonts = FontManager.loadSavedCustomFonts(app)
                val presets = PresetStore.loadUserPresets(app)
                val restored = PresetStore.loadLastStyle(app)
                Triple(fonts, presets, restored)
            }
            val savedAppAccent = withContext(Dispatchers.IO) {
                PresetStore.loadAppAccentArgb(app)
            }
            AppAccentState = ComposeColor(savedAppAccent)
            val voiceModelReady = withContext(Dispatchers.IO) {
                VoiceTranscriber.isModelReady(app)
            }

            val allFonts = BUILTIN_FONTS + customFonts
            val allPresets = BUILTIN_STYLE_PRESETS + userPresets

            _uiState.update { st ->
                val base = st.copy(
                    availableFonts = allFonts,
                    savedPresets = allPresets,
                    appAccentArgb = savedAppAccent,
                    voice = st.voice.copy(modelReady = voiceModelReady)
                )
                if (lastStyle != null) {
                    val snap = lastStyle.snapshot
                    val resolvedFontId = if (allFonts.any { it.id == snap.style.fontId }) {
                        snap.style.fontId
                    } else {
                        "libre_baskerville"
                    }
                    val validActiveId = lastStyle.activePresetId?.takeIf { id -> allPresets.any { it.id == id } }
                    base.copy(
                        activePresetId = validActiveId,
                        accentColorArgb = snap.accentColorArgb,
                        brushColorArgb = snap.accentColorArgb,
                        splitMode = snap.splitMode,
                        wordsPerClip = snap.wordsPerClip.coerceIn(1, 12),
                        textCase = snap.textCase,
                        style = snap.style.copy(fontId = resolvedFontId),
                        focus = snap.focus,
                        hypno = snap.hypno,
                        depth = snap.depth,
                        transitionType = snap.transitionType,
                        transitionDurationMs = snap.transitionDurationMs,
                        watermarks = snap.watermarks,
                        canvasBackground = snap.canvasBackground,
                        ambient = base.ambient.copy(
                            preset = snap.ambientPreset,
                            volume = snap.ambientVolume,
                            fadeEdges = snap.ambientFadeEdges
                        )
                    )
                } else {
                    base
                }
            }

            val currentAfterRestore = _uiState.value
            preloadFocusEmoji(currentAfterRestore.focus.emoji)
            if (currentAfterRestore.ambient.preset != AmbientPreset.NONE &&
                currentAfterRestore.ambient.preset != AmbientPreset.CUSTOM
            ) {
                prepareAmbientPreviewWav(currentAfterRestore.ambient.preset)
            }

            _uiState
                .map { AutoSavePayload(extractStyleSnapshot(it), it.activePresetId) }
                .distinctUntilChanged()
                .drop(1)
                .collectLatest { payload ->
                    delay(450L)
                    withContext(Dispatchers.IO) {
                        PresetStore.saveLastStyle(app, payload.snapshot, payload.activePresetId)
                    }
                }
        }
    }

    private fun prepareAmbientPreviewWav(preset: AmbientPreset) {
        if (preset == AmbientPreset.NONE || preset == AmbientPreset.CUSTOM) return
        viewModelScope.launch {
            val wav = AmbientAudioSynth.getOrGeneratePreviewLoopWav(getApplication(), preset)
            if (wav != null && _uiState.value.ambient.preset == preset) {
                _uiState.update { it.copy(ambientPreviewUri = Uri.fromFile(wav)) }
            }
        }
    }

    // ---------- Offline Whisper base.en Voice-to-Caption AI (Separate Audio OR Video Audio) ----------
    private fun probeAudioTrackDurationMs(uri: Uri): Long? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(getApplication(), uri, null)
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    val durUs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) {
                        fmt.getLong(MediaFormat.KEY_DURATION)
                    } else {
                        0L
                    }
                    if (durUs > 0L) return durUs / 1000L
                    val mmr = MediaMetadataRetriever()
                    return try {
                        mmr.setDataSource(getApplication(), uri)
                        mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 1000L
                    } finally {
                        try {
                            mmr.release()
                        } catch (_: Throwable) {
                        }
                    }
                }
            }
            null
        } catch (_: Throwable) {
            null
        } finally {
            try {
                extractor.release()
            } catch (_: Throwable) {
            }
        }
    }

    fun pickVoiceFromAudioFile(uri: Uri) {
        loadVoiceSource(uri = uri, isVideo = false, clipId = null, explicitName = null)
    }

    fun pickVoiceFromVideoFile(uri: Uri) {
        loadVoiceSource(uri = uri, isVideo = true, clipId = null, explicitName = null)
    }

    fun pickVoiceFromImportedClip(clipId: String) {
        val clip = _uiState.value.clips.firstOrNull { it.id == clipId } ?: return
        loadVoiceSource(uri = clip.uri, isVideo = true, clipId = clip.id, explicitName = clip.displayName)
    }

    private fun loadVoiceSource(uri: Uri, isVideo: Boolean, clipId: String?, explicitName: String?) {
        viewModelScope.launch {
            try {
                getApplication<Application>().contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Throwable) {
            }

            val durMs = withContext(Dispatchers.IO) { probeAudioTrackDurationMs(uri) }
            if (durMs == null) {
                postStatus(
                    if (isVideo) "That video has no audio track to transcribe."
                    else "Could not read audio track from that file."
                )
                return@launch
            }

            val name = explicitName ?: queryFileName(uri) ?: if (isVideo) "Video Audio" else "Voiceover Audio"
            rawDetectedVoiceWords = emptyList()
            _uiState.update { st ->
                st.copy(
                    voice = st.voice.copy(
                        sourceUri = uri,
                        sourceDisplayName = name,
                        sourceIsVideo = isVideo,
                        sourceClipId = clipId,
                        sourceDurationMs = durMs,
                        includeInMix = true,
                        timedWords = emptyList(),
                        timingMode = CaptionTimingMode.CLIP_SYNCED,
                        statusText = "Ready to transcribe (${"%.1f".format(durMs / 1000f)}s)"
                    ),
                    statusMessage = "Loaded voice source: $name"
                )
            }
        }
    }

    fun clearVoiceSource() {
        cancelVoiceWork()
        rawDetectedVoiceWords = emptyList()
        _uiState.update { st ->
            st.copy(
                voice = st.voice.copy(
                    sourceUri = null,
                    sourceDisplayName = "",
                    sourceIsVideo = false,
                    sourceClipId = null,
                    sourceDurationMs = 0L,
                    timedWords = emptyList(),
                    timingMode = CaptionTimingMode.CLIP_SYNCED,
                    statusText = ""
                ),
                statusMessage = "Cleared voice track"
            )
        }
    }

    fun setVoiceIncludeInMix(include: Boolean) {
        _uiState.update { it.copy(voice = it.voice.copy(includeInMix = include)) }
    }

    fun setVoiceVolume(volume: Float) {
        _uiState.update { it.copy(voice = it.voice.copy(volume = volume.coerceIn(10f, 100f))) }
    }

    fun setCaptionTimingMode(mode: CaptionTimingMode) {
        val st = _uiState.value
        if (mode == CaptionTimingMode.VOICE_SYNCED && st.voice.timedWords.isEmpty()) {
            postStatus("Transcribe a voice or video audio track first to enable Voice-Synced timing.")
            return
        }
        _uiState.update { it.copy(voice = it.voice.copy(timingMode = mode)) }
    }

    fun setActiveWordHighlight(enabled: Boolean) {
        _uiState.update { it.copy(voice = it.voice.copy(activeWordHighlight = enabled)) }
    }

    fun setKeepMyScriptOnTranscribe(keep: Boolean) {
        _uiState.update { it.copy(voice = it.voice.copy(keepMyScriptOnTranscribe = keep)) }
    }

    fun downloadOfflineVoiceModel() {
        val v = _uiState.value.voice
        if (v.isDownloadingModel || v.isTranscribing) return

        voiceJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    voice = it.voice.copy(
                        isDownloadingModel = true,
                        progress = 0.02f,
                        statusText = "Starting Whisper base.en download…"
                    )
                )
            }
            try {
                VoiceTranscriber.ensureModelDownloaded(getApplication()) { p, msg ->
                    _uiState.update {
                        it.copy(voice = it.voice.copy(progress = p.coerceIn(0f, 1f), statusText = msg))
                    }
                }
                _uiState.update {
                    it.copy(
                        voice = it.voice.copy(
                            modelReady = true,
                            isDownloadingModel = false,
                            progress = 1f,
                            statusText = "Whisper base.en ready"
                        ),
                        statusMessage = "Offline Whisper base.en installed!"
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        voice = it.voice.copy(
                            isDownloadingModel = false,
                            progress = 0f,
                            statusText = "Download cancelled"
                        )
                    )
                }
            } catch (err: Throwable) {
                _uiState.update {
                    it.copy(
                        voice = it.voice.copy(
                            isDownloadingModel = false,
                            progress = 0f,
                            statusText = "Download error: ${err.localizedMessage ?: "check internet"}"
                        ),
                        statusMessage = "Could not download Whisper model: ${err.localizedMessage ?: "error"}"
                    )
                }
            }
        }
    }

    fun transcribeSelectedVoice() {
        val current = _uiState.value
        val v = current.voice
        if (v.isDownloadingModel || v.isTranscribing) return
        val sourceUri = v.sourceUri
        if (sourceUri == null) {
            postStatus("Pick an audio clip or video audio source first.")
            return
        }

        pauseBackgroundOptimizer()

        voiceJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    voice = it.voice.copy(
                        isTranscribing = true,
                        progress = 0.02f,
                        statusText = "Preparing Whisper transcription…"
                    )
                )
            }
            try {
                val res = VoiceTranscriber.transcribeMediaUri(
                    context = getApplication(),
                    uri = sourceUri,
                    onProgress = { p, msg ->
                        _uiState.update {
                            it.copy(voice = it.voice.copy(progress = p.coerceIn(0f, 1f), statusText = msg))
                        }
                    }
                )

                if (res.words.isEmpty()) {
                    _uiState.update {
                        it.copy(
                            voice = it.voice.copy(
                                modelReady = true,
                                isTranscribing = false,
                                progress = 0f,
                                statusText = "No English speech detected in this audio."
                            ),
                            statusMessage = "No spoken English words were detected."
                        )
                    }
                    return@launch
                }

                rawDetectedVoiceWords = res.words
                val stNow = _uiState.value
                val keepScript = stNow.voice.keepMyScriptOnTranscribe && stNow.captionText.isNotBlank()

                val finalTimedWords = if (keepScript) {
                    VoiceTranscriber.alignScriptToTimedWords(
                        scriptText = stNow.captionText,
                        detectedWords = res.words,
                        fallbackDurationMs = res.audioDurationMs
                    )
                } else {
                    res.words
                }

                val finalCaptionText = if (keepScript) stNow.captionText else res.transcriptText
                val finalDurMs = max(stNow.voice.sourceDurationMs, res.audioDurationMs)

                _uiState.update { st ->
                    st.copy(
                        captionText = finalCaptionText,
                        wordColors = if (keepScript) st.wordColors else emptyMap(),
                        voice = st.voice.copy(
                            modelReady = true,
                            isTranscribing = false,
                            progress = 1f,
                            sourceDurationMs = finalDurMs,
                            timedWords = finalTimedWords,
                            timingMode = CaptionTimingMode.VOICE_SYNCED,
                            statusText = if (keepScript) {
                                "Aligned ${finalTimedWords.size} script words to Whisper!"
                            } else {
                                "Whisper synced ${finalTimedWords.size} words!"
                            }
                        ),
                        statusMessage = "Whisper transcribed ${finalTimedWords.size} words → Voice-Synced active"
                    )
                }
                _seekRequestMs.value = 0L
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        voice = it.voice.copy(
                            isTranscribing = false,
                            progress = 0f,
                            statusText = "Transcription cancelled"
                        )
                    )
                }
            } catch (err: Throwable) {
                _uiState.update {
                    it.copy(
                        voice = it.voice.copy(
                            isTranscribing = false,
                            progress = 0f,
                            statusText = "Error: ${err.localizedMessage ?: "transcription failed"}"
                        ),
                        statusMessage = "Transcription failed: ${err.localizedMessage ?: "error"}"
                    )
                }
            } finally {
                scheduleBackgroundOptimizer(debounceMs = 400L)
            }
        }
    }

    fun realignScriptToVoice() {
        val st = _uiState.value
        val baseWords = rawDetectedVoiceWords.ifEmpty { st.voice.timedWords }
        if (baseWords.isEmpty()) {
            postStatus("Transcribe a voice track first before aligning your script.")
            return
        }
        if (st.captionText.isBlank()) {
            postStatus("Type or paste your script in Caption Script first.")
            return
        }
        val aligned = VoiceTranscriber.alignScriptToTimedWords(
            scriptText = st.captionText,
            detectedWords = baseWords,
            fallbackDurationMs = st.voice.sourceDurationMs
        )
        _uiState.update {
            it.copy(
                voice = it.voice.copy(
                    timedWords = aligned,
                    timingMode = CaptionTimingMode.VOICE_SYNCED,
                    statusText = "Script locked (${aligned.size} words aligned)"
                ),
                statusMessage = "Aligned ${aligned.size} script words to voice timing"
            )
        }
    }

    fun cancelVoiceWork() {
        voiceJob?.cancel()
        voiceJob = null
    }

    // ---------- 1-Tap Saved Style Presets ----------
    fun applyStylePreset(preset: StylePreset) {
        _uiState.update { st ->
            val resolvedFontId = if (st.availableFonts.any { it.id == preset.style.fontId }) {
                preset.style.fontId
            } else {
                "libre_baskerville"
            }
            val nextAmbientPreviewUri = when (preset.ambientPreset) {
                AmbientPreset.NONE -> null
                AmbientPreset.CUSTOM -> st.ambient.customUri
                else -> if (st.ambient.preset == preset.ambientPreset) st.ambientPreviewUri else null
            }
            st.copy(
                activePresetId = preset.id,
                accentColorArgb = preset.accentColorArgb,
                brushColorArgb = preset.accentColorArgb,
                splitMode = preset.splitMode,
                wordsPerClip = if (preset.splitMode == SplitMode.LINES) st.wordsPerClip else preset.wordsPerClip.coerceIn(1, 12),
                textCase = preset.textCase,
                style = preset.style.copy(fontId = resolvedFontId),
                focus = preset.focus,
                hypno = preset.hypno,
                depth = preset.depth,
                transitionType = preset.transitionType,
                transitionDurationMs = preset.transitionDurationMs,
                watermarks = if (preset.watermarks.isNotEmpty()) preset.watermarks else st.watermarks,
                canvasBackground = preset.canvasBackground,
                ambient = st.ambient.copy(
                    preset = preset.ambientPreset,
                    volume = preset.ambientVolume,
                    fadeEdges = preset.ambientFadeEdges
                ),
                ambientPreviewUri = nextAmbientPreviewUri,
                isAuditioningAudio = if (preset.ambientPreset == AmbientPreset.NONE) false else st.isAuditioningAudio,
                statusMessage = "Applied preset: ${preset.name}"
            )
        }

        if (preset.focus.enabled && preset.focus.mode == FocusMode.EMOJI) {
            preloadFocusEmoji(preset.focus.emoji)
        }
        if (preset.ambientPreset != AmbientPreset.NONE && preset.ambientPreset != AmbientPreset.CUSTOM) {
            prepareAmbientPreviewWav(preset.ambientPreset)
        }
    }

    fun saveCurrentStyleAsPreset(rawName: String) {
        val st = _uiState.value
        val userCount = st.savedPresets.count { !it.isBuiltIn }
        val cleanName = rawName.trim().ifEmpty { "My Style #${userCount + 1}" }.take(28)
        val newId = "user_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(4)}"
        val newPreset = extractStyleSnapshot(st, id = newId, name = cleanName)

        val updatedList = st.savedPresets + newPreset
        _uiState.update {
            it.copy(
                savedPresets = updatedList,
                activePresetId = newId,
                statusMessage = "Saved preset: $cleanName"
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            PresetStore.saveUserPresets(getApplication(), updatedList)
        }
    }

    fun deleteStylePreset(presetId: String) {
        val st = _uiState.value
        val target = st.savedPresets.firstOrNull { it.id == presetId } ?: return
        if (target.isBuiltIn) return

        val updatedList = st.savedPresets.filterNot { it.id == presetId }
        _uiState.update {
            it.copy(
                savedPresets = updatedList,
                activePresetId = if (it.activePresetId == presetId) null else it.activePresetId,
                statusMessage = "Deleted preset: ${target.name}"
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            PresetStore.saveUserPresets(getApplication(), updatedList)
        }
    }

    private fun clearStaleSliceCacheFiles() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                File(getApplication<Application>().cacheDir, "slices").listFiles()?.forEach { it.delete() }
            } catch (_: Throwable) {
            }
        }
    }

    fun requestSeekTo(timeMs: Long) {
        _seekRequestMs.value = timeMs.coerceAtLeast(0L)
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

    fun setPreviewPlaying(playing: Boolean) {
        isPreviewPlaying = playing
        if (playing) {
            pauseBackgroundOptimizer()
        } else {
            scheduleBackgroundOptimizer(debounceMs = 350L)
        }
    }

    // ---------- Instant Multi-Clip Import + Dynamic Trim-Slice Background Optimizer ----------
    fun importVideos(uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (_uiState.value.isImporting) return

        pauseBackgroundOptimizer()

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

                        val clip = probeClipFast(uri)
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
                val importedLongSingle = st.clips.isEmpty() && newClips.any { it.durationMs >= 30_000L }
                val disableAutoTrim = importedLongSingle && st.globalTrimEnabled
                val finalNewClips = if (disableAutoTrim) {
                    newClips.map { c ->
                        c.copy(
                            trimStartMs = 0L,
                            trimDurationMs = c.durationMs,
                            introChecked = true
                        )
                    }
                } else {
                    newClips
                }
                st.copy(
                    clips = st.clips + finalNewClips,
                    globalTrimEnabled = if (disableAutoTrim) false else st.globalTrimEnabled,
                    loopClipsToCaptions = if (disableAutoTrim) false else st.loopClipsToCaptions,
                    isImporting = false,
                    importStatus = "",
                    statusMessage = when {
                        disableAutoTrim -> "Imported long video — switched to Full-Length mode"
                        failedCount > 0 -> "Imported ${finalNewClips.size} clips ($failedCount unsupported)"
                        else -> "Imported ${finalNewClips.size} clip${if (finalNewClips.size == 1) "" else "s"}"
                    }
                )
            }

            scheduleBackgroundOptimizer(debounceMs = 300L)
        }
    }

    fun setAutoOptimizeClips(enabled: Boolean) {
        _uiState.update { it.copy(autoOptimizeClips = enabled) }
        if (enabled) {
            failedSliceKeys.clear()
            scheduleBackgroundOptimizer(debounceMs = 200L)
        } else {
            pauseBackgroundOptimizer()
            _uiState.update { it.copy(backgroundOptimizeStatus = "") }
        }
    }

    private fun pauseBackgroundOptimizer() {
        bgOptimizerJob?.cancel()
        bgOptimizerJob = null
    }

    private fun scheduleBackgroundOptimizer(debounceMs: Long = 500L) {
        val st = _uiState.value
        if (!st.autoOptimizeClips || isPreviewPlaying || st.isImporting ||
            st.voice.isTranscribing || st.normalizingClipId != null ||
            st.exportState is ExportProgressState.Running
        ) {
            return
        }
        bgOptimizerJob?.cancel()
        bgOptimizerJob = viewModelScope.launch {
            delay(debounceMs)
            runBackgroundSliceLoop()
        }
    }

    private fun sliceKeyFor(clip: VideoClip, state: EditorUiState): SliceCacheKey {
        val trim = effectiveTrim(clip, state.globalTrimEnabled, state.globalTrimMs)
        return SliceCacheKey(
            sourceKey = clip.sourceKey,
            startMs = trim.trimStartMs,
            durationMs = trim.trimDurationMs,
            keepAudio = state.exportConfig.keepClipAudio
        )
    }

    private fun detectFrozenIntroSkipMs(uri: Uri, startMs: Long, usableDurMs: Long, targetDurMs: Long): Long {
        if (startMs > 60L || usableDurMs < 850L) return startMs
        val maxStart = max(0L, usableDurMs - targetDurMs)
        if (maxStart < 150L) return startMs

        val retriever = MediaMetadataRetriever()
        val frames = mutableListOf<Pair<Long, Bitmap?>>()
        return try {
            retriever.setDataSource(getApplication(), uri)
            val probeTimes = listOf(startMs, startMs + 150L, startMs + 300L, startMs + 480L)
                .filter { it < usableDurMs - 200L }
            for (tMs in probeTimes) {
                frames.add(tMs to extractTinySample(retriever, tMs * 1000L))
            }
            val baseBmp = frames.firstOrNull()?.second ?: return startMs
            var frozenUntilMs = startMs
            for (i in 1 until frames.size) {
                val (tMs, bmp) = frames[i]
                if (bmp != null && frameMeanAbsDiff(baseBmp, bmp) < 3.2f) {
                    frozenUntilMs = tMs
                } else {
                    break
                }
            }
            if (frozenUntilMs > startMs) {
                (frozenUntilMs + 60L).coerceIn(startMs, maxStart)
            } else {
                startMs
            }
        } catch (_: Throwable) {
            startMs
        } finally {
            frames.forEach { (_, bmp) -> bmp?.recycle() }
            try {
                retriever.release()
            } catch (_: Throwable) {
            }
        }
    }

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

    private suspend fun runBackgroundSliceLoop() {
        while (true) {
            val cur = _uiState.value
            if (!cur.autoOptimizeClips || isPreviewPlaying || cur.isImporting ||
                cur.voice.isTranscribing || cur.normalizingClipId != null ||
                cur.exportState is ExportProgressState.Running
            ) {
                _uiState.update { it.copy(backgroundOptimizeStatus = "") }
                break
            }

            // Skip long full-length normal videos (> 8s) so normal editing stays instant without background re-encode
            val eligibleClips = cur.clips.filter { isEligibleForAutoSlice(it, cur) }
            val keyedClips = eligibleClips.map { it to sliceKeyFor(it, cur) }
            val uniqueKeys = keyedClips.distinctBy { it.second }
            val nextPair = uniqueKeys.firstOrNull { (clip, key) ->
                !hasMatchingNormalizedSlice(clip, key.startMs, key.durationMs, key.keepAudio) &&
                    key !in failedSliceKeys
            }

            if (nextPair == null) {
                _uiState.update { it.copy(backgroundOptimizeStatus = "") }
                break
            }

            val totalSlices = uniqueKeys.size
            val doneSlices = uniqueKeys.count { (c, k) ->
                hasMatchingNormalizedSlice(c, k.startMs, k.durationMs, k.keepAudio)
            }
            val (candidateClip, initialKey) = nextPair

            _uiState.update {
                it.copy(backgroundOptimizeStatus = "Slicing ${doneSlices + 1}/$totalSlices…")
            }

            var activeKey = initialKey
            if (!candidateClip.introChecked) {
                val adjustedStart = withContext(Dispatchers.IO) {
                    detectFrozenIntroSkipMs(
                        uri = candidateClip.uri,
                        startMs = initialKey.startMs,
                        usableDurMs = candidateClip.durationMs,
                        targetDurMs = initialKey.durationMs
                    )
                }
                val skipped = adjustedStart > initialKey.startMs
                _uiState.update { st ->
                    st.copy(
                        clips = st.clips.map { c ->
                            if (c.sourceKey != candidateClip.sourceKey || c.introChecked) c
                            else if (skipped && c.trimStartMs <= 60L) {
                                val trim = effectiveTrim(c, st.globalTrimEnabled, st.globalTrimMs)
                                val clamped = adjustedStart.coerceIn(0L, trim.maxStartMs)
                                c.copy(
                                    trimStartMs = clamped,
                                    introChecked = true,
                                    autoSkipNote = "Auto-skipped ${clamped}ms static intro"
                                )
                            } else {
                                c.copy(introChecked = true)
                            }
                        }
                    )
                }
                if (skipped) {
                    activeKey = initialKey.copy(startMs = adjustedStart)
                }
            }

            val existingSlice = _uiState.value.clips.firstOrNull {
                it.sourceKey == activeKey.sourceKey &&
                    hasMatchingNormalizedSlice(it, activeKey.startMs, activeKey.durationMs, activeKey.keepAudio)
            }?.normalizedSliceUri

            if (existingSlice != null) {
                applyNormalizedSliceToKey(activeKey, existingSlice)
                continue
            }

            try {
                val sliceFile = VideoExporter.normalizeClipSlice(
                    context = getApplication(),
                    sourceUri = candidateClip.uri,
                    sourceDurationMs = candidateClip.durationMs,
                    startMs = activeKey.startMs,
                    durationMs = activeKey.durationMs,
                    keepAudio = activeKey.keepAudio,
                    onProgress = { pct ->
                        val p = (pct * 100).toInt()
                        _uiState.update {
                            it.copy(backgroundOptimizeStatus = "Slicing ${doneSlices + 1}/$totalSlices ($p%)")
                        }
                    }
                )
                applyNormalizedSliceToKey(activeKey, Uri.fromFile(sliceFile))
            } catch (e: CancellationException) {
                _uiState.update { it.copy(backgroundOptimizeStatus = "") }
                throw e
            } catch (_: Throwable) {
                failedSliceKeys.add(activeKey)
            }
        }
    }

    private fun applyNormalizedSliceToKey(key: SliceCacheKey, sliceUri: Uri) {
        val orphanedUris = mutableListOf<Uri>()
        _uiState.update { st ->
            val updated = st.clips.map { c ->
                val cKey = sliceKeyFor(c, st)
                if (cKey != key) c
                else {
                    c.normalizedSliceUri?.let { old -> if (old != sliceUri) orphanedUris.add(old) }
                    c.copy(
                        normalizedSliceUri = sliceUri,
                        normalizedSliceStartMs = key.startMs,
                        normalizedSliceDurationMs = key.durationMs,
                        normalizedSliceIncludesAudio = key.keepAudio,
                        diagnosticNote = null
                    )
                }
            }
            val stillReferenced = updated.mapNotNull { it.normalizedSliceUri }.toSet()
            orphanedUris.removeAll { it in stillReferenced }
            st.copy(clips = updated)
        }
        deleteSliceUrisAsync(orphanedUris)
    }

    private fun deleteSliceUrisAsync(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            uris.forEach { uri ->
                try {
                    if (uri.scheme == "file") {
                        uri.path?.let { File(it).delete() }
                    }
                } catch (_: Throwable) {
                }
            }
        }
    }

    fun normalizeClip(clipId: String) {
        val current = _uiState.value
        if (current.normalizingClipId != null) return
        val target = current.clips.firstOrNull { it.id == clipId } ?: return

        pauseBackgroundOptimizer()

        viewModelScope.launch {
            _uiState.update { it.copy(normalizingClipId = clipId, normalizingProgress = 0.05f) }
            try {
                var key = sliceKeyFor(target, _uiState.value)
                if (!target.introChecked && key.startMs <= 60L) {
                    val adjustedStart = withContext(Dispatchers.IO) {
                        detectFrozenIntroSkipMs(target.uri, key.startMs, target.durationMs, key.durationMs)
                    }
                    if (adjustedStart > key.startMs) {
                        _uiState.update { st ->
                            st.copy(
                                clips = st.clips.map { c ->
                                    if (c.id == target.id) c.copy(
                                        trimStartMs = adjustedStart,
                                        introChecked = true,
                                        autoSkipNote = "Auto-skipped ${adjustedStart}ms static intro"
                                    ) else c
                                }
                            )
                        }
                        key = key.copy(startMs = adjustedStart)
                    }
                }

                val sliceFile = VideoExporter.normalizeClipSlice(
                    context = getApplication(),
                    sourceUri = target.uri,
                    sourceDurationMs = target.durationMs,
                    startMs = key.startMs,
                    durationMs = key.durationMs,
                    keepAudio = key.keepAudio,
                    onProgress = { pct ->
                        _uiState.update { it.copy(normalizingProgress = pct.coerceIn(0.05f, 0.98f)) }
                    }
                )
                failedSliceKeys.remove(key)
                applyNormalizedSliceToKey(key, Uri.fromFile(sliceFile))
                _uiState.update {
                    it.copy(
                        normalizingClipId = null,
                        normalizingProgress = 0f,
                        statusMessage = "Smoothed ${target.displayName} slice (30fps H.264)"
                    )
                }
            } catch (err: Throwable) {
                _uiState.update {
                    it.copy(
                        normalizingClipId = null,
                        normalizingProgress = 0f,
                        statusMessage = "Could not smooth slice: ${err.localizedMessage ?: "error"}"
                    )
                }
            } finally {
                scheduleBackgroundOptimizer(debounceMs = 300L)
            }
        }
    }

    private data class FastStreamInfo(
        val usableDurationMs: Long,
        val safeStartMs: Long,
        val codecLabel: String,
        val diagnosticNote: String?
    )

    private fun analyzeClipStreamFast(
        uri: Uri,
        containerDurMs: Long,
        targetTrimDurMs: Long
    ): FastStreamInfo {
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

            if (videoTrackIdx >= 0 && containerDurMs <= 120_000L) {
                extractor.selectTrack(videoTrackIdx)

                val openingPts = mutableListOf<Long>()
                repeat(24) {
                    val ts = extractor.sampleTime
                    if (ts < 0L) return@repeat
                    openingPts.add(ts)
                    if (!extractor.advance()) return@repeat
                }

                if (openingPts.isNotEmpty()) {
                    openingPts.sort()
                    val firstPtsMs = (openingPts.first() / 1000L).coerceAtLeast(0L)
                    if (firstPtsMs in 50L..1200L) {
                        safeStartMs = max(safeStartMs, firstPtsMs)
                        notes.add("Video starts late (+${firstPtsMs}ms)")
                    }
                    for (i in 0 until min(5, openingPts.lastIndex)) {
                        val gapMs = (openingPts[i + 1] - openingPts[i]) / 1000L
                        val nextMs = openingPts[i + 1] / 1000L
                        if (gapMs > 85L && nextMs <= 1200L) {
                            safeStartMs = max(safeStartMs, nextMs)
                            notes.add("Opening gap (${gapMs}ms)")
                        }
                    }
                }

                extractor.seekTo(max(0L, (containerDurMs - 1400L) * 1000L), MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                val tailPts = mutableListOf<Long>()
                var steps = 0
                while (steps < 400) {
                    val ts = extractor.sampleTime
                    if (ts < 0L) break
                    tailPts.add(ts)
                    if (!extractor.advance()) break
                    steps += 1
                }

                if (tailPts.isNotEmpty()) {
                    tailPts.sort()
                    val maxVideoPtsUs = tailPts.last()
                    if (maxVideoPtsUs > 250_000L) {
                        val trueVideoEndMs = (maxVideoPtsUs / 1000L) + 33L
                        if (trueVideoEndMs < containerDurMs - 80L) {
                            val diff = containerDurMs - trueVideoEndMs
                            usableDurMs = max(250L, trueVideoEndMs)
                            notes.add("Video ends ${diff}ms early (clamped)")
                        }
                    }
                    var maxRealTailGapMs = 0L
                    for (i in 0 until tailPts.lastIndex) {
                        val gapMs = (tailPts[i + 1] - tailPts[i]) / 1000L
                        if (gapMs > maxRealTailGapMs) maxRealTailGapMs = gapMs
                    }
                    if (maxRealTailGapMs > 150L) {
                        notes.add("Ending frame gap (${maxRealTailGapMs}ms)")
                    }
                }
            }
        } catch (_: Throwable) {
        } finally {
            try {
                extractor.release()
            } catch (_: Throwable) {
            }
        }

        val maxStart = max(0L, usableDurMs - min(targetTrimDurMs, usableDurMs))
        return FastStreamInfo(
            usableDurationMs = usableDurMs,
            safeStartMs = safeStartMs.coerceIn(0L, maxStart),
            codecLabel = codecLabel,
            diagnosticNote = if (notes.isEmpty()) null else notes.joinToString(" • ")
        )
    }

    private fun probeClipFast(uri: Uri): VideoClip? {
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

            val st = _uiState.value
            val defaultDur = if (st.globalTrimEnabled) min(st.globalTrimMs, containerDurMs) else containerDurMs
            val info = analyzeClipStreamFast(uri, containerDurMs, defaultDur)

            val usableDur = info.usableDurationMs
            val finalDefaultDur = if (st.globalTrimEnabled) min(st.globalTrimMs, usableDur) else usableDur
            val resolvedStartMs = if (st.globalTrimEnabled) info.safeStartMs else 0L

            val sampleUs = if (usableDur > 60_000L) {
                min(1_000_000L, usableDur * 250L)
            } else {
                max(resolvedStartMs * 1000L, min(300_000L, usableDur * 250L))
            }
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
                trimStartMs = resolvedStartMs,
                trimDurationMs = finalDefaultDur,
                customDurationMs = null,
                zoom = 1f,
                panX = 0f,
                panY = 0f,
                thumbnail = thumb,
                codecLabel = info.codecLabel,
                diagnosticNote = info.diagnosticNote,
                autoSkipNote = null,
                introChecked = !st.globalTrimEnabled || resolvedStartMs > 60L,
                normalizedSliceUri = null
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

    // ---------- Clip Ordering, Normal Full-Video Mode, Per-Clip Length, Trimming, Framing & Duplication ----------
    fun setGlobalTrimEnabled(enabled: Boolean) {
        _uiState.update { st ->
            st.copy(
                globalTrimEnabled = enabled,
                statusMessage = if (enabled) {
                    "Auto-Trim Mode: ${"%.1f".format(st.globalTrimMs / 1000f)}s per clip"
                } else {
                    "Normal Mode: full-length videos enabled"
                }
            )
        }
        scheduleBackgroundOptimizer(debounceMs = 550L)
    }

    fun setGlobalTrimMs(ms: Long) {
        val clamped = ms.coerceIn(200L, 10_000L)
        _uiState.update { it.copy(globalTrimMs = clamped) }
        scheduleBackgroundOptimizer(debounceMs = 600L)
    }

    fun setLoopClipsToCaptions(loop: Boolean) {
        _uiState.update { it.copy(loopClipsToCaptions = loop) }
    }

    fun resetAllClipsToGlobalTrim() {
        _uiState.update { st ->
            val updated = st.clips.map { clip ->
                val dur = if (st.globalTrimEnabled) {
                    min(st.globalTrimMs, clip.durationMs).coerceAtLeast(200L)
                } else {
                    clip.durationMs
                }
                val maxStart = max(0L, clip.durationMs - dur)
                clip.copy(
                    trimDurationMs = dur,
                    customDurationMs = null,
                    trimStartMs = if (st.globalTrimEnabled) clip.trimStartMs.coerceIn(0L, maxStart) else 0L
                )
            }
            st.copy(
                clips = updated,
                statusMessage = if (st.globalTrimEnabled) {
                    "Reset all clips to ${"%.1f".format(st.globalTrimMs / 1000f)}s"
                } else {
                    "Reset all clips to full original length"
                }
            )
        }
        scheduleBackgroundOptimizer(debounceMs = 500L)
    }

    fun updateClipTrimStart(clipId: String, newStartMs: Long, jumpPreview: Boolean = true) {
        var targetGlobalMs: Long? = null
        _uiState.update { st ->
            val updated = st.clips.map { clip ->
                if (clip.id != clipId) clip
                else {
                    val trim = effectiveTrim(clip, st.globalTrimEnabled, st.globalTrimMs)
                    clip.copy(
                        trimStartMs = newStartMs.coerceIn(0L, trim.maxStartMs),
                        introChecked = true
                    )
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
        scheduleBackgroundOptimizer(debounceMs = 550L)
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
        scheduleBackgroundOptimizer(debounceMs = 550L)
    }

    fun clearClipCustomDuration(clipId: String) {
        _uiState.update { st ->
            val updated = st.clips.map { clip ->
                if (clip.id != clipId) clip
                else {
                    val fallbackDur = if (st.globalTrimEnabled) {
                        min(st.globalTrimMs, clip.durationMs).coerceAtLeast(200L)
                    } else {
                        clip.durationMs
                    }
                    val maxStart = max(0L, clip.durationMs - fallbackDur)
                    clip.copy(
                        customDurationMs = null,
                        trimDurationMs = fallbackDur,
                        trimStartMs = if (st.globalTrimEnabled) clip.trimStartMs.coerceIn(0L, maxStart) else 0L
                    )
                }
            }
            st.copy(clips = updated)
        }
        scheduleBackgroundOptimizer(debounceMs = 550L)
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
            val targetRatio = resolveAspectRatioFloat(st.aspectRatio, st.clips.firstOrNull())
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
        var orphan: Uri? = null
        _uiState.update { st ->
            val removed = st.clips.firstOrNull { it.id == clipId }
            val remaining = st.clips.filterNot { it.id == clipId }
            val oldUri = removed?.normalizedSliceUri
            if (oldUri != null && remaining.none { it.normalizedSliceUri == oldUri }) {
                orphan = oldUri
            }
            st.copy(clips = remaining)
        }
        orphan?.let { deleteSliceUrisAsync(listOf(it)) }
    }

    fun clearAllClips() {
        pauseBackgroundOptimizer()
        failedSliceKeys.clear()
        val toDelete = _uiState.value.clips.mapNotNull { it.normalizedSliceUri }.distinct()
        _uiState.update {
            it.copy(
                clips = emptyList(),
                backgroundOptimizeStatus = "",
                statusMessage = "Cleared all clips"
            )
        }
        deleteSliceUrisAsync(toDelete)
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

    private fun makeDuplicateCopy(orig: VideoClip, copyNum: Int, nextStartMs: Long): VideoClip {
        val sameSlice = nextStartMs == orig.normalizedSliceStartMs
        return orig.copy(
            id = UUID.randomUUID().toString(),
            displayName = "${orig.baseName} #$copyNum",
            trimStartMs = nextStartMs,
            introChecked = orig.introChecked || nextStartMs > 60L,
            normalizedSliceUri = if (sameSlice) orig.normalizedSliceUri else null,
            normalizedSliceStartMs = if (sameSlice) orig.normalizedSliceStartMs else -1L,
            normalizedSliceDurationMs = if (sameSlice) orig.normalizedSliceDurationMs else -1L
        )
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
                val copy = makeDuplicateCopy(orig, copyNum, nextStart)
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
        scheduleBackgroundOptimizer(debounceMs = 450L)
    }

    fun duplicateAllClips() {
        _uiState.update { st ->
            if (st.clips.isEmpty()) return@update st
            val pool = st.clips.toMutableList()
            val added = mutableListOf<VideoClip>()
            st.clips.forEach { orig ->
                val nextStart = computeSmartNextTrimStart(orig, pool, st)
                val copyNum = pool.count { it.sourceKey == orig.sourceKey } + 1
                val copy = makeDuplicateCopy(orig, copyNum, nextStart)
                added.add(copy)
                pool.add(copy)
            }
            st.copy(
                clips = st.clips + added,
                statusMessage = "Duplicated all → ${st.clips.size + added.size} clips"
            )
        }
        scheduleBackgroundOptimizer(debounceMs = 450L)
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
                val copy = makeDuplicateCopy(orig, copyNum, nextStart)
                added.add(copy)
                pool.add(copy)
            }
            st.copy(
                clips = st.clips + added,
                statusMessage = "Expanded to ${st.clips.size + added.size} editable clips"
            )
        }
        scheduleBackgroundOptimizer(debounceMs = 450L)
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
                clips = st.clips.map { c ->
                    val nextStart = newStarts[c.id] ?: c.trimStartMs
                    c.copy(trimStartMs = nextStart, introChecked = c.introChecked || nextStart > 60L)
                },
                statusMessage = "Spread trim windows evenly across all clips"
            )
        }
        scheduleBackgroundOptimizer(debounceMs = 450L)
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
        _uiState.update { it.copy(transitionType = type, activePresetId = null) }
    }

    fun setTransitionDurationMs(ms: Long) {
        _uiState.update { it.copy(transitionDurationMs = ms.coerceIn(60L, 600L), activePresetId = null) }
    }

    fun setCaptionText(text: String) {
        _uiState.update { it.copy(captionText = text) }
    }

    fun setAppAccentColor(argb: Int) {
        AppAccentState = ComposeColor(argb)
        PresetStore.saveAppAccentArgb(getApplication<Application>(), argb)
        _uiState.update { it.copy(appAccentArgb = argb) }
    }

    fun setSplitMode(mode: SplitMode) {
        _uiState.update { st ->
            val nextCount = if (mode == SplitMode.LINES) st.wordsPerClip else mode.wordsPerClip.coerceIn(1, 12)
            st.copy(splitMode = mode, wordsPerClip = nextCount, activePresetId = null)
        }
    }

    fun setWordsPerClip(count: Int) {
        val clamped = count.coerceIn(1, 12)
        val mapped = when (clamped) {
            1 -> SplitMode.ONE
            2 -> SplitMode.TWO
            3 -> SplitMode.THREE
            4 -> SplitMode.FOUR
            else -> SplitMode.ONE
        }
        _uiState.update { it.copy(splitMode = mapped, wordsPerClip = clamped, activePresetId = null) }
    }

    fun setSplitByLineBreak(enabled: Boolean) {
        _uiState.update { st ->
            if (enabled) {
                st.copy(splitMode = SplitMode.LINES, activePresetId = null)
            } else {
                val clamped = st.wordsPerClip.coerceIn(1, 12)
                val mapped = when (clamped) {
                    1 -> SplitMode.ONE
                    2 -> SplitMode.TWO
                    3 -> SplitMode.THREE
                    4 -> SplitMode.FOUR
                    else -> SplitMode.ONE
                }
                st.copy(splitMode = mapped, wordsPerClip = clamped, activePresetId = null)
            }
        }
    }

    fun updateCaptionMaxWidth(percent: Float) {
        _uiState.update {
            it.copy(
                style = it.style.copy(maxWidthPercent = percent.coerceIn(25f, 94f)),
                activePresetId = null
            )
        }
    }

    fun setTextCase(mode: TextCaseMode) {
        _uiState.update { it.copy(textCase = mode, activePresetId = null) }
    }

    fun setPaintMode(mode: PaintMode) {
        _uiState.update { it.copy(paintMode = mode) }
    }

    fun selectBrushColor(colorArgb: Int) {
        _uiState.update { st ->
            st.copy(
                brushColorArgb = colorArgb,
                accentColorArgb = if (colorArgb != COLOR_WHITE_ARGB) colorArgb else st.accentColorArgb,
                paintMode = PaintMode.BRUSH,
                activePresetId = null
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
        val stNow = _uiState.value
        val tl = buildTimeline(stNow)
        if (tl.isVoiceSynced) {
            val timedWord = stNow.voice.timedWords.getOrNull(wordIndex)
            if (timedWord != null) {
                _seekRequestMs.value = timedWord.startMs + 20L
                return
            }
        }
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

    // ---------- CapCut & Filmora Animated Text Designs ----------
    fun setTextDesignStyle(design: TextDesignStyle) {
        _uiState.update {
            it.copy(
                style = it.style.copy(designStyle = design),
                activePresetId = null,
                activeTextTemplateId = null
            )
        }
    }

    fun setTextAnimationType(anim: TextAnimationType) {
        _uiState.update {
            it.copy(
                style = it.style.copy(
                    animationType = anim,
                    popAnim = anim == TextAnimationType.POP
                ),
                activePresetId = null
            )
        }
    }

    fun setTextDesignIntensity(intensity: Float) {
        _uiState.update {
            it.copy(
                style = it.style.copy(designIntensity = intensity.coerceIn(15f, 100f)),
                activePresetId = null
            )
        }
    }

    fun setTextGradientTheme(theme: TextGradientTheme) {
        _uiState.update {
            it.copy(
                style = it.style.copy(
                    designStyle = TextDesignStyle.GRADIENT,
                    gradientTheme = theme
                ),
                activePresetId = null
            )
        }
    }

    fun applyTextTemplatePreset(tpl: TextTemplatePreset) {
        _uiState.update { st ->
            val resolvedFontId = tpl.preferredFontId?.takeIf { fid ->
                st.availableFonts.any { it.id == fid }
            } ?: st.style.fontId
            val nextAccent = tpl.accentColorArgb ?: st.accentColorArgb
            st.copy(
                accentColorArgb = nextAccent,
                brushColorArgb = nextAccent,
                textCase = tpl.preferredCase ?: st.textCase,
                style = st.style.copy(
                    fontId = resolvedFontId,
                    designStyle = tpl.designStyle,
                    animationType = tpl.animationType,
                    popAnim = tpl.animationType == TextAnimationType.POP,
                    isBold = tpl.isBold,
                    isItalic = tpl.isItalic,
                    designIntensity = tpl.designIntensity,
                    gradientTheme = tpl.gradientTheme ?: st.style.gradientTheme
                ),
                activePresetId = null,
                activeTextTemplateId = tpl.id,
                statusMessage = "Applied template: ${tpl.label}"
            )
        }
    }

    fun setPosX(percent: Float) {
        _uiState.update {
            it.copy(
                style = it.style.copy(posXPercent = percent.coerceIn(10f, 90f)),
                activePresetId = null
            )
        }
    }

    fun updateCaptionTransform(posXPercent: Float, posYPercent: Float, fontSizePx: Float) {
        _uiState.update {
            it.copy(
                style = it.style.copy(
                    posXPercent = posXPercent.coerceIn(10f, 90f),
                    posYPercent = posYPercent.coerceIn(10f, 90f),
                    fontSizePx = fontSizePx.coerceIn(48f, 240f)
                ),
                activePresetId = null
            )
        }
    }

    fun updateCaptionRotation(rotationDeg: Float) {
        val norm = ((rotationDeg + 180f) % 360f + 360f) % 360f - 180f
        _uiState.update {
            it.copy(
                style = it.style.copy(rotationDeg = norm),
                activePresetId = null
            )
        }
    }

    fun resetCaptionPosition() {
        _uiState.update {
            it.copy(
                style = it.style.copy(posXPercent = 50f, posYPercent = 50f, rotationDeg = 0f),
                activePresetId = null,
                statusMessage = "Centered & leveled all captions"
            )
        }
    }

    // ---------- Typography & Custom Font Import ----------
    fun setFontId(fontId: String) {
        _uiState.update { it.copy(style = it.style.copy(fontId = fontId), activePresetId = null) }
    }

    fun setBold(bold: Boolean) {
        _uiState.update { it.copy(style = it.style.copy(isBold = bold), activePresetId = null) }
    }

    fun setItalic(italic: Boolean) {
        _uiState.update { it.copy(style = it.style.copy(isItalic = italic), activePresetId = null) }
    }

    fun setFontSize(sizePx: Float) {
        _uiState.update { it.copy(style = it.style.copy(fontSizePx = sizePx.coerceIn(48f, 240f)), activePresetId = null) }
    }

    fun setPosY(percent: Float) {
        _uiState.update { it.copy(style = it.style.copy(posYPercent = percent.coerceIn(10f, 90f)), activePresetId = null) }
    }

    fun setShadowStrength(strength: Float) {
        _uiState.update { it.copy(style = it.style.copy(shadowStrength = strength.coerceIn(0f, 100f)), activePresetId = null) }
    }

    fun setLetterSpacing(em: Float) {
        _uiState.update { it.copy(style = it.style.copy(letterSpacingEm = em.coerceIn(-0.08f, 0.25f)), activePresetId = null) }
    }

    fun setPopAnim(enabled: Boolean) {
        _uiState.update {
            it.copy(
                style = it.style.copy(
                    popAnim = enabled,
                    animationType = if (enabled) TextAnimationType.POP else if (it.style.animationType == TextAnimationType.POP) TextAnimationType.NONE else it.style.animationType
                ),
                activePresetId = null
            )
        }
    }

    fun setDimBackground(enabled: Boolean) {
        _uiState.update { it.copy(style = it.style.copy(dimBackground = enabled), activePresetId = null) }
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
                        activePresetId = null,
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
        _uiState.update { it.copy(focus = it.focus.copy(enabled = enabled), activePresetId = null) }
        if (enabled && _uiState.value.focus.mode == FocusMode.EMOJI) {
            preloadFocusEmoji(_uiState.value.focus.emoji)
        }
    }

    fun setFocusMode(mode: FocusMode) {
        _uiState.update { it.copy(focus = it.focus.copy(mode = mode), activePresetId = null) }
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
                ),
                activePresetId = null
            )
        }
        preloadFocusEmoji(primary)
    }

    fun setFocusSize(sizePx: Float) {
        _uiState.update { it.copy(focus = it.focus.copy(sizePx = sizePx.coerceIn(48f, 240f)), activePresetId = null) }
    }

    fun setFocusCaptionGap(gapPx: Float) {
        _uiState.update { it.copy(focus = it.focus.copy(captionGapPx = gapPx.coerceIn(12f, 200f)), activePresetId = null) }
    }

    fun setFocusPulse(pulse: Boolean) {
        _uiState.update { it.copy(focus = it.focus.copy(pulse = pulse), activePresetId = null) }
    }

    fun setFocusGlow(glow: Boolean) {
        _uiState.update { it.copy(focus = it.focus.copy(glow = glow), activePresetId = null) }
    }

    fun setFocusGlowColor(colorArgb: Int) {
        _uiState.update { it.copy(focus = it.focus.copy(glowColorArgb = colorArgb), activePresetId = null) }
    }

    // ---------- 60fps GPU Hypno Overlays ----------
    fun setHypnoType(type: HypnoOverlayType) {
        _uiState.update { it.copy(hypno = it.hypno.copy(type = type), activePresetId = null) }
    }

    fun setHypnoBlendMode(mode: HypnoBlendMode) {
        _uiState.update { it.copy(hypno = it.hypno.copy(blendMode = mode), activePresetId = null) }
    }

    fun setHypnoOpacity(opacity: Float) {
        _uiState.update { it.copy(hypno = it.hypno.copy(opacity = opacity.coerceIn(0f, 100f)), activePresetId = null) }
    }

    fun setHypnoSpeed(speed: Float) {
        _uiState.update { it.copy(hypno = it.hypno.copy(speed = speed.coerceIn(0.2f, 3.0f)), activePresetId = null) }
    }

    fun setHypnoDensity(density: Int) {
        _uiState.update { it.copy(hypno = it.hypno.copy(density = density.coerceIn(2, 12)), activePresetId = null) }
    }

    fun setHypnoColor(colorArgb: Int) {
        _uiState.update { it.copy(hypno = it.hypno.copy(colorArgb = colorArgb), activePresetId = null) }
    }

    fun setHypnoReverse(reverse: Boolean) {
        _uiState.update { it.copy(hypno = it.hypno.copy(reverse = reverse), activePresetId = null) }
    }

    // ---------- Offline Person Depth Mask & Behind-Subject Body VFX ----------
    fun setDepthEnabled(enabled: Boolean) {
        _uiState.update { st ->
            val d = st.depth
            val nextTextBehind = if (enabled && !d.textBehindPerson && !d.hypnoBehindPerson && d.bodyVfx == BodyVfxType.NONE) {
                true
            } else d.textBehindPerson
            st.copy(
                depth = d.copy(enabled = enabled, textBehindPerson = nextTextBehind),
                activePresetId = null
            )
        }
    }

    fun setTextBehindPerson(enabled: Boolean) {
        _uiState.update { st ->
            st.copy(
                depth = st.depth.copy(
                    enabled = if (enabled) true else st.depth.enabled,
                    textBehindPerson = enabled
                ),
                activePresetId = null
            )
        }
    }

    fun setHypnoBehindPerson(enabled: Boolean) {
        _uiState.update { st ->
            st.copy(
                depth = st.depth.copy(
                    enabled = if (enabled) true else st.depth.enabled,
                    hypnoBehindPerson = enabled
                ),
                activePresetId = null
            )
        }
    }

    fun setBodyVfxType(type: BodyVfxType) {
        _uiState.update { st ->
            val defaultTint = when (type) {
                BodyVfxType.NEON_HEART -> 0xFFFF4FD8.toInt()
                BodyVfxType.BODY_OUTLINE -> 0xFF7EE8FA.toInt()
                BodyVfxType.RADIAL_ENERGY -> 0xFF6BA8FF.toInt()
                BodyVfxType.GLOW_WINGS -> 0xFFFFE08A.toInt()
                BodyVfxType.HEART_AURA -> 0xFFFF6CA8.toInt()
                BodyVfxType.HYPNO_SPIRAL_ELECTRIC -> 0xFFFF4FD8.toInt()
                BodyVfxType.HYPNO_HEART_TUNNEL -> 0xFFFF5EBF.toInt()
                BodyVfxType.HYPNO_PULSE_RINGS -> 0xFF7EE8FA.toInt()
                BodyVfxType.HYPNO_VORTEX_PORTAL -> 0xFFB98BFF.toInt()
                BodyVfxType.HYPNO_RAINBOW_SPIRAL -> 0xFFFF4FD8.toInt()
                BodyVfxType.NONE -> st.depth.vfxColorArgb
            }
            st.copy(
                depth = st.depth.copy(
                    enabled = if (type != BodyVfxType.NONE) true else st.depth.enabled,
                    bodyVfx = type,
                    vfxColorArgb = defaultTint
                ),
                activePresetId = null,
                statusMessage = if (type != BodyVfxType.NONE) "Body VFX: ${type.label}" else null
            )
        }
    }

    fun setBodyVfxOpacity(opacity: Float) {
        _uiState.update {
            it.copy(
                depth = it.depth.copy(vfxOpacity = opacity.coerceIn(10f, 100f)),
                activePresetId = null
            )
        }
    }

    fun setBodyVfxSpeed(speed: Float) {
        _uiState.update {
            it.copy(
                depth = it.depth.copy(vfxSpeed = speed.coerceIn(0.2f, 3.0f)),
                activePresetId = null
            )
        }
    }

    fun setBodyVfxColor(colorArgb: Int) {
        _uiState.update {
            it.copy(
                depth = it.depth.copy(vfxColorArgb = colorArgb),
                activePresetId = null
            )
        }
    }

    fun setDepthMaskThreshold(threshold: Float) {
        _uiState.update {
            it.copy(
                depth = it.depth.copy(maskThreshold = threshold.coerceIn(0.20f, 0.85f)),
                activePresetId = null
            )
        }
    }

    fun setDepthEdgeSoftness(softness: Float) {
        _uiState.update {
            it.copy(
                depth = it.depth.copy(edgeSoftness = softness.coerceIn(0.04f, 0.30f)),
                activePresetId = null
            )
        }
    }

    // ---------- Meditative & Binaural Audio Studio ----------
    fun setAmbientPreset(preset: AmbientPreset) {
        _uiState.update { st ->
            st.copy(
                ambient = st.ambient.copy(preset = preset),
                activePresetId = null,
                isAuditioningAudio = if (preset == AmbientPreset.NONE) false else st.isAuditioningAudio,
                ambientPreviewUri = when (preset) {
                    AmbientPreset.NONE -> null
                    AmbientPreset.CUSTOM -> st.ambient.customUri
                    else -> st.ambientPreviewUri
                }
            )
        }

        if (preset != AmbientPreset.NONE && preset != AmbientPreset.CUSTOM) {
            prepareAmbientPreviewWav(preset)
        }
    }

    fun setAmbientVolume(volume: Float) {
        _uiState.update { it.copy(ambient = it.ambient.copy(volume = volume.coerceIn(5f, 100f)), activePresetId = null) }
    }

    fun setAmbientFadeEdges(fade: Boolean) {
        _uiState.update { it.copy(ambient = it.ambient.copy(fadeEdges = fade), activePresetId = null) }
    }

    fun importCustomAudio(uri: Uri) {
        try {
            getApplication<Application>().contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: Throwable) {
        }
        val name = queryFileName(uri) ?: "Custom Audio"
        _uiState.update { st ->
            st.copy(
                ambient = st.ambient.copy(
                    preset = AmbientPreset.CUSTOM,
                    customUri = uri,
                    customDisplayName = name
                ),
                ambientPreviewUri = uri,
                activePresetId = null,
                statusMessage = "Loaded audio: $name"
            )
        }
    }

    fun toggleAuditionAudio() {
        val st = _uiState.value
        if (st.isAuditioningAudio) {
            _uiState.update { it.copy(isAuditioningAudio = false) }
            return
        }
        if (st.ambient.preset == AmbientPreset.NONE) {
            postStatus("Pick a meditative soundscape or upload audio first.")
            return
        }
        if (st.ambient.preset == AmbientPreset.CUSTOM && st.ambient.customUri == null) {
            postStatus("Upload a custom audio file first.")
            return
        }
        if (st.ambientPreviewUri == null && st.ambient.preset != AmbientPreset.CUSTOM) {
            viewModelScope.launch {
                val wav = AmbientAudioSynth.getOrGeneratePreviewLoopWav(getApplication(), st.ambient.preset)
                if (wav != null) {
                    _uiState.update { it.copy(ambientPreviewUri = Uri.fromFile(wav), isAuditioningAudio = true) }
                }
            }
        } else {
            _uiState.update { it.copy(isAuditioningAudio = true) }
        }
    }

    fun stopAuditionAudio() {
        if (_uiState.value.isAuditioningAudio) {
            _uiState.update { it.copy(isAuditioningAudio = false) }
        }
    }

    // ---------- Export Settings & Media3 Hardware MP4 Export ----------
    fun setExportQuality(shortSidePx: Int) {
        _uiState.update { it.copy(exportConfig = it.exportConfig.copy(shortSidePx = shortSidePx)) }
    }

    fun setKeepClipAudio(keep: Boolean) {
        _uiState.update { it.copy(exportConfig = it.exportConfig.copy(keepClipAudio = keep)) }
        scheduleBackgroundOptimizer(debounceMs = 450L)
    }

    fun startExport() {
        val current = _uiState.value
        if (current.clips.isEmpty()) {
            postStatus("Import at least one video clip before exporting.")
            return
        }
        if (current.exportState is ExportProgressState.Running) return

        stopAuditionAudio()
        pauseBackgroundOptimizer()

        exportJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    backgroundOptimizeStatus = "",
                    exportState = ExportProgressState.Running(0.01f, "Starting hardware encoder…")
                )
            }
            try {
                val result = VideoExporter.exportToGallery(
                    context = getApplication(),
                    state = _uiState.value,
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
            } finally {
                scheduleBackgroundOptimizer(debounceMs = 400L)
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

    // --- Persistent Multi-Box Watermarks ---

    fun addWatermark(): String {
        val current = _uiState.value.watermarks
        val defaultPositions = listOf(
            50f to 14f,
            50f to 86f,
            24f to 14f,
            76f to 86f,
            50f to 50f
        )
        val (px, py) = defaultPositions[current.size % defaultPositions.size]
        val item = WatermarkItem(
            text = if (current.isEmpty()) "@captionsapp" else "Watermark ${current.size + 1}",
            posXPercent = px,
            posYPercent = py,
            fontSizePx = 56f,
            opacity = 62f,
            colorArgb = COLOR_WHITE_ARGB,
            designStyle = TextDesignStyle.CLEAN,
            animation = WatermarkAnimation.NONE,
            blendMode = WatermarkBlendMode.SCREEN,
            enabled = true
        )
        _uiState.update { it.copy(watermarks = it.watermarks + item, activePresetId = null) }
        return item.id
    }

    fun duplicateWatermark(id: String): String? {
        val orig = _uiState.value.watermarks.firstOrNull { it.id == id } ?: return null
        val copy = orig.copy(
            id = java.util.UUID.randomUUID().toString(),
            posXPercent = (orig.posXPercent + 6f).coerceIn(8f, 92f),
            posYPercent = (orig.posYPercent + 8f).coerceIn(8f, 92f)
        )
        _uiState.update { it.copy(watermarks = it.watermarks + copy, activePresetId = null) }
        return copy.id
    }

    fun deleteWatermark(id: String) {
        _uiState.update { it.copy(watermarks = it.watermarks.filterNot { wm -> wm.id == id }, activePresetId = null) }
    }

    fun updateWatermark(id: String, transform: (WatermarkItem) -> WatermarkItem) {
        _uiState.update { st ->
            st.copy(
                watermarks = st.watermarks.map { if (it.id == id) transform(it) else it },
                activePresetId = null
            )
        }
    }


    // --- Core NLE Tools: Split at Playhead, Speed, Crop, Rotate/Flip, Clip Volume & Canvas Background ---

    fun splitClipAtGlobalTime(globalTimeMs: Long) {
        val st = _uiState.value
        val plan = buildTimeline(st)
        if (plan.entries.isEmpty()) return
        val pos = findEntryAt(plan, globalTimeMs) ?: return
        val entry = pos.entry
        val localTimelineMs = pos.localTimeMs

        if (localTimelineMs < 180L || (entry.durationMs - localTimelineMs) < 180L) {
            _uiState.update { it.copy(statusMessage = "Move playhead slightly inside the clip to split") }
            return
        }

        val clipIdx = entry.clipIndex
        if (clipIdx !in st.clips.indices) return
        val clip = st.clips[clipIdx]
        val trim = effectiveTrim(clip, st.globalTrimEnabled, st.globalTrimMs)
        val spd = clip.speed.coerceIn(0.25f, 8f)
        val splitSourceDelta = (localTimelineMs * spd).toLong().coerceIn(150L, max(150L, trim.trimDurationMs - 150L))
        val rightSourceDur = max(150L, trim.trimDurationMs - splitSourceDelta)

        val leftClip = clip.copy(
            trimStartMs = trim.trimStartMs,
            trimDurationMs = splitSourceDelta,
            customDurationMs = splitSourceDelta,
            normalizedSliceUri = null,
            normalizedSliceStartMs = -1L,
            normalizedSliceDurationMs = -1L
        )
        val rightClip = clip.copy(
            id = UUID.randomUUID().toString(),
            displayName = "${clip.baseName} (Part)",
            trimStartMs = trim.trimStartMs + splitSourceDelta,
            trimDurationMs = rightSourceDur,
            customDurationMs = rightSourceDur,
            normalizedSliceUri = null,
            normalizedSliceStartMs = -1L,
            normalizedSliceDurationMs = -1L
        )

        val updated = st.clips.toMutableList().apply {
            this[clipIdx] = leftClip
            add(clipIdx + 1, rightClip)
        }
        _uiState.update {
            it.copy(
                clips = updated,
                statusMessage = "Split clip at ${"%.1f".format(globalTimeMs / 1000f)}s"
            )
        }
        scheduleBackgroundOptimizer(debounceMs = 500L)
    }

    fun setClipSpeed(clipId: String, speed: Float) {
        val clamped = speed.coerceIn(0.25f, 8.0f)
        _uiState.update { st ->
            st.copy(
                clips = st.clips.map { c ->
                    if (c.id == clipId) {
                        c.copy(
                            speed = clamped,
                            normalizedSliceUri = if (kotlin.math.abs(clamped - 1f) > 0.01f) null else c.normalizedSliceUri
                        )
                    } else c
                }
            )
        }
    }

    fun setClipRotation(clipId: String, rotationDeg: Float) {
        val norm = ((rotationDeg + 180f) % 360f + 360f) % 360f - 180f
        _uiState.update { st ->
            st.copy(clips = st.clips.map { if (it.id == clipId) it.copy(rotationDeg = norm) else it })
        }
    }

    fun rotateClip90(clipId: String) {
        _uiState.update { st ->
            st.copy(
                clips = st.clips.map { c ->
                    if (c.id == clipId) {
                        val snapped = (kotlin.math.round(c.rotationDeg / 90f) * 90f + 90f)
                        val norm = ((snapped + 180f) % 360f + 360f) % 360f - 180f
                        c.copy(rotationDeg = if (norm == -180f) 180f else norm)
                    } else c
                }
            )
        }
    }

    fun toggleClipFlipH(clipId: String) {
        _uiState.update { st ->
            st.copy(clips = st.clips.map { if (it.id == clipId) it.copy(flipH = !it.flipH) else it })
        }
    }

    fun toggleClipFlipV(clipId: String) {
        _uiState.update { st ->
            st.copy(clips = st.clips.map { if (it.id == clipId) it.copy(flipV = !it.flipV) else it })
        }
    }

    fun setClipCrop(clipId: String, left: Float, top: Float, right: Float, bottom: Float) {
        val l = left.coerceIn(0f, 0.45f)
        val r = right.coerceIn(0f, 0.45f)
        val t = top.coerceIn(0f, 0.45f)
        val b = bottom.coerceIn(0f, 0.45f)
        _uiState.update { st ->
            st.copy(
                clips = st.clips.map { c ->
                    if (c.id == clipId) c.copy(cropLeft = l, cropTop = t, cropRight = r, cropBottom = b) else c
                }
            )
        }
    }

    fun applyClipCropPreset(clipId: String, targetAspectRatio: Float?) {
        _uiState.update { st ->
            st.copy(
                clips = st.clips.map { c ->
                    if (c.id != clipId) return@map c
                    if (targetAspectRatio == null || c.width <= 0 || c.height <= 0) {
                        c.copy(cropLeft = 0f, cropTop = 0f, cropRight = 0f, cropBottom = 0f)
                    } else {
                        val srcAspect = c.width.toFloat() / c.height.toFloat()
                        if (srcAspect > targetAspectRatio) {
                            val keepW = (targetAspectRatio / srcAspect).coerceIn(0.15f, 1f)
                            val trimSide = ((1f - keepW) / 2f).coerceIn(0f, 0.45f)
                            c.copy(cropLeft = trimSide, cropRight = trimSide, cropTop = 0f, cropBottom = 0f)
                        } else {
                            val keepH = (srcAspect / targetAspectRatio).coerceIn(0.15f, 1f)
                            val trimVert = ((1f - keepH) / 2f).coerceIn(0f, 0.45f)
                            c.copy(cropLeft = 0f, cropRight = 0f, cropTop = trimVert, cropBottom = trimVert)
                        }
                    }
                }
            )
        }
    }

    fun setClipVolume(clipId: String, volume: Float) {
        val v = volume.coerceIn(0f, 2f)
        _uiState.update { st ->
            st.copy(clips = st.clips.map { if (it.id == clipId) it.copy(volume = v) else it })
        }
    }

    fun resetClipTransforms(clipId: String) {
        _uiState.update { st ->
            st.copy(
                clips = st.clips.map { c ->
                    if (c.id == clipId) {
                        c.copy(
                            zoom = 1f,
                            panX = 0f,
                            panY = 0f,
                            speed = 1f,
                            rotationDeg = 0f,
                            flipH = false,
                            flipV = false,
                            cropLeft = 0f,
                            cropTop = 0f,
                            cropRight = 0f,
                            cropBottom = 0f,
                            volume = 1f
                        )
                    } else c
                },
                statusMessage = "Reset clip transforms & speed"
            )
        }
    }

    fun setCanvasBackgroundType(type: CanvasBackgroundType) {
        _uiState.update { it.copy(canvasBackground = it.canvasBackground.copy(type = type), activePresetId = null) }
    }

    fun setCanvasBackgroundColor(argb: Int) {
        _uiState.update { it.copy(canvasBackground = it.canvasBackground.copy(colorArgb = argb), activePresetId = null) }
    }

    fun setCanvasBackgroundGradientEnd(argb: Int) {
        _uiState.update { it.copy(canvasBackground = it.canvasBackground.copy(gradientEndArgb = argb), activePresetId = null) }
    }

    fun setCanvasBackgroundBlur(strength: Float) {
        _uiState.update {
            it.copy(
                canvasBackground = it.canvasBackground.copy(blurStrength = strength.coerceIn(10f, 100f)),
                activePresetId = null
            )
        }
    }

}
