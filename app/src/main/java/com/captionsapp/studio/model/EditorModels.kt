package com.captionsapp.studio.model

import android.graphics.Bitmap
import android.net.Uri
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

const val COLOR_WHITE_ARGB: Int = 0xFFFFFFFF.toInt()
const val COLOR_PINK_ARGB: Int = 0xFFF47AD4.toInt()

enum class AspectRatioOption(val label: String, val wRatio: Int, val hRatio: Int) {
    R9_16("9:16 Reels", 9, 16),
    R4_5("4:5 Portrait", 4, 5),
    R3_4("3:4 Editorial", 3, 4),
    R1_1("1:1 Square", 1, 1),
    R4_3("4:3 Classic", 4, 3),
    R16_9("16:9 YouTube", 16, 9),
    R21_9("21:9 Cinema", 21, 9);

    val floatRatio: Float get() = wRatio.toFloat() / hRatio.toFloat()

    fun dimensionsForShortSide(shortSide: Int): Pair<Int, Int> {
        val rawW: Double
        val rawH: Double
        if (wRatio <= hRatio) {
            rawW = shortSide.toDouble()
            rawH = shortSide.toDouble() * hRatio / wRatio
        } else {
            rawH = shortSide.toDouble()
            rawW = shortSide.toDouble() * wRatio / hRatio
        }
        return makeEven(rawW.roundToInt()) to makeEven(rawH.roundToInt())
    }

    private fun makeEven(n: Int): Int {
        val clamped = max(16, n)
        return if (clamped % 2 == 0) clamped else clamped - 1
    }
}

enum class SplitMode(val label: String, val wordsPerClip: Int) {
    ONE("1 word / clip", 1),
    TWO("2 words / clip", 2),
    THREE("3 words / clip", 3),
    FOUR("4 words / clip", 4),
    LINES("1 line / clip", 0)
}

enum class TextCaseMode(val label: String) {
    AS_IS("As typed"),
    LOWER("lowercase"),
    UPPER("UPPERCASE")
}

enum class TransitionType(val label: String) {
    NONE("Hard Cut"),
    DIP_BLACK("Soft Black Dip"),
    WHITE_FLASH("White Glow Flash"),
    PINK_FLASH("Pink Glow Flash")
}

enum class FocusMode(val label: String) {
    EMOJI("iOS Style Emoji"),
    DOT("Glowing Dot"),
    RING("Concentric Ring")
}

enum class PaintMode {
    TOGGLE_ACCENT,
    BRUSH
}

enum class HypnoOverlayType(val label: String, val shaderId: Int) {
    NONE("None", 0),
    SPIRAL("Hypno Spiral", 1),
    RINGS("Pulse Rings", 2),
    VORTEX("Vortex Tunnel", 3),
    MANDALA("Sacred Mandala", 4),
    AURA("Dreamy Aura", 5)
}

enum class HypnoBlendMode(val label: String, val shaderId: Int) {
    SCREEN("Screen (Glow)", 0),
    OVERLAY("Overlay", 1),
    SOFT_LIGHT("Soft Light", 2),
    LIGHTEN("Lighten", 3),
    NORMAL("Normal", 4)
}

data class HypnoOverlayConfig(
    val type: HypnoOverlayType = HypnoOverlayType.NONE,
    val blendMode: HypnoBlendMode = HypnoBlendMode.SCREEN,
    val opacity: Float = 36f,
    val speed: Float = 1.0f,
    val density: Int = 6,
    val colorArgb: Int = COLOR_PINK_ARGB,
    val reverse: Boolean = false
)

enum class AmbientPreset(val label: String) {
    NONE("None (Silent)"),
    PAD_432("432Hz Pad"),
    THETA_6HZ("Theta 6Hz Binaural"),
    ALPHA_10HZ("Alpha 10Hz Focus"),
    CRYSTAL_BOWLS("Crystal Bowls"),
    PINK_RAIN("Pink Rain & Drone"),
    CUSTOM("Custom Audio")
}

data class AmbientAudioConfig(
    val preset: AmbientPreset = AmbientPreset.NONE,
    val volume: Float = 45f,
    val fadeEdges: Boolean = true,
    val customUri: Uri? = null,
    val customDisplayName: String = ""
)

data class FontOption(
    val id: String,
    val displayName: String,
    val assetPath: String? = null,
    val customFilePath: String? = null,
    val isSerif: Boolean = true
)

val BUILTIN_FONTS: List<FontOption> = listOf(
    FontOption("libre_baskerville", "Libre Baskerville", assetPath = "fonts/LibreBaskerville-Regular.ttf", isSerif = true),
    FontOption("playfair", "Playfair Display", assetPath = "fonts/PlayfairDisplay-Regular.ttf", isSerif = true),
    FontOption("dm_serif", "DM Serif Display", assetPath = "fonts/DMSerifDisplay-Regular.ttf", isSerif = true),
    FontOption("cormorant", "Cormorant Garamond", assetPath = "fonts/CormorantGaramond-SemiBold.ttf", isSerif = true),
    FontOption("system_serif", "Classic Serif", isSerif = true),
    FontOption("system_sans", "Clean Sans", isSerif = false)
)

data class StylePreset(
    val id: String,
    val name: String,
    val isBuiltIn: Boolean = false,
    val accentColorArgb: Int = COLOR_PINK_ARGB,
    val splitMode: SplitMode = SplitMode.ONE,
    val textCase: TextCaseMode = TextCaseMode.AS_IS,
    val style: CaptionStyle = CaptionStyle(),
    val focus: FocusPointConfig = FocusPointConfig(),
    val hypno: HypnoOverlayConfig = HypnoOverlayConfig(),
    val transitionType: TransitionType = TransitionType.NONE,
    val transitionDurationMs: Long = 180L,
    val ambientPreset: AmbientPreset = AmbientPreset.NONE,
    val ambientVolume: Float = 45f,
    val ambientFadeEdges: Boolean = true
)

val BUILTIN_STYLE_PRESETS: List<StylePreset> = listOf(
    StylePreset(
        id = "builtin_pink_serif_hypno",
        name = "Pink Serif Hypno",
        isBuiltIn = true,
        accentColorArgb = COLOR_PINK_ARGB,
        splitMode = SplitMode.ONE,
        textCase = TextCaseMode.AS_IS,
        style = CaptionStyle(
            fontId = "libre_baskerville",
            isBold = false,
            isItalic = false,
            fontSizePx = 128f,
            posYPercent = 50f,
            shadowStrength = 40f,
            letterSpacingEm = -0.01f,
            popAnim = false,
            dimBackground = true
        ),
        focus = FocusPointConfig(
            enabled = false,
            mode = FocusMode.EMOJI,
            emoji = "\uD83C\uDF00",
            sizePx = 132f,
            captionGapPx = 54f,
            pulse = true,
            glow = true,
            glowColorArgb = COLOR_PINK_ARGB
        ),
        hypno = HypnoOverlayConfig(
            type = HypnoOverlayType.SPIRAL,
            blendMode = HypnoBlendMode.SCREEN,
            opacity = 34f,
            speed = 1.0f,
            density = 6,
            colorArgb = COLOR_PINK_ARGB,
            reverse = false
        ),
        transitionType = TransitionType.PINK_FLASH,
        transitionDurationMs = 180L,
        ambientPreset = AmbientPreset.PAD_432,
        ambientVolume = 45f,
        ambientFadeEdges = true
    ),
    StylePreset(
        id = "builtin_minimal_white",
        name = "Minimal White Reels",
        isBuiltIn = true,
        accentColorArgb = COLOR_WHITE_ARGB,
        splitMode = SplitMode.TWO,
        textCase = TextCaseMode.LOWER,
        style = CaptionStyle(
            fontId = "playfair",
            isBold = false,
            isItalic = false,
            fontSizePx = 118f,
            posYPercent = 52f,
            shadowStrength = 45f,
            letterSpacingEm = 0.0f,
            popAnim = true,
            dimBackground = false
        ),
        focus = FocusPointConfig(enabled = false),
        hypno = HypnoOverlayConfig(type = HypnoOverlayType.NONE),
        transitionType = TransitionType.NONE,
        transitionDurationMs = 160L,
        ambientPreset = AmbientPreset.NONE,
        ambientVolume = 40f,
        ambientFadeEdges = true
    ),
    StylePreset(
        id = "builtin_center_focus_dream",
        name = "Center Focus Dream",
        isBuiltIn = true,
        accentColorArgb = 0xFFFF9EE5.toInt(),
        splitMode = SplitMode.ONE,
        textCase = TextCaseMode.AS_IS,
        style = CaptionStyle(
            fontId = "dm_serif",
            isBold = false,
            isItalic = false,
            fontSizePx = 114f,
            posYPercent = 50f,
            shadowStrength = 38f,
            letterSpacingEm = -0.01f,
            popAnim = false,
            dimBackground = true
        ),
        focus = FocusPointConfig(
            enabled = true,
            mode = FocusMode.EMOJI,
            emoji = "\uD83C\uDF00",
            sizePx = 140f,
            captionGapPx = 56f,
            pulse = true,
            glow = true,
            glowColorArgb = COLOR_PINK_ARGB
        ),
        hypno = HypnoOverlayConfig(
            type = HypnoOverlayType.RINGS,
            blendMode = HypnoBlendMode.SCREEN,
            opacity = 28f,
            speed = 0.9f,
            density = 6,
            colorArgb = 0xFFFF9EE5.toInt(),
            reverse = false
        ),
        transitionType = TransitionType.WHITE_FLASH,
        transitionDurationMs = 160L,
        ambientPreset = AmbientPreset.CRYSTAL_BOWLS,
        ambientVolume = 42f,
        ambientFadeEdges = true
    ),
    StylePreset(
        id = "builtin_deep_theta_velvet",
        name = "Deep Theta Velvet",
        isBuiltIn = true,
        accentColorArgb = 0xFFB98BFF.toInt(),
        splitMode = SplitMode.TWO,
        textCase = TextCaseMode.LOWER,
        style = CaptionStyle(
            fontId = "cormorant",
            isBold = false,
            isItalic = true,
            fontSizePx = 136f,
            posYPercent = 50f,
            shadowStrength = 50f,
            letterSpacingEm = 0.01f,
            popAnim = false,
            dimBackground = true
        ),
        focus = FocusPointConfig(
            enabled = true,
            mode = FocusMode.RING,
            emoji = "\u2728",
            sizePx = 126f,
            captionGapPx = 52f,
            pulse = true,
            glow = true,
            glowColorArgb = 0xFFB98BFF.toInt()
        ),
        hypno = HypnoOverlayConfig(
            type = HypnoOverlayType.AURA,
            blendMode = HypnoBlendMode.SCREEN,
            opacity = 42f,
            speed = 0.8f,
            density = 5,
            colorArgb = 0xFFB98BFF.toInt(),
            reverse = false
        ),
        transitionType = TransitionType.DIP_BLACK,
        transitionDurationMs = 220L,
        ambientPreset = AmbientPreset.THETA_6HZ,
        ambientVolume = 48f,
        ambientFadeEdges = true
    )
)

data class VideoClip(
    val id: String,
    val sourceKey: String,
    val baseName: String,
    val displayName: String,
    val uri: Uri,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val trimStartMs: Long = 0L,
    val trimDurationMs: Long = 1000L,
    val customDurationMs: Long? = null,
    val zoom: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f,
    val thumbnail: Bitmap? = null,
    val codecLabel: String = "",
    val diagnosticNote: String? = null,
    val autoSkipNote: String? = null,
    val introChecked: Boolean = false,
    val normalizedSliceUri: Uri? = null,
    val normalizedSliceStartMs: Long = -1L,
    val normalizedSliceDurationMs: Long = -1L,
    val normalizedSliceIncludesAudio: Boolean = false
)

fun hasMatchingNormalizedSlice(
    clip: VideoClip,
    trimStartMs: Long,
    trimDurationMs: Long,
    keepAudio: Boolean
): Boolean {
    return clip.normalizedSliceUri != null &&
        clip.normalizedSliceStartMs == trimStartMs &&
        clip.normalizedSliceDurationMs == trimDurationMs &&
        clip.normalizedSliceIncludesAudio == keepAudio
}

fun hasMatchingNormalizedSlice(clip: VideoClip, state: EditorUiState): Boolean {
    val trim = effectiveTrim(clip, state.globalTrimEnabled, state.globalTrimMs)
    return hasMatchingNormalizedSlice(
        clip = clip,
        trimStartMs = trim.trimStartMs,
        trimDurationMs = trim.trimDurationMs,
        keepAudio = state.exportConfig.keepClipAudio
    )
}

fun computeCoverBaseScales(clipWidth: Int, clipHeight: Int, targetAspectRatio: Float): Pair<Float, Float> {
    if (clipWidth <= 0 || clipHeight <= 0 || targetAspectRatio <= 0f) return 1f to 1f
    val clipRatio = clipWidth.toFloat() / clipHeight.toFloat()
    return if (clipRatio > targetAspectRatio) {
        (clipRatio / targetAspectRatio) to 1f
    } else {
        1f to (targetAspectRatio / clipRatio)
    }
}

data class StyledWord(
    val index: Int,
    val rawText: String,
    val displayText: String,
    val colorArgb: Int,
    val isItalic: Boolean,
    val segmentIndex: Int
)

data class CaptionSegment(
    val index: Int,
    val words: List<StyledWord>
)

data class TimelineEntry(
    val entryIndex: Int,
    val clipIndex: Int,
    val clip: VideoClip,
    val clipStartMs: Long,
    val playbackUri: Uri,
    val playbackStartMs: Long,
    val isUsingNormalizedSlice: Boolean,
    val durationMs: Long,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val words: List<StyledWord>
)

data class CaptionStyle(
    val fontId: String = "libre_baskerville",
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val fontSizePx: Float = 128f,
    val posYPercent: Float = 50f,
    val shadowStrength: Float = 35f,
    val letterSpacingEm: Float = -0.01f,
    val popAnim: Boolean = false,
    val dimBackground: Boolean = false
)

data class FocusPointConfig(
    val enabled: Boolean = false,
    val mode: FocusMode = FocusMode.EMOJI,
    val emoji: String = "\uD83C\uDF00",
    val sizePx: Float = 132f,
    val captionGapPx: Float = 54f,
    val pulse: Boolean = true,
    val glow: Boolean = true,
    val glowColorArgb: Int = COLOR_PINK_ARGB
)

data class ExportConfig(
    val shortSidePx: Int = 1080,
    val keepClipAudio: Boolean = false
)

sealed class ExportProgressState {
    data object Idle : ExportProgressState()
    data class Running(val progress: Float, val status: String) : ExportProgressState()
    data class Success(val savedDisplayPath: String, val durationMs: Long) : ExportProgressState()
    data class Error(val message: String) : ExportProgressState()
}

data class EditorUiState(
    val clips: List<VideoClip> = emptyList(),
    val globalTrimEnabled: Boolean = true,
    val globalTrimMs: Long = 1000L,
    val loopClipsToCaptions: Boolean = true,
    val autoOptimizeClips: Boolean = true,
    val backgroundOptimizeStatus: String = "",
    val aspectRatio: AspectRatioOption = AspectRatioOption.R9_16,
    val transitionType: TransitionType = TransitionType.NONE,
    val transitionDurationMs: Long = 180L,
    val captionText: String = "Stop scrolling if *you* want clean *aesthetic* captions for *your* videos",
    val splitMode: SplitMode = SplitMode.ONE,
    val textCase: TextCaseMode = TextCaseMode.AS_IS,
    val wordColors: Map<Int, Int> = emptyMap(),
    val paintMode: PaintMode = PaintMode.TOGGLE_ACCENT,
    val accentColorArgb: Int = COLOR_PINK_ARGB,
    val brushColorArgb: Int = COLOR_PINK_ARGB,
    val style: CaptionStyle = CaptionStyle(),
    val focus: FocusPointConfig = FocusPointConfig(),
    val hypno: HypnoOverlayConfig = HypnoOverlayConfig(),
    val ambient: AmbientAudioConfig = AmbientAudioConfig(),
    val ambientPreviewUri: Uri? = null,
    val isAuditioningAudio: Boolean = false,
    val availableFonts: List<FontOption> = BUILTIN_FONTS,
    val savedPresets: List<StylePreset> = BUILTIN_STYLE_PRESETS,
    val activePresetId: String? = null,
    val exportConfig: ExportConfig = ExportConfig(),
    val exportState: ExportProgressState = ExportProgressState.Idle,
    val isImporting: Boolean = false,
    val importStatus: String = "",
    val normalizingClipId: String? = null,
    val normalizingProgress: Float = 0f,
    val statusMessage: String? = null
)

fun applyCase(text: String, mode: TextCaseMode): String = when (mode) {
    TextCaseMode.AS_IS -> text
    TextCaseMode.LOWER -> text.lowercase()
    TextCaseMode.UPPER -> text.uppercase()
}

fun parseCaptions(
    text: String,
    splitMode: SplitMode,
    textCase: TextCaseMode,
    wordColors: Map<Int, Int>,
    accentColorArgb: Int
): Pair<List<StyledWord>, List<CaptionSegment>> {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return emptyList<StyledWord>() to emptyList()

    val words = mutableListOf<StyledWord>()
    val segments = mutableListOf<CaptionSegment>()
    var wordIdx = 0

    fun buildWord(token: String, segIndex: Int): StyledWord {
        var clean = token
        var inlinePink = false
        var inlineItalic = false

        if (clean.length >= 3 && clean.startsWith("*") && clean.endsWith("*")) {
            inlinePink = true
            clean = clean.substring(1, clean.length - 1)
        }
        if (clean.length >= 3 && clean.startsWith("_") && clean.endsWith("_")) {
            inlineItalic = true
            clean = clean.substring(1, clean.length - 1)
        }

        val resolvedColor = wordColors[wordIdx] ?: if (inlinePink) accentColorArgb else COLOR_WHITE_ARGB
        val entry = StyledWord(
            index = wordIdx,
            rawText = clean,
            displayText = applyCase(clean, textCase),
            colorArgb = resolvedColor,
            isItalic = inlineItalic,
            segmentIndex = segIndex
        )
        words.add(entry)
        wordIdx += 1
        return entry
    }

    if (splitMode == SplitMode.LINES) {
        val lines = trimmed.lines().map { it.trim() }.filter { it.isNotEmpty() }
        lines.forEachIndexed { segIndex, line ->
            val tokens = line.split(Regex("\\s+")).filter { it.isNotEmpty() }
            val segWords = tokens.map { buildWord(it, segIndex) }
            segments.add(CaptionSegment(segIndex, segWords))
        }
    } else {
        val perClip = max(1, splitMode.wordsPerClip)
        val tokens = trimmed.split(Regex("\\s+")).filter { it.isNotEmpty() }
        var i = 0
        while (i < tokens.size) {
            val segIndex = segments.size
            val chunk = tokens.subList(i, min(tokens.size, i + perClip))
            val segWords = chunk.map { buildWord(it, segIndex) }
            segments.add(CaptionSegment(segIndex, segWords))
            i += perClip
        }
    }

    return words to segments
}

data class EffectiveTrim(
    val trimStartMs: Long,
    val trimDurationMs: Long,
    val maxStartMs: Long,
    val isCustomLength: Boolean
)

fun effectiveTrim(clip: VideoClip, globalTrimEnabled: Boolean, globalTrimMs: Long): EffectiveTrim {
    val safeClipDur = max(200L, clip.durationMs)
    val isCustom = clip.customDurationMs != null
    val rawDur = clip.customDurationMs ?: if (globalTrimEnabled) globalTrimMs else clip.trimDurationMs
    val clampedDur = min(max(200L, rawDur), safeClipDur)
    val maxStart = max(0L, safeClipDur - clampedDur)
    val clampedStart = min(max(0L, clip.trimStartMs), maxStart)
    return EffectiveTrim(clampedStart, clampedDur, maxStart, isCustom)
}

data class TimelinePlan(
    val entries: List<TimelineEntry>,
    val totalDurationMs: Long,
    val words: List<StyledWord>,
    val segments: List<CaptionSegment>
)

fun buildTimeline(state: EditorUiState): TimelinePlan {
    val (words, segments) = parseCaptions(
        text = state.captionText,
        splitMode = state.splitMode,
        textCase = state.textCase,
        wordColors = state.wordColors,
        accentColorArgb = state.accentColorArgb
    )

    if (state.clips.isEmpty()) {
        return TimelinePlan(emptyList(), 0L, words, segments)
    }

    val totalEntries = when {
        segments.isEmpty() -> state.clips.size
        state.loopClipsToCaptions -> max(state.clips.size, segments.size)
        else -> state.clips.size
    }

    val entries = ArrayList<TimelineEntry>(totalEntries)
    val keepAudio = state.exportConfig.keepClipAudio
    var cursor = 0L

    for (i in 0 until totalEntries) {
        val clipIndex = i % state.clips.size
        val clip = state.clips[clipIndex]
        val trim = effectiveTrim(clip, state.globalTrimEnabled, state.globalTrimMs)
        val seg = segments.getOrNull(i)
        val useSlice = hasMatchingNormalizedSlice(clip, trim.trimStartMs, trim.trimDurationMs, keepAudio)
        val resolvedUri = if (useSlice) clip.normalizedSliceUri!! else clip.uri
        val resolvedStart = if (useSlice) 0L else trim.trimStartMs

        entries.add(
            TimelineEntry(
                entryIndex = i,
                clipIndex = clipIndex,
                clip = clip,
                clipStartMs = trim.trimStartMs,
                playbackUri = resolvedUri,
                playbackStartMs = resolvedStart,
                isUsingNormalizedSlice = useSlice,
                durationMs = trim.trimDurationMs,
                startTimeMs = cursor,
                endTimeMs = cursor + trim.trimDurationMs,
                words = seg?.words ?: emptyList()
            )
        )
        cursor += trim.trimDurationMs
    }

    return TimelinePlan(entries, cursor, words, segments)
}

data class ActiveTimelinePosition(
    val entry: TimelineEntry,
    val localTimeMs: Long,
    val globalTimeMs: Long
)

fun findEntryAt(plan: TimelinePlan, timeMs: Long): ActiveTimelinePosition? {
    if (plan.entries.isEmpty()) return null
    val clamped = min(max(0L, timeMs), max(0L, plan.totalDurationMs - 1L))
    for (entry in plan.entries) {
        if (clamped >= entry.startTimeMs && clamped < entry.endTimeMs) {
            return ActiveTimelinePosition(entry, clamped - entry.startTimeMs, clamped)
        }
    }
    val last = plan.entries.last()
    return ActiveTimelinePosition(last, max(0L, last.durationMs - 1L), max(0L, plan.totalDurationMs - 1L))
}
