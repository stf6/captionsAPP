package com.captionsapp.studio.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.os.Build
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.text.TextPaint
import com.captionsapp.studio.model.ActiveTimelinePosition
import com.captionsapp.studio.model.COLOR_WHITE_ARGB
import com.captionsapp.studio.model.CaptionStyle
import com.captionsapp.studio.model.FocusMode
import com.captionsapp.studio.model.FocusPointConfig
import com.captionsapp.studio.model.FontOption
import com.captionsapp.studio.model.HypnoOverlayConfig
import com.captionsapp.studio.model.StyledWord
import com.captionsapp.studio.model.TextAnimationType
import com.captionsapp.studio.model.TextDesignStyle
import com.captionsapp.studio.model.TransitionType
import com.captionsapp.studio.model.WatermarkAnimation
import com.captionsapp.studio.model.WatermarkBlendMode
import com.captionsapp.studio.model.WatermarkItem
import com.captionsapp.studio.model.VoiceCaptionSegment
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin

// Shared WYSIWYG Canvas renderer used by live Compose preview (with interactive caption bounds)
// AND Media3 Transformer BitmapOverlay export (where Hypno runs directly via OpenGL HypnoGlEffect).
// Supports CapCut & Filmora-style Text Designs (Cyber Neon, Inflated 3D, Typing Title, TV Retro RGB,
// Luminescent Mist, Love Hearts, Bold Sticker, Gradient, 3D Pop) identically across preview & export.
object OverlayCanvasRenderer {

    enum class OverlayLayerMode {
        ALL,
        BEHIND_TEXT_ONLY,
        FRONT_ONLY
    }

    data class CaptionBounds(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val rotationDeg: Float = 0f
    ) {
        val width: Float get() = (right - left).coerceAtLeast(1f)
        val height: Float get() = (bottom - top).coerceAtLeast(1f)
        val centerX: Float get() = (left + right) * 0.5f
        val centerY: Float get() = (top + bottom) * 0.5f
    }

    private data class WordRenderInput(
        val word: StyledWord,
        val overrideColorArgb: Int? = null,
        val isActiveWord: Boolean = false,
        val wordStartOffsetMs: Long = 0L
    )

    private data class MeasuredWord(
        val input: WordRenderInput,
        val width: Float,
        val italic: Boolean,
        val positionInSegment: Int
    )

    private data class WrappedLine(
        val words: List<MeasuredWord>,
        val width: Float
    )

    fun drawOverlay(
        canvas: Canvas,
        width: Int,
        height: Int,
        context: Context,
        active: ActiveTimelinePosition?,
        previewWordsFallback: List<StyledWord>,
        style: CaptionStyle,
        fontOption: FontOption?,
        focus: FocusPointConfig,
        focusEmojiBitmap: Bitmap?,
        transitionType: TransitionType,
        transitionDurationMs: Long,
        globalTimeMs: Long,
        hypnoForPreview: HypnoOverlayConfig? = null,
        voiceSegment: VoiceCaptionSegment? = null,
        isVoiceSynced: Boolean = false,
        activeWordHighlight: Boolean = false,
        accentColorArgb: Int = Color.WHITE,
        settledPreviewOverride: Boolean = false,
        layerMode: OverlayLayerMode = OverlayLayerMode.ALL,
        skipCaptions: Boolean = false
    ): CaptionBounds? {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return null

        val drawBackdrop = layerMode == OverlayLayerMode.ALL
        val drawFrontChrome = layerMode == OverlayLayerMode.ALL || layerMode == OverlayLayerMode.FRONT_ONLY

        // 1. Soft background dim
        if (drawBackdrop && style.dimBackground) {
            val dimPaint = Paint().apply {
                color = Color.argb(66, 0, 0, 0)
            }
            canvas.drawRect(0f, 0f, w, h, dimPaint)
        }

        // 2. Smooth clip boundary transition
        if (drawFrontChrome && active != null && transitionType != TransitionType.NONE && transitionDurationMs > 0L) {
            drawTransitionOverlay(
                canvas = canvas,
                w = w,
                h = h,
                localTimeMs = active.localTimeMs,
                clipDurationMs = active.entry.durationMs,
                entryIndex = active.entry.entryIndex,
                transitionType = transitionType,
                transitionDurationMs = transitionDurationMs
            )
        }

        // 3. 60fps Hypno Overlay (in live preview via AGSL RuntimeShader; in export via HypnoGlEffect / DepthCompositeGlEffect)
        if (drawBackdrop && hypnoForPreview != null) {
            HypnoOverlayRenderer.drawPreviewHypno(
                canvas = canvas,
                width = width,
                height = height,
                globalTimeSec = globalTimeMs / 1000f,
                config = hypnoForPreview
            )
        }

        val scaleFactor = min(w, h) / 1080f

        // 4. Center Focus Point (iOS Emoji, Glowing Dot, or Concentric Ring)
        if (drawFrontChrome && focus.enabled) {
            drawCenterFocusPoint(
                canvas = canvas,
                w = w,
                h = h,
                scaleFactor = scaleFactor,
                globalTimeSec = globalTimeMs / 1000f,
                focus = focus,
                emojiBitmap = focusEmojiBitmap
            )
        }

        if (skipCaptions) return null

        // 5. Styled & Animated Captions (Clip-Synced OR Voice-Synced)
        val effectiveAnim = if (style.animationType != TextAnimationType.NONE) {
            style.animationType
        } else if (style.popAnim) {
            TextAnimationType.POP
        } else {
            TextAnimationType.NONE
        }

        if (isVoiceSynced) {
            val seg = voiceSegment ?: return null
            val segDurMs = max(200L, seg.endMs - seg.startMs)
            val segLocalMs = if (settledPreviewOverride) segDurMs else max(0L, globalTimeMs - seg.startMs)
            val inputs = seg.words.map { stw ->
                val isSpokenNow = !settledPreviewOverride && globalTimeMs in stw.startMs..stw.endMs
                val shouldAccent = (activeWordHighlight || effectiveAnim == TextAnimationType.KARAOKE_POP) &&
                    seg.words.size > 1 && isSpokenNow && !stw.word.hasExplicitColor
                WordRenderInput(
                    word = stw.word,
                    overrideColorArgb = if (shouldAccent) accentColorArgb else null,
                    isActiveWord = isSpokenNow,
                    wordStartOffsetMs = max(0L, stw.startMs - seg.startMs)
                )
            }
            if (inputs.isNotEmpty()) {
                return drawCaptionWords(
                    canvas = canvas,
                    w = w,
                    h = h,
                    scaleFactor = scaleFactor,
                    context = context,
                    wordInputs = inputs,
                    captionStyle = style,
                    effectiveAnim = effectiveAnim,
                    fontOption = fontOption,
                    focus = focus,
                    localTimeMs = segLocalMs,
                    segmentDurationMs = segDurMs,
                    globalTimeSec = globalTimeMs / 1000f,
                    accentColorArgb = accentColorArgb,
                    settledPreviewOverride = settledPreviewOverride
                )
            }
            return null
        } else {
            val words = active?.entry?.words ?: previewWordsFallback
            val segDurMs = active?.entry?.durationMs ?: 1000L
            val localMs = if (settledPreviewOverride) segDurMs else (active?.localTimeMs ?: 500L)
            if (words.isNotEmpty()) {
                val activeWordIdx = if (!settledPreviewOverride && words.size > 1 &&
                    (effectiveAnim == TextAnimationType.KARAOKE_POP || style.designStyle == TextDesignStyle.HIGHLIGHT_BOX)
                ) {
                    val frac = (localMs.toFloat() / max(200L, segDurMs).toFloat()).coerceIn(0f, 0.999f)
                    (frac * words.size).toInt().coerceIn(0, words.lastIndex)
                } else if (words.size == 1) {
                    0
                } else {
                    -1
                }

                val staggerMs = min(130L, max(55L, (segDurMs * 0.55f / max(1, words.size)).roundToLong()))
                val inputs = words.mapIndexed { idx, word ->
                    val isActive = idx == activeWordIdx
                    val shouldAccent = effectiveAnim == TextAnimationType.KARAOKE_POP &&
                        words.size > 1 && isActive && !word.hasExplicitColor
                    WordRenderInput(
                        word = word,
                        overrideColorArgb = if (shouldAccent) accentColorArgb else null,
                        isActiveWord = isActive,
                        wordStartOffsetMs = idx * staggerMs
                    )
                }

                return drawCaptionWords(
                    canvas = canvas,
                    w = w,
                    h = h,
                    scaleFactor = scaleFactor,
                    context = context,
                    wordInputs = inputs,
                    captionStyle = style,
                    effectiveAnim = effectiveAnim,
                    fontOption = fontOption,
                    focus = focus,
                    localTimeMs = localMs,
                    segmentDurationMs = segDurMs,
                    globalTimeSec = globalTimeMs / 1000f,
                    accentColorArgb = accentColorArgb,
                    settledPreviewOverride = settledPreviewOverride
                )
            }
            return null
        }
    }

    private fun drawTransitionOverlay(
        canvas: Canvas,
        w: Float,
        h: Float,
        localTimeMs: Long,
        clipDurationMs: Long,
        entryIndex: Int,
        transitionType: TransitionType,
        transitionDurationMs: Long
    ) {
        val halfDur = min(transitionDurationMs.toFloat() / 2f, clipDurationMs.toFloat() * 0.42f)
        if (halfDur <= 1f) return

        var intensity = 0f
        if (entryIndex > 0 && localTimeMs < halfDur) {
            val t = 1f - (localTimeMs / halfDur)
            intensity = max(intensity, t * t)
        }
        val distToEnd = clipDurationMs - localTimeMs
        if (distToEnd in 0..halfDur.toLong()) {
            val t = 1f - (distToEnd / halfDur)
            intensity = max(intensity, t * t)
        }

        if (intensity <= 0.01f) return

        val color = when (transitionType) {
            TransitionType.DIP_BLACK -> Color.argb((intensity * 215f).roundToInt().coerceIn(0, 255), 0, 0, 0)
            TransitionType.WHITE_FLASH -> Color.argb((intensity * 190f).roundToInt().coerceIn(0, 255), 255, 255, 255)
            TransitionType.PINK_FLASH -> Color.argb((intensity * 185f).roundToInt().coerceIn(0, 255), 244, 122, 212)
            TransitionType.NONE -> return
        }

        val p = Paint().apply { this.color = color }
        canvas.drawRect(0f, 0f, w, h, p)
    }

    private fun drawCenterFocusPoint(
        canvas: Canvas,
        w: Float,
        h: Float,
        scaleFactor: Float,
        globalTimeSec: Float,
        focus: FocusPointConfig,
        emojiBitmap: Bitmap?
    ) {
        val baseSize = max(20f, focus.sizePx * scaleFactor)
        val pulse = if (focus.pulse) 1f + 0.065f * sin(globalTimeSec * 2.4f) else 1f
        val size = baseSize * pulse
        val cx = w / 2f
        val cy = h / 2f

        val r = Color.red(focus.glowColorArgb)
        val g = Color.green(focus.glowColorArgb)
        val b = Color.blue(focus.glowColorArgb)

        canvas.save()
        canvas.translate(cx, cy)

        if (focus.glow) {
            val haloR = size * 0.92f
            val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    0f,
                    0f,
                    haloR,
                    intArrayOf(
                        Color.argb(128, r, g, b),
                        Color.argb(46, r, g, b),
                        Color.argb(0, r, g, b)
                    ),
                    floatArrayOf(0.08f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawCircle(0f, 0f, haloR, haloPaint)
        }

        when (focus.mode) {
            FocusMode.DOT -> {
                val dotR = size * 0.24f
                val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    setShadowLayer(max(4f, 22f * scaleFactor), 0f, 0f, Color.argb(190, r, g, b))
                }
                canvas.drawCircle(0f, 0f, dotR, fillPaint)

                val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    strokeWidth = max(2f, 5f * scaleFactor)
                    color = Color.argb(230, r, g, b)
                }
                canvas.drawCircle(0f, 0f, dotR * 1.55f, ringPaint)
            }

            FocusMode.RING -> {
                val outerR = size * 0.44f
                val outerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    strokeWidth = max(2f, 6f * scaleFactor)
                    color = Color.argb(242, r, g, b)
                    setShadowLayer(max(4f, 18f * scaleFactor), 0f, 0f, Color.argb(180, r, g, b))
                }
                canvas.drawCircle(0f, 0f, outerR, outerPaint)

                val midPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.style = Paint.Style.STROKE
                    strokeWidth = max(1.5f, 3f * scaleFactor)
                    color = Color.argb(205, 255, 255, 255)
                }
                canvas.drawCircle(0f, 0f, outerR * 0.64f, midPaint)

                val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                }
                canvas.drawCircle(0f, 0f, size * 0.12f, corePaint)
            }

            FocusMode.EMOJI -> {
                val bmp = emojiBitmap ?: EmojiCache.getCachedBitmap(focus.emoji)
                if (bmp != null && !bmp.isRecycled) {
                    val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    val dst = RectF(-size / 2f, -size / 2f, size / 2f, size / 2f)
                    canvas.drawBitmap(bmp, null, dst, bmpPaint)
                } else {
                    val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        textSize = size * 0.86f
                        textAlign = Paint.Align.CENTER
                        color = Color.WHITE
                    }
                    val fm = textPaint.fontMetrics
                    val baselineOffset = -(fm.ascent + fm.descent) / 2f
                    canvas.drawText(EmojiCache.extractPrimaryEmoji(focus.emoji), 0f, baselineOffset, textPaint)
                }
            }
        }

        canvas.restore()
    }

    private fun springBounceScale(elapsedMs: Long, durMs: Float = 230f): Float {
        if (elapsedMs >= durMs) return 1f
        val t = (elapsedMs.toFloat() / durMs).coerceIn(0f, 1f)
        val damped = exp(-5.2 * t) * cos(9.8 * t)
        return (1.0 - 0.38 * damped).toFloat().coerceIn(0.55f, 1.16f)
    }

    private fun isLightColor(argb: Int): Boolean {
        val lum = 0.299f * Color.red(argb) + 0.587f * Color.green(argb) + 0.114f * Color.blue(argb)
        return lum > 158f
    }

    private fun multiplyAlpha(argb: Int, alphaMul: Float): Int {
        val a = (Color.alpha(argb) * alphaMul).roundToInt().coerceIn(0, 255)
        return Color.argb(a, Color.red(argb), Color.green(argb), Color.blue(argb))
    }

    private fun drawMiniHeart(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        colorArgb: Int,
        alpha: Float,
        tiltDeg: Float = 0f
    ) {
        if (alpha <= 0.01f || radius <= 1f) return
        val path = Path().apply {
            moveTo(0f, radius * 0.72f)
            cubicTo(-radius * 1.15f, radius * 0.05f, -radius * 1.05f, -radius * 0.88f, 0f, -radius * 0.30f)
            cubicTo(radius * 1.05f, -radius * 0.88f, radius * 1.15f, radius * 0.05f, 0f, radius * 0.72f)
            close()
        }
        canvas.save()
        canvas.translate(cx, cy)
        if (tiltDeg != 0f) canvas.rotate(tiltDeg)
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = multiplyAlpha(colorArgb, 0.35f * alpha)
            this.style = Paint.Style.FILL
        }
        canvas.drawCircle(0f, 0f, radius * 1.35f, glowPaint)

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = multiplyAlpha(colorArgb, alpha)
            this.style = Paint.Style.FILL
            setShadowLayer(radius * 0.5f, 0f, 0f, multiplyAlpha(colorArgb, 0.75f * alpha))
        }
        canvas.drawPath(path, fillPaint)

        val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb((180 * alpha).roundToInt().coerceIn(0, 255), 255, 255, 255)
            this.style = Paint.Style.FILL
        }
        canvas.drawCircle(-radius * 0.32f, -radius * 0.25f, radius * 0.17f, highlightPaint)
        canvas.restore()
    }

    private fun drawCaptionWords(
        canvas: Canvas,
        w: Float,
        h: Float,
        scaleFactor: Float,
        context: Context,
        wordInputs: List<WordRenderInput>,
        captionStyle: CaptionStyle,
        effectiveAnim: TextAnimationType,
        fontOption: FontOption?,
        focus: FocusPointConfig,
        localTimeMs: Long,
        segmentDurationMs: Long,
        globalTimeSec: Float,
        accentColorArgb: Int,
        settledPreviewOverride: Boolean
    ): CaptionBounds {
        val fontSize = max(14f, captionStyle.fontSizePx * scaleFactor)
        val regularTypeface = FontManager.resolveTypeface(context, fontOption, captionStyle.isBold, captionStyle.isItalic)
        val italicTypeface = FontManager.resolveTypeface(context, fontOption, captionStyle.isBold, true)

        val measurePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = fontSize
            typeface = regularTypeface
            letterSpacing = captionStyle.letterSpacingEm
            textAlign = Paint.Align.LEFT
        }

        val maxLineWidth = w * (captionStyle.maxWidthPercent / 100f).coerceIn(0.25f, 0.94f)
        val spaceWidth = measurePaint.measureText(" ")

        var longestWordWidth = 0f
        val measured = wordInputs.mapIndexed { posIdx, input ->
            val useItalic = captionStyle.isItalic || input.word.isItalic
            measurePaint.typeface = if (useItalic) italicTypeface else regularTypeface
            val mw = measurePaint.measureText(input.word.displayText)
            if (mw > longestWordWidth) longestWordWidth = mw
            MeasuredWord(input, mw, useItalic, posIdx)
        }

        val fitScale = if (longestWordWidth > maxLineWidth && longestWordWidth > 0f) {
            maxLineWidth / longestWordWidth
        } else {
            1f
        }

        val wrapMax = maxLineWidth / fitScale
        val lines = mutableListOf<WrappedLine>()
        var currentWords = mutableListOf<MeasuredWord>()
        var currentWidth = 0f

        for (mw in measured) {
            val added = if (currentWords.isEmpty()) mw.width else spaceWidth + mw.width
            if (currentWords.isNotEmpty() && currentWidth + added > wrapMax) {
                lines.add(WrappedLine(currentWords, currentWidth))
                currentWords = mutableListOf(mw)
                currentWidth = mw.width
            } else {
                currentWords.add(mw)
                currentWidth += added
            }
        }
        if (currentWords.isNotEmpty()) {
            lines.add(WrappedLine(currentWords, currentWidth))
        }

        val lineHeight = fontSize * 1.22f
        val totalTextHeight = lines.size * lineHeight
        val maxVisualLineW = lines.maxOfOrNull { it.width } ?: (fontSize * 2f)
        val scaledHalfTextW = (maxVisualLineW * fitScale) / 2f
        val scaledHalfTextH = (totalTextHeight * fitScale) / 2f

        val centerX = (captionStyle.posXPercent / 100f) * w
        var centerY = (captionStyle.posYPercent / 100f) * h

        if (focus.enabled) {
            val focusVisualH = max(20f, focus.sizePx * scaleFactor)
            val gapPx = focus.captionGapPx * scaleFactor
            val fineShift = ((captionStyle.posYPercent - 50f) / 100f) * h * 0.5f
            val desiredY = h / 2f + focusVisualH / 2f + gapPx + scaledHalfTextH + fineShift
            val minY = h / 2f + focusVisualH / 2f + 12f * scaleFactor + scaledHalfTextH
            val maxY = h - scaledHalfTextH - 28f * scaleFactor
            centerY = min(max(desiredY, minY), max(minY, maxY))
        }

        val padBoxX = max(14f * scaleFactor, fontSize * fitScale * 0.24f)
        val padBoxY = max(10f * scaleFactor, fontSize * fitScale * 0.16f)
        val customBoxHalfW = if (captionStyle.maxWidthPercent < 83.5f) {
            max(scaledHalfTextW + padBoxX, maxLineWidth * 0.5f)
        } else {
            scaledHalfTextW + padBoxX
        }
        val reportedBounds = CaptionBounds(
            left = centerX - customBoxHalfW,
            top = centerY - scaledHalfTextH - padBoxY,
            right = centerX + customBoxHalfW,
            bottom = centerY + scaledHalfTextH + padBoxY,
            rotationDeg = captionStyle.rotationDeg
        )

        var blockScale = 1f
        var blockOffsetX = 0f
        var blockOffsetY = 0f
        var blockAlpha = 1f
        var blurRevealProgress = 1f
        var animExtraSpacingEm = 0f

        when (effectiveAnim) {
            TextAnimationType.POP -> {
                blockScale = springBounceScale(localTimeMs, 230f)
                blockAlpha = (localTimeMs / 65f).coerceIn(0f, 1f)
            }
            TextAnimationType.ZOOM_PUNCH -> {
                val p = (localTimeMs / 220f).coerceIn(0f, 1f)
                val eased = 1f - (1f - p).pow(3)
                blockScale = 1.68f - 0.68f * eased
                blockAlpha = (localTimeMs / 75f).coerceIn(0f, 1f)
            }
            TextAnimationType.SLIDE_UP -> {
                val p = (localTimeMs / 210f).coerceIn(0f, 1f)
                val eased = 1f - (1f - p).pow(3)
                blockOffsetY = (1f - eased) * 52f * scaleFactor
                blockAlpha = (localTimeMs / 140f).coerceIn(0f, 1f)
            }
            TextAnimationType.BLUR_REVEAL -> {
                val p = (localTimeMs / 250f).coerceIn(0f, 1f)
                val eased = 1f - (1f - p).pow(2)
                blurRevealProgress = eased
                blockScale = 1.13f - 0.13f * eased
                blockAlpha = eased.coerceIn(0f, 1f)
            }
            TextAnimationType.CINEMATIC_TRACK -> {
                val p = (localTimeMs / 340f).coerceIn(0f, 1f)
                val eased = 1f - (1f - p).pow(3)
                animExtraSpacingEm = (1f - eased) * 0.14f
                blockScale = 0.94f + 0.06f * eased
                blockAlpha = (localTimeMs / 180f).coerceIn(0f, 1f)
            }
            TextAnimationType.GLITCH_IN -> {
                if (localTimeMs < 240L) {
                    val decay = 1f - (localTimeMs / 240f)
                    blockOffsetX = sin(localTimeMs * 0.11f) * 26f * decay * scaleFactor
                    blockOffsetY = cos(localTimeMs * 0.09f) * 8f * decay * scaleFactor
                    blockAlpha = if ((localTimeMs / 28L) % 3L == 0L) 0.55f else 1f
                }
            }
            else -> Unit
        }

        if (blockAlpha <= 0.01f) return reportedBounds

        val totalCharsInBlock = wordInputs.sumOf { it.word.displayText.length }.coerceAtLeast(1)
        val typewriterCharsAllowed: Int = if (effectiveAnim == TextAnimationType.TYPEWRITER && !settledPreviewOverride) {
            val typeDur = min(max(320f, segmentDurationMs * 0.68f), 900f)
            val frac = (localTimeMs.toFloat() / typeDur).coerceIn(0f, 1f)
            max(1, (frac * totalCharsInBlock).roundToInt())
        } else {
            Int.MAX_VALUE
        }

        val intensity = (captionStyle.designIntensity / 100f).coerceIn(0.15f, 1.0f)
        val fm = measurePaint.fontMetrics
        val baselineOffset = -(fm.ascent + fm.descent) / 2f

        canvas.save()
        canvas.translate(centerX + blockOffsetX, centerY + blockOffsetY)
        if (captionStyle.rotationDeg != 0f) {
            canvas.rotate(captionStyle.rotationDeg)
        }
        val totalScale = fitScale * blockScale
        if (totalScale != 1f) {
            canvas.scale(totalScale, totalScale)
        }

        // Subtle ambient atmospheric backlight behind NEON and LUMINESCENT blocks (soft horizontal bloom, never boxy)
        if (captionStyle.designStyle == TextDesignStyle.LUMINESCENT ||
            captionStyle.designStyle == TextDesignStyle.NEON ||
            captionStyle.designStyle == TextDesignStyle.HOLLOW_NEON ||
            captionStyle.designStyle == TextDesignStyle.RAINBOW_NEON ||
            captionStyle.designStyle == TextDesignStyle.FIRE_EMBERS
        ) {
            val isNeon = captionStyle.designStyle == TextDesignStyle.NEON
            val mistRx = max(fontSize * 1.6f, maxVisualLineW * 0.78f)
            val mistRy = max(fontSize * 0.85f, totalTextHeight * 0.78f)
            val mistR = max(mistRx, mistRy)
            val mistColor = if (accentColorArgb == COLOR_WHITE_ARGB) 0xFFAEDDFF.toInt() else accentColorArgb
            val pulse = if (isNeon) 1f else (0.86f + 0.14f * sin(globalTimeSec * 2.4f))
            val peakAlpha = (if (isNeon) (0.14f + 0.14f * intensity) else (0.16f + 0.14f * intensity)) * pulse * blockAlpha
            val mistPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    0f,
                    0f,
                    mistR,
                    intArrayOf(
                        multiplyAlpha(mistColor, peakAlpha),
                        multiplyAlpha(mistColor, peakAlpha * 0.35f),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0.0f, 0.52f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.save()
            canvas.scale(1f, (mistRy / mistR).coerceIn(0.36f, 0.85f))
            canvas.drawCircle(0f, 0f, mistR, mistPaint)
            canvas.restore()
        }

        // Frosted Glass Pill background behind the entire caption block
        if (captionStyle.designStyle == TextDesignStyle.GLASS_PILL) {
            val padX = fontSize * 0.42f
            val padY = fontSize * 0.24f
            val rect = RectF(
                -maxVisualLineW / 2f - padX,
                -totalTextHeight / 2f - padY,
                maxVisualLineW / 2f + padX,
                totalTextHeight / 2f + padY
            )
            val cornerR = fontSize * 0.30f
            val bgAlpha = ((115 + 100 * intensity) * blockAlpha).roundToInt().coerceIn(0, 235)
            val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(bgAlpha, 14, 14, 22)
                this.style = Paint.Style.FILL
            }
            canvas.drawRoundRect(rect, cornerR, cornerR, pillPaint)

            val borderAlpha = ((55 + 55 * intensity) * blockAlpha).roundToInt().coerceIn(0, 180)
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(borderAlpha, 255, 255, 255)
                this.style = Paint.Style.STROKE
                strokeWidth = max(1.5f, 3.2f * scaleFactor)
            }
            canvas.drawRoundRect(rect, cornerR, cornerR, borderPaint)
        }

        if (captionStyle.designStyle == TextDesignStyle.SOFT_EDITORIAL) {
            val padX = fontSize * 0.44f
            val padY = fontSize * 0.22f
            val rect = RectF(
                -maxVisualLineW / 2f - padX,
                -totalTextHeight / 2f - padY,
                maxVisualLineW / 2f + padX,
                totalTextHeight / 2f + padY
            )
            val cornerR = fontSize * 0.08f
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb((180 * blockAlpha).roundToInt().coerceIn(0, 220), 10, 10, 14)
                this.style = Paint.Style.FILL
            }
            canvas.drawRoundRect(rect, cornerR, cornerR, bgPaint)
            val rimColor = if (accentColorArgb == COLOR_WHITE_ARGB) 0xFFEAD7F5.toInt() else accentColorArgb
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = multiplyAlpha(rimColor, (0.65f + 0.30f * intensity) * blockAlpha)
                this.style = Paint.Style.STROKE
                strokeWidth = max(1.5f, 2.8f * scaleFactor)
            }
            canvas.drawRoundRect(rect, cornerR, cornerR, borderPaint)
        }

        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = fontSize
            letterSpacing = captionStyle.letterSpacingEm + animExtraSpacingEm
            textAlign = Paint.Align.LEFT
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        }

        val shadowAlpha = ((captionStyle.shadowStrength / 100f) * 165f * blockAlpha).roundToInt().coerceIn(0, 255)
        val gradTheme = captionStyle.gradientTheme

        var charsEmittedSoFar = 0
        var cursorDrawX = 0f
        var cursorDrawY = 0f
        var drewAnyTypewriterChar = false

        lines.forEachIndexed { lineIdx, line ->
            val yCenter = -totalTextHeight / 2f + lineHeight * (lineIdx + 0.5f)
            var x = -line.width / 2f

            line.words.forEachIndexed { wIdx, mw ->
                val wordInput = mw.input
                val fullWordText = wordInput.word.displayText

                val wordText: String = if (effectiveAnim == TextAnimationType.TYPEWRITER && !settledPreviewOverride) {
                    val remaining = typewriterCharsAllowed - charsEmittedSoFar
                    charsEmittedSoFar += fullWordText.length
                    when {
                        remaining <= 0 -> ""
                        remaining >= fullWordText.length -> fullWordText
                        else -> fullWordText.substring(0, remaining)
                    }
                } else {
                    fullWordText
                }

                var wordScale = 1f
                var wordAlpha = blockAlpha
                var wordOffsetY = 0f

                when (effectiveAnim) {
                    TextAnimationType.WORD_REVEAL -> {
                        val elapsed = localTimeMs - wordInput.wordStartOffsetMs
                        if (elapsed < 0L) {
                            wordAlpha = 0f
                        } else {
                            wordScale = springBounceScale(elapsed, 180f)
                            wordAlpha = (elapsed / 60f).coerceIn(0f, 1f) * blockAlpha
                        }
                    }
                    TextAnimationType.KARAOKE_POP -> {
                        if (wordInput.isActiveWord) {
                            wordScale = 1.14f
                            wordOffsetY = -4f * scaleFactor
                        }
                    }
                    TextAnimationType.FLOAT_WAVE -> {
                        val phase = globalTimeSec * 4.0f - mw.positionInSegment * 0.78f
                        wordOffsetY = sin(phase) * (9f + 7f * intensity) * scaleFactor
                    }
                    else -> Unit
                }

                if (wordAlpha > 0.01f && wordText.isNotEmpty()) {
                    val baseColor = wordInput.overrideColorArgb ?: wordInput.word.colorArgb
                    val wordCenterX = x + mw.width / 2f
                    val drawBaselineY = yCenter + baselineOffset

                    canvas.save()
                    if (wordScale != 1f || wordOffsetY != 0f) {
                        canvas.translate(wordCenterX, yCenter + wordOffsetY)
                        if (wordScale != 1f) canvas.scale(wordScale, wordScale)
                        canvas.translate(-wordCenterX, -yCenter)
                    }

                    textPaint.typeface = if (mw.italic) italicTypeface else regularTypeface
                    textPaint.shader = null
                    textPaint.maskFilter = null
                    textPaint.clearShadowLayer()

                    var boxAdjustedTextColor = baseColor
                    if (captionStyle.designStyle == TextDesignStyle.HIGHLIGHT_BOX) {
                        val shouldBox = wordInput.isActiveWord || wordInput.word.hasExplicitColor || wordInputs.size == 1
                        if (shouldBox) {
                            val pillColor = if (baseColor != COLOR_WHITE_ARGB) baseColor else accentColorArgb
                            val padX = fontSize * 0.22f
                            val padY = fontSize * 0.12f
                            val boxRect = RectF(
                                x - padX,
                                yCenter - fontSize * 0.56f - padY,
                                x + mw.width + padX,
                                yCenter + fontSize * 0.56f + padY
                            )
                            val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = multiplyAlpha(pillColor, (0.78f + 0.22f * intensity) * wordAlpha)
                                this.style = Paint.Style.FILL
                            }
                            canvas.drawRoundRect(boxRect, fontSize * 0.22f, fontSize * 0.22f, boxPaint)
                            boxAdjustedTextColor = if (isLightColor(pillColor)) Color.rgb(18, 12, 20) else Color.WHITE
                        }
                    }

                    if (effectiveAnim == TextAnimationType.BLUR_REVEAL && blurRevealProgress < 0.96f) {
                        val softness = 1f - blurRevealProgress
                        val blurRad = (fontSize * 0.24f * softness).coerceIn(1.5f, 48f)
                        textPaint.style = Paint.Style.FILL
                        textPaint.maskFilter = BlurMaskFilter(blurRad, BlurMaskFilter.Blur.NORMAL)
                        textPaint.color = multiplyAlpha(baseColor, 0.55f * softness * wordAlpha)
                        canvas.drawText(wordText, x, drawBaselineY, textPaint)
                        textPaint.maskFilter = null
                    }

                    when (captionStyle.designStyle) {
                        TextDesignStyle.CLEAN, TextDesignStyle.GLASS_PILL, TextDesignStyle.HIGHLIGHT_BOX -> {
                            textPaint.style = Paint.Style.FILL
                            if (shadowAlpha > 0 && captionStyle.designStyle != TextDesignStyle.HIGHLIGHT_BOX) {
                                textPaint.setShadowLayer(
                                    max(2f, 18f * scaleFactor),
                                    0f,
                                    max(1f, 4f * scaleFactor),
                                    Color.argb((shadowAlpha * wordAlpha).roundToInt().coerceIn(0, 255), 0, 0, 0)
                                )
                            }
                            textPaint.color = multiplyAlpha(boxAdjustedTextColor, wordAlpha)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)
                        }

                        TextDesignStyle.OUTLINE -> {
                            val strokeW = max(3f, fontSize * (0.09f + 0.11f * intensity))
                            textPaint.style = Paint.Style.STROKE
                            textPaint.strokeWidth = strokeW
                            textPaint.color = Color.argb((245 * wordAlpha).roundToInt().coerceIn(0, 255), 10, 10, 14)
                            if (shadowAlpha > 0) {
                                textPaint.setShadowLayer(
                                    max(2f, 12f * scaleFactor),
                                    0f,
                                    max(2f, 8f * scaleFactor),
                                    Color.argb((210 * wordAlpha).roundToInt().coerceIn(0, 255), 0, 0, 0)
                                )
                            }
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)

                            textPaint.clearShadowLayer()
                            textPaint.style = Paint.Style.FILL
                            textPaint.color = multiplyAlpha(baseColor, wordAlpha)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)
                        }

                        TextDesignStyle.NEON -> {
                            // True multi-pass Gaussian Neon Bloom (Filmora 'WINTER' / 'Glow Title' look)
                            val glowColor = if (baseColor == COLOR_WHITE_ARGB) accentColorArgb else baseColor
                            val outerRad = (fontSize * (0.24f + 0.26f * intensity)).coerceIn(3f, 68f)
                            val midRad = (fontSize * (0.10f + 0.10f * intensity)).coerceIn(2f, 32f)
                            val tightRad = (fontSize * (0.032f + 0.025f * intensity)).coerceIn(1f, 12f)

                            // Pass 1: Wide lush atmospheric bloom (drawn twice for rich neon falloff)
                            textPaint.style = Paint.Style.FILL
                            textPaint.maskFilter = BlurMaskFilter(outerRad, BlurMaskFilter.Blur.NORMAL)
                            textPaint.color = multiplyAlpha(glowColor, (0.48f + 0.26f * intensity) * wordAlpha)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)

                            // Pass 2: Medium saturated neon halo
                            textPaint.maskFilter = BlurMaskFilter(midRad, BlurMaskFilter.Blur.NORMAL)
                            textPaint.color = multiplyAlpha(blendTowardWhite(glowColor, 0.18f), 0.90f * wordAlpha)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)

                            // Pass 3: Tight bright inner plasma rim
                            textPaint.maskFilter = BlurMaskFilter(tightRad, BlurMaskFilter.Blur.NORMAL)
                            textPaint.color = multiplyAlpha(blendTowardWhite(glowColor, 0.58f), 0.95f * wordAlpha)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)

                            // Pass 4: Razor-sharp blinding white/tinted hot core
                            textPaint.maskFilter = null
                            val coreColor = if (baseColor == COLOR_WHITE_ARGB) Color.WHITE else blendTowardWhite(baseColor, 0.82f)
                            textPaint.color = multiplyAlpha(coreColor, wordAlpha)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)
                        }

                        TextDesignStyle.GRADIENT -> {
                            val rimW = max(2f, fontSize * (0.04f + 0.04f * intensity))
                            textPaint.style = Paint.Style.STROKE
                            textPaint.strokeWidth = rimW
                            textPaint.color = Color.argb((170 * wordAlpha).roundToInt().coerceIn(0, 255), 10, 8, 16)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)

                            textPaint.style = Paint.Style.FILL
                            if (!wordInput.word.hasExplicitColor && wordInput.overrideColorArgb == null) {
                                textPaint.shader = LinearGradient(
                                    x,
                                    yCenter - fontSize * 0.55f,
                                    x + mw.width,
                                    yCenter + fontSize * 0.55f,
                                    intArrayOf(
                                        multiplyAlpha(gradTheme.startArgb, wordAlpha),
                                        multiplyAlpha(gradTheme.midArgb, wordAlpha),
                                        multiplyAlpha(gradTheme.endArgb, wordAlpha)
                                    ),
                                    floatArrayOf(0f, 0.5f, 1f),
                                    Shader.TileMode.CLAMP
                                )
                                textPaint.color = Color.WHITE
                            } else {
                                textPaint.color = multiplyAlpha(baseColor, wordAlpha)
                            }
                            if (shadowAlpha > 0) {
                                textPaint.setShadowLayer(
                                    max(2f, 16f * scaleFactor),
                                    0f,
                                    max(1f, 4f * scaleFactor),
                                    Color.argb((shadowAlpha * wordAlpha).roundToInt().coerceIn(0, 255), 0, 0, 0)
                                )
                            }
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)
                        }

                        TextDesignStyle.DEPTH_3D -> {
                            val layers = (3 + (intensity * 4f).roundToInt()).coerceIn(3, 7)
                            val stepPx = max(1.5f, fontSize * 0.018f)
                            val extrudeTint = if (baseColor == COLOR_WHITE_ARGB) darkenColor(accentColorArgb, 0.45f) else darkenColor(baseColor, 0.38f)

                            textPaint.style = Paint.Style.FILL
                            textPaint.color = multiplyAlpha(extrudeTint, 0.92f * wordAlpha)
                            for (d in layers downTo 1) {
                                canvas.drawText(wordText, x + d * stepPx * 0.85f, drawBaselineY + d * stepPx * 1.15f, textPaint)
                            }

                            textPaint.style = Paint.Style.STROKE
                            textPaint.strokeWidth = max(2f, fontSize * 0.055f)
                            textPaint.color = Color.argb((230 * wordAlpha).roundToInt().coerceIn(0, 255), 14, 10, 18)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)

                            textPaint.style = Paint.Style.FILL
                            textPaint.color = multiplyAlpha(baseColor, wordAlpha)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)
                        }

                        TextDesignStyle.INFLATED_3D -> {
                            // Puffy glossy 3D bubble look (Filmora "Inflated" style)
                            val bubbleTone = if (baseColor == COLOR_WHITE_ARGB) accentColorArgb else baseColor
                            val deepShade = darkenColor(bubbleTone, 0.42f)
                            val midTone = blendTowardWhite(bubbleTone, 0.14f)
                            val topSpec = blendTowardWhite(bubbleTone, 0.72f)
                            val puffDepth = max(3f, fontSize * (0.045f + 0.035f * intensity))

                            // Soft bottom cushion shadow
                            textPaint.style = Paint.Style.FILL_AND_STROKE
                            textPaint.strokeWidth = max(3f, fontSize * 0.085f)
                            textPaint.color = multiplyAlpha(deepShade, 0.94f * wordAlpha)
                            textPaint.setShadowLayer(
                                max(4f, 16f * scaleFactor),
                                0f,
                                max(3f, puffDepth * 1.15f),
                                Color.argb((175 * wordAlpha).roundToInt().coerceIn(0, 255), 10, 6, 16)
                            )
                            canvas.drawText(wordText, x, drawBaselineY + puffDepth * 0.7f, textPaint)

                            // Puffy vertical balloon gradient body
                            textPaint.clearShadowLayer()
                            textPaint.style = Paint.Style.FILL_AND_STROKE
                            textPaint.strokeWidth = max(2f, fontSize * 0.055f)
                            textPaint.shader = LinearGradient(
                                x,
                                yCenter - fontSize * 0.52f,
                                x,
                                yCenter + fontSize * 0.56f,
                                intArrayOf(
                                    multiplyAlpha(topSpec, wordAlpha),
                                    multiplyAlpha(midTone, wordAlpha),
                                    multiplyAlpha(darkenColor(bubbleTone, 0.74f), wordAlpha)
                                ),
                                floatArrayOf(0f, 0.46f, 1f),
                                Shader.TileMode.CLAMP
                            )
                            textPaint.color = Color.WHITE
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)

                            // Crisp specular inner highlight on upper edge
                            textPaint.shader = null
                            textPaint.style = Paint.Style.FILL
                            textPaint.color = Color.argb((88 * intensity * wordAlpha).roundToInt().coerceIn(0, 140), 255, 255, 255)
                            canvas.drawText(wordText, x, drawBaselineY - max(1.5f, fontSize * 0.022f), textPaint)
                        }

                        TextDesignStyle.TV_RETRO -> {
                            // Classic VHS / CRT chromatic RGB split + subtle analog jitter
                            val jitter = sin(globalTimeSec * 22f + mw.positionInSegment * 1.9f) * 1.4f * scaleFactor
                            val split = max(2.5f, fontSize * (0.028f + 0.032f * intensity))

                            textPaint.style = Paint.Style.FILL
                            textPaint.color = Color.argb((210 * wordAlpha).roundToInt().coerceIn(0, 255), 34, 240, 255)
                            canvas.drawText(wordText, x - split + jitter, drawBaselineY, textPaint)

                            textPaint.color = Color.argb((210 * wordAlpha).roundToInt().coerceIn(0, 255), 255, 52, 132)
                            canvas.drawText(wordText, x + split - jitter, drawBaselineY + split * 0.25f, textPaint)

                            textPaint.setShadowLayer(
                                max(2f, 10f * scaleFactor),
                                0f,
                                0f,
                                Color.argb((140 * wordAlpha).roundToInt().coerceIn(0, 255), 255, 255, 255)
                            )
                            textPaint.color = multiplyAlpha(baseColor, wordAlpha)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)
                        }

                        TextDesignStyle.LUMINESCENT -> {
                            // True Ethereal Gaussian Mist Bloom + crisp pearlescent core
                            val glowTint = if (baseColor == COLOR_WHITE_ARGB) accentColorArgb else baseColor
                            val pulse = 0.82f + 0.18f * sin(globalTimeSec * 2.8f + mw.positionInSegment * 0.7f)
                            val mistRad = (fontSize * (0.28f + 0.26f * intensity)).coerceIn(4f, 72f)
                            val innerRad = (fontSize * (0.09f + 0.09f * intensity)).coerceIn(2f, 28f)

                            // Pass 1: Wide dreamy Gaussian mist halo
                            textPaint.style = Paint.Style.FILL
                            textPaint.maskFilter = BlurMaskFilter(mistRad, BlurMaskFilter.Blur.NORMAL)
                            textPaint.color = multiplyAlpha(blendTowardWhite(glowTint, 0.28f), (0.44f + 0.22f * intensity) * pulse * wordAlpha)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)

                            // Pass 2: Soft inner luminous shimmer
                            textPaint.maskFilter = BlurMaskFilter(innerRad, BlurMaskFilter.Blur.NORMAL)
                            textPaint.color = multiplyAlpha(blendTowardWhite(glowTint, 0.56f), 0.78f * pulse * wordAlpha)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)

                            // Pass 3: Crisp luminous pearl core with gentle dark depth for serif legibility
                            textPaint.maskFilter = null
                            textPaint.setShadowLayer(
                                max(2f, 8f * scaleFactor),
                                0f,
                                max(1f, 2f * scaleFactor),
                                Color.argb((88 * wordAlpha).roundToInt().coerceIn(0, 255), 0, 0, 0)
                            )
                            textPaint.color = multiplyAlpha(blendTowardWhite(baseColor, 0.86f), wordAlpha)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)
                        }

                        TextDesignStyle.LOVE_HEARTS -> {
                            // Romantic Filmora-style look: glossy rose rim + crisp white/pink core + floating hearts
                            val roseColor = if (baseColor == COLOR_WHITE_ARGB) accentColorArgb else baseColor
                            textPaint.style = Paint.Style.STROKE
                            textPaint.strokeWidth = max(3f, fontSize * (0.075f + 0.065f * intensity))
                            textPaint.color = multiplyAlpha(roseColor, 0.90f * wordAlpha)
                            textPaint.setShadowLayer(
                                max(4f, 18f * scaleFactor),
                                0f,
                                max(1f, 3f * scaleFactor),
                                multiplyAlpha(roseColor, 0.78f * wordAlpha)
                            )
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)

                            textPaint.clearShadowLayer()
                            textPaint.style = Paint.Style.FILL
                            textPaint.color = multiplyAlpha(Color.WHITE, wordAlpha)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)
                        }

                        TextDesignStyle.HOLLOW_NEON -> {
                            // Translucent hollow neon tube with multi-pass Gaussian glow & white-hot filament
                            val tubeColor = if (baseColor == COLOR_WHITE_ARGB) accentColorArgb else baseColor
                            val outerRad = (fontSize * (0.20f + 0.22f * intensity)).coerceIn(3f, 56f)
                            val tightRad = (fontSize * 0.06f).coerceIn(1.5f, 18f)

                            textPaint.style = Paint.Style.STROKE
                            textPaint.strokeWidth = max(4f, fontSize * (0.09f + 0.06f * intensity))
                            textPaint.maskFilter = BlurMaskFilter(outerRad, BlurMaskFilter.Blur.NORMAL)
                            textPaint.color = multiplyAlpha(tubeColor, 0.72f * wordAlpha)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)

                            textPaint.strokeWidth = max(2.5f, fontSize * 0.055f)
                            textPaint.maskFilter = BlurMaskFilter(tightRad, BlurMaskFilter.Blur.NORMAL)
                            textPaint.color = multiplyAlpha(blendTowardWhite(tubeColor, 0.35f), 0.95f * wordAlpha)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)

                            textPaint.maskFilter = null
                            textPaint.strokeWidth = max(1.8f, fontSize * 0.026f)
                            textPaint.color = multiplyAlpha(Color.WHITE, wordAlpha)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)
                        }

                        TextDesignStyle.RAINBOW_NEON -> {
                            // Animated rainbow-spectrum horizontal gradient + matching Gaussian prism bloom
                            val shift = ((globalTimeSec * 0.45f) % 1f + 1f) % 1f
                            val rainbowColors = intArrayOf(
                                multiplyAlpha(Color.HSVToColor(floatArrayOf(((shift * 360f) % 360f), 0.92f, 1f)), wordAlpha),
                                multiplyAlpha(Color.HSVToColor(floatArrayOf(((shift * 360f + 90f) % 360f), 0.92f, 1f)), wordAlpha),
                                multiplyAlpha(Color.HSVToColor(floatArrayOf(((shift * 360f + 180f) % 360f), 0.92f, 1f)), wordAlpha),
                                multiplyAlpha(Color.HSVToColor(floatArrayOf(((shift * 360f + 270f) % 360f), 0.92f, 1f)), wordAlpha)
                            )
                            val prismShader = LinearGradient(
                                x, yCenter, x + max(fontSize, mw.width), yCenter,
                                rainbowColors, null, Shader.TileMode.CLAMP
                            )
                            val outerRad = (fontSize * (0.22f + 0.22f * intensity)).coerceIn(3f, 60f)
                            val midRad = (fontSize * 0.08f).coerceIn(2f, 24f)

                            textPaint.style = Paint.Style.FILL
                            textPaint.shader = prismShader
                            textPaint.color = Color.WHITE
                            textPaint.maskFilter = BlurMaskFilter(outerRad, BlurMaskFilter.Blur.NORMAL)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)

                            textPaint.maskFilter = BlurMaskFilter(midRad, BlurMaskFilter.Blur.NORMAL)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)

                            textPaint.maskFilter = null
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)
                            textPaint.shader = null
                            textPaint.color = Color.argb((125 * wordAlpha).roundToInt().coerceIn(0, 255), 255, 255, 255)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)
                        }

                        TextDesignStyle.GOLD_CHROME -> {
                            // Luxury multi-stop metallic gold vertical reflection + dark bevel + warm specular glow
                            val glowRad = (fontSize * (0.14f + 0.14f * intensity)).coerceIn(2f, 36f)
                            textPaint.style = Paint.Style.FILL
                            textPaint.maskFilter = BlurMaskFilter(glowRad, BlurMaskFilter.Blur.NORMAL)
                            textPaint.color = Color.argb((115 * wordAlpha).roundToInt().coerceIn(0, 255), 255, 198, 72)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)

                            textPaint.maskFilter = null
                            textPaint.style = Paint.Style.STROKE
                            textPaint.strokeWidth = max(2.5f, fontSize * 0.055f)
                            textPaint.color = Color.argb((235 * wordAlpha).roundToInt().coerceIn(0, 255), 48, 28, 6)
                            textPaint.setShadowLayer(max(3f, 12f * scaleFactor), 0f, max(2f, 5f * scaleFactor), Color.argb((190 * wordAlpha).roundToInt().coerceIn(0, 255), 0, 0, 0))
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)

                            textPaint.clearShadowLayer()
                            textPaint.style = Paint.Style.FILL
                            textPaint.shader = LinearGradient(
                                x, yCenter - fontSize * 0.52f, x, yCenter + fontSize * 0.54f,
                                intArrayOf(
                                    multiplyAlpha(0xFFFFFCE0.toInt(), wordAlpha),
                                    multiplyAlpha(0xFFFFD866.toInt(), wordAlpha),
                                    multiplyAlpha(0xFF9C5E0E.toInt(), wordAlpha),
                                    multiplyAlpha(0xFFFFE58A.toInt(), wordAlpha),
                                    multiplyAlpha(0xFF703F05.toInt(), wordAlpha)
                                ),
                                floatArrayOf(0f, 0.34f, 0.54f, 0.74f, 1f),
                                Shader.TileMode.CLAMP
                            )
                            textPaint.color = Color.WHITE
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)
                        }

                        TextDesignStyle.SILVER_CHROME -> {
                            // Y2K Liquid Chrome horizon reflection gradient + ice-blue rim glow
                            val glowRad = (fontSize * (0.14f + 0.14f * intensity)).coerceIn(2f, 36f)
                            textPaint.style = Paint.Style.FILL
                            textPaint.maskFilter = BlurMaskFilter(glowRad, BlurMaskFilter.Blur.NORMAL)
                            textPaint.color = Color.argb((105 * wordAlpha).roundToInt().coerceIn(0, 255), 140, 224, 255)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)

                            textPaint.maskFilter = null
                            textPaint.style = Paint.Style.STROKE
                            textPaint.strokeWidth = max(2.5f, fontSize * 0.055f)
                            textPaint.color = Color.argb((235 * wordAlpha).roundToInt().coerceIn(0, 255), 18, 26, 40)
                            textPaint.setShadowLayer(max(3f, 12f * scaleFactor), 0f, max(2f, 5f * scaleFactor), Color.argb((190 * wordAlpha).roundToInt().coerceIn(0, 255), 0, 0, 0))
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)

                            textPaint.clearShadowLayer()
                            textPaint.style = Paint.Style.FILL
                            textPaint.shader = LinearGradient(
                                x, yCenter - fontSize * 0.52f, x, yCenter + fontSize * 0.54f,
                                intArrayOf(
                                    multiplyAlpha(0xFFFFFFFF.toInt(), wordAlpha),
                                    multiplyAlpha(0xFFC8E9FF.toInt(), wordAlpha),
                                    multiplyAlpha(0xFF394863.toInt(), wordAlpha),
                                    multiplyAlpha(0xFFECF4FF.toInt(), wordAlpha),
                                    multiplyAlpha(0xFF5D6C87.toInt(), wordAlpha)
                                ),
                                floatArrayOf(0f, 0.36f, 0.52f, 0.72f, 1f),
                                Shader.TileMode.CLAMP
                            )
                            textPaint.color = Color.WHITE
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)
                        }

                        TextDesignStyle.FIRE_EMBERS -> {
                            // Blazing Fire Flame: multi-pass molten red/orange bloom + white-yellow-crimson gradient
                            val flicker = 0.88f + 0.12f * sin(globalTimeSec * 11f + mw.positionInSegment * 1.7f)
                            val outerRad = (fontSize * (0.24f + 0.24f * intensity)).coerceIn(3f, 64f)
                            val midRad = (fontSize * 0.10f).coerceIn(2f, 28f)

                            textPaint.style = Paint.Style.FILL
                            textPaint.maskFilter = BlurMaskFilter(outerRad, BlurMaskFilter.Blur.NORMAL)
                            textPaint.color = Color.argb((175 * flicker * wordAlpha).roundToInt().coerceIn(0, 255), 255, 58, 16)
                            canvas.drawText(wordText, x, drawBaselineY - fontSize * 0.04f, textPaint)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)

                            textPaint.maskFilter = BlurMaskFilter(midRad, BlurMaskFilter.Blur.NORMAL)
                            textPaint.color = Color.argb((215 * flicker * wordAlpha).roundToInt().coerceIn(0, 255), 255, 168, 28)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)

                            textPaint.maskFilter = null
                            textPaint.shader = LinearGradient(
                                x, yCenter - fontSize * 0.52f, x, yCenter + fontSize * 0.52f,
                                intArrayOf(
                                    multiplyAlpha(0xFFFFFBE0.toInt(), wordAlpha),
                                    multiplyAlpha(0xFFFFC93C.toInt(), wordAlpha),
                                    multiplyAlpha(0xFFFF5E1A.toInt(), wordAlpha),
                                    multiplyAlpha(0xFFC8142E.toInt(), wordAlpha)
                                ),
                                floatArrayOf(0f, 0.35f, 0.72f, 1f),
                                Shader.TileMode.CLAMP
                            )
                            textPaint.color = Color.WHITE
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)
                        }

                        TextDesignStyle.DOUBLE_OUTLINE -> {
                            // Viral Comic Double Sticker: deep drop shadow + outer black stroke + inner white stroke + bold accent fill
                            val fillCol = if (baseColor == COLOR_WHITE_ARGB) accentColorArgb else baseColor
                            val outerW = max(5f, fontSize * (0.16f + 0.10f * intensity))
                            val innerW = max(2.5f, fontSize * (0.075f + 0.045f * intensity))

                            textPaint.style = Paint.Style.STROKE
                            textPaint.strokeWidth = outerW
                            textPaint.color = Color.argb((250 * wordAlpha).roundToInt().coerceIn(0, 255), 10, 10, 14)
                            textPaint.setShadowLayer(max(3f, 10f * scaleFactor), max(2f, 5f * scaleFactor), max(3f, 9f * scaleFactor), Color.argb((220 * wordAlpha).roundToInt().coerceIn(0, 255), 0, 0, 0))
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)

                            textPaint.clearShadowLayer()
                            textPaint.strokeWidth = innerW
                            textPaint.color = multiplyAlpha(Color.WHITE, wordAlpha)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)

                            textPaint.style = Paint.Style.FILL
                            textPaint.color = multiplyAlpha(fillCol, wordAlpha)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)
                        }

                        TextDesignStyle.GLITCH_CYBER -> {
                            // Sharp Cyber Glitch: asymmetric cyan/magenta offset ghosts + subtle horizontal scan slice
                            val pulse = sin(globalTimeSec * 19f + mw.positionInSegment * 2.3f)
                            val glitchShift = max(3f, fontSize * (0.045f + 0.045f * intensity)) * (0.65f + 0.55f * kotlin.math.abs(pulse))

                            textPaint.style = Paint.Style.FILL
                            textPaint.color = Color.argb((225 * wordAlpha).roundToInt().coerceIn(0, 255), 0, 245, 255)
                            canvas.drawText(wordText, x - glitchShift, drawBaselineY - glitchShift * 0.18f, textPaint)

                            textPaint.color = Color.argb((225 * wordAlpha).roundToInt().coerceIn(0, 255), 255, 28, 128)
                            canvas.drawText(wordText, x + glitchShift, drawBaselineY + glitchShift * 0.18f, textPaint)

                            textPaint.color = multiplyAlpha(Color.WHITE, wordAlpha)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)

                            // Thin electric scanline accent bar across glitch peak
                            if (kotlin.math.abs(pulse) > 0.65f) {
                                val slicePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                    color = Color.argb((170 * wordAlpha).roundToInt().coerceIn(0, 255), 0, 245, 255)
                                }
                                val sy = yCenter + pulse * fontSize * 0.22f
                                canvas.drawRect(x - glitchShift, sy, x + mw.width + glitchShift, sy + max(1.5f, fontSize * 0.032f), slicePaint)
                            }
                        }

                        TextDesignStyle.SOFT_EDITORIAL -> {
                            textPaint.style = Paint.Style.FILL
                            textPaint.setShadowLayer(
                                max(2f, 10f * scaleFactor),
                                0f,
                                max(1f, 3f * scaleFactor),
                                Color.argb((120 * wordAlpha).roundToInt().coerceIn(0, 255), 0, 0, 0)
                            )
                            textPaint.color = multiplyAlpha(baseColor, wordAlpha)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)
                        }
                    }

                    if (effectiveAnim == TextAnimationType.TYPEWRITER) {
                        val typedW = textPaint.measureText(wordText)
                        cursorDrawX = x + typedW + fontSize * 0.05f
                        cursorDrawY = yCenter
                        drewAnyTypewriterChar = true
                    }

                    canvas.restore()
                }

                x += mw.width + if (wIdx < line.words.lastIndex) spaceWidth else 0f
            }
        }

        // Blinking typewriter caret bar for Typing Title animation
        if (effectiveAnim == TextAnimationType.TYPEWRITER && drewAnyTypewriterChar) {
            val blinkOn = settledPreviewOverride || ((globalTimeSec * 3.2f).toInt() % 2 == 0)
            if (blinkOn) {
                val caretPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = multiplyAlpha(accentColorArgb, blockAlpha)
                    this.style = Paint.Style.FILL
                }
                val cw = max(2.5f, fontSize * 0.065f)
                val ch = fontSize * 0.88f
                canvas.drawRoundRect(
                    RectF(cursorDrawX, cursorDrawY - ch / 2f, cursorDrawX + cw, cursorDrawY + ch / 2f),
                    cw * 0.5f,
                    cw * 0.5f,
                    caretPaint
                )
            }
        }

        // Decorative floating hearts around the caption block for LOVE_HEARTS style
        if (captionStyle.designStyle == TextDesignStyle.LOVE_HEARTS) {
            val heartColor = if (accentColorArgb == COLOR_WHITE_ARGB) 0xFFFF6CA8.toInt() else accentColorArgb
            val hRad = max(6f, fontSize * (0.14f + 0.06f * intensity))
            val bob1 = sin(globalTimeSec * 3.0f) * hRad * 0.35f
            val bob2 = cos(globalTimeSec * 2.5f + 1.1f) * hRad * 0.35f
            drawMiniHeart(
                canvas = canvas,
                cx = maxVisualLineW / 2f + hRad * 0.7f,
                cy = -totalTextHeight / 2f - hRad * 0.1f + bob1,
                radius = hRad,
                colorArgb = heartColor,
                alpha = blockAlpha,
                tiltDeg = 14f
            )
            drawMiniHeart(
                canvas = canvas,
                cx = -maxVisualLineW / 2f - hRad * 0.75f,
                cy = totalTextHeight / 2f - hRad * 0.2f + bob2,
                radius = hRad * 0.76f,
                colorArgb = blendTowardWhite(heartColor, 0.25f),
                alpha = blockAlpha * 0.9f,
                tiltDeg = -16f
            )
        }

        canvas.restore()
        return reportedBounds
    }

    private fun blendTowardWhite(argb: Int, amount: Float): Int {
        val r = (Color.red(argb) + (255 - Color.red(argb)) * amount).roundToInt().coerceIn(0, 255)
        val g = (Color.green(argb) + (255 - Color.green(argb)) * amount).roundToInt().coerceIn(0, 255)
        val b = (Color.blue(argb) + (255 - Color.blue(argb)) * amount).roundToInt().coerceIn(0, 255)
        return Color.argb(Color.alpha(argb), r, g, b)
    }

    private fun darkenColor(argb: Int, factor: Float): Int {
        val r = (Color.red(argb) * factor).roundToInt().coerceIn(0, 255)
        val g = (Color.green(argb) * factor).roundToInt().coerceIn(0, 255)
        val b = (Color.blue(argb) * factor).roundToInt().coerceIn(0, 255)
        return Color.argb(Color.alpha(argb), r, g, b)
    }

    private fun mapWatermarkBlendMode(mode: WatermarkBlendMode): BlendMode {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            when (mode) {
                WatermarkBlendMode.NORMAL -> BlendMode.SRC_OVER
                WatermarkBlendMode.SCREEN -> BlendMode.SCREEN
                WatermarkBlendMode.OVERLAY -> BlendMode.OVERLAY
                WatermarkBlendMode.ADD -> BlendMode.PLUS
                WatermarkBlendMode.SOFT_LIGHT -> BlendMode.SOFT_LIGHT
                WatermarkBlendMode.LIGHTEN -> BlendMode.LIGHTEN
                WatermarkBlendMode.MULTIPLY -> BlendMode.MULTIPLY
                WatermarkBlendMode.DIFFERENCE -> BlendMode.DIFFERENCE
            }
        } else {
            BlendMode.SRC_OVER
        }
    }

    private fun triangleWave01(phase: Float): Float {
        val f = ((phase % 2f) + 2f) % 2f
        return if (f <= 1f) f else (2f - f)
    }

    fun drawWatermarks(
        canvas: Canvas,
        width: Int,
        height: Int,
        context: Context,
        watermarks: List<WatermarkItem>,
        captionStyle: CaptionStyle,
        fontOption: FontOption?,
        globalTimeMs: Long,
        applyCanvasBlendMode: Boolean = true
    ): Map<String, CaptionBounds> {
        if (width <= 0 || height <= 0 || watermarks.isEmpty()) return emptyMap()
        val boundsMap = LinkedHashMap<String, CaptionBounds>()
        for (wm in watermarks) {
            if (!wm.enabled || wm.text.isBlank()) continue
            val b = drawSingleWatermark(
                canvas = canvas,
                width = width,
                height = height,
                context = context,
                watermark = wm,
                captionStyle = captionStyle,
                fontOption = fontOption,
                globalTimeMs = globalTimeMs,
                applyCanvasBlendMode = applyCanvasBlendMode
            )
            if (b != null) boundsMap[wm.id] = b
        }
        return boundsMap
    }

    fun drawSingleWatermark(
        canvas: Canvas,
        width: Int,
        height: Int,
        context: Context,
        watermark: WatermarkItem,
        captionStyle: CaptionStyle,
        fontOption: FontOption?,
        globalTimeMs: Long,
        applyCanvasBlendMode: Boolean = true
    ): CaptionBounds? {
        if (width <= 0 || height <= 0 || !watermark.enabled || watermark.text.isBlank()) return null
        val w = width.toFloat()
        val h = height.toFloat()
        val scaleFactor = min(w, h) / 1080f
        val t = globalTimeMs / 1000f

        var animDx = 0f
        var animDy = 0f
        var animScale = 1f
        var animAlphaMul = 1f
        var animRotDeg = 0f
        var effectivePosX = watermark.posXPercent
        var effectivePosY = watermark.posYPercent

        when (watermark.animation) {
            WatermarkAnimation.NONE -> Unit
            WatermarkAnimation.FLOAT -> {
                animDy = sin(t * 1.9f) * 16f * scaleFactor
            }
            WatermarkAnimation.BREATHE -> {
                val p = sin(t * 2.2f)
                animScale = 1f + 0.065f * p
                animAlphaMul = 0.80f + 0.20f * p
            }
            WatermarkAnimation.DRIFT_X -> {
                animDx = sin(t * 0.85f) * (w * 0.14f)
            }
            WatermarkAnimation.BOUNCE_DVD -> {
                val seedX = (watermark.posXPercent / 100f) * 2f
                val seedY = (watermark.posYPercent / 100f) * 2f
                effectivePosX = 16f + triangleWave01(seedX + t * 0.22f) * 68f
                effectivePosY = 12f + triangleWave01(seedY + t * 0.17f) * 76f
            }
            WatermarkAnimation.SHIMMER -> {
                val p = 0.5f + 0.5f * sin(t * 3.8f)
                animAlphaMul = 0.55f + 0.45f * p
                animScale = 1f + 0.028f * p
            }
            WatermarkAnimation.ROTATE_SWAY -> {
                animRotDeg = sin(t * 1.6f) * 7.5f
            }
        }

        val finalAlpha = ((watermark.opacity / 100f) * animAlphaMul).coerceIn(0.04f, 1f)
        val layerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            alpha = (finalAlpha * 255f).roundToInt().coerceIn(1, 255)
            if (applyCanvasBlendMode && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                blendMode = mapWatermarkBlendMode(watermark.blendMode)
            }
        }

        val saveCount = canvas.saveLayer(0f, 0f, w, h, layerPaint)
        try {
            val pivotX = (effectivePosX / 100f) * w + animDx
            val pivotY = (effectivePosY / 100f) * h + animDy
            val totalRot = watermark.rotationDeg + animRotDeg

            canvas.save()
            if (animDx != 0f || animDy != 0f) {
                canvas.translate(animDx, animDy)
            }
            if (totalRot != 0f || animScale != 1f) {
                canvas.translate(pivotX - animDx, pivotY - animDy)
                if (totalRot != 0f) canvas.rotate(totalRot)
                if (animScale != 1f) canvas.scale(animScale, animScale)
                canvas.translate(-(pivotX - animDx), -(pivotY - animDy))
            }

            val rawTokens = watermark.text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            val wordInputs = rawTokens.mapIndexed { idx, tok ->
                WordRenderInput(
                    word = StyledWord(
                        index = idx,
                        rawText = tok,
                        displayText = tok,
                        isItalic = false,
                        colorArgb = watermark.colorArgb,
                        segmentIndex = 0,
                        hasExplicitColor = watermark.colorArgb != COLOR_WHITE_ARGB
                    ),
                    isActiveWord = false,
                    wordStartOffsetMs = 0L
                )
            }

            val wmStyle = captionStyle.copy(
                fontSizePx = watermark.fontSizePx,
                posXPercent = effectivePosX,
                posYPercent = effectivePosY,
                maxWidthPercent = 88f,
                rotationDeg = 0f,
                popAnim = false,
                dimBackground = false,
                designStyle = watermark.designStyle,
                animationType = TextAnimationType.NONE,
                designIntensity = 82f
            )

            val rawBounds = drawCaptionWords(
                canvas = canvas,
                w = w,
                h = h,
                scaleFactor = scaleFactor,
                context = context,
                wordInputs = wordInputs,
                captionStyle = wmStyle,
                effectiveAnim = TextAnimationType.NONE,
                fontOption = fontOption,
                focus = FocusPointConfig(enabled = false),
                localTimeMs = 1000L,
                segmentDurationMs = 1000L,
                globalTimeSec = t,
                accentColorArgb = watermark.colorArgb,
                settledPreviewOverride = true
            )
            canvas.restore()

            val halfW = (rawBounds.width * animScale) * 0.5f
            val halfH = (rawBounds.height * animScale) * 0.5f
            val cx = rawBounds.centerX + animDx
            val cy = rawBounds.centerY + animDy
            return CaptionBounds(
                left = cx - halfW,
                top = cy - halfH,
                right = cx + halfW,
                bottom = cy + halfH,
                rotationDeg = totalRot
            )
        } finally {
            canvas.restoreToCount(saveCount)
        }
    }

}
