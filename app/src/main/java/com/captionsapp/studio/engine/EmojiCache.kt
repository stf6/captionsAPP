package com.captionsapp.studio.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.BreakIterator
import java.util.concurrent.ConcurrentHashMap

object EmojiCache {
    private val memCache = ConcurrentHashMap<String, Bitmap>()

    fun extractPrimaryEmoji(input: String): String {
        val raw = input.trim()
        if (raw.isEmpty()) return "\uD83C\uDF00"
        val iter = BreakIterator.getCharacterInstance()
        iter.setText(raw)
        val start = iter.first()
        val end = iter.next()
        if (end != BreakIterator.DONE && end > start) {
            val first = raw.substring(start, end).trim()
            if (first.isNotEmpty()) return first
        }
        return "\uD83C\uDF00"
    }

    fun getCachedBitmap(emojiRaw: String): Bitmap? {
        val emoji = extractPrimaryEmoji(emojiRaw)
        return memCache[emoji]
    }

    private fun hexCandidates(emoji: String): List<String> {
        val cps = mutableListOf<String>()
        var i = 0
        while (i < emoji.length) {
            val cp = emoji.codePointAt(i)
            cps.add(cp.toString(16).lowercase())
            i += Character.charCount(cp)
        }
        val full = cps.joinToString("-")
        val noFe0f = cps.filter { it != "fe0f" }.joinToString("-")
        val withFe0f = if (cps.size == 1 && cps[0] != "fe0f") "${cps[0]}-fe0f" else ""

        return linkedSetOf(full, noFe0f, withFe0f).filter { it.isNotBlank() }
    }

    suspend fun loadIosEmojiBitmap(context: Context, emojiRaw: String): Bitmap? = withContext(Dispatchers.IO) {
        val emoji = extractPrimaryEmoji(emojiRaw)
        memCache[emoji]?.let { return@withContext it }

        val candidates = hexCandidates(emoji)
        val diskDir = File(context.cacheDir, "ios_emojis").apply { mkdirs() }

        // Check local disk cache first
        for (hex in candidates) {
            val cachedFile = File(diskDir, "$hex.png")
            if (cachedFile.exists() && cachedFile.length() > 100) {
                val bmp = BitmapFactory.decodeFile(cachedFile.absolutePath)
                if (bmp != null) {
                    memCache[emoji] = bmp
                    return@withContext bmp
                }
            }
        }

        // Fetch crisp 160x160 Apple iOS PNGs (with jsDelivr 64px fallback)
        val urls = buildList {
            for (hex in candidates) {
                add(hex to "https://raw.githubusercontent.com/iamcal/emoji-data/master/img-apple-160/$hex.png")
            }
            for (hex in candidates) {
                add(hex to "https://cdn.jsdelivr.net/npm/emoji-datasource-apple/img/apple/64/$hex.png")
            }
        }

        for ((hex, urlStr) in urls) {
            val bytes = downloadBytes(urlStr) ?: continue
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: continue
            try {
                File(diskDir, "$hex.png").writeBytes(bytes)
            } catch (_: Throwable) {
                // Non-fatal cache write error
            }
            memCache[emoji] = bmp
            return@withContext bmp
        }

        null
    }

    private fun downloadBytes(urlStr: String): ByteArray? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 6000
                instanceFollowRedirects = true
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.use { it.readBytes() }
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
