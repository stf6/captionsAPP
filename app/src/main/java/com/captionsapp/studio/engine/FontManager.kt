package com.captionsapp.studio.engine

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import com.captionsapp.studio.model.FontOption
import java.io.File
import java.util.concurrent.ConcurrentHashMap

object FontManager {
    private val cache = ConcurrentHashMap<String, Typeface>()

    fun resolveTypeface(
        context: Context,
        fontOption: FontOption?,
        bold: Boolean,
        italic: Boolean
    ): Typeface {
        val styleInt = when {
            bold && italic -> Typeface.BOLD_ITALIC
            bold -> Typeface.BOLD
            italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }

        if (fontOption == null) {
            return Typeface.create(Typeface.SERIF, styleInt)
        }

        val cacheKey = "${fontOption.id}_${styleInt}"
        cache[cacheKey]?.let { return it }

        val base = loadBaseTypeface(context, fontOption)
        val styled = Typeface.create(base, styleInt)
        cache[cacheKey] = styled
        return styled
    }

    private fun loadBaseTypeface(context: Context, fontOption: FontOption): Typeface {
        val fallback = if (fontOption.isSerif) Typeface.SERIF else Typeface.SANS_SERIF

        if (!fontOption.customFilePath.isNullOrBlank()) {
            return try {
                val f = File(fontOption.customFilePath)
                if (f.exists()) Typeface.createFromFile(f) else fallback
            } catch (_: Throwable) {
                fallback
            }
        }

        if (!fontOption.assetPath.isNullOrBlank()) {
            return try {
                Typeface.createFromAsset(context.assets, fontOption.assetPath)
            } catch (_: Throwable) {
                fallback
            }
        }

        return fallback
    }

    fun loadSavedCustomFonts(context: Context): List<FontOption> {
        val dir = File(context.filesDir, "custom_fonts")
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        val files = dir.listFiles()
            ?.filter { it.isFile && it.length() > 100L }
            ?.sortedBy { it.lastModified() }
            ?: return emptyList()

        return files.mapNotNull { file ->
            try {
                // Verify the font still parses cleanly
                Typeface.createFromFile(file)
                val withoutTs = file.name.replace(Regex("^\\d+_"), "")
                val cleanLabel = withoutTs
                    .replace(Regex("\\.(ttf|otf)$", RegexOption.IGNORE_CASE), "")
                    .replace('_', ' ')
                    .trim()
                    .ifEmpty { "Custom Font" }
                    .take(28)
                FontOption(
                    id = "custom_${file.name}",
                    displayName = "$cleanLabel (Custom)",
                    customFilePath = file.absolutePath,
                    isSerif = true
                )
            } catch (_: Throwable) {
                null
            }
        }
    }

    fun importCustomFont(context: Context, uri: Uri, rawDisplayName: String): FontOption? {
        return try {
            val dir = File(context.filesDir, "custom_fonts").apply { mkdirs() }
            val safeName = rawDisplayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val dest = File(dir, "${System.currentTimeMillis()}_$safeName")
            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            } ?: return null

            Typeface.createFromFile(dest)

            val cleanLabel = rawDisplayName
                .replace(Regex("\\.(ttf|otf)$", RegexOption.IGNORE_CASE), "")
                .replace('_', ' ')
                .take(28)

            FontOption(
                id = "custom_${dest.name}",
                displayName = "$cleanLabel (Custom)",
                customFilePath = dest.absolutePath,
                isSerif = true
            )
        } catch (_: Throwable) {
            null
        }
    }
}
