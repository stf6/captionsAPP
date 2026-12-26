package com.captionsapp.studio.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.text.TextPaint
import com.captionsapp.studio.model.ActiveTimelinePosition
import com.captionsapp.studio.model.CaptionStyle
import com.captionsapp.studio.model.FocusMode
import com.captionsapp.studio.model.FocusPointConfig
import com.captionsapp.studio.model.FontOption
import com.captionsapp.studio.model.HypnoOverlayConfig
import com.captionsapp.studio.model.StyledWord
import com.captionsapp.studio.model.TransitionType
import com.captionsapp.studio.model.VoiceCaptionSegment
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

// Shared WYSIWYG Canvas renderer used by live Compose preview (with GPU AGSL Hypno overlay)
// AND Media3 Transformer BitmapOverlay export (where Hypno runs directly via OpenGL HypnoGlEffect).
object OverlayCanvasRenderer {

    private data class MeasuredWord(
        val word: StyledWord,
        val width: Float,
        val italic: Boolean,
        val overrideColorArgb: Int? = null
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
        accentColorArgb: Int = Color.WHITE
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

        // 5. Styled Serif Captions (Clip-Synced OR Voice-Synced with optional active-word highlight)
        if (isVoiceSynced) {
            val seg = voiceSegment ?: return
            val wordsWithColors = seg.words.map { stw ->
                val isSpokenNow = globalTimeMs in stw.startMs..stw.endMs
                val colorOverride = if (activeWordHighlight && seg.words.size > 1 && isSpokenNow && !stw.word.hasExplicitColor) {
                    accentColorArgb
                } else {
                    null
                }
                stw.word to colorOverride
            }
            val segLocalSec = max(0L, globalTimeMs - seg.startMs) / 1000f
            if (wordsWithColors.isNotEmpty()) {
                drawCaptionWords(
                    canvas = canvas,
                    w = w,
                    h = h,
                    scaleFactor = scaleFactor,
                    context = context,
                    wordsWithOverrides = wordsWithColors,
                    style = style,
                    fontOption = fontOption,
                    focus = focus,
                    localTimeSec = segLocalSec
                )
            }
        } else {
            val words = active?.entry?.words ?: previewWordsFallback
            val localTimeSec = (active?.localTimeMs ?: 500L) / 1000f
            if (words.isNotEmpty()) {
                drawCaptionWords(
                    canvas = canvas,
                    w = w,
                    h = h,
                    scaleFactor = scaleFactor,
                    context = context,
                    wordsWithOverrides = words.map { it to null },
                    style = style,
                    fontOption = fontOption,
                    focus = focus,
                    localTimeSec = localTimeSec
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

    private fun drawCaptionWords(
        canvas: Canvas,
        w: Float,
        h: Float,
        scaleFactor: Float,
        context: Context,
        wordsWithOverrides: List<Pair<StyledWord, Int?>>,
        style: CaptionStyle,
        fontOption: FontOption?,
        focus: FocusPointConfig,
        localTimeSec: Float
    ) {
        val fontSize = max(14f, style.fontSizePx * scaleFactor)
        val regularTypeface = FontManager.resolveTypeface(context, fontOption, style.isBold, style.isItalic)
        val italicTypeface = FontManager.resolveTypeface(context, fontOption, style.isBold, true)

        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = fontSize
            typeface = regularTypeface
            letterSpacing = style.letterSpacingEm
            textAlign = Paint.Align.LEFT
        }

        val maxLineWidth = w * 0.86f
        val spaceWidth = paint.measureText(" ")

        var longestWordWidth = 0f
        val measured = wordsWithOverrides.map { (word, colorOverride) ->
            val useItalic = style.isItalic || word.isItalic
            paint.typeface = if (useItalic) italicTypeface else regularTypeface
            val mw = paint.measureText(word.displayText)
            if (mw > longestWordWidth) longestWordWidth = mw
            MeasuredWord(word, mw, useItalic, colorOverride)
        }

        val fitScale = if (longestWordWidth > maxLineWidth && longestWordWidth > 0f) {
            maxLineWidth / longestWordWidth
        } else {
            1f
        }

        val popScale = if (style.popAnim) {
            val p = min(1f, max(0f, localTimeSec / 0.13f))
            val eased = 1f - (1f - p).pow(3)
            0.92f + 0.08f * eased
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

        val lineHeight = fontSize * 1.18f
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

        val shadowAlpha = ((style.shadowStrength / 100f) * 165f).roundToInt().coerceIn(0, 255)
        if (shadowAlpha > 0) {
            paint.setShadowLayer(
                max(2f, 18f * scaleFactor),
                0f,
                max(1f, 4f * scaleFactor),
                Color.argb(shadowAlpha, 0, 0, 0)
            )
        } else {
            paint.clearShadowLayer()
        }

        val fm = paint.fontMetrics
        val baselineOffset = -(fm.ascent + fm.descent) / 2f

        canvas.save()
        canvas.translate(centerX, centerY)
        val totalScale = fitScale * popScale
        if (totalScale != 1f) {
            canvas.scale(totalScale, totalScale)
        }

        lines.forEachIndexed { idx, line ->
            val yCenter = -totalTextHeight / 2f + lineHeight * (idx + 0.5f)
            var x = -line.width / 2f
            line.words.forEachIndexed { wIdx, mw ->
                paint.typeface = if (mw.italic) italicTypeface else regularTypeface
                paint.color = mw.overrideColorArgb ?: mw.word.colorArgb
                canvas.drawText(mw.word.displayText, x, yCenter + baselineOffset, paint)
                x += mw.width + if (wIdx < line.words.lastIndex) spaceWidth else 0f
            }
        }

        canvas.restore()
    }
}
