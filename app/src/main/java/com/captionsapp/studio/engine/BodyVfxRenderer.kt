package com.captionsapp.studio.engine

import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import com.captionsapp.studio.model.BodyVfxType
import com.captionsapp.studio.model.DepthMaskConfig
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// 60fps Behind-Subject & Silhouette Body VFX Renderer for Live Preview.
// - Android 13+ (API 33+): GPU AGSL RuntimeShader matching DepthCompositeGlEffect line-for-line!
// - Android 8–12 (API 26–32): Hardware-accelerated Canvas procedural fallback.
object BodyVfxRenderer {

    private var cachedAgslShader: Any? = null

    private const val AGSL_BODY_VFX_SHADER = """
        uniform float2 uResolution;
        uniform float uTime;
        uniform int uVfxType;
        uniform float uOpacity;
        uniform float uSpeed;
        uniform float3 uColor;

        float sdHeart(float2 q) {
            q.x = abs(q.x);
            if (q.y + q.x > 1.0) {
                float2 d = q - float2(0.25, 0.75);
                return sqrt(dot(d, d)) - 0.35355339;
            }
            float2 d1 = q - float2(0.0, 1.0);
            float2 d2 = q - 0.5 * max(q.x + q.y, 0.0);
            return sqrt(min(dot(d1, d1), dot(d2, d2))) * sign(q.x - q.y);
        }

        half4 main(float2 fragCoord) {
            float2 uv = fragCoord / max(uResolution, float2(1.0));
            float aspect = uResolution.x / max(1.0, uResolution.y);
            float2 p = (uv - 0.5) * 2.0;
            if (aspect >= 1.0) {
                p.x *= aspect;
            } else {
                p.y /= max(0.01, aspect);
            }

            float t = uTime * uSpeed;
            float glow = 0.0;
            float core = 0.0;

            if (uVfxType == 1) {
                // Neon Lightning Heart (crackling electric plasma heart behind subject)
                float beat = 1.0 + 0.036 * sin(t * 3.8) + 0.014 * sin(t * 7.6);
                float2 hq = float2(p.x, -p.y) / (1.36 * beat) + float2(0.0, 0.50);
                float ang = atan(hq.y - 0.55, p.x + 0.0001);

                float n1 = sin(ang * 11.0 + t * 5.2) * cos(ang * 7.0 - t * 3.8);
                float n2 = sin(ang * 23.0 - t * 8.4 + p.y * 8.5) * 0.52;
                float n3 = sin(ang * 39.0 + t * 13.0 + p.x * 13.0) * 0.28;
                float jitter = (n1 * 0.56 + n2 * 0.44 + n3 * 0.34) * 0.052;

                float baseD = sdHeart(hq);
                float dMain = abs(baseD + jitter);
                float dArc2 = abs(sdHeart(hq * 1.035 - float2(0.0, 0.018)) - jitter * 1.2 + 0.02 * sin(ang * 17.0 - t * 9.5));

                float sparkWave = pow(clamp(0.5 + 0.5 * sin(ang * 19.0 + t * 7.0) * cos(ang * 29.0 - t * 11.0), 0.0, 1.0), 5.0);
                core = exp(-dMain * 54.0) + 0.65 * exp(-dArc2 * 64.0) + sparkWave * exp(-dMain * 16.0) * 0.9;
                glow = exp(-dMain * 13.5) * 0.95 + exp(-dArc2 * 18.0) * 0.48 + exp(-abs(baseD) * 4.8) * 0.52;
            } else if (uVfxType == 3) {
                // Radial Energy Pulse (horizontal flare + shockwave rings + sunburst rays)
                float r = length(p);
                float ang = atan(p.y, p.x + 0.0001);
                float beam = exp(-abs(p.y) * 16.0) * (0.65 + 0.35 * sin(p.x * 5.0 - t * 4.2));
                float ringPhase = fract(r * 1.35 - t * 0.65);
                float shock = exp(-abs(ringPhase - 0.5) * 20.0) * exp(-r * 0.7);
                float rays = pow(clamp(0.5 + 0.5 * sin(ang * 12.0 + t * 1.8), 0.0, 1.0), 4.0) * exp(-r * 1.25);
                core = exp(-abs(p.y) * 58.0) * exp(-abs(p.x) * 0.55) + shock * 0.6;
                glow = beam * 0.85 + shock * 0.9 + rays * 0.72 + exp(-r * 2.2) * 0.55;
            } else if (uVfxType == 4) {
                // Angel Glow Wings (symmetric luminous feathered light wings)
                float flap = sin(t * 2.4) * 0.08;
                float2 wp = float2(abs(p.x), -p.y + 0.06);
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
            } else if (uVfxType == 5) {
                // Floating Heart Sparks (soft heart halo + rising pulsing mini-hearts)
                float2 hq = float2(p.x, -p.y) / 1.42 + float2(0.0, 0.52);
                float dHalo = abs(sdHeart(hq));
                glow = exp(-dHalo * 7.0) * (0.45 + 0.15 * sin(t * 2.8));
                core = exp(-dHalo * 28.0) * 0.4;
                for (int i = 0; i < 6; i++) {
                    float fi = float(i);
                    float phase = fract(t * (0.24 + fi * 0.03) + fi * 0.19);
                    float hx = sin(fi * 2.3 + t * 0.8) * 0.68;
                    float hy = -1.1 + phase * 2.35;
                    float2 mq = float2(p.x - hx, -p.y - hy) / 0.24 + float2(0.0, 0.52);
                    float md = sdHeart(mq);
                    float fade = sin(phase * 3.14159);
                    float fill = (1.0 - smoothstep(-0.04, 0.08, md)) * fade;
                    float edge = exp(-abs(md) * 18.0) * fade;
                    core += fill * 0.72;
                    glow += (fill * 0.55 + edge * 0.75);
                }
            }

            float intensity = clamp(glow, 0.0, 1.25);
            float whiteMix = clamp(core * 0.88, 0.0, 1.0);
            float3 rgb = mix(uColor, float3(1.0, 0.96, 1.0), whiteMix);
            float alpha = clamp((intensity * 0.78 + whiteMix * 0.55) * uOpacity, 0.0, 1.0);
            return half4(half3(rgb * alpha), half(alpha));
        }
    """

    fun drawBehindSubjectVfx(
        canvas: Canvas,
        width: Int,
        height: Int,
        globalTimeSec: Float,
        config: DepthMaskConfig
    ) {
        if (!config.enabled || config.bodyVfx == BodyVfxType.NONE || config.bodyVfx == BodyVfxType.BODY_OUTLINE) return
        if (config.vfxOpacity <= 0.5f || width <= 0 || height <= 0) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                val shader = (cachedAgslShader as? RuntimeShader)
                    ?: RuntimeShader(AGSL_BODY_VFX_SHADER).also { cachedAgslShader = it }

                shader.setFloatUniform("uResolution", width.toFloat(), height.toFloat())
                shader.setFloatUniform("uTime", globalTimeSec)
                shader.setIntUniform("uVfxType", config.bodyVfx.shaderId)
                shader.setFloatUniform("uOpacity", (config.vfxOpacity / 100f).coerceIn(0f, 1f))
                shader.setFloatUniform("uSpeed", config.vfxSpeed.coerceIn(0.2f, 3.0f))
                shader.setFloatUniform(
                    "uColor",
                    Color.red(config.vfxColorArgb) / 255f,
                    Color.green(config.vfxColorArgb) / 255f,
                    Color.blue(config.vfxColorArgb) / 255f
                )

                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.shader = shader
                    this.blendMode = BlendMode.SCREEN
                }
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
                return
            } catch (_: Throwable) {
            }
        }

        drawCanvasFallback(canvas, width.toFloat(), height.toFloat(), globalTimeSec, config)
    }

    fun drawSilhouetteEdgePreview(
        canvas: Canvas,
        width: Float,
        height: Float,
        edgeBitmap: Bitmap?,
        globalTimeSec: Float,
        config: DepthMaskConfig
    ) {
        if (edgeBitmap == null || edgeBitmap.isRecycled) return
        val pulse = 0.78f + 0.22f * sin(globalTimeSec * 4.5f * config.vfxSpeed)
        val alpha = ((config.vfxOpacity / 100f) * pulse * 255f).roundToInt().coerceIn(0, 255)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            this.alpha = alpha
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                this.blendMode = BlendMode.SCREEN
            }
        }
        canvas.drawBitmap(edgeBitmap, null, RectF(0f, 0f, width, height), paint)
    }

    private fun drawCanvasFallback(
        canvas: Canvas,
        w: Float,
        h: Float,
        timeSec: Float,
        config: DepthMaskConfig
    ) {
        val cx = w / 2f
        val cy = h / 2f
        val minDim = min(w, h)
        val t = timeSec * config.vfxSpeed
        val alphaBase = ((config.vfxOpacity / 100f) * 235f).roundToInt().coerceIn(0, 255)
        val r = Color.red(config.vfxColorArgb)
        val g = Color.green(config.vfxColorArgb)
        val b = Color.blue(config.vfxColorArgb)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                blendMode = BlendMode.SCREEN
            }
        }

        when (config.bodyVfx) {
            BodyVfxType.NEON_HEART, BodyVfxType.HEART_AURA -> {
                val beat = 1f + 0.04f * sin(t * 3.8f)
                val size = minDim * 0.42f * beat
                val path = Path()
                val steps = 72
                for (i in 0..steps) {
                    val ang = (i.toFloat() / steps) * (2.0 * PI).toFloat()
                    val jitter = if (config.bodyVfx == BodyVfxType.NEON_HEART) {
                        1f + 0.045f * sin(ang * 13f + t * 6f) * cos(ang * 7f - t * 4f)
                    } else 1f
                    val hx = 16f * sin(ang) * sin(ang) * sin(ang)
                    val hy = -(13f * cos(ang) - 5f * cos(2f * ang) - 2f * cos(3f * ang) - cos(4f * ang))
                    val px = cx + (hx / 16f) * size * jitter
                    val py = cy + (hy / 16f) * size * jitter
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()

                paint.style = Paint.Style.STROKE
                paint.strokeJoin = Paint.Join.ROUND
                paint.strokeWidth = max(12f, minDim * 0.045f)
                paint.color = Color.argb((alphaBase * 0.35f).roundToInt(), r, g, b)
                canvas.drawPath(path, paint)

                paint.strokeWidth = max(6f, minDim * 0.02f)
                paint.color = Color.argb((alphaBase * 0.82f).roundToInt(), r, g, b)
                canvas.drawPath(path, paint)

                paint.strokeWidth = max(2.5f, minDim * 0.008f)
                paint.color = Color.argb(alphaBase, 255, 245, 255)
                canvas.drawPath(path, paint)
            }

            BodyVfxType.RADIAL_ENERGY -> {
                val rad = minDim * 0.68f
                paint.style = Paint.Style.FILL
                paint.shader = RadialGradient(
                    cx, cy, rad,
                    intArrayOf(
                        Color.argb(alphaBase, 255, 255, 255),
                        Color.argb((alphaBase * 0.7f).roundToInt(), r, g, b),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0.05f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, cy - minDim * 0.08f, w, cy + minDim * 0.08f, paint)
                paint.shader = null
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = max(3f, minDim * 0.012f)
                paint.color = Color.argb((alphaBase * 0.75f).roundToInt(), r, g, b)
                val ringFrac = ((t * 0.65f) % 1f + 1f) % 1f
                canvas.drawCircle(cx, cy, ringFrac * minDim * 0.6f, paint)
            }

            BodyVfxType.GLOW_WINGS -> {
                paint.style = Paint.Style.STROKE
                paint.strokeCap = Paint.Cap.ROUND
                val flap = sin(t * 2.4f) * minDim * 0.04f
                for (side in listOf(-1f, 1f)) {
                    for (plume in 0..3) {
                        val p = Path().apply {
                            moveTo(cx + side * minDim * 0.1f, cy + plume * minDim * 0.06f)
                            quadTo(
                                cx + side * minDim * 0.36f,
                                cy - minDim * 0.22f + plume * minDim * 0.09f + flap,
                                cx + side * minDim * (0.48f - plume * 0.04f),
                                cy - minDim * 0.06f + plume * minDim * 0.11f + flap
                            )
                        }
                        paint.strokeWidth = max(8f, minDim * 0.03f)
                        paint.color = Color.argb((alphaBase * 0.45f).roundToInt(), r, g, b)
                        canvas.drawPath(p, paint)
                        paint.strokeWidth = max(3f, minDim * 0.01f)
                        paint.color = Color.argb((alphaBase * 0.9f).roundToInt(), 255, 250, 255)
                        canvas.drawPath(p, paint)
                    }
                }
            }

            BodyVfxType.NONE, BodyVfxType.BODY_OUTLINE -> Unit
        }
    }
}
