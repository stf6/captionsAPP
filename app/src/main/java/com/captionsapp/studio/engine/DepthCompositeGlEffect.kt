package com.captionsapp.studio.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PorterDuff
import android.opengl.GLES20
import android.opengl.GLUtils
import androidx.annotation.OptIn
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import com.captionsapp.studio.model.EditorUiState
import com.captionsapp.studio.model.FontOption
import com.captionsapp.studio.model.HypnoOverlayType
import com.captionsapp.studio.model.TimelinePlan
import com.captionsapp.studio.model.findEntryAt
import com.captionsapp.studio.model.findVoiceSegmentAt
import com.captionsapp.studio.model.isDepthMaskActive
import com.google.mlkit.vision.segmentation.Segmenter
import java.nio.ByteBuffer
import java.nio.ByteOrder

// Unified 60fps-grade OpenGL ES 2.0 Depth Mask & Body VFX Composite GlEffect for Media3 Transformer Export.
// Per frame on GPU:
// 1. Downscales the framed video frame to 256x256 upright RGBA on a tiny FBO (<1.5ms).
// 2. Runs bundled offline ML Kit Selfie Segmentation to extract a smooth person confidence mask.
// 3. Uploads the mask + behind-subject text + front overlay textures.
// 4. Composites in ONE shader pass:
//    Video -> Dim -> Behind-Subject Hypno -> Behind-Subject Body VFX (Neon Lightning Heart / Radial Energy /
//    Glow Wings / Heart Sparks) -> Behind-Subject Text -> Person Foreground Cutout -> Luminous Silhouette Outline ->
//    Front Hypno -> Center Focus Emoji + Front Text + Transitions.
@OptIn(UnstableApi::class)
class DepthCompositeGlEffect(
    private val appContext: Context,
    private val state: EditorUiState,
    private val plan: TimelinePlan,
    private val fontOption: FontOption?,
    private val focusEmojiBitmap: Bitmap?
) : GlEffect {

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean {
        return !isDepthMaskActive(state.depth)
    }

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
        return DepthCompositeShaderProgram(useHdr)
    }

    private inner class DepthCompositeShaderProgram(
        useHdr: Boolean
    ) : BaseGlShaderProgram(useHdr, /* texturePoolCapacity= */ 1) {

        private val downscaleProgram: GlProgram
        private val compositeProgram: GlProgram
        private val segmenter: Segmenter = PersonDepthSegmenter.createExportSegmenter()

        private val smallSize = 256
        private val smallFboIds = IntArray(1)
        private val customTexIds = IntArray(4) // 0=smallFboTex, 1=maskTex, 2=behindTex, 3=frontTex
        private val readBuffer: ByteBuffer = ByteBuffer.allocateDirect(smallSize * smallSize * 4).order(ByteOrder.nativeOrder())
        private val smallBitmap: Bitmap = Bitmap.createBitmap(smallSize, smallSize, Bitmap.Config.ARGB_8888)
        private var maskUploadBuf: ByteBuffer? = null

        private var outW = 1080
        private var outH = 1920
        private var frameAspect = 9f / 16f
        private var behindBitmap: Bitmap? = null
        private var behindCanvas: Canvas? = null
        private var frontBitmap: Bitmap? = null
        private var frontCanvas: Canvas? = null

        private val prevFbo = IntArray(1)
        private val prevViewport = IntArray(4)

        init {
            try {
                downscaleProgram = GlProgram(VERTEX_SHADER_FLIP_Y, FRAGMENT_SHADER_PASSTHROUGH)
                downscaleProgram.setBufferAttribute(
                    "aFramePosition",
                    GlUtil.getNormalizedCoordinateBounds(),
                    GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE
                )

                compositeProgram = GlProgram(VERTEX_SHADER_NORMAL, FRAGMENT_SHADER_COMPOSITE)
                compositeProgram.setBufferAttribute(
                    "aFramePosition",
                    GlUtil.getNormalizedCoordinateBounds(),
                    GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE
                )

                // Allocate 4 OpenGL textures + small FBO for upright 256x256 GPU readback
                GLES20.glGenTextures(4, customTexIds, 0)
                for (texId in customTexIds) {
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
                    GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
                }

                // Initialize small FBO texture storage
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, customTexIds[0])
                GLES20.glTexImage2D(
                    GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, smallSize, smallSize, 0,
                    GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null
                )

                GLES20.glGenFramebuffers(1, smallFboIds, 0)
                GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, prevFbo, 0)
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, smallFboIds[0])
                GLES20.glFramebufferTexture2D(
                    GLES20.GL_FRAMEBUFFER,
                    GLES20.GL_COLOR_ATTACHMENT0,
                    GLES20.GL_TEXTURE_2D,
                    customTexIds[0],
                    0
                )
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, prevFbo[0])

                // Seed static uniforms
                val h = state.hypno
                val d = state.depth
                val maskLow = (d.maskThreshold - d.edgeSoftness).coerceIn(0.05f, 0.92f)
                val maskHigh = (d.maskThreshold + d.edgeSoftness).coerceIn(maskLow + 0.02f, 0.99f)

                compositeProgram.setFloatUniform("uDimAlpha", if (state.style.dimBackground) 0.26f else 0f)
                compositeProgram.setIntUniform(
                    "uHypnoType",
                    if (h.type != HypnoOverlayType.NONE && h.opacity > 0.5f) h.type.shaderId else 0
                )
                compositeProgram.setIntUniform("uHypnoBlendMode", h.blendMode.shaderId)
                compositeProgram.setFloatUniform("uHypnoOpacity", (h.opacity / 100f).coerceIn(0f, 1f))
                compositeProgram.setFloatUniform("uHypnoSpeed", h.speed.coerceIn(0.2f, 3.0f))
                compositeProgram.setFloatUniform("uHypnoDensity", h.density.toFloat().coerceIn(2f, 12f))
                compositeProgram.setFloatUniform("uHypnoDirection", if (h.reverse) -1f else 1f)
                compositeProgram.setFloatsUniform(
                    "uHypnoColor",
                    floatArrayOf(
                        Color.red(h.colorArgb) / 255f,
                        Color.green(h.colorArgb) / 255f,
                        Color.blue(h.colorArgb) / 255f
                    )
                )
                compositeProgram.setIntUniform("uHypnoBehind", if (d.hypnoBehindPerson) 1 else 0)
                compositeProgram.setIntUniform("uBodyVfxType", d.bodyVfx.shaderId)
                compositeProgram.setFloatUniform("uBodyVfxOpacity", (d.vfxOpacity / 100f).coerceIn(0f, 1f))
                compositeProgram.setFloatUniform("uBodyVfxSpeed", d.vfxSpeed.coerceIn(0.2f, 3.0f))
                compositeProgram.setFloatsUniform(
                    "uBodyVfxColor",
                    floatArrayOf(
                        Color.red(d.vfxColorArgb) / 255f,
                        Color.green(d.vfxColorArgb) / 255f,
                        Color.blue(d.vfxColorArgb) / 255f
                    )
                )
                compositeProgram.setFloatUniform("uMaskLow", maskLow)
                compositeProgram.setFloatUniform("uMaskHigh", maskHigh)
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e)
            }
        }

        override fun configure(inputWidth: Int, inputHeight: Int): Size {
            outW = inputWidth.coerceAtLeast(16)
            outH = inputHeight.coerceAtLeast(16)
            frameAspect = outW.toFloat() / outH.toFloat()

            behindBitmap?.recycle()
            frontBitmap?.recycle()
            behindBitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888).also {
                behindCanvas = Canvas(it)
            }
            frontBitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888).also {
                frontCanvas = Canvas(it)
            }
            return Size(outW, outH)
        }

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            try {
                // Save Media3's current target FBO & viewport
                GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, prevFbo, 0)
                GLES20.glGetIntegerv(GLES20.GL_VIEWPORT, prevViewport, 0)

                // Step 1: Render input frame upright into 256x256 FBO and read pixels
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, smallFboIds[0])
                GLES20.glViewport(0, 0, smallSize, smallSize)
                downscaleProgram.use()
                downscaleProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
                downscaleProgram.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

                readBuffer.rewind()
                GLES20.glReadPixels(0, 0, smallSize, smallSize, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, readBuffer)
                readBuffer.rewind()
                smallBitmap.copyPixelsFromBuffer(readBuffer)

                // Restore Media3 output FBO & viewport
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, prevFbo[0])
                GLES20.glViewport(prevViewport[0], prevViewport[1], prevViewport[2], prevViewport[3])

                // Step 2: Run offline ML Kit Selfie Segmentation & upload mask texture
                val maskData = PersonDepthSegmenter.segmentMaskBytesSync(segmenter, smallBitmap)
                if (maskData != null) {
                    val needed = maskData.maskAlphaBytes.size
                    val buf = maskUploadBuf?.takeIf { it.capacity() >= needed }
                        ?: ByteBuffer.allocateDirect(needed).also { maskUploadBuf = it }
                    buf.rewind()
                    buf.put(maskData.maskAlphaBytes)
                    buf.rewind()

                    GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, customTexIds[1])
                    GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1)
                    GLES20.glTexImage2D(
                        GLES20.GL_TEXTURE_2D,
                        0,
                        GLES20.GL_LUMINANCE,
                        maskData.width,
                        maskData.height,
                        0,
                        GLES20.GL_LUMINANCE,
                        GLES20.GL_UNSIGNED_BYTE,
                        buf
                    )
                }

                // Step 3: Draw behind-subject text & front overlay bitmaps and upload
                val timeMs = (presentationTimeUs / 1000L).coerceAtLeast(0L)
                val active = findEntryAt(plan, timeMs)
                val voiceSeg = if (plan.isVoiceSynced) findVoiceSegmentAt(plan.voiceSegments, timeMs) else null

                val bBmp = behindBitmap
                val bCanvas = behindCanvas
                if (bBmp != null && bCanvas != null) {
                    bCanvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                    if (state.depth.textBehindPerson) {
                        OverlayCanvasRenderer.drawOverlay(
                            canvas = bCanvas,
                            width = outW,
                            height = outH,
                            context = appContext,
                            active = active,
                            previewWordsFallback = emptyList(),
                            style = state.style,
                            fontOption = fontOption,
                            focus = state.focus,
                            focusEmojiBitmap = focusEmojiBitmap,
                            transitionType = state.transitionType,
                            transitionDurationMs = state.transitionDurationMs,
                            globalTimeMs = timeMs,
                            hypnoForPreview = null,
                            voiceSegment = voiceSeg,
                            isVoiceSynced = plan.isVoiceSynced,
                            activeWordHighlight = state.voice.activeWordHighlight,
                            accentColorArgb = state.accentColorArgb,
                            settledPreviewOverride = false,
                            layerMode = OverlayCanvasRenderer.OverlayLayerMode.BEHIND_TEXT_ONLY,
                            skipCaptions = false
                        )
                    }
                    GLES20.glActiveTexture(GLES20.GL_TEXTURE2)
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, customTexIds[2])
                    GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bBmp, 0)
                }

                val fBmp = frontBitmap
                val fCanvas = frontCanvas
                if (fBmp != null && fCanvas != null) {
                    fCanvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                    OverlayCanvasRenderer.drawOverlay(
                        canvas = fCanvas,
                        width = outW,
                        height = outH,
                        context = appContext,
                        active = active,
                        previewWordsFallback = emptyList(),
                        style = state.style,
                        fontOption = fontOption,
                        focus = state.focus,
                        focusEmojiBitmap = focusEmojiBitmap,
                        transitionType = state.transitionType,
                        transitionDurationMs = state.transitionDurationMs,
                        globalTimeMs = timeMs,
                        hypnoForPreview = null,
                        voiceSegment = voiceSeg,
                        isVoiceSynced = plan.isVoiceSynced,
                        activeWordHighlight = state.voice.activeWordHighlight,
                        accentColorArgb = state.accentColorArgb,
                        settledPreviewOverride = false,
                        layerMode = OverlayCanvasRenderer.OverlayLayerMode.FRONT_ONLY,
                        skipCaptions = state.depth.textBehindPerson
                    )
                    GLES20.glActiveTexture(GLES20.GL_TEXTURE3)
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, customTexIds[3])
                    GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, fBmp, 0)
                }

                // Step 4: Final single-pass depth composite draw
                GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
                compositeProgram.use()
                compositeProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
                compositeProgram.setSamplerTexIdUniform("uMaskSampler", customTexIds[1], 1)
                compositeProgram.setSamplerTexIdUniform("uBehindTextSampler", customTexIds[2], 2)
                compositeProgram.setSamplerTexIdUniform("uFrontOverlaySampler", customTexIds[3], 3)
                compositeProgram.setFloatUniform("uTime", presentationTimeUs / 1_000_000f)
                compositeProgram.setFloatUniform("uAspect", frameAspect)
                compositeProgram.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e, presentationTimeUs)
            }
        }

        override fun release() {
            super.release()
            try {
                segmenter.close()
            } catch (_: Throwable) {
            }
            if (!smallBitmap.isRecycled) smallBitmap.recycle()
            behindBitmap?.let { if (!it.isRecycled) it.recycle() }
            frontBitmap?.let { if (!it.isRecycled) it.recycle() }
            try {
                GLES20.glDeleteFramebuffers(1, smallFboIds, 0)
                GLES20.glDeleteTextures(4, customTexIds, 0)
                downscaleProgram.delete()
                compositeProgram.delete()
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e)
            }
        }
    }

    companion object {
        private const val VERTEX_SHADER_FLIP_Y = """
            attribute vec4 aFramePosition;
            varying vec2 vTexSamplingCoord;
            void main() {
                gl_Position = aFramePosition;
                vTexSamplingCoord = vec2(aFramePosition.x * 0.5 + 0.5, 0.5 - aFramePosition.y * 0.5);
            }
        """

        private const val FRAGMENT_SHADER_PASSTHROUGH = """
            precision mediump float;
            uniform sampler2D uTexSampler;
            varying vec2 vTexSamplingCoord;
            void main() {
                gl_FragColor = texture2D(uTexSampler, vTexSamplingCoord);
            }
        """

        private const val VERTEX_SHADER_NORMAL = """
            attribute vec4 aFramePosition;
            varying vec2 vTexSamplingCoord;
            void main() {
                gl_Position = aFramePosition;
                vTexSamplingCoord = vec2(aFramePosition.x * 0.5 + 0.5, aFramePosition.y * 0.5 + 0.5);
            }
        """

        private const val FRAGMENT_SHADER_COMPOSITE = """
            precision highp float;
            uniform sampler2D uTexSampler;
            uniform sampler2D uMaskSampler;
            uniform sampler2D uBehindTextSampler;
            uniform sampler2D uFrontOverlaySampler;
            uniform float uTime;
            uniform float uAspect;
            uniform float uDimAlpha;

            uniform int uHypnoType;
            uniform int uHypnoBlendMode;
            uniform float uHypnoOpacity;
            uniform float uHypnoSpeed;
            uniform float uHypnoDensity;
            uniform float uHypnoDirection;
            uniform vec3 uHypnoColor;
            uniform int uHypnoBehind;

            uniform int uBodyVfxType;
            uniform float uBodyVfxOpacity;
            uniform float uBodyVfxSpeed;
            uniform vec3 uBodyVfxColor;
            uniform float uMaskLow;
            uniform float uMaskHigh;

            varying vec2 vTexSamplingCoord;

            float sdHeart(vec2 q) {
                q.x = abs(q.x);
                if (q.y + q.x > 1.0) {
                    vec2 d = q - vec2(0.25, 0.75);
                    return sqrt(dot(d, d)) - 0.35355339;
                }
                vec2 d1 = q - vec2(0.0, 1.0);
                vec2 d2 = q - 0.5 * max(q.x + q.y, 0.0);
                return sqrt(min(dot(d1, d1), dot(d2, d2))) * sign(q.x - q.y);
            }

            float computeHypnoPattern(vec2 p, float t, float dens, float dir) {
                float r = length(p);
                float a = atan(p.y, p.x + 0.000001);
                float coreMask = smoothstep(0.015, 0.14, r);
                float edgeSoft = 1.0 - smoothstep(0.65, 1.35, r);

                if (uHypnoType == 1) {
                    float wave = sin(a * dens + r * 14.0 - t * 3.4 * dir);
                    float band = smoothstep(0.05, 0.85, wave * 0.5 + 0.5);
                    return band * (0.35 + 0.65 * coreMask);
                } else if (uHypnoType == 2) {
                    float freq = 6.0 + dens * 2.2;
                    float wave = sin(r * freq - t * 3.6 * dir);
                    float rings = pow(clamp(wave * 0.5 + 0.5, 0.0, 1.0), 2.4);
                    return rings * (0.4 + 0.6 * edgeSoft);
                } else if (uHypnoType == 3) {
                    float invR = 1.0 / (r + 0.14);
                    float swirl = sin(a * dens + invR * 2.6 - t * 3.2 * dir);
                    float depth = sin(invR * 4.2 - t * 4.0 * dir) * 0.5 + 0.5;
                    float combined = clamp((swirl * 0.5 + 0.5) * 0.65 + depth * 0.45, 0.0, 1.0);
                    return smoothstep(0.22, 0.92, combined) * coreMask;
                } else if (uHypnoType == 4) {
                    float p1 = sin(a * dens + t * 0.85 * dir + sin(r * 10.0 - t * 1.8) * 0.9);
                    float p2 = cos(a * dens - t * 0.65 * dir - r * 8.0);
                    float rings = sin(r * (8.0 + dens * 1.4) - t * 2.2) * 0.5 + 0.5;
                    float m = (p1 * p2 * 0.5 + 0.5) * 0.68 + rings * 0.32;
                    return smoothstep(0.32, 0.88, m) * (0.45 + 0.55 * edgeSoft);
                } else if (uHypnoType == 6) {
                    float wave = sin(a * dens + r * 14.5 - t * 3.6 * dir);
                    float band = smoothstep(0.02, 0.88, wave * 0.5 + 0.5);
                    return band * (0.40 + 0.60 * coreMask);
                } else {
                    float breath = 0.5 + 0.5 * sin(t * 1.6);
                    float glow = exp(-r * (1.85 - 0.35 * breath));
                    float shimmer = 0.5 + 0.5 * sin(a * max(2.0, floor(dens * 0.5)) + t * 1.1 * dir + r * 4.0);
                    return clamp(glow * (0.72 + 0.28 * shimmer), 0.0, 1.0);
                }
            }

            vec3 blendHypno(vec3 base, vec2 p) {
                float t = uTime * uHypnoSpeed;
                float intensity = computeHypnoPattern(p, t, uHypnoDensity, uHypnoDirection);
                vec3 baseHColor = uHypnoColor;
                if (uHypnoType == 6) {
                    float rH = length(p);
                    float aH = atan(p.y, p.x + 0.000001);
                    float hue = fract((aH / 6.2831853) + rH * 0.42 - t * 0.28 * uHypnoDirection);
                    baseHColor = 0.5 + 0.5 * cos(6.2831853 * (hue + vec3(0.0, 0.333, 0.667)));
                }
                vec3 src = mix(baseHColor, vec3(1.0), intensity * 0.28);
                float alpha = clamp(intensity * uHypnoOpacity, 0.0, 1.0);
                vec3 blended;
                if (uHypnoBlendMode == 0) {
                    blended = 1.0 - (1.0 - base) * (1.0 - src);
                } else if (uHypnoBlendMode == 1) {
                    vec3 lo = 2.0 * base * src;
                    vec3 hi = 1.0 - 2.0 * (1.0 - base) * (1.0 - src);
                    blended = mix(lo, hi, step(vec3(0.5), base));
                } else if (uHypnoBlendMode == 2) {
                    blended = (1.0 - 2.0 * src) * base * base + 2.0 * src * base;
                } else if (uHypnoBlendMode == 3) {
                    blended = max(base, src);
                } else {
                    blended = src;
                }
                return mix(base, blended, alpha);
            }

            vec3 applyBehindBodyVfx(vec3 base, vec2 p) {
                float t = uTime * uBodyVfxSpeed;
                float glow = 0.0;
                float core = 0.0;

                if (uBodyVfxType == 1) {
                    // Neon Lightning Heart
                    float beat = 1.0 + 0.036 * sin(t * 3.8) + 0.014 * sin(t * 7.6);
                    vec2 hq = vec2(p.x, -p.y) / (1.36 * beat) + vec2(0.0, 0.50);
                    float ang = atan(hq.y - 0.55, p.x + 0.0001);

                    float n1 = sin(ang * 11.0 + t * 5.2) * cos(ang * 7.0 - t * 3.8);
                    float n2 = sin(ang * 23.0 - t * 8.4 + p.y * 8.5) * 0.52;
                    float n3 = sin(ang * 39.0 + t * 13.0 + p.x * 13.0) * 0.28;
                    float jitter = (n1 * 0.56 + n2 * 0.44 + n3 * 0.34) * 0.052;

                    float baseD = sdHeart(hq);
                    float dMain = abs(baseD + jitter);
                    float dArc2 = abs(sdHeart(hq * 1.035 - vec2(0.0, 0.018)) - jitter * 1.2 + 0.02 * sin(ang * 17.0 - t * 9.5));

                    float sparkWave = pow(clamp(0.5 + 0.5 * sin(ang * 19.0 + t * 7.0) * cos(ang * 29.0 - t * 11.0), 0.0, 1.0), 5.0);
                    core = exp(-dMain * 54.0) + 0.65 * exp(-dArc2 * 64.0) + sparkWave * exp(-dMain * 16.0) * 0.9;
                    glow = exp(-dMain * 13.5) * 0.95 + exp(-dArc2 * 18.0) * 0.48 + exp(-abs(baseD) * 4.8) * 0.52;
                } else if (uBodyVfxType == 3) {
                    // Radial Energy Pulse
                    float r = length(p);
                    float ang = atan(p.y, p.x + 0.0001);
                    float beam = exp(-abs(p.y) * 16.0) * (0.65 + 0.35 * sin(p.x * 5.0 - t * 4.2));
                    float ringPhase = fract(r * 1.35 - t * 0.65);
                    float shock = exp(-abs(ringPhase - 0.5) * 20.0) * exp(-r * 0.7);
                    float rays = pow(clamp(0.5 + 0.5 * sin(ang * 12.0 + t * 1.8), 0.0, 1.0), 4.0) * exp(-r * 1.25);
                    core = exp(-abs(p.y) * 58.0) * exp(-abs(p.x) * 0.55) + shock * 0.6;
                    glow = beam * 0.85 + shock * 0.9 + rays * 0.72 + exp(-r * 2.2) * 0.55;
                } else if (uBodyVfxType == 4) {
                    // Angel Glow Wings
                    float flap = sin(t * 2.4) * 0.08;
                    vec2 wp = vec2(abs(p.x), -p.y + 0.06);
                    float arch = 0.28 + 0.36 * sin(clamp((wp.x - 0.14) * 2.15, 0.0, 3.14159)) + flap * wp.x;
                    float wingMask = smoothstep(0.10, 0.34, wp.x) * (1.0 - smoothstep(0.92, 1.28, wp.x));
                    float topEdge = wp.y - arch;
                    float feathers = 0.0;
                    for (int i = 0; i < 4; i++) {
                        float fi = float(i);
                        float yOff = arch - fi * 0.20 - wp.x * (0.12 + fi * 0.05);
                        float dPlume = abs(wp.y - yOff);
                        float plumeLen = 1.0 - smoothstep(0.75 + (3.0 - fi) * 0.12, 1.08 + (3.0 - fi) * 0.10, wp.x);
                        feathers += exp(-dPlume * (16.0 + fi * 2.0)) * plumeLen * (1.0 - fi * 0.14);
                    }
                    float halo = exp(-abs(topEdge) * 7.5) * wingMask;
                    core = feathers * wingMask * 0.82;
                    glow = (feathers * 0.9 + halo * 0.65) * wingMask;
                } else if (uBodyVfxType == 5) {
                    // Floating Heart Sparks
                    vec2 hq = vec2(p.x, -p.y) / 1.42 + vec2(0.0, 0.52);
                    float dHalo = abs(sdHeart(hq));
                    glow = exp(-dHalo * 7.0) * (0.45 + 0.15 * sin(t * 2.8));
                    core = exp(-dHalo * 28.0) * 0.4;
                    for (int i = 0; i < 6; i++) {
                        float fi = float(i);
                        float phase = fract(t * (0.24 + fi * 0.03) + fi * 0.19);
                        float hx = sin(fi * 2.3 + t * 0.8) * 0.68;
                        float hy = -1.1 + phase * 2.35;
                        vec2 mq = vec2(p.x - hx, -p.y - hy) / 0.24 + vec2(0.0, 0.52);
                        float md = sdHeart(mq);
                        float fade = sin(phase * 3.14159);
                        float fill = (1.0 - smoothstep(-0.04, 0.08, md)) * fade;
                        float edge = exp(-abs(md) * 18.0) * fade;
                        core += fill * 0.72;
                        glow += (fill * 0.55 + edge * 0.75);
                    }
                } else if (uBodyVfxType == 6) {
                    // Electric Hypno Spiral
                    float r = length(p);
                    float ang = atan(p.y, p.x + 0.0001);
                    float jitter = sin(ang * 15.0 + t * 6.5) * cos(r * 18.0 - t * 4.5) * 0.24
                        + sin(ang * 29.0 - t * 10.0 + r * 12.0) * 0.12;
                    float phase = ang * 5.0 + r * 11.5 - t * 3.8 + jitter;
                    float ridge = pow(clamp(0.5 + 0.5 * sin(phase), 0.0, 1.0), 3.4);
                    float arc = exp(-abs(sin(phase * 0.5)) * 18.0);
                    float centerFade = smoothstep(0.03, 0.18, r);
                    float outerSoft = 1.0 - smoothstep(0.95, 1.85, r);
                    core = (arc * 1.05 + pow(ridge, 3.0) * 0.8) * centerFade;
                    glow = (ridge * 1.0 + arc * 0.72 + exp(-r * 2.6) * 0.5) * (0.45 + 0.55 * outerSoft);
                } else if (uBodyVfxType == 7) {
                    // Hypno Heart Tunnel
                    vec2 hq = vec2(p.x, -p.y) / 1.15 + vec2(0.0, 0.48);
                    float ang = atan(hq.y - 0.52, p.x + 0.0001);
                    float hd = sdHeart(hq);
                    float jitter = (sin(ang * 13.0 + t * 5.8) * cos(ang * 7.0 - t * 4.1)
                        + sin(ang * 25.0 - t * 9.0) * 0.4) * 0.032;
                    float wave = fract((hd + jitter) * 3.2 - t * 0.78);
                    float distToRing = min(wave, 1.0 - wave);
                    float ringCore = exp(-distToRing * 32.0);
                    float ringGlow = exp(-distToRing * 8.5);
                    float spark = pow(clamp(0.5 + 0.5 * sin(ang * 19.0 + t * 7.5), 0.0, 1.0), 4.0);
                    core = ringCore * (0.95 + 0.45 * spark);
                    glow = ringGlow * 0.92 + ringCore * 0.45 + exp(-abs(hd) * 5.5) * 0.35;
                } else if (uBodyVfxType == 8) {
                    // Electric Hypno Rings
                    float r = length(p);
                    float ang = atan(p.y, p.x + 0.0001);
                    float electric = sin(ang * 14.0 + t * 6.0) * cos(ang * 9.0 - t * 4.5) * 0.036
                        + sin(ang * 27.0 - t * 11.0 + r * 14.0) * 0.018;
                    float phase = fract((r + electric) * 2.8 - t * 0.85);
                    float dRing = min(phase, 1.0 - phase);
                    float phase2 = fract((r - electric * 1.2) * 2.8 - t * 0.85 + 0.06);
                    float dRing2 = min(phase2, 1.0 - phase2);
                    float centerSoft = smoothstep(0.02, 0.14, r);
                    core = (exp(-dRing * 36.0) + 0.55 * exp(-dRing2 * 44.0)) * centerSoft;
                    glow = (exp(-dRing * 9.0) * 0.95 + exp(-dRing2 * 13.0) * 0.48 + exp(-r * 2.2) * 0.45);
                } else if (uBodyVfxType == 9) {
                    // Plasma Vortex Portal
                    float r = length(p);
                    float ang = atan(p.y, p.x + 0.0001);
                    float invR = 1.0 / (r + 0.16);
                    float twist = ang * 6.0 + invR * 2.8 - t * 3.4;
                    float streams = pow(clamp(0.5 + 0.5 * sin(twist + sin(r * 10.0 - t * 4.0) * 0.6), 0.0, 1.0), 3.0);
                    float pulseDepth = pow(clamp(0.5 + 0.5 * sin(invR * 4.4 - t * 4.6), 0.0, 1.0), 2.4);
                    float portalRim = exp(-abs(r - (0.62 + 0.05 * sin(t * 3.0))) * 14.0);
                    float coreBright = exp(-r * 3.4);
                    core = (streams * pulseDepth * 1.15 + portalRim * 0.9 + coreBright * 0.85);
                    glow = (streams * 0.85 + pulseDepth * 0.55 + portalRim * 0.95 + coreBright * 0.75);
                } else if (uBodyVfxType == 10) {
                    // Rainbow Hypno Spiral
                    float r = length(p);
                    float ang = atan(p.y, p.x + 0.0001);
                    float jitter = sin(ang * 14.0 + t * 5.8) * cos(r * 16.0 - t * 4.2) * 0.20;
                    float phase = ang * 6.0 + r * 12.5 - t * 3.8 + jitter;
                    float ridge = pow(clamp(0.5 + 0.5 * sin(phase), 0.0, 1.0), 2.6);
                    float arc = exp(-abs(sin(phase * 0.5)) * 16.0);
                    float centerFade = smoothstep(0.02, 0.16, r);
                    core = (arc * 0.92 + pow(ridge, 3.2) * 0.70) * centerFade;
                    glow = (ridge * 1.08 + arc * 0.75 + exp(-r * 2.4) * 0.45);
                }

                float intensity = clamp(glow, 0.0, 1.25);
                float whiteMix = clamp(core * 0.86, 0.0, 1.0);
                vec3 activeColor = uBodyVfxColor;
                if (uBodyVfxType == 10) {
                    float rC = length(p);
                    float aC = atan(p.y, p.x + 0.0001);
                    float hue = fract((aC / 6.2831853) + rC * 0.45 - t * 0.30);
                    activeColor = 0.52 + 0.48 * cos(6.2831853 * (hue + vec3(0.0, 0.333, 0.667)));
                }
                vec3 fxRgb = mix(activeColor, vec3(1.0, 0.98, 1.0), whiteMix);
                float fxAlpha = clamp((intensity * 0.78 + whiteMix * 0.55) * uBodyVfxOpacity, 0.0, 1.0);
                vec3 screened = 1.0 - (1.0 - base) * (1.0 - fxRgb);
                return mix(base, screened, fxAlpha);
            }

            vec3 applySilhouetteOutline(vec3 base, vec2 screenUv, float personAlpha) {
                float t = uTime * uBodyVfxSpeed;
                vec2 stepSmall = vec2(0.010, 0.010 * uAspect);
                vec2 stepWide = vec2(0.024, 0.024 * uAspect);

                float n1 = smoothstep(uMaskLow, uMaskHigh, texture2D(uMaskSampler, screenUv + vec2(stepSmall.x, 0.0)).r);
                float n2 = smoothstep(uMaskLow, uMaskHigh, texture2D(uMaskSampler, screenUv - vec2(stepSmall.x, 0.0)).r);
                float n3 = smoothstep(uMaskLow, uMaskHigh, texture2D(uMaskSampler, screenUv + vec2(0.0, stepSmall.y)).r);
                float n4 = smoothstep(uMaskLow, uMaskHigh, texture2D(uMaskSampler, screenUv - vec2(0.0, stepSmall.y)).r);
                float maxNear = max(max(n1, n2), max(n3, n4));
                float minNear = min(min(n1, n2), min(n3, n4));

                float w1 = smoothstep(uMaskLow, uMaskHigh, texture2D(uMaskSampler, screenUv + vec2(stepWide.x, 0.0)).r);
                float w2 = smoothstep(uMaskLow, uMaskHigh, texture2D(uMaskSampler, screenUv - vec2(stepWide.x, 0.0)).r);
                float w3 = smoothstep(uMaskLow, uMaskHigh, texture2D(uMaskSampler, screenUv + vec2(0.0, stepWide.y)).r);
                float w4 = smoothstep(uMaskLow, uMaskHigh, texture2D(uMaskSampler, screenUv - vec2(0.0, stepWide.y)).r);
                float maxWide = max(max(w1, w2), max(w3, w4));

                float tightEdge = clamp(maxNear - minNear, 0.0, 1.0);
                float outerHalo = clamp(maxWide - personAlpha, 0.0, 1.0);
                float surge = 0.68 + 0.32 * sin(screenUv.y * 16.0 - t * 5.5 + screenUv.x * 7.0);
                float energy = clamp((tightEdge * 1.2 + outerHalo * 0.72) * surge, 0.0, 1.0);

                vec3 fxRgb = mix(uBodyVfxColor, vec3(1.0, 0.96, 1.0), clamp(tightEdge * 0.9, 0.0, 1.0));
                float fxAlpha = clamp(energy * uBodyVfxOpacity, 0.0, 1.0);
                vec3 screened = 1.0 - (1.0 - base) * (1.0 - fxRgb);
                return mix(base, screened, fxAlpha);
            }

            void main() {
                vec4 baseSample = texture2D(uTexSampler, vTexSamplingCoord);
                vec2 screenUv = vec2(vTexSamplingCoord.x, 1.0 - vTexSamplingCoord.y);

                vec2 p = (screenUv - 0.5) * 2.0;
                if (uAspect >= 1.0) {
                    p.x *= uAspect;
                } else {
                    p.y /= max(0.01, uAspect);
                }

                // 1. Base video + optional soft dim
                vec3 col = mix(baseSample.rgb, vec3(0.0), uDimAlpha);

                // 2. Behind-person Hypno
                if (uHypnoType > 0 && uHypnoOpacity > 0.005 && uHypnoBehind == 1) {
                    col = blendHypno(col, p);
                }

                // 3. Behind-person Body VFX (Neon Heart, Radial Energy, Glow Wings, Heart Sparks)
                if (uBodyVfxType > 0 && uBodyVfxType != 2 && uBodyVfxOpacity > 0.005) {
                    col = applyBehindBodyVfx(col, p);
                }

                // 4. Behind-person Text (premultiplied Android bitmap)
                vec4 behindText = texture2D(uBehindTextSampler, screenUv);
                col = col * (1.0 - behindText.a) + behindText.rgb;

                // 5. Foreground Person Cutout ON TOP of behind-person layers
                float rawMask = texture2D(uMaskSampler, screenUv).r;
                float personAlpha = smoothstep(uMaskLow, uMaskHigh, rawMask);
                col = mix(col, baseSample.rgb, personAlpha);

                // 6. Luminous Silhouette Outline hugging the person's cutout edge
                if (uBodyVfxType == 2 && uBodyVfxOpacity > 0.005) {
                    col = applySilhouetteOutline(col, screenUv, personAlpha);
                }

                // 7. Front-of-person Hypno (when Hypno Behind Person is OFF)
                if (uHypnoType > 0 && uHypnoOpacity > 0.005 && uHypnoBehind == 0) {
                    col = blendHypno(col, p);
                }

                // 8. Front Overlay (Focus Emoji, Front Text, Clip Transitions — premultiplied)
                vec4 frontOv = texture2D(uFrontOverlaySampler, screenUv);
                col = col * (1.0 - frontOv.a) + frontOv.rgb;

                gl_FragColor = vec4(col, baseSample.a);
            }
        """
    }
}
