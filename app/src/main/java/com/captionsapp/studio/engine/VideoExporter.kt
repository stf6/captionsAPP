package com.captionsapp.studio.engine

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PorterDuff
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.FrameDropEffect
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.captionsapp.studio.model.AmbientPreset
import com.captionsapp.studio.model.EditorUiState
import com.captionsapp.studio.model.FocusMode
import com.captionsapp.studio.model.HypnoOverlayType
import com.captionsapp.studio.model.TextAnimationType
import com.captionsapp.studio.model.TextDesignStyle
import com.captionsapp.studio.model.TransitionType
import com.captionsapp.studio.model.buildTimeline
import com.captionsapp.studio.model.computeCoverBaseScales
import com.captionsapp.studio.model.findEntryAt
import com.captionsapp.studio.model.findVoiceSegmentAt
import com.captionsapp.studio.model.isDepthMaskActive
import com.captionsapp.studio.model.resolveExportDimensions
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

@OptIn(UnstableApi::class)
object VideoExporter {

    data class ExportOutput(
        val savedDisplayPath: String,
        val durationMs: Long
    )

    suspend fun normalizeClipSlice(
        context: Context,
        sourceUri: Uri,
        sourceDurationMs: Long,
        startMs: Long,
        durationMs: Long,
        keepAudio: Boolean,
        onProgress: (Float) -> Unit
    ): File {
        val sliceDir = File(context.cacheDir, "slices").apply { mkdirs() }
        val outFile = File(sliceDir, "slice_${System.currentTimeMillis()}_${(Math.random() * 10000).toInt()}.mp4")
        if (outFile.exists()) outFile.delete()

        val safeStart = startMs.coerceIn(0L, max(0L, sourceDurationMs - 200L))
        val paddedEnd = min(sourceDurationMs, safeStart + durationMs + 40L)
        val safeEnd = max(safeStart + 200L, paddedEnd).coerceAtMost(sourceDurationMs)

        val mediaItem = MediaItem.Builder()
            .setUri(sourceUri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(safeStart)
                    .setEndPositionMs(safeEnd)
                    .build()
            )
            .build()

        val frameNormalizer = FrameDropEffect.createDefaultFrameDropEffect(30f)
        val edited = EditedMediaItem.Builder(mediaItem)
            .setRemoveAudio(!keepAudio)
            .setEffects(Effects(emptyList(), listOf<Effect>(frameNormalizer)))
            .build()

        val composition = Composition.Builder(listOf(EditedMediaItemSequence(listOf(edited))))
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .build()

        runTransformerOnMain(
            context = context,
            composition = composition,
            outputPath = outFile.absolutePath,
            targetBitrate = 10_000_000,
            iFrameIntervalSec = 0.5f,
            onProgress = onProgress
        )

        return outFile
    }

    suspend fun exportToGallery(
        context: Context,
        state: EditorUiState,
        onProgress: (Float, String) -> Unit
    ): ExportOutput {
        val plan = buildTimeline(state)
        require(plan.entries.isNotEmpty()) { "Add at least one video clip before exporting." }

        val focusEmojiBitmap: Bitmap? = if (state.focus.enabled && state.focus.mode == FocusMode.EMOJI) {
            onProgress(0.02f, "Loading iOS focus emoji…")
            EmojiCache.loadIosEmojiBitmap(context, state.focus.emoji)
        } else {
            null
        }

        var tempAmbientWav: File? = null
        val ambientSequence: EditedMediaItemSequence? = when (state.ambient.preset) {
            AmbientPreset.NONE -> null
            AmbientPreset.CUSTOM -> {
                val customUri = state.ambient.customUri
                if (customUri != null) {
                    val vol = (state.ambient.volume / 100f).coerceIn(0.02f, 1.0f)
                    val audioProc = AudioGainFadeProcessor(
                        volumeLinear = vol,
                        fadeEdges = state.ambient.fadeEdges,
                        totalDurationMs = plan.totalDurationMs
                    )
                    val item = EditedMediaItem.Builder(MediaItem.fromUri(customUri))
                        .setRemoveVideo(true)
                        .setEffects(Effects(listOf(audioProc), emptyList()))
                        .build()
                    EditedMediaItemSequence(ImmutableList.of(item), /* isLooping= */ true)
                } else {
                    null
                }
            }
            else -> {
                onProgress(0.04f, "Synthesizing ${state.ambient.preset.label}…")
                val wav = AmbientAudioSynth.generateExportWav(
                    context = context,
                    preset = state.ambient.preset,
                    durationMs = plan.totalDurationMs,
                    volumePercent = state.ambient.volume,
                    fadeEdges = state.ambient.fadeEdges
                )
                tempAmbientWav = wav
                val item = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(wav)))
                    .setRemoveVideo(true)
                    .build()
                EditedMediaItemSequence(ImmutableList.of(item), /* isLooping= */ true)
            }
        }

        val voiceUri = state.voice.sourceUri
        val voiceSequence: EditedMediaItemSequence? = if (voiceUri != null && state.voice.includeInMix) {
            val voiceEndMs = if (state.voice.sourceDurationMs > 0L) {
                min(state.voice.sourceDurationMs, plan.totalDurationMs)
            } else {
                plan.totalDurationMs
            }.coerceAtLeast(200L)

            val voiceMediaItem = MediaItem.Builder()
                .setUri(voiceUri)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(0L)
                        .setEndPositionMs(voiceEndMs)
                        .build()
                )
                .build()

            val voiceVol = (state.voice.volume / 100f).coerceIn(0.05f, 1.0f)
            val voiceProc = AudioGainFadeProcessor(
                volumeLinear = voiceVol,
                fadeEdges = false,
                totalDurationMs = voiceEndMs
            )

            val voiceEdited = EditedMediaItem.Builder(voiceMediaItem)
                .setRemoveVideo(true)
                .setEffects(Effects(listOf(voiceProc), emptyList()))
                .build()

            EditedMediaItemSequence(ImmutableList.of(voiceEdited))
        } else {
            null
        }

        val (outW, outH) = resolveExportDimensions(
            option = state.aspectRatio,
            shortSide = state.exportConfig.shortSidePx,
            firstClip = state.clips.firstOrNull()
        )
        val fontOption = state.availableFonts.firstOrNull { it.id == state.style.fontId }
            ?: state.availableFonts.firstOrNull()

        val tempDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val tempFile = File(tempDir, "captionsapp_${System.currentTimeMillis()}.mp4")
        if (tempFile.exists()) tempFile.delete()

        val hasCaptionContent = plan.isVoiceSynced || plan.segments.isNotEmpty()
        val hasAnimatedText = hasCaptionContent && (
            plan.isVoiceSynced ||
                state.style.popAnim ||
                state.style.animationType != TextAnimationType.NONE ||
                state.style.designStyle == TextDesignStyle.HIGHLIGHT_BOX ||
                state.style.designStyle == TextDesignStyle.TV_RETRO ||
                state.style.designStyle == TextDesignStyle.LUMINESCENT ||
                state.style.designStyle == TextDesignStyle.LOVE_HEARTS ||
                state.style.designStyle == TextDesignStyle.RAINBOW_NEON ||
                state.style.designStyle == TextDesignStyle.GLITCH_CYBER ||
                state.style.designStyle == TextDesignStyle.FIRE_EMBERS
            )
        val needsDynamicRedrawPerFrame =
            hasAnimatedText ||
                (state.focus.enabled && state.focus.pulse) ||
                state.transitionType != TransitionType.NONE

        val bmpA = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val bmpB = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val buffers = arrayOf(bmpA, bmpB)
        val canvases = arrayOf(Canvas(bmpA), Canvas(bmpB))
        var bufIdx = 0
        var lastRenderedEntryIdx = -2
        var lastRenderedBucket = -1L

        val dynamicOverlay: TextureOverlay = object : BitmapOverlay() {
            override fun getBitmap(presentationTimeUs: Long): Bitmap {
                val timeMs = (presentationTimeUs / 1000L).coerceAtLeast(0L)
                val active = findEntryAt(plan, timeMs)
                val entryIdx = active?.entry?.entryIndex ?: -1
                val voiceSegPreview = if (plan.isVoiceSynced) findVoiceSegmentAt(plan.voiceSegments, timeMs) else null
                val hasVisibleOverlayNow = (active != null && active.entry.words.isNotEmpty()) ||
                    voiceSegPreview != null ||
                    state.focus.enabled ||
                    state.style.dimBackground ||
                    (state.transitionType != TransitionType.NONE && active != null && active.localTimeMs <= state.transitionDurationMs + 20L)
                val bucket = when {
                    !hasVisibleOverlayNow -> -999L
                    needsDynamicRedrawPerFrame -> timeMs / 16L
                    else -> entryIdx.toLong()
                }

                if (entryIdx == lastRenderedEntryIdx && bucket == lastRenderedBucket && lastRenderedEntryIdx != -2) {
                    return buffers[bufIdx]
                }
                if (!hasVisibleOverlayNow && lastRenderedBucket == -999L) {
                    return buffers[bufIdx]
                }

                bufIdx = 1 - bufIdx
                lastRenderedEntryIdx = entryIdx
                lastRenderedBucket = bucket

                val canvas = canvases[bufIdx]
                canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)

                val voiceSeg = if (plan.isVoiceSynced) findVoiceSegmentAt(plan.voiceSegments, timeMs) else null

                OverlayCanvasRenderer.drawOverlay(
                    canvas = canvas,
                    width = outW,
                    height = outH,
                    context = context,
                    active = active,
                    previewWordsFallback = emptyList(),
                    style = state.style,
                    fontOption = fontOption,
                    focus = state.focus,
                    focusEmojiBitmap = focusEmojiBitmap,
                    transitionType = state.transitionType,
                    transitionDurationMs = state.transitionDurationMs,
                    globalTimeMs = timeMs,
                    hypnoForPreview = null,
                    voiceSegment = voiceSeg,
                    isVoiceSynced = plan.isVoiceSynced,
                    activeWordHighlight = state.voice.activeWordHighlight,
                    accentColorArgb = state.accentColorArgb,
                    settledPreviewOverride = false
                )

                return buffers[bufIdx]
            }
        }

        val keepAudio = state.exportConfig.keepClipAudio

        val editedItems = plan.entries.map { entry ->
            val clipping = MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(entry.playbackStartMs)
                .setEndPositionMs(entry.playbackStartMs + entry.sourceDurationMs)
                .build()

            val mediaItem = MediaItem.Builder()
                .setUri(entry.playbackUri)
                .setClippingConfiguration(clipping)
                .build()

            val spd = entry.clip.speed.coerceIn(0.25f, 8f)
            val hasSpeedChange = abs(spd - 1f) > 0.01f
            val clipVol = entry.clip.volume.coerceIn(0f, 2f)
            val effectiveKeepAudio = keepAudio && clipVol > 0.01f

            val videoEffects = buildList<Effect> {
                if (hasSpeedChange) {
                    add(SpeedChangeEffect(spd))
                }
                add(FrameDropEffect.createDefaultFrameDropEffect(30f))
                add(
                    ClipTransformGlEffect(
                        outW = outW,
                        outH = outH,
                        clip = entry.clip,
                        background = state.canvasBackground
                    )
                )
            }

            val audioProcessors = buildList<AudioProcessor> {
                if (effectiveKeepAudio && hasSpeedChange) {
                    add(SonicAudioProcessor().apply { setSpeed(spd) })
                }
                if (effectiveKeepAudio && abs(clipVol - 1f) > 0.02f) {
                    add(
                        AudioGainFadeProcessor(
                            volumeLinear = clipVol,
                            fadeEdges = false,
                            totalDurationMs = entry.durationMs
                        )
                    )
                }
            }

            val perItemEffects = Effects(audioProcessors, videoEffects)

            EditedMediaItem.Builder(mediaItem)
                .setRemoveAudio(!effectiveKeepAudio)
                .setEffects(perItemEffects)
                .build()
        }

        val videoSequence = EditedMediaItemSequence(editedItems)
        val sequences = buildList {
            add(videoSequence)
            if (ambientSequence != null) add(ambientSequence)
            if (voiceSequence != null) add(voiceSequence)
        }

        val depthActive = isDepthMaskActive(state.depth)
        val compositionVideoEffects = buildList<Effect> {
            if (depthActive) {
                add(
                    DepthCompositeGlEffect(
                        appContext = context.applicationContext,
                        state = state,
                        plan = plan,
                        fontOption = fontOption,
                        focusEmojiBitmap = focusEmojiBitmap
                    )
                )
            } else {
                if (state.hypno.type != HypnoOverlayType.NONE && state.hypno.opacity > 0.5f) {
                    add(HypnoGlEffect(state.hypno))
                }
                add(OverlayEffect(ImmutableList.of(dynamicOverlay)))
            }
            if (state.watermarks.any { it.enabled && it.text.isNotBlank() }) {
                add(
                    WatermarkGlEffect(
                        appContext = context.applicationContext,
                        watermarks = state.watermarks,
                        captionStyle = state.style,
                        fontOption = fontOption
                    )
                )
            }
        }

        val composition = Composition.Builder(sequences)
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .setEffects(Effects(emptyList(), compositionVideoEffects))
            .build()

        val targetBitrate = when {
            state.exportConfig.shortSidePx >= 2160 -> 20_000_000
            state.exportConfig.shortSidePx >= 1080 -> 10_000_000
            else -> 5_500_000
        }

        try {
            runTransformerOnMain(
                context = context,
                composition = composition,
                outputPath = tempFile.absolutePath,
                targetBitrate = targetBitrate,
                iFrameIntervalSec = 1f,
                onProgress = { pct ->
                    val scaled = 0.06f + pct * 0.89f
                    onProgress(scaled, "Hardware encoding MP4 (${(pct * 100).toInt()}%)…")
                }
            )

            onProgress(0.97f, "Saving to Gallery (Movies/CaptionsAPP)…")
            val savedPath = saveMp4ToMediaStore(context, tempFile)
            onProgress(1f, "Saved to Gallery!")
            return ExportOutput(savedPath, plan.totalDurationMs)
        } finally {
            if (!bmpA.isRecycled) bmpA.recycle()
            if (!bmpB.isRecycled) bmpB.recycle()
            if (tempFile.exists()) tempFile.delete()
            if (tempAmbientWav != null && tempAmbientWav.exists()) tempAmbientWav.delete()
        }
    }

    private suspend fun runTransformerOnMain(
        context: Context,
        composition: Composition,
        outputPath: String,
        targetBitrate: Int,
        iFrameIntervalSec: Float,
        onProgress: (Float) -> Unit
    ) = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine<Unit> { cont ->
            val handler = Handler(Looper.getMainLooper())
            val progressHolder = ProgressHolder()
            var finished = false
            var transformer: Transformer? = null

            val pollRunnable = object : Runnable {
                override fun run() {
                    if (finished) return
                    val t = transformer ?: return
                    val state = t.getProgress(progressHolder)
                    if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                        onProgress((progressHolder.progress / 100f).coerceIn(0f, 1f))
                    }
                    handler.postDelayed(this, 100L)
                }
            }

            val videoEncoderSettings = VideoEncoderSettings.Builder()
                .setBitrate(targetBitrate)
                .setiFrameIntervalSeconds(iFrameIntervalSec)
                .build()

            val encoderFactory = DefaultEncoderFactory.Builder(context)
                .setRequestedVideoEncoderSettings(videoEncoderSettings)
                .setEnableFallback(true)
                .build()

            transformer = Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setEncoderFactory(encoderFactory)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        if (finished) return
                        finished = true
                        handler.removeCallbacks(pollRunnable)
                        onProgress(1f)
                        if (cont.isActive) cont.resume(Unit)
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException
                    ) {
                        if (finished) return
                        finished = true
                        handler.removeCallbacks(pollRunnable)
                        if (cont.isActive) {
                            cont.resumeWithException(
                                IllegalStateException(
                                    exportException.localizedMessage ?: "Hardware video processing failed",
                                    exportException
                                )
                            )
                        }
                    }
                })
                .build()

            cont.invokeOnCancellation {
                finished = true
                handler.removeCallbacks(pollRunnable)
                handler.post {
                    try {
                        transformer?.cancel()
                    } catch (_: Throwable) {
                    }
                }
            }

            transformer.start(composition, outputPath)
            handler.postDelayed(pollRunnable, 100L)
        }
    }

    private suspend fun saveMp4ToMediaStore(context: Context, sourceFile: File): String =
        withContext(Dispatchers.IO) {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val fileName = "CaptionsAPP_$stamp.mp4"

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/CaptionsAPP")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                val itemUri = resolver.insert(collection, values)
                    ?: throw IllegalStateException("Could not create Gallery entry for exported MP4")

                try {
                    resolver.openOutputStream(itemUri)?.use { out ->
                        sourceFile.inputStream().use { input -> input.copyTo(out) }
                    } ?: throw IllegalStateException("Could not open Gallery output stream")

                    val doneValues = ContentValues().apply {
                        put(MediaStore.Video.Media.IS_PENDING, 0)
                    }
                    resolver.update(itemUri, doneValues, null, null)
                } catch (err: Throwable) {
                    resolver.delete(itemUri, null, null)
                    throw err
                }
                "Movies/CaptionsAPP/$fileName"
            } else {
                val outDir = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "CaptionsAPP")
                    .apply { mkdirs() }
                val dest = File(outDir, fileName)
                sourceFile.copyTo(dest, overwrite = true)
                dest.absolutePath
            }
        }
}
