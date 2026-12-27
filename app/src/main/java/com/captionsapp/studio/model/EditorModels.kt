package com.captionsapp.studio.model

import android.graphics.Bitmap
import android.net.Uri
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

const val COLOR_WHITE_ARGB: Int = 0xFFFFFFFF.toInt()
const val COLOR_PINK_ARGB: Int = 0xFFF47AD4.toInt()
const val MAX_AUTO_SLICE_DURATION_MS: Long = 8_000L


enum class CanvasBackgroundType(val label: String, val glModeId: Int) {
    BLACK("Black", 0),
    BLUR("Blur Video", 1),
    SOLID("Solid Color", 2),
    GRADIENT("Gradient", 3)
}

data class CanvasBackgroundConfig(
    val type: CanvasBackgroundType = CanvasBackgroundType.BLACK,
    val colorArgb: Int = 0xFF14111C.toInt(),
    val gradientEndArgb: Int = 0xFF2B133A.toInt(),
    val blurStrength: Float = 65f
)

enum class AspectRatioOption(val label: String, val wRatio: Int, val hRatio: Int) {
    ORIGINAL("Original (1st Clip)", 9, 16),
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
        return makeEvenDimension(rawW.roundToInt()) to makeEvenDimension(rawH.roundToInt())
    }
}

private fun makeEvenDimension(n: Int): Int {
    val clamped = max(16, n)
    return if (clamped % 2 == 0) clamped else clamped - 1
}

fun resolveAspectRatioFloat(option: AspectRatioOption, firstClip: VideoClip?): Float {
    if (option == AspectRatioOption.ORIGINAL && firstClip != null && firstClip.width > 0 && firstClip.height > 0) {
        return (firstClip.width.toFloat() / firstClip.height.toFloat()).coerceIn(0.25f, 4.0f)
    }
    return option.floatRatio
}

fun resolveExportDimensions(option: AspectRatioOption, shortSide: Int, firstClip: VideoClip?): Pair<Int, Int> {
    if (option == AspectRatioOption.ORIGINAL && firstClip != null && firstClip.width > 0 && firstClip.height > 0) {
        val w = firstClip.width.toDouble()
        val h = firstClip.height.toDouble()
        val rawW: Double
        val rawH: Double
        if (w <= h) {
            rawW = shortSide.toDouble()
            rawH = shortSide.toDouble() * (h / w)
        } else {
            rawH = shortSide.toDouble()
            rawW = shortSide.toDouble() * (w / h)
        }
        return makeEvenDimension(rawW.roundToInt()) to makeEvenDimension(rawH.roundToInt())
    }
    return option.dimensionsForShortSide(shortSide)
}

fun aspectRatioDisplayLabel(option: AspectRatioOption, firstClip: VideoClip?): String {
    if (option != AspectRatioOption.ORIGINAL) return option.label
    if (firstClip == null || firstClip.width <= 0 || firstClip.height <= 0) return option.label
    val g = gcdInt(firstClip.width, firstClip.height).coerceAtLeast(1)
    val rw = firstClip.width / g
    val rh = firstClip.height / g
    return if (rw <= 32 && rh <= 32) {
        "Original ($rw:$rh)"
    } else {
        "Original (${firstClip.width}×${firstClip.height})"
    }
}

private fun gcdInt(a: Int, b: Int): Int {
    var x = a
    var y = b
    while (y != 0) {
        val t = x % y
        x = y
        y = t
    }
    return x
}

enum class SplitMode(val label: String, val wordsPerClip: Int) {
    ONE("1 word / clip", 1),
    TWO("2 words / clip", 2),
    THREE("3 words / clip", 3),
    FOUR("4 words / clip", 4),
    LINES("1 line / clip", 0)
}

enum class TextCaseMode(val label: String) {
    LOWER("aa"),
    TITLE("Aa"),
    UPPER("AA"),
    AS_IS("As typed")
}

enum class CaptionTimingMode(val label: String) {
    CLIP_SYNCED("Clip-Synced"),
    VOICE_SYNCED("Voice-Synced")
}

enum class TextDesignStyle(val label: String) {
    CLEAN("Clean Classic"),
    OUTLINE("Bold Sticker"),
    NEON("Neon Glow"),
    HOLLOW_NEON("Hollow Neon"),
    RAINBOW_NEON("Rainbow Neon"),
    GLASS_PILL("Frosted Pill"),
    HIGHLIGHT_BOX("Accent Box"),
    GRADIENT("Gradient Fill"),
    GOLD_CHROME("Gold Chrome"),
    SILVER_CHROME("Liquid Chrome"),
    FIRE_EMBERS("Fire Flame"),
    DEPTH_3D("3D Pop"),
    INFLATED_3D("Inflated 3D"),
    DOUBLE_OUTLINE("Comic Double"),
    TV_RETRO("TV Retro"),
    GLITCH_CYBER("Cyber Glitch"),
    LUMINESCENT("Luminescent"),
    LOVE_HEARTS("Love Hearts"),
    SOFT_EDITORIAL("Editorial Box")
}

enum class TextAnimationType(val label: String) {
    NONE("Static"),
    POP("Spring Bounce"),
    ZOOM_PUNCH("Zoom Punch"),
    SLIDE_UP("Slide Up"),
    BLUR_REVEAL("Blur Reveal"),
    CINEMATIC_TRACK("Letter Expand"),
    GLITCH_IN("Glitch In"),
    TYPEWRITER("Typing Title"),
    WORD_REVEAL("Word Reveal"),
    KARAOKE_POP("Karaoke Pop"),
    FLOAT_WAVE("Soft Wave")
}

enum class TextGradientTheme(
    val label: String,
    val startArgb: Int,
    val midArgb: Int,
    val endArgb: Int
) {
    PINK_LAVENDER("Pink → Lavender", 0xFFFFB6EC.toInt(), 0xFFF47AD4.toInt(), 0xFFB98BFF.toInt()),
    PEACH_GOLD("Peach → Gold", 0xFFFFF1A8.toInt(), 0xFFFFAE70.toInt(), 0xFFFF7BAC.toInt()),
    CYBER_CYAN("Cyan → Violet", 0xFF7EE8FA.toInt(), 0xFF80A4FF.toInt(), 0xFFD27BFF.toInt()),
    MINT_AURORA("Mint → Sky", 0xFFA6FFCB.toInt(), 0xFF56F0E0.toInt(), 0xFF6BA8FF.toInt()),
    ROSE_PEARL("Pearl → Rose", 0xFFFFFFFF.toInt(), 0xFFFFD1F3.toInt(), 0xFFF47AD4.toInt()),
    SUNSET_FIRE("Sunset Fire", 0xFFFFE66D.toInt(), 0xFFFF6B4A.toInt(), 0xFFE91E63.toInt()),
    ELECTRIC_LIME("Electric Lime", 0xFFD4FF4D.toInt(), 0xFF47F0FF.toInt(), 0xFF6C63FF.toInt()),
    ROYAL_GOLD("Royal Gold", 0xFFFFF7CC.toInt(), 0xFFFFCA4B.toInt(), 0xFFB67418.toInt()),
    RAINBOW_PRISM("Rainbow Prism", 0xFFFF4FD8.toInt(), 0xFFFFE066.toInt(), 0xFF47F0FF.toInt())
}

data class TextTemplatePreset(
    val id: String,
    val label: String,
    val category: String,
    val sampleText: String,
    val designStyle: TextDesignStyle,
    val animationType: TextAnimationType,
    val isBold: Boolean,
    val isItalic: Boolean = false,
    val preferredFontId: String? = null,
    val designIntensity: Float = 72f,
    val accentColorArgb: Int? = null,
    val gradientTheme: TextGradientTheme? = null,
    val preferredCase: TextCaseMode? = null
)

val FILMORA_TEXT_TEMPLATES: List<TextTemplatePreset> = listOf(
    TextTemplatePreset(
        id = "tpl_winter_neon",
        label = "Cyber Neon Glow",
        category = "Glow",
        sampleText = "WINTER",
        designStyle = TextDesignStyle.NEON,
        animationType = TextAnimationType.BLUR_REVEAL,
        isBold = true,
        isItalic = true,
        preferredFontId = "system_sans",
        designIntensity = 86f,
        accentColorArgb = 0xFF47F0FF.toInt(),
        preferredCase = TextCaseMode.UPPER
    ),
    TextTemplatePreset(
        id = "tpl_inflated_3d",
        label = "Inflated 3D",
        category = "3D",
        sampleText = "Inflated",
        designStyle = TextDesignStyle.INFLATED_3D,
        animationType = TextAnimationType.POP,
        isBold = true,
        preferredFontId = "system_sans",
        designIntensity = 80f,
        accentColorArgb = 0xFFFF78B8.toInt()
    ),
    TextTemplatePreset(
        id = "tpl_typing_title",
        label = "Typing Title",
        category = "Viral",
        sampleText = "Typing Title.",
        designStyle = TextDesignStyle.CLEAN,
        animationType = TextAnimationType.TYPEWRITER,
        isBold = true,
        preferredFontId = "libre_baskerville",
        designIntensity = 60f
    ),
    TextTemplatePreset(
        id = "tpl_tv_retro",
        label = "TV Retro RGB",
        category = "Retro",
        sampleText = "TV Retro",
        designStyle = TextDesignStyle.TV_RETRO,
        animationType = TextAnimationType.SLIDE_UP,
        isBold = true,
        preferredFontId = "dm_serif",
        designIntensity = 78f
    ),
    TextTemplatePreset(
        id = "tpl_luminescent",
        label = "Luminescent Mist",
        category = "Glow",
        sampleText = "Luminescent",
        designStyle = TextDesignStyle.LUMINESCENT,
        animationType = TextAnimationType.BLUR_REVEAL,
        isBold = false,
        preferredFontId = "cormorant",
        designIntensity = 76f,
        accentColorArgb = 0xFFDDEEFF.toInt()
    ),
    TextTemplatePreset(
        id = "tpl_love_hearts",
        label = "Love Hearts",
        category = "Love",
        sampleText = "Love",
        designStyle = TextDesignStyle.LOVE_HEARTS,
        animationType = TextAnimationType.FLOAT_WAVE,
        isBold = false,
        isItalic = true,
        preferredFontId = "playfair",
        designIntensity = 76f,
        accentColorArgb = 0xFFFF6CA8.toInt()
    ),
    TextTemplatePreset(
        id = "tpl_gold_glow",
        label = "Warm Glow Title",
        category = "Glow",
        sampleText = "Glow Title",
        designStyle = TextDesignStyle.NEON,
        animationType = TextAnimationType.POP,
        isBold = true,
        preferredFontId = "system_sans",
        designIntensity = 82f,
        accentColorArgb = 0xFFFFD84D.toInt()
    ),
    TextTemplatePreset(
        id = "tpl_sticker_pop",
        label = "Bold Sticker Pop",
        category = "Viral",
        sampleText = "BOLD POP",
        designStyle = TextDesignStyle.OUTLINE,
        animationType = TextAnimationType.KARAOKE_POP,
        isBold = true,
        preferredFontId = "system_sans",
        designIntensity = 78f,
        accentColorArgb = 0xFFFFE066.toInt(),
        preferredCase = TextCaseMode.UPPER
    ),
    TextTemplatePreset(
        id = "tpl_accent_karaoke",
        label = "Accent Box",
        category = "Viral",
        sampleText = "Highlight",
        designStyle = TextDesignStyle.HIGHLIGHT_BOX,
        animationType = TextAnimationType.KARAOKE_POP,
        isBold = true,
        preferredFontId = "system_sans",
        designIntensity = 76f,
        accentColorArgb = COLOR_PINK_ARGB
    ),
    TextTemplatePreset(
        id = "tpl_depth_3d_slide",
        label = "3D Depth Hook",
        category = "3D",
        sampleText = "3D POP",
        designStyle = TextDesignStyle.DEPTH_3D,
        animationType = TextAnimationType.SLIDE_UP,
        isBold = true,
        preferredFontId = "system_sans",
        designIntensity = 80f,
        accentColorArgb = 0xFFB98BFF.toInt(),
        preferredCase = TextCaseMode.UPPER
    ),
    TextTemplatePreset(
        id = "tpl_gradient_wave",
        label = "Dream Gradient",
        category = "Glow",
        sampleText = "Dreamy",
        designStyle = TextDesignStyle.GRADIENT,
        animationType = TextAnimationType.FLOAT_WAVE,
        isBold = false,
        preferredFontId = "playfair",
        designIntensity = 72f,
        gradientTheme = TextGradientTheme.PINK_LAVENDER
    ),
    TextTemplatePreset(
        id = "tpl_frosted_pill",
        label = "Frosted Glass",
        category = "Viral",
        sampleText = "Glass Pill",
        designStyle = TextDesignStyle.GLASS_PILL,
        animationType = TextAnimationType.WORD_REVEAL,
        isBold = false,
        preferredFontId = "system_sans",
        designIntensity = 68f
    ),
    TextTemplatePreset(
        id = "tpl_rainbow_neon",
        label = "Rainbow Prism",
        category = "Neon",
        sampleText = "PRISM",
        designStyle = TextDesignStyle.RAINBOW_NEON,
        animationType = TextAnimationType.FLOAT_WAVE,
        isBold = true,
        isItalic = true,
        preferredFontId = "system_sans",
        designIntensity = 88f,
        accentColorArgb = 0xFFFF4FD8.toInt(),
        preferredCase = TextCaseMode.UPPER
    ),
    TextTemplatePreset(
        id = "tpl_hollow_pink_tube",
        label = "Hollow Pink Neon",
        category = "Neon",
        sampleText = "GLOW",
        designStyle = TextDesignStyle.HOLLOW_NEON,
        animationType = TextAnimationType.BLUR_REVEAL,
        isBold = true,
        preferredFontId = "system_sans",
        designIntensity = 86f,
        accentColorArgb = 0xFFFF4FD8.toInt(),
        preferredCase = TextCaseMode.UPPER
    ),
    TextTemplatePreset(
        id = "tpl_hollow_cyan_tube",
        label = "Hollow Cyan Tube",
        category = "Neon",
        sampleText = "PULSE",
        designStyle = TextDesignStyle.HOLLOW_NEON,
        animationType = TextAnimationType.POP,
        isBold = true,
        isItalic = true,
        preferredFontId = "system_sans",
        designIntensity = 86f,
        accentColorArgb = 0xFF47F0FF.toInt(),
        preferredCase = TextCaseMode.UPPER
    ),
    TextTemplatePreset(
        id = "tpl_gold_chrome",
        label = "Luxury Gold Chrome",
        category = "Metallic",
        sampleText = "LUXURY",
        designStyle = TextDesignStyle.GOLD_CHROME,
        animationType = TextAnimationType.CINEMATIC_TRACK,
        isBold = true,
        preferredFontId = "dm_serif",
        designIntensity = 84f,
        accentColorArgb = 0xFFFFD166.toInt(),
        preferredCase = TextCaseMode.UPPER
    ),
    TextTemplatePreset(
        id = "tpl_liquid_chrome",
        label = "Y2K Liquid Chrome",
        category = "Metallic",
        sampleText = "CHROME",
        designStyle = TextDesignStyle.SILVER_CHROME,
        animationType = TextAnimationType.ZOOM_PUNCH,
        isBold = true,
        isItalic = true,
        preferredFontId = "system_sans",
        designIntensity = 85f,
        accentColorArgb = 0xFF9CEBFF.toInt(),
        preferredCase = TextCaseMode.UPPER
    ),
    TextTemplatePreset(
        id = "tpl_fire_flame",
        label = "Blazing Fire Glow",
        category = "Glow",
        sampleText = "FLAME",
        designStyle = TextDesignStyle.FIRE_EMBERS,
        animationType = TextAnimationType.ZOOM_PUNCH,
        isBold = true,
        preferredFontId = "system_sans",
        designIntensity = 90f,
        accentColorArgb = 0xFFFF6B2B.toInt(),
        preferredCase = TextCaseMode.UPPER
    ),
    TextTemplatePreset(
        id = "tpl_comic_double",
        label = "Comic Double Pop",
        category = "Viral",
        sampleText = "BAM!",
        designStyle = TextDesignStyle.DOUBLE_OUTLINE,
        animationType = TextAnimationType.KARAOKE_POP,
        isBold = true,
        preferredFontId = "system_sans",
        designIntensity = 84f,
        accentColorArgb = 0xFFFFE066.toInt(),
        preferredCase = TextCaseMode.UPPER
    ),
    TextTemplatePreset(
        id = "tpl_cyber_glitch",
        label = "Cyber Glitch Slice",
        category = "Retro",
        sampleText = "GLITCH",
        designStyle = TextDesignStyle.GLITCH_CYBER,
        animationType = TextAnimationType.GLITCH_IN,
        isBold = true,
        preferredFontId = "system_sans",
        designIntensity = 88f,
        accentColorArgb = 0xFF47F0FF.toInt(),
        preferredCase = TextCaseMode.UPPER
    ),
    TextTemplatePreset(
        id = "tpl_rose_neon_bloom",
        label = "Hot Pink Bloom",
        category = "Neon",
        sampleText = "DREAM",
        designStyle = TextDesignStyle.NEON,
        animationType = TextAnimationType.POP,
        isBold = true,
        isItalic = true,
        preferredFontId = "system_sans",
        designIntensity = 90f,
        accentColorArgb = 0xFFFF4FD8.toInt(),
        preferredCase = TextCaseMode.UPPER
    ),
    TextTemplatePreset(
        id = "tpl_violet_neon",
        label = "Violet Trance",
        category = "Neon",
        sampleText = "TRANCE",
        designStyle = TextDesignStyle.NEON,
        animationType = TextAnimationType.BLUR_REVEAL,
        isBold = true,
        preferredFontId = "system_sans",
        designIntensity = 88f,
        accentColorArgb = 0xFFB98BFF.toInt(),
        preferredCase = TextCaseMode.UPPER
    ),
    TextTemplatePreset(
        id = "tpl_inflated_cyan",
        label = "Inflated Bubble Ice",
        category = "3D",
        sampleText = "Bubble",
        designStyle = TextDesignStyle.INFLATED_3D,
        animationType = TextAnimationType.POP,
        isBold = true,
        preferredFontId = "system_sans",
        designIntensity = 82f,
        accentColorArgb = 0xFF47F0FF.toInt()
    ),
    TextTemplatePreset(
        id = "tpl_editorial_vogue",
        label = "Editorial Vogue",
        category = "Viral",
        sampleText = "Editorial",
        designStyle = TextDesignStyle.SOFT_EDITORIAL,
        animationType = TextAnimationType.CINEMATIC_TRACK,
        isBold = false,
        isItalic = true,
        preferredFontId = "playfair",
        designIntensity = 72f,
        accentColorArgb = 0xFFFFD1F3.toInt()
    )
)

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
    AURA("Dreamy Aura", 5),
    RAINBOW_SPIRAL("Rainbow Spiral", 6)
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

enum class BodyVfxType(val label: String, val shaderId: Int) {
    NONE("None", 0),
    NEON_HEART("Neon Lightning Heart", 1),
    BODY_OUTLINE("Luminous Silhouette", 2),
    RADIAL_ENERGY("Radial Energy Pulse", 3),
    GLOW_WINGS("Angel Glow Wings", 4),
    HEART_AURA("Floating Heart Sparks", 5),
    HYPNO_SPIRAL_ELECTRIC("Electric Hypno Spiral", 6),
    HYPNO_HEART_TUNNEL("Hypno Heart Tunnel", 7),
    HYPNO_PULSE_RINGS("Electric Hypno Rings", 8),
    HYPNO_VORTEX_PORTAL("Plasma Vortex Portal", 9),
    HYPNO_RAINBOW_SPIRAL("Rainbow Hypno Spiral", 10)
}


enum class WatermarkBlendMode(val label: String, val glModeId: Int) {
    NORMAL("Normal", 0),
    SCREEN("Screen", 1),
    OVERLAY("Overlay", 2),
    ADD("Add / Glow", 3),
    SOFT_LIGHT("Soft Light", 4),
    LIGHTEN("Lighten", 5),
    MULTIPLY("Multiply", 6),
    DIFFERENCE("Difference", 7)
}

enum class WatermarkAnimation(val label: String) {
    NONE("Static"),
    FLOAT("Gentle Float"),
    BREATHE("Breathe Pulse"),
    DRIFT_X("Slow Drift"),
    BOUNCE_DVD("Edge Bounce"),
    SHIMMER("Shimmer Glow"),
    ROTATE_SWAY("Soft Sway")
}

data class WatermarkItem(
    val id: String = java.util.UUID.randomUUID().toString(),
    val text: String = "@captionsapp",
    val posXPercent: Float = 50f,
    val posYPercent: Float = 14f,
    val fontSizePx: Float = 58f,
    val opacity: Float = 58f,
    val rotationDeg: Float = 0f,
    val colorArgb: Int = COLOR_WHITE_ARGB,
    val designStyle: TextDesignStyle = TextDesignStyle.CLEAN,
    val animation: WatermarkAnimation = WatermarkAnimation.NONE,
    val blendMode: WatermarkBlendMode = WatermarkBlendMode.SCREEN,
    val enabled: Boolean = true
)

data class DepthMaskConfig(
    val enabled: Boolean = false,
    val textBehindPerson: Boolean = false,
    val hypnoBehindPerson: Boolean = false,
    val bodyVfx: BodyVfxType = BodyVfxType.NONE,
    val vfxOpacity: Float = 86f,
    val vfxSpeed: Float = 1.0f,
    val vfxColorArgb: Int = 0xFFFF4FD8.toInt(),
    val maskThreshold: Float = 0.52f,
    val edgeSoftness: Float = 0.14f
)

fun isDepthMaskActive(depth: DepthMaskConfig): Boolean {
    return depth.enabled && (
        depth.textBehindPerson ||
            depth.hypnoBehindPerson ||
            depth.bodyVfx != BodyVfxType.NONE
        )
}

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

data class TimedWord(
    val index: Int,
    val text: String,
    val startMs: Long,
    val endMs: Long
)

data class StyledTimedWord(
    val word: StyledWord,
    val startMs: Long,
    val endMs: Long
)

data class VoiceCaptionSegment(
    val index: Int,
    val startMs: Long,
    val endMs: Long,
    val words: List<StyledTimedWord>
)

data class VoiceCaptionConfig(
    val sourceUri: Uri? = null,
    val sourceDisplayName: String = "",
    val sourceIsVideo: Boolean = false,
    val sourceClipId: String? = null,
    val sourceDurationMs: Long = 0L,
    val includeInMix: Boolean = true,
    val volume: Float = 100f,
    val timingMode: CaptionTimingMode = CaptionTimingMode.CLIP_SYNCED,
    val activeWordHighlight: Boolean = true,
    val keepMyScriptOnTranscribe: Boolean = false,
    val timedWords: List<TimedWord> = emptyList(),
    val modelReady: Boolean = false,
    val isDownloadingModel: Boolean = false,
    val isTranscribing: Boolean = false,
    val progress: Float = 0f,
    val statusText: String = ""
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
    val wordsPerClip: Int = 1,
    val textCase: TextCaseMode = TextCaseMode.AS_IS,
    val style: CaptionStyle = CaptionStyle(),
    val focus: FocusPointConfig = FocusPointConfig(),
    val hypno: HypnoOverlayConfig = HypnoOverlayConfig(),
    val depth: DepthMaskConfig = DepthMaskConfig(),
    val transitionType: TransitionType = TransitionType.NONE,
    val transitionDurationMs: Long = 180L,
    val ambientPreset: AmbientPreset = AmbientPreset.NONE,
    val ambientVolume: Float = 45f,
    val ambientFadeEdges: Boolean = true,
    val watermarks: List<WatermarkItem> = emptyList(),
    val canvasBackground: CanvasBackgroundConfig = CanvasBackgroundConfig()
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
            posXPercent = 50f,
            posYPercent = 50f,
            shadowStrength = 40f,
            letterSpacingEm = -0.01f,
            popAnim = false,
            dimBackground = true,
            designStyle = TextDesignStyle.NEON,
            animationType = TextAnimationType.BLUR_REVEAL,
            designIntensity = 60f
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
        id = "builtin_neon_heart_depth",
        name = "Neon Heart Depth",
        isBuiltIn = true,
        accentColorArgb = 0xFFFF4FD8.toInt(),
        splitMode = SplitMode.ONE,
        textCase = TextCaseMode.UPPER,
        style = CaptionStyle(
            fontId = "system_sans",
            isBold = true,
            isItalic = false,
            fontSizePx = 158f,
            posXPercent = 50f,
            posYPercent = 36f,
            shadowStrength = 45f,
            letterSpacingEm = 0.02f,
            popAnim = true,
            dimBackground = false,
            designStyle = TextDesignStyle.NEON,
            animationType = TextAnimationType.POP,
            designIntensity = 80f
        ),
        focus = FocusPointConfig(enabled = false),
        hypno = HypnoOverlayConfig(type = HypnoOverlayType.NONE),
        depth = DepthMaskConfig(
            enabled = true,
            textBehindPerson = true,
            hypnoBehindPerson = true,
            bodyVfx = BodyVfxType.NEON_HEART,
            vfxOpacity = 90f,
            vfxSpeed = 1.0f,
            vfxColorArgb = 0xFFFF4FD8.toInt(),
            maskThreshold = 0.52f,
            edgeSoftness = 0.14f
        ),
        transitionType = TransitionType.PINK_FLASH,
        transitionDurationMs = 150L,
        ambientPreset = AmbientPreset.NONE,
        ambientVolume = 42f,
        ambientFadeEdges = true
    ),
    StylePreset(
        id = "builtin_electric_hypno_depth",
        name = "Electric Hypno Depth",
        isBuiltIn = true,
        accentColorArgb = 0xFF47F0FF.toInt(),
        splitMode = SplitMode.ONE,
        textCase = TextCaseMode.UPPER,
        style = CaptionStyle(
            fontId = "system_sans",
            isBold = true,
            isItalic = true,
            fontSizePx = 152f,
            posXPercent = 50f,
            posYPercent = 38f,
            shadowStrength = 40f,
            letterSpacingEm = 0.02f,
            popAnim = false,
            dimBackground = false,
            designStyle = TextDesignStyle.NEON,
            animationType = TextAnimationType.BLUR_REVEAL,
            designIntensity = 86f
        ),
        focus = FocusPointConfig(enabled = false),
        hypno = HypnoOverlayConfig(type = HypnoOverlayType.NONE),
        depth = DepthMaskConfig(
            enabled = true,
            textBehindPerson = true,
            hypnoBehindPerson = true,
            bodyVfx = BodyVfxType.HYPNO_SPIRAL_ELECTRIC,
            vfxOpacity = 92f,
            vfxSpeed = 1.0f,
            vfxColorArgb = 0xFFFF4FD8.toInt(),
            maskThreshold = 0.52f,
            edgeSoftness = 0.14f
        ),
        transitionType = TransitionType.PINK_FLASH,
        transitionDurationMs = 150L,
        ambientPreset = AmbientPreset.THETA_6HZ,
        ambientVolume = 42f,
        ambientFadeEdges = true
    ),
    StylePreset(
        id = "builtin_rainbow_hypno_depth",
        name = "Rainbow Hypno Depth",
        isBuiltIn = true,
        accentColorArgb = 0xFFFF4FD8.toInt(),
        splitMode = SplitMode.ONE,
        wordsPerClip = 1,
        textCase = TextCaseMode.UPPER,
        style = CaptionStyle(
            fontId = "system_sans",
            isBold = true,
            isItalic = true,
            fontSizePx = 152f,
            posXPercent = 50f,
            posYPercent = 38f,
            shadowStrength = 40f,
            letterSpacingEm = 0.02f,
            popAnim = false,
            dimBackground = false,
            designStyle = TextDesignStyle.RAINBOW_NEON,
            animationType = TextAnimationType.FLOAT_WAVE,
            designIntensity = 88f
        ),
        focus = FocusPointConfig(enabled = false),
        hypno = HypnoOverlayConfig(type = HypnoOverlayType.NONE),
        depth = DepthMaskConfig(
            enabled = true,
            textBehindPerson = true,
            hypnoBehindPerson = true,
            bodyVfx = BodyVfxType.HYPNO_RAINBOW_SPIRAL,
            vfxOpacity = 92f,
            vfxSpeed = 1.0f,
            vfxColorArgb = 0xFFFF4FD8.toInt(),
            maskThreshold = 0.52f,
            edgeSoftness = 0.14f
        ),
        transitionType = TransitionType.PINK_FLASH,
        transitionDurationMs = 150L,
        ambientPreset = AmbientPreset.THETA_6HZ,
        ambientVolume = 42f,
        ambientFadeEdges = true
    ),
    StylePreset(
        id = "builtin_capcut_viral_pop",
        name = "Viral Sticker Pop",
        isBuiltIn = true,
        accentColorArgb = 0xFFFFE066.toInt(),
        splitMode = SplitMode.THREE,
        textCase = TextCaseMode.UPPER,
        style = CaptionStyle(
            fontId = "system_sans",
            isBold = true,
            isItalic = false,
            fontSizePx = 112f,
            posXPercent = 50f,
            posYPercent = 54f,
            shadowStrength = 55f,
            letterSpacingEm = 0.01f,
            popAnim = true,
            dimBackground = false,
            designStyle = TextDesignStyle.OUTLINE,
            animationType = TextAnimationType.KARAOKE_POP,
            designIntensity = 72f
        ),
        focus = FocusPointConfig(enabled = false),
        hypno = HypnoOverlayConfig(type = HypnoOverlayType.NONE),
        transitionType = TransitionType.NONE,
        transitionDurationMs = 140L,
        ambientPreset = AmbientPreset.NONE,
        ambientVolume = 40f,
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
            posXPercent = 50f,
            posYPercent = 52f,
            shadowStrength = 45f,
            letterSpacingEm = 0.0f,
            popAnim = true,
            dimBackground = false,
            designStyle = TextDesignStyle.CLEAN,
            animationType = TextAnimationType.SLIDE_UP,
            designIntensity = 60f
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
            posXPercent = 50f,
            posYPercent = 50f,
            shadowStrength = 38f,
            letterSpacingEm = -0.01f,
            popAnim = false,
            dimBackground = true,
            designStyle = TextDesignStyle.GRADIENT,
            animationType = TextAnimationType.FLOAT_WAVE,
            designIntensity = 65f,
            gradientTheme = TextGradientTheme.ROSE_PEARL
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
            posXPercent = 50f,
            posYPercent = 50f,
            shadowStrength = 50f,
            letterSpacingEm = 0.01f,
            popAnim = false,
            dimBackground = true,
            designStyle = TextDesignStyle.GLASS_PILL,
            animationType = TextAnimationType.BLUR_REVEAL,
            designIntensity = 60f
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
    val speed: Float = 1f,
    val rotationDeg: Float = 0f,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
    val cropLeft: Float = 0f,
    val cropTop: Float = 0f,
    val cropRight: Float = 0f,
    val cropBottom: Float = 0f,
    val volume: Float = 1f,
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

fun isEligibleForAutoSlice(clip: VideoClip, state: EditorUiState): Boolean {
    if (kotlin.math.abs(clip.speed - 1f) > 0.01f) return false
    val trim = effectiveTrim(clip, state.globalTrimEnabled, state.globalTrimMs)
    return trim.trimDurationMs <= MAX_AUTO_SLICE_DURATION_MS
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
    val segmentIndex: Int,
    val hasExplicitColor: Boolean = false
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
    val sourceDurationMs: Long,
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
    val posXPercent: Float = 50f,
    val posYPercent: Float = 50f,
    val maxWidthPercent: Float = 84f,
    val rotationDeg: Float = 0f,
    val shadowStrength: Float = 35f,
    val letterSpacingEm: Float = -0.01f,
    val popAnim: Boolean = false,
    val dimBackground: Boolean = false,
    val designStyle: TextDesignStyle = TextDesignStyle.CLEAN,
    val animationType: TextAnimationType = TextAnimationType.NONE,
    val designIntensity: Float = 65f,
    val gradientTheme: TextGradientTheme = TextGradientTheme.PINK_LAVENDER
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
    val canvasBackground: CanvasBackgroundConfig = CanvasBackgroundConfig(),
    val transitionType: TransitionType = TransitionType.NONE,
    val transitionDurationMs: Long = 180L,
    val captionText: String = "Stop scrolling if *you* want clean *aesthetic* captions for *your* videos",
    val splitMode: SplitMode = SplitMode.ONE,
    val wordsPerClip: Int = 1,
    val textCase: TextCaseMode = TextCaseMode.AS_IS,
    val wordColors: Map<Int, Int> = emptyMap(),
    val paintMode: PaintMode = PaintMode.TOGGLE_ACCENT,
    val accentColorArgb: Int = COLOR_PINK_ARGB,
    val appAccentArgb: Int = COLOR_PINK_ARGB,
    val brushColorArgb: Int = COLOR_PINK_ARGB,
    val style: CaptionStyle = CaptionStyle(),
    val focus: FocusPointConfig = FocusPointConfig(),
    val hypno: HypnoOverlayConfig = HypnoOverlayConfig(),
    val depth: DepthMaskConfig = DepthMaskConfig(),
    val watermarks: List<WatermarkItem> = emptyList(),
    val ambient: AmbientAudioConfig = AmbientAudioConfig(),
    val ambientPreviewUri: Uri? = null,
    val isAuditioningAudio: Boolean = false,
    val voice: VoiceCaptionConfig = VoiceCaptionConfig(),
    val availableFonts: List<FontOption> = BUILTIN_FONTS,
    val savedPresets: List<StylePreset> = BUILTIN_STYLE_PRESETS,
    val activePresetId: String? = null,
    val activeTextTemplateId: String? = null,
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
    TextCaseMode.TITLE -> {
        val lower = text.lowercase()
        val chars = lower.toCharArray()
        for (i in chars.indices) {
            if (chars[i].isLetter()) {
                chars[i] = chars[i].uppercaseChar()
                break
            }
        }
        String(chars)
    }
}

fun parseCaptions(
    text: String,
    splitMode: SplitMode,
    textCase: TextCaseMode,
    wordColors: Map<Int, Int>,
    accentColorArgb: Int,
    wordsPerClip: Int = splitMode.wordsPerClip.coerceAtLeast(1)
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

        val explicit = wordColors.containsKey(wordIdx) || inlinePink
        val resolvedColor = wordColors[wordIdx] ?: if (inlinePink) accentColorArgb else COLOR_WHITE_ARGB
        val entry = StyledWord(
            index = wordIdx,
            rawText = clean,
            displayText = applyCase(clean, textCase),
            colorArgb = resolvedColor,
            isItalic = inlineItalic,
            segmentIndex = segIndex,
            hasExplicitColor = explicit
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
        val perClip = max(1, wordsPerClip)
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

fun buildVoiceSegments(
    styledWords: List<StyledWord>,
    timedWords: List<TimedWord>,
    splitMode: SplitMode,
    wordsPerClip: Int = splitMode.wordsPerClip.coerceAtLeast(1)
): List<VoiceCaptionSegment> {
    if (timedWords.isEmpty()) return emptyList()

    val combined = timedWords.mapIndexed { i, tw ->
        val styled = styledWords.getOrNull(i) ?: StyledWord(
            index = i,
            rawText = tw.text,
            displayText = tw.text,
            colorArgb = COLOR_WHITE_ARGB,
            isItalic = false,
            segmentIndex = i,
            hasExplicitColor = false
        )
        StyledTimedWord(
            word = styled,
            startMs = tw.startMs.coerceAtLeast(0L),
            endMs = max(tw.startMs + 60L, tw.endMs)
        )
    }

    val segments = mutableListOf<VoiceCaptionSegment>()
    if (splitMode == SplitMode.LINES) {
        var chunk = mutableListOf<StyledTimedWord>()
        for (i in combined.indices) {
            val item = combined[i]
            val prev = chunk.lastOrNull()
            val shouldBreak = prev != null && (
                (item.word.segmentIndex != prev.word.segmentIndex && i < styledWords.size) ||
                    (item.startMs - prev.endMs > 450L) ||
                    chunk.size >= 5
                )
            if (shouldBreak) {
                segments.add(
                    VoiceCaptionSegment(
                        index = segments.size,
                        startMs = chunk.first().startMs,
                        endMs = chunk.last().endMs,
                        words = chunk.toList()
                    )
                )
                chunk = mutableListOf()
            }
            chunk.add(item)
        }
        if (chunk.isNotEmpty()) {
            segments.add(
                VoiceCaptionSegment(
                    index = segments.size,
                    startMs = chunk.first().startMs,
                    endMs = chunk.last().endMs,
                    words = chunk.toList()
                )
            )
        }
    } else {
        val perGroup = max(1, wordsPerClip)
        var i = 0
        while (i < combined.size) {
            val endIdx = min(combined.size, i + perGroup)
            val slice = combined.subList(i, endIdx)
            segments.add(
                VoiceCaptionSegment(
                    index = segments.size,
                    startMs = slice.first().startMs,
                    endMs = slice.last().endMs,
                    words = slice.toList()
                )
            )
            i = endIdx
        }
    }

    return segments.mapIndexed { idx, seg ->
        val next = segments.getOrNull(idx + 1)
        val bridgedEnd = if (next != null && next.startMs > seg.endMs && next.startMs - seg.endMs <= 180L) {
            next.startMs
        } else {
            seg.endMs
        }
        seg.copy(endMs = bridgedEnd)
    }
}

fun findVoiceSegmentAt(segments: List<VoiceCaptionSegment>, timeMs: Long): VoiceCaptionSegment? {
    if (segments.isEmpty()) return null
    for (seg in segments) {
        if (timeMs in seg.startMs..seg.endMs) {
            return seg
        }
    }
    return null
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
    val rawDur = clip.customDurationMs ?: if (globalTrimEnabled) globalTrimMs else safeClipDur
    val clampedDur = min(max(200L, rawDur), safeClipDur)
    val maxStart = max(0L, safeClipDur - clampedDur)
    val clampedStart = min(max(0L, clip.trimStartMs), maxStart)
    return EffectiveTrim(clampedStart, clampedDur, maxStart, isCustom)
}

data class TimelinePlan(
    val entries: List<TimelineEntry>,
    val totalDurationMs: Long,
    val words: List<StyledWord>,
    val segments: List<CaptionSegment>,
    val voiceSegments: List<VoiceCaptionSegment> = emptyList(),
    val isVoiceSynced: Boolean = false
)

fun buildTimeline(state: EditorUiState): TimelinePlan {
    val effectiveWordsPerClip = state.wordsPerClip.coerceIn(1, 12)
    val (words, segments) = parseCaptions(
        text = state.captionText,
        splitMode = state.splitMode,
        textCase = state.textCase,
        wordColors = state.wordColors,
        accentColorArgb = state.accentColorArgb,
        wordsPerClip = effectiveWordsPerClip
    )

    val voiceActive = state.voice.timingMode == CaptionTimingMode.VOICE_SYNCED && state.voice.timedWords.isNotEmpty()
    val voiceSegments = if (voiceActive) {
        buildVoiceSegments(words, state.voice.timedWords, state.splitMode, effectiveWordsPerClip)
    } else {
        emptyList()
    }

    if (state.clips.isEmpty()) {
        return TimelinePlan(emptyList(), 0L, words, segments, voiceSegments, voiceActive)
    }

    val keepAudio = state.exportConfig.keepClipAudio
    val entries = ArrayList<TimelineEntry>()
    var cursor = 0L

    if (voiceActive && state.loopClipsToCaptions) {
        val voiceEndMs = max(
            state.voice.sourceDurationMs,
            voiceSegments.lastOrNull()?.endMs ?: 0L
        ).coerceAtLeast(1000L)
        var i = 0
        val maxEntriesGuard = 400
        while ((i < state.clips.size || cursor < voiceEndMs) && i < maxEntriesGuard) {
            val clipIndex = i % state.clips.size
            val clip = state.clips[clipIndex]
            val trim = effectiveTrim(clip, state.globalTrimEnabled, state.globalTrimMs)
            val spd = clip.speed.coerceIn(0.25f, 8f)
            val useSlice = kotlin.math.abs(spd - 1f) < 0.01f &&
                hasMatchingNormalizedSlice(clip, trim.trimStartMs, trim.trimDurationMs, keepAudio)
            val resolvedUri = if (useSlice) clip.normalizedSliceUri!! else clip.uri
            val resolvedStart = if (useSlice) 0L else trim.trimStartMs
            val naturalTimelineDur = max(150L, (trim.trimDurationMs / spd).toLong())
            val dur = if (i >= state.clips.size && cursor + naturalTimelineDur > voiceEndMs + 300L) {
                max(150L, voiceEndMs - cursor)
            } else {
                naturalTimelineDur
            }
            val srcDur = min(trim.trimDurationMs, max(150L, (dur * spd).toLong()))

            entries.add(
                TimelineEntry(
                    entryIndex = i,
                    clipIndex = clipIndex,
                    clip = clip,
                    clipStartMs = trim.trimStartMs,
                    playbackUri = resolvedUri,
                    playbackStartMs = resolvedStart,
                    isUsingNormalizedSlice = useSlice && srcDur == trim.trimDurationMs,
                    sourceDurationMs = srcDur,
                    durationMs = dur,
                    startTimeMs = cursor,
                    endTimeMs = cursor + dur,
                    words = emptyList()
                )
            )
            cursor += dur
            i += 1
        }
        return TimelinePlan(entries, cursor, words, segments, voiceSegments, true)
    }

    val totalEntries = when {
        voiceActive -> state.clips.size
        segments.isEmpty() -> state.clips.size
        state.loopClipsToCaptions -> max(state.clips.size, segments.size)
        else -> state.clips.size
    }

    for (i in 0 until totalEntries) {
        val clipIndex = i % state.clips.size
        val clip = state.clips[clipIndex]
        val trim = effectiveTrim(clip, state.globalTrimEnabled, state.globalTrimMs)
        val seg = if (voiceActive) null else segments.getOrNull(i)
        val spd = clip.speed.coerceIn(0.25f, 8f)
        val useSlice = kotlin.math.abs(spd - 1f) < 0.01f &&
            hasMatchingNormalizedSlice(clip, trim.trimStartMs, trim.trimDurationMs, keepAudio)
        val resolvedUri = if (useSlice) clip.normalizedSliceUri!! else clip.uri
        val resolvedStart = if (useSlice) 0L else trim.trimStartMs
        val srcDur = trim.trimDurationMs
        val timelineDur = max(150L, (srcDur / spd).toLong())

        entries.add(
            TimelineEntry(
                entryIndex = i,
                clipIndex = clipIndex,
                clip = clip,
                clipStartMs = trim.trimStartMs,
                playbackUri = resolvedUri,
                playbackStartMs = resolvedStart,
                isUsingNormalizedSlice = useSlice,
                sourceDurationMs = srcDur,
                durationMs = timelineDur,
                startTimeMs = cursor,
                endTimeMs = cursor + timelineDur,
                words = seg?.words ?: emptyList()
            )
        )
        cursor += timelineDur
    }

    return TimelinePlan(entries, cursor, words, segments, voiceSegments, voiceActive)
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
