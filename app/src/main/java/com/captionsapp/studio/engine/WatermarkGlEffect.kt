package com.captionsapp.studio.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PorterDuff
import android.opengl.GLES20
import android.opengl.GLUtils
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import com.captionsapp.studio.model.CaptionStyle
import com.captionsapp.studio.model.FontOption
import com.captionsapp.studio.model.TextDesignStyle
import com.captionsapp.studio.model.WatermarkAnimation
import com.captionsapp.studio.model.WatermarkBlendMode
import com.captionsapp.studio.model.WatermarkItem
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

@UnstableApi
class WatermarkGlEffect(
    private val appContext: Context,
    private val watermarks: List<WatermarkItem>,
    private val captionStyle: CaptionStyle,
    private val fontOption: FontOption?
) : GlEffect {

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
        return WatermarkShaderProgram(
            appContext = appContext,
            watermarks = watermarks.filter { it.enabled && it.text.isNotBlank() },
            captionStyle = captionStyle,
            fontOption = fontOption,
            useHdr = useHdr
        )
    }

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean {
        return watermarks.none { it.enabled && it.text.isNotBlank() }
    }
}

@UnstableApi
private class WatermarkShaderProgram(
    private val appContext: Context,
    private val watermarks: List<WatermarkItem>,
    private val captionStyle: CaptionStyle,
    private val fontOption: FontOption?,
    useHdr: Boolean
) : BaseGlShaderProgram(useHdr, 1) {

    private var programId = 0
    private var aPosition = -1
    private var aTexCoord = -1
    private var uBaseTex = -1
    private var uWmTex = -1
    private var uBlendMode = -1

    private var outW = 1080
    private var outH = 1920

    private var wmTexId = 0
    private var scratchTexId = 0
    private var scratchFboId = 0
    private var wmBitmap: Bitmap? = null
    private var wmCanvas: Canvas? = null

    private val quadVertices: FloatBuffer = ByteBuffer.allocateDirect(16 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(
                floatArrayOf(
                    -1f, -1f, 0f, 0f,
                    1f, -1f, 1f, 0f,
                    -1f, 1f, 0f, 1f,
                    1f, 1f, 1f, 1f
                )
            )
            position(0)
        }

    private val groupsByBlend: List<Pair<WatermarkBlendMode, List<WatermarkItem>>> = run {
        val result = mutableListOf<Pair<WatermarkBlendMode, MutableList<WatermarkItem>>>()
        for (wm in watermarks) {
            val existing = result.firstOrNull { it.first == wm.blendMode }
            if (existing != null) existing.second.add(wm)
            else result.add(wm.blendMode to mutableListOf(wm))
        }
        result
    }

    private fun isGroupDynamic(items: List<WatermarkItem>): Boolean = items.any { wm ->
        wm.animation != WatermarkAnimation.NONE ||
            wm.designStyle == TextDesignStyle.RAINBOW_NEON ||
            wm.designStyle == TextDesignStyle.GLITCH_CYBER ||
            wm.designStyle == TextDesignStyle.FIRE_EMBERS ||
            wm.designStyle == TextDesignStyle.TV_RETRO ||
            wm.designStyle == TextDesignStyle.LUMINESCENT ||
            wm.designStyle == TextDesignStyle.LOVE_HEARTS
    }

    private val cachedStaticBitmaps = mutableMapOf<Int, Bitmap>()

    init {
        programId = compileProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        aPosition = GLES20.glGetAttribLocation(programId, "aPosition")
        aTexCoord = GLES20.glGetAttribLocation(programId, "aTexCoord")
        uBaseTex = GLES20.glGetUniformLocation(programId, "uBaseTex")
        uWmTex = GLES20.glGetUniformLocation(programId, "uWmTex")
        uBlendMode = GLES20.glGetUniformLocation(programId, "uBlendMode")

        val tex = IntArray(2)
        GLES20.glGenTextures(2, tex, 0)
        wmTexId = tex[0]
        scratchTexId = tex[1]
        for (id in tex) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        }
        val fbos = IntArray(1)
        GLES20.glGenFramebuffers(1, fbos, 0)
        scratchFboId = fbos[0]
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        outW = inputWidth.coerceAtLeast(2)
        outH = inputHeight.coerceAtLeast(2)

        wmBitmap?.let { if (!it.isRecycled) it.recycle() }
        wmBitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        wmCanvas = Canvas(wmBitmap!!)

        cachedStaticBitmaps.values.forEach { if (!it.isRecycled) it.recycle() }
        cachedStaticBitmaps.clear()

        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, scratchTexId)
        GLES20.glTexImage2D(
            GLES20.GL_TEXTURE_2D,
            0,
            GLES20.GL_RGBA,
            outW,
            outH,
            0,
            GLES20.GL_RGBA,
            GLES20.GL_UNSIGNED_BYTE,
            null
        )
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, scratchFboId)
        GLES20.glFramebufferTexture2D(
            GLES20.GL_FRAMEBUFFER,
            GLES20.GL_COLOR_ATTACHMENT0,
            GLES20.GL_TEXTURE_2D,
            scratchTexId,
            0
        )
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        return Size(outW, outH)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        if (groupsByBlend.isEmpty()) return
        val timeMs = (presentationTimeUs / 1000L).coerceAtLeast(0L)

        val outFboArr = IntArray(1)
        GLES20.glGetIntegerv(GLES20.GL_FRAMEBUFFER_BINDING, outFboArr, 0)
        val finalOutputFbo = outFboArr[0]

        var currentBaseTex = inputTexId

        groupsByBlend.forEachIndexed { idx, (blendMode, items) ->
            val isLast = idx == groupsByBlend.lastIndex
            val bmpToUpload: Bitmap = if (!isGroupDynamic(items)) {
                cachedStaticBitmaps.getOrPut(idx) {
                    val b = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                    val c = Canvas(b)
                    c.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                    OverlayCanvasRenderer.drawWatermarks(
                        canvas = c,
                        width = outW,
                        height = outH,
                        context = appContext,
                        watermarks = items,
                        captionStyle = captionStyle,
                        fontOption = fontOption,
                        globalTimeMs = 0L,
                        applyCanvasBlendMode = false
                    )
                    b
                }
            } else {
                val b = wmBitmap ?: return@forEachIndexed
                val c = wmCanvas ?: return@forEachIndexed
                c.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                OverlayCanvasRenderer.drawWatermarks(
                    canvas = c,
                    width = outW,
                    height = outH,
                    context = appContext,
                    watermarks = items,
                    captionStyle = captionStyle,
                    fontOption = fontOption,
                    globalTimeMs = timeMs,
                    applyCanvasBlendMode = false
                )
                b
            }

            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, wmTexId)
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmpToUpload, 0)

            val targetFbo = if (isLast) finalOutputFbo else scratchFboId
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, targetFbo)
            GLES20.glViewport(0, 0, outW, outH)

            GLES20.glUseProgram(programId)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, currentBaseTex)
            GLES20.glUniform1i(uBaseTex, 0)

            GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, wmTexId)
            GLES20.glUniform1i(uWmTex, 1)

            GLES20.glUniform1i(uBlendMode, blendMode.glModeId)

            quadVertices.position(0)
            GLES20.glEnableVertexAttribArray(aPosition)
            GLES20.glVertexAttribPointer(aPosition, 2, GLES20.GL_FLOAT, false, 16, quadVertices)

            quadVertices.position(2)
            GLES20.glEnableVertexAttribArray(aTexCoord)
            GLES20.glVertexAttribPointer(aTexCoord, 2, GLES20.GL_FLOAT, false, 16, quadVertices)

            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

            GLES20.glDisableVertexAttribArray(aPosition)
            GLES20.glDisableVertexAttribArray(aTexCoord)

            if (!isLast) {
                currentBaseTex = scratchTexId
            }
        }

        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, finalOutputFbo)
    }

    override fun release() {
        super.release()
        if (programId != 0) GLES20.glDeleteProgram(programId)
        val tex = intArrayOf(wmTexId, scratchTexId)
        GLES20.glDeleteTextures(2, tex, 0)
        if (scratchFboId != 0) GLES20.glDeleteFramebuffers(1, intArrayOf(scratchFboId), 0)
        wmBitmap?.let { if (!it.isRecycled) it.recycle() }
        wmBitmap = null
        wmCanvas = null
        cachedStaticBitmaps.values.forEach { if (!it.isRecycled) it.recycle() }
        cachedStaticBitmaps.clear()
    }

    private fun compileProgram(vSrc: String, fSrc: String): Int {
        fun compile(type: Int, src: String): Int {
            val id = GLES20.glCreateShader(type)
            GLES20.glShaderSource(id, src)
            GLES20.glCompileShader(id)
            return id
        }
        val vs = compile(GLES20.GL_VERTEX_SHADER, vSrc)
        val fs = compile(GLES20.GL_FRAGMENT_SHADER, fSrc)
        val prog = GLES20.glCreateProgram()
        GLES20.glAttachShader(prog, vs)
        GLES20.glAttachShader(prog, fs)
        GLES20.glLinkProgram(prog)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)
        return prog
    }

    companion object {
        private const val VERTEX_SHADER = """
            attribute vec2 aPosition;
            attribute vec2 aTexCoord;
            varying vec2 vTexCoord;
            void main() {
                vTexCoord = aTexCoord;
                gl_Position = vec4(aPosition, 0.0, 1.0);
            }
        """

        private const val FRAGMENT_SHADER = """
            precision mediump float;
            varying vec2 vTexCoord;
            uniform sampler2D uBaseTex;
            uniform sampler2D uWmTex;
            uniform int uBlendMode;

            float overlayChan(float b, float s) {
                return (b < 0.5) ? (2.0 * b * s) : (1.0 - 2.0 * (1.0 - b) * (1.0 - s));
            }

            float softLightChan(float b, float s) {
                return (s < 0.5)
                    ? (b - (1.0 - 2.0 * s) * b * (1.0 - b))
                    : (b + (2.0 * s - 1.0) * (sqrt(clamp(b, 0.0, 1.0)) - b));
            }

            void main() {
                vec4 base = texture2D(uBaseTex, vTexCoord);
                vec4 wmSample = texture2D(uWmTex, vec2(vTexCoord.x, 1.0 - vTexCoord.y));
                float a = clamp(wmSample.a, 0.0, 1.0);
                if (a <= 0.002) {
                    gl_FragColor = base;
                    return;
                }
                vec3 s = clamp(wmSample.rgb / max(a, 0.001), 0.0, 1.0);
                vec3 b = clamp(base.rgb, 0.0, 1.0);
                vec3 blended;

                if (uBlendMode == 1) {
                    blended = 1.0 - (1.0 - b) * (1.0 - s);
                } else if (uBlendMode == 2) {
                    blended = vec3(overlayChan(b.r, s.r), overlayChan(b.g, s.g), overlayChan(b.b, s.b));
                } else if (uBlendMode == 3) {
                    blended = clamp(b + s, 0.0, 1.0);
                } else if (uBlendMode == 4) {
                    blended = vec3(softLightChan(b.r, s.r), softLightChan(b.g, s.g), softLightChan(b.b, s.b));
                } else if (uBlendMode == 5) {
                    blended = max(b, s);
                } else if (uBlendMode == 6) {
                    blended = b * s;
                } else if (uBlendMode == 7) {
                    blended = abs(b - s);
                } else {
                    blended = s;
                }

                vec3 outRgb = mix(b, blended, a);
                gl_FragColor = vec4(outRgb, base.a);
            }
        """
    }
}
