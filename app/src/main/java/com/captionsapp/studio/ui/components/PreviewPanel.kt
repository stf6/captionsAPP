package com.captionsapp.studio.ui.components

import android.graphics.Bitmap
import android.view.HapticFeedbackConstants
import android.graphics.Paint
import android.graphics.RectF
import android.view.LayoutInflater
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.PlayerView
import com.captionsapp.studio.R
import com.captionsapp.studio.engine.BodyVfxRenderer
import com.captionsapp.studio.engine.HypnoOverlayRenderer
import com.captionsapp.studio.engine.OverlayCanvasRenderer
import com.captionsapp.studio.engine.PersonDepthSegmenter
import com.captionsapp.studio.model.ActiveTimelinePosition
import com.captionsapp.studio.model.AmbientPreset
import com.captionsapp.studio.model.BodyVfxType
import com.captionsapp.studio.model.CanvasBackgroundType
import com.captionsapp.studio.model.EditorUiState
import com.captionsapp.studio.model.HypnoOverlayType
import com.captionsapp.studio.model.TextAnimationType
import com.captionsapp.studio.model.TextDesignStyle
import com.captionsapp.studio.model.WatermarkAnimation
import com.captionsapp.studio.model.TimelineEntry
import com.captionsapp.studio.model.TimelinePlan
import com.captionsapp.studio.model.VideoClip
import com.captionsapp.studio.model.aspectRatioDisplayLabel
import com.captionsapp.studio.model.computeCoverBaseScales
import com.captionsapp.studio.model.findEntryAt
import com.captionsapp.studio.model.findVoiceSegmentAt
import com.captionsapp.studio.model.isDepthMaskActive
import com.captionsapp.studio.model.resolveAspectRatioFloat
import com.captionsapp.studio.ui.theme.BgDark
import com.captionsapp.studio.ui.theme.BorderDark
import com.captionsapp.studio.ui.theme.PanelAlt
import com.captionsapp.studio.ui.theme.PanelDark
import com.captionsapp.studio.ui.theme.PinkAccent
import com.captionsapp.studio.ui.theme.TextMuted
import com.captionsapp.studio.ui.theme.TextPrimary
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private enum class PreviewEditLayer {
    VIDEO,
    TEXT,
    WATERMARK
}

private enum class ActiveGestureMode {
    DRAG_VIDEO,
    DRAG_TEXT,
    RESIZE_TEXT,
    RESIZE_TEXT_WIDTH,
    ROTATE_TEXT,
    TAP_RESET_TEXT,
    DRAG_WATERMARK,
    RESIZE_WATERMARK,
    ROTATE_WATERMARK,
    TAP_RESET_WATERMARK,
    TAP_OUTSIDE_TEXT
}

private class CaptionBoundsHolder {
    var bounds: OverlayCanvasRenderer.CaptionBounds? = null
}

private class WatermarkBoundsHolder {
    var boundsById: Map<String, OverlayCanvasRenderer.CaptionBounds> = emptyMap()
}

// Dual-ExoPlayer Pre-Roll Ping-Pong Preview + Interactive Drag & Resize Captions (Filmora/CapCut style)
// + Video Frame Outline + Magnetic Center Snap Guides + GPU Hypno + Live Text Animation Replay
@OptIn(UnstableApi::class)
@Composable
fun PreviewPanel(
    state: EditorUiState,
    plan: TimelinePlan,
    focusEmojiBitmap: Bitmap?,
    seekRequestMs: Long?,
    onSeekRequestConsumed: () -> Unit,
    onActiveClipChanged: (String?) -> Unit,
    onPlayingChanged: (Boolean) -> Unit,
    onStopAuditionAudio: () -> Unit,
    onUpdateFraming: (clipId: String, zoom: Float, panX: Float, panY: Float) -> Unit,
    onFitFraming: (clipId: String) -> Unit,
    onResetFraming: (clipId: String) -> Unit,
    onUpdateCaptionTransform: (posXPercent: Float, posYPercent: Float, fontSizePx: Float) -> Unit,
    onUpdateCaptionMaxWidth: (Float) -> Unit,
    onResetCaptionPosition: () -> Unit,
    onSelectExportQuality: (Int) -> Unit,
    onKeepAudioChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    compactFilmoraMode: Boolean = false,
    onCurrentTimeChanged: (Long) -> Unit = {},
    selectedWatermarkId: String? = null,
    onSelectWatermark: (String?) -> Unit = {},
    onUpdateWatermarkTransform: (id: String, posXPercent: Float, posYPercent: Float, fontSizePx: Float) -> Unit = { _, _, _, _ -> },
    onUpdateWatermarkOpacity: (id: String, opacity: Float) -> Unit = { _, _ -> },
    onUpdateCaptionRotation: (Float) -> Unit = {},
    onUpdateWatermarkRotation: (id: String, rotationDeg: Float) -> Unit = { _, _ -> },
    onResetWatermarkPosition: (id: String) -> Unit = {}
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val density = LocalDensity.current
    val handleHitRadiusPx = with(density) { 26.dp.toPx() }
    val textBoxSlopPx = with(density) { 14.dp.toPx() }

    var isPlaying by remember { mutableStateOf(false) }
    var currentTimeMs by remember { mutableLongStateOf(0L) }
    var idleEffectClockMs by remember { mutableLongStateOf(0L) }
    var animReplayElapsedMs by remember { mutableStateOf<Long?>(null) }
    var isScrubbing by remember { mutableStateOf(false) }
    var activeSlot by remember { mutableIntStateOf(0) }
    var activeEntryIdx by remember { mutableIntStateOf(-1) }
    var standbyEntryIdx by remember { mutableIntStateOf(-1) }
    var standbyPreRolled by remember { mutableStateOf(false) }
    var pendingCueAfterCutMs by remember { mutableLongStateOf(0L) }

    var frameWidthPx by remember { mutableFloatStateOf(1f) }
    var frameHeightPx by remember { mutableFloatStateOf(1f) }

    // Interactive Layer Selection (Video vs Text) + Magnetic Center Snap & Framing Guide State
    var editLayer by remember { mutableStateOf(PreviewEditLayer.VIDEO) }
    val captionBoundsHolder = remember { CaptionBoundsHolder() }
    val watermarkBoundsHolder = remember { WatermarkBoundsHolder() }
    var isAdjustingLayer by remember { mutableStateOf(false) }
    var snappedCenterX by remember { mutableStateOf(false) }
    var snappedCenterY by remember { mutableStateOf(false) }
    var snappedAngle by remember { mutableStateOf(false) }
    var lastGestureAtMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(lastGestureAtMs) {
        if (lastGestureAtMs > 0L) {
            delay(360L)
            if (System.currentTimeMillis() - lastGestureAtMs >= 340L) {
                isAdjustingLayer = false
                snappedCenterX = false
                snappedCenterY = false
            }
        }
    }

    val playerViews = remember { arrayOfNulls<PlayerView>(2) }
    var depthCutoutBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var depthEdgeBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var depthClipIdMatched by remember { mutableStateOf<String?>(null) }

    val depthMaskActive = isDepthMaskActive(state.depth)
    val latestDepthConfig by rememberUpdatedState(state.depth)
    val latestActiveSlot by rememberUpdatedState(activeSlot)

    val trackSelectors = remember(context) {
        arrayOf(DefaultTrackSelector(context), DefaultTrackSelector(context))
    }

    val players = remember(context) {
        arrayOf(
            ExoPlayer.Builder(context)
                .setTrackSelector(trackSelectors[0])
                .build()
                .apply {
                    repeatMode = Player.REPEAT_MODE_OFF
                    playWhenReady = false
                },
            ExoPlayer.Builder(context)
                .setTrackSelector(trackSelectors[1])
                .build()
                .apply {
                    repeatMode = Player.REPEAT_MODE_OFF
                    playWhenReady = false
                }
        )
    }

    val ambientPlayer = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ALL
            playWhenReady = false
        }
    }

    val voicePlayer = remember(context) {
        val voiceSelector = DefaultTrackSelector(context).apply {
            setParameters(buildUponParameters().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true))
        }
        ExoPlayer.Builder(context)
            .setTrackSelector(voiceSelector)
            .build()
            .apply {
                repeatMode = Player.REPEAT_MODE_OFF
                playWhenReady = false
            }
    }

    DisposableEffect(players, ambientPlayer, voicePlayer) {
        onDispose {
            onPlayingChanged(false)
            players.forEach { p ->
                try {
                    p.release()
                } catch (_: Throwable) {
                }
            }
            try {
                ambientPlayer.release()
            } catch (_: Throwable) {
            }
            try {
                voicePlayer.release()
            } catch (_: Throwable) {
            }
        }
    }

    LaunchedEffect(isPlaying) {
        onPlayingChanged(isPlaying)
        if (isPlaying) animReplayElapsedMs = null
    }

    LaunchedEffect(currentTimeMs) {
        onCurrentTimeChanged(currentTimeMs)
    }

    LaunchedEffect(state.ambientPreviewUri, state.ambient.preset) {
        val uri = state.ambientPreviewUri
        if (state.ambient.preset == AmbientPreset.NONE || uri == null) {
            ambientPlayer.pause()
            ambientPlayer.clearMediaItems()
        } else {
            ambientPlayer.setMediaItem(MediaItem.fromUri(uri))
            ambientPlayer.prepare()
            ambientPlayer.volume = (state.ambient.volume / 100f).coerceIn(0f, 1f)
            if (isPlaying || state.isAuditioningAudio) {
                ambientPlayer.play()
            }
        }
    }

    LaunchedEffect(state.ambient.volume) {
        ambientPlayer.volume = (state.ambient.volume / 100f).coerceIn(0f, 1f)
    }

    LaunchedEffect(isPlaying, state.isAuditioningAudio, state.ambient.preset, state.ambientPreviewUri) {
        val shouldPlayAmbient =
            (isPlaying || state.isAuditioningAudio) &&
                state.ambient.preset != AmbientPreset.NONE &&
                state.ambientPreviewUri != null

        if (shouldPlayAmbient) {
            ambientPlayer.volume = (state.ambient.volume / 100f).coerceIn(0f, 1f)
            if (!ambientPlayer.isPlaying) {
                ambientPlayer.playWhenReady = true
                ambientPlayer.play()
            }
        } else {
            ambientPlayer.pause()
        }
    }

    val voiceUri = state.voice.sourceUri
    val voiceMixEnabled by rememberUpdatedState(state.voice.includeInMix && voiceUri != null)
    val voiceVolumeLinear by rememberUpdatedState((state.voice.volume / 100f).coerceIn(0f, 1f))
    val voiceDurationMsLatest by rememberUpdatedState(state.voice.sourceDurationMs)

    LaunchedEffect(voiceUri) {
        if (voiceUri == null) {
            voicePlayer.pause()
            voicePlayer.clearMediaItems()
        } else {
            voicePlayer.setMediaItem(MediaItem.fromUri(voiceUri))
            voicePlayer.prepare()
            voicePlayer.volume = voiceVolumeLinear
            voicePlayer.seekTo(currentTimeMs.coerceAtLeast(0L))
        }
    }

    LaunchedEffect(state.voice.volume) {
        voicePlayer.volume = (state.voice.volume / 100f).coerceIn(0f, 1f)
    }

    LaunchedEffect(isPlaying, isScrubbing, state.voice.includeInMix, voiceUri) {
        val shouldPlayVoice = isPlaying && !isScrubbing && state.voice.includeInMix && voiceUri != null
        if (shouldPlayVoice) {
            voicePlayer.volume = voiceVolumeLinear
            if (voiceDurationMsLatest <= 0L || currentTimeMs < voiceDurationMsLatest) {
                if (abs(voicePlayer.currentPosition - currentTimeMs) > 140L) {
                    voicePlayer.seekTo(currentTimeMs.coerceAtLeast(0L))
                }
                voicePlayer.playWhenReady = true
                voicePlayer.play()
            } else {
                voicePlayer.pause()
            }
        } else {
            voicePlayer.pause()
        }
    }

    val needsContinuousIdleClock = !isPlaying && (
        state.hypno.type != HypnoOverlayType.NONE ||
            (state.depth.enabled && state.depth.bodyVfx != BodyVfxType.NONE) ||
            state.style.animationType == TextAnimationType.FLOAT_WAVE ||
            state.style.designStyle == TextDesignStyle.TV_RETRO ||
            state.style.designStyle == TextDesignStyle.LUMINESCENT ||
            state.style.designStyle == TextDesignStyle.LOVE_HEARTS ||
            state.style.designStyle == TextDesignStyle.RAINBOW_NEON ||
            state.style.designStyle == TextDesignStyle.GLITCH_CYBER ||
            state.style.designStyle == TextDesignStyle.FIRE_EMBERS ||
            state.watermarks.any { wm ->
                wm.enabled && wm.text.isNotBlank() && (
                    wm.animation != WatermarkAnimation.NONE ||
                        wm.designStyle == TextDesignStyle.RAINBOW_NEON ||
                        wm.designStyle == TextDesignStyle.GLITCH_CYBER ||
                        wm.designStyle == TextDesignStyle.FIRE_EMBERS ||
                        wm.designStyle == TextDesignStyle.TV_RETRO ||
                        wm.designStyle == TextDesignStyle.LUMINESCENT
                    )
            }
        )

    LaunchedEffect(needsContinuousIdleClock) {
        if (needsContinuousIdleClock) {
            var lastTick = System.currentTimeMillis()
            while (needsContinuousIdleClock) {
                val now = System.currentTimeMillis()
                idleEffectClockMs += (now - lastTick).coerceIn(0L, 60L)
                lastTick = now
                delay(16L)
            }
        }
    }

    LaunchedEffect(state.style.animationType, state.activeTextTemplateId) {
        if (!isPlaying && state.style.animationType != TextAnimationType.NONE &&
            state.style.animationType != TextAnimationType.FLOAT_WAVE
        ) {
            val start = System.currentTimeMillis()
            while (!isPlaying) {
                val elapsed = System.currentTimeMillis() - start
                if (elapsed > 960L) {
                    animReplayElapsedMs = null
                    break
                }
                animReplayElapsedMs = elapsed
                delay(16L)
            }
        } else {
            animReplayElapsedMs = null
        }
    }

    val keepClipAudioLatest by rememberUpdatedState(state.exportConfig.keepClipAudio)

    LaunchedEffect(state.exportConfig.keepClipAudio) {
        val disableAudio = !state.exportConfig.keepClipAudio
        trackSelectors.forEach { selector ->
            selector.setParameters(
                selector.buildUponParameters()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, disableAudio)
            )
        }
        players[activeSlot].volume = if (disableAudio) 0f else (plan.entries.getOrNull(activeEntryIdx)?.clip?.volume ?: 1f).coerceIn(0f, 1f)
        players[1 - activeSlot].volume = 0f
    }

    fun buildClippedMediaItem(entry: TimelineEntry): MediaItem {
        return MediaItem.Builder()
            .setUri(entry.playbackUri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(entry.playbackStartMs)
                    .setEndPositionMs(entry.playbackStartMs + entry.sourceDurationMs)
                    .build()
            )
            .build()
    }

    fun cueSlot(slotIdx: Int, entry: TimelineEntry, startOffsetMs: Long, autoPlay: Boolean, muted: Boolean) {
        val p = players[slotIdx]
        val spd = entry.clip.speed.coerceIn(0.25f, 8f)
        val srcOffsetMs = (startOffsetMs * spd).roundToLong().coerceIn(0L, max(0L, entry.sourceDurationMs - 1L))
        p.playWhenReady = false
        p.setPlaybackSpeed(spd)
        p.volume = if (muted) 0f else entry.clip.volume.coerceIn(0f, 1f)
        p.setMediaItem(buildClippedMediaItem(entry), srcOffsetMs)
        p.prepare()
        p.playWhenReady = autoPlay
    }

    fun cueStandbyFor(currentIdx: Int, currentPlan: TimelinePlan) {
        standbyPreRolled = false
        if (currentPlan.entries.isEmpty()) {
            standbyEntryIdx = -1
            return
        }
        val standbySlot = 1 - activeSlot
        val nextIdx = (currentIdx + 1) % currentPlan.entries.size
        val nextEntry = currentPlan.entries[nextIdx]
        standbyEntryIdx = nextIdx
        cueSlot(standbySlot, nextEntry, 0L, autoPlay = false, muted = true)
    }

    fun syncVoicePosition(targetMs: Long, shouldPlay: Boolean) {
        if (voiceUri == null) return
        if (!voiceMixEnabled) {
            voicePlayer.pause()
            return
        }
        val clamped = targetMs.coerceAtLeast(0L)
        voicePlayer.seekTo(clamped)
        voicePlayer.volume = voiceVolumeLinear
        if (shouldPlay && (voiceDurationMsLatest <= 0L || clamped < voiceDurationMsLatest)) {
            voicePlayer.playWhenReady = true
            voicePlayer.play()
        } else {
            voicePlayer.pause()
        }
    }

    fun jumpToGlobalTime(targetMs: Long, keepPlaying: Boolean) {
        if (plan.entries.isEmpty()) return
        val pos = findEntryAt(plan, targetMs) ?: return
        val entry = pos.entry

        players[0].pause()
        players[1].pause()
        pendingCueAfterCutMs = 0L

        activeEntryIdx = entry.entryIndex
        currentTimeMs = pos.globalTimeMs
        cueSlot(
            slotIdx = activeSlot,
            entry = entry,
            startOffsetMs = pos.localTimeMs,
            autoPlay = keepPlaying,
            muted = !keepClipAudioLatest
        )
        cueStandbyFor(entry.entryIndex, plan)
        syncVoicePosition(pos.globalTimeMs, keepPlaying)
    }

    val playlistSignature = remember(plan.entries) {
        plan.entries.joinToString(";") { "${it.playbackUri}|${it.playbackStartMs}|${it.sourceDurationMs}|${it.clip.speed}" }
    }

    LaunchedEffect(playlistSignature) {
        if (plan.entries.isEmpty()) {
            isPlaying = false
            players[0].pause()
            players[1].pause()
            voicePlayer.pause()
            players[0].clearMediaItems()
            players[1].clearMediaItems()
            activeEntryIdx = -1
            standbyEntryIdx = -1
            standbyPreRolled = false
            currentTimeMs = 0L
            onActiveClipChanged(null)
            return@LaunchedEffect
        }

        val preserved = currentTimeMs.coerceIn(0L, max(0L, plan.totalDurationMs - 1L))
        jumpToGlobalTime(preserved, keepPlaying = isPlaying)
    }

    fun scrubToGlobalTime(targetMs: Long) {
        if (plan.entries.isEmpty()) return
        val pos = findEntryAt(plan, targetMs) ?: return
        val entry = pos.entry
        if (entry.entryIndex == activeEntryIdx && players[activeSlot].playbackState != Player.STATE_IDLE) {
            players[0].pause()
            players[1].pause()
            currentTimeMs = pos.globalTimeMs
            val spd = entry.clip.speed.coerceIn(0.25f, 8f)
            val srcSeekMs = (pos.localTimeMs * spd).roundToLong().coerceIn(0L, max(0L, entry.sourceDurationMs - 1L))
            players[activeSlot].setPlaybackSpeed(spd)
            players[activeSlot].seekTo(srcSeekMs)
            syncVoicePosition(pos.globalTimeMs, shouldPlay = false)
        } else {
            jumpToGlobalTime(targetMs, keepPlaying = false)
        }
    }

    LaunchedEffect(seekRequestMs, plan) {
        val req = seekRequestMs ?: return@LaunchedEffect
        onSeekRequestConsumed()
        if (plan.entries.isEmpty()) return@LaunchedEffect
        isPlaying = false
        scrubToGlobalTime(req)
    }

    LaunchedEffect(isPlaying, plan, isScrubbing) {
        if (!isPlaying || isScrubbing || plan.entries.isEmpty()) return@LaunchedEffect

        if (activeEntryIdx !in plan.entries.indices) {
            jumpToGlobalTime(currentTimeMs, keepPlaying = true)
        } else {
            val activeP = players[activeSlot]
            if (activeP.playbackState == Player.STATE_ENDED) {
                activeP.seekTo(0L)
            }
            activeP.volume = if (keepClipAudioLatest) (plan.entries.getOrNull(activeEntryIdx)?.clip?.volume ?: 1f).coerceIn(0f, 1f) else 0f
            activeP.playWhenReady = true
            activeP.play()
        }

        while (isPlaying && !isScrubbing && plan.entries.isNotEmpty()) {
            val curEntry = plan.entries.getOrNull(activeEntryIdx)
            if (curEntry == null) {
                jumpToGlobalTime(0L, keepPlaying = true)
                delay(16L)
                continue
            }

            if (pendingCueAfterCutMs > 0L && System.currentTimeMillis() >= pendingCueAfterCutMs) {
                pendingCueAfterCutMs = 0L
                cueStandbyFor(curEntry.entryIndex, plan)
            }

            val activeP = players[activeSlot]
            val standbySlot = 1 - activeSlot
            val standbyP = players[standbySlot]
            val curSpd = curEntry.clip.speed.coerceIn(0.25f, 8f)
            if (abs(activeP.playbackParameters.speed - curSpd) > 0.01f) {
                activeP.setPlaybackSpeed(curSpd)
            }
            activeP.volume = if (keepClipAudioLatest) curEntry.clip.volume.coerceIn(0f, 1f) else 0f
            val localPos = (activeP.currentPosition.coerceAtLeast(0L) / curSpd).roundToLong()
            val remainingMs = curEntry.durationMs - localPos

            val nextIdx = (curEntry.entryIndex + 1) % plan.entries.size
            if (!standbyPreRolled &&
                standbyEntryIdx == nextIdx &&
                remainingMs in 18L..90L &&
                standbyP.playbackState == Player.STATE_READY
            ) {
                standbyPreRolled = true
                standbyP.volume = 0f
                standbyP.playWhenReady = true
                standbyP.play()
            }

            val reachedEnd =
                activeP.playbackState == Player.STATE_ENDED ||
                    (activeP.playbackState == Player.STATE_READY && localPos >= max(16L, curEntry.durationMs - 16L))

            if (reachedEnd) {
                val nextEntry = plan.entries[nextIdx]
                val wrappedToStart = nextIdx == 0
                if (standbyEntryIdx == nextIdx) {
                    standbyP.volume = if (keepClipAudioLatest) nextEntry.clip.volume.coerceIn(0f, 1f) else 0f
                    if (!standbyPreRolled) {
                        standbyP.playWhenReady = true
                        standbyP.play()
                    }
                    activeSlot = standbySlot
                    activeEntryIdx = nextIdx
                    standbyPreRolled = false
                    currentTimeMs = nextEntry.startTimeMs
                    if (wrappedToStart) {
                        syncVoicePosition(0L, shouldPlay = true)
                    }

                    activeP.volume = 0f
                    activeP.pause()
                    if (nextEntry.durationMs > 450L) {
                        standbyEntryIdx = -1
                        pendingCueAfterCutMs = System.currentTimeMillis() + 60L
                    } else {
                        cueStandbyFor(nextIdx, plan)
                    }
                } else {
                    jumpToGlobalTime(nextEntry.startTimeMs, keepPlaying = true)
                }
            } else {
                val clampedLocal = localPos.coerceIn(0L, max(0L, curEntry.durationMs - 1L))
                currentTimeMs = curEntry.startTimeMs + clampedLocal
            }

            delay(16L)
        }
    }

    val activePosition = remember(plan, currentTimeMs) { findEntryAt(plan, currentTimeMs) }
    val activeClip: VideoClip? = activePosition?.entry?.clip
    val latestActiveClip by rememberUpdatedState(activeClip)
    val standbyClip: VideoClip? = plan.entries.getOrNull(standbyEntryIdx)?.clip
    val firstClip: VideoClip? = state.clips.firstOrNull()

    LaunchedEffect(activeClip?.id) {
        onActiveClipChanged(activeClip?.id)
    }

    // Real-time continuous offline Person Depth Mask loop during playback (~20-30fps, zero UI jank)
    LaunchedEffect(depthMaskActive, isPlaying, plan.entries.isNotEmpty()) {
        if (!depthMaskActive || plan.entries.isEmpty()) {
            depthCutoutBitmap = null
            depthEdgeBitmap = null
            depthClipIdMatched = null
            return@LaunchedEffect
        }
        if (!isPlaying) return@LaunchedEffect

        while (depthMaskActive && isPlaying) {
            val tv = playerViews[latestActiveSlot]?.videoSurfaceView as? TextureView
            val clipNow = latestActiveClip
            if (tv != null && tv.isAvailable && tv.width > 8 && tv.height > 8 && clipNow != null) {
                val capW = tv.width.coerceAtMost(320).coerceAtLeast(96)
                val capH = ((capW.toFloat() * tv.height.toFloat()) / tv.width.toFloat()).roundToInt().coerceIn(96, 560)
                val captured = try {
                    tv.getBitmap(capW, capH)
                } catch (_: Throwable) {
                    null
                }
                if (captured != null) {
                    val dCfg = latestDepthConfig
                    val res = PersonDepthSegmenter.segmentForPreview(
                        srcFrameBitmap = captured,
                        threshold = dCfg.maskThreshold,
                        edgeSoftness = dCfg.edgeSoftness,
                        computeEdgeGlow = dCfg.bodyVfx == BodyVfxType.BODY_OUTLINE,
                        edgeColorArgb = dCfg.vfxColorArgb
                    )
                    captured.recycle()
                    if (res != null) {
                        depthCutoutBitmap = res.cutoutBitmap
                        depthEdgeBitmap = res.edgeGlowBitmap
                        depthClipIdMatched = clipNow.id
                    }
                }
            }
            delay(28L)
        }
    }

    // Paused / scrubbed / settings-changed Person Depth Mask refresh (retries briefly until TextureView paints first frame)
    LaunchedEffect(
        depthMaskActive,
        isPlaying,
        activeClip?.id,
        activeSlot,
        currentTimeMs / 80L,
        state.depth.maskThreshold,
        state.depth.edgeSoftness,
        state.depth.bodyVfx,
        state.depth.vfxColorArgb
    ) {
        if (!depthMaskActive || isPlaying || plan.entries.isEmpty()) return@LaunchedEffect
        val clipNow = activeClip ?: return@LaunchedEffect

        for (attempt in 0 until 5) {
            delay(if (attempt == 0) 90L else 140L)
            val tv = playerViews[activeSlot]?.videoSurfaceView as? TextureView
            if (tv != null && tv.isAvailable && tv.width > 8 && tv.height > 8) {
                val capW = tv.width.coerceAtMost(360).coerceAtLeast(96)
                val capH = ((capW.toFloat() * tv.height.toFloat()) / tv.width.toFloat()).roundToInt().coerceIn(96, 620)
                val captured = try {
                    tv.getBitmap(capW, capH)
                } catch (_: Throwable) {
                    null
                }
                if (captured != null) {
                    val midPx = captured.getPixel(capW / 2, capH / 2)
                    val topPx = captured.getPixel(capW / 3, capH / 3)
                    val isLikelyBlank = (midPx and 0x00FFFFFF) == 0 && (topPx and 0x00FFFFFF) == 0
                    val res = PersonDepthSegmenter.segmentForPreview(
                        srcFrameBitmap = captured,
                        threshold = state.depth.maskThreshold,
                        edgeSoftness = state.depth.edgeSoftness,
                        computeEdgeGlow = state.depth.bodyVfx == BodyVfxType.BODY_OUTLINE,
                        edgeColorArgb = state.depth.vfxColorArgb
                    )
                    captured.recycle()
                    if (res != null) {
                        depthCutoutBitmap = res.cutoutBitmap
                        depthEdgeBitmap = res.edgeGlowBitmap
                        depthClipIdMatched = clipNow.id
                    }
                    if (!isLikelyBlank) break
                }
            }
        }
    }

    val fontOption = remember(state.availableFonts, state.style.fontId) {
        state.availableFonts.firstOrNull { it.id == state.style.fontId } ?: state.availableFonts.firstOrNull()
    }
    val previewFallbackWords = remember(plan.segments) {
        plan.segments.firstOrNull()?.words ?: emptyList()
    }

    val slot0Clip = if (activeSlot == 0) activeClip else standbyClip
    val slot1Clip = if (activeSlot == 1) activeClip else standbyClip

    val latestStyle by rememberUpdatedState(state.style)
    val latestEditLayer by rememberUpdatedState(editLayer)
    val latestIsPlaying by rememberUpdatedState(isPlaying)
    val latestFrameW by rememberUpdatedState(frameWidthPx)
    val latestFrameH by rememberUpdatedState(frameHeightPx)
    val latestOnUpdateFraming by rememberUpdatedState(onUpdateFraming)
    val latestOnUpdateCaptionTransform by rememberUpdatedState(onUpdateCaptionTransform)
    val latestOnUpdateCaptionMaxWidth by rememberUpdatedState(onUpdateCaptionMaxWidth)
    val latestOnResetCaptionPosition by rememberUpdatedState(onResetCaptionPosition)
    val latestWatermarks by rememberUpdatedState(state.watermarks)
    val latestSelectedWatermarkId by rememberUpdatedState(selectedWatermarkId)
    val latestOnSelectWatermark by rememberUpdatedState(onSelectWatermark)
    val latestOnUpdateWatermarkTransform by rememberUpdatedState(onUpdateWatermarkTransform)
    val latestOnUpdateCaptionRotation by rememberUpdatedState(onUpdateCaptionRotation)
    val latestOnUpdateWatermarkRotation by rememberUpdatedState(onUpdateWatermarkRotation)
    val latestOnResetWatermarkPosition by rememberUpdatedState(onResetWatermarkPosition)

    val enabledWatermarks = remember(state.watermarks) {
        state.watermarks.filter { it.enabled && it.text.isNotBlank() }
    }
    val activeSelectedWatermark = remember(enabledWatermarks, selectedWatermarkId) {
        enabledWatermarks.firstOrNull { it.id == selectedWatermarkId } ?: enabledWatermarks.firstOrNull()
    }
    LaunchedEffect(enabledWatermarks.isEmpty()) {
        if (enabledWatermarks.isEmpty() && editLayer == PreviewEditLayer.WATERMARK) {
            editLayer = PreviewEditLayer.VIDEO
        }
    }

    val overlayTimeMs = if (isPlaying) currentTimeMs else currentTimeMs + idleEffectClockMs
    val activeVoiceSegment = remember(plan.isVoiceSynced, plan.voiceSegments, currentTimeMs) {
        if (plan.isVoiceSynced) findVoiceSegmentAt(plan.voiceSegments, currentTimeMs) else null
    }

    val replayMs = animReplayElapsedMs
    val displayActivePos: ActiveTimelinePosition? = if (replayMs != null && activePosition != null) {
        activePosition.copy(localTimeMs = replayMs)
    } else {
        activePosition
    }
    val settledAtRest = !isPlaying && !isScrubbing && replayMs == null

    val resolvedRatio = remember(state.aspectRatio, firstClip?.width, firstClip?.height) {
        resolveAspectRatioFloat(state.aspectRatio, firstClip)
    }
    val ratioBadgeText = remember(state.aspectRatio, firstClip?.width, firstClip?.height) {
        aspectRatioDisplayLabel(state.aspectRatio, firstClip)
    }

    Surface(
        modifier = modifier,
        color = if (compactFilmoraMode) Color(0xFF0A0A0E) else PanelDark,
        shape = RoundedCornerShape(if (compactFilmoraMode) 12.dp else 14.dp),
        border = if (compactFilmoraMode) null else BorderStroke(1.dp, BorderDark)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(if (compactFilmoraMode) 6.dp else 14.dp),
            verticalArrangement = Arrangement.spacedBy(if (compactFilmoraMode) 6.dp else 8.dp)
        ) {
            // Header (hidden in Filmora phone mode to maximize canvas size)
            if (!compactFilmoraMode) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "LIVE PREVIEW",
                        color = TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (depthMaskActive) {
                            BadgePill("Depth AI")
                        }
                        if (plan.isVoiceSynced) {
                            BadgePill("Voice-Synced")
                        }
                        BadgePill(ratioBadgeText)
                        BadgePill("${"%.1f".format(plan.totalDurationMs / 1000f)}s total")
                    }
                }
            }

            // Stage
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(if (compactFilmoraMode) 10.dp else 12.dp))
                    .background(Color(0xFF07070A))
                    .border(1.dp, BorderDark.copy(alpha = if (compactFilmoraMode) 0.5f else 1f), RoundedCornerShape(if (compactFilmoraMode) 10.dp else 12.dp))
                    .padding(if (compactFilmoraMode) 4.dp else 10.dp),
                contentAlignment = Alignment.Center
            ) {
                val frameModifier = if (resolvedRatio <= 1f) {
                    Modifier
                        .fillMaxHeight()
                        .aspectRatio(resolvedRatio, matchHeightConstraintsFirst = true)
                } else {
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(resolvedRatio)
                }

                Box(
                    modifier = frameModifier
                        .clip(RoundedCornerShape(8.dp))
                        .clipToBounds()
                        .background(Color.Black)
                        .onSizeChanged {
                            frameWidthPx = max(1, it.width).toFloat()
                            frameHeightPx = max(1, it.height).toFloat()
                        }
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val firstDown = awaitFirstDown(requireUnconsumed = false)
                                val downPos = firstDown.position
                                val bounds = captionBoundsHolder.bounds
                                val localTextDown = if (bounds != null) {
                                    unrotatePoint(downPos, bounds.centerX, bounds.centerY, bounds.rotationDeg)
                                } else {
                                    downPos
                                }
                                val wmBoundsMap = watermarkBoundsHolder.boundsById
                                val enabledWmsNow = latestWatermarks.filter { it.enabled && it.text.isNotBlank() }
                                val currentWmNow = enabledWmsNow.firstOrNull { it.id == latestSelectedWatermarkId }
                                    ?: enabledWmsNow.firstOrNull()
                                val currentWmBounds = currentWmNow?.let { wmBoundsMap[it.id] }
                                val localWmDown = if (currentWmBounds != null) {
                                    unrotatePoint(downPos, currentWmBounds.centerX, currentWmBounds.centerY, currentWmBounds.rotationDeg)
                                } else {
                                    downPos
                                }

                                val hitWmRotateHandle = !latestIsPlaying &&
                                    latestEditLayer == PreviewEditLayer.WATERMARK &&
                                    currentWmBounds != null &&
                                    hypot(localWmDown.x - currentWmBounds.right, localWmDown.y - currentWmBounds.top) <= handleHitRadiusPx

                                val hitWmResizeHandle = !latestIsPlaying &&
                                    latestEditLayer == PreviewEditLayer.WATERMARK &&
                                    currentWmBounds != null &&
                                    hypot(localWmDown.x - currentWmBounds.right, localWmDown.y - currentWmBounds.bottom) <= handleHitRadiusPx

                                val hitWmResetHandle = !latestIsPlaying &&
                                    latestEditLayer == PreviewEditLayer.WATERMARK &&
                                    currentWmBounds != null &&
                                    hypot(localWmDown.x - currentWmBounds.left, localWmDown.y - currentWmBounds.top) <= handleHitRadiusPx

                                val hitRotateHandle = !latestIsPlaying &&
                                    latestEditLayer == PreviewEditLayer.TEXT &&
                                    bounds != null &&
                                    hypot(localTextDown.x - bounds.right, localTextDown.y - bounds.top) <= handleHitRadiusPx

                                val hitResizeHandle = !latestIsPlaying &&
                                    latestEditLayer == PreviewEditLayer.TEXT &&
                                    bounds != null &&
                                    hypot(localTextDown.x - bounds.right, localTextDown.y - bounds.bottom) <= handleHitRadiusPx

                                val hitResetHandle = !latestIsPlaying &&
                                    latestEditLayer == PreviewEditLayer.TEXT &&
                                    bounds != null &&
                                    hypot(localTextDown.x - bounds.left, localTextDown.y - bounds.top) <= handleHitRadiusPx

                                val hitRightSideHandle = !latestIsPlaying &&
                                    latestEditLayer == PreviewEditLayer.TEXT &&
                                    bounds != null &&
                                    hypot(localTextDown.x - bounds.right, localTextDown.y - bounds.centerY) <= handleHitRadiusPx

                                val hitLeftSideHandle = !latestIsPlaying &&
                                    latestEditLayer == PreviewEditLayer.TEXT &&
                                    bounds != null &&
                                    hypot(localTextDown.x - bounds.left, localTextDown.y - bounds.centerY) <= handleHitRadiusPx

                                val hitWatermarkItem = enabledWmsNow.asReversed().firstOrNull { wm ->
                                    val wb = wmBoundsMap[wm.id] ?: return@firstOrNull false
                                    val lp = unrotatePoint(downPos, wb.centerX, wb.centerY, wb.rotationDeg)
                                    lp.x in (wb.left - textBoxSlopPx)..(wb.right + textBoxSlopPx) &&
                                        lp.y in (wb.top - textBoxSlopPx)..(wb.bottom + textBoxSlopPx)
                                }

                                val hitTextBox = bounds != null &&
                                    localTextDown.x in (bounds.left - textBoxSlopPx)..(bounds.right + textBoxSlopPx) &&
                                    localTextDown.y in (bounds.top - textBoxSlopPx)..(bounds.bottom + textBoxSlopPx)

                                val targetWmForGesture = when {
                                    hitWmRotateHandle || hitWmResizeHandle || hitWmResetHandle -> currentWmNow
                                    hitWatermarkItem != null -> hitWatermarkItem
                                    latestEditLayer == PreviewEditLayer.WATERMARK -> currentWmNow
                                    else -> null
                                }
                                val targetWmBounds = targetWmForGesture?.let { wmBoundsMap[it.id] }

                                val gestureMode = when {
                                    hitWmRotateHandle && targetWmForGesture != null -> ActiveGestureMode.ROTATE_WATERMARK
                                    hitWmResizeHandle && targetWmForGesture != null -> ActiveGestureMode.RESIZE_WATERMARK
                                    hitWmResetHandle && targetWmForGesture != null -> ActiveGestureMode.TAP_RESET_WATERMARK
                                    hitRotateHandle -> ActiveGestureMode.ROTATE_TEXT
                                    hitResizeHandle -> ActiveGestureMode.RESIZE_TEXT
                                    hitRightSideHandle || hitLeftSideHandle -> ActiveGestureMode.RESIZE_TEXT_WIDTH
                                    hitResetHandle -> ActiveGestureMode.TAP_RESET_TEXT
                                    hitWatermarkItem != null -> {
                                        editLayer = PreviewEditLayer.WATERMARK
                                        latestOnSelectWatermark(hitWatermarkItem.id)
                                        ActiveGestureMode.DRAG_WATERMARK
                                    }
                                    hitTextBox -> {
                                        editLayer = PreviewEditLayer.TEXT
                                        ActiveGestureMode.DRAG_TEXT
                                    }
                                    latestEditLayer == PreviewEditLayer.TEXT || latestEditLayer == PreviewEditLayer.WATERMARK ->
                                        ActiveGestureMode.TAP_OUTSIDE_TEXT
                                    else -> ActiveGestureMode.DRAG_VIDEO
                                }

                                val startStyle = latestStyle
                                val startClip = latestActiveClip
                                var rawTextX = startStyle.posXPercent
                                var rawTextY = startStyle.posYPercent
                                var rawTextSize = startStyle.fontSizePx
                                var rawTextRot = startStyle.rotationDeg
                                val resizeCenterX = bounds?.centerX ?: (latestFrameW / 2f)
                                val resizeCenterY = bounds?.centerY ?: (latestFrameH / 2f)
                                val resizeStartDist = hypot(downPos.x - resizeCenterX, downPos.y - resizeCenterY).coerceAtLeast(24f)
                                val textStartPointerAngle = Math.toDegrees(atan2((downPos.y - resizeCenterY).toDouble(), (downPos.x - resizeCenterX).toDouble())).toFloat()

                                var rawWmX = targetWmForGesture?.posXPercent ?: 50f
                                var rawWmY = targetWmForGesture?.posYPercent ?: 14f
                                var rawWmSize = targetWmForGesture?.fontSizePx ?: 56f
                                var rawWmRot = targetWmForGesture?.rotationDeg ?: 0f
                                val wmResizeCenterX = targetWmBounds?.centerX ?: (latestFrameW / 2f)
                                val wmResizeCenterY = targetWmBounds?.centerY ?: (latestFrameH / 2f)
                                val wmResizeStartDist = hypot(downPos.x - wmResizeCenterX, downPos.y - wmResizeCenterY).coerceAtLeast(20f)
                                val wmStartPointerAngle = Math.toDegrees(atan2((downPos.y - wmResizeCenterY).toDouble(), (downPos.x - wmResizeCenterX).toDouble())).toFloat()

                                var rawVidPanX = startClip?.panX ?: 0f
                                var rawVidPanY = startClip?.panY ?: 0f
                                var rawVidZoom = startClip?.zoom ?: 1f

                                var totalDragDist = 0f
                                var activeMode = gestureMode

                                do {
                                    val event = awaitPointerEvent()
                                    val pressedChanges = event.changes.filter { it.pressed }
                                    if (pressedChanges.isEmpty()) break

                                    val pan = event.calculatePan()
                                    val zoom = event.calculateZoom()
                                    val twist = event.calculateRotation()
                                    totalDragDist += hypot(pan.x, pan.y)

                                    if (activeMode == ActiveGestureMode.TAP_OUTSIDE_TEXT &&
                                        (totalDragDist > 8f || abs(zoom - 1f) > 0.015f)
                                    ) {
                                        activeMode = if (latestEditLayer == PreviewEditLayer.WATERMARK && targetWmForGesture != null) {
                                            ActiveGestureMode.DRAG_WATERMARK
                                        } else {
                                            ActiveGestureMode.DRAG_TEXT
                                        }
                                    }

                                    when (activeMode) {
                                        ActiveGestureMode.ROTATE_WATERMARK -> {
                                            val wm = targetWmForGesture
                                            if (wm != null) {
                                                val curPos = pressedChanges.first().position
                                                val curAng = Math.toDegrees(atan2((curPos.y - wmResizeCenterY).toDouble(), (curPos.x - wmResizeCenterX).toDouble())).toFloat()
                                                val (outDeg, didSnap) = snapAngleDeg(rawWmRot + (curAng - wmStartPointerAngle))
                                                if (didSnap && !snappedAngle) {
                                                    try { hostView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) } catch (_: Throwable) {}
                                                }
                                                snappedAngle = didSnap
                                                isAdjustingLayer = true
                                                lastGestureAtMs = System.currentTimeMillis()
                                                latestOnUpdateWatermarkRotation(wm.id, outDeg)
                                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                                            }
                                        }

                                        ActiveGestureMode.ROTATE_TEXT -> {
                                            val curPos = pressedChanges.first().position
                                            val curAng = Math.toDegrees(atan2((curPos.y - resizeCenterY).toDouble(), (curPos.x - resizeCenterX).toDouble())).toFloat()
                                            val (outDeg, didSnap) = snapAngleDeg(rawTextRot + (curAng - textStartPointerAngle))
                                            if (didSnap && !snappedAngle) {
                                                try { hostView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) } catch (_: Throwable) {}
                                            }
                                            snappedAngle = didSnap
                                            isAdjustingLayer = true
                                            lastGestureAtMs = System.currentTimeMillis()
                                            latestOnUpdateCaptionRotation(outDeg)
                                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                                        }

                                        ActiveGestureMode.RESIZE_WATERMARK -> {
                                            val wm = targetWmForGesture
                                            if (wm != null) {
                                                val curPos = pressedChanges.first().position
                                                val curDist = hypot(curPos.x - wmResizeCenterX, curPos.y - wmResizeCenterY).coerceAtLeast(14f)
                                                val nextSize = (wm.fontSizePx * (curDist / wmResizeStartDist)).coerceIn(24f, 180f)
                                                isAdjustingLayer = true
                                                lastGestureAtMs = System.currentTimeMillis()
                                                latestOnUpdateWatermarkTransform(wm.id, wm.posXPercent, wm.posYPercent, nextSize)
                                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                                            }
                                        }

                                        ActiveGestureMode.DRAG_WATERMARK -> {
                                            val wm = targetWmForGesture
                                            if (wm != null && (pan != Offset.Zero || abs(zoom - 1f) > 0.002f || abs(twist) > 0.25f)) {
                                                isAdjustingLayer = true
                                                lastGestureAtMs = System.currentTimeMillis()

                                                rawWmX = (rawWmX + (pan.x / max(1f, latestFrameW)) * 100f).coerceIn(5f, 95f)
                                                rawWmY = (rawWmY + (pan.y / max(1f, latestFrameH)) * 100f).coerceIn(5f, 95f)
                                                rawWmSize = (rawWmSize * zoom).coerceIn(24f, 180f)

                                                val hitCenterX = abs(rawWmX - 50f) < 2.8f
                                                val hitCenterY = abs(rawWmY - 50f) < 2.8f
                                                if ((hitCenterX && !snappedCenterX) || (hitCenterY && !snappedCenterY)) {
                                                    try {
                                                        hostView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                                    } catch (_: Throwable) {
                                                    }
                                                }
                                                snappedCenterX = hitCenterX
                                                snappedCenterY = hitCenterY

                                                val outX = if (hitCenterX) 50f else rawWmX
                                                val outY = if (hitCenterY) 50f else rawWmY
                                                latestOnUpdateWatermarkTransform(wm.id, outX, outY, rawWmSize)
                                                if (abs(twist) > 0.25f) {
                                                    rawWmRot += twist
                                                    val (outDeg, didSnap) = snapAngleDeg(rawWmRot)
                                                    if (didSnap && !snappedAngle) {
                                                        try { hostView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) } catch (_: Throwable) {}
                                                    }
                                                    snappedAngle = didSnap
                                                    latestOnUpdateWatermarkRotation(wm.id, outDeg)
                                                }
                                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                                            }
                                        }

                                        ActiveGestureMode.RESIZE_TEXT -> {
                                            val curPos = pressedChanges.first().position
                                            val curDist = hypot(curPos.x - resizeCenterX, curPos.y - resizeCenterY).coerceAtLeast(16f)
                                            val nextSize = (startStyle.fontSizePx * (curDist / resizeStartDist)).coerceIn(48f, 240f)
                                            isAdjustingLayer = true
                                            lastGestureAtMs = System.currentTimeMillis()
                                            latestOnUpdateCaptionTransform(startStyle.posXPercent, startStyle.posYPercent, nextSize)
                                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                                        }

                                        ActiveGestureMode.RESIZE_TEXT_WIDTH -> {
                                            val curPos = pressedChanges.first().position
                                            val halfW = abs(curPos.x - resizeCenterX).coerceAtLeast(24f)
                                            val nextWidthPct = ((halfW * 2f / max(1f, latestFrameW)) * 100f).coerceIn(25f, 94f)
                                            isAdjustingLayer = true
                                            lastGestureAtMs = System.currentTimeMillis()
                                            latestOnUpdateCaptionMaxWidth(nextWidthPct)
                                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                                        }

                                        ActiveGestureMode.DRAG_TEXT -> {
                                            if (pan != Offset.Zero || abs(zoom - 1f) > 0.002f || abs(twist) > 0.25f) {
                                                isAdjustingLayer = true
                                                lastGestureAtMs = System.currentTimeMillis()

                                                rawTextX = (rawTextX + (pan.x / max(1f, latestFrameW)) * 100f).coerceIn(10f, 90f)
                                                rawTextY = (rawTextY + (pan.y / max(1f, latestFrameH)) * 100f).coerceIn(10f, 90f)
                                                rawTextSize = (rawTextSize * zoom).coerceIn(48f, 240f)

                                                val hitCenterX = abs(rawTextX - 50f) < 2.8f
                                                val hitCenterY = abs(rawTextY - 50f) < 2.8f
                                                if ((hitCenterX && !snappedCenterX) || (hitCenterY && !snappedCenterY)) {
                                                    try {
                                                        hostView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                                    } catch (_: Throwable) {
                                                    }
                                                }
                                                snappedCenterX = hitCenterX
                                                snappedCenterY = hitCenterY

                                                val outX = if (hitCenterX) 50f else rawTextX
                                                val outY = if (hitCenterY) 50f else rawTextY
                                                latestOnUpdateCaptionTransform(outX, outY, rawTextSize)
                                                if (abs(twist) > 0.25f) {
                                                    rawTextRot += twist
                                                    val (outDeg, didSnap) = snapAngleDeg(rawTextRot)
                                                    if (didSnap && !snappedAngle) {
                                                        try { hostView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) } catch (_: Throwable) {}
                                                    }
                                                    snappedAngle = didSnap
                                                    latestOnUpdateCaptionRotation(outDeg)
                                                }
                                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                                            }
                                        }

                                        ActiveGestureMode.DRAG_VIDEO -> {
                                            val clip = latestActiveClip
                                            if (clip != null && (pan != Offset.Zero || abs(zoom - 1f) > 0.002f)) {
                                                isAdjustingLayer = true
                                                lastGestureAtMs = System.currentTimeMillis()

                                                rawVidZoom = (rawVidZoom * zoom).coerceIn(0.25f, 4.0f)
                                                rawVidPanX = (rawVidPanX + pan.x / max(1f, latestFrameW)).coerceIn(-1.5f, 1.5f)
                                                rawVidPanY = (rawVidPanY + pan.y / max(1f, latestFrameH)).coerceIn(-1.5f, 1.5f)

                                                val snapThreshold = 0.032f
                                                val hitCenterX = abs(rawVidPanX) < snapThreshold
                                                val hitCenterY = abs(rawVidPanY) < snapThreshold
                                                if ((hitCenterX && !snappedCenterX) || (hitCenterY && !snappedCenterY)) {
                                                    try {
                                                        hostView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                                    } catch (_: Throwable) {
                                                    }
                                                }
                                                snappedCenterX = hitCenterX
                                                snappedCenterY = hitCenterY

                                                val outPanX = if (hitCenterX) 0f else rawVidPanX
                                                val outPanY = if (hitCenterY) 0f else rawVidPanY
                                                val outZoom = if (abs(rawVidZoom - 1f) < 0.035f) 1f else rawVidZoom
                                                latestOnUpdateFraming(clip.id, outZoom, outPanX, outPanY)
                                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                                            }
                                        }

                                        ActiveGestureMode.TAP_RESET_TEXT,
                                        ActiveGestureMode.TAP_RESET_WATERMARK,
                                        ActiveGestureMode.TAP_OUTSIDE_TEXT -> Unit
                                    }
                                } while (event.changes.any { it.pressed })

                                snappedAngle = false
                                if (totalDragDist < 10f) {
                                    when (activeMode) {
                                        ActiveGestureMode.TAP_RESET_TEXT -> {
                                            try {
                                                hostView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                            } catch (_: Throwable) {
                                            }
                                            latestOnResetCaptionPosition()
                                        }
                                        ActiveGestureMode.TAP_RESET_WATERMARK -> {
                                            targetWmForGesture?.let { wm ->
                                                try {
                                                    hostView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                                } catch (_: Throwable) {
                                                }
                                                latestOnResetWatermarkPosition(wm.id)
                                            }
                                        }
                                        ActiveGestureMode.TAP_OUTSIDE_TEXT -> {
                                            editLayer = PreviewEditLayer.VIDEO
                                        }
                                        else -> Unit
                                    }
                                }
                            }
                        }
                ) {
                    if (plan.entries.isNotEmpty()) {
                        val (s0BaseX, s0BaseY) = computeCoverBaseScales(
                            slot0Clip?.width ?: 1,
                            slot0Clip?.height ?: 1,
                            resolvedRatio
                        )
                        val (s1BaseX, s1BaseY) = computeCoverBaseScales(
                            slot1Clip?.width ?: 1,
                            slot1Clip?.height ?: 1,
                            resolvedRatio
                        )

                        // Canvas Background behind video (visible when zoomed out, cropped, or rotated)
                        when (state.canvasBackground.type) {
                            CanvasBackgroundType.BLACK -> Unit
                            CanvasBackgroundType.SOLID -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .zIndex(0f)
                                        .background(Color(state.canvasBackground.colorArgb))
                                )
                            }
                            CanvasBackgroundType.GRADIENT -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .zIndex(0f)
                                        .background(
                                            Brush.linearGradient(
                                                colors = listOf(
                                                    Color(state.canvasBackground.colorArgb),
                                                    Color(state.canvasBackground.gradientEndArgb)
                                                )
                                            )
                                        )
                                )
                            }
                            CanvasBackgroundType.BLUR -> {
                                val bgThumb = activeClip?.thumbnail
                                if (bgThumb != null && !bgThumb.isRecycled) {
                                    Image(
                                        bitmap = bgThumb.asImageBitmap(),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .zIndex(0f)
                                            .blur((state.canvasBackground.blurStrength * 0.34f).dp)
                                            .alpha(0.86f)
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .zIndex(0f)
                                            .background(Color(0xFF1A1624))
                                    )
                                }
                            }
                        }

                        AndroidView(
                            factory = { ctx ->
                                (LayoutInflater.from(ctx).inflate(R.layout.view_texture_player, null) as PlayerView).apply {
                                    player = players[0]
                                    playerViews[0] = this
                                }
                            },
                            update = { view ->
                                playerViews[0] = view
                                if (view.player !== players[0]) view.player = players[0]
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .zIndex(if (activeSlot == 0) 2f else 1f)
                                .alpha(if (activeSlot == 0) 1f else 0f)
                                .graphicsLayer {
                                    val c = slot0Clip
                                    val z = c?.zoom ?: 1f
                                    val fx = if (c?.flipH == true) -1f else 1f
                                    val fy = if (c?.flipV == true) -1f else 1f
                                    scaleX = s0BaseX * z * fx
                                    scaleY = s0BaseY * z * fy
                                    rotationZ = c?.rotationDeg ?: 0f
                                    translationX = (c?.panX ?: 0f) * frameWidthPx
                                    translationY = (c?.panY ?: 0f) * frameHeightPx
                                }
                                .drawWithContent {
                                    val c = slot0Clip
                                    val cl = (c?.cropLeft ?: 0f).coerceIn(0f, 0.45f)
                                    val ct = (c?.cropTop ?: 0f).coerceIn(0f, 0.45f)
                                    val cr = (c?.cropRight ?: 0f).coerceIn(0f, 0.45f)
                                    val cb = (c?.cropBottom ?: 0f).coerceIn(0f, 0.45f)
                                    if (cl > 0.001f || ct > 0.001f || cr > 0.001f || cb > 0.001f) {
                                        clipRect(
                                            left = size.width * cl,
                                            top = size.height * ct,
                                            right = size.width * (1f - cr),
                                            bottom = size.height * (1f - cb)
                                        ) {
                                            this@drawWithContent.drawContent()
                                        }
                                    } else {
                                        drawContent()
                                    }
                                }
                        )

                        AndroidView(
                            factory = { ctx ->
                                (LayoutInflater.from(ctx).inflate(R.layout.view_texture_player, null) as PlayerView).apply {
                                    player = players[1]
                                    playerViews[1] = this
                                }
                            },
                            update = { view ->
                                playerViews[1] = view
                                if (view.player !== players[1]) view.player = players[1]
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .zIndex(if (activeSlot == 1) 2f else 1f)
                                .alpha(if (activeSlot == 1) 1f else 0f)
                                .graphicsLayer {
                                    val c = slot1Clip
                                    val z = c?.zoom ?: 1f
                                    val fx = if (c?.flipH == true) -1f else 1f
                                    val fy = if (c?.flipV == true) -1f else 1f
                                    scaleX = s1BaseX * z * fx
                                    scaleY = s1BaseY * z * fy
                                    rotationZ = c?.rotationDeg ?: 0f
                                    translationX = (c?.panX ?: 0f) * frameWidthPx
                                    translationY = (c?.panY ?: 0f) * frameHeightPx
                                }
                                .drawWithContent {
                                    val c = slot1Clip
                                    val cl = (c?.cropLeft ?: 0f).coerceIn(0f, 0.45f)
                                    val ct = (c?.cropTop ?: 0f).coerceIn(0f, 0.45f)
                                    val cr = (c?.cropRight ?: 0f).coerceIn(0f, 0.45f)
                                    val cb = (c?.cropBottom ?: 0f).coerceIn(0f, 0.45f)
                                    if (cl > 0.001f || ct > 0.001f || cr > 0.001f || cb > 0.001f) {
                                        clipRect(
                                            left = size.width * cl,
                                            top = size.height * ct,
                                            right = size.width * (1f - cr),
                                            bottom = size.height * (1f - cb)
                                        ) {
                                            this@drawWithContent.drawContent()
                                        }
                                    } else {
                                        drawContent()
                                    }
                                }
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(Color(0xFF8E5A42), Color(0xFF6B4232), Color(0xFF2F1D18))
                                    )
                                )
                        )
                    }

                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(5f)
                    ) {
                        val effectiveGlobalMs = when {
                            replayMs != null && plan.isVoiceSynced && activeVoiceSegment != null ->
                                activeVoiceSegment.startMs + replayMs
                            plan.isVoiceSynced && isPlaying -> currentTimeMs
                            else -> overlayTimeMs
                        }
                        val nativeCanvas = drawContext.canvas.nativeCanvas
                        val canvasW = size.width.toInt()
                        val canvasH = size.height.toInt()
                        val drawnBounds: OverlayCanvasRenderer.CaptionBounds?

                        if (depthMaskActive) {
                            if (state.style.dimBackground) {
                                val dimPaint = Paint().apply { color = android.graphics.Color.argb(66, 0, 0, 0) }
                                nativeCanvas.drawRect(0f, 0f, size.width, size.height, dimPaint)
                            }
                            if (state.depth.hypnoBehindPerson) {
                                HypnoOverlayRenderer.drawPreviewHypno(
                                    canvas = nativeCanvas,
                                    width = canvasW,
                                    height = canvasH,
                                    globalTimeSec = effectiveGlobalMs / 1000f,
                                    config = state.hypno
                                )
                            }
                            if (state.depth.bodyVfx != BodyVfxType.NONE && state.depth.bodyVfx != BodyVfxType.BODY_OUTLINE) {
                                BodyVfxRenderer.drawBehindSubjectVfx(
                                    canvas = nativeCanvas,
                                    width = canvasW,
                                    height = canvasH,
                                    globalTimeSec = effectiveGlobalMs / 1000f,
                                    config = state.depth
                                )
                            }
                            val behindBounds = if (state.depth.textBehindPerson) {
                                OverlayCanvasRenderer.drawOverlay(
                                    canvas = nativeCanvas,
                                    width = canvasW,
                                    height = canvasH,
                                    context = context,
                                    active = displayActivePos,
                                    previewWordsFallback = previewFallbackWords,
                                    style = state.style,
                                    fontOption = fontOption,
                                    focus = state.focus,
                                    focusEmojiBitmap = focusEmojiBitmap,
                                    transitionType = state.transitionType,
                                    transitionDurationMs = state.transitionDurationMs,
                                    globalTimeMs = effectiveGlobalMs,
                                    hypnoForPreview = null,
                                    voiceSegment = activeVoiceSegment,
                                    isVoiceSynced = plan.isVoiceSynced,
                                    activeWordHighlight = state.voice.activeWordHighlight,
                                    accentColorArgb = state.accentColorArgb,
                                    settledPreviewOverride = settledAtRest,
                                    layerMode = OverlayCanvasRenderer.OverlayLayerMode.BEHIND_TEXT_ONLY,
                                    skipCaptions = false
                                )
                            } else null

                            val fgBmp = depthCutoutBitmap
                            val edgeBmp = depthEdgeBitmap
                            if (activeClip != null && fgBmp != null && !fgBmp.isRecycled) {
                                val (baseX, baseY) = computeCoverBaseScales(
                                    activeClip.width,
                                    activeClip.height,
                                    resolvedRatio
                                )
                                nativeCanvas.save()
                                nativeCanvas.translate(
                                    size.width / 2f + activeClip.panX * size.width,
                                    size.height / 2f + activeClip.panY * size.height
                                )
                                nativeCanvas.scale(baseX * activeClip.zoom, baseY * activeClip.zoom)
                                val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                                val dst = RectF(-size.width / 2f, -size.height / 2f, size.width / 2f, size.height / 2f)
                                nativeCanvas.drawBitmap(fgBmp, null, dst, bmpPaint)
                                if (state.depth.bodyVfx == BodyVfxType.BODY_OUTLINE && edgeBmp != null && !edgeBmp.isRecycled) {
                                    nativeCanvas.translate(-size.width / 2f, -size.height / 2f)
                                    BodyVfxRenderer.drawSilhouetteEdgePreview(
                                        canvas = nativeCanvas,
                                        width = size.width,
                                        height = size.height,
                                        edgeBitmap = edgeBmp,
                                        globalTimeSec = effectiveGlobalMs / 1000f,
                                        config = state.depth
                                    )
                                }
                                nativeCanvas.restore()
                            }

                            if (!state.depth.hypnoBehindPerson) {
                                HypnoOverlayRenderer.drawPreviewHypno(
                                    canvas = nativeCanvas,
                                    width = canvasW,
                                    height = canvasH,
                                    globalTimeSec = effectiveGlobalMs / 1000f,
                                    config = state.hypno
                                )
                            }
                            val frontBounds = OverlayCanvasRenderer.drawOverlay(
                                canvas = nativeCanvas,
                                width = canvasW,
                                height = canvasH,
                                context = context,
                                active = displayActivePos,
                                previewWordsFallback = previewFallbackWords,
                                style = state.style,
                                fontOption = fontOption,
                                focus = state.focus,
                                focusEmojiBitmap = focusEmojiBitmap,
                                transitionType = state.transitionType,
                                transitionDurationMs = state.transitionDurationMs,
                                globalTimeMs = effectiveGlobalMs,
                                hypnoForPreview = null,
                                voiceSegment = activeVoiceSegment,
                                isVoiceSynced = plan.isVoiceSynced,
                                activeWordHighlight = state.voice.activeWordHighlight,
                                accentColorArgb = state.accentColorArgb,
                                settledPreviewOverride = settledAtRest,
                                layerMode = OverlayCanvasRenderer.OverlayLayerMode.FRONT_ONLY,
                                skipCaptions = state.depth.textBehindPerson
                            )
                            drawnBounds = behindBounds ?: frontBounds
                        } else {
                            drawnBounds = OverlayCanvasRenderer.drawOverlay(
                                canvas = nativeCanvas,
                                width = canvasW,
                                height = canvasH,
                                context = context,
                                active = displayActivePos,
                                previewWordsFallback = previewFallbackWords,
                                style = state.style,
                                fontOption = fontOption,
                                focus = state.focus,
                                focusEmojiBitmap = focusEmojiBitmap,
                                transitionType = state.transitionType,
                                transitionDurationMs = state.transitionDurationMs,
                                globalTimeMs = effectiveGlobalMs,
                                hypnoForPreview = state.hypno,
                                voiceSegment = activeVoiceSegment,
                                isVoiceSynced = plan.isVoiceSynced,
                                activeWordHighlight = state.voice.activeWordHighlight,
                                accentColorArgb = state.accentColorArgb,
                                settledPreviewOverride = settledAtRest
                            )
                        }
                        captionBoundsHolder.bounds = drawnBounds

                        watermarkBoundsHolder.boundsById = if (state.watermarks.isNotEmpty()) {
                            OverlayCanvasRenderer.drawWatermarks(
                                canvas = nativeCanvas,
                                width = canvasW,
                                height = canvasH,
                                context = context,
                                watermarks = state.watermarks,
                                captionStyle = state.style,
                                fontOption = fontOption,
                                globalTimeMs = effectiveGlobalMs,
                                applyCanvasBlendMode = true
                            )
                        } else {
                            emptyMap()
                        }

                        if (activeClip != null && size.width > 1f && size.height > 1f) {
                            val (baseX, baseY) = computeCoverBaseScales(
                                activeClip.width,
                                activeClip.height,
                                resolvedRatio
                            )
                            val vidW = size.width * baseX * activeClip.zoom
                            val vidH = size.height * baseY * activeClip.zoom
                            val centerX = size.width / 2f + activeClip.panX * size.width
                            val centerY = size.height / 2f + activeClip.panY * size.height
                            val videoHighlighted = isAdjustingLayer && editLayer == PreviewEditLayer.VIDEO
                            val outlineColor = if (videoHighlighted) {
                                PinkAccent.copy(alpha = 0.85f)
                            } else {
                                Color.White.copy(alpha = 0.34f)
                            }
                            drawRect(
                                color = outlineColor,
                                topLeft = Offset(centerX - vidW / 2f, centerY - vidH / 2f),
                                size = Size(vidW, vidH),
                                style = Stroke(width = if (videoHighlighted) 1.6.dp.toPx() else 1.1.dp.toPx())
                            )
                        }

                        if (editLayer == PreviewEditLayer.TEXT && !isPlaying && drawnBounds != null) {
                            rotate(
                                degrees = drawnBounds.rotationDeg,
                                pivot = Offset(drawnBounds.centerX, drawnBounds.centerY)
                            ) {
                            val boxColor = Color(0xFF9CEBFF)
                            val rad = 8.dp.toPx()
                            drawRoundRect(
                                color = boxColor.copy(alpha = 0.92f),
                                topLeft = Offset(drawnBounds.left, drawnBounds.top),
                                size = Size(drawnBounds.width, drawnBounds.height),
                                cornerRadius = CornerRadius(rad, rad),
                                style = Stroke(width = 1.5.dp.toPx())
                            )

                            // Left & Right adjustable side handles (drag horizontally to squeeze & dynamically wrap lines)
                            val sidePillW = 6.dp.toPx()
                            val sidePillH = minOf(24.dp.toPx(), max(12.dp.toPx(), drawnBounds.height * 0.48f))
                            val sidePillR = CornerRadius(sidePillW / 2f, sidePillW / 2f)
                            for (edgeX in listOf(drawnBounds.left, drawnBounds.right)) {
                                drawRoundRect(
                                    color = Color.White,
                                    topLeft = Offset(edgeX - sidePillW / 2f, drawnBounds.centerY - sidePillH / 2f),
                                    size = Size(sidePillW, sidePillH),
                                    cornerRadius = sidePillR
                                )
                                drawRoundRect(
                                    color = Color(0xFF130B12),
                                    topLeft = Offset(edgeX - sidePillW / 2f, drawnBounds.centerY - sidePillH / 2f),
                                    size = Size(sidePillW, sidePillH),
                                    cornerRadius = sidePillR,
                                    style = Stroke(width = 1.dp.toPx())
                                )
                            }

                            val resetCenter = Offset(drawnBounds.left, drawnBounds.top)
                            val rSmall = 10.dp.toPx()
                            drawCircle(color = Color(0xE614141C), radius = rSmall, center = resetCenter)
                            drawCircle(
                                color = boxColor,
                                radius = rSmall,
                                center = resetCenter,
                                style = Stroke(width = 1.3.dp.toPx())
                            )
                            val crossR = 3.8.dp.toPx()
                            drawLine(
                                color = Color.White,
                                start = Offset(resetCenter.x - crossR, resetCenter.y),
                                end = Offset(resetCenter.x + crossR, resetCenter.y),
                                strokeWidth = 1.4.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                            drawLine(
                                color = Color.White,
                                start = Offset(resetCenter.x, resetCenter.y - crossR),
                                end = Offset(resetCenter.x, resetCenter.y + crossR),
                                strokeWidth = 1.4.dp.toPx(),
                                cap = StrokeCap.Round
                            )

                            val resizeCenter = Offset(drawnBounds.right, drawnBounds.bottom)
                            val rBig = 11.5.dp.toPx()
                            drawCircle(color = Color.White, radius = rBig, center = resizeCenter)
                            drawCircle(
                                color = Color(0xFF130B12),
                                radius = rBig,
                                center = resizeCenter,
                                style = Stroke(width = 1.2.dp.toPx())
                            )
                            val arrowD = 4.5.dp.toPx()
                            val arrowHead = 2.6.dp.toPx()
                            val arrowStroke = 1.7.dp.toPx()
                            val darkInk = Color(0xFF130B12)
                            drawLine(
                                color = darkInk,
                                start = Offset(resizeCenter.x - arrowD, resizeCenter.y - arrowD),
                                end = Offset(resizeCenter.x + arrowD, resizeCenter.y + arrowD),
                                strokeWidth = arrowStroke,
                                cap = StrokeCap.Round
                            )
                            drawLine(
                                color = darkInk,
                                start = Offset(resizeCenter.x - arrowD, resizeCenter.y - arrowD),
                                end = Offset(resizeCenter.x - arrowD + arrowHead, resizeCenter.y - arrowD),
                                strokeWidth = arrowStroke,
                                cap = StrokeCap.Round
                            )
                            drawLine(
                                color = darkInk,
                                start = Offset(resizeCenter.x - arrowD, resizeCenter.y - arrowD),
                                end = Offset(resizeCenter.x - arrowD, resizeCenter.y - arrowD + arrowHead),
                                strokeWidth = arrowStroke,
                                cap = StrokeCap.Round
                            )
                            drawLine(
                                color = darkInk,
                                start = Offset(resizeCenter.x + arrowD, resizeCenter.y + arrowD),
                                end = Offset(resizeCenter.x + arrowD - arrowHead, resizeCenter.y + arrowD),
                                strokeWidth = arrowStroke,
                                cap = StrokeCap.Round
                            )
                            drawLine(
                                color = darkInk,
                                start = Offset(resizeCenter.x + arrowD, resizeCenter.y + arrowD),
                                end = Offset(resizeCenter.x + arrowD, resizeCenter.y + arrowD - arrowHead),
                                strokeWidth = arrowStroke,
                                cap = StrokeCap.Round
                            )

                            // Top-Right Rotation Handle (↻)
                            val rotCenter = Offset(drawnBounds.right, drawnBounds.top)
                            val rRot = 11.dp.toPx()
                            drawCircle(color = Color(0xF014141C), radius = rRot, center = rotCenter)
                            drawCircle(
                                color = boxColor,
                                radius = rRot,
                                center = rotCenter,
                                style = Stroke(width = 1.5.dp.toPx())
                            )
                            val arcR = 4.6.dp.toPx()
                            drawArc(
                                color = Color.White,
                                startAngle = -60f,
                                sweepAngle = 250f,
                                useCenter = false,
                                topLeft = Offset(rotCenter.x - arcR, rotCenter.y - arcR),
                                size = Size(arcR * 2f, arcR * 2f),
                                style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
                            )
                            val tipX = rotCenter.x + arcR * 0.52f
                            val tipY = rotCenter.y - arcR * 0.86f
                            drawLine(
                                color = Color.White,
                                start = Offset(tipX, tipY),
                                end = Offset(tipX - 3.dp.toPx(), tipY - 0.8.dp.toPx()),
                                strokeWidth = 1.5.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                            drawLine(
                                color = Color.White,
                                start = Offset(tipX, tipY),
                                end = Offset(tipX + 0.8.dp.toPx(), tipY + 3.dp.toPx()),
                                strokeWidth = 1.5.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                            }
                        }

                        val selectedWmBounds = if (editLayer == PreviewEditLayer.WATERMARK && !isPlaying) {
                            activeSelectedWatermark?.let { watermarkBoundsHolder.boundsById[it.id] }
                        } else null

                        if (selectedWmBounds != null) {
                            rotate(
                                degrees = selectedWmBounds.rotationDeg,
                                pivot = Offset(selectedWmBounds.centerX, selectedWmBounds.centerY)
                            ) {
                            val wmBoxColor = Color(0xFFFFD166)
                            val rad = 8.dp.toPx()
                            drawRoundRect(
                                color = wmBoxColor.copy(alpha = 0.94f),
                                topLeft = Offset(selectedWmBounds.left, selectedWmBounds.top),
                                size = Size(selectedWmBounds.width, selectedWmBounds.height),
                                cornerRadius = CornerRadius(rad, rad),
                                style = Stroke(width = 1.6.dp.toPx())
                            )

                            val resetCenter = Offset(selectedWmBounds.left, selectedWmBounds.top)
                            val rSmall = 10.dp.toPx()
                            drawCircle(color = Color(0xE614141C), radius = rSmall, center = resetCenter)
                            drawCircle(
                                color = wmBoxColor,
                                radius = rSmall,
                                center = resetCenter,
                                style = Stroke(width = 1.3.dp.toPx())
                            )
                            val crossR = 3.8.dp.toPx()
                            drawLine(
                                color = Color.White,
                                start = Offset(resetCenter.x - crossR, resetCenter.y),
                                end = Offset(resetCenter.x + crossR, resetCenter.y),
                                strokeWidth = 1.4.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                            drawLine(
                                color = Color.White,
                                start = Offset(resetCenter.x, resetCenter.y - crossR),
                                end = Offset(resetCenter.x, resetCenter.y + crossR),
                                strokeWidth = 1.4.dp.toPx(),
                                cap = StrokeCap.Round
                            )

                            val resizeCenter = Offset(selectedWmBounds.right, selectedWmBounds.bottom)
                            val rBig = 11.dp.toPx()
                            drawCircle(color = wmBoxColor, radius = rBig, center = resizeCenter)
                            drawCircle(
                                color = Color(0xFF130B12),
                                radius = rBig,
                                center = resizeCenter,
                                style = Stroke(width = 1.2.dp.toPx())
                            )
                            val arrowD = 4.2.dp.toPx()
                            val arrowHead = 2.5.dp.toPx()
                            val arrowStroke = 1.6.dp.toPx()
                            val darkInk = Color(0xFF130B12)
                            drawLine(
                                color = darkInk,
                                start = Offset(resizeCenter.x - arrowD, resizeCenter.y - arrowD),
                                end = Offset(resizeCenter.x + arrowD, resizeCenter.y + arrowD),
                                strokeWidth = arrowStroke,
                                cap = StrokeCap.Round
                            )
                            drawLine(
                                color = darkInk,
                                start = Offset(resizeCenter.x - arrowD, resizeCenter.y - arrowD),
                                end = Offset(resizeCenter.x - arrowD + arrowHead, resizeCenter.y - arrowD),
                                strokeWidth = arrowStroke,
                                cap = StrokeCap.Round
                            )
                            drawLine(
                                color = darkInk,
                                start = Offset(resizeCenter.x - arrowD, resizeCenter.y - arrowD),
                                end = Offset(resizeCenter.x - arrowD, resizeCenter.y - arrowD + arrowHead),
                                strokeWidth = arrowStroke,
                                cap = StrokeCap.Round
                            )
                            drawLine(
                                color = darkInk,
                                start = Offset(resizeCenter.x + arrowD, resizeCenter.y + arrowD),
                                end = Offset(resizeCenter.x + arrowD - arrowHead, resizeCenter.y + arrowD),
                                strokeWidth = arrowStroke,
                                cap = StrokeCap.Round
                            )
                            drawLine(
                                color = darkInk,
                                start = Offset(resizeCenter.x + arrowD, resizeCenter.y + arrowD),
                                end = Offset(resizeCenter.x + arrowD, resizeCenter.y + arrowD - arrowHead),
                                strokeWidth = arrowStroke,
                                cap = StrokeCap.Round
                            )

                            // Top-Right Watermark Rotation Handle (↻)
                            val rotCenter = Offset(selectedWmBounds.right, selectedWmBounds.top)
                            val rRot = 11.dp.toPx()
                            drawCircle(color = Color(0xF014141C), radius = rRot, center = rotCenter)
                            drawCircle(
                                color = wmBoxColor,
                                radius = rRot,
                                center = rotCenter,
                                style = Stroke(width = 1.5.dp.toPx())
                            )
                            val arcR = 4.6.dp.toPx()
                            drawArc(
                                color = wmBoxColor,
                                startAngle = -60f,
                                sweepAngle = 250f,
                                useCenter = false,
                                topLeft = Offset(rotCenter.x - arcR, rotCenter.y - arcR),
                                size = Size(arcR * 2f, arcR * 2f),
                                style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
                            )
                            val tipX = rotCenter.x + arcR * 0.52f
                            val tipY = rotCenter.y - arcR * 0.86f
                            drawLine(
                                color = wmBoxColor,
                                start = Offset(tipX, tipY),
                                end = Offset(tipX - 3.dp.toPx(), tipY - 0.8.dp.toPx()),
                                strokeWidth = 1.5.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                            drawLine(
                                color = wmBoxColor,
                                start = Offset(tipX, tipY),
                                end = Offset(tipX + 0.8.dp.toPx(), tipY + 3.dp.toPx()),
                                strokeWidth = 1.5.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                            }
                        }

                        if (isAdjustingLayer) {
                            val guideStroke = 1.2.dp.toPx()
                            if (snappedCenterX) {
                                drawLine(
                                    color = PinkAccent.copy(alpha = 0.92f),
                                    start = Offset(size.width / 2f, 0f),
                                    end = Offset(size.width / 2f, size.height),
                                    strokeWidth = guideStroke
                                )
                            }
                            if (snappedCenterY) {
                                drawLine(
                                    color = PinkAccent.copy(alpha = 0.92f),
                                    start = Offset(0f, size.height / 2f),
                                    end = Offset(size.width, size.height / 2f),
                                    strokeWidth = guideStroke
                                )
                            }
                        }
                    }
                }
            }

            // Interactive Layer, Framing & Transport Bar
            val textModified =
                abs(state.style.posXPercent - 50f) > 0.5f || abs(state.style.posYPercent - 50f) > 0.5f || abs(state.style.rotationDeg) > 0.5f
            val videoModified = activeClip != null &&
                (abs(activeClip.zoom - 1f) > 0.02f || abs(activeClip.panX) > 0.01f || abs(activeClip.panY) > 0.01f)

            val togglePlayAction = {
                if (plan.entries.isNotEmpty()) {
                    if (isPlaying) {
                        isPlaying = false
                        players[0].pause()
                        players[1].pause()
                        voicePlayer.pause()
                    } else {
                        onStopAuditionAudio()
                        if (currentTimeMs >= plan.totalDurationMs - 30L) {
                            jumpToGlobalTime(0L, keepPlaying = true)
                        } else {
                            syncVoicePosition(currentTimeMs, shouldPlay = true)
                        }
                        isPlaying = true
                    }
                }
            }

            if (compactFilmoraMode) {
                // Filmora-style single sleek transport + layer strip directly beneath preview video
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .padding(horizontal = 4.dp)
                ) {
                    // Left: Video / Text layer toggle + status
                    Row(
                        modifier = Modifier.align(Alignment.CenterStart),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FramingChip("Video", highlight = editLayer == PreviewEditLayer.VIDEO) {
                            editLayer = PreviewEditLayer.VIDEO
                        }
                        FramingChip("Text", highlight = editLayer == PreviewEditLayer.TEXT) {
                            editLayer = PreviewEditLayer.TEXT
                        }
                        if (enabledWatermarks.isNotEmpty()) {
                            FramingChip("WM", highlight = editLayer == PreviewEditLayer.WATERMARK) {
                                editLayer = PreviewEditLayer.WATERMARK
                                if (activeSelectedWatermark != null) {
                                    onSelectWatermark(activeSelectedWatermark.id)
                                }
                            }
                        }
                        val activeAngleDeg = when (editLayer) {
                            PreviewEditLayer.TEXT -> state.style.rotationDeg
                            PreviewEditLayer.WATERMARK -> activeSelectedWatermark?.rotationDeg ?: 0f
                            else -> 0f
                        }
                        if (snappedCenterX || snappedCenterY) {
                            Text(
                                text = if (snappedCenterX && snappedCenterY) "Center ✓" else "Snap ✓",
                                color = PinkAccent,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        } else if (snappedAngle || abs(activeAngleDeg) >= 1f) {
                            Text(
                                text = "${activeAngleDeg.roundToInt()}°${if (snappedAngle) " ✓" else ""}",
                                color = PinkAccent,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Center: Iconic Filmora Play / Pause button
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (plan.entries.isNotEmpty()) Color.White else PanelAlt)
                            .clickable(enabled = plan.entries.isNotEmpty()) { togglePlayAction() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = if (plan.entries.isNotEmpty()) Color(0xFF111118) else TextMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    // Right: Quick contextual controls (A-/A+/Center for Text, Fit/Reset for Video)
                    Row(
                        modifier = Modifier.align(Alignment.CenterEnd),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (editLayer == PreviewEditLayer.WATERMARK && activeSelectedWatermark != null) {
                            val wm = activeSelectedWatermark
                            FramingChip("A-") {
                                onUpdateWatermarkTransform(
                                    wm.id,
                                    wm.posXPercent,
                                    wm.posYPercent,
                                    (wm.fontSizePx - 6f).coerceIn(24f, 180f)
                                )
                            }
                            FramingChip("A+") {
                                onUpdateWatermarkTransform(
                                    wm.id,
                                    wm.posXPercent,
                                    wm.posYPercent,
                                    (wm.fontSizePx + 6f).coerceIn(24f, 180f)
                                )
                            }
                            FramingChip("Center") {
                                onResetWatermarkPosition(wm.id)
                            }
                        } else if (editLayer == PreviewEditLayer.TEXT) {
                            FramingChip("A-") {
                                onUpdateCaptionTransform(
                                    state.style.posXPercent,
                                    state.style.posYPercent,
                                    (state.style.fontSizePx - 10f).coerceIn(48f, 240f)
                                )
                            }
                            FramingChip("A+") {
                                onUpdateCaptionTransform(
                                    state.style.posXPercent,
                                    state.style.posYPercent,
                                    (state.style.fontSizePx + 10f).coerceIn(48f, 240f)
                                )
                            }
                            FramingChip("Center", highlight = textModified) {
                                onResetCaptionPosition()
                            }
                        } else if (activeClip != null) {
                            FramingChip("Fit") { onFitFraming(activeClip.id) }
                            FramingChip("Reset", highlight = videoModified) { onResetFraming(activeClip.id) }
                        } else if (depthMaskActive) {
                            BadgePill("Depth AI")
                        }
                    }
                }

                if (editLayer == PreviewEditLayer.WATERMARK && activeSelectedWatermark != null) {
                    val wm = activeSelectedWatermark
                    val wmIndex = enabledWatermarks.indexOfFirst { it.id == wm.id }.coerceAtLeast(0)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, Color(0xFFFFD166).copy(alpha = 0.55f), RoundedCornerShape(9.dp))
                            .background(PanelAlt, RoundedCornerShape(9.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "WM #${wmIndex + 1} Opacity",
                            color = Color(0xFFFFD166),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Slider(
                            value = wm.opacity,
                            onValueChange = { v -> onUpdateWatermarkOpacity(wm.id, v) },
                            valueRange = 10f..100f,
                            colors = SliderDefaults.colors(
                                thumbColor = Color(0xFFFFD166),
                                activeTrackColor = Color(0xFFFFD166)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(26.dp)
                        )
                        Text(
                            text = "${wm.opacity.roundToInt()}%",
                            color = TextPrimary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, BorderDark, RoundedCornerShape(9.dp))
                        .background(PanelAlt, RoundedCornerShape(9.dp))
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FramingChip("Video", highlight = editLayer == PreviewEditLayer.VIDEO) {
                            editLayer = PreviewEditLayer.VIDEO
                        }
                        FramingChip("Text", highlight = editLayer == PreviewEditLayer.TEXT) {
                            editLayer = PreviewEditLayer.TEXT
                        }
                        val statusLabel = when {
                            snappedCenterX && snappedCenterY -> "Centered ✓"
                            snappedCenterX -> "Center X ✓"
                            snappedCenterY -> "Center Y ✓"
                            editLayer == PreviewEditLayer.TEXT -> "${state.style.fontSizePx.roundToInt()}px"
                            activeClip != null -> "${"%.2f".format(activeClip.zoom)}×"
                            else -> "Tap text"
                        }
                        Text(
                            text = statusLabel,
                            color = if (snappedCenterX || snappedCenterY || editLayer == PreviewEditLayer.TEXT) PinkAccent else TextMuted,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    if (editLayer == PreviewEditLayer.TEXT) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FramingChip("A-") {
                                onUpdateCaptionTransform(
                                    state.style.posXPercent,
                                    state.style.posYPercent,
                                    (state.style.fontSizePx - 10f).coerceIn(48f, 240f)
                                )
                            }
                            FramingChip("A+") {
                                onUpdateCaptionTransform(
                                    state.style.posXPercent,
                                    state.style.posYPercent,
                                    (state.style.fontSizePx + 10f).coerceIn(48f, 240f)
                                )
                            }
                            FramingChip("Center", highlight = textModified) {
                                onResetCaptionPosition()
                            }
                        }
                    } else if (activeClip != null) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FramingChip("-") {
                                onUpdateFraming(activeClip.id, (activeClip.zoom - 0.15f).coerceIn(0.25f, 4f), activeClip.panX, activeClip.panY)
                            }
                            FramingChip("+") {
                                onUpdateFraming(activeClip.id, (activeClip.zoom + 0.15f).coerceIn(0.25f, 4f), activeClip.panX, activeClip.panY)
                            }
                            FramingChip("Fit") { onFitFraming(activeClip.id) }
                            FramingChip("Reset", highlight = videoModified) { onResetFraming(activeClip.id) }
                        }
                    }
                }

                // Transport Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { togglePlayAction() },
                        enabled = plan.entries.isNotEmpty(),
                        shape = RoundedCornerShape(9.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PinkAccent,
                            contentColor = Color(0xFF130B12)
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                        modifier = Modifier.height(38.dp)
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (isPlaying) " Pause" else " Play",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    val maxMs = max(1L, plan.totalDurationMs).toFloat()
                    Slider(
                        value = currentTimeMs.toFloat().coerceIn(0f, maxMs),
                        onValueChange = { v ->
                            isScrubbing = true
                            isPlaying = false
                            val targetMs = v.roundToLong()
                            scrubToGlobalTime(targetMs)
                        },
                        onValueChangeFinished = { isScrubbing = false },
                        valueRange = 0f..maxMs,
                        enabled = plan.entries.isNotEmpty(),
                        colors = SliderDefaults.colors(thumbColor = PinkAccent, activeTrackColor = PinkAccent),
                        modifier = Modifier.weight(1f)
                    )

                    Text(
                        text = "${"%.1f".format(currentTimeMs / 1000f)}s / ${"%.1f".format(plan.totalDurationMs / 1000f)}s",
                        color = TextMuted,
                        fontSize = 11.sp
                    )
                }

                // Quick Export Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, BorderDark, RoundedCornerShape(9.dp))
                        .background(PanelAlt, RoundedCornerShape(9.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Export:", color = TextMuted, fontSize = 11.sp)
                        listOf(720 to "720p", 1080 to "1080p", 2160 to "4K").forEach { (px, label) ->
                            val selected = state.exportConfig.shortSidePx == px
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (selected) PinkAccent.copy(alpha = 0.2f) else BgDark)
                                    .border(1.dp, if (selected) PinkAccent else BorderDark, RoundedCornerShape(6.dp))
                                    .clickable { onSelectExportQuality(px) }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) PinkAccent else TextMuted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = state.exportConfig.keepClipAudio,
                            onCheckedChange = onKeepAudioChanged,
                            colors = CheckboxDefaults.colors(checkedColor = PinkAccent),
                            modifier = Modifier.size(20.dp)
                        )
                        Text(" Keep Clip Audio", color = TextMuted, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun FramingChip(
    label: String,
    highlight: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(if (highlight) PinkAccent.copy(alpha = 0.22f) else BgDark)
            .border(1.dp, if (highlight) PinkAccent else BorderDark, RoundedCornerShape(5.dp))
            .clickable { onClick() }
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            color = if (highlight) PinkAccent else TextPrimary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
    }
}


private fun unrotatePoint(p: Offset, cx: Float, cy: Float, deg: Float): Offset {
    if (abs(deg) < 0.01f) return p
    val rad = -deg * PI / 180.0
    val c = cos(rad).toFloat()
    val s = sin(rad).toFloat()
    val dx = p.x - cx
    val dy = p.y - cy
    return Offset(cx + dx * c - dy * s, cy + dx * s + dy * c)
}

private fun snapAngleDeg(rawDeg: Float): Pair<Float, Boolean> {
    var norm = ((rawDeg + 180f) % 360f + 360f) % 360f - 180f
    val snapTargets = floatArrayOf(0f, 45f, -45f, 90f, -90f, 180f, -180f)
    for (target in snapTargets) {
        if (abs(norm - target) <= 3.5f) {
            norm = if (target == -180f) 180f else target
            return norm to true
        }
    }
    return norm to false
}
