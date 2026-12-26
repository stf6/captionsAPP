package com.captionsapp.studio.ui.components

import android.graphics.Bitmap
import android.view.ViewGroup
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.captionsapp.studio.engine.OverlayCanvasRenderer
import com.captionsapp.studio.model.EditorUiState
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

    // Gapless hardware ExoPlayer playlist
    val exoPlayer = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_ALL
            playWhenReady = false
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    // Sync mute/unmute
    LaunchedEffect(state.exportConfig.keepClipAudio) {
        exoPlayer.volume = if (state.exportConfig.keepClipAudio) 1f else 0f
    }

    // Rebuild Media3 playlist ONLY when clip URIs / trim ranges / order change
    val playlistSignature = remember(plan.entries) {
        plan.entries.joinToString(";") { "${it.clip.uri}|${it.clipStartMs}|${it.durationMs}" }
    }

    LaunchedEffect(playlistSignature) {
        if (plan.entries.isEmpty()) {
            exoPlayer.pause()
            exoPlayer.clearMediaItems()
            currentTimeMs = 0L
            onActiveClipChanged(null)
            return@LaunchedEffect
        }

        val wasPlaying = exoPlayer.isPlaying
        val preservedTime = currentTimeMs.coerceIn(0L, max(0L, plan.totalDurationMs - 1L))
        val targetPos = findEntryAt(plan, preservedTime)

        val mediaItems = plan.entries.map { entry ->
            MediaItem.Builder()
                .setUri(entry.clip.uri)
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(entry.clipStartMs)
                        .setEndPositionMs(entry.clipStartMs + entry.durationMs)
                        .build()
                )
                .build()
        }

        val startIndex = targetPos?.entry?.entryIndex ?: 0
        val startOffset = targetPos?.localTimeMs ?: 0L
        exoPlayer.setMediaItems(mediaItems, startIndex, startOffset)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = wasPlaying
        currentTimeMs = preservedTime
    }

    // Handle external seek requests (e.g. tapping a clip thumbnail, dragging trim window, or tapping a word chip)
    LaunchedEffect(seekRequestMs, plan) {
        val req = seekRequestMs ?: return@LaunchedEffect
        onSeekRequestConsumed()
        if (plan.entries.isEmpty()) return@LaunchedEffect

        val target = findEntryAt(plan, req) ?: return@LaunchedEffect
        exoPlayer.pause()
        exoPlayer.seekTo(target.entry.entryIndex, target.localTimeMs)
        currentTimeMs = target.globalTimeMs
    }

    // Smooth 60fps playhead sync loop for WYSIWYG captions, transitions, and focus pulse
    LaunchedEffect(isPlaying, plan, isScrubbing) {
        while (isPlaying && !isScrubbing && plan.entries.isNotEmpty()) {
            val idx = exoPlayer.currentMediaItemIndex
            val entry = plan.entries.getOrNull(idx)
            if (entry != null) {
                val local = exoPlayer.currentPosition.coerceIn(0L, max(0L, entry.durationMs - 1L))
                currentTimeMs = entry.startTimeMs + local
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
                        AndroidView(
                            factory = { ctx ->
                                PlayerView(ctx).apply {
                                    player = exoPlayer
                                    useController = false
                                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                                    layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                }
                            },
                            update = { view ->
                                if (view.player !== exoPlayer) view.player = exoPlayer
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        // Warm studio backdrop when no clips are loaded yet so captions/emoji preview immediately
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

                    // Exact WYSIWYG Canvas Overlay (Transitions + Center Focus Point + Styled Captions)
                    Canvas(modifier = Modifier.fillMaxSize()) {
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
                        if (exoPlayer.isPlaying) {
                            exoPlayer.pause()
                        } else {
                            exoPlayer.play()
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
                        exoPlayer.pause()
                        val targetMs = v.roundToLong()
                        currentTimeMs = targetMs
                        findEntryAt(plan, targetMs)?.let { pos ->
                            exoPlayer.seekTo(pos.entry.entryIndex, pos.localTimeMs)
                        }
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
