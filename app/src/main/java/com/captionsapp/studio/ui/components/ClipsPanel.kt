package com.captionsapp.studio.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.captionsapp.studio.model.CaptionSegment
import com.captionsapp.studio.model.EditorUiState
import com.captionsapp.studio.model.VideoClip
import com.captionsapp.studio.model.effectiveTrim
import com.captionsapp.studio.ui.theme.BgDark
import com.captionsapp.studio.ui.theme.BorderDark
import com.captionsapp.studio.ui.theme.DangerRed
import com.captionsapp.studio.ui.theme.PanelAlt
import com.captionsapp.studio.ui.theme.PanelDark
import com.captionsapp.studio.ui.theme.PinkAccent
import com.captionsapp.studio.ui.theme.TextMuted
import com.captionsapp.studio.ui.theme.TextPrimary
import com.captionsapp.studio.viewmodel.EditorViewModel
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClipsPanel(
    state: EditorUiState,
    segments: List<CaptionSegment>,
    activeClipId: String?,
    viewModel: EditorViewModel,
    onPickVideos: () -> Unit,
    modifier: Modifier = Modifier
) {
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
                    text = "1. VIDEO CLIPS",
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BadgePill("${state.clips.size} clips")
                    if (state.clips.isNotEmpty()) {
                        CompactGhostButton("Clear", onClick = { viewModel.clearAllClips() })
                    }
                }
            }

            // Import Button
            Button(
                onClick = onPickVideos,
                enabled = !state.isImporting,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = PinkAccent.copy(alpha = 0.16f),
                    contentColor = PinkAccent
                ),
                border = BorderStroke(1.dp, PinkAccent.copy(alpha = 0.5f)),
                contentPadding = PaddingValues(vertical = 10.dp, horizontal = 12.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (state.isImporting) state.importStatus else "Add Video Clips (60+ supported)",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            // Global Auto-Trim Card
            Surface(
                color = PanelAlt,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, BorderDark)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = state.globalTrimEnabled,
                                onCheckedChange = { viewModel.setGlobalTrimEnabled(it) },
                                colors = CheckboxDefaults.colors(checkedColor = PinkAccent),
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Auto-Trim All", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            SmallStepButton("-") { viewModel.setGlobalTrimMs(state.globalTrimMs - 100L) }
                            Text(
                                text = "${"%.1f".format(state.globalTrimMs / 1000f)}s",
                                color = PinkAccent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            SmallStepButton("+") { viewModel.setGlobalTrimMs(state.globalTrimMs + 100L) }
                        }
                    }

                    Slider(
                        value = (state.globalTrimMs / 1000f).coerceIn(0.2f, 5.0f),
                        onValueChange = { viewModel.setGlobalTrimMs((it * 10f).roundToLong() * 100L) },
                        valueRange = 0.2f..5.0f,
                        colors = SliderDefaults.colors(thumbColor = PinkAccent, activeTrackColor = PinkAccent),
                        modifier = Modifier.height(26.dp)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = state.loopClipsToCaptions,
                                onCheckedChange = { viewModel.setLoopClipsToCaptions(it) },
                                colors = CheckboxDefaults.colors(checkedColor = PinkAccent),
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Auto-loop to captions", color = TextMuted, fontSize = 11.sp)
                        }
                        CompactGhostButton("Reset Trims") { viewModel.resetAllClipsToGlobalTrim() }
                    }
                }
            }

            // Bulk Duplication & Trim Spread Bar
            if (state.clips.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CompactSecondaryButton("Dup All (×2)") { viewModel.duplicateAllClips() }
                    val canFill = segments.size > state.clips.size
                    CompactSecondaryButton(
                        text = if (canFill) "Fill to ${segments.size}" else "Matches Captions",
                        enabled = canFill
                    ) { viewModel.fillClipsToMatchCaptions() }
                    CompactGhostButton("Spread Trims") { viewModel.spreadDuplicateTrims() }
                    CompactGhostButton("Shuffle") { viewModel.shuffleClipsNoAdjacent() }
                }
            }

            // Clips List
            if (state.clips.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(BgDark)
                        .border(1.dp, BorderDark, RoundedCornerShape(10.dp))
                        .padding(18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Movie, contentDescription = null, tint = TextMuted, modifier = Modifier.size(32.dp))
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Tap 'Add Video Clips' above to import clips straight from your device storage.",
                            color = TextMuted,
                            fontSize = 12.sp
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(state.clips, key = { _, clip -> clip.id }) { idx, clip ->
                        val assignedText = remember(segments, state.loopClipsToCaptions, state.clips.size, idx) {
                            buildAssignedCaptionPreview(segments, state.loopClipsToCaptions, state.clips.size, idx)
                        }
                        ClipCardItem(
                            index = idx,
                            totalClips = state.clips.size,
                            clip = clip,
                            assignedCaption = assignedText,
                            isActive = clip.id == activeClipId,
                            globalTrimEnabled = state.globalTrimEnabled,
                            globalTrimMs = state.globalTrimMs,
                            onJump = { viewModel.jumpToClipIndex(idx) },
                            onMoveUp = { viewModel.moveClip(idx, -1) },
                            onMoveDown = { viewModel.moveClip(idx, 1) },
                            onDup1 = { viewModel.duplicateClip(idx, 1) },
                            onDup5 = { viewModel.duplicateClip(idx, 5) },
                            onRemove = { viewModel.removeClip(clip.id) },
                            onTrimStartChange = { newMs -> viewModel.updateClipTrimStart(clip.id, newMs) },
                            onTrimDurationChange = { newDur -> viewModel.updateClipTrimDuration(clip.id, newDur) }
                        )
                    }
                }
            }
        }
    }
}

private fun buildAssignedCaptionPreview(
    segments: List<CaptionSegment>,
    loopClips: Boolean,
    clipCount: Int,
    clipIndex: Int
): String {
    if (segments.isEmpty() || clipCount <= 0) return "(no caption)"
    val matches = mutableListOf<String>()
    if (loopClips) {
        segments.forEachIndexed { segIdx, seg ->
            if (segIdx % clipCount == clipIndex) {
                matches.add(seg.words.joinToString(" ") { it.displayText })
            }
        }
    } else {
        segments.getOrNull(clipIndex)?.let { seg ->
            matches.add(seg.words.joinToString(" ") { it.displayText })
        }
    }
    return if (matches.isEmpty()) "(no caption)" else matches.joinToString(" • ")
}

@Composable
private fun ClipCardItem(
    index: Int,
    totalClips: Int,
    clip: VideoClip,
    assignedCaption: String,
    isActive: Boolean,
    globalTrimEnabled: Boolean,
    globalTrimMs: Long,
    onJump: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDup1: () -> Unit,
    onDup5: () -> Unit,
    onRemove: () -> Unit,
    onTrimStartChange: (Long) -> Unit,
    onTrimDurationChange: (Long) -> Unit
) {
    val trim = effectiveTrim(clip, globalTrimEnabled, globalTrimMs)

    Surface(
        color = PanelAlt,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (isActive) PinkAccent else BorderDark)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(9.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Thumbnail
                Box(
                    modifier = Modifier
                        .size(width = 42.dp, height = 54.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(BgDark)
                        .border(1.dp, BorderDark, RoundedCornerShape(6.dp))
                        .clickable { onJump() },
                    contentAlignment = Alignment.Center
                ) {
                    if (clip.thumbnail != null && !clip.thumbnail.isRecycled) {
                        Image(
                            bitmap = clip.thumbnail.asImageBitmap(),
                            contentDescription = clip.displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(Icons.Default.Movie, contentDescription = null, tint = TextMuted, modifier = Modifier.size(18.dp))
                    }
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "${index + 1}. ${clip.displayName}",
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(PinkAccent.copy(alpha = 0.14f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = assignedCaption,
                                color = PinkAccent,
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Action buttons row
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        MiniIconAction(Icons.Default.ArrowUpward, enabled = index > 0, onClick = onMoveUp)
                        MiniIconAction(Icons.Default.ArrowDownward, enabled = index < totalClips - 1, onClick = onMoveDown)
                        MiniIconAction(Icons.Default.ContentCopy, tint = PinkAccent, onClick = onDup1)
                        SmallStepButton("+5", tint = PinkAccent, onClick = onDup5)
                        MiniIconAction(Icons.Default.Close, tint = DangerRed, onClick = onRemove)
                    }
                }
            }

            // Draggable Trim Window Slider
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Window: ${"%.2f".format(trim.trimStartMs / 1000f)}s – ${"%.2f".format((trim.trimStartMs + trim.trimDurationMs) / 1000f)}s",
                    color = TextMuted,
                    fontSize = 10.sp
                )
                Text(
                    text = "${clip.width}×${clip.height} • ${"%.1f".format(clip.durationMs / 1000f)}s",
                    color = TextMuted,
                    fontSize = 10.sp
                )
            }

            TrimWindowBar(
                clipDurationMs = clip.durationMs,
                trimStartMs = trim.trimStartMs,
                trimDurationMs = trim.trimDurationMs,
                maxStartMs = trim.maxStartMs,
                onTrimStartChange = onTrimStartChange
            )

            // Individual clip length adjustment when Auto-Trim All is OFF
            if (!globalTrimEnabled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Clip length", color = TextMuted, fontSize = 11.sp)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        SmallStepButton("-") { onTrimDurationChange(trim.trimDurationMs - 100L) }
                        Text("${"%.1f".format(trim.trimDurationMs / 1000f)}s", color = TextPrimary, fontSize = 11.sp)
                        SmallStepButton("+") { onTrimDurationChange(trim.trimDurationMs + 100L) }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrimWindowBar(
    clipDurationMs: Long,
    trimStartMs: Long,
    trimDurationMs: Long,
    maxStartMs: Long,
    onTrimStartChange: (Long) -> Unit
) {
    var widthPx by remember { mutableFloatStateOf(1f) }
    var dragAccumStartMs by remember(trimStartMs) { mutableFloatStateOf(trimStartMs.toFloat()) }

    val safeDur = max(200L, clipDurationMs).toFloat()
    val leftFrac = (trimStartMs / safeDur).coerceIn(0f, 1f)
    val widthFrac = (trimDurationMs / safeDur).coerceIn(0.06f, 1f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(26.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(BgDark)
            .border(1.dp, BorderDark, RoundedCornerShape(7.dp))
            .onSizeChanged { widthPx = max(1, it.width).toFloat() }
            .pointerInput(clipDurationMs, trimDurationMs, maxStartMs) {
                detectTapGestures { offset ->
                    val selW = widthFrac * widthPx
                    val desiredLeft = (offset.x - selW / 2f).coerceIn(0f, max(0f, widthPx - selW))
                    val newStart = ((desiredLeft / widthPx) * safeDur).roundToLong().coerceIn(0L, maxStartMs)
                    onTrimStartChange(newStart)
                }
            }
            .pointerInput(clipDurationMs, trimDurationMs, maxStartMs) {
                detectHorizontalDragGestures(
                    onDragStart = {
                        dragAccumStartMs = trimStartMs.toFloat()
                    },
                    onHorizontalDrag = { _, dragAmount ->
                        val deltaMs = (dragAmount / widthPx) * safeDur
                        dragAccumStartMs = (dragAccumStartMs + deltaMs).coerceIn(0f, maxStartMs.toFloat())
                        onTrimStartChange(dragAccumStartMs.roundToLong())
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val selW = max(24f, min(size.width, widthFrac * size.width))
            val selLeft = min(size.width - selW, leftFrac * size.width).coerceAtLeast(0f)
            val corner = CornerRadius(6.dp.toPx(), 6.dp.toPx())

            drawRoundRect(
                color = PinkAccent.copy(alpha = 0.28f),
                topLeft = Offset(selLeft, 2f),
                size = Size(selW, size.height - 4f),
                cornerRadius = corner
            )
            drawRoundRect(
                color = PinkAccent,
                topLeft = Offset(selLeft, 2f),
                size = Size(selW, size.height - 4f),
                cornerRadius = corner,
                style = Stroke(width = 2.dp.toPx())
            )
            // Center grip ticks
            val midX = selLeft + selW / 2f
            val tickTop = size.height * 0.3f
            val tickBottom = size.height * 0.7f
            drawLine(Color.White.copy(alpha = 0.75f), Offset(midX - 4f, tickTop), Offset(midX - 4f, tickBottom), 2f)
            drawLine(Color.White.copy(alpha = 0.75f), Offset(midX + 4f, tickTop), Offset(midX + 4f, tickBottom), 2f)
        }
    }
}

@Composable
fun BadgePill(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(PanelAlt)
            .border(1.dp, BorderDark, RoundedCornerShape(999.dp))
            .padding(horizontal = 9.dp, vertical = 3.dp)
    ) {
        Text(text = text, color = TextMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun MiniIconAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean = true,
    tint: Color = TextMuted,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(BgDark)
            .border(1.dp, BorderDark, RoundedCornerShape(6.dp))
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) tint else TextMuted.copy(alpha = 0.3f),
            modifier = Modifier.size(14.dp)
        )
    }
}

@Composable
private fun SmallStepButton(
    label: String,
    tint: Color = TextPrimary,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .height(24.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(BgDark)
            .border(1.dp, BorderDark, RoundedCornerShape(6.dp))
            .clickable { onClick() }
            .padding(horizontal = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = label, color = tint, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun CompactSecondaryButton(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(7.dp),
        border = BorderStroke(1.dp, BorderDark),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = PanelAlt,
            contentColor = TextPrimary
        ),
        contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
        modifier = Modifier.height(28.dp)
    ) {
        Text(text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun CompactGhostButton(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(7.dp),
        border = BorderStroke(1.dp, BorderDark),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = Color.Transparent,
            contentColor = TextMuted
        ),
        contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
        modifier = Modifier.height(28.dp)
    ) {
        Text(text, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}
