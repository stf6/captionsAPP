package com.captionsapp.studio.engine

import android.content.Context
import com.captionsapp.studio.model.AmbientPreset
import com.captionsapp.studio.model.BodyVfxType
import com.captionsapp.studio.model.DepthMaskConfig
import com.captionsapp.studio.model.COLOR_PINK_ARGB
import com.captionsapp.studio.model.COLOR_WHITE_ARGB
import com.captionsapp.studio.model.CanvasBackgroundConfig
import com.captionsapp.studio.model.CanvasBackgroundType
import com.captionsapp.studio.model.CaptionStyle
import com.captionsapp.studio.model.FocusMode
import com.captionsapp.studio.model.FocusPointConfig
import com.captionsapp.studio.model.HypnoBlendMode
import com.captionsapp.studio.model.HypnoOverlayConfig
import com.captionsapp.studio.model.HypnoOverlayType
import com.captionsapp.studio.model.SplitMode
import com.captionsapp.studio.model.StylePreset
import com.captionsapp.studio.model.TextAnimationType
import com.captionsapp.studio.model.TextCaseMode
import com.captionsapp.studio.model.TextDesignStyle
import com.captionsapp.studio.model.TextGradientTheme
import com.captionsapp.studio.model.TransitionType
import com.captionsapp.studio.model.WatermarkAnimation
import com.captionsapp.studio.model.WatermarkBlendMode
import com.captionsapp.studio.model.WatermarkItem
import org.json.JSONArray
import org.json.JSONObject

object PresetStore {
    private const val PREFS_NAME = "captionsapp_style_presets_v1"
    private const val KEY_USER_PRESETS = "user_presets_json"
    private const val KEY_LAST_STYLE = "last_style_json"
    private const val KEY_LAST_ACTIVE_PRESET_ID = "last_active_preset_id"
    private const val KEY_APP_ACCENT_ARGB = "app_accent_argb"

    data class RestoredLastStyle(
        val snapshot: StylePreset,
        val activePresetId: String?
    )

    fun loadAppAccentArgb(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getInt(KEY_APP_ACCENT_ARGB, COLOR_PINK_ARGB)
    }

    fun saveAppAccentArgb(context: Context, argb: Int) {
        try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putInt(KEY_APP_ACCENT_ARGB, argb)
                .apply()
        } catch (_: Throwable) {
        }
    }

    fun loadUserPresets(context: Context): List<StylePreset> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_USER_PRESETS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val result = mutableListOf<StylePreset>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                fromJson(obj, isBuiltIn = false)?.let { result.add(it) }
            }
            result
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun saveUserPresets(context: Context, presets: List<StylePreset>) {
        try {
            val arr = JSONArray()
            presets.filter { !it.isBuiltIn }.forEach { preset ->
                arr.put(toJson(preset))
            }
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_USER_PRESETS, arr.toString())
                .apply()
        } catch (_: Throwable) {
        }
    }

    fun loadLastStyle(context: Context): RestoredLastStyle? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_LAST_STYLE, null) ?: return null
        val activeId = prefs.getString(KEY_LAST_ACTIVE_PRESET_ID, null)
        return try {
            val snap = fromJson(JSONObject(raw), isBuiltIn = false) ?: return null
            RestoredLastStyle(snap, activeId)
        } catch (_: Throwable) {
            null
        }
    }

    fun saveLastStyle(context: Context, snapshot: StylePreset, activePresetId: String?) {
        try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LAST_STYLE, toJson(snapshot).toString())
                .putString(KEY_LAST_ACTIVE_PRESET_ID, activePresetId)
                .apply()
        } catch (_: Throwable) {
        }
    }

    private inline fun <reified T : Enum<T>> safeEnum(name: String?, fallback: T): T {
        if (name.isNullOrBlank()) return fallback
        return enumValues<T>().firstOrNull { it.name == name } ?: fallback
    }

    private fun toJson(p: StylePreset): JSONObject {
        val styleObj = JSONObject().apply {
            put("fontId", p.style.fontId)
            put("isBold", p.style.isBold)
            put("isItalic", p.style.isItalic)
            put("fontSizePx", p.style.fontSizePx.toDouble())
            put("posXPercent", p.style.posXPercent.toDouble())
            put("posYPercent", p.style.posYPercent.toDouble())
            put("maxWidthPercent", p.style.maxWidthPercent.toDouble())
            put("rotationDeg", p.style.rotationDeg.toDouble())
            put("shadowStrength", p.style.shadowStrength.toDouble())
            put("letterSpacingEm", p.style.letterSpacingEm.toDouble())
            put("popAnim", p.style.popAnim)
            put("dimBackground", p.style.dimBackground)
            put("designStyle", p.style.designStyle.name)
            put("animationType", p.style.animationType.name)
            put("designIntensity", p.style.designIntensity.toDouble())
            put("gradientTheme", p.style.gradientTheme.name)
        }

        val focusObj = JSONObject().apply {
            put("enabled", p.focus.enabled)
            put("mode", p.focus.mode.name)
            put("emoji", p.focus.emoji)
            put("sizePx", p.focus.sizePx.toDouble())
            put("captionGapPx", p.focus.captionGapPx.toDouble())
            put("pulse", p.focus.pulse)
            put("glow", p.focus.glow)
            put("glowColorArgb", p.focus.glowColorArgb)
        }

        val hypnoObj = JSONObject().apply {
            put("type", p.hypno.type.name)
            put("blendMode", p.hypno.blendMode.name)
            put("opacity", p.hypno.opacity.toDouble())
            put("speed", p.hypno.speed.toDouble())
            put("density", p.hypno.density)
            put("colorArgb", p.hypno.colorArgb)
            put("reverse", p.hypno.reverse)
        }

        val depthObj = JSONObject().apply {
            put("enabled", p.depth.enabled)
            put("textBehindPerson", p.depth.textBehindPerson)
            put("hypnoBehindPerson", p.depth.hypnoBehindPerson)
            put("bodyVfx", p.depth.bodyVfx.name)
            put("vfxOpacity", p.depth.vfxOpacity.toDouble())
            put("vfxSpeed", p.depth.vfxSpeed.toDouble())
            put("vfxColorArgb", p.depth.vfxColorArgb)
            put("maskThreshold", p.depth.maskThreshold.toDouble())
            put("edgeSoftness", p.depth.edgeSoftness.toDouble())
        }

        return JSONObject().apply {
            put("id", p.id)
            put("name", p.name)
            put("accentColorArgb", p.accentColorArgb)
            put("splitMode", p.splitMode.name)
            put("wordsPerClip", p.wordsPerClip)
            put("textCase", p.textCase.name)
            put("style", styleObj)
            put("focus", focusObj)
            put("hypno", hypnoObj)
            put("depth", depthObj)
            put("transitionType", p.transitionType.name)
            put("transitionDurationMs", p.transitionDurationMs)
            put("ambientPreset", p.ambientPreset.name)
            put("ambientVolume", p.ambientVolume.toDouble())
            put("ambientFadeEdges", p.ambientFadeEdges)
            put("canvasBackground", JSONObject().apply {
                put("type", p.canvasBackground.type.name)
                put("colorArgb", p.canvasBackground.colorArgb)
                put("gradientEndArgb", p.canvasBackground.gradientEndArgb)
                put("blurStrength", p.canvasBackground.blurStrength.toDouble())
            })
            put("watermarks", JSONArray().apply {
                p.watermarks.forEach { wm ->
                    put(JSONObject().apply {
                        put("id", wm.id)
                        put("text", wm.text)
                        put("posXPercent", wm.posXPercent.toDouble())
                        put("posYPercent", wm.posYPercent.toDouble())
                        put("fontSizePx", wm.fontSizePx.toDouble())
                        put("opacity", wm.opacity.toDouble())
                        put("rotationDeg", wm.rotationDeg.toDouble())
                        put("colorArgb", wm.colorArgb)
                        put("designStyle", wm.designStyle.name)
                        put("animation", wm.animation.name)
                        put("blendMode", wm.blendMode.name)
                        put("enabled", wm.enabled)
                    })
                }
            })
        }
    }

    private fun fromJson(obj: JSONObject, isBuiltIn: Boolean): StylePreset? {
        val id = obj.optString("id", "").ifBlank { return null }
        val name = obj.optString("name", "").ifBlank { "Saved Look" }

        val s = obj.optJSONObject("style")
        val captionStyle = if (s != null) {
            val legacyPop = s.optBoolean("popAnim", false)
            val animFallback = if (legacyPop) TextAnimationType.POP else TextAnimationType.NONE
            CaptionStyle(
                fontId = s.optString("fontId", "libre_baskerville"),
                isBold = s.optBoolean("isBold", false),
                isItalic = s.optBoolean("isItalic", false),
                fontSizePx = s.optDouble("fontSizePx", 128.0).toFloat().coerceIn(48f, 240f),
                posXPercent = s.optDouble("posXPercent", 50.0).toFloat().coerceIn(10f, 90f),
                posYPercent = s.optDouble("posYPercent", 50.0).toFloat().coerceIn(10f, 90f),
                maxWidthPercent = s.optDouble("maxWidthPercent", 84.0).toFloat().coerceIn(25f, 94f),
                rotationDeg = s.optDouble("rotationDeg", 0.0).toFloat().coerceIn(-180f, 180f),
                shadowStrength = s.optDouble("shadowStrength", 35.0).toFloat().coerceIn(0f, 100f),
                letterSpacingEm = s.optDouble("letterSpacingEm", -0.01).toFloat().coerceIn(-0.08f, 0.25f),
                popAnim = legacyPop,
                dimBackground = s.optBoolean("dimBackground", false),
                designStyle = safeEnum(s.optString("designStyle"), TextDesignStyle.CLEAN),
                animationType = safeEnum(s.optString("animationType"), animFallback),
                designIntensity = s.optDouble("designIntensity", 65.0).toFloat().coerceIn(15f, 100f),
                gradientTheme = safeEnum(s.optString("gradientTheme"), TextGradientTheme.PINK_LAVENDER)
            )
        } else CaptionStyle()

        val f = obj.optJSONObject("focus")
        val focusConfig = if (f != null) {
            FocusPointConfig(
                enabled = f.optBoolean("enabled", false),
                mode = safeEnum(f.optString("mode"), FocusMode.EMOJI),
                emoji = f.optString("emoji", "\uD83C\uDF00").ifBlank { "\uD83C\uDF00" },
                sizePx = f.optDouble("sizePx", 132.0).toFloat().coerceIn(48f, 240f),
                captionGapPx = f.optDouble("captionGapPx", 54.0).toFloat().coerceIn(12f, 200f),
                pulse = f.optBoolean("pulse", true),
                glow = f.optBoolean("glow", true),
                glowColorArgb = f.optInt("glowColorArgb", COLOR_PINK_ARGB)
            )
        } else FocusPointConfig()

        val h = obj.optJSONObject("hypno")
        val hypnoConfig = if (h != null) {
            HypnoOverlayConfig(
                type = safeEnum(h.optString("type"), HypnoOverlayType.NONE),
                blendMode = safeEnum(h.optString("blendMode"), HypnoBlendMode.SCREEN),
                opacity = h.optDouble("opacity", 36.0).toFloat().coerceIn(0f, 100f),
                speed = h.optDouble("speed", 1.0).toFloat().coerceIn(0.2f, 3.0f),
                density = h.optInt("density", 6).coerceIn(2, 12),
                colorArgb = h.optInt("colorArgb", COLOR_PINK_ARGB),
                reverse = h.optBoolean("reverse", false)
            )
        } else HypnoOverlayConfig()

        val d = obj.optJSONObject("depth")
        val depthConfig = if (d != null) {
            DepthMaskConfig(
                enabled = d.optBoolean("enabled", false),
                textBehindPerson = d.optBoolean("textBehindPerson", false),
                hypnoBehindPerson = d.optBoolean("hypnoBehindPerson", false),
                bodyVfx = safeEnum(d.optString("bodyVfx"), BodyVfxType.NONE),
                vfxOpacity = d.optDouble("vfxOpacity", 86.0).toFloat().coerceIn(0f, 100f),
                vfxSpeed = d.optDouble("vfxSpeed", 1.0).toFloat().coerceIn(0.2f, 3.0f),
                vfxColorArgb = d.optInt("vfxColorArgb", 0xFFFF4FD8.toInt()),
                maskThreshold = d.optDouble("maskThreshold", 0.52).toFloat().coerceIn(0.20f, 0.85f),
                edgeSoftness = d.optDouble("edgeSoftness", 0.14).toFloat().coerceIn(0.04f, 0.30f)
            )
        } else DepthMaskConfig()

        val rawAmbient = safeEnum(obj.optString("ambientPreset"), AmbientPreset.NONE)
        val safeAmbient = if (rawAmbient == AmbientPreset.CUSTOM) AmbientPreset.NONE else rawAmbient

        return StylePreset(
            id = id,
            name = name,
            isBuiltIn = isBuiltIn,
            accentColorArgb = obj.optInt("accentColorArgb", COLOR_PINK_ARGB),
            splitMode = safeEnum(obj.optString("splitMode"), SplitMode.ONE),
            wordsPerClip = obj.optInt("wordsPerClip", safeEnum(obj.optString("splitMode"), SplitMode.ONE).wordsPerClip.coerceAtLeast(1)).coerceIn(1, 12),
            textCase = safeEnum(obj.optString("textCase"), TextCaseMode.AS_IS),
            style = captionStyle,
            focus = focusConfig,
            hypno = hypnoConfig,
            depth = depthConfig,
            transitionType = safeEnum(obj.optString("transitionType"), TransitionType.NONE),
            transitionDurationMs = obj.optLong("transitionDurationMs", 180L).coerceIn(60L, 600L),
            ambientPreset = safeAmbient,
            ambientVolume = obj.optDouble("ambientVolume", 45.0).toFloat().coerceIn(5f, 100f),
            ambientFadeEdges = obj.optBoolean("ambientFadeEdges", true),
            canvasBackground = obj.optJSONObject("canvasBackground")?.let { cb ->
                CanvasBackgroundConfig(
                    type = safeEnum(cb.optString("type"), CanvasBackgroundType.BLACK),
                    colorArgb = cb.optInt("colorArgb", 0xFF14111C.toInt()),
                    gradientEndArgb = cb.optInt("gradientEndArgb", 0xFF2B133A.toInt()),
                    blurStrength = cb.optDouble("blurStrength", 65.0).toFloat().coerceIn(10f, 100f)
                )
            } ?: CanvasBackgroundConfig(),
            watermarks = buildList {
                val arr = obj.optJSONArray("watermarks")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val w = arr.optJSONObject(i) ?: continue
                        add(
                            WatermarkItem(
                                id = w.optString("id", java.util.UUID.randomUUID().toString()),
                                text = w.optString("text", "@captionsapp"),
                                posXPercent = w.optDouble("posXPercent", 50.0).toFloat().coerceIn(5f, 95f),
                                posYPercent = w.optDouble("posYPercent", 14.0).toFloat().coerceIn(5f, 95f),
                                fontSizePx = w.optDouble("fontSizePx", 58.0).toFloat().coerceIn(24f, 180f),
                                opacity = w.optDouble("opacity", 58.0).toFloat().coerceIn(10f, 100f),
                                rotationDeg = w.optDouble("rotationDeg", 0.0).toFloat().coerceIn(-180f, 180f),
                                colorArgb = w.optInt("colorArgb", COLOR_WHITE_ARGB),
                                designStyle = safeEnum(w.optString("designStyle"), TextDesignStyle.CLEAN),
                                animation = safeEnum(w.optString("animation"), WatermarkAnimation.NONE),
                                blendMode = safeEnum(w.optString("blendMode"), WatermarkBlendMode.SCREEN),
                                enabled = w.optBoolean("enabled", true)
                            )
                        )
                    }
                }
            }
        )
    }
}
