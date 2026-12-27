package com.captionsapp.studio.engine

import android.content.Context
import android.graphics.Color
import android.opengl.GLES20
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import com.captionsapp.studio.model.CanvasBackgroundConfig
import com.captionsapp.studio.model.VideoClip
import com.captionsapp.studio.model.computeCoverBaseScales
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

@UnstableApi
class ClipTransformGlEffect(
    private val outW: Int,
    private val outH: Int,
    private val clip: VideoClip,
    private val background: CanvasBackgroundConfig
) : GlEffect {

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
        return ClipTransformShaderProgram(
            outW = outW,
            outH = outH,
            clip = clip,
            background = background,
            useHdr = useHdr
        )
    }

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean = false
}

@UnstableApi
private class ClipTransformShaderProgram(
    private val outW: Int,
    private val outH: Int,
    private val clip: VideoClip,
    private val background: CanvasBackgroundConfig,
    useHdr: Boolean
) : BaseGlShaderProgram(useHdr, 1) {

    private var programId = 0
    private var aPosition = -1
    private var aTexCoord = -1
    private var uTex = -1
    private var uOutSize = -1
    private var uBaseScale = -1
    private var uZoom = -1
    private var uPan = -1
    private var uCosSin = -1
    private var uFlip = -1
    private var uCrop = -1
    private var uBgType = -1
    private var uBgColor1 = -1
    private var uBgColor2 = -1
    private var uBlurRadius = -1

    private var baseScaleX = 1f
    private var baseScaleY = 1f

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

    init {
        programId = compileProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        aPosition = GLES20.glGetAttribLocation(programId, "aPosition")
        aTexCoord = GLES20.glGetAttribLocation(programId, "aTexCoord")
        uTex = GLES20.glGetUniformLocation(programId, "uTex")
        uOutSize = GLES20.glGetUniformLocation(programId, "uOutSize")
        uBaseScale = GLES20.glGetUniformLocation(programId, "uBaseScale")
        uZoom = GLES20.glGetUniformLocation(programId, "uZoom")
        uPan = GLES20.glGetUniformLocation(programId, "uPan")
        uCosSin = GLES20.glGetUniformLocation(programId, "uCosSin")
        uFlip = GLES20.glGetUniformLocation(programId, "uFlip")
        uCrop = GLES20.glGetUniformLocation(programId, "uCrop")
        uBgType = GLES20.glGetUniformLocation(programId, "uBgType")
        uBgColor1 = GLES20.glGetUniformLocation(programId, "uBgColor1")
        uBgColor2 = GLES20.glGetUniformLocation(programId, "uBgColor2")
        uBlurRadius = GLES20.glGetUniformLocation(programId, "uBlurRadius")
    }

    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        val (bx, by) = computeCoverBaseScales(
            clipWidth = max(1, inputWidth),
            clipHeight = max(1, inputHeight),
            targetAspectRatio = outW.toFloat() / max(1, outH).toFloat()
        )
        baseScaleX = bx
        baseScaleY = by
        return Size(outW, outH)
    }

    override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        GLES20.glUseProgram(programId)

        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, inputTexId)
        GLES20.glUniform1i(uTex, 0)

        GLES20.glUniform2f(uOutSize, outW.toFloat(), outH.toFloat())
        GLES20.glUniform2f(uBaseScale, baseScaleX, baseScaleY)
        GLES20.glUniform1f(uZoom, clip.zoom.coerceIn(0.25f, 4.0f))
        GLES20.glUniform2f(uPan, clip.panX, clip.panY)

        val rad = (clip.rotationDeg * PI / 180.0)
        GLES20.glUniform2f(uCosSin, cos(rad).toFloat(), sin(rad).toFloat())
        GLES20.glUniform2f(uFlip, if (clip.flipH) -1f else 1f, if (clip.flipV) -1f else 1f)

        val cL = clip.cropLeft.coerceIn(0f, 0.45f)
        val cR = (1f - clip.cropRight.coerceIn(0f, 0.45f)).coerceAtLeast(cL + 0.05f)
        val cT = clip.cropTop.coerceIn(0f, 0.45f)
        val cB = (1f - clip.cropBottom.coerceIn(0f, 0.45f)).coerceAtLeast(cT + 0.05f)
        GLES20.glUniform4f(uCrop, cL, cT, cR, cB)

        GLES20.glUniform1i(uBgType, background.type.glModeId)
        GLES20.glUniform3f(
            uBgColor1,
            Color.red(background.colorArgb) / 255f,
            Color.green(background.colorArgb) / 255f,
            Color.blue(background.colorArgb) / 255f
        )
        GLES20.glUniform3f(
            uBgColor2,
            Color.red(background.gradientEndArgb) / 255f,
            Color.green(background.gradientEndArgb) / 255f,
            Color.blue(background.gradientEndArgb) / 255f
        )
        GLES20.glUniform1f(uBlurRadius, (background.blurStrength / 100f).coerceIn(0.1f, 1.0f) * 0.036f)

        quadVertices.position(0)
        GLES20.glEnableVertexAttribArray(aPosition)
        GLES20.glVertexAttribPointer(aPosition, 2, GLES20.GL_FLOAT, false, 16, quadVertices)

        quadVertices.position(2)
        GLES20.glEnableVertexAttribArray(aTexCoord)
        GLES20.glVertexAttribPointer(aTexCoord, 2, GLES20.GL_FLOAT, false, 16, quadVertices)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glDisableVertexAttribArray(aPosition)
        GLES20.glDisableVertexAttribArray(aTexCoord)
    }

    override fun release() {
        super.release()
        if (programId != 0) GLES20.glDeleteProgram(programId)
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
            uniform sampler2D uTex;
            uniform vec2 uOutSize;
            uniform vec2 uBaseScale;
            uniform float uZoom;
            uniform vec2 uPan;
            uniform vec2 uCosSin;
            uniform vec2 uFlip;
            uniform vec4 uCrop;
            uniform int uBgType;
            uniform vec3 uBgColor1;
            uniform vec3 uBgColor2;
            uniform float uBlurRadius;

            vec3 sampleBackground(vec2 uv) {
                if (uBgType == 2) {
                    return uBgColor1;
                } else if (uBgType == 3) {
                    float t = clamp((uv.x * 0.45) + ((1.0 - uv.y) * 0.85), 0.0, 1.0);
                    return mix(uBgColor1, uBgColor2, t);
                } else if (uBgType == 1) {
                    vec2 coverUv = (uv - 0.5) / max(uBaseScale, vec2(0.001)) + 0.5;
                    vec3 acc = vec3(0.0);
                    float wSum = 0.0;
                    float r = uBlurRadius;
                    acc += texture2D(uTex, clamp(coverUv, 0.002, 0.998)).rgb * 2.0;
                    wSum += 2.0;
                    for (int i = 0; i < 8; i++) {
                        float ang = float(i) * 0.78539816;
                        vec2 dir = vec2(cos(ang), sin(ang));
                        acc += texture2D(uTex, clamp(coverUv + dir * r * 0.55, 0.002, 0.998)).rgb * 1.25;
                        acc += texture2D(uTex, clamp(coverUv + dir * r * 1.15, 0.002, 0.998)).rgb * 0.75;
                        wSum += 2.0;
                    }
                    return (acc / wSum) * 0.82;
                }
                return vec3(0.0);
            }

            void main() {
                vec2 screenUv = vec2(vTexCoord.x, 1.0 - vTexCoord.y);
                vec2 delta = (screenUv - vec2(0.5 + uPan.x, 0.5 + uPan.y)) * uOutSize;

                float rx = delta.x * uCosSin.x + delta.y * uCosSin.y;
                float ry = -delta.x * uCosSin.y + delta.y * uCosSin.x;

                vec2 norm = vec2(rx / max(1.0, uOutSize.x), ry / max(1.0, uOutSize.y));
                vec2 clipTopDownUv = (norm * uFlip) / max(uBaseScale * uZoom, vec2(0.001)) + 0.5;

                bool inside = clipTopDownUv.x >= uCrop.x && clipTopDownUv.x <= uCrop.z &&
                              clipTopDownUv.y >= uCrop.y && clipTopDownUv.y <= uCrop.w;

                if (inside) {
                    vec2 glSampleUv = vec2(clipTopDownUv.x, 1.0 - clipTopDownUv.y);
                    gl_FragColor = texture2D(uTex, glSampleUv);
                } else {
                    gl_FragColor = vec4(sampleBackground(vTexCoord), 1.0);
                }
            }
        """
    }
}
