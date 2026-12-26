package com.captionsapp.studio.ui.components

import android.graphics.Bitmap
import android.view.LayoutInflater
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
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
import com.captionsapp.studio.engine.OverlayCanvasRenderer
import com.captionsapp.studio.model.EditorUiState
import com.captionsapp.studio.model.TimelineEntry
import com.captionsapp.studio.model.TimelinePlan
import com.captionsapp.studio.model.findEntryAt
import com.captionsapp.studio.ui.theme.BgDark
import com.captionsapp.studio.ui.theme.BorderDark
import com.captionsapp.studio.ui.theme.PanelAlt
import com.captionsapp.studio.ui.theme.PanelDark
import com.captionsapp.studio.ui.theme.PinkAccent
import com.captionsapp.studio.ui.theme.TextMuted
import com.captionsapp.studio.ui.theme.TextPrimary
import kotlinx.coroutines.delay
import kotlin.math.max
import kotlin.math.roundToLong

// Dual-ExoPlayer Ping-Pong Preview Engine:
// While Player A plays Clip N, Player B pre-decodes Clip N+1 from its preceding keyframe up to
// exact clipStartMs on a second TextureView surface. On the cut boundary, visibility & play()
// flip synchronously in 0ms — eliminating the single-decoder ClippingMediaSource pause!
@OptIn(UnstableApi::class)
@Composable
fun PreviewPanel(
    state: EditorUiState,
    plan: TimelinePlan,
    focusEmojiBitmap: Bitmap?,
    seekRequestMs: Long?,
    onSeekRequestConsumed: () -> Unit,
    onActiveClipChanged: (String?) -> Unit,
    onSelectExportQuality: (Int) -> Unit,
    onKeepAudioChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var isPlaying by remember { mutableStateOf(false) }
    var currentTimeMs by remember { mutableLongStateOf(0L) }
    var isScrubbing by remember { mutableStateOf(false) }
    var activeSlot by remember { mutableIntStateOf(0) }
    var activeEntryIdx by remember { mutableIntStateOf(-1) }
    var standbyEntryIdx by remember { mutableIntStateOf(-1) }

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

    DisposableEffect(players) {
        onDispose {
            players.forEach { p ->
                try {
                    p.release()
                } catch (_: Throwable) {
                }
            }
        }
    }

    // Completely disable audio track decoding when muted so audio clock sync never stalls video cuts
    LaunchedEffect(state.exportConfig.keepClipAudio) {
        val disableAudio = !state.exportConfig.keepClipAudio
        trackSelectors.forEach { selector ->
            selector.setParameters(
                selector.buildUponParameters()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, disableAudio)
            )
        }
        players.forEach { p ->
            p.volume = if (disableAudio) 0f else 1f
        }
    }

    fun buildClippedMediaItem(entry: TimelineEntry): MediaItem {
        return MediaItem.Builder()
            .setUri(entry.clip.uri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(entry.clipStartMs)
                    .setEndPositionMs(entry.clipStartMs + entry.durationMs)
                    .build()
            )
            .build()
    }

    fun cueSlot(slotIdx: Int, entry: TimelineEntry, startOffsetMs: Long, autoPlay: Boolean) {
        val p = players[slotIdx]
        p.playWhenReady = false
        p.setMediaItem(buildClippedMediaItem(entry), startOffsetMs.coerceIn(0L, max(0L, entry.durationMs - 1L)))
        p.prepare()
        p.playWhenReady = autoPlay
    }

    fun cueStandbyFor(currentIdx: Int, currentPlan: TimelinePlan) {
        if (currentPlan.entries.isEmpty()) {
            standbyEntryIdx = -1
            return
        }
        val standbySlot = 1 - activeSlot
        val nextIdx = (currentIdx + 1) % currentPlan.entries.size
        val nextEntry = currentPlan.entries[nextIdx]
        standbyEntryIdx = nextIdx
        cueSlot(standbySlot, nextEntry, 0L, autoPlay = false)
    }

    fun jumpToGlobalTime(targetMs: Long, keepPlaying: Boolean) {
        if (plan.entries.isEmpty()) return
        val pos = findEntryAt(plan, targetMs) ?: return
        val entry = pos.entry

        players[0].pause()
        players[1].pause()

        activeEntryIdx = entry.entryIndex
        currentTimeMs = pos.globalTimeMs
        cueSlot(activeSlot, entry, pos.localTimeMs, autoPlay = keepPlaying)
        cueStandbyFor(entry.entryIndex, plan)
    }

    val playlistSignature = remember(plan.entries) {
        plan.entries.joinToString(";") { "${it.clip.uri}|${it.clipStartMs}|${it.durationMs}" }
    }

    // Re-cue both slots cleanly when clips/trims/order change
    LaunchedEffect(playlistSignature) {
        if (plan.entries.isEmpty()) {
            isPlaying = false
            players[0].pause()
            players[1].pause()
            players[0].clearMediaItems()
            players[1].clearMediaItems()
            activeEntryIdx = -1
            standbyEntryIdx = -1
            currentTimeMs = 0L
            onActiveClipChanged(null)
            return@LaunchedEffect
        }

        val preserved = currentTimeMs.coerceIn(0L, max(0L, plan.totalDurationMs - 1L))
        jumpToGlobalTime(preserved, keepPlaying = isPlaying)
    }

    // External seek requests (clip card click, trim window drag, word chip click)
    LaunchedEffect(seekRequestMs, plan) {
        val req = seekRequestMs ?: return@LaunchedEffect
        onSeekRequestConsumed()
        if (plan.entries.isEmpty()) return@LaunchedEffect
        isPlaying = false
        jumpToGlobalTime(req, keepPlaying = false)
    }

    // 60fps playhead & instant 0ms ping-pong clip handoff loop
    LaunchedEffect(isPlaying, plan, isScrubbing) {
        if (!isPlaying || isScrubbing || plan.entries.isEmpty()) return@LaunchedEffect

        if (activeEntryIdx !in plan.entries.indices) {
            jumpToGlobalTime(currentTimeMs, keepPlaying = true)
        } else {
            val activeP = players[activeSlot]
            if (activeP.playbackState == Player.STATE_ENDED) {
                activeP.seekTo(0L)
            }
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

            val activeP = players[activeSlot]
            val localPos = activeP.currentPosition.coerceAtLeast(0L)
            val reachedEnd =
                activeP.playbackState == Player.STATE_ENDED ||
                    (activeP.playbackState == Player.STATE_READY && localPos >= max(16L, curEntry.durationMs - 18L))

            if (reachedEnd) {
                val nextIdx = (curEntry.entryIndex + 1) % plan.entries.size
                val nextEntry = plan.entries[nextIdx]
                val standbySlot = 1 - activeSlot
                val standbyP = players[standbySlot]

                if (standbyEntryIdx == nextIdx) {
                    // Instant 0ms handoff to the already-decoded standby surface!
                    standbyP.playWhenReady = true
                    standbyP.play()
                    activeSlot = standbySlot
                    activeEntryIdx = nextIdx
                    currentTimeMs = nextEntry.startTimeMs

                    // Pause outgoing player and immediately pre-warm the clip after next
                    activeP.pause()
                    cueStandbyFor(nextIdx, plan)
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
    LaunchedEffect(activePosition?.entry?.clip?.id) {
        onActiveClipChanged(activePosition?.entry?.clip?.id)
    }

    val fontOption = remember(state.availableFonts, state.style.fontId) {
        state.availableFonts.firstOrNull { it.id == state.style.fontId } ?: state.availableFonts.firstOrNull()
    }
    val previewFallbackWords = remember(plan.segments) {
        plan.segments.firstOrNull()?.words ?: emptyList()
    }

    Surface(
        modifier = modifier,
        color = PanelDark,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, BorderDark)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header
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
                    BadgePill(state.aspectRatio.label)
                    BadgePill("${"%.1f".format(plan.totalDurationMs / 1000f)}s total")
                }
            }

            // Stage
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF07070A))
                    .border(1.dp, BorderDark, RoundedCornerShape(12.dp))
                    .padding(10.dp),
                contentAlignment = Alignment.Center
            ) {
                val ratio = state.aspectRatio.floatRatio
                val frameModifier = if (ratio <= 1f) {
                    Modifier
                        .fillMaxHeight()
                        .aspectRatio(ratio, matchHeightConstraintsFirst = true)
                } else {
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(ratio)
                }

                Box(
                    modifier = frameModifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black)
                ) {
                    if (plan.entries.isNotEmpty()) {
                        // Slot 0 TextureView Player
                        AndroidView(
                            factory = { ctx ->
                                (LayoutInflater.from(ctx).inflate(R.layout.view_texture_player, null) as PlayerView).apply {
                                    player = players[0]
                                }
                            },
                            update = { view ->
                                if (view.player !== players[0]) view.player = players[0]
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .zIndex(if (activeSlot == 0) 2f else 1f)
                                .alpha(if (activeSlot == 0) 1f else 0f)
                        )

                        // Slot 1 TextureView Player (Pre-warmed Standby)
                        AndroidView(
                            factory = { ctx ->
                                (LayoutInflater.from(ctx).inflate(R.layout.view_texture_player, null) as PlayerView).apply {
                                    player = players[1]
                                }
                            },
                            update = { view ->
                                if (view.player !== players[1]) view.player = players[1]
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .zIndex(if (activeSlot == 1) 2f else 1f)
                                .alpha(if (activeSlot == 1) 1f else 0f)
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

                    // WYSIWYG Canvas Overlay (Transitions + Center Focus Point + Styled Captions)
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .zIndex(5f)
                    ) {
                        OverlayCanvasRenderer.drawOverlay(
                            canvas = drawContext.canvas.nativeCanvas,
                            width = size.width.toInt(),
                            height = size.height.toInt(),
                            context = context,
                            active = activePosition,
                            previewWordsFallback = previewFallbackWords,
                            style = state.style,
                            fontOption = fontOption,
                            focus = state.focus,
                            focusEmojiBitmap = focusEmojiBitmap,
                            transitionType = state.transitionType,
                            transitionDurationMs = state.transitionDurationMs,
                            globalTimeMs = currentTimeMs
                        )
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
                    onClick = {
                        if (plan.entries.isEmpty()) return@Button
                        if (isPlaying) {
                            isPlaying = false
                            players[0].pause()
                            players[1].pause()
                        } else {
                            if (currentTimeMs >= plan.totalDurationMs - 30L) {
                                jumpToGlobalTime(0L, keepPlaying = true)
                            }
                            isPlaying = true
                        }
                    },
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
                        jumpToGlobalTime(targetMs, keepPlaying = false)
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
