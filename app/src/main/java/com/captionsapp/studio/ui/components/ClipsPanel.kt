package com.captionsapp.studio.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.captionsapp.studio.model.CaptionSegment
import com.captionsapp.studio.model.EditorUiState
import com.captionsapp.studio.model.VideoClip
import com.captionsapp.studio.model.effectiveTrim
import com.captionsapp.studio.model.hasMatchingNormalizedSlice
import com.captionsapp.studio.model.isEligibleForAutoSlice
import com.captionsapp.studio.ui.theme.BgDark
import com.captionsapp.studio.ui.theme.BorderDark
import com.captionsapp.studio.ui.theme.DangerRed
import com.captionsapp.studio.ui.theme.PanelAlt
import com.captionsapp.studio.ui.theme.PanelDark
import com.captionsapp.studio.ui.theme.PinkAccent
import com.captionsapp.studio.ui.theme.TextMuted
import com.captionsapp.studio.ui.theme.TextPrimary
import com.captionsapp.studio.viewmodel.EditorViewModel
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

private val WarnAmber = Color(0xFFFFB347)
private val MintOk = Color(0xFF7FFFD4)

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
    val lazyListState = rememberLazyListState()
    var draggedClipId by remember { mutableStateOf<String?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var moveDialogFromIdx by remember { mutableStateOf<Int?>(null) }
    var inspectClipId by remember { mutableStateOf<String?>(null) }
    var editClipId by remember { mutableStateOf<String?>(null) }
    val latestClips by rememberUpdatedState(state.clips)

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

            // Global Auto-Trim + Dynamic Trim-Slice Auto-Smooth Card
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
                        if (state.globalTrimEnabled) {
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
                        } else {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(MintOk.copy(alpha = 0.14f))
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text("Normal Mode (Full)", color = MintOk, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    if (state.globalTrimEnabled) {
                        Slider(
                            value = (state.globalTrimMs / 1000f).coerceIn(0.2f, 5.0f),
                            onValueChange = { viewModel.setGlobalTrimMs((it * 10f).roundToLong() * 100L) },
                            valueRange = 0.2f..5.0f,
                            colors = SliderDefaults.colors(thumbColor = PinkAccent, activeTrackColor = PinkAccent),
                            modifier = Modifier.height(26.dp)
                        )
                    } else {
                        Text(
                            text = "Entire videos load & play at full length (untrimmed).",
                            color = TextMuted,
                            fontSize = 10.sp
                        )
                    }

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
                        CompactGhostButton(if (state.globalTrimEnabled) "Reset Trims" else "Full All") {
                            viewModel.resetAllClipsToGlobalTrim()
                        }
                    }

                    // Dynamic Trim-Slice Optimizer toggle + live status pill
                    val sliceEligible = state.clips.filter { isEligibleForAutoSlice(it, state) }
                    val allSmooth = sliceEligible.isNotEmpty() && sliceEligible.all { hasMatchingNormalizedSlice(it, state) }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = state.autoOptimizeClips,
                                onCheckedChange = { viewModel.setAutoOptimizeClips(it) },
                                colors = CheckboxDefaults.colors(checkedColor = PinkAccent),
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Auto-smooth slices (bg)", color = TextMuted, fontSize = 11.sp)
                        }

                        when {
                            state.backgroundOptimizeStatus.isNotBlank() -> {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(PinkAccent.copy(alpha = 0.16f))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = state.backgroundOptimizeStatus,
                                        color = PinkAccent,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                            allSmooth -> {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(MintOk.copy(alpha = 0.14f))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "All slices ✓",
                                        color = MintOk,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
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
                    state = lazyListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(state.clips, key = { _, clip -> clip.id }) { idx, clip ->
                        val assignedText = remember(segments, state.loopClipsToCaptions, state.clips.size, idx) {
                            buildAssignedCaptionPreview(segments, state.loopClipsToCaptions, state.clips.size, idx)
                        }
                        val isDragging = draggedClipId == clip.id
                        val hasSlice = hasMatchingNormalizedSlice(clip, state)

                        ClipCardItem(
                            index = idx,
                            totalClips = state.clips.size,
                            clip = clip,
                            assignedCaption = assignedText,
                            isActive = clip.id == activeClipId,
                            hasMatchingSlice = hasSlice,
                            isDragging = isDragging,
                            dragTranslationY = if (isDragging) dragOffsetY else 0f,
                            globalTrimEnabled = state.globalTrimEnabled,
                            globalTrimMs = state.globalTrimMs,
                            onJump = { viewModel.jumpToClipIndex(idx) },
                            onOpenMoveDialog = { moveDialogFromIdx = idx },
                            onOpenEditDialog = { editClipId = clip.id },
                            onOpenInspectDialog = { inspectClipId = clip.id },
                            onMoveUp = { viewModel.moveClip(idx, -1) },
                            onMoveDown = { viewModel.moveClip(idx, 1) },
                            onDup1 = { viewModel.duplicateClip(idx, 1) },
                            onDup5 = { viewModel.duplicateClip(idx, 5) },
                            onRemove = { viewModel.removeClip(clip.id) },
                            onTrimStartChange = { newMs -> viewModel.updateClipTrimStart(clip.id, newMs) },
                            onCustomDurationChange = { newDur -> viewModel.updateClipCustomDuration(clip.id, newDur) },
                            onResetCustomDuration = { viewModel.clearClipCustomDuration(clip.id) },
                            onDragStart = {
                                draggedClipId = clip.id
                                dragOffsetY = 0f
                            },
                            onDragDeltaY = { deltaY ->
                                dragOffsetY += deltaY
                                val currentIdx = latestClips.indexOfFirst { it.id == clip.id }
                                if (currentIdx >= 0) {
                                    val visibleItems = lazyListState.layoutInfo.visibleItemsInfo
                                    val draggedInfo = visibleItems.firstOrNull { it.key == clip.id }
                                    val itemH = (draggedInfo?.size ?: 180).toFloat()
                                    val threshold = itemH * 0.55f

                                    if (dragOffsetY > threshold && currentIdx < latestClips.lastIndex) {
                                        viewModel.reorderClip(currentIdx, currentIdx + 1)
                                        dragOffsetY -= itemH
                                    } else if (dragOffsetY < -threshold && currentIdx > 0) {
                                        viewModel.reorderClip(currentIdx, currentIdx - 1)
                                        dragOffsetY += itemH
                                    }
                                }
                            },
                            onDragEnd = {
                                draggedClipId = null
                                dragOffsetY = 0f
                            }
                        )
                    }
                }
            }
        }
    }

    val moveIdx = moveDialogFromIdx
    if (moveIdx != null && moveIdx in state.clips.indices) {
        MoveClipPositionDialog(
            clipName = state.clips[moveIdx].displayName,
            currentIndex = moveIdx,
            totalClips = state.clips.size,
            onDismiss = { moveDialogFromIdx = null },
            onMoveTo = { targetIdx ->
                viewModel.reorderClip(moveIdx, targetIdx)
                moveDialogFromIdx = null
            }
        )
    }

    val inspectedClip = inspectClipId?.let { id -> state.clips.firstOrNull { it.id == id } }
    if (inspectedClip != null) {
        ClipInspectFixDialog(
            clip = inspectedClip,
            hasMatchingSlice = hasMatchingNormalizedSlice(inspectedClip, state),
            isNormalizing = state.normalizingClipId == inspectedClip.id,
            normalizeProgress = state.normalizingProgress,
            onNudgeStart = {
                viewModel.updateClipTrimStart(inspectedClip.id, inspectedClip.trimStartMs + 300L)
            },
            onNormalize = { viewModel.normalizeClip(inspectedClip.id) },
            onDismiss = {
                if (state.normalizingClipId == null) inspectClipId = null
            }
        )
    }

    val editingClip = editClipId?.let { id -> state.clips.firstOrNull { it.id == id } }
    if (editingClip != null) {
        ClipEditStudioDialog(
            clip = editingClip,
            onSpeedChange = { viewModel.setClipSpeed(editingClip.id, it) },
            onRotate90 = { viewModel.rotateClip90(editingClip.id) },
            onRotationChange = { viewModel.setClipRotation(editingClip.id, it) },
            onToggleFlipH = { viewModel.toggleClipFlipH(editingClip.id) },
            onToggleFlipV = { viewModel.toggleClipFlipV(editingClip.id) },
            onApplyCropPreset = { ratio -> viewModel.applyClipCropPreset(editingClip.id, ratio) },
            onCropEdgesChange = { l, t, r, b -> viewModel.setClipCrop(editingClip.id, l, t, r, b) },
            onVolumeChange = { viewModel.setClipVolume(editingClip.id, it) },
            onResetAll = { viewModel.resetClipTransforms(editingClip.id) },
            onDismiss = { editClipId = null }
        )
    }
}

@Composable
private fun ClipInspectFixDialog(
    clip: VideoClip,
    hasMatchingSlice: Boolean,
    isNormalizing: Boolean,
    normalizeProgress: Float,
    onNudgeStart: () -> Unit,
    onNormalize: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PanelDark,
        title = {
            Text(
                text = "Clip Info & Trim Slice",
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = clip.displayName,
                    color = PinkAccent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Codec: ${clip.codecLabel.ifBlank { "Unknown" }} • ${clip.width}×${clip.height} • Usable: ${"%.2f".format(clip.durationMs / 1000f)}s",
                    color = TextMuted,
                    fontSize = 12.sp
                )
                Text(
                    text = "Current Start: ${"%.2f".format(clip.trimStartMs / 1000f)}s",
                    color = TextMuted,
                    fontSize = 12.sp
                )

                if (clip.autoSkipNote != null) {
                    Text(
                        text = clip.autoSkipNote,
                        color = MintOk,
                        fontSize = 11.sp
                    )
                }

                if (clip.diagnosticNote != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(WarnAmber.copy(alpha = 0.14f))
                            .border(1.dp, WarnAmber.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                            .padding(8.dp)
                    ) {
                        Text(
                            text = "Detected: ${clip.diagnosticNote}",
                            color = WarnAmber,
                            fontSize = 11.sp
                        )
                    }
                } else if (hasMatchingSlice) {
                    Text(
                        text = "Active trim slice is smoothed to clean 30fps H.264 (instant I-frame at 0.00s).",
                        color = MintOk,
                        fontSize = 11.sp
                    )
                }

                Text(
                    text = "Tap Smooth Slice Now to immediately encode just the active trim window (~0.2s) to clean 30fps H.264.",
                    color = TextMuted,
                    fontSize = 11.sp
                )

                if (isNormalizing) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Smoothing slice (${(normalizeProgress * 100).toInt()}%)…",
                            color = PinkAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        LinearProgressIndicator(
                            progress = { normalizeProgress.coerceIn(0f, 1f) },
                            color = PinkAccent,
                            trackColor = BgDark,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp))
                        )
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CompactSecondaryButton("Skip +0.3s Intro", onClick = onNudgeStart)
                    }
                }
            }
        },
        dismissButton = {
            if (!isNormalizing) {
                TextButton(onClick = onDismiss) { Text("Close", color = TextMuted) }
            }
        },
        confirmButton = {
            Button(
                onClick = onNormalize,
                enabled = !isNormalizing,
                colors = ButtonDefaults.buttonColors(containerColor = PinkAccent, contentColor = Color(0xFF130B12))
            ) {
                Text(if (isNormalizing) "Slicing…" else "Smooth Slice Now", fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun MoveClipPositionDialog(
    clipName: String,
    currentIndex: Int,
    totalClips: Int,
    onDismiss: () -> Unit,
    onMoveTo: (Int) -> Unit
) {
    var selectedPos by remember(currentIndex) { mutableIntStateOf(currentIndex + 1) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PanelDark,
        title = { Text("Reorder Clip", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = clipName,
                    color = TextMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Move to position:", color = TextPrimary, fontSize = 13.sp)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SmallStepButton("-") { selectedPos = max(1, selectedPos - 1) }
                        Text("#$selectedPos", color = PinkAccent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        SmallStepButton("+") { selectedPos = min(totalClips, selectedPos + 1) }
                    }
                }
                if (totalClips > 1) {
                    Slider(
                        value = selectedPos.toFloat(),
                        onValueChange = { selectedPos = it.toInt().coerceIn(1, totalClips) },
                        valueRange = 1f..totalClips.toFloat(),
                        colors = SliderDefaults.colors(thumbColor = PinkAccent, activeTrackColor = PinkAccent)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompactSecondaryButton("Move to Top (#1)") { onMoveTo(0) }
                    CompactSecondaryButton("Move to Bottom (#$totalClips)") { onMoveTo(totalClips - 1) }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = TextMuted) }
        },
        confirmButton = {
            Button(
                onClick = { onMoveTo((selectedPos - 1).coerceIn(0, totalClips - 1)) },
                colors = ButtonDefaults.buttonColors(containerColor = PinkAccent, contentColor = Color(0xFF130B12))
            ) {
                Text("Move", fontWeight = FontWeight.Bold)
            }
        }
    )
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
    hasMatchingSlice: Boolean,
    isDragging: Boolean,
    dragTranslationY: Float,
    globalTrimEnabled: Boolean,
    globalTrimMs: Long,
    onJump: () -> Unit,
    onOpenMoveDialog: () -> Unit,
    onOpenEditDialog: () -> Unit,
    onOpenInspectDialog: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDup1: () -> Unit,
    onDup5: () -> Unit,
    onRemove: () -> Unit,
    onTrimStartChange: (Long) -> Unit,
    onCustomDurationChange: (Long) -> Unit,
    onResetCustomDuration: () -> Unit,
    onDragStart: () -> Unit,
    onDragDeltaY: (Float) -> Unit,
    onDragEnd: () -> Unit
) {
    val trim = effectiveTrim(clip, globalTrimEnabled, globalTrimMs)
    val hasCustomFraming = abs(clip.zoom - 1f) > 0.02f || abs(clip.panX) > 0.01f || abs(clip.panY) > 0.01f
    val hasDiag = clip.diagnosticNote != null && !hasMatchingSlice

    Surface(
        modifier = Modifier
            .zIndex(if (isDragging) 10f else 0f)
            .graphicsLayer {
                translationY = dragTranslationY
                shadowElevation = if (isDragging) 14f else 0f
                scaleX = if (isDragging) 1.02f else 1f
                scaleY = if (isDragging) 1.02f else 1f
            },
        color = if (isDragging) Color(0xFF282838) else PanelAlt,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            width = if (isDragging) 1.5.dp else 1.dp,
            color = when {
                isDragging -> PinkAccent
                isActive -> PinkAccent
                hasDiag -> WarnAmber.copy(alpha = 0.6f)
                else -> BorderDark
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(9.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 22.dp, height = 50.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(if (isDragging) PinkAccent.copy(alpha = 0.2f) else BgDark)
                        .pointerInput(clip.id) {
                            detectDragGestures(
                                onDragStart = { onDragStart() },
                                onDragEnd = { onDragEnd() },
                                onDragCancel = { onDragEnd() },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    onDragDeltaY(dragAmount.y)
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.DragHandle,
                        contentDescription = "Drag to reorder",
                        tint = if (isDragging) PinkAccent else TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(width = 40.dp, height = 52.dp)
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(BgDark)
                                .border(1.dp, BorderDark, RoundedCornerShape(4.dp))
                                .clickable { onOpenMoveDialog() }
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = "#${index + 1}",
                                color = PinkAccent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = clip.displayName,
                            color = TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }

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
                        val statusTag = if (hasMatchingSlice) "Slice ✓" else clip.codecLabel
                        if (statusTag.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(BgDark)
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = statusTag,
                                    color = if (hasMatchingSlice) MintOk else TextMuted,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        if (hasCustomFraming) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color(0xFF9B6BFF).copy(alpha = 0.22f))
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "${"%.1f".format(clip.zoom)}×",
                                    color = Color(0xFFD6C2FF),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        if (abs(clip.speed - 1f) > 0.02f) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(PinkAccent.copy(alpha = 0.22f))
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "${"%.2g".format(clip.speed)}× spd",
                                    color = PinkAccent,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        if (abs(clip.rotationDeg) > 0.5f || clip.flipH || clip.flipV ||
                            clip.cropLeft > 0.01f || clip.cropTop > 0.01f || clip.cropRight > 0.01f || clip.cropBottom > 0.01f
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color(0xFF47E8FF).copy(alpha = 0.16f))
                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "Edited",
                                    color = Color(0xFF8FF3FF),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        MiniIconAction(Icons.Default.ArrowUpward, enabled = index > 0, onClick = onMoveUp)
                        MiniIconAction(Icons.Default.ArrowDownward, enabled = index < totalClips - 1, onClick = onMoveDown)
                        MiniIconAction(Icons.Default.Tune, tint = Color(0xFF8FF3FF), onClick = onOpenEditDialog)
                        MiniIconAction(Icons.Default.ContentCopy, tint = PinkAccent, onClick = onDup1)
                        SmallStepButton("+5", tint = PinkAccent, onClick = onDup5)
                        MiniIconAction(
                            icon = if (hasDiag) Icons.Default.Warning else Icons.Default.Build,
                            tint = if (hasDiag) WarnAmber else TextMuted,
                            onClick = onOpenInspectDialog
                        )
                        MiniIconAction(Icons.Default.Close, tint = DangerRed, onClick = onRemove)
                    }
                }
            }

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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text("Length", color = TextMuted, fontSize = 11.sp)
                    if (trim.isCustomLength) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(PinkAccent.copy(alpha = 0.18f))
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text("Custom", color = PinkAccent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SmallStepButton("-0.5") { onCustomDurationChange(trim.trimDurationMs - 500L) }
                    SmallStepButton("-") { onCustomDurationChange(trim.trimDurationMs - 100L) }
                    Text(
                        text = "${"%.1f".format(trim.trimDurationMs / 1000f)}s",
                        color = if (trim.isCustomLength) PinkAccent else TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    SmallStepButton("+") { onCustomDurationChange(trim.trimDurationMs + 100L) }
                    SmallStepButton("+0.5") { onCustomDurationChange(trim.trimDurationMs + 500L) }
                    if (trim.isCustomLength) {
                        MiniIconAction(Icons.Default.Refresh, tint = TextMuted, onClick = onResetCustomDuration)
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
            .height(22.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(BgDark)
            .border(1.dp, BorderDark, RoundedCornerShape(5.dp))
            .clickable { onClick() }
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = label, color = tint, fontSize = 10.sp, fontWeight = FontWeight.Bold)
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


@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ClipEditStudioDialog(
    clip: VideoClip,
    onSpeedChange: (Float) -> Unit,
    onRotate90: () -> Unit,
    onRotationChange: (Float) -> Unit,
    onToggleFlipH: () -> Unit,
    onToggleFlipV: () -> Unit,
    onApplyCropPreset: (Float?) -> Unit,
    onCropEdgesChange: (Float, Float, Float, Float) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onResetAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val speedPresets = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 4f)
    val cropPresets = listOf(
        "Original" to null,
        "1:1" to 1f,
        "9:16" to (9f / 16f),
        "16:9" to (16f / 9f),
        "4:5" to (4f / 5f)
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PanelDark,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Edit Clip",
                    color = TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                TextButton(onClick = onResetAll) {
                    Text("Reset All", color = PinkAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = clip.displayName,
                    color = TextMuted,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                // Speed Section
                Text("Speed (${"%.2f".format(clip.speed)}×)", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    speedPresets.forEach { spd ->
                        val active = abs(clip.speed - spd) < 0.03f
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(if (active) PinkAccent.copy(alpha = 0.22f) else BgDark)
                                .border(1.dp, if (active) PinkAccent else BorderDark, RoundedCornerShape(7.dp))
                                .clickable { onSpeedChange(spd) }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "${"%.2g".format(spd)}×",
                                color = if (active) PinkAccent else TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
                Slider(
                    value = clip.speed,
                    onValueChange = onSpeedChange,
                    valueRange = 0.25f..8.0f,
                    colors = SliderDefaults.colors(thumbColor = PinkAccent, activeTrackColor = PinkAccent)
                )

                // Rotate & Flip Section
                Text("Rotate & Flip (${clip.rotationDeg.roundToInt()}°)", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(BgDark)
                            .border(1.dp, BorderDark, RoundedCornerShape(8.dp))
                            .clickable { onRotate90() }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Rotate 90°", color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (clip.flipH) PinkAccent.copy(alpha = 0.22f) else BgDark)
                            .border(1.dp, if (clip.flipH) PinkAccent else BorderDark, RoundedCornerShape(8.dp))
                            .clickable { onToggleFlipH() }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Flip H", color = if (clip.flipH) PinkAccent else TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (clip.flipV) PinkAccent.copy(alpha = 0.22f) else BgDark)
                            .border(1.dp, if (clip.flipV) PinkAccent else BorderDark, RoundedCornerShape(8.dp))
                            .clickable { onToggleFlipV() }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Flip V", color = if (clip.flipV) PinkAccent else TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Slider(
                    value = clip.rotationDeg,
                    onValueChange = onRotationChange,
                    valueRange = -180f..180f,
                    colors = SliderDefaults.colors(thumbColor = PinkAccent, activeTrackColor = PinkAccent)
                )

                // Crop Presets & Edges
                Text("Crop Frame", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    cropPresets.forEach { (label, ratio) ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(BgDark)
                                .border(1.dp, BorderDark, RoundedCornerShape(7.dp))
                                .clickable { onApplyCropPreset(ratio) }
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Text(label, color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
                Text("Left ${(clip.cropLeft * 100).roundToInt()}%  •  Right ${(clip.cropRight * 100).roundToInt()}%", color = TextMuted, fontSize = 10.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Slider(
                        value = clip.cropLeft,
                        onValueChange = { onCropEdgesChange(it, clip.cropTop, clip.cropRight, clip.cropBottom) },
                        valueRange = 0f..0.45f,
                        colors = SliderDefaults.colors(thumbColor = PinkAccent, activeTrackColor = PinkAccent),
                        modifier = Modifier.weight(1f)
                    )
                    Slider(
                        value = clip.cropRight,
                        onValueChange = { onCropEdgesChange(clip.cropLeft, clip.cropTop, it, clip.cropBottom) },
                        valueRange = 0f..0.45f,
                        colors = SliderDefaults.colors(thumbColor = PinkAccent, activeTrackColor = PinkAccent),
                        modifier = Modifier.weight(1f)
                    )
                }
                Text("Top ${(clip.cropTop * 100).roundToInt()}%  •  Bottom ${(clip.cropBottom * 100).roundToInt()}%", color = TextMuted, fontSize = 10.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Slider(
                        value = clip.cropTop,
                        onValueChange = { onCropEdgesChange(clip.cropLeft, it, clip.cropRight, clip.cropBottom) },
                        valueRange = 0f..0.45f,
                        colors = SliderDefaults.colors(thumbColor = PinkAccent, activeTrackColor = PinkAccent),
                        modifier = Modifier.weight(1f)
                    )
                    Slider(
                        value = clip.cropBottom,
                        onValueChange = { onCropEdgesChange(clip.cropLeft, clip.cropTop, clip.cropRight, it) },
                        valueRange = 0f..0.45f,
                        colors = SliderDefaults.colors(thumbColor = PinkAccent, activeTrackColor = PinkAccent),
                        modifier = Modifier.weight(1f)
                    )
                }

                // Clip Volume
                Text("Clip Audio Volume (${(clip.volume * 100f).roundToInt()}%)", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Slider(
                    value = clip.volume,
                    onValueChange = onVolumeChange,
                    valueRange = 0f..2.0f,
                    colors = SliderDefaults.colors(thumbColor = PinkAccent, activeTrackColor = PinkAccent)
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done", color = PinkAccent, fontWeight = FontWeight.Bold)
            }
        }
    )
}
