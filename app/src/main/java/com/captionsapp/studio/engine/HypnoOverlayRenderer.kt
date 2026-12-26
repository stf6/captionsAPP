package com.captionsapp.studio.engine

import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import com.captionsapp.studio.model.HypnoBlendMode
import com.captionsapp.studio.model.HypnoOverlayConfig
import com.captionsapp.studio.model.HypnoOverlayType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// 60fps Live Preview Hypno Renderer:
// - On Android 13+ (API 33+): uses GPU AGSL RuntimeShader with the EXACT same math as HypnoGlEffect.
// - On Android 8–12 (API 26–32): falls back to clean hardware-accelerated Canvas procedural drawing.
object HypnoOverlayRenderer {

    private var cachedRuntimeShader: Any? = null

    private const val AGSL_HYPNO_SHADER = """
        uniform float2 uResolution;
        uniform float uTime;
        uniform int uType;
        uniform float uOpacity;
        uniform float uSpeed;
        uniform float uDensity;
        uniform float uDirection;
        uniform float3 uColor;

        half4 main(float2 fragCoord) {
            float2 uv = fragCoord / max(uResolution, float2(1.0));
            float2 p = (uv - 0.5) * 2.0;
            float aspect = uResolution.x / max(1.0, uResolution.y);
            if (aspect >= 1.0) {
                p.x *= aspect;
            } else {
                p.y /= max(0.01, aspect);
            }

            float t = uTime * uSpeed;
            float r = length(p);
            float a = atan(p.y, p.x + 0.000001);
            float coreMask = smoothstep(0.015, 0.14, r);
            float edgeSoft = 1.0 - smoothstep(0.65, 1.35, r);
            float intensity = 0.0;

            if (uType == 1) {
                float wave = sin(a * uDensity + r * 14.0 - t * 3.4 * uDirection);
                float band = smoothstep(0.05, 0.85, wave * 0.5 + 0.5);
                intensity = band * (0.35 + 0.65 * coreMask);
            } else if (uType == 2) {
                float freq = 6.0 + uDensity * 2.2;
                float wave = sin(r * freq - t * 3.6 * uDirection);
                float rings = pow(clamp(wave * 0.5 + 0.5, 0.0, 1.0), 2.4);
                intensity = rings * (0.4 + 0.6 * edgeSoft);
            } else if (uType == 3) {
                float invR = 1.0 / (r + 0.14);
                float swirl = sin(a * uDensity + invR * 2.6 - t * 3.2 * uDirection);
                float depth = sin(invR * 4.2 - t * 4.0 * uDirection) * 0.5 + 0.5;
                float combined = clamp((swirl * 0.5 + 0.5) * 0.65 + depth * 0.45, 0.0, 1.0);
                intensity = smoothstep(0.22, 0.92, combined) * coreMask;
            } else if (uType == 4) {
                float p1 = sin(a * uDensity + t * 0.85 * uDirection + sin(r * 10.0 - t * 1.8) * 0.9);
                float p2 = cos(a * uDensity - t * 0.65 * uDirection - r * 8.0);
                float rings = sin(r * (8.0 + uDensity * 1.4) - t * 2.2) * 0.5 + 0.5;
                float m = (p1 * p2 * 0.5 + 0.5) * 0.68 + rings * 0.32;
                intensity = smoothstep(0.32, 0.88, m) * (0.45 + 0.55 * edgeSoft);
            } else if (uType == 6) {
                // Rainbow Hypno Spiral
                float wave = sin(a * uDensity + r * 14.5 - t * 3.6 * uDirection);
                float band = smoothstep(0.02, 0.88, wave * 0.5 + 0.5);
                intensity = band * (0.40 + 0.60 * coreMask);
            } else {
                float breath = 0.5 + 0.5 * sin(t * 1.6);
                float glow = exp(-r * (1.85 - 0.35 * breath));
                float shimmer = 0.5 + 0.5 * sin(a * max(2.0, floor(uDensity * 0.5)) + t * 1.1 * uDirection + r * 4.0);
                intensity = clamp(glow * (0.72 + 0.28 * shimmer), 0.0, 1.0);
            }

            float3 baseTint = uColor;
            if (uType == 6) {
                float hue = fract((a / 6.2831853) + r * 0.42 - t * 0.28 * uDirection);
                baseTint = 0.5 + 0.5 * cos(6.2831853 * (hue + float3(0.0, 0.333, 0.667)));
            }
            float3 tint = mix(baseTint, float3(1.0), intensity * 0.28);
            float alpha = clamp(intensity * uOpacity, 0.0, 1.0);
            return half4(half3(tint * alpha), half(alpha));
        }
    """

    fun drawPreviewHypno(
        canvas: Canvas,
        width: Int,
        height: Int,
        globalTimeSec: Float,
        config: HypnoOverlayConfig
    ) {
        if (config.type == HypnoOverlayType.NONE || config.opacity <= 0.5f) return
        if (width <= 0 || height <= 0) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                val shader = (cachedRuntimeShader as? RuntimeShader)
                    ?: RuntimeShader(AGSL_HYPNO_SHADER).also { cachedRuntimeShader = it }

                shader.setFloatUniform("uResolution", width.toFloat(), height.toFloat())
                shader.setFloatUniform("uTime", globalTimeSec)
                shader.setIntUniform("uType", config.type.shaderId)
                shader.setFloatUniform("uOpacity", (config.opacity / 100f).coerceIn(0f, 1f))
                shader.setFloatUniform("uSpeed", config.speed.coerceIn(0.2f, 3.0f))
                shader.setFloatUniform("uDensity", config.density.toFloat().coerceIn(2f, 12f))
                shader.setFloatUniform("uDirection", if (config.reverse) -1f else 1f)
                shader.setFloatUniform(
                    "uColor",
                    Color.red(config.colorArgb) / 255f,
                    Color.green(config.colorArgb) / 255f,
                    Color.blue(config.colorArgb) / 255f
                )

                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.shader = shader
                    this.blendMode = mapBlendMode(config.blendMode)
                }
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
                return
            } catch (_: Throwable) {
                // Fall back to Canvas vector renderer below if shader fails
            }
        }

        drawCanvasFallback(canvas, width.toFloat(), height.toFloat(), globalTimeSec, config)
    }

    private fun mapBlendMode(mode: HypnoBlendMode): BlendMode {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            when (mode) {
                HypnoBlendMode.SCREEN -> BlendMode.SCREEN
                HypnoBlendMode.OVERLAY -> BlendMode.OVERLAY
                HypnoBlendMode.SOFT_LIGHT -> BlendMode.SOFT_LIGHT
                HypnoBlendMode.LIGHTEN -> BlendMode.LIGHTEN
                HypnoBlendMode.NORMAL -> BlendMode.SRC_OVER
            }
        } else {
            BlendMode.SRC_OVER
        }
    }

    private fun drawCanvasFallback(
        canvas: Canvas,
        w: Float,
        h: Float,
        timeSec: Float,
        config: HypnoOverlayConfig
    ) {
        val cx = w / 2f
        val cy = h / 2f
        val maxR = kotlin.math.hypot(cx.toDouble(), cy.toDouble()).toFloat()
        val alpha = ((config.opacity / 100f) * 210f).roundToInt().coerceIn(0, 255)
        val r = Color.red(config.colorArgb)
        val g = Color.green(config.colorArgb)
        val b = Color.blue(config.colorArgb)
        val dir = if (config.reverse) -1f else 1f
        val t = timeSec * config.speed

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(alpha, r, g, b)
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                blendMode = mapBlendMode(config.blendMode)
            }
        }

        canvas.save()
        canvas.translate(cx, cy)

        when (config.type) {
            HypnoOverlayType.SPIRAL, HypnoOverlayType.VORTEX, HypnoOverlayType.RAINBOW_SPIRAL -> {
                val arms = max(2, config.density)
                paint.strokeWidth = max(4f, min(w, h) * 0.025f)
                val spin = t * 2.2f * dir
                for (arm in 0 until arms) {
                    val baseAngle = (arm.toFloat() / arms) * (2.0 * PI).toFloat() + spin
                    val path = Path()
                    val steps = 48
                    for (s in 0..steps) {
                        val frac = s.toFloat() / steps
                        val rad = frac * maxR
                        val ang = baseAngle + frac * 7.5f
                        val x = rad * cos(ang)
                        val y = rad * sin(ang)
                        if (s == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    if (config.type == HypnoOverlayType.RAINBOW_SPIRAL) {
                        val hue = ((arm.toFloat() / arms) * 360f + t * 85f) % 360f
                        val c = Color.HSVToColor(alpha, floatArrayOf((hue + 360f) % 360f, 0.92f, 1.0f))
                        paint.color = c
                    }
                    canvas.drawPath(path, paint)
                }
            }

            HypnoOverlayType.RINGS -> {
                val count = max(3, config.density)
                paint.strokeWidth = max(3f, min(w, h) * 0.02f)
                val phase = ((t * 0.65f * dir) % 1f + 1f) % 1f
                for (i in 0 until count) {
                    val frac = ((i.toFloat() / count) + phase) % 1f
                    canvas.drawCircle(0f, 0f, frac * maxR, paint)
                }
            }

            HypnoOverlayType.MANDALA -> {
                val petals = max(4, config.density)
                paint.strokeWidth = max(3f, min(w, h) * 0.012f)
                val spin = t * 0.7f * dir
                for (i in 0 until petals) {
                    val a = (i.toFloat() / petals) * (2.0 * PI).toFloat() + spin
                    val px = maxR * 0.34f * cos(a)
                    val py = maxR * 0.34f * sin(a)
                    canvas.drawCircle(px, py, maxR * 0.32f, paint)
                }
            }

            HypnoOverlayType.AURA -> {
                val breath = 0.85f + 0.15f * sin(t * 1.6f)
                val auraR = maxR * 0.78f * breath
                paint.style = Paint.Style.FILL
                paint.shader = RadialGradient(
                    0f,
                    0f,
                    auraR,
                    intArrayOf(
                        Color.argb(alpha, r, g, b),
                        Color.argb((alpha * 0.35f).roundToInt(), r, g, b),
                        Color.argb(0, r, g, b)
                    ),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(0f, 0f, auraR, paint)
            }

            HypnoOverlayType.NONE -> Unit
        }

        canvas.restore()
    }
}
