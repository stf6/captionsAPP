package com.captionsapp.studio.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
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
import com.captionsapp.studio.model.VoiceCaptionSegment
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

// Shared WYSIWYG Canvas renderer used by live Compose preview (with GPU AGSL Hypno overlay)
// AND Media3 Transformer BitmapOverlay export (where Hypno runs directly via OpenGL HypnoGlEffect).
// Now supports CapCut & Filmora-style Text Designs and 60fps Text Animations identically across preview & export.
object OverlayCanvasRenderer {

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
        settledPreviewOverride: Boolean = false
    ) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // 1. Soft background dim
        if (style.dimBackground) {
            val dimPaint = Paint().apply {
                color = Color.argb(66, 0, 0, 0)
            }
            canvas.drawRect(0f, 0f, w, h, dimPaint)
        }

        // 2. Smooth clip boundary transition
        if (active != null && transitionType != TransitionType.NONE && transitionDurationMs > 0L) {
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

        // 3. 60fps Hypno Overlay (in live preview via AGSL RuntimeShader; in export via HypnoGlEffect)
        if (hypnoForPreview != null) {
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
        if (focus.enabled) {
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

        // 5. Styled & Animated Captions (Clip-Synced OR Voice-Synced)
        val effectiveAnim = if (style.animationType != TextAnimationType.NONE) {
            style.animationType
        } else if (style.popAnim) {
            TextAnimationType.POP
        } else {
            TextAnimationType.NONE
        }

        if (isVoiceSynced) {
            val seg = voiceSegment ?: return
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
                drawCaptionWords(
                    canvas = canvas,
                    w = w,
                    h = h,
                    scaleFactor = scaleFactor,
                    context = context,
                    wordInputs = inputs,
                    style = style,
                    effectiveAnim = effectiveAnim,
                    fontOption = fontOption,
                    focus = focus,
                    localTimeMs = segLocalMs,
                    segmentDurationMs = segDurMs,
                    globalTimeSec = globalTimeMs / 1000f,
                    accentColorArgb = accentColorArgb
                )
            }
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

                drawCaptionWords(
                    canvas = canvas,
                    w = w,
                    h = h,
                    scaleFactor = scaleFactor,
                    context = context,
                    wordInputs = inputs,
                    style = style,
                    effectiveAnim = effectiveAnim,
                    fontOption = fontOption,
                    focus = focus,
                    localTimeMs = localMs,
                    segmentDurationMs = segDurMs,
                    globalTimeSec = globalTimeMs / 1000f,
                    accentColorArgb = accentColorArgb
                )
            }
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
                    style = Paint.Style.STROKE
                    strokeWidth = max(2f, 5f * scaleFactor)
                    color = Color.argb(230, r, g, b)
                }
                canvas.drawCircle(0f, 0f, dotR * 1.55f, ringPaint)
            }

            FocusMode.RING -> {
                val outerR = size * 0.44f
                val outerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = max(2f, 6f * scaleFactor)
                    color = Color.argb(242, r, g, b)
                    setShadowLayer(max(4f, 18f * scaleFactor), 0f, 0f, Color.argb(180, r, g, b))
                }
                canvas.drawCircle(0f, 0f, outerR, outerPaint)

                val midPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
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

    // Smooth CapCut-style underdamped spring overshoot (0.62 -> 1.11 -> 1.00 over ~230ms)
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

    private fun drawCaptionWords(
        canvas: Canvas,
        w: Float,
        h: Float,
        scaleFactor: Float,
        context: Context,
        wordInputs: List<WordRenderInput>,
        style: CaptionStyle,
        effectiveAnim: TextAnimationType,
        fontOption: FontOption?,
        focus: FocusPointConfig,
        localTimeMs: Long,
        segmentDurationMs: Long,
        globalTimeSec: Float,
        accentColorArgb: Int
    ) {
        val fontSize = max(14f, style.fontSizePx * scaleFactor)
        val regularTypeface = FontManager.resolveTypeface(context, fontOption, style.isBold, style.isItalic)
        val italicTypeface = FontManager.resolveTypeface(context, fontOption, style.isBold, true)

        val measurePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = fontSize
            typeface = regularTypeface
            letterSpacing = style.letterSpacingEm
            textAlign = Paint.Align.LEFT
        }

        val maxLineWidth = w * 0.84f
        val spaceWidth = measurePaint.measureText(" ")

        var longestWordWidth = 0f
        val measured = wordInputs.mapIndexed { posIdx, input ->
            val useItalic = style.isItalic || input.word.isItalic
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
        val scaledHalfTextH = (totalTextHeight * fitScale) / 2f

        val centerX = w / 2f
        var centerY = (style.posYPercent / 100f) * h

        if (focus.enabled) {
            val focusVisualH = max(20f, focus.sizePx * scaleFactor)
            val gapPx = focus.captionGapPx * scaleFactor
            val fineShift = ((style.posYPercent - 50f) / 100f) * h * 0.5f
            val desiredY = h / 2f + focusVisualH / 2f + gapPx + scaledHalfTextH + fineShift
            val minY = h / 2f + focusVisualH / 2f + 12f * scaleFactor + scaledHalfTextH
            val maxY = h - scaledHalfTextH - 28f * scaleFactor
            centerY = min(max(desiredY, minY), max(minY, maxY))
        }

        // Whole-phrase animation transforms
        var blockScale = 1f
        var blockOffsetY = 0f
        var blockAlpha = 1f
        var blurRevealProgress = 1f // 0 = dreamy bloom/blurred, 1 = sharp focus

        when (effectiveAnim) {
            TextAnimationType.POP -> {
                blockScale = springBounceScale(localTimeMs, 230f)
                blockAlpha = (localTimeMs / 65f).coerceIn(0f, 1f)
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
            else -> Unit
        }

        if (blockAlpha <= 0.01f) return

        val intensity = (style.designIntensity / 100f).coerceIn(0.15f, 1.0f)
        val fm = measurePaint.fontMetrics
        val baselineOffset = -(fm.ascent + fm.descent) / 2f

        canvas.save()
        canvas.translate(centerX, centerY + blockOffsetY)
        val totalScale = fitScale * blockScale
        if (totalScale != 1f) {
            canvas.scale(totalScale, totalScale)
        }

        // Frosted Glass Pill background behind the entire caption block
        if (style.designStyle == TextDesignStyle.GLASS_PILL) {
            val maxW = lines.maxOfOrNull { it.width } ?: 0f
            val padX = fontSize * 0.42f
            val padY = fontSize * 0.24f
            val rect = RectF(
                -maxW / 2f - padX,
                -totalTextHeight / 2f - padY,
                maxW / 2f + padX,
                totalTextHeight / 2f + padY
            )
            val cornerR = fontSize * 0.30f
            val bgAlpha = ((115 + 100 * intensity) * blockAlpha).roundToInt().coerceIn(0, 235)
            val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(bgAlpha, 14, 14, 22)
                style = Paint.Style.FILL
            }
            canvas.drawRoundRect(rect, cornerR, cornerR, pillPaint)

            val borderAlpha = ((55 + 55 * intensity) * blockAlpha).roundToInt().coerceIn(0, 180)
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(borderAlpha, 255, 255, 255)
                style = Paint.Style.STROKE
                strokeWidth = max(1.5f, 3.2f * scaleFactor)
            }
            canvas.drawRoundRect(rect, cornerR, cornerR, borderPaint)
        }

        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = fontSize
            letterSpacing = style.letterSpacingEm
            textAlign = Paint.Align.LEFT
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        }

        val shadowAlpha = ((style.shadowStrength / 100f) * 165f * blockAlpha).roundToInt().coerceIn(0, 255)
        val hasGradient = style.designStyle == TextDesignStyle.GRADIENT
        val gradTheme = style.gradientTheme

        lines.forEachIndexed { lineIdx, line ->
            val yCenter = -totalTextHeight / 2f + lineHeight * (lineIdx + 0.5f)
            var x = -line.width / 2f

            line.words.forEachIndexed { wIdx, mw ->
                val wordInput = mw.input
                val wordText = wordInput.word.displayText

                // Per-word animation calculations (Word Reveal, Karaoke Pop, Soft Wave)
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

                if (wordAlpha > 0.01f) {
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
                    textPaint.clearShadowLayer()

                    // Highlight Box pill behind active or highlighted word
                    var boxAdjustedTextColor = baseColor
                    if (style.designStyle == TextDesignStyle.HIGHLIGHT_BOX) {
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
                                style = Paint.Style.FILL
                            }
                            canvas.drawRoundRect(boxRect, fontSize * 0.22f, fontSize * 0.22f, boxPaint)
                            boxAdjustedTextColor = if (isLightColor(pillColor)) Color.rgb(18, 12, 20) else Color.WHITE
                        }
                    }

                    // Dreamy Blur-Reveal soft halo pass during focus-in
                    if (effectiveAnim == TextAnimationType.BLUR_REVEAL && blurRevealProgress < 0.96f) {
                        val softness = 1f - blurRevealProgress
                        textPaint.style = Paint.Style.STROKE
                        textPaint.strokeWidth = fontSize * (0.28f * softness)
                        textPaint.color = multiplyAlpha(baseColor, 0.36f * softness * wordAlpha)
                        canvas.drawText(wordText, x, drawBaselineY, textPaint)
                    }

                    when (style.designStyle) {
                        TextDesignStyle.CLEAN, TextDesignStyle.GLASS_PILL, TextDesignStyle.HIGHLIGHT_BOX -> {
                            textPaint.style = Paint.Style.FILL
                            if (shadowAlpha > 0 && style.designStyle != TextDesignStyle.HIGHLIGHT_BOX) {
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
                            // Thick CapCut sticker stroke + punchy shadow + crisp fill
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
                            // Multi-layer luminous neon bloom (uses accent glow for white words, word color otherwise)
                            val glowColor = if (baseColor == COLOR_WHITE_ARGB) accentColorArgb else baseColor
                            textPaint.style = Paint.Style.STROKE
                            textPaint.strokeWidth = max(4f, fontSize * (0.14f + 0.14f * intensity))
                            textPaint.color = multiplyAlpha(glowColor, 0.24f * wordAlpha)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)

                            textPaint.strokeWidth = max(2f, fontSize * (0.07f + 0.06f * intensity))
                            textPaint.color = multiplyAlpha(glowColor, 0.52f * wordAlpha)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)

                            textPaint.style = Paint.Style.FILL
                            textPaint.setShadowLayer(
                                max(4f, (18f + 22f * intensity) * scaleFactor),
                                0f,
                                0f,
                                multiplyAlpha(glowColor, 0.9f * wordAlpha)
                            )
                            val coreColor = if (baseColor == COLOR_WHITE_ARGB) Color.WHITE else blendTowardWhite(baseColor, 0.42f)
                            textPaint.color = multiplyAlpha(coreColor, wordAlpha)
                            canvas.drawText(wordText, x, drawBaselineY, textPaint)
                        }

                        TextDesignStyle.GRADIENT -> {
                            // Subtle dark rim for readability + rich multi-stop gradient shader fill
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
                            // Stacked crisp 3D extrusion + outline + bright foreground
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
                    }

                    canvas.restore()
                }

                x += mw.width + if (wIdx < line.words.lastIndex) spaceWidth else 0f
            }
        }

        canvas.restore()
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
}
