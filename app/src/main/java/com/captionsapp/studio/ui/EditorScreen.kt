package com.captionsapp.studio.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.captionsapp.studio.model.AspectRatioOption
import com.captionsapp.studio.model.ExportProgressState
import com.captionsapp.studio.model.VideoClip
import com.captionsapp.studio.model.aspectRatioDisplayLabel
import com.captionsapp.studio.model.buildTimeline
import com.captionsapp.studio.ui.components.ClipsPanel
import com.captionsapp.studio.ui.components.GalleryVideoPickerDialog
import com.captionsapp.studio.ui.components.InspectorPanel
import com.captionsapp.studio.ui.components.PreviewPanel
import com.captionsapp.studio.ui.theme.BgDark
import com.captionsapp.studio.ui.theme.BorderDark
import com.captionsapp.studio.ui.theme.DangerRed
import com.captionsapp.studio.ui.theme.PanelAlt
import com.captionsapp.studio.ui.theme.PanelDark
import com.captionsapp.studio.ui.theme.PinkAccent
import com.captionsapp.studio.ui.theme.PurpleAccent
import com.captionsapp.studio.ui.theme.TextMuted
import com.captionsapp.studio.ui.theme.TextPrimary
import com.captionsapp.studio.viewmodel.EditorViewModel

private enum class GalleryPickerMode {
    MULTI_CLIPS,
    VOICE_VIDEO
}

@Composable
fun EditorScreen(viewModel: EditorViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsState()
    val focusEmojiBitmap by viewModel.focusEmojiBitmap.collectAsState()
    val seekRequestMs by viewModel.seekRequestMs.collectAsState()

    var activeClipId by remember { mutableStateOf<String?>(null) }
    var galleryPickerMode by remember { mutableStateOf<GalleryPickerMode?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    val timelinePlan = remember(
        state.clips,
        state.globalTrimEnabled,
        state.globalTrimMs,
        state.loopClipsToCaptions,
        state.exportConfig.keepClipAudio,
        state.captionText,
        state.splitMode,
        state.textCase,
        state.wordColors,
        state.accentColorArgb,
        state.voice.timingMode,
        state.voice.timedWords,
        state.voice.sourceDurationMs
    ) {
        buildTimeline(state)
    }

    val systemVideoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.importVideos(uris)
    }

    val fontPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importCustomFont(uri)
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importCustomAudio(uri)
    }

    val voiceAudioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.pickVoiceFromAudioFile(uri)
    }

    val systemVoiceVideoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.pickVoiceFromVideoFile(uri)
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusMessage()
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(BgDark)
            .systemBarsPadding(),
        containerColor = BgDark,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            EditorTopBar(
                aspectRatio = state.aspectRatio,
                firstClip = state.clips.firstOrNull(),
                isExporting = state.exportState is ExportProgressState.Running,
                canExport = state.clips.isNotEmpty(),
                onSelectAspectRatio = { viewModel.setAspectRatio(it) },
                onExportClick = { viewModel.startExport() }
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(10.dp)
        ) {
            val isWideTablet = maxWidth >= 820.dp
            val activeSegCount = if (timelinePlan.isVoiceSynced) {
                timelinePlan.voiceSegments.size
            } else {
                timelinePlan.segments.size
            }

            if (isWideTablet) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ClipsPanel(
                        state = state,
                        segments = timelinePlan.segments,
                        activeClipId = activeClipId,
                        viewModel = viewModel,
                        onPickVideos = { galleryPickerMode = GalleryPickerMode.MULTI_CLIPS },
                        modifier = Modifier
                            .width(324.dp)
                            .fillMaxHeight()
                    )

                    PreviewPanel(
                        state = state,
                        plan = timelinePlan,
                        focusEmojiBitmap = focusEmojiBitmap,
                        seekRequestMs = seekRequestMs,
                        onSeekRequestConsumed = { viewModel.consumeSeekRequest() },
                        onActiveClipChanged = { activeClipId = it },
                        onPlayingChanged = { viewModel.setPreviewPlaying(it) },
                        onStopAuditionAudio = { viewModel.stopAuditionAudio() },
                        onUpdateFraming = { id, z, px, py -> viewModel.updateClipFraming(id, z, px, py) },
                        onFitFraming = { id -> viewModel.fitClipInFrame(id) },
                        onResetFraming = { id -> viewModel.resetClipFraming(id) },
                        onUpdateCaptionTransform = { x, y, sz -> viewModel.updateCaptionTransform(x, y, sz) },
                        onResetCaptionPosition = { viewModel.resetCaptionPosition() },
                        onSelectExportQuality = { viewModel.setExportQuality(it) },
                        onKeepAudioChanged = { viewModel.setKeepClipAudio(it) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )

                    InspectorPanel(
                        state = state,
                        words = timelinePlan.words,
                        segmentCount = activeSegCount,
                        viewModel = viewModel,
                        onPickCustomFont = { fontPickerLauncher.launch(arrayOf("*/*")) },
                        onPickCustomAudio = { audioPickerLauncher.launch(arrayOf("audio/*")) },
                        onPickVoiceAudio = { voiceAudioPickerLauncher.launch(arrayOf("audio/*")) },
                        onPickVoiceVideo = { galleryPickerMode = GalleryPickerMode.VOICE_VIDEO },
                        modifier = Modifier
                            .width(348.dp)
                            .fillMaxHeight()
                    )
                }
            } else {
                var selectedTab by remember { mutableIntStateOf(0) }
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PreviewPanel(
                        state = state,
                        plan = timelinePlan,
                        focusEmojiBitmap = focusEmojiBitmap,
                        seekRequestMs = seekRequestMs,
                        onSeekRequestConsumed = { viewModel.consumeSeekRequest() },
                        onActiveClipChanged = { activeClipId = it },
                        onPlayingChanged = { viewModel.setPreviewPlaying(it) },
                        onStopAuditionAudio = { viewModel.stopAuditionAudio() },
                        onUpdateFraming = { id, z, px, py -> viewModel.updateClipFraming(id, z, px, py) },
                        onFitFraming = { id -> viewModel.fitClipInFrame(id) },
                        onResetFraming = { id -> viewModel.resetClipFraming(id) },
                        onUpdateCaptionTransform = { x, y, sz -> viewModel.updateCaptionTransform(x, y, sz) },
                        onResetCaptionPosition = { viewModel.resetCaptionPosition() },
                        onSelectExportQuality = { viewModel.setExportQuality(it) },
                        onKeepAudioChanged = { viewModel.setKeepClipAudio(it) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(0.45f)
                    )

                    TabRow(
                        selectedTabIndex = selectedTab,
                        containerColor = PanelDark,
                        contentColor = PinkAccent,
                        indicator = { tabPositions ->
                            TabRowDefaults.SecondaryIndicator(
                                Modifier.tabIndicatorOffset(tabPositions[selectedTab]),
                                color = PinkAccent
                            )
                        },
                        modifier = Modifier.clip(RoundedCornerShape(10.dp))
                    ) {
                        Tab(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            text = { Text("Clips (${state.clips.size})", fontSize = 12.sp) }
                        )
                        Tab(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            text = { Text("Captions, FX & Audio", fontSize = 12.sp) }
                        )
                    }

                    if (selectedTab == 0) {
                        ClipsPanel(
                            state = state,
                            segments = timelinePlan.segments,
                            activeClipId = activeClipId,
                            viewModel = viewModel,
                            onPickVideos = { galleryPickerMode = GalleryPickerMode.MULTI_CLIPS },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(0.55f)
                        )
                    } else {
                        InspectorPanel(
                            state = state,
                            words = timelinePlan.words,
                            segmentCount = activeSegCount,
                            viewModel = viewModel,
                            onPickCustomFont = { fontPickerLauncher.launch(arrayOf("*/*")) },
                            onPickCustomAudio = { audioPickerLauncher.launch(arrayOf("audio/*")) },
                            onPickVoiceAudio = { voiceAudioPickerLauncher.launch(arrayOf("audio/*")) },
                            onPickVoiceVideo = { galleryPickerMode = GalleryPickerMode.VOICE_VIDEO },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(0.55f)
                        )
                    }
                }
            }
        }
    }

    when (galleryPickerMode) {
        GalleryPickerMode.MULTI_CLIPS -> {
            GalleryVideoPickerDialog(
                multiSelect = true,
                title = "Select Video Clips",
                confirmLabelPrefix = "Import",
                onDismiss = { galleryPickerMode = null },
                onFallbackSystemPicker = { systemVideoPickerLauncher.launch(arrayOf("video/*")) },
                onConfirmSelection = { uris ->
                    galleryPickerMode = null
                    viewModel.importVideos(uris)
                }
            )
        }

        GalleryPickerMode.VOICE_VIDEO -> {
            GalleryVideoPickerDialog(
                multiSelect = false,
                title = "Pick Video for Voice Audio",
                confirmLabelPrefix = "Use Video Audio",
                onDismiss = { galleryPickerMode = null },
                onFallbackSystemPicker = { systemVoiceVideoPickerLauncher.launch(arrayOf("video/*")) },
                onConfirmSelection = { uris ->
                    galleryPickerMode = null
                    uris.firstOrNull()?.let { viewModel.pickVoiceFromVideoFile(it) }
                }
            )
        }

        null -> Unit
    }

    ExportStateDialog(
        exportState = state.exportState,
        onCancel = { viewModel.cancelExport() },
        onDismiss = { viewModel.dismissExportDialog() }
    )
}

@Composable
private fun EditorTopBar(
    aspectRatio: AspectRatioOption,
    firstClip: VideoClip?,
    isExporting: Boolean,
    canExport: Boolean,
    onSelectAspectRatio: (AspectRatioOption) -> Unit,
    onExportClick: () -> Unit
) {
    var ratioMenuOpen by remember { mutableStateOf(false) }

    Surface(
        color = PanelDark,
        border = BorderStroke(1.dp, BorderDark)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(Brush.linearGradient(listOf(PinkAccent, PurpleAccent))),
                    contentAlignment = Alignment.Center
                ) {
                    Text("CM", color = Color(0xFF130B12), fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                }
                Column {
                    Text("CaptionsAPP", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    Text("Native Media3 Caption Studio", color = TextMuted, fontSize = 11.sp)
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(PanelAlt)
                            .border(1.dp, BorderDark, RoundedCornerShape(9.dp))
                            .clickable { ratioMenuOpen = true }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = aspectRatioDisplayLabel(aspectRatio, firstClip),
                            color = TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = TextMuted, modifier = Modifier.size(18.dp))
                    }

                    DropdownMenu(
                        expanded = ratioMenuOpen,
                        onDismissRequest = { ratioMenuOpen = false },
                        modifier = Modifier.background(PanelAlt)
                    ) {
                        AspectRatioOption.entries.forEach { opt ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = if (opt == AspectRatioOption.ORIGINAL) aspectRatioDisplayLabel(opt, firstClip) else opt.label,
                                        color = if (opt == aspectRatio) PinkAccent else TextPrimary,
                                        fontWeight = if (opt == aspectRatio) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    ratioMenuOpen = false
                                    onSelectAspectRatio(opt)
                                }
                            )
                        }
                    }
                }

                Button(
                    onClick = onExportClick,
                    enabled = canExport && !isExporting,
                    shape = RoundedCornerShape(9.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PinkAccent,
                        contentColor = Color(0xFF130B12)
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.height(36.dp)
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Export MP4", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ExportStateDialog(
    exportState: ExportProgressState,
    onCancel: () -> Unit,
    onDismiss: () -> Unit
) {
    when (exportState) {
        ExportProgressState.Idle -> Unit

        is ExportProgressState.Running -> {
            AlertDialog(
                onDismissRequest = {},
                containerColor = PanelDark,
                title = { Text("Exporting MP4", color = TextPrimary, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(exportState.status, color = TextMuted, fontSize = 13.sp)
                        LinearProgressIndicator(
                            progress = { exportState.progress.coerceIn(0f, 1f) },
                            color = PinkAccent,
                            trackColor = BgDark,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(999.dp))
                        )
                        Text(
                            text = "${(exportState.progress * 100).toInt()}%",
                            color = PinkAccent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                },
                confirmButton = {
                    OutlinedButton(onClick = onCancel) {
                        Text("Cancel", color = TextPrimary)
                    }
                }
            )
        }

        is ExportProgressState.Success -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = PanelDark,
                title = { Text("Video Saved!", color = PinkAccent, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Saved directly to Gallery:", color = TextMuted, fontSize = 12.sp)
                        Text(
                            text = exportState.savedDisplayPath,
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Duration: ${"%.1f".format(exportState.durationMs / 1000f)}s",
                            color = TextMuted,
                            fontSize = 12.sp
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(containerColor = PinkAccent, contentColor = Color(0xFF130B12))
                    ) {
                        Text("Done", fontWeight = FontWeight.Bold)
                    }
                }
            )
        }

        is ExportProgressState.Error -> {
            AlertDialog(
                onDismissRequest = onDismiss,
                containerColor = PanelDark,
                title = { Text("Export Error", color = DangerRed, fontWeight = FontWeight.Bold) },
                text = { Text(exportState.message, color = TextPrimary, fontSize = 13.sp) },
                confirmButton = {
                    TextButton(onClick = onDismiss) {
                        Text("Close", color = PinkAccent)
                    }
                }
            )
        }
    }
}
