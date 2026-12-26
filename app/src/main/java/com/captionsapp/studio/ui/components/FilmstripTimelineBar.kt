package com.captionsapp.studio.ui.components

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
import kotlin.math.ceil
import kotlin.math.max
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

private fun formatTimelineClock(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "%02d:%02d".format(mins, secs)
}

private fun formatTimelinePrecise(ms: Long): String {
    val clamped = ms.coerceAtLeast(0L)
    val mins = clamped / 60_000L
    val secs = (clamped % 60_000L) / 1000L
    val tenths = (clamped % 1000L) / 100L
    return "%02d:%02d.%d".format(mins, secs, tenths)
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
    modifier: Modifier = Modifier,
    compactHeight: Boolean = false
) {
    val density = LocalDensity.current
    var dpPerSec by remember { mutableFloatStateOf(if (compactHeight) 74f else 92f) }
    val pxPerSec = with(density) { dpPerSec.dp.toPx() }.coerceAtLeast(1f)
    val scrollState = rememberScrollState()

    val totalDurationMs = plan.totalDurationMs.coerceAtLeast(0L)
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
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(PanelAlt)
                            .border(1.dp, BorderDark, RoundedCornerShape(5.dp))
                            .clickable { dpPerSec = (dpPerSec - 18f).coerceIn(44f, 168f) },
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
                            .clickable { dpPerSec = (dpPerSec + 18f).coerceIn(44f, 168f) },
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
                    ((totalDurationMs / 1000f) * dpPerSec).dp + 64.dp
                } else {
                    240.dp
                }
                val trackCanvasWidthDp: Dp = maxOf(viewportWidth - startPadDp * 2, naturalContentWidthDp)
                val playheadXdp: Dp = ((currentTimeMs / 1000f) * dpPerSec).dp

                LaunchedEffect(currentTimeMs, isPlaying, dpPerSec) {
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
                                TimelineTimeRuler(
                                    dpPerSec = dpPerSec,
                                    widthDp = trackCanvasWidthDp,
                                    heightDp = rulerHeight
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
                                        val blockWidthDp = ((entry.durationMs / 1000f) * dpPerSec).dp.coerceAtLeast(30.dp)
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
                                ((totalDurationMs / 1000f) * dpPerSec).dp.coerceAtLeast(180.dp)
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
                                        val leftDp = ((vSeg.startMs / 1000f) * dpPerSec).dp
                                        val durMs = max(140L, vSeg.endMs - vSeg.startMs)
                                        val pillW = ((durMs / 1000f) * dpPerSec).dp.coerceAtLeast(24.dp)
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
                                            val leftDp = ((entry.startTimeMs / 1000f) * dpPerSec).dp
                                            val pillW = (((entry.durationMs / 1000f) * dpPerSec).dp - 2.dp).coerceAtLeast(22.dp)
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
                                    Canvas(modifier = Modifier.fillMaxSize()) {
                                        val step = 7.dp.toPx()
                                        var x = 6f
                                        var idx = 0
                                        val midY = size.height / 2f
                                        while (x < size.width - 6f) {
                                            val amp = (0.25f + 0.65f * abs(sin(idx * 0.72f + 0.5f))) * (size.height * 0.34f)
                                            drawLine(
                                                color = TealAudio.copy(alpha = 0.28f),
                                                start = Offset(x, midY - amp),
                                                end = Offset(x, midY + amp),
                                                strokeWidth = 2.dp.toPx()
                                            )
                                            x += step
                                            idx += 1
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
private fun TimelineTimeRuler(
    dpPerSec: Float,
    widthDp: Dp,
    heightDp: Dp
) {
    val totalSeconds = max(3, ceil(widthDp.value / dpPerSec).toInt())
    val labelEverySec = if (dpPerSec < 62f) 2 else 1

    Box(
        modifier = Modifier
            .width(widthDp)
            .height(heightDp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val pxPerSec = size.width / max(0.1f, (widthDp.value / dpPerSec))
            val halfStep = pxPerSec * 0.5f
            var x = 0f
            var tickIdx = 0
            while (x <= size.width + 2f) {
                val isMajor = tickIdx % 2 == 0
                val topY = if (isMajor) size.height - 6.dp.toPx() else size.height - 3.dp.toPx()
                drawLine(
                    color = if (isMajor) TextMuted.copy(alpha = 0.65f) else TextMuted.copy(alpha = 0.30f),
                    start = Offset(x, topY),
                    end = Offset(x, size.height),
                    strokeWidth = 1.dp.toPx()
                )
                x += halfStep
                tickIdx += 1
            }
        }

        for (sec in 0..totalSeconds step labelEverySec) {
            val xDp = (sec * dpPerSec).dp
            if (xDp <= widthDp - 24.dp) {
                Text(
                    text = formatTimelineClock(sec * 1000L),
                    color = TextMuted,
                    fontSize = 9.sp,
                    modifier = Modifier.offset(x = xDp + 2.dp, y = 2.dp)
                )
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
    val repeatTiles = max(1, (widthDp.value / 42f).roundToInt()).coerceAtMost(12)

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
            Text(
                text = "#${entry.entryIndex + 1}",
                color = if (highlighted) PinkAccent else Color.White,
                fontSize = 9.sp,
                fontWeight = FontWeight.ExtraBold
            )
            if (widthDp >= 48.dp) {
                Text(
                    text = "${"%.1f".format(entry.durationMs / 1000f)}s",
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 8.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
