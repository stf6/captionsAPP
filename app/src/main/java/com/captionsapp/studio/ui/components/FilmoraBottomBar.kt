package com.captionsapp.studio.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.BrandingWatermark
import androidx.compose.material.icons.filled.CropRotate
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Flare
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Title
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.captionsapp.studio.model.AmbientPreset
import com.captionsapp.studio.model.AspectRatioOption
import com.captionsapp.studio.model.CanvasBackgroundType
import com.captionsapp.studio.model.EditorUiState
import com.captionsapp.studio.model.HypnoOverlayType
import com.captionsapp.studio.model.TransitionType
import com.captionsapp.studio.model.VideoClip
import com.captionsapp.studio.model.aspectRatioDisplayLabel
import com.captionsapp.studio.model.isDepthMaskActive
import com.captionsapp.studio.ui.theme.BgDark
import com.captionsapp.studio.ui.theme.BorderDark
import com.captionsapp.studio.ui.theme.PanelAlt
import com.captionsapp.studio.ui.theme.PanelDark
import com.captionsapp.studio.ui.theme.PinkAccent
import com.captionsapp.studio.ui.theme.TextMuted
import com.captionsapp.studio.ui.theme.TextPrimary

enum class FilmoraTool(val label: String, val drawerTitle: String, val icon: ImageVector) {
    CLIPS("Clips", "Clips & Trim", Icons.Default.ContentCut),
    CANVAS("Edit/BG", "Canvas & Clip Edit", Icons.Default.CropRotate),
    TEXT("Text", "Text Studio", Icons.Default.Title),
    TEMPLATES("Templates", "Text Templates & FX", Icons.Default.AutoAwesome),
    WATERMARK("Watermark", "Watermarks", Icons.Default.BrandingWatermark),
    DEPTH_FX("Depth FX", "Depth Mask & Body VFX", Icons.Default.Person),
    HYPNO("Hypno", "Hypno & Center Focus", Icons.Default.Flare),
    VOICE_AI("Voice AI", "Whisper Voice-to-Caption", Icons.Default.Mic),
    AUDIO("Audio", "Audio & Binaural Studio", Icons.Default.MusicNote),
    PRESETS("Presets", "Style Presets", Icons.Default.Bookmarks),
    TRANSITIONS("Cut FX", "Clip Transitions", Icons.Default.AutoFixHigh),
    FORMAT("Format", "Canvas Format & Export", Icons.Default.AspectRatio)
}

enum class TextDrawerSubTab(val label: String) {
    SCRIPT("Script"),
    TEMPLATE("Template"),
    STYLE("Font & Style")
}

// Filmora-style Scrollable Bottom Icon Toolbar
@Composable
fun FilmoraBottomToolbar(
    state: EditorUiState,
    activeTool: FilmoraTool?,
    onSelectTool: (FilmoraTool) -> Unit,
    modifier: Modifier = Modifier
) {
    val depthActive = isDepthMaskActive(state.depth)
    val hypnoActive = state.hypno.type != HypnoOverlayType.NONE || state.focus.enabled
    val voiceActive = state.voice.sourceUri != null
    val audioActive = state.ambient.preset != AmbientPreset.NONE
    val transActive = state.transitionType != TransitionType.NONE

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = Color(0xFF0C0C11),
        border = BorderStroke(1.dp, BorderDark),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilmoraTool.entries.forEach { tool ->
                val selected = activeTool == tool
                val hasActiveDot = when (tool) {
                    FilmoraTool.DEPTH_FX -> depthActive
                    FilmoraTool.HYPNO -> hypnoActive
                    FilmoraTool.VOICE_AI -> voiceActive
                    FilmoraTool.AUDIO -> audioActive
                    FilmoraTool.TRANSITIONS -> transActive
                    FilmoraTool.WATERMARK -> state.watermarks.any { it.enabled && it.text.isNotBlank() }
                    FilmoraTool.CANVAS -> state.canvasBackground.type != CanvasBackgroundType.BLACK
                    FilmoraTool.CLIPS -> state.clips.isNotEmpty()
                    else -> false
                }

                Box(
                    modifier = Modifier
                        .width(60.dp)
                        .height(52.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) PinkAccent.copy(alpha = 0.22f) else PanelDark)
                        .border(
                            width = 1.dp,
                            color = if (selected) PinkAccent else BorderDark,
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable { onSelectTool(tool) }
                        .padding(horizontal = 4.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (hasActiveDot) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(2.dp)
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(PinkAccent)
                        )
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = tool.icon,
                            contentDescription = tool.label,
                            tint = if (selected) PinkAccent else TextPrimary,
                            modifier = Modifier.size(19.dp)
                        )
                        Text(
                            text = tool.label,
                            color = if (selected) PinkAccent else TextMuted,
                            fontSize = 9.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

// Filmora-style Drawer Header Bar ('X' | Title or Sub-Tabs | '✓')
@Composable
fun FilmoraToolDrawerHeader(
    title: String,
    textSubTab: TextDrawerSubTab?,
    onSelectTextSubTab: (TextDrawerSubTab) -> Unit,
    onClose: () -> Unit
) {
    Surface(
        color = PanelDark,
        border = BorderStroke(1.dp, BorderDark),
        shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(PanelAlt)
                        .border(1.dp, BorderDark, RoundedCornerShape(7.dp))
                        .clickable { onClose() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close tool", tint = TextPrimary, modifier = Modifier.size(16.dp))
                }

                Text(
                    text = title,
                    color = TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )

                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(PinkAccent.copy(alpha = 0.22f))
                        .border(1.dp, PinkAccent, RoundedCornerShape(7.dp))
                        .clickable { onClose() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Check, contentDescription = "Done", tint = PinkAccent, modifier = Modifier.size(16.dp))
                }
            }

            // Filmora-style inline sub-tabs when editing Text (Script | Template | Font & Style)
            if (textSubTab != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF121218))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextDrawerSubTab.entries.forEach { tab ->
                        val active = tab == textSubTab
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onSelectTextSubTab(tab) }
                                .padding(horizontal = 12.dp, vertical = 3.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = tab.label,
                                color = if (active) Color.White else TextMuted,
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                            )
                            Spacer(Modifier.height(3.dp))
                            Box(
                                modifier = Modifier
                                    .width(24.dp)
                                    .height(2.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (active) PinkAccent else Color.Transparent)
                            )
                        }
                    }
                }
            }
        }
    }
}

// Filmora-style Format & Export Settings Sheet
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FormatSettingsSheet(
    state: EditorUiState,
    firstClip: VideoClip?,
    onSelectAspectRatio: (AspectRatioOption) -> Unit,
    onSelectExportQuality: (Int) -> Unit,
    onKeepAudioChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = PanelDark,
        shape = RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp),
        border = BorderStroke(1.dp, BorderDark)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "CANVAS ASPECT RATIO",
                    color = Color(0xFFE4E4EE),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AspectRatioOption.entries.forEach { opt ->
                        val selected = state.aspectRatio == opt
                        val label = if (opt == AspectRatioOption.ORIGINAL) {
                            aspectRatioDisplayLabel(opt, firstClip)
                        } else {
                            opt.label
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (selected) PinkAccent.copy(alpha = 0.22f) else BgDark)
                                .border(1.dp, if (selected) PinkAccent else BorderDark, RoundedCornerShape(9.dp))
                                .clickable { onSelectAspectRatio(opt) }
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = label,
                                color = if (selected) PinkAccent else TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "MP4 EXPORT QUALITY",
                    color = Color(0xFFE4E4EE),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.6.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        720 to "720p HD",
                        1080 to "1080p Full HD",
                        2160 to "4K Ultra"
                    ).forEach { (px, label) ->
                        val selected = state.exportConfig.shortSidePx == px
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (selected) PinkAccent.copy(alpha = 0.22f) else BgDark)
                                .border(1.dp, if (selected) PinkAccent else BorderDark, RoundedCornerShape(9.dp))
                                .clickable { onSelectExportQuality(px) }
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = label,
                                color = if (selected) PinkAccent else TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(PanelAlt)
                    .border(1.dp, BorderDark, RoundedCornerShape(10.dp))
                    .clickable { onKeepAudioChanged(!state.exportConfig.keepClipAudio) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Keep Original Clip Audio", color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("Include original sound from video clips in preview & export", color = TextMuted, fontSize = 10.sp)
                }
                Checkbox(
                    checked = state.exportConfig.keepClipAudio,
                    onCheckedChange = onKeepAudioChanged,
                    colors = CheckboxDefaults.colors(checkedColor = PinkAccent)
                )
            }
        }
    }
}
