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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Add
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import com.captionsapp.studio.ui.components.FilmoraBottomToolbar
import com.captionsapp.studio.ui.components.FilmoraTool
import com.captionsapp.studio.ui.components.FilmoraToolDrawerHeader
import com.captionsapp.studio.ui.components.FilmstripTimelineBar
import com.captionsapp.studio.ui.components.FormatSettingsSheet
import com.captionsapp.studio.ui.components.GalleryVideoPickerDialog
import com.captionsapp.studio.ui.components.InspectorPanel
import com.captionsapp.studio.ui.components.InspectorSectionFilter
import com.captionsapp.studio.ui.components.PreviewPanel
import com.captionsapp.studio.ui.components.TextDrawerSubTab
import com.captionsapp.studio.ui.theme.APP_ACCENT_PRESETS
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
    var playbackTimeMs by remember { mutableLongStateOf(0L) }
    var isPreviewPlaying by remember { mutableStateOf(false) }
    var galleryPickerMode by remember { mutableStateOf<GalleryPickerMode?>(null) }

    // Filmora Mobile Studio bottom tool drawer state + Tablet Inspector quick-open trigger
    var activeFilmoraTool by remember { mutableStateOf<FilmoraTool?>(null) }
    var textDrawerSubTab by remember { mutableStateOf(TextDrawerSubTab.SCRIPT) }
    var tabletInspectorRequest by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var selectedWatermarkId by remember { mutableStateOf<String?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }

    val timelinePlan = remember(
        state.clips,
        state.globalTrimEnabled,
        state.globalTrimMs,
        state.loopClipsToCaptions,
        state.exportConfig.keepClipAudio,
        state.captionText,
        state.splitMode,
        state.wordsPerClip,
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
                appAccentArgb = state.appAccentArgb,
                exportShortSidePx = state.exportConfig.shortSidePx,
                isExporting = state.exportState is ExportProgressState.Running,
                canExport = state.clips.isNotEmpty(),
                onSelectAppAccent = { viewModel.setAppAccentColor(it) },
                onSelectAspectRatio = { viewModel.setAspectRatio(it) },
                onCycleExportQuality = {
                    val next = when (state.exportConfig.shortSidePx) {
                        720 -> 1080
                        1080 -> 2160
                        else -> 720
                    }
                    viewModel.setExportQuality(next)
                },
                onExportClick = { viewModel.startExport() }
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            val isWideTablet = maxWidth >= 820.dp
            val activeSegCount = if (timelinePlan.isVoiceSynced) {
                timelinePlan.voiceSegments.size
            } else {
                timelinePlan.segments.size
            }

            if (isWideTablet) {
                // Pro Tablet NLE Layout:
                // Top: 3-Pane Workspace (Clips left | Clean Filmora Preview center | Collapsible Tool-Button Inspector right)
                // Bottom: Full-Width Multi-Track Horizontal Filmstrip Timeline with generous breathing room
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ClipsPanel(
                            state = state,
                            segments = timelinePlan.segments,
                            activeClipId = activeClipId,
                            viewModel = viewModel,
                            onPickVideos = { galleryPickerMode = GalleryPickerMode.MULTI_CLIPS },
                            modifier = Modifier
                                .width(296.dp)
                                .fillMaxHeight()
                        )

                        PreviewPanel(
                            state = state,
                            plan = timelinePlan,
                            focusEmojiBitmap = focusEmojiBitmap,
                            seekRequestMs = seekRequestMs,
                            onSeekRequestConsumed = { viewModel.consumeSeekRequest() },
                            onActiveClipChanged = { activeClipId = it },
                            onPlayingChanged = {
                                isPreviewPlaying = it
                                viewModel.setPreviewPlaying(it)
                            },
                            onStopAuditionAudio = { viewModel.stopAuditionAudio() },
                            onUpdateFraming = { id, z, px, py -> viewModel.updateClipFraming(id, z, px, py) },
                            onFitFraming = { id -> viewModel.fitClipInFrame(id) },
                            onResetFraming = { id -> viewModel.resetClipFraming(id) },
                            onUpdateCaptionTransform = { x, y, sz -> viewModel.updateCaptionTransform(x, y, sz) },
                        onUpdateCaptionMaxWidth = { wPct -> viewModel.updateCaptionMaxWidth(wPct) },
                            onResetCaptionPosition = { viewModel.resetCaptionPosition() },
                            onSelectExportQuality = { viewModel.setExportQuality(it) },
                            onKeepAudioChanged = { viewModel.setKeepClipAudio(it) },
                            compactFilmoraMode = true,
                            onCurrentTimeChanged = { playbackTimeMs = it },
                            selectedWatermarkId = selectedWatermarkId,
                            onSelectWatermark = { selectedWatermarkId = it },
                            onUpdateWatermarkTransform = { id, x, y, sz ->
                                viewModel.updateWatermark(id) { wm ->
                                    wm.copy(posXPercent = x, posYPercent = y, fontSizePx = sz)
                                }
                            },
                            onUpdateWatermarkOpacity = { id, op ->
                                viewModel.updateWatermark(id) { wm -> wm.copy(opacity = op) }
                            },
                            onResetWatermarkPosition = { id ->
                                viewModel.updateWatermark(id) { wm ->
                                    wm.copy(posXPercent = 50f, posYPercent = 50f, rotationDeg = 0f)
                                }
                            },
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
                            externalOpenSectionRequest = tabletInspectorRequest,
                            externalSelectedWatermarkId = selectedWatermarkId,
                            onSelectedWatermarkChanged = { selectedWatermarkId = it },
                            modifier = Modifier
                                .width(342.dp)
                                .fillMaxHeight()
                        )
                    }

                    FilmstripTimelineBar(
                        state = state,
                        plan = timelinePlan,
                        currentTimeMs = playbackTimeMs,
                        isPlaying = isPreviewPlaying,
                        activeClipId = activeClipId,
                        onScrubTimeMs = { viewModel.requestSeekTo(it) },
                        onAddClipsClick = { galleryPickerMode = GalleryPickerMode.MULTI_CLIPS },
                        onClipTap = { entry, _ -> viewModel.requestSeekTo(entry.startTimeMs) },
                        onTextTrackClick = {
                            val seq = (tabletInspectorRequest?.second ?: 0) + 1
                            tabletInspectorRequest = "script" to seq
                        },
                        onAudioTrackClick = {
                            val seq = (tabletInspectorRequest?.second ?: 0) + 1
                            val target = if (state.voice.sourceUri != null) "voice_ai" else "audio"
                            tabletInspectorRequest = target to seq
                        },
                        onToggleClipAudio = { viewModel.setKeepClipAudio(!state.exportConfig.keepClipAudio) },
                        compactHeight = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(178.dp)
                    )
                }
            } else {
                // Filmora-Style Mobile Studio:
                // Top: Large Interactive Preview Canvas + centered Play/Pause & Video/Text layer strip
                // Bottom (default): Horizontal Multi-Track Filmstrip Timeline + Scrollable Bottom Icon Toolbar
                // Bottom (tool active): Focused Filmora Tool Drawer ('X' | Title/Sub-Tabs | '✓')
                val toolOpen = activeFilmoraTool != null
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PreviewPanel(
                        state = state,
                        plan = timelinePlan,
                        focusEmojiBitmap = focusEmojiBitmap,
                        seekRequestMs = seekRequestMs,
                        onSeekRequestConsumed = { viewModel.consumeSeekRequest() },
                        onActiveClipChanged = { activeClipId = it },
                        onPlayingChanged = {
                            isPreviewPlaying = it
                            viewModel.setPreviewPlaying(it)
                        },
                        onStopAuditionAudio = { viewModel.stopAuditionAudio() },
                        onUpdateFraming = { id, z, px, py -> viewModel.updateClipFraming(id, z, px, py) },
                        onFitFraming = { id -> viewModel.fitClipInFrame(id) },
                        onResetFraming = { id -> viewModel.resetClipFraming(id) },
                        onUpdateCaptionTransform = { x, y, sz -> viewModel.updateCaptionTransform(x, y, sz) },
                        onUpdateCaptionMaxWidth = { wPct -> viewModel.updateCaptionMaxWidth(wPct) },
                        onResetCaptionPosition = { viewModel.resetCaptionPosition() },
                        onSelectExportQuality = { viewModel.setExportQuality(it) },
                        onKeepAudioChanged = { viewModel.setKeepClipAudio(it) },
                        compactFilmoraMode = true,
                        onCurrentTimeChanged = { playbackTimeMs = it },
                        selectedWatermarkId = selectedWatermarkId,
                        onSelectWatermark = { selectedWatermarkId = it },
                        onUpdateWatermarkTransform = { id, x, y, sz ->
                            viewModel.updateWatermark(id) { wm ->
                                wm.copy(posXPercent = x, posYPercent = y, fontSizePx = sz)
                            }
                        },
                        onUpdateWatermarkOpacity = { id, op ->
                            viewModel.updateWatermark(id) { wm -> wm.copy(opacity = op) }
                        },
                        onResetWatermarkPosition = { id ->
                            viewModel.updateWatermark(id) { wm ->
                                wm.copy(posXPercent = 50f, posYPercent = 50f, rotationDeg = 0f)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(if (toolOpen) 0.42f else 0.52f)
                    )

                    if (!toolOpen) {
                        FilmstripTimelineBar(
                            state = state,
                            plan = timelinePlan,
                            currentTimeMs = playbackTimeMs,
                            isPlaying = isPreviewPlaying,
                            activeClipId = activeClipId,
                            onScrubTimeMs = { viewModel.requestSeekTo(it) },
                            onAddClipsClick = { galleryPickerMode = GalleryPickerMode.MULTI_CLIPS },
                            onClipTap = { entry, alreadySelected ->
                                viewModel.requestSeekTo(entry.startTimeMs)
                                if (alreadySelected) {
                                    activeFilmoraTool = FilmoraTool.CLIPS
                                }
                            },
                            onTextTrackClick = {
                                textDrawerSubTab = TextDrawerSubTab.SCRIPT
                                activeFilmoraTool = FilmoraTool.TEXT
                            },
                            onAudioTrackClick = {
                                activeFilmoraTool = if (state.voice.sourceUri != null) {
                                    FilmoraTool.VOICE_AI
                                } else {
                                    FilmoraTool.AUDIO
                                }
                            },
                            onToggleClipAudio = { viewModel.setKeepClipAudio(!state.exportConfig.keepClipAudio) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(0.48f)
                        )

                        FilmoraBottomToolbar(
                            state = state,
                            activeTool = activeFilmoraTool,
                            onSelectTool = { tool ->
                                if (tool == FilmoraTool.TEXT) {
                                    textDrawerSubTab = TextDrawerSubTab.SCRIPT
                                } else if (tool == FilmoraTool.TEMPLATES) {
                                    textDrawerSubTab = TextDrawerSubTab.TEMPLATE
                                }
                                activeFilmoraTool = tool
                            }
                        )
                    } else {
                        val currentTool = activeFilmoraTool!!
                        val isTextSuite = currentTool == FilmoraTool.TEXT || currentTool == FilmoraTool.TEMPLATES

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(0.58f)
                        ) {
                            FilmoraToolDrawerHeader(
                                title = currentTool.drawerTitle,
                                textSubTab = if (isTextSuite) textDrawerSubTab else null,
                                onSelectTextSubTab = { sub ->
                                    textDrawerSubTab = sub
                                    activeFilmoraTool = if (sub == TextDrawerSubTab.TEMPLATE) {
                                        FilmoraTool.TEMPLATES
                                    } else {
                                        FilmoraTool.TEXT
                                    }
                                },
                                onClose = { activeFilmoraTool = null }
                            )

                            when (currentTool) {
                                FilmoraTool.CLIPS -> {
                                    ClipsPanel(
                                        state = state,
                                        segments = timelinePlan.segments,
                                        activeClipId = activeClipId,
                                        viewModel = viewModel,
                                        onPickVideos = { galleryPickerMode = GalleryPickerMode.MULTI_CLIPS },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f)
                                    )
                                }

                                FilmoraTool.FORMAT -> {
                                    FormatSettingsSheet(
                                        state = state,
                                        firstClip = state.clips.firstOrNull(),
                                        onSelectAspectRatio = { viewModel.setAspectRatio(it) },
                                        onSelectExportQuality = { viewModel.setExportQuality(it) },
                                        onKeepAudioChanged = { viewModel.setKeepClipAudio(it) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f)
                                    )
                                }

                                else -> {
                                    val filter = when {
                                        isTextSuite -> when (textDrawerSubTab) {
                                            TextDrawerSubTab.SCRIPT -> InspectorSectionFilter.TEXT_SCRIPT
                                            TextDrawerSubTab.TEMPLATE -> InspectorSectionFilter.TEMPLATES_FX
                                            TextDrawerSubTab.STYLE -> InspectorSectionFilter.FONT_STYLE
                                        }
                                        currentTool == FilmoraTool.WATERMARK -> InspectorSectionFilter.WATERMARKS
                                        currentTool == FilmoraTool.DEPTH_FX -> InspectorSectionFilter.DEPTH_BODY_VFX
                                        currentTool == FilmoraTool.HYPNO -> InspectorSectionFilter.HYPNO_FOCUS
                                        currentTool == FilmoraTool.VOICE_AI -> InspectorSectionFilter.VOICE_AI
                                        currentTool == FilmoraTool.AUDIO -> InspectorSectionFilter.AUDIO_STUDIO
                                        currentTool == FilmoraTool.PRESETS -> InspectorSectionFilter.PRESETS
                                        currentTool == FilmoraTool.TRANSITIONS -> InspectorSectionFilter.TRANSITIONS
                                        else -> InspectorSectionFilter.ALL
                                    }

                                    InspectorPanel(
                                        state = state,
                                        words = timelinePlan.words,
                                        segmentCount = activeSegCount,
                                        viewModel = viewModel,
                                        onPickCustomFont = { fontPickerLauncher.launch(arrayOf("*/*")) },
                                        onPickCustomAudio = { audioPickerLauncher.launch(arrayOf("audio/*")) },
                                        onPickVoiceAudio = { voiceAudioPickerLauncher.launch(arrayOf("audio/*")) },
                                        onPickVoiceVideo = { galleryPickerMode = GalleryPickerMode.VOICE_VIDEO },
                                        sectionFilter = filter,
                                        showHeader = false,
                                        externalSelectedWatermarkId = selectedWatermarkId,
                                        onSelectedWatermarkChanged = { selectedWatermarkId = it },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f)
                                    )
                                }
                            }
                        }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditorTopBar(
    aspectRatio: AspectRatioOption,
    firstClip: VideoClip?,
    appAccentArgb: Int,
    exportShortSidePx: Int,
    isExporting: Boolean,
    canExport: Boolean,
    onSelectAppAccent: (Int) -> Unit,
    onSelectAspectRatio: (AspectRatioOption) -> Unit,
    onCycleExportQuality: () -> Unit,
    onExportClick: () -> Unit
) {
    var ratioMenuOpen by remember { mutableStateOf(false) }
    var customAccentDialogOpen by remember { mutableStateOf(false) }
    val qualityTag = when (exportShortSidePx) {
        720 -> "720p"
        2160 -> "4K"
        else -> "1080p"
    }

    Surface(
        color = Color(0xFF0C0C11),
        border = BorderStroke(1.dp, BorderDark)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Brush.linearGradient(listOf(PinkAccent, PurpleAccent))),
                    contentAlignment = Alignment.Center
                ) {
                    Text("CM", color = Color(0xFF130B12), fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                }
                Text("CaptionsAPP", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)

                Spacer(Modifier.width(4.dp))

                // 5 quick App Accent Color dots + '+' custom palette picker
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    APP_ACCENT_PRESETS.forEach { (_, argb) ->
                        val active = appAccentArgb == argb
                        Box(
                            modifier = Modifier
                                .size(if (active) 18.dp else 15.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(
                                    width = if (active) 2.dp else 1.dp,
                                    color = if (active) Color.White else Color.White.copy(alpha = 0.25f),
                                    shape = CircleShape
                                )
                                .clickable { onSelectAppAccent(argb) }
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(PanelAlt)
                            .border(1.dp, BorderDark, CircleShape)
                            .clickable { customAccentDialogOpen = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "More accent colors",
                            tint = TextMuted,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Compact Aspect Ratio Pill
                Box {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(PanelAlt)
                            .border(1.dp, BorderDark, RoundedCornerShape(8.dp))
                            .clickable { ratioMenuOpen = true }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val compactRatioLabel = when (aspectRatio) {
                            AspectRatioOption.ORIGINAL -> aspectRatioDisplayLabel(aspectRatio, firstClip)
                                .replace("Original (1st Clip)", "Original")
                            else -> aspectRatio.label.substringBefore(" ")
                        }
                        Text(
                            text = compactRatioLabel,
                            color = TextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = TextMuted, modifier = Modifier.size(16.dp))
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

                // Quick tap-to-cycle Resolution Pill (720p / 1080p / 4K)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(PanelAlt)
                        .border(1.dp, BorderDark, RoundedCornerShape(8.dp))
                        .clickable { onCycleExportQuality() }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = qualityTag,
                        color = TextPrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Crisp Filmora-style Export Button
                Button(
                    onClick = onExportClick,
                    enabled = canExport && !isExporting,
                    shape = RoundedCornerShape(9.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PinkAccent,
                        contentColor = Color(0xFF130B12)
                    ),
                    contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp),
                    modifier = Modifier.height(32.dp)
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Export", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }

    if (customAccentDialogOpen) {
        val extraAccents = listOf(
            0xFFF47AD4.toInt(), 0xFFFF4FD8.toInt(), 0xFFFF6B8B.toInt(), 0xFFFF7B54.toInt(),
            0xFFFFD166.toInt(), 0xFFA3F77B.toInt(), 0xFF5CE8B5.toInt(), 0xFF47E8FF.toInt(),
            0xFF5AA9FF.toInt(), 0xFFA77BFF.toInt(), 0xFFD98BFF.toInt(), 0xFFFFFFFF.toInt()
        )
        AlertDialog(
            onDismissRequest = { customAccentDialogOpen = false },
            containerColor = PanelDark,
            title = { Text("App Accent Color", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    extraAccents.forEach { argb ->
                        val selected = appAccentArgb == argb
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(
                                    width = if (selected) 3.dp else 1.dp,
                                    color = if (selected) Color.White else Color.White.copy(alpha = 0.25f),
                                    shape = CircleShape
                                )
                                .clickable {
                                    onSelectAppAccent(argb)
                                    customAccentDialogOpen = false
                                }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { customAccentDialogOpen = false }) {
                    Text("Close", color = PinkAccent)
                }
            }
        )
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
