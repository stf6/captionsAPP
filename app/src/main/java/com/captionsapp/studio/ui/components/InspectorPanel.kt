package com.captionsapp.studio.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.BrandingWatermark
import androidx.compose.material.icons.filled.CropRotate
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Flare
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.captionsapp.studio.model.AmbientPreset
import com.captionsapp.studio.model.BodyVfxType
import com.captionsapp.studio.model.CanvasBackgroundType
import com.captionsapp.studio.model.COLOR_PINK_ARGB
import com.captionsapp.studio.model.COLOR_WHITE_ARGB
import com.captionsapp.studio.model.CaptionTimingMode
import com.captionsapp.studio.model.EditorUiState
import com.captionsapp.studio.model.FILMORA_TEXT_TEMPLATES
import com.captionsapp.studio.model.FocusMode
import com.captionsapp.studio.model.HypnoBlendMode
import com.captionsapp.studio.model.HypnoOverlayType
import com.captionsapp.studio.model.PaintMode
import com.captionsapp.studio.model.SplitMode
import com.captionsapp.studio.model.StylePreset
import com.captionsapp.studio.model.StyledWord
import com.captionsapp.studio.model.TextAnimationType
import com.captionsapp.studio.model.TextCaseMode
import com.captionsapp.studio.model.TextDesignStyle
import com.captionsapp.studio.model.TextGradientTheme
import com.captionsapp.studio.model.TextTemplatePreset
import com.captionsapp.studio.model.TransitionType
import com.captionsapp.studio.model.WatermarkAnimation
import com.captionsapp.studio.model.WatermarkBlendMode
import com.captionsapp.studio.model.WatermarkItem
import com.captionsapp.studio.ui.theme.BgDark
import com.captionsapp.studio.ui.theme.BorderDark
import com.captionsapp.studio.ui.theme.PanelAlt
import com.captionsapp.studio.ui.theme.PanelDark
import com.captionsapp.studio.ui.theme.PinkAccent
import com.captionsapp.studio.ui.theme.TextMuted
import com.captionsapp.studio.ui.theme.TextPrimary
import com.captionsapp.studio.viewmodel.EditorViewModel
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private val MintBadge = Color(0xFF7FFFD4)
private val TEMPLATE_CATEGORIES = listOf("All", "Neon", "Glow", "Metallic", "3D", "Retro", "Love", "Viral")

private val PALETTE_COLORS: List<Int> = listOf(
    COLOR_WHITE_ARGB,
    COLOR_PINK_ARGB,
    0xFFFF9EE5.toInt(),
    0xFFFFE066.toInt(),
    0xFF7EE8FA.toInt(),
    0xFFB98BFF.toInt(),
    0xFFFF7B7B.toInt(),
    0xFF7FFFD4.toInt()
)

private val QUICK_EMOJIS: List<String> = listOf(
    "\uD83C\uDF00",
    "\u2728",
    "\uD83D\uDC96",
    "\uD83D\uDC97",
    "\uD83C\uDF38",
    "\uD83D\uDC41\uFE0F",
    "\uD83D\uDD2E",
    "\uD83D\uDCAB",
    "\uD83E\uDD8B",
    "\uD83C\uDF19",
    "\uD83D\uDC8E",
    "\uD83E\uDEE7"
)

enum class InspectorSectionFilter {
    ALL,
    TEXT_SCRIPT,
    TEMPLATES_FX,
    WATERMARKS,
    CANVAS_CLIP,
    FONT_STYLE,
    DEPTH_BODY_VFX,
    HYPNO_FOCUS,
    VOICE_AI,
    AUDIO_STUDIO,
    PRESETS,
    TRANSITIONS
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InspectorPanel(
    state: EditorUiState,
    words: List<StyledWord>,
    segmentCount: Int,
    viewModel: EditorViewModel,
    onPickCustomFont: () -> Unit,
    onPickCustomAudio: () -> Unit,
    onPickVoiceAudio: () -> Unit,
    onPickVoiceVideo: () -> Unit,
    modifier: Modifier = Modifier,
    sectionFilter: InspectorSectionFilter = InspectorSectionFilter.ALL,
    showHeader: Boolean = true,
    externalOpenSectionRequest: Pair<String, Int>? = null,
    externalSelectedWatermarkId: String? = null,
    onSelectedWatermarkChanged: (String?) -> Unit = {},
    activeClipId: String? = null,
    onSplitAtPlayhead: () -> Unit = {}
) {
    var showSavePresetDialog by remember { mutableStateOf(false) }
    var selectedTemplateCategory by remember { mutableStateOf("All") }
    var expandedSectionId by remember { mutableStateOf<String?>(null) }
    var localSelectedWatermarkId by remember { mutableStateOf<String?>(null) }
    var wmColorPickerTargetId by remember { mutableStateOf<String?>(null) }
    var bgColorPickerSlot by remember { mutableStateOf<Int?>(null) } // 1 = primary/solid, 2 = gradient end
    val selectedWatermarkId = externalSelectedWatermarkId ?: localSelectedWatermarkId
    fun selectWatermarkId(id: String?) {
        localSelectedWatermarkId = id
        onSelectedWatermarkChanged(id)
    }
    val useCollapsibleButtons = sectionFilter == InspectorSectionFilter.ALL

    LaunchedEffect(externalOpenSectionRequest) {
        val req = externalOpenSectionRequest ?: return@LaunchedEffect
        expandedSectionId = req.first
    }

    Surface(
        modifier = modifier,
        color = PanelDark,
        shape = if (showHeader) RoundedCornerShape(14.dp) else RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp),
        border = BorderStroke(1.dp, BorderDark)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(if (showHeader) 14.dp else 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (showHeader) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "2. CAPTIONS, FX & AUDIO",
                        color = TextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (useCollapsibleButtons && expandedSectionId != null) {
                            CompactGhostButton("Hide") { expandedSectionId = null }
                        }
                        BadgePill("$segmentCount segs")
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (sectionFilter == InspectorSectionFilter.ALL || sectionFilter == InspectorSectionFilter.PRESETS) {
                // 0. 1-Tap Saved Style Presets
                CollapsibleSectionCard(
                    title = "Style Presets",
                    icon = Icons.Default.Bookmarks,
                    badgeText = state.savedPresets.firstOrNull { it.id == state.activePresetId }?.name,
                    collapsible = useCollapsibleButtons,
                    expanded = !useCollapsibleButtons || expandedSectionId == "presets",
                    onToggle = { expandedSectionId = if (expandedSectionId == "presets") null else "presets" }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Last look auto-saves on device",
                            color = TextMuted,
                            fontSize = 10.sp
                        )
                        CompactSecondaryButton("+ Save Current") {
                            showSavePresetDialog = true
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        state.savedPresets.forEach { preset ->
                            StylePresetChip(
                                preset = preset,
                                selected = state.activePresetId == preset.id,
                                onApply = { viewModel.applyStylePreset(preset) },
                                onDelete = if (!preset.isBuiltIn) {
                                    { viewModel.deleteStylePreset(preset.id) }
                                } else null
                            )
                        }
                    }
                }

                }
                if (sectionFilter == InspectorSectionFilter.ALL || sectionFilter == InspectorSectionFilter.TEXT_SCRIPT) {
                // 1. Caption Script
                CollapsibleSectionCard(
                    title = "Caption Script",
                    icon = Icons.Default.EditNote,
                    badgeText = "${words.size} words",
                    collapsible = useCollapsibleButtons,
                    expanded = !useCollapsibleButtons || expandedSectionId == "script",
                    onToggle = { expandedSectionId = if (expandedSectionId == "script") null else "script" }
                ) {
                    OutlinedTextField(
                        value = state.captionText,
                        onValueChange = { viewModel.setCaptionText(it) },
                        placeholder = { Text("Paste your entire caption here…", fontSize = 12.sp, color = TextMuted) },
                        textStyle = TextStyle(color = TextPrimary, fontSize = 13.sp, lineHeight = 18.sp),
                        minLines = 3,
                        maxLines = 5,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = PinkAccent,
                            unfocusedBorderColor = BorderDark,
                            focusedContainerColor = BgDark,
                            unfocusedContainerColor = BgDark
                        ),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "Tip: wrap *word* for pink or _word_ for italic, or tap text on preview to drag & resize.",
                        color = TextMuted,
                        fontSize = 10.sp
                    )

                    Text("Words per caption", color = TextMuted, fontSize = 11.sp)
                    val isLineBreakMode = state.splitMode == SplitMode.LINES
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(if (!isLineBreakMode) PinkAccent.copy(alpha = 0.2f) else BgDark)
                                .border(1.dp, if (!isLineBreakMode) PinkAccent else BorderDark, RoundedCornerShape(7.dp))
                                .clickable { if (isLineBreakMode) viewModel.setSplitByLineBreak(false) }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(BgDark)
                                    .border(1.dp, BorderDark, RoundedCornerShape(5.dp))
                                    .clickable { viewModel.setWordsPerClip(state.wordsPerClip - 1) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("-", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            Text(
                                text = "${state.wordsPerClip} / clip",
                                color = if (!isLineBreakMode) PinkAccent else TextMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(BgDark)
                                    .border(1.dp, BorderDark, RoundedCornerShape(5.dp))
                                    .clickable { viewModel.setWordsPerClip(state.wordsPerClip + 1) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text("+", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        SelectablePill(
                            label = "By line break (↵)",
                            selected = isLineBreakMode,
                            onClick = { viewModel.setSplitByLineBreak(true) }
                        )
                    }
                    if (isLineBreakMode) {
                        Text(
                            text = "Press Enter in the caption box above to start the next caption.",
                            color = PinkAccent.copy(alpha = 0.9f),
                            fontSize = 10.sp
                        )
                    }

                    Text("Casing", color = TextMuted, fontSize = 11.sp)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TextCaseMode.entries.forEach { cMode ->
                            SelectablePill(
                                label = cMode.label,
                                selected = state.textCase == cMode,
                                onClick = { viewModel.setTextCase(cMode) }
                            )
                        }
                    }
                }

                }
                if (sectionFilter == InspectorSectionFilter.ALL || sectionFilter == InspectorSectionFilter.TEMPLATES_FX) {
                // 2. Filmora-Style Visual Text Templates & Animations
                CollapsibleSectionCard(
                    title = "Text Templates & FX",
                    icon = Icons.Default.AutoAwesome,
                    badgeText = state.style.designStyle.label.takeIf { state.style.designStyle != TextDesignStyle.CLEAN },
                    collapsible = useCollapsibleButtons,
                    expanded = !useCollapsibleButtons || expandedSectionId == "templates",
                    onToggle = { expandedSectionId = if (expandedSectionId == "templates") null else "templates" }
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TEMPLATE_CATEGORIES.forEach { cat ->
                            SelectablePill(
                                label = cat,
                                selected = selectedTemplateCategory == cat,
                                onClick = { selectedTemplateCategory = cat }
                            )
                        }
                    }

                    val visibleTemplates = remember(selectedTemplateCategory) {
                        if (selectedTemplateCategory == "All") FILMORA_TEXT_TEMPLATES
                        else FILMORA_TEXT_TEMPLATES.filter { it.category == selectedTemplateCategory }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        visibleTemplates.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                pair.forEach { tpl ->
                                    FilmoraTextTemplateCard(
                                        template = tpl,
                                        selected = state.activeTextTemplateId == tpl.id,
                                        onClick = { viewModel.applyTextTemplatePreset(tpl) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (pair.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(2.dp))
                    Text("Text Design Style", color = TextMuted, fontSize = 11.sp)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TextDesignStyle.entries.forEach { dStyle ->
                            SelectablePill(
                                label = dStyle.label,
                                selected = state.style.designStyle == dStyle,
                                onClick = { viewModel.setTextDesignStyle(dStyle) }
                            )
                        }
                    }

                    if (state.style.designStyle == TextDesignStyle.GRADIENT) {
                        Text("Gradient Palette", color = TextMuted, fontSize = 11.sp)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            TextGradientTheme.entries.forEach { gTheme ->
                                val active = state.style.gradientTheme == gTheme
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(if (active) PinkAccent.copy(alpha = 0.2f) else BgDark)
                                        .border(1.dp, if (active) PinkAccent else BorderDark, RoundedCornerShape(7.dp))
                                        .clickable { viewModel.setTextGradientTheme(gTheme) }
                                        .padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clip(CircleShape)
                                            .background(
                                                Brush.linearGradient(
                                                    listOf(Color(gTheme.startArgb), Color(gTheme.midArgb), Color(gTheme.endArgb))
                                                )
                                            )
                                    )
                                    Text(
                                        text = gTheme.label,
                                        color = if (active) PinkAccent else TextMuted,
                                        fontSize = 10.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }

                    Text("Text Animation (60fps)", color = TextMuted, fontSize = 11.sp)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TextAnimationType.entries.forEach { aType ->
                            SelectablePill(
                                label = aType.label,
                                selected = state.style.animationType == aType,
                                onClick = { viewModel.setTextAnimationType(aType) }
                            )
                        }
                    }

                    if (state.style.designStyle != TextDesignStyle.CLEAN ||
                        state.style.animationType == TextAnimationType.FLOAT_WAVE
                    ) {
                        LabeledSlider(
                            label = "FX / Outline / Glow Strength",
                            valueText = "${state.style.designIntensity.roundToInt()}%",
                            value = state.style.designIntensity,
                            range = 15f..100f,
                            onValueChange = { viewModel.setTextDesignIntensity(it) }
                        )
                    }
                }

                }

                if (sectionFilter == InspectorSectionFilter.ALL || sectionFilter == InspectorSectionFilter.WATERMARKS) {
                // 2.25. Persistent Multi-Box Watermarks (WordArt, Animation, Blend Mode, Auto-Synced Caption Font)
                val enabledWmCount = state.watermarks.count { it.enabled && it.text.isNotBlank() }
                CollapsibleSectionCard(
                    title = "Watermarks",
                    icon = Icons.Default.BrandingWatermark,
                    badgeText = if (enabledWmCount > 0) "$enabledWmCount active" else null,
                    collapsible = useCollapsibleButtons,
                    expanded = !useCollapsibleButtons || expandedSectionId == "watermarks",
                    onToggle = { expandedSectionId = if (expandedSectionId == "watermarks") null else "watermarks" }
                ) {
                    val activeFontLabel = state.availableFonts.firstOrNull { it.id == state.style.fontId }?.displayName ?: "Caption Font"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Full-video text boxes • Font: $activeFontLabel",
                            color = TextMuted,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(6.dp))
                        CompactSecondaryButton("+ Add Box") {
                            selectWatermarkId(viewModel.addWatermark())
                        }
                    }

                    if (state.watermarks.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(BgDark)
                                .border(1.dp, BorderDark, RoundedCornerShape(8.dp))
                                .clickable { selectWatermarkId(viewModel.addWatermark()) }
                                .padding(horizontal = 10.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Tap '+ Add Box' to add persistent watermarks for the full video",
                                color = TextMuted,
                                fontSize = 11.sp
                            )
                        }
                    } else {
                        val selectedWm = state.watermarks.firstOrNull { it.id == selectedWatermarkId }
                            ?: state.watermarks.first()

                        // Selectable list of watermark boxes
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            state.watermarks.forEachIndexed { idx, wm ->
                                val isSel = wm.id == selectedWm.id
                                val shortLabel = wm.text.trim().ifEmpty { "Box ${idx + 1}" }.take(14)
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(if (isSel) PinkAccent.copy(alpha = 0.22f) else BgDark)
                                        .border(
                                            1.dp,
                                            if (isSel) PinkAccent else BorderDark,
                                            RoundedCornerShape(7.dp)
                                        )
                                        .clickable { selectWatermarkId(wm.id) }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        text = "#${idx + 1} $shortLabel",
                                        color = if (wm.enabled) (if (isSel) PinkAccent else TextPrimary) else TextMuted,
                                        fontSize = 11.sp,
                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                        }

                        // Selected Watermark Editor
                        OutlinedTextField(
                            value = selectedWm.text,
                            onValueChange = { txt ->
                                viewModel.updateWatermark(selectedWm.id) { it.copy(text = txt) }
                            },
                            label = { Text("Watermark Text", fontSize = 11.sp) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = PinkAccent,
                                unfocusedBorderColor = BorderDark,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary,
                                focusedContainerColor = BgDark,
                                unfocusedContainerColor = BgDark,
                                focusedLabelColor = PinkAccent,
                                unfocusedLabelColor = TextMuted
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable {
                                    viewModel.updateWatermark(selectedWm.id) { it.copy(enabled = !it.enabled) }
                                }
                            ) {
                                Checkbox(
                                    checked = selectedWm.enabled,
                                    onCheckedChange = { chk ->
                                        viewModel.updateWatermark(selectedWm.id) { it.copy(enabled = chk) }
                                    },
                                    colors = CheckboxDefaults.colors(checkedColor = PinkAccent),
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(" Visible", color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                CompactGhostButton("Duplicate") {
                                    selectWatermarkId(viewModel.duplicateWatermark(selectedWm.id) ?: selectedWm.id)
                                }
                                CompactGhostButton("Delete") {
                                    viewModel.deleteWatermark(selectedWm.id)
                                    selectWatermarkId(null)
                                }
                            }
                        }

                        Text("Blend Mode", color = TextMuted, fontSize = 11.sp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            WatermarkBlendMode.entries.forEach { bm ->
                                SelectablePill(
                                    label = bm.label,
                                    selected = selectedWm.blendMode == bm,
                                    onClick = {
                                        viewModel.updateWatermark(selectedWm.id) { it.copy(blendMode = bm) }
                                    }
                                )
                            }
                        }

                        Text("Animation", color = TextMuted, fontSize = 11.sp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            WatermarkAnimation.entries.forEach { anim ->
                                SelectablePill(
                                    label = anim.label,
                                    selected = selectedWm.animation == anim,
                                    onClick = {
                                        viewModel.updateWatermark(selectedWm.id) { it.copy(animation = anim) }
                                    }
                                )
                            }
                        }

                        Text("WordArt Style", color = TextMuted, fontSize = 11.sp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            TextDesignStyle.entries.forEach { ds ->
                                SelectablePill(
                                    label = ds.label,
                                    selected = selectedWm.designStyle == ds,
                                    onClick = {
                                        viewModel.updateWatermark(selectedWm.id) { it.copy(designStyle = ds) }
                                    }
                                )
                            }
                        }

                        Text("Tint Color", color = TextMuted, fontSize = 11.sp)
                        val wmPalette = listOf(
                            0xFFFFFFFF.toInt(),
                            state.accentColorArgb,
                            0xFFF47AD4.toInt(),
                            0xFF47E8FF.toInt(),
                            0xFFFFD166.toInt(),
                            0xFFA77BFF.toInt(),
                            0xFF5CE8B5.toInt(),
                            0xFFFF6B8B.toInt(),
                            0xFF14141A.toInt()
                        ).distinct()
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            wmPalette.forEach { argb ->
                                val isCol = selectedWm.colorArgb == argb
                                Box(
                                    modifier = Modifier
                                        .size(if (isCol) 24.dp else 20.dp)
                                        .clip(CircleShape)
                                        .background(Color(argb))
                                        .border(
                                            width = if (isCol) 2.dp else 1.dp,
                                            color = if (isCol) PinkAccent else Color.White.copy(alpha = 0.25f),
                                            shape = CircleShape
                                        )
                                        .clickable {
                                            viewModel.updateWatermark(selectedWm.id) { it.copy(colorArgb = argb) }
                                        }
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(PanelDark)
                                    .border(
                                        width = 1.5.dp,
                                        brush = Brush.sweepGradient(
                                            listOf(
                                                Color(0xFFFF4FD8),
                                                Color(0xFFFFD166),
                                                Color(0xFF5CE8B5),
                                                Color(0xFF47E8FF),
                                                Color(0xFFA77BFF),
                                                Color(0xFFFF4FD8)
                                            )
                                        ),
                                        shape = CircleShape
                                    )
                                    .clickable { wmColorPickerTargetId = selectedWm.id },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Custom tint color", tint = TextPrimary, modifier = Modifier.size(12.dp))
                            }
                        }

                        LabeledSlider(
                            label = "Size",
                            valueText = "${selectedWm.fontSizePx.roundToInt()}px",
                            value = selectedWm.fontSizePx,
                            range = 24f..180f,
                            onValueChange = { v ->
                                viewModel.updateWatermark(selectedWm.id) { it.copy(fontSizePx = v) }
                            }
                        )
                        LabeledSlider(
                            label = "Opacity (Transparency)",
                            valueText = "${selectedWm.opacity.roundToInt()}%",
                            value = selectedWm.opacity,
                            range = 10f..100f,
                            onValueChange = { v ->
                                viewModel.updateWatermark(selectedWm.id) { it.copy(opacity = v) }
                            }
                        )
                        LabeledSlider(
                            label = "Horizontal Position (X)",
                            valueText = "${selectedWm.posXPercent.roundToInt()}%",
                            value = selectedWm.posXPercent,
                            range = 5f..95f,
                            onValueChange = { v ->
                                viewModel.updateWatermark(selectedWm.id) { it.copy(posXPercent = v) }
                            }
                        )
                        LabeledSlider(
                            label = "Vertical Position (Y)",
                            valueText = "${selectedWm.posYPercent.roundToInt()}%",
                            value = selectedWm.posYPercent,
                            range = 5f..95f,
                            onValueChange = { v ->
                                viewModel.updateWatermark(selectedWm.id) { it.copy(posYPercent = v) }
                            }
                        )
                        LabeledSlider(
                            label = "Rotation",
                            valueText = "${selectedWm.rotationDeg.roundToInt()}°",
                            value = selectedWm.rotationDeg,
                            range = -180f..180f,
                            onValueChange = { v ->
                                viewModel.updateWatermark(selectedWm.id) { it.copy(rotationDeg = v) }
                            }
                        )
                    }
                }
                }


                if (sectionFilter == InspectorSectionFilter.ALL || sectionFilter == InspectorSectionFilter.CANVAS_CLIP) {
                val targetClip = state.clips.firstOrNull { it.id == activeClipId } ?: state.clips.firstOrNull()
                val bg = state.canvasBackground
                val canvasBadge = when {
                    bg.type != CanvasBackgroundType.BLACK -> bg.type.label
                    targetClip != null && kotlin.math.abs(targetClip.speed - 1f) > 0.02f -> "${"%.2g".format(targetClip.speed)}×"
                    else -> null
                }
                CollapsibleSectionCard(
                    title = "Canvas & Clip Edit",
                    icon = Icons.Default.CropRotate,
                    badgeText = canvasBadge,
                    collapsible = useCollapsibleButtons,
                    expanded = !useCollapsibleButtons || expandedSectionId == "canvas_clip",
                    onToggle = { expandedSectionId = if (expandedSectionId == "canvas_clip") null else "canvas_clip" }
                ) {
                    // Active Clip Quick Controls (Split, Speed, Rotate/Flip, Crop, Volume)
                    if (targetClip != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Clip: ${targetClip.displayName}",
                                color = TextPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(6.dp))
                            CompactSecondaryButton("✂ Split") { onSplitAtPlayhead() }
                        }

                        Text("Playback Speed", color = TextMuted, fontSize = 11.sp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 4f).forEach { spd ->
                                SelectablePill(
                                    label = "${"%.2g".format(spd)}×",
                                    selected = kotlin.math.abs(targetClip.speed - spd) < 0.03f,
                                    onClick = { viewModel.setClipSpeed(targetClip.id, spd) }
                                )
                            }
                        }
                        LabeledSlider(
                            label = "Fine Speed",
                            valueText = "${"%.2f".format(targetClip.speed)}×",
                            value = targetClip.speed,
                            range = 0.25f..8.0f,
                            onValueChange = { viewModel.setClipSpeed(targetClip.id, it) }
                        )

                        Text("Rotate & Flip", color = TextMuted, fontSize = 11.sp)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SelectablePill(
                                label = "Rotate 90°",
                                selected = kotlin.math.abs(targetClip.rotationDeg) > 0.5f,
                                onClick = { viewModel.rotateClip90(targetClip.id) }
                            )
                            SelectablePill(
                                label = "Flip H",
                                selected = targetClip.flipH,
                                onClick = { viewModel.toggleClipFlipH(targetClip.id) }
                            )
                            SelectablePill(
                                label = "Flip V",
                                selected = targetClip.flipV,
                                onClick = { viewModel.toggleClipFlipV(targetClip.id) }
                            )
                        }
                        LabeledSlider(
                            label = "Free Rotation",
                            valueText = "${targetClip.rotationDeg.roundToInt()}°",
                            value = targetClip.rotationDeg,
                            range = -180f..180f,
                            onValueChange = { viewModel.setClipRotation(targetClip.id, it) }
                        )

                        Text("Crop Preset", color = TextMuted, fontSize = 11.sp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            listOf(
                                "Original" to null,
                                "1:1" to 1f,
                                "9:16" to (9f / 16f),
                                "16:9" to (16f / 9f),
                                "4:5" to (4f / 5f)
                            ).forEach { (lbl, ratio) ->
                                val isOrig = ratio == null &&
                                    targetClip.cropLeft < 0.01f && targetClip.cropTop < 0.01f &&
                                    targetClip.cropRight < 0.01f && targetClip.cropBottom < 0.01f
                                SelectablePill(
                                    label = lbl,
                                    selected = isOrig,
                                    onClick = { viewModel.applyClipCropPreset(targetClip.id, ratio) }
                                )
                            }
                        }

                        LabeledSlider(
                            label = "Clip Volume",
                            valueText = "${(targetClip.volume * 100f).roundToInt()}%",
                            value = targetClip.volume,
                            range = 0f..2.0f,
                            onValueChange = { viewModel.setClipVolume(targetClip.id, it) }
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            CompactGhostButton("Reset Clip Transforms") {
                                viewModel.resetClipTransforms(targetClip.id)
                            }
                        }
                    } else {
                        Text(
                            text = "Import a video clip to use Split, Speed, Crop, Rotate & Flip.",
                            color = TextMuted,
                            fontSize = 11.sp
                        )
                    }

                    // Canvas Background Section (visible behind zoomed-out, cropped, or rotated clips)
                    Text("Canvas Background", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CanvasBackgroundType.entries.forEach { t ->
                            SelectablePill(
                                label = t.label,
                                selected = bg.type == t,
                                onClick = { viewModel.setCanvasBackgroundType(t) }
                            )
                        }
                    }

                    if (bg.type == CanvasBackgroundType.BLUR) {
                        LabeledSlider(
                            label = "Blur Strength",
                            valueText = "${bg.blurStrength.roundToInt()}%",
                            value = bg.blurStrength,
                            range = 10f..100f,
                            onValueChange = { viewModel.setCanvasBackgroundBlur(it) }
                        )
                    }

                    if (bg.type == CanvasBackgroundType.SOLID || bg.type == CanvasBackgroundType.GRADIENT) {
                        val bgSwatches = listOf(
                            0xFF0A0A0E.toInt(),
                            0xFF1F122B.toInt(),
                            0xFF2B0E24.toInt(),
                            0xFF0F2027.toInt(),
                            0xFF1A1A2E.toInt(),
                            0xFFF47AD4.toInt(),
                            0xFF47E8FF.toInt(),
                            0xFFFFD166.toInt(),
                            0xFFFFFFFF.toInt()
                        )
                        Text(
                            text = if (bg.type == CanvasBackgroundType.SOLID) "Background Color" else "Gradient Start Color",
                            color = TextMuted,
                            fontSize = 11.sp
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            bgSwatches.forEach { argb ->
                                val isCol = bg.colorArgb == argb
                                Box(
                                    modifier = Modifier
                                        .size(if (isCol) 24.dp else 20.dp)
                                        .clip(CircleShape)
                                        .background(Color(argb))
                                        .border(if (isCol) 2.dp else 1.dp, if (isCol) PinkAccent else Color.White.copy(alpha = 0.25f), CircleShape)
                                        .clickable { viewModel.setCanvasBackgroundColor(argb) }
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(PanelDark)
                                    .border(
                                        1.5.dp,
                                        Brush.sweepGradient(listOf(Color(0xFFFF4FD8), Color(0xFFFFD166), Color(0xFF5CE8B5), Color(0xFF47E8FF), Color(0xFFA77BFF), Color(0xFFFF4FD8))),
                                        CircleShape
                                    )
                                    .clickable { bgColorPickerSlot = 1 },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Pick color", tint = TextPrimary, modifier = Modifier.size(12.dp))
                            }
                        }

                        if (bg.type == CanvasBackgroundType.GRADIENT) {
                            Text("Gradient End Color", color = TextMuted, fontSize = 11.sp)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                bgSwatches.forEach { argb ->
                                    val isCol = bg.gradientEndArgb == argb
                                    Box(
                                        modifier = Modifier
                                            .size(if (isCol) 24.dp else 20.dp)
                                            .clip(CircleShape)
                                            .background(Color(argb))
                                            .border(if (isCol) 2.dp else 1.dp, if (isCol) PinkAccent else Color.White.copy(alpha = 0.25f), CircleShape)
                                            .clickable { viewModel.setCanvasBackgroundGradientEnd(argb) }
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(PanelDark)
                                        .border(
                                            1.5.dp,
                                            Brush.sweepGradient(listOf(Color(0xFFFF4FD8), Color(0xFFFFD166), Color(0xFF5CE8B5), Color(0xFF47E8FF), Color(0xFFA77BFF), Color(0xFFFF4FD8))),
                                            CircleShape
                                        )
                                        .clickable { bgColorPickerSlot = 2 },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = "Pick end color", tint = TextPrimary, modifier = Modifier.size(12.dp))
                                }
                            }
                        }
                    }
                }
                }

                if (sectionFilter == InspectorSectionFilter.ALL || sectionFilter == InspectorSectionFilter.DEPTH_BODY_VFX) {
                // 2.5. Offline Person Depth Mask & Behind-Subject Body VFX
                CollapsibleSectionCard(
                    title = "Depth Mask & Body VFX",
                    icon = Icons.Default.Person,
                    badgeText = when {
                        !state.depth.enabled -> null
                        state.depth.bodyVfx != BodyVfxType.NONE -> state.depth.bodyVfx.label.take(15)
                        state.depth.textBehindPerson -> "Text Behind"
                        else -> "Active"
                    },
                    collapsible = useCollapsibleButtons,
                    expanded = !useCollapsibleButtons || expandedSectionId == "depth",
                    onToggle = { expandedSectionId = if (expandedSectionId == "depth") null else "depth" }
                ) {
                    val d = state.depth
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("Person Depth Mask", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(MintBadge.copy(alpha = 0.14f))
                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                ) {
                                    Text("Offline AI ✓", color = MintBadge, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Text(
                                text = "Places text, hypno & energy VFX behind the person",
                                color = TextMuted,
                                fontSize = 10.sp
                            )
                        }
                        Switch(
                            checked = d.enabled,
                            onCheckedChange = { viewModel.setDepthEnabled(it) },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF130B12), checkedTrackColor = PinkAccent)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SelectablePill(
                            label = "Text Behind Person",
                            selected = d.enabled && d.textBehindPerson,
                            onClick = { viewModel.setTextBehindPerson(!(d.enabled && d.textBehindPerson)) }
                        )
                        SelectablePill(
                            label = "Hypno Behind Person",
                            selected = d.enabled && d.hypnoBehindPerson,
                            onClick = { viewModel.setHypnoBehindPerson(!(d.enabled && d.hypnoBehindPerson)) }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Behind-Subject & Body Energy VFX", color = TextMuted, fontSize = 11.sp)
                        if (d.bodyVfx != BodyVfxType.NONE) {
                            CompactGhostButton("Clear VFX") { viewModel.setBodyVfxType(BodyVfxType.NONE) }
                        }
                    }

                    val energyCards = listOf(
                        BodyVfxType.NEON_HEART,
                        BodyVfxType.RADIAL_ENERGY,
                        BodyVfxType.BODY_OUTLINE,
                        BodyVfxType.GLOW_WINGS,
                        BodyVfxType.HEART_AURA
                    )
                    val hypnoBgCards = listOf(
                        BodyVfxType.HYPNO_RAINBOW_SPIRAL,
                        BodyVfxType.HYPNO_SPIRAL_ELECTRIC,
                        BodyVfxType.HYPNO_HEART_TUNNEL,
                        BodyVfxType.HYPNO_PULSE_RINGS,
                        BodyVfxType.HYPNO_VORTEX_PORTAL
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        energyCards.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                pair.forEach { vfx ->
                                    BodyVfxPreviewCard(
                                        vfx = vfx,
                                        selected = d.enabled && d.bodyVfx == vfx,
                                        onClick = {
                                            if (d.enabled && d.bodyVfx == vfx) {
                                                viewModel.setBodyVfxType(BodyVfxType.NONE)
                                            } else {
                                                viewModel.setBodyVfxType(vfx)
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (pair.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }

                        Text(
                            text = "Electric Background Hypno VFX (Behind Subject)",
                            color = PinkAccent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 4.dp)
                        )

                        hypnoBgCards.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                pair.forEach { vfx ->
                                    BodyVfxPreviewCard(
                                        vfx = vfx,
                                        selected = d.enabled && d.bodyVfx == vfx,
                                        onClick = {
                                            if (d.enabled && d.bodyVfx == vfx) {
                                                viewModel.setBodyVfxType(BodyVfxType.NONE)
                                            } else {
                                                viewModel.setBodyVfxType(vfx)
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                if (pair.size == 1) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }

                    if (d.enabled && d.bodyVfx != BodyVfxType.NONE) {
                        LabeledSlider(
                            label = "VFX Intensity",
                            valueText = "${d.vfxOpacity.roundToInt()}%",
                            value = d.vfxOpacity,
                            range = 10f..100f,
                            onValueChange = { viewModel.setBodyVfxOpacity(it) }
                        )

                        LabeledSlider(
                            label = "VFX Speed",
                            valueText = "${"%.1f".format(d.vfxSpeed)}x",
                            value = d.vfxSpeed,
                            range = 0.2f..3.0f,
                            onValueChange = { viewModel.setBodyVfxSpeed(it) }
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Text("VFX Color:", color = TextMuted, fontSize = 11.sp)
                            listOf(
                                0xFFFF4FD8.toInt(),
                                0xFF7EE8FA.toInt(),
                                0xFFFFE066.toInt(),
                                0xFFB98BFF.toInt(),
                                0xFFFF6B6B.toInt(),
                                0xFF7FFFD4.toInt()
                            ).forEach { argb ->
                                ColorSwatchDot(
                                    colorArgb = argb,
                                    selected = d.vfxColorArgb == argb,
                                    sizeDp = 20,
                                    onClick = { viewModel.setBodyVfxColor(argb) }
                                )
                            }
                        }
                    }

                    if (d.enabled) {
                        LabeledSlider(
                            label = "Cutout Edge Tightness",
                            valueText = "${(d.maskThreshold * 100f).roundToInt()}%",
                            value = d.maskThreshold,
                            range = 0.20f..0.85f,
                            onValueChange = { viewModel.setDepthMaskThreshold(it) }
                        )
                    }
                }

                }
                if (sectionFilter == InspectorSectionFilter.ALL || sectionFilter == InspectorSectionFilter.VOICE_AI) {
                // 3. Offline Whisper base.en Voice-to-Caption AI (Uncensored • Punctuated)
                CollapsibleSectionCard(
                    title = "Voice AI (Whisper)",
                    icon = Icons.Default.Mic,
                    badgeText = when {
                        state.voice.timedWords.isNotEmpty() -> "${state.voice.timedWords.size}w synced"
                        state.voice.modelReady -> "Ready ✓"
                        else -> null
                    },
                    collapsible = useCollapsibleButtons,
                    expanded = !useCollapsibleButtons || expandedSectionId == "voice_ai",
                    onToggle = { expandedSectionId = if (expandedSectionId == "voice_ai") null else "voice_ai" }
                ) {
                    val v = state.voice
                    val busy = v.isDownloadingModel || v.isTranscribing

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (v.modelReady) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(MintBadge.copy(alpha = 0.14f))
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            ) {
                                Text("Whisper base.en ✓", color = MintBadge, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        } else {
                            CompactSecondaryButton(
                                text = "Download Whisper (~148 MB)",
                                enabled = !busy,
                                onClick = { viewModel.downloadOfflineVoiceModel() }
                            )
                        }

                        if (v.sourceUri != null && !busy) {
                            CompactGhostButton("Clear Voice") { viewModel.clearVoiceSource() }
                        }
                    }

                    Text(
                        text = "100% offline • uncensored • auto-punctuation",
                        color = TextMuted,
                        fontSize = 10.sp
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CompactSecondaryButton(
                            text = "Import Audio Clip",
                            enabled = !busy,
                            onClick = onPickVoiceAudio
                        )
                        CompactSecondaryButton(
                            text = "Pick Video Audio",
                            enabled = !busy,
                            onClick = onPickVoiceVideo
                        )
                    }

                    if (state.clips.isNotEmpty()) {
                        val uniqueClips = remember(state.clips) { state.clips.distinctBy { it.sourceKey } }
                        Text("Or use audio from an imported clip:", color = TextMuted, fontSize = 10.sp)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            uniqueClips.take(8).forEachIndexed { idx, clip ->
                                val selected = v.sourceClipId == clip.id || (v.sourceUri == clip.uri && v.sourceIsVideo)
                                SelectablePill(
                                    label = "#${idx + 1} ${clip.baseName.take(14)}",
                                    selected = selected,
                                    onClick = { if (!busy) viewModel.pickVoiceFromImportedClip(clip.id) }
                                )
                            }
                        }
                    }

                    if (v.sourceUri != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(BgDark)
                                .border(1.dp, BorderDark, RoundedCornerShape(8.dp))
                                .padding(horizontal = 9.dp, vertical = 6.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "${if (v.sourceIsVideo) "Video audio:" else "Audio clip:"} ${v.sourceDisplayName}",
                                    color = TextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Length: ${"%.1f".format(v.sourceDurationMs / 1000f)}s" +
                                        if (v.timedWords.isNotEmpty()) " • ${v.timedWords.size} timed words" else "",
                                    color = TextMuted,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }

                    if (busy) {
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = v.statusText.ifBlank { "Working…" },
                                    color = PinkAccent,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f)
                                )
                                CompactGhostButton("Cancel") { viewModel.cancelVoiceWork() }
                            }
                            LinearProgressIndicator(
                                progress = { v.progress.coerceIn(0f, 1f) },
                                color = PinkAccent,
                                trackColor = BgDark,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(999.dp))
                            )
                        }
                    } else if (v.sourceUri != null) {
                        Button(
                            onClick = { viewModel.transcribeSelectedVoice() },
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PinkAccent,
                                contentColor = Color(0xFF130B12)
                            ),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(36.dp)
                        ) {
                            Text(
                                text = if (v.modelReady) "Transcribe with Whisper" else "Download Whisper & Transcribe",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (!busy && v.statusText.isNotBlank()) {
                        Text(v.statusText, color = TextMuted, fontSize = 10.sp)
                    }

                    if (v.sourceUri != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            InlineCheck("Keep my script", v.keepMyScriptOnTranscribe) {
                                viewModel.setKeepMyScriptOnTranscribe(it)
                            }
                            if (v.timedWords.isNotEmpty()) {
                                CompactSecondaryButton("Align Script") {
                                    viewModel.realignScriptToVoice()
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CaptionTimingMode.entries.forEach { mode ->
                                SelectablePill(
                                    label = mode.label,
                                    selected = v.timingMode == mode,
                                    onClick = { viewModel.setCaptionTimingMode(mode) }
                                )
                            }
                        }

                        if (v.timingMode == CaptionTimingMode.VOICE_SYNCED) {
                            InlineCheck("Highlight spoken word in accent", v.activeWordHighlight) {
                                viewModel.setActiveWordHighlight(it)
                            }
                        }

                        InlineCheck("Include voice audio in preview & export", v.includeInMix) {
                            viewModel.setVoiceIncludeInMix(it)
                        }

                        if (v.includeInMix) {
                            LabeledSlider(
                                label = "Voice Volume",
                                valueText = "${v.volume.roundToInt()}%",
                                value = v.volume,
                                range = 10f..100f,
                                onValueChange = { viewModel.setVoiceVolume(it) }
                            )
                        }
                    }
                }

                }
                if (sectionFilter == InspectorSectionFilter.ALL || sectionFilter == InspectorSectionFilter.TEXT_SCRIPT) {
                // 4. Per-Word Color Styling
                CollapsibleSectionCard(
                    title = "Word Colors",
                    icon = Icons.Default.Palette,
                    badgeText = if (state.wordColors.isNotEmpty()) "${state.wordColors.size} colored" else null,
                    collapsible = useCollapsibleButtons,
                    expanded = !useCollapsibleButtons || expandedSectionId == "word_colors",
                    onToggle = { expandedSectionId = if (expandedSectionId == "word_colors") null else "word_colors" }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SelectablePill(
                                label = "Toggle Pink",
                                selected = state.paintMode == PaintMode.TOGGLE_ACCENT,
                                onClick = { viewModel.setPaintMode(PaintMode.TOGGLE_ACCENT) }
                            )
                            SelectablePill(
                                label = "Paint Brush",
                                selected = state.paintMode == PaintMode.BRUSH,
                                onClick = { viewModel.setPaintMode(PaintMode.BRUSH) }
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            CompactGhostButton("White") { viewModel.setAllWordsWhite() }
                            CompactGhostButton("Alt Pink") { viewModel.setAlternateWordsPink() }
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PALETTE_COLORS.forEach { argb ->
                            val isSelected = state.paintMode == PaintMode.BRUSH && state.brushColorArgb == argb
                            ColorSwatchDot(
                                colorArgb = argb,
                                selected = isSelected,
                                onClick = { viewModel.selectBrushColor(argb) }
                            )
                        }
                    }

                    if (words.isEmpty()) {
                        Text("Type or paste text above to style words.", color = TextMuted, fontSize = 11.sp)
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            words.forEach { word ->
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(BgDark)
                                        .border(1.dp, BorderDark, RoundedCornerShape(7.dp))
                                        .clickable { viewModel.onWordChipClick(word.index, word.segmentIndex) }
                                        .padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(Color(word.colorArgb))
                                    )
                                    Text(
                                        text = word.displayText,
                                        color = Color(word.colorArgb),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "#${word.segmentIndex + 1}",
                                        color = TextMuted,
                                        fontSize = 9.sp
                                    )
                                }
                            }
                        }
                    }
                }

                }
                if (sectionFilter == InspectorSectionFilter.ALL || sectionFilter == InspectorSectionFilter.HYPNO_FOCUS) {
                // 5. Center Focus Point
                CollapsibleSectionCard(
                    title = "Center Focus Point",
                    icon = Icons.Default.CenterFocusStrong,
                    badgeText = if (state.focus.enabled) state.focus.emoji else null,
                    collapsible = useCollapsibleButtons,
                    expanded = !useCollapsibleButtons || expandedSectionId == "focus",
                    onToggle = { expandedSectionId = if (expandedSectionId == "focus") null else "focus" }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Enable Center Focus", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text("Captions automatically run below it", color = TextMuted, fontSize = 10.sp)
                        }
                        Switch(
                            checked = state.focus.enabled,
                            onCheckedChange = { viewModel.setFocusEnabled(it) },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFF130B12), checkedTrackColor = PinkAccent)
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FocusMode.entries.forEach { fMode ->
                            SelectablePill(
                                label = fMode.label,
                                selected = state.focus.mode == fMode,
                                onClick = { viewModel.setFocusMode(fMode) }
                            )
                        }
                    }

                    if (state.focus.mode == FocusMode.EMOJI) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Custom Emoji:", color = TextMuted, fontSize = 11.sp)
                            OutlinedTextField(
                                value = state.focus.emoji,
                                onValueChange = { if (it.isNotBlank()) viewModel.setFocusEmoji(it) },
                                singleLine = true,
                                textStyle = TextStyle(color = TextPrimary, fontSize = 16.sp, textAlign = TextAlign.Center),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = PinkAccent,
                                    unfocusedBorderColor = BorderDark,
                                    focusedContainerColor = BgDark,
                                    unfocusedContainerColor = BgDark
                                ),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .width(72.dp)
                                    .height(48.dp)
                            )
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            QUICK_EMOJIS.forEach { emoji ->
                                val active = state.focus.emoji == emoji
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (active) PinkAccent.copy(alpha = 0.2f) else BgDark)
                                        .border(1.dp, if (active) PinkAccent else BorderDark, RoundedCornerShape(8.dp))
                                        .clickable { viewModel.setFocusEmoji(emoji, autoEnable = true) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(emoji, fontSize = 18.sp)
                                }
                            }
                        }
                    }

                    LabeledSlider(
                        label = "Focus Size",
                        valueText = "${state.focus.sizePx.roundToInt()}px",
                        value = state.focus.sizePx,
                        range = 48f..240f,
                        onValueChange = { viewModel.setFocusSize(it) }
                    )

                    LabeledSlider(
                        label = "Caption Gap Below",
                        valueText = "${state.focus.captionGapPx.roundToInt()}px",
                        value = state.focus.captionGapPx,
                        range = 12f..200f,
                        onValueChange = { viewModel.setFocusCaptionGap(it) }
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        InlineCheck("Gentle Pulse", state.focus.pulse) { viewModel.setFocusPulse(it) }
                        InlineCheck("Soft Glow", state.focus.glow) { viewModel.setFocusGlow(it) }
                    }

                    if (state.focus.glow) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Text("Glow:", color = TextMuted, fontSize = 11.sp)
                            PALETTE_COLORS.forEach { argb ->
                                ColorSwatchDot(
                                    colorArgb = argb,
                                    selected = state.focus.glowColorArgb == argb,
                                    sizeDp = 20,
                                    onClick = { viewModel.setFocusGlowColor(argb) }
                                )
                            }
                        }
                    }
                }

                }
                if (sectionFilter == InspectorSectionFilter.ALL || sectionFilter == InspectorSectionFilter.HYPNO_FOCUS) {
                // 6. 60fps GPU Hypno Overlays
                CollapsibleSectionCard(
                    title = "Hypno Overlays",
                    icon = Icons.Default.Flare,
                    badgeText = state.hypno.type.label.takeIf { state.hypno.type != HypnoOverlayType.NONE },
                    collapsible = useCollapsibleButtons,
                    expanded = !useCollapsibleButtons || expandedSectionId == "hypno",
                    onToggle = { expandedSectionId = if (expandedSectionId == "hypno") null else "hypno" }
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        HypnoOverlayType.entries.forEach { hType ->
                            SelectablePill(
                                label = hType.label,
                                selected = state.hypno.type == hType,
                                onClick = { viewModel.setHypnoType(hType) }
                            )
                        }
                    }

                    if (state.hypno.type != HypnoOverlayType.NONE) {
                        Text("Blend Mode", color = TextMuted, fontSize = 11.sp)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            HypnoBlendMode.entries.forEach { bMode ->
                                SelectablePill(
                                    label = bMode.label,
                                    selected = state.hypno.blendMode == bMode,
                                    onClick = { viewModel.setHypnoBlendMode(bMode) }
                                )
                            }
                        }

                        LabeledSlider(
                            label = "Opacity",
                            valueText = "${state.hypno.opacity.roundToInt()}%",
                            value = state.hypno.opacity,
                            range = 0f..100f,
                            onValueChange = { viewModel.setHypnoOpacity(it) }
                        )

                        LabeledSlider(
                            label = "Motion Speed",
                            valueText = "${"%.1f".format(state.hypno.speed)}x",
                            value = state.hypno.speed,
                            range = 0.2f..3.0f,
                            onValueChange = { viewModel.setHypnoSpeed(it) }
                        )

                        LabeledSlider(
                            label = "Arms / Density",
                            valueText = "${state.hypno.density}",
                            value = state.hypno.density.toFloat(),
                            range = 2f..12f,
                            onValueChange = { viewModel.setHypnoDensity(it.roundToInt()) }
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("Tint:", color = TextMuted, fontSize = 11.sp)
                                PALETTE_COLORS.take(6).forEach { argb ->
                                    ColorSwatchDot(
                                        colorArgb = argb,
                                        selected = state.hypno.colorArgb == argb,
                                        sizeDp = 19,
                                        onClick = { viewModel.setHypnoColor(argb) }
                                    )
                                }
                            }
                            InlineCheck("Reverse", state.hypno.reverse) { viewModel.setHypnoReverse(it) }
                        }
                    }
                }

                }
                if (sectionFilter == InspectorSectionFilter.ALL || sectionFilter == InspectorSectionFilter.AUDIO_STUDIO) {
                // 7. Meditative & Binaural Audio Studio
                CollapsibleSectionCard(
                    title = "Meditative & Binaural Audio",
                    icon = Icons.Default.MusicNote,
                    badgeText = state.ambient.preset.label.takeIf { state.ambient.preset != AmbientPreset.NONE },
                    collapsible = useCollapsibleButtons,
                    expanded = !useCollapsibleButtons || expandedSectionId == "audio",
                    onToggle = { expandedSectionId = if (expandedSectionId == "audio") null else "audio" }
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AmbientPreset.entries.forEach { preset ->
                            SelectablePill(
                                label = preset.label,
                                selected = state.ambient.preset == preset,
                                onClick = {
                                    if (preset == AmbientPreset.CUSTOM && state.ambient.customUri == null) {
                                        onPickCustomAudio()
                                    } else {
                                        viewModel.setAmbientPreset(preset)
                                    }
                                }
                            )
                        }
                    }

                    if (state.ambient.preset != AmbientPreset.NONE) {
                        LabeledSlider(
                            label = "Audio Volume",
                            valueText = "${state.ambient.volume.roundToInt()}%",
                            value = state.ambient.volume,
                            range = 5f..100f,
                            onValueChange = { viewModel.setAmbientVolume(it) }
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            InlineCheck("Smooth Fade In/Out", state.ambient.fadeEdges) {
                                viewModel.setAmbientFadeEdges(it)
                            }
                            CompactSecondaryButton(
                                text = if (state.isAuditioningAudio) "Stop Audio" else "Test Audio",
                                onClick = { viewModel.toggleAuditionAudio() }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CompactGhostButton("Upload MP3 / WAV", onClick = onPickCustomAudio)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = state.ambient.customDisplayName.ifBlank { "No custom file" },
                            color = TextMuted,
                            fontSize = 10.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                }
                if (sectionFilter == InspectorSectionFilter.ALL || sectionFilter == InspectorSectionFilter.FONT_STYLE) {
                // 8. Typography, Position & Custom Fonts
                CollapsibleSectionCard(
                    title = "Typography & Position",
                    icon = Icons.Default.TextFields,
                    badgeText = "${state.style.fontSizePx.roundToInt()}px",
                    collapsible = useCollapsibleButtons,
                    expanded = !useCollapsibleButtons || expandedSectionId == "typography",
                    onToggle = { expandedSectionId = if (expandedSectionId == "typography") null else "typography" }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Font Family", color = TextMuted, fontSize = 11.sp)
                        CompactSecondaryButton("+ Import .ttf / .otf", onClick = onPickCustomFont)
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        state.availableFonts.forEach { font ->
                            SelectablePill(
                                label = font.displayName,
                                selected = state.style.fontId == font.id,
                                onClick = { viewModel.setFontId(font.id) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        InlineCheck("Bold", state.style.isBold) { viewModel.setBold(it) }
                        InlineCheck("Italic", state.style.isItalic) { viewModel.setItalic(it) }
                        InlineCheck("Dim BG", state.style.dimBackground) { viewModel.setDimBackground(it) }
                    }

                    LabeledSlider(
                        label = "Font Size",
                        valueText = "${state.style.fontSizePx.roundToInt()}px",
                        value = state.style.fontSizePx,
                        range = 48f..240f,
                        onValueChange = { viewModel.setFontSize(it) }
                    )

                    LabeledSlider(
                        label = "Horizontal Position (X)",
                        valueText = "${state.style.posXPercent.roundToInt()}%",
                        value = state.style.posXPercent,
                        range = 10f..90f,
                        onValueChange = { viewModel.setPosX(it) }
                    )

                    LabeledSlider(
                        label = if (state.focus.enabled) "Fine Vertical Offset" else "Vertical Position (Y)",
                        valueText = "${state.style.posYPercent.roundToInt()}%",
                        value = state.style.posYPercent,
                        range = 10f..90f,
                        onValueChange = { viewModel.setPosY(it) }
                    )

                    LabeledSlider(
                        label = "Drop Shadow",
                        valueText = "${state.style.shadowStrength.roundToInt()}%",
                        value = state.style.shadowStrength,
                        range = 0f..100f,
                        onValueChange = { viewModel.setShadowStrength(it) }
                    )

                    LabeledSlider(
                        label = "Caption Box Width (Line Wrap)",
                        valueText = "${state.style.maxWidthPercent.roundToInt()}%",
                        value = state.style.maxWidthPercent,
                        range = 25f..94f,
                        onValueChange = { viewModel.updateCaptionMaxWidth(it) }
                    )

                    LabeledSlider(
                        label = "Caption Rotation",
                        valueText = "${state.style.rotationDeg.roundToInt()}°",
                        value = state.style.rotationDeg,
                        range = -180f..180f,
                        onValueChange = { viewModel.updateCaptionRotation(it) }
                    )

                    LabeledSlider(
                        label = "Letter Spacing",
                        valueText = "${"%.2f".format(state.style.letterSpacingEm)}em",
                        value = state.style.letterSpacingEm,
                        range = -0.06f..0.20f,
                        onValueChange = { viewModel.setLetterSpacing(it) }
                    )
                }

                }
                if (sectionFilter == InspectorSectionFilter.ALL || sectionFilter == InspectorSectionFilter.TRANSITIONS) {
                // 9. Clip Transitions
                CollapsibleSectionCard(
                    title = "Clip Transitions",
                    icon = Icons.Default.AutoFixHigh,
                    badgeText = state.transitionType.label.takeIf { state.transitionType != TransitionType.NONE },
                    collapsible = useCollapsibleButtons,
                    expanded = !useCollapsibleButtons || expandedSectionId == "transitions",
                    onToggle = { expandedSectionId = if (expandedSectionId == "transitions") null else "transitions" }
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TransitionType.entries.forEach { tType ->
                            SelectablePill(
                                label = tType.label,
                                selected = state.transitionType == tType,
                                onClick = { viewModel.setTransitionType(tType) }
                            )
                        }
                    }

                    if (state.transitionType != TransitionType.NONE) {
                        LabeledSlider(
                            label = "Transition Speed",
                            valueText = "${state.transitionDurationMs}ms",
                            value = state.transitionDurationMs.toFloat(),
                            range = 80f..500f,
                            onValueChange = { viewModel.setTransitionDurationMs(it.roundToLong()) }
                        )
                    }
                }

                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    wmColorPickerTargetId?.let { targetId ->
        val wmNow = state.watermarks.firstOrNull { it.id == targetId }
        if (wmNow != null) {
            CustomColorPickerDialog(
                title = "Watermark Custom Color",
                initialColorArgb = wmNow.colorArgb,
                onDismiss = { wmColorPickerTargetId = null },
                onConfirm = { argb ->
                    viewModel.updateWatermark(targetId) { it.copy(colorArgb = argb) }
                    wmColorPickerTargetId = null
                }
            )
        } else {
            wmColorPickerTargetId = null
        }
    }

    bgColorPickerSlot?.let { slot ->
        CustomColorPickerDialog(
            title = if (slot == 1) "Canvas Background Color" else "Canvas Gradient End Color",
            initialColorArgb = if (slot == 1) state.canvasBackground.colorArgb else state.canvasBackground.gradientEndArgb,
            onDismiss = { bgColorPickerSlot = null },
            onConfirm = { argb ->
                if (slot == 1) viewModel.setCanvasBackgroundColor(argb)
                else viewModel.setCanvasBackgroundGradientEnd(argb)
                bgColorPickerSlot = null
            }
        )
    }

    if (showSavePresetDialog) {
        SaveStylePresetDialog(
            suggestedName = "My Style #${state.savedPresets.count { !it.isBuiltIn } + 1}",
            onDismiss = { showSavePresetDialog = false },
            onSave = { name ->
                viewModel.saveCurrentStyleAsPreset(name)
                showSavePresetDialog = false
            }
        )
    }
}

@Composable
private fun FilmoraTextTemplateCard(
    template: TextTemplatePreset,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = Color(template.accentColorArgb ?: COLOR_PINK_ARGB)
    val fontFamily = if (template.preferredFontId == "system_sans") FontFamily.SansSerif else FontFamily.Serif
    val fontWeight = if (template.isBold) FontWeight.ExtraBold else FontWeight.SemiBold
    val fontStyle = if (template.isItalic) FontStyle.Italic else FontStyle.Normal

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF1A1B24), Color(0xFF101118))
                    )
                )
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) Color.White else BorderDark,
                    shape = RoundedCornerShape(10.dp)
                )
                .padding(horizontal = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            when (template.designStyle) {
                TextDesignStyle.NEON -> {
                    Box(
                        modifier = Modifier
                            .size(width = 92.dp, height = 28.dp)
                            .background(
                                Brush.radialGradient(
                                    listOf(accent.copy(alpha = 0.42f), Color.Transparent)
                                )
                            )
                    )
                    Text(
                        text = template.sampleText,
                        color = Color.White,
                        fontSize = 18.sp,
                        fontFamily = fontFamily,
                        fontWeight = fontWeight,
                        fontStyle = fontStyle,
                        maxLines = 1,
                        style = TextStyle(
                            shadow = Shadow(color = accent, offset = Offset.Zero, blurRadius = 18f)
                        )
                    )
                }

                TextDesignStyle.INFLATED_3D -> {
                    Text(
                        text = template.sampleText,
                        color = Color(0xFF5A173B),
                        fontSize = 18.sp,
                        fontFamily = fontFamily,
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                        modifier = Modifier.offset(x = 0.dp, y = 2.5.dp)
                    )
                    Text(
                        text = template.sampleText,
                        fontSize = 18.sp,
                        fontFamily = fontFamily,
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                        style = TextStyle(
                            brush = Brush.verticalGradient(
                                listOf(Color(0xFFFFD8EC), accent, Color(0xFFB32F74))
                            ),
                            shadow = Shadow(color = Color.Black.copy(alpha = 0.55f), offset = Offset(0f, 4f), blurRadius = 8f)
                        )
                    )
                }

                TextDesignStyle.TV_RETRO -> {
                    Text(
                        text = template.sampleText,
                        color = Color(0xCC22F0FF),
                        fontSize = 17.sp,
                        fontFamily = fontFamily,
                        fontWeight = fontWeight,
                        maxLines = 1,
                        modifier = Modifier.offset(x = (-2).dp, y = 0.dp)
                    )
                    Text(
                        text = template.sampleText,
                        color = Color(0xCCFF3484),
                        fontSize = 17.sp,
                        fontFamily = fontFamily,
                        fontWeight = fontWeight,
                        maxLines = 1,
                        modifier = Modifier.offset(x = 2.dp, y = 0.5.dp)
                    )
                    Text(
                        text = template.sampleText,
                        color = Color.White,
                        fontSize = 17.sp,
                        fontFamily = fontFamily,
                        fontWeight = fontWeight,
                        maxLines = 1
                    )
                }

                TextDesignStyle.LUMINESCENT -> {
                    Box(
                        modifier = Modifier
                            .size(width = 104.dp, height = 34.dp)
                            .background(
                                Brush.radialGradient(
                                    listOf(accent.copy(alpha = 0.34f), Color.Transparent)
                                )
                            )
                    )
                    Text(
                        text = template.sampleText,
                        color = Color(0xFFF3F8FF),
                        fontSize = 16.sp,
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        style = TextStyle(
                            shadow = Shadow(color = accent, offset = Offset.Zero, blurRadius = 22f)
                        )
                    )
                }

                TextDesignStyle.LOVE_HEARTS -> {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = template.sampleText,
                            color = accent,
                            fontSize = 20.sp,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Bold,
                            fontStyle = FontStyle.Italic,
                            maxLines = 1,
                            modifier = Modifier.offset(x = 1.dp, y = 1.dp),
                            style = TextStyle(
                                shadow = Shadow(color = accent, offset = Offset.Zero, blurRadius = 14f)
                            )
                        )
                        Text(
                            text = template.sampleText,
                            color = Color.White,
                            fontSize = 20.sp,
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Bold,
                            fontStyle = FontStyle.Italic,
                            maxLines = 1
                        )
                        Text(
                            text = "\uD83D\uDC97",
                            fontSize = 11.sp,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset(x = 12.dp, y = (-6).dp)
                        )
                    }
                }

                TextDesignStyle.HIGHLIGHT_BOX -> {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(accent)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = template.sampleText,
                            color = Color(0xFF130B12),
                            fontSize = 14.sp,
                            fontFamily = fontFamily,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1
                        )
                    }
                }

                TextDesignStyle.GLASS_PILL -> {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = 0.12f))
                            .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = template.sampleText,
                            color = Color.White,
                            fontSize = 14.sp,
                            fontFamily = fontFamily,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }

                TextDesignStyle.GRADIENT -> {
                    val g = template.gradientTheme ?: TextGradientTheme.PINK_LAVENDER
                    Text(
                        text = template.sampleText,
                        fontSize = 18.sp,
                        fontFamily = fontFamily,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        style = TextStyle(
                            brush = Brush.horizontalGradient(
                                listOf(Color(g.startArgb), Color(g.midArgb), Color(g.endArgb))
                            )
                        )
                    )
                }

                TextDesignStyle.DEPTH_3D -> {
                    Text(
                        text = template.sampleText,
                        color = accent.copy(alpha = 0.72f),
                        fontSize = 18.sp,
                        fontFamily = fontFamily,
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                        modifier = Modifier.offset(x = 2.5.dp, y = 3.dp)
                    )
                    Text(
                        text = template.sampleText,
                        color = Color.White,
                        fontSize = 18.sp,
                        fontFamily = fontFamily,
                        fontWeight = FontWeight.Black,
                        maxLines = 1
                    )
                }

                TextDesignStyle.OUTLINE -> {
                    Text(
                        text = template.sampleText,
                        color = Color.Black,
                        fontSize = 17.sp,
                        fontFamily = fontFamily,
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                        modifier = Modifier.offset(x = 1.5.dp, y = 1.5.dp)
                    )
                    Text(
                        text = template.sampleText,
                        color = accent,
                        fontSize = 17.sp,
                        fontFamily = fontFamily,
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                        style = TextStyle(
                            shadow = Shadow(color = Color.Black, offset = Offset(0f, 2f), blurRadius = 4f)
                        )
                    )
                }

                TextDesignStyle.HOLLOW_NEON -> {
                    Box(
                        modifier = Modifier
                            .size(width = 88.dp, height = 28.dp)
                            .background(Brush.radialGradient(listOf(accent.copy(alpha = 0.35f), Color.Transparent)))
                    )
                    Text(
                        text = template.sampleText,
                        color = accent,
                        fontSize = 19.sp,
                        fontFamily = fontFamily,
                        fontWeight = FontWeight.Black,
                        fontStyle = fontStyle,
                        maxLines = 1,
                        style = TextStyle(shadow = Shadow(color = accent, offset = Offset.Zero, blurRadius = 18f))
                    )
                    Text(
                        text = template.sampleText,
                        color = Color(0xFF13141C),
                        fontSize = 18.sp,
                        fontFamily = fontFamily,
                        fontWeight = FontWeight.Bold,
                        fontStyle = fontStyle,
                        maxLines = 1
                    )
                }

                TextDesignStyle.RAINBOW_NEON -> {
                    Box(
                        modifier = Modifier
                            .size(width = 96.dp, height = 30.dp)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color(0x44FF4FD8), Color(0x44FFD166), Color(0x4447E8FF))
                                )
                            )
                    )
                    Text(
                        text = template.sampleText,
                        fontSize = 19.sp,
                        fontFamily = fontFamily,
                        fontWeight = FontWeight.Black,
                        fontStyle = fontStyle,
                        maxLines = 1,
                        style = TextStyle(
                            brush = Brush.horizontalGradient(
                                listOf(Color(0xFFFF4FD8), Color(0xFFFFE066), Color(0xFF5CE8B5), Color(0xFF47E8FF))
                            ),
                            shadow = Shadow(color = Color(0xFFFF4FD8), offset = Offset.Zero, blurRadius = 16f)
                        )
                    )
                }

                TextDesignStyle.GOLD_CHROME -> {
                    Text(
                        text = template.sampleText,
                        fontSize = 18.sp,
                        fontFamily = fontFamily,
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                        style = TextStyle(
                            brush = Brush.verticalGradient(
                                listOf(Color(0xFFFFFCE0), Color(0xFFFFD866), Color(0xFF9C5E0E), Color(0xFFFFE58A))
                            ),
                            shadow = Shadow(color = Color(0xAAFFCA4B), offset = Offset(0f, 2f), blurRadius = 12f)
                        )
                    )
                }

                TextDesignStyle.SILVER_CHROME -> {
                    Text(
                        text = template.sampleText,
                        fontSize = 18.sp,
                        fontFamily = fontFamily,
                        fontWeight = FontWeight.Black,
                        fontStyle = fontStyle,
                        maxLines = 1,
                        style = TextStyle(
                            brush = Brush.verticalGradient(
                                listOf(Color.White, Color(0xFFC8E9FF), Color(0xFF394863), Color(0xFFECF4FF))
                            ),
                            shadow = Shadow(color = Color(0x998CE0FF), offset = Offset(0f, 2f), blurRadius = 12f)
                        )
                    )
                }

                TextDesignStyle.FIRE_EMBERS -> {
                    Box(
                        modifier = Modifier
                            .size(width = 92.dp, height = 30.dp)
                            .background(Brush.radialGradient(listOf(Color(0x55FF5E1A), Color.Transparent)))
                    )
                    Text(
                        text = template.sampleText,
                        fontSize = 19.sp,
                        fontFamily = fontFamily,
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                        style = TextStyle(
                            brush = Brush.verticalGradient(
                                listOf(Color(0xFFFFFBE0), Color(0xFFFFC93C), Color(0xFFFF5E1A), Color(0xFFC8142E))
                            ),
                            shadow = Shadow(color = Color(0xFFFF4500), offset = Offset.Zero, blurRadius = 18f)
                        )
                    )
                }

                TextDesignStyle.DOUBLE_OUTLINE -> {
                    Text(
                        text = template.sampleText,
                        color = Color.Black,
                        fontSize = 19.sp,
                        fontFamily = fontFamily,
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                        modifier = Modifier.offset(x = 2.dp, y = 2.dp)
                    )
                    Text(
                        text = template.sampleText,
                        color = Color.White,
                        fontSize = 19.sp,
                        fontFamily = fontFamily,
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                        modifier = Modifier.offset(x = 0.8.dp, y = 0.8.dp)
                    )
                    Text(
                        text = template.sampleText,
                        color = accent,
                        fontSize = 19.sp,
                        fontFamily = fontFamily,
                        fontWeight = FontWeight.Black,
                        maxLines = 1
                    )
                }

                TextDesignStyle.GLITCH_CYBER -> {
                    Text(
                        text = template.sampleText,
                        color = Color(0xDD00F5FF),
                        fontSize = 18.sp,
                        fontFamily = fontFamily,
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                        modifier = Modifier.offset(x = (-2.5).dp, y = (-0.5).dp)
                    )
                    Text(
                        text = template.sampleText,
                        color = Color(0xDDFF1C80),
                        fontSize = 18.sp,
                        fontFamily = fontFamily,
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                        modifier = Modifier.offset(x = 2.5.dp, y = 0.5.dp)
                    )
                    Text(
                        text = template.sampleText,
                        color = Color.White,
                        fontSize = 18.sp,
                        fontFamily = fontFamily,
                        fontWeight = FontWeight.Black,
                        maxLines = 1
                    )
                }

                TextDesignStyle.SOFT_EDITORIAL -> {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color(0xCC0A0A0E))
                            .border(1.dp, accent.copy(alpha = 0.8f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = template.sampleText,
                            color = Color.White,
                            fontSize = 15.sp,
                            fontFamily = FontFamily.Serif,
                            fontStyle = FontStyle.Italic,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }

                TextDesignStyle.CLEAN -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = template.sampleText,
                            color = Color.White,
                            fontSize = 15.sp,
                            fontFamily = fontFamily,
                            fontWeight = fontWeight,
                            maxLines = 1
                        )
                        if (template.animationType == TextAnimationType.TYPEWRITER) {
                            Spacer(Modifier.width(2.dp))
                            Box(
                                modifier = Modifier
                                    .width(2.dp)
                                    .height(16.dp)
                                    .background(PinkAccent)
                            )
                        }
                    }
                }
            }
        }

        Text(
            text = template.label,
            color = if (selected) Color.White else TextMuted,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}


@Composable
private fun BodyVfxPreviewCard(
    vfx: BodyVfxType,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (accent, badgeIcon, subtitle) = when (vfx) {
        BodyVfxType.NEON_HEART -> Triple(Color(0xFFFF4FD8), "\uD83D\uDC97", "Electric Heart")
        BodyVfxType.BODY_OUTLINE -> Triple(Color(0xFF7EE8FA), "\u26A1", "Body Outline")
        BodyVfxType.RADIAL_ENERGY -> Triple(Color(0xFF6BA8FF), "\uD83D\uDCA5", "Energy Pulse")
        BodyVfxType.GLOW_WINGS -> Triple(Color(0xFFFFE08A), "\u2728", "Light Wings")
        BodyVfxType.HEART_AURA -> Triple(Color(0xFFFF7BAC), "\uD83D\uDC96", "Heart Sparks")
        BodyVfxType.HYPNO_SPIRAL_ELECTRIC -> Triple(Color(0xFFFF4FD8), "\uD83C\uDF00", "Electric Spiral")
        BodyVfxType.HYPNO_HEART_TUNNEL -> Triple(Color(0xFFFF5EBF), "\uD83D\uDC9E", "Heart Tunnel")
        BodyVfxType.HYPNO_PULSE_RINGS -> Triple(Color(0xFF7EE8FA), "\u26A1", "Hypno Rings")
        BodyVfxType.HYPNO_VORTEX_PORTAL -> Triple(Color(0xFFB98BFF), "\uD83D\uDD2E", "Vortex Portal")
        BodyVfxType.HYPNO_RAINBOW_SPIRAL -> Triple(Color(0xFFFF4FD8), "\uD83C\uDF08", "Rainbow Spiral")
        BodyVfxType.NONE -> Triple(PinkAccent, "", "")
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable { onClick() },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (vfx == BodyVfxType.HYPNO_RAINBOW_SPIRAL) {
                        Brush.sweepGradient(
                            colors = listOf(
                                Color(0x66FF4FD8),
                                Color(0x66FFD166),
                                Color(0x665CE8B5),
                                Color(0x6647E8FF),
                                Color(0x66A77BFF),
                                Color(0x66FF4FD8)
                            )
                        )
                    } else {
                        Brush.radialGradient(
                            colors = listOf(accent.copy(alpha = 0.34f), Color(0xFF12131B))
                        )
                    }
                )
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) Color.White else BorderDark,
                    shape = RoundedCornerShape(10.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(badgeIcon, fontSize = 20.sp)
                Text(
                    text = subtitle,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    style = TextStyle(
                        shadow = Shadow(color = accent, offset = Offset.Zero, blurRadius = 14f)
                    )
                )
            }
        }
        Text(
            text = vfx.label,
            color = if (selected) Color.White else TextMuted,
            fontSize = 10.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun StylePresetChip(
    preset: StylePreset,
    selected: Boolean,
    onApply: () -> Unit,
    onDelete: (() -> Unit)?
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) PinkAccent.copy(alpha = 0.22f) else BgDark)
            .border(1.dp, if (selected) PinkAccent else BorderDark, RoundedCornerShape(8.dp))
            .clickable { onApply() }
            .padding(horizontal = 9.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(Color(preset.accentColorArgb))
                .border(0.5.dp, Color.White.copy(alpha = 0.35f), CircleShape)
        )
        Text(
            text = preset.name,
            color = if (selected) PinkAccent else TextPrimary,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (onDelete != null) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Delete preset",
                tint = TextMuted,
                modifier = Modifier
                    .size(14.dp)
                    .clickable { onDelete() }
            )
        }
    }
}

@Composable
private fun SaveStylePresetDialog(
    suggestedName: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var name by remember { mutableStateOf(suggestedName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PanelDark,
        title = {
            Text(
                text = "Save Style Preset",
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Saves your current font, text design & animation, X/Y position, accent color, focus point, hypno overlay, clip transition, and ambient audio.",
                    color = TextMuted,
                    fontSize = 12.sp
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(28) },
                    singleLine = true,
                    placeholder = { Text("e.g. Pink Hypno Reels", fontSize = 13.sp, color = TextMuted) },
                    textStyle = TextStyle(color = TextPrimary, fontSize = 13.sp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PinkAccent,
                        unfocusedBorderColor = BorderDark,
                        focusedContainerColor = BgDark,
                        unfocusedContainerColor = BgDark
                    ),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextMuted)
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(name) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = PinkAccent,
                    contentColor = Color(0xFF130B12)
                )
            ) {
                Text("Save Preset", fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun CollapsibleSectionCard(
    title: String,
    icon: ImageVector,
    badgeText: String?,
    collapsible: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit
) {
    val activeAccent = expanded || badgeText != null
    Surface(
        color = PanelAlt,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (expanded && collapsible) PinkAccent.copy(alpha = 0.7f) else BorderDark)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (collapsible) Modifier.clickable { onToggle() } else Modifier)
                    .padding(horizontal = 10.dp, vertical = if (collapsible) 9.dp else 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (activeAccent) PinkAccent.copy(alpha = 0.18f) else BgDark)
                            .border(
                                1.dp,
                                if (activeAccent) PinkAccent.copy(alpha = 0.65f) else BorderDark,
                                RoundedCornerShape(7.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (activeAccent) PinkAccent else TextMuted,
                            modifier = Modifier.size(15.dp)
                        )
                    }

                    Text(
                        text = title,
                        color = if (expanded) Color.White else TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (!badgeText.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(PinkAccent.copy(alpha = 0.16f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = badgeText,
                                color = PinkAccent,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (collapsible) {
                        Icon(
                            imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = if (expanded) "Collapse" else "Expand",
                            tint = if (expanded) PinkAccent else TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 11.dp, end = 11.dp, bottom = 11.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    content()
                }
            }
        }
    }
}

@Composable
private fun SelectablePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(if (selected) PinkAccent.copy(alpha = 0.2f) else BgDark)
            .border(1.dp, if (selected) PinkAccent else BorderDark, RoundedCornerShape(7.dp))
            .clickable { onClick() }
            .padding(horizontal = 9.dp, vertical = 5.dp)
    ) {
        Text(
            text = label,
            color = if (selected) PinkAccent else TextMuted,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun ColorSwatchDot(
    colorArgb: Int,
    selected: Boolean,
    sizeDp: Int = 24,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(Color(colorArgb))
            .border(
                width = if (selected) 2.5.dp else 1.dp,
                color = if (selected) PinkAccent else Color.White.copy(alpha = 0.3f),
                shape = CircleShape
            )
            .clickable { onClick() }
    )
}

@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = TextMuted, fontSize = 11.sp)
            Text(valueText, color = TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = PinkAccent, activeTrackColor = PinkAccent),
            modifier = Modifier.height(26.dp)
        )
    }
}

@Composable
private fun InlineCheck(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(checkedColor = PinkAccent),
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text(label, color = TextMuted, fontSize = 11.sp)
    }
}
