package com.captionsapp.studio.engine

import android.content.Context
import android.graphics.Color
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BaseGlShaderProgram
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import com.captionsapp.studio.model.HypnoOverlayConfig
import com.captionsapp.studio.model.HypnoOverlayType

// Native 60fps OpenGL ES 2.0 Media3 GlEffect for Hypno Overlays (Spiral, Rings, Vortex, Mandala, Aura).
// Runs directly on the GPU inside Media3 Transformer before captions/focus overlays.
@OptIn(UnstableApi::class)
class HypnoGlEffect(
    private val config: HypnoOverlayConfig
) : GlEffect {

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean {
        return config.type == HypnoOverlayType.NONE || config.opacity <= 0.5f
    }

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram {
        return HypnoGlShaderProgram(useHdr, config)
    }

    private class HypnoGlShaderProgram(
        useHdr: Boolean,
        private val config: HypnoOverlayConfig
    ) : BaseGlShaderProgram(useHdr, /* texturePoolCapacity= */ 1) {

        private val glProgram: GlProgram
        private var frameAspect: Float = 9f / 16f

        init {
            try {
                glProgram = GlProgram(VERTEX_SHADER, FRAGMENT_SHADER)
                glProgram.setBufferAttribute(
                    "aFramePosition",
                    GlUtil.getNormalizedCoordinateBounds(),
                    GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE
                )
                val r = Color.red(config.colorArgb) / 255f
                val g = Color.green(config.colorArgb) / 255f
                val b = Color.blue(config.colorArgb) / 255f
                glProgram.setIntUniform("uType", config.type.shaderId)
                glProgram.setIntUniform("uBlendMode", config.blendMode.shaderId)
                glProgram.setFloatUniform("uOpacity", (config.opacity / 100f).coerceIn(0f, 1f))
                glProgram.setFloatUniform("uSpeed", config.speed.coerceIn(0.2f, 3.0f))
                glProgram.setFloatUniform("uDensity", config.density.toFloat().coerceIn(2f, 12f))
                glProgram.setFloatUniform("uDirection", if (config.reverse) -1f else 1f)
                glProgram.setFloatsUniform("uColor", floatArrayOf(r, g, b))
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e)
            }
        }

        override fun configure(inputWidth: Int, inputHeight: Int): Size {
            frameAspect = if (inputHeight > 0) inputWidth.toFloat() / inputHeight.toFloat() else 1f
            return Size(inputWidth, inputHeight)
        }

        override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
            try {
                glProgram.use()
                glProgram.setSamplerTexIdUniform("uTexSampler", inputTexId, 0)
                glProgram.setFloatUniform("uTime", presentationTimeUs / 1_000_000f)
                glProgram.setFloatUniform("uAspect", frameAspect)
                glProgram.bindAttributesAndUniforms()
                GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e, presentationTimeUs)
            }
        }

        override fun release() {
            super.release()
            try {
                glProgram.delete()
            } catch (e: GlUtil.GlException) {
                throw VideoFrameProcessingException(e)
            }
        }
    }

    companion object {
        private const val VERTEX_SHADER = """
            attribute vec4 aFramePosition;
            varying vec2 vTexSamplingCoord;
            void main() {
                gl_Position = aFramePosition;
                vTexSamplingCoord = vec2(aFramePosition.x * 0.5 + 0.5, aFramePosition.y * 0.5 + 0.5);
            }
        """

        private const val FRAGMENT_SHADER = """
            precision highp float;
            uniform sampler2D uTexSampler;
            uniform float uTime;
            uniform float uAspect;
            uniform int uType;
            uniform int uBlendMode;
            uniform float uOpacity;
            uniform float uSpeed;
            uniform float uDensity;
            uniform float uDirection;
            uniform vec3 uColor;
            varying vec2 vTexSamplingCoord;

            float computePattern(vec2 p, float t, float dens, float dir) {
                float r = length(p);
                float a = atan(p.y, p.x + 0.000001);
                float coreMask = smoothstep(0.015, 0.14, r);
                float edgeSoft = 1.0 - smoothstep(0.65, 1.35, r);

                if (uType == 1) {
                    // Hypno Spiral
                    float wave = sin(a * dens + r * 14.0 - t * 3.4 * dir);
                    float band = smoothstep(0.05, 0.85, wave * 0.5 + 0.5);
                    return band * (0.35 + 0.65 * coreMask);
                } else if (uType == 2) {
                    // Concentric Pulse Rings
                    float freq = 6.0 + dens * 2.2;
                    float wave = sin(r * freq - t * 3.6 * dir);
                    float rings = pow(clamp(wave * 0.5 + 0.5, 0.0, 1.0), 2.4);
                    return rings * (0.4 + 0.6 * edgeSoft);
                } else if (uType == 3) {
                    // Vortex Tunnel
                    float invR = 1.0 / (r + 0.14);
                    float swirl = sin(a * dens + invR * 2.6 - t * 3.2 * dir);
                    float depth = sin(invR * 4.2 - t * 4.0 * dir) * 0.5 + 0.5;
                    float combined = clamp((swirl * 0.5 + 0.5) * 0.65 + depth * 0.45, 0.0, 1.0);
                    return smoothstep(0.22, 0.92, combined) * coreMask;
                } else if (uType == 4) {
                    // Sacred Mandala
                    float p1 = sin(a * dens + t * 0.85 * dir + sin(r * 10.0 - t * 1.8) * 0.9);
                    float p2 = cos(a * dens - t * 0.65 * dir - r * 8.0);
                    float rings = sin(r * (8.0 + dens * 1.4) - t * 2.2) * 0.5 + 0.5;
                    float m = (p1 * p2 * 0.5 + 0.5) * 0.68 + rings * 0.32;
                    return smoothstep(0.32, 0.88, m) * (0.45 + 0.55 * edgeSoft);
                } else if (uType == 6) {
                    // Rainbow Hypno Spiral
                    float wave = sin(a * dens + r * 14.5 - t * 3.6 * dir);
                    float band = smoothstep(0.02, 0.88, wave * 0.5 + 0.5);
                    return band * (0.40 + 0.60 * coreMask);
                } else {
                    // Soft Dreamy Aura
                    float breath = 0.5 + 0.5 * sin(t * 1.6);
                    float glow = exp(-r * (1.85 - 0.35 * breath));
                    float shimmer = 0.5 + 0.5 * sin(a * max(2.0, floor(dens * 0.5)) + t * 1.1 * dir + r * 4.0);
                    return clamp(glow * (0.72 + 0.28 * shimmer), 0.0, 1.0);
                }
            }

            vec3 blendColor(vec3 base, vec3 src, float alpha) {
                vec3 blended;
                if (uBlendMode == 0) {
                    // Screen (Glow)
                    blended = 1.0 - (1.0 - base) * (1.0 - src);
                } else if (uBlendMode == 1) {
                    // Overlay
                    vec3 lo = 2.0 * base * src;
                    vec3 hi = 1.0 - 2.0 * (1.0 - base) * (1.0 - src);
                    blended = mix(lo, hi, step(vec3(0.5), base));
                } else if (uBlendMode == 2) {
                    // Soft Light
                    blended = (1.0 - 2.0 * src) * base * base + 2.0 * src * base;
                } else if (uBlendMode == 3) {
                    // Lighten
                    blended = max(base, src);
                } else {
                    // Normal
                    blended = src;
                }
                return mix(base, blended, alpha);
            }

            void main() {
                vec4 baseSample = texture2D(uTexSampler, vTexSamplingCoord);
                if (uType == 0 || uOpacity <= 0.001) {
                    gl_FragColor = baseSample;
                    return;
                }

                vec2 centered = (vTexSamplingCoord - 0.5) * 2.0;
                if (uAspect >= 1.0) {
                    centered.x *= uAspect;
                } else {
                    centered.y /= max(0.01, uAspect);
                }

                float t = uTime * uSpeed;
                float intensity = computePattern(centered, t, uDensity, uDirection);
                vec3 baseTint = uColor;
                if (uType == 6) {
                    float rH = length(centered);
                    float aH = atan(centered.y, centered.x + 0.000001);
                    float hue = fract((aH / 6.2831853) + rH * 0.42 - t * 0.28 * uDirection);
                    baseTint = 0.5 + 0.5 * cos(6.2831853 * (hue + vec3(0.0, 0.333, 0.667)));
                }
                vec3 tint = mix(baseTint, vec3(1.0), intensity * 0.28);
                float alpha = clamp(intensity * uOpacity, 0.0, 1.0);

                vec3 finalRgb = blendColor(baseSample.rgb, tint, alpha);
                gl_FragColor = vec4(finalRgb, baseSample.a);
            }
        """
    }
}
