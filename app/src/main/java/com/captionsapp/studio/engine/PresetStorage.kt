package com.captionsapp.studio.engine

import android.content.Context
import com.captionsapp.studio.model.AmbientPreset
import com.captionsapp.studio.model.COLOR_PINK_ARGB
import com.captionsapp.studio.model.CaptionStyle
import com.captionsapp.studio.model.FocusMode
import com.captionsapp.studio.model.FocusPointConfig
import com.captionsapp.studio.model.HypnoBlendMode
import com.captionsapp.studio.model.HypnoOverlayConfig
import com.captionsapp.studio.model.HypnoOverlayType
import com.captionsapp.studio.model.SplitMode
import com.captionsapp.studio.model.StylePreset
import com.captionsapp.studio.model.TextCaseMode
import com.captionsapp.studio.model.TransitionType
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

// Lightweight offline JSON persistence for user-saved 1-tap Style Presets.
object PresetStorage {

    private const val FILE_NAME = "custom_style_presets_v1.json"

    fun loadCustomPresets(context: Context): List<StylePreset> {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.exists()) return emptyList()
        return try {
            val raw = file.readText()
            val arr = JSONArray(raw)
            val result = mutableListOf<StylePreset>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                parsePreset(obj)?.let { result.add(it) }
            }
            result
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun saveCustomPresets(context: Context, customPresets: List<StylePreset>) {
        try {
            val arr = JSONArray()
            customPresets.filter { !it.isBuiltIn }.forEach { preset ->
                arr.put(serializePreset(preset))
            }
            val file = File(context.filesDir, FILE_NAME)
            file.writeText(arr.toString(2))
        } catch (_: Throwable) {
        }
    }

    private fun serializePreset(p: StylePreset): JSONObject {
        return JSONObject().apply {
            put("id", p.id)
            put("name", p.name)
            put("accentColorArgb", p.accentColorArgb)
            put("splitMode", p.splitMode.name)
            put("textCase", p.textCase.name)
            put("transitionType", p.transitionType.name)
            put("transitionDurationMs", p.transitionDurationMs)
            put("ambientPreset", p.ambientPreset.name)
            put("ambientVolume", p.ambientVolume.toDouble())
            put("ambientFadeEdges", p.ambientFadeEdges)

            put("style", JSONObject().apply {
                put("fontId", p.style.fontId)
                put("isBold", p.style.isBold)
                put("isItalic", p.style.isItalic)
                put("fontSizePx", p.style.fontSizePx.toDouble())
                put("posYPercent", p.style.posYPercent.toDouble())
                put("shadowStrength", p.style.shadowStrength.toDouble())
                put("letterSpacingEm", p.style.letterSpacingEm.toDouble())
                put("popAnim", p.style.popAnim)
                put("dimBackground", p.style.dimBackground)
            })

            put("focus", JSONObject().apply {
                put("enabled", p.focus.enabled)
                put("mode", p.focus.mode.name)
                put("emoji", p.focus.emoji)
                put("sizePx", p.focus.sizePx.toDouble())
                put("captionGapPx", p.focus.captionGapPx.toDouble())
                put("pulse", p.focus.pulse)
                put("glow", p.focus.glow)
                put("glowColorArgb", p.focus.glowColorArgb)
            })

            put("hypno", JSONObject().apply {
                put("type", p.hypno.type.name)
                put("blendMode", p.hypno.blendMode.name)
                put("opacity", p.hypno.opacity.toDouble())
                put("speed", p.hypno.speed.toDouble())
                put("density", p.hypno.density)
                put("colorArgb", p.hypno.colorArgb)
                put("reverse", p.hypno.reverse)
            })
        }
    }

    private fun parsePreset(o: JSONObject): StylePreset? {
        val id = o.optString("id").takeIf { it.isNotBlank() } ?: return null
        val name = o.optString("name").takeIf { it.isNotBlank() } ?: return null

        val styleObj = o.optJSONObject("style")
        val focusObj = o.optJSONObject("focus")
        val hypnoObj = o.optJSONObject("hypno")

        val style = if (styleObj != null) {
            CaptionStyle(
                fontId = styleObj.optString("fontId", "libre_baskerville"),
                isBold = styleObj.optBoolean("isBold", false),
                isItalic = styleObj.optBoolean("isItalic", false),
                fontSizePx = styleObj.optDouble("fontSizePx", 128.0).toFloat(),
                posYPercent = styleObj.optDouble("posYPercent", 50.0).toFloat(),
                shadowStrength = styleObj.optDouble("shadowStrength", 35.0).toFloat(),
                letterSpacingEm = styleObj.optDouble("letterSpacingEm", -0.01).toFloat(),
                popAnim = styleObj.optBoolean("popAnim", false),
                dimBackground = styleObj.optBoolean("dimBackground", false)
            )
        } else CaptionStyle()

        val focus = if (focusObj != null) {
            FocusPointConfig(
                enabled = focusObj.optBoolean("enabled", false),
                mode = safeEnum(focusObj.optString("mode"), FocusMode.EMOJI),
                emoji = focusObj.optString("emoji", "\uD83C\uDF00"),
                sizePx = focusObj.optDouble("sizePx", 132.0).toFloat(),
                captionGapPx = focusObj.optDouble("captionGapPx", 54.0).toFloat(),
                pulse = focusObj.optBoolean("pulse", true),
                glow = focusObj.optBoolean("glow", true),
                glowColorArgb = focusObj.optInt("glowColorArgb", COLOR_PINK_ARGB)
            )
        } else FocusPointConfig()

        val hypno = if (hypnoObj != null) {
            HypnoOverlayConfig(
                type = safeEnum(hypnoObj.optString("type"), HypnoOverlayType.NONE),
                blendMode = safeEnum(hypnoObj.optString("blendMode"), HypnoBlendMode.SCREEN),
                opacity = hypnoObj.optDouble("opacity", 36.0).toFloat(),
                speed = hypnoObj.optDouble("speed", 1.0).toFloat(),
                density = hypnoObj.optInt("density", 6),
                colorArgb = hypnoObj.optInt("colorArgb", COLOR_PINK_ARGB),
                reverse = hypnoObj.optBoolean("reverse", false)
            )
        } else HypnoOverlayConfig()

        return StylePreset(
            id = id,
            name = name,
            isBuiltIn = false,
            accentColorArgb = o.optInt("accentColorArgb", COLOR_PINK_ARGB),
            splitMode = safeEnum(o.optString("splitMode"), SplitMode.ONE),
            textCase = safeEnum(o.optString("textCase"), TextCaseMode.AS_IS),
            style = style,
            focus = focus,
            hypno = hypno,
            transitionType = safeEnum(o.optString("transitionType"), TransitionType.NONE),
            transitionDurationMs = o.optLong("transitionDurationMs", 180L),
            ambientPreset = safeEnum(o.optString("ambientPreset"), AmbientPreset.NONE),
            ambientVolume = o.optDouble("ambientVolume", 45.0).toFloat(),
            ambientFadeEdges = o.optBoolean("ambientFadeEdges", true)
        )
    }

    private inline fun <reified T : Enum<T>> safeEnum(name: String?, fallback: T): T {
        if (name.isNullOrBlank()) return fallback
        return runCatching { enumValueOf<T>(name) }.getOrDefault(fallback)
    }
}
