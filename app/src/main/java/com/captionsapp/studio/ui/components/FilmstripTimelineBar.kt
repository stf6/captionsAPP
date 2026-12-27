package com.captionsapp.studio.ui.components

import android.graphics.Paint as AndroidPaint
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Title
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.captionsapp.studio.model.AmbientPreset
import com.captionsapp.studio.model.EditorUiState
import com.captionsapp.studio.model.TimelineEntry
import com.captionsapp.studio.model.TimelinePlan
import com.captionsapp.studio.ui.theme.BorderDark
import com.captionsapp.studio.ui.theme.PanelAlt
import com.captionsapp.studio.ui.theme.PanelDark
import com.captionsapp.studio.ui.theme.PinkAccent
import com.captionsapp.studio.ui.theme.PurpleAccent
import com.captionsapp.studio.ui.theme.TextMuted
import com.captionsapp.studio.ui.theme.TextPrimary
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin

private val TimelineBg = Color(0xFF0A0A0E)
private val TrackRailBg = Color(0xFF13131A)
private val TextTrackFill = Color(0xFF28192E)
private val TextTrackBorder = Color(0xFF6B366B)
private val AudioTrackFill = Color(0xFF13262A)
private val AudioTrackBorder = Color(0xFF2B6F7A)
private val TealAudio = Color(0xFF5CE1E6)

// Safe virtual canvas cap so 1-hour to 4-hour videos never overflow Compose layout or Android Canvas coordinates
private const val MAX_TIMELINE_CANVAS_DP = 36_000f

private fun formatTimelineClock(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val hrs = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hrs > 0L) "%d:%02d:%02d".format(hrs, mins, secs) else "%02d:%02d".format(mins, secs)
}

private fun formatTimelinePrecise(ms: Long): String {
    val clamped = ms.coerceAtLeast(0L)
    val hrs = clamped / 3_600_000L
    val mins = (clamped % 3_600_000L) / 60_000L
    val secs = (clamped % 60_000L) / 1000L
    val tenths = (clamped % 1000L) / 100L
    return if (hrs > 0L) {
        "%d:%02d:%02d.%d".format(hrs, mins, secs, tenths)
    } else {
        "%02d:%02d.%d".format(mins, secs, tenths)
    }
}

private fun pickAdaptiveTickStepSec(dpPerSec: Float): Int {
    val minLabelSpacingDp = 64f
    val rawStep = minLabelSpacingDp / max(0.05f, dpPerSec)
    val candidates = intArrayOf(1, 2, 5, 10, 15, 30, 60, 120, 300, 600, 900, 1800)
    for (c in candidates) {
        if (c >= rawStep) return c
    }
    return 1800
}

@Composable
fun FilmstripTimelineBar(
    state: EditorUiState,
    plan: TimelinePlan,
    currentTimeMs: Long,
    isPlaying: Boolean,
    activeClipId: String?,
    onScrubTimeMs: (Long) -> Unit,
    onAddClipsClick: () -> Unit,
    onClipTap: (entry: TimelineEntry, alreadySelected: Boolean) -> Unit,
    onTextTrackClick: () -> Unit,
    onAudioTrackClick: () -> Unit,
    onToggleClipAudio: () -> Unit,
    onSplitAtPlayhead: () -> Unit = {},
    modifier: Modifier = Modifier,
    compactHeight: Boolean = false
) {
    val density = LocalDensity.current
    var dpPerSec by remember { mutableFloatStateOf(if (compactHeight) 74f else 92f) }
    var lastAutoFitDurationMs by remember { mutableLongStateOf(0L) }
    val scrollState = rememberScrollState()

    val totalDurationMs = plan.totalDurationMs.coerceAtLeast(0L)
    val totalSec = (totalDurationMs / 1000f).coerceAtLeast(0.1f)

    // Auto-scale zoom nicely when a long timeline (> 60s) is loaded so 1-hour videos are immediately navigable
    LaunchedEffect(totalDurationMs) {
        if (totalDurationMs > 60_000L && abs(totalDurationMs - lastAutoFitDurationMs) > 30_000L) {
            dpPerSec = (900f / totalSec).coerceIn(0.15f, 40f)
            lastAutoFitDurationMs = totalDurationMs
        } else if (totalDurationMs in 1L..60_000L && lastAutoFitDurationMs > 60_000L) {
            dpPerSec = if (compactHeight) 74f else 92f
            lastAutoFitDurationMs = totalDurationMs
        }
    }

    // Clamp effective dpPerSec so canvas width never exceeds MAX_TIMELINE_CANVAS_DP
    val maxSafeDpPerSec = if (totalDurationMs > 0L) {
        (MAX_TIMELINE_CANVAS_DP / totalSec).coerceAtLeast(0.05f)
    } else {
        180f
    }
    val minSafeDpPerSec = if (totalDurationMs > 120_000L) {
        (220f / totalSec).coerceIn(0.05f, 12f)
    } else {
        12f
    }
    val effectiveDpPerSec = dpPerSec.coerceIn(minSafeDpPerSec, min(180f, maxSafeDpPerSec))
    val pxPerSec = with(density) { effectiveDpPerSec.dp.toPx() }.coerceAtLeast(0.25f)

    val latestTotalDurationMs by rememberUpdatedState(totalDurationMs)
    val latestPxPerSec by rememberUpdatedState(pxPerSec)
    val latestOnScrub by rememberUpdatedState(onScrubTimeMs)

    val videoTrackHeight = if (compactHeight) 36.dp else 44.dp
    val subTrackHeight = if (compactHeight) 22.dp else 26.dp
    val rulerHeight = 22.dp

    Surface(
        modifier = modifier,
        color = TimelineBg,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, BorderDark)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(PanelDark.copy(alpha = 0.72f))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "${formatTimelinePrecise(currentTimeMs)} / ${formatTimelinePrecise(totalDurationMs)}",
                        color = TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (plan.entries.isNotEmpty()) {
                        Text(
                            text = "${plan.entries.size} clip${if (plan.entries.size == 1) "" else "s"} • ${if (state.globalTrimEnabled) "Auto-Trim" else "Full"}",
                            color = TextMuted,
                            fontSize = 10.sp
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Split at Playhead button
                    val canSplit = plan.entries.isNotEmpty()
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (canSplit) PinkAccent.copy(alpha = 0.18f) else PanelAlt)
                            .border(
                                1.dp,
                                if (canSplit) PinkAccent.copy(alpha = 0.75f) else BorderDark,
                                RoundedCornerShape(6.dp)
                            )
                            .clickable(enabled = canSplit) { onSplitAtPlayhead() }
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCut,
                            contentDescription = "Split at playhead",
                            tint = if (canSplit) PinkAccent else TextMuted.copy(alpha = 0.4f),
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "Split",
                            color = if (canSplit) PinkAccent else TextMuted.copy(alpha = 0.4f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(PanelAlt)
                            .border(1.dp, BorderDark, RoundedCornerShape(5.dp))
                            .clickable {
                                dpPerSec = (effectiveDpPerSec / 1.45f).coerceIn(minSafeDpPerSec, min(180f, maxSafeDpPerSec))
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.ZoomOut, contentDescription = "Zoom out timeline", tint = TextMuted, modifier = Modifier.size(13.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(PanelAlt)
                            .border(1.dp, BorderDark, RoundedCornerShape(5.dp))
                            .clickable {
                                dpPerSec = (effectiveDpPerSec * 1.45f).coerceIn(minSafeDpPerSec, min(180f, maxSafeDpPerSec))
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.ZoomIn, contentDescription = "Zoom in timeline", tint = TextMuted, modifier = Modifier.size(13.dp))
                    }
                }
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                val railWidth = 42.dp
                val viewportWidth = (maxWidth - railWidth).coerceAtLeast(140.dp)
                val viewportPx = with(density) { viewportWidth.toPx() }
                val startPadDp = 10.dp
                val startPadPx = with(density) { startPadDp.toPx() }

                val naturalContentWidthDp: Dp = if (totalDurationMs > 0L) {
                    ((totalDurationMs / 1000f) * effectiveDpPerSec).coerceAtMost(MAX_TIMELINE_CANVAS_DP).dp + 64.dp
                } else {
                    240.dp
                }
                val trackCanvasWidthDp: Dp = maxOf(viewportWidth - startPadDp * 2, naturalContentWidthDp)
                val playheadXdp: Dp = ((currentTimeMs / 1000f) * effectiveDpPerSec).dp

                LaunchedEffect(currentTimeMs, isPlaying, effectiveDpPerSec) {
                    if (!isPlaying || totalDurationMs <= 0L) return@LaunchedEffect
                    val headPx = startPadPx + (currentTimeMs / 1000f) * pxPerSec
                    val leftEdge = scrollState.value.toFloat()
                    val rightEdge = leftEdge + viewportPx
                    if (headPx > rightEdge - viewportPx * 0.18f || headPx < leftEdge) {
                        val target = (headPx - viewportPx * 0.25f).roundToInt().coerceIn(0, scrollState.maxValue)
                        scrollState.scrollTo(target)
                    }
                }

                Row(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .width(railWidth)
                            .fillMaxHeight()
                            .background(TrackRailBg)
                            .border(BorderStroke(0.5.dp, BorderDark)),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Spacer(Modifier.height(rulerHeight + 6.dp))

                        Box(
                            modifier = Modifier
                                .height(videoTrackHeight)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (state.exportConfig.keepClipAudio) PinkAccent.copy(alpha = 0.2f) else PanelAlt)
                                    .border(
                                        1.dp,
                                        if (state.exportConfig.keepClipAudio) PinkAccent else BorderDark,
                                        RoundedCornerShape(8.dp)
                                    )
                                    .clickable { onToggleClipAudio() },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (state.exportConfig.keepClipAudio) Icons.Default.VolumeUp else Icons.Default.VolumeOff,
                                    contentDescription = "Toggle clip audio",
                                    tint = if (state.exportConfig.keepClipAudio) PinkAccent else TextMuted,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }

                        Spacer(Modifier.height(6.dp))

                        Box(
                            modifier = Modifier
                                .height(subTrackHeight)
                                .fillMaxWidth()
                                .clickable { onTextTrackClick() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Title, contentDescription = "Text track", tint = PinkAccent.copy(alpha = 0.85f), modifier = Modifier.size(15.dp))
                        }

                        Spacer(Modifier.height(5.dp))

                        Box(
                            modifier = Modifier
                                .height(subTrackHeight)
                                .fillMaxWidth()
                                .clickable { onAudioTrackClick() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.MusicNote, contentDescription = "Audio track", tint = TealAudio.copy(alpha = 0.85f), modifier = Modifier.size(15.dp))
                        }
                    }

                    Box(
                        modifier = Modifier
                            .width(viewportWidth)
                            .fillMaxHeight()
                            .horizontalScroll(scrollState)
                            .padding(horizontal = startPadDp)
                    ) {
                        val visibleLeftPx = (scrollState.value.toFloat() - startPadPx).coerceAtLeast(0f)
                        val visibleRightPx = visibleLeftPx + viewportPx

                        Column(
                            modifier = Modifier
                                .width(trackCanvasWidthDp)
                                .fillMaxHeight()
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(trackCanvasWidthDp)
                                    .height(rulerHeight)
                                    .pointerInput(Unit) {
                                        detectTapGestures { pos ->
                                            val totalMs = latestTotalDurationMs
                                            if (totalMs > 0L) {
                                                val ms = ((pos.x / latestPxPerSec) * 1000f)
                                                    .roundToLong()
                                                    .coerceIn(0L, max(0L, totalMs - 1L))
                                                latestOnScrub(ms)
                                            }
                                        }
                                    }
                                    .pointerInput(Unit) {
                                        detectHorizontalDragGestures { change, _ ->
                                            val totalMs = latestTotalDurationMs
                                            if (totalMs > 0L) {
                                                val ms = ((change.position.x / latestPxPerSec) * 1000f)
                                                    .roundToLong()
                                                    .coerceIn(0L, max(0L, totalMs - 1L))
                                                latestOnScrub(ms)
                                                change.consume()
                                            }
                                        }
                                    }
                            ) {
                                VirtualizedTimelineTimeRuler(
                                    dpPerSec = effectiveDpPerSec,
                                    pxPerSec = pxPerSec,
                                    widthDp = trackCanvasWidthDp,
                                    heightDp = rulerHeight,
                                    visibleLeftPx = visibleLeftPx,
                                    visibleRightPx = visibleRightPx
                                )
                            }

                            Spacer(Modifier.height(6.dp))

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                if (plan.entries.isEmpty()) {
                                    Box(
                                        modifier = Modifier
                                            .width(216.dp)
                                            .height(videoTrackHeight)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(PanelAlt)
                                            .border(1.dp, PinkAccent.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                                            .clickable { onAddClipsClick() }
                                            .padding(horizontal = 12.dp),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(Icons.Default.Add, contentDescription = null, tint = PinkAccent, modifier = Modifier.size(16.dp))
                                            Text("Tap to add video clips", color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                } else {
                                    plan.entries.forEach { entry ->
                                        val blockWidthDp = ((entry.durationMs / 1000f) * effectiveDpPerSec)
                                            .coerceIn(28f, MAX_TIMELINE_CANVAS_DP)
                                            .dp
                                        val isCurrent = currentTimeMs >= entry.startTimeMs && currentTimeMs < entry.endTimeMs
                                        val isHighlighted = isCurrent || (entry.clip.id == activeClipId && currentTimeMs == entry.startTimeMs)

                                        VideoFilmstripTile(
                                            entry = entry,
                                            widthDp = blockWidthDp,
                                            heightDp = videoTrackHeight,
                                            highlighted = isHighlighted,
                                            onClick = { onClipTap(entry, isCurrent) }
                                        )
                                    }

                                    Spacer(Modifier.width(6.dp))

                                    Box(
                                        modifier = Modifier
                                            .size(width = 34.dp, height = videoTrackHeight)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color.White)
                                            .clickable { onAddClipsClick() },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Add,
                                            contentDescription = "Add video clips",
                                            tint = Color(0xFF101016),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(6.dp))

                            val subTrackWidthDp = if (totalDurationMs > 0L) {
                                ((totalDurationMs / 1000f) * effectiveDpPerSec)
                                    .coerceIn(180f, MAX_TIMELINE_CANVAS_DP)
                                    .dp
                            } else {
                                216.dp
                            }

                            Box(
                                modifier = Modifier
                                    .width(subTrackWidthDp)
                                    .height(subTrackHeight)
                                    .clickable { onTextTrackClick() }
                            ) {
                                if (plan.isVoiceSynced && plan.voiceSegments.isNotEmpty()) {
                                    plan.voiceSegments.forEach { vSeg ->
                                        val leftDp = ((vSeg.startMs / 1000f) * effectiveDpPerSec).dp
                                        val durMs = max(140L, vSeg.endMs - vSeg.startMs)
                                        val pillW = ((durMs / 1000f) * effectiveDpPerSec).coerceIn(24f, MAX_TIMELINE_CANVAS_DP).dp
                                        val label = vSeg.words.joinToString(" ") { it.word.displayText }
                                        val activeSeg = currentTimeMs in vSeg.startMs..vSeg.endMs

                                        Box(
                                            modifier = Modifier
                                                .offset(x = leftDp)
                                                .width(pillW)
                                                .fillMaxHeight()
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(if (activeSeg) PinkAccent.copy(alpha = 0.32f) else TextTrackFill)
                                                .border(
                                                    1.dp,
                                                    if (activeSeg) PinkAccent else TextTrackBorder,
                                                    RoundedCornerShape(6.dp)
                                                )
                                                .padding(horizontal = 5.dp),
                                            contentAlignment = Alignment.CenterStart
                                        ) {
                                            Text(
                                                text = label,
                                                color = TextPrimary,
                                                fontSize = 10.sp,
                                                fontWeight = if (activeSeg) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                } else if (plan.entries.isNotEmpty() && plan.entries.any { it.words.isNotEmpty() }) {
                                    plan.entries.forEach { entry ->
                                        if (entry.words.isNotEmpty()) {
                                            val leftDp = ((entry.startTimeMs / 1000f) * effectiveDpPerSec).dp
                                            val pillW = (((entry.durationMs / 1000f) * effectiveDpPerSec) - 2f)
                                                .coerceIn(22f, MAX_TIMELINE_CANVAS_DP)
                                                .dp
                                            val label = entry.words.joinToString(" ") { it.displayText }
                                            val activeSeg = currentTimeMs >= entry.startTimeMs && currentTimeMs < entry.endTimeMs

                                            Box(
                                                modifier = Modifier
                                                    .offset(x = leftDp)
                                                    .width(pillW)
                                                    .fillMaxHeight()
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(if (activeSeg) PinkAccent.copy(alpha = 0.30f) else TextTrackFill)
                                                    .border(
                                                        1.dp,
                                                        if (activeSeg) PinkAccent else TextTrackBorder,
                                                        RoundedCornerShape(6.dp)
                                                    )
                                                    .padding(horizontal = 5.dp),
                                                contentAlignment = Alignment.CenterStart
                                            ) {
                                                Text(
                                                    text = label,
                                                    color = TextPrimary,
                                                    fontSize = 10.sp,
                                                    fontWeight = if (activeSeg) FontWeight.Bold else FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(PanelAlt.copy(alpha = 0.65f))
                                            .border(1.dp, BorderDark, RoundedCornerShape(6.dp))
                                            .padding(horizontal = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null, tint = TextMuted, modifier = Modifier.size(12.dp))
                                        Text("Add text", color = TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                                    }
                                }
                            }

                            Spacer(Modifier.height(5.dp))

                            val hasVoice = state.voice.sourceUri != null
                            val hasAmbient = state.ambient.preset != AmbientPreset.NONE
                            Box(
                                modifier = Modifier
                                    .width(subTrackWidthDp)
                                    .height(subTrackHeight)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (hasVoice || hasAmbient) AudioTrackFill else PanelAlt.copy(alpha = 0.65f))
                                    .border(
                                        1.dp,
                                        if (hasVoice || hasAmbient) AudioTrackBorder else BorderDark,
                                        RoundedCornerShape(6.dp)
                                    )
                                    .clickable { onAudioTrackClick() },
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (hasVoice || hasAmbient) {
                                    // Viewport-culled audio waveform so 1-hour timelines draw only ~60 bars on screen
                                    Canvas(modifier = Modifier.fillMaxSize()) {
                                        val step = 7.dp.toPx().coerceAtLeast(4f)
                                        val startX = (floor((visibleLeftPx - 28f).coerceAtLeast(6f) / step) * step).coerceAtLeast(6f)
                                        val endX = min(size.width - 6f, visibleRightPx + 28f)
                                        val midY = size.height / 2f
                                        var x = startX
                                        while (x <= endX) {
                                            val idx = (x / step).toInt()
                                            val amp = (0.25f + 0.65f * abs(sin(idx * 0.72f + 0.5f))) * (size.height * 0.34f)
                                            drawLine(
                                                color = TealAudio.copy(alpha = 0.28f),
                                                start = Offset(x, midY - amp),
                                                end = Offset(x, midY + amp),
                                                strokeWidth = 2.dp.toPx()
                                            )
                                            x += step
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(Icons.Default.GraphicEq, contentDescription = null, tint = TealAudio, modifier = Modifier.size(13.dp))
                                        val audioLabel = buildString {
                                            if (hasVoice) append("Voice: ${state.voice.sourceDisplayName.take(16)}")
                                            if (hasVoice && hasAmbient) append("  +  ")
                                            if (hasAmbient) append(state.ambient.preset.label)
                                        }
                                        Text(
                                            text = audioLabel,
                                            color = TextPrimary,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Icon(Icons.Default.Add, contentDescription = null, tint = TextMuted, modifier = Modifier.size(12.dp))
                                        Text("Add Audio / Voice AI", color = TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .offset(x = playheadXdp)
                                .fillMaxHeight()
                                .width(2.dp)
                                .background(Color.White)
                        )
                        Box(
                            modifier = Modifier
                                .offset(x = playheadXdp - 3.dp)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VirtualizedTimelineTimeRuler(
    dpPerSec: Float,
    pxPerSec: Float,
    widthDp: Dp,
    heightDp: Dp,
    visibleLeftPx: Float,
    visibleRightPx: Float
) {
    val labelColorInt = TextMuted.toArgb()
    val textPaint = remember(labelColorInt) {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = labelColorInt
            textAlign = AndroidPaint.Align.LEFT
        }
    }

    Canvas(
        modifier = Modifier
            .width(widthDp)
            .height(heightDp)
    ) {
        val labelStepSec = pickAdaptiveTickStepSec(dpPerSec)
        val minorStepSec = max(0.5f, labelStepSec / 2f)
        val minorStepPx = minorStepSec * pxPerSec

        val cullLeft = (visibleLeftPx - 120f).coerceAtLeast(0f)
        val cullRight = min(size.width, visibleRightPx + 120f)

        textPaint.textSize = 9.sp.toPx()
        val labelBaselineY = 11.dp.toPx()
        val majorTopY = size.height - 6.dp.toPx()
        val minorTopY = size.height - 3.dp.toPx()
        val tickStroke = 1.dp.toPx()

        if (minorStepPx >= 4f) {
            val firstIdx = floor(cullLeft / minorStepPx).toInt().coerceAtLeast(0)
            val lastIdx = floor(cullRight / minorStepPx).toInt().coerceAtLeast(firstIdx)
            for (i in firstIdx..lastIdx) {
                val x = i * minorStepPx
                if (x > size.width + 1f) break
                val isMajor = i % 2 == 0
                drawLine(
                    color = if (isMajor) TextMuted.copy(alpha = 0.65f) else TextMuted.copy(alpha = 0.30f),
                    start = Offset(x, if (isMajor) majorTopY else minorTopY),
                    end = Offset(x, size.height),
                    strokeWidth = tickStroke
                )
            }
        }

        val labelStepPx = labelStepSec * pxPerSec
        if (labelStepPx >= 24f) {
            val firstLabelIdx = floor(cullLeft / labelStepPx).toInt().coerceAtLeast(0)
            val lastLabelIdx = floor(cullRight / labelStepPx).toInt().coerceAtLeast(firstLabelIdx)
            val native = drawContext.canvas.nativeCanvas
            val padX = 2.dp.toPx()
            for (k in firstLabelIdx..lastLabelIdx) {
                val sec = k * labelStepSec
                val x = sec * pxPerSec
                if (x > size.width - 20f) break
                native.drawText(formatTimelineClock(sec * 1000L), x + padX, labelBaselineY, textPaint)
            }
        }
    }
}

@Composable
private fun VideoFilmstripTile(
    entry: TimelineEntry,
    widthDp: Dp,
    heightDp: Dp,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    val thumb = entry.clip.thumbnail
    val repeatTiles = max(1, (widthDp.value / 48f).roundToInt()).coerceAtMost(14)

    Box(
        modifier = Modifier
            .width(widthDp)
            .height(heightDp)
            .clip(RoundedCornerShape(7.dp))
            .background(PanelAlt)
            .border(
                width = if (highlighted) 2.dp else 1.dp,
                color = if (highlighted) PinkAccent else BorderDark,
                shape = RoundedCornerShape(7.dp)
            )
            .clickable { onClick() }
    ) {
        if (thumb != null && !thumb.isRecycled) {
            Row(modifier = Modifier.fillMaxSize()) {
                repeat(repeatTiles) {
                    Image(
                        bitmap = thumb.asImageBitmap(),
                        contentDescription = entry.clip.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.horizontalGradient(listOf(PanelAlt, PurpleAccent.copy(alpha = 0.25f)))),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Movie, contentDescription = null, tint = TextMuted, modifier = Modifier.size(16.dp))
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp)
                .align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))))
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val speedSuffix = if (abs(entry.clip.speed - 1f) > 0.02f) " ${"%.2g".format(entry.clip.speed)}×" else ""
            Text(
                text = "#${entry.entryIndex + 1}$speedSuffix",
                color = if (highlighted) PinkAccent else Color.White,
                fontSize = 9.sp,
                fontWeight = FontWeight.ExtraBold
            )
            if (widthDp >= 52.dp) {
                Text(
                    text = formatTimelineClock(entry.durationMs),
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
