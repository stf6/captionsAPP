package com.captionsapp.studio.engine

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

data class GalleryVideoItem(
    val id: Long,
    val uri: Uri,
    val displayName: String,
    val bucketName: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val dateModifiedSec: Long
)

data class GalleryFolderBucket(
    val name: String,
    val count: Int
)

// Fast in-app MediaStore video gallery loader + bounded LRU thumbnail cache (solves missing
// thumbnails in HyperOS/MIUI/Android system file pickers while supporting 60+ multi-select).
object MediaGalleryLoader {

    private val thumbCache = object : LruCache<Long, Bitmap>(22 * 1024 * 1024) {
        override fun sizeOf(key: Long, value: Bitmap): Int = value.byteCount
    }

    fun getCachedThumbnail(videoId: Long): Bitmap? = thumbCache.get(videoId)

    suspend fun loadDeviceVideos(context: Context): Pair<List<GalleryVideoItem>, List<GalleryFolderBucket>> =
        withContext(Dispatchers.IO) {
            val items = mutableListOf<GalleryVideoItem>()
            val bucketCounts = LinkedHashMap<String, Int>()

            val projection = arrayOf(
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.DISPLAY_NAME,
                MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
                MediaStore.Video.Media.DURATION,
                MediaStore.Video.Media.WIDTH,
                MediaStore.Video.Media.HEIGHT,
                MediaStore.Video.Media.DATE_MODIFIED
            )

            val sortOrder = "${MediaStore.Video.Media.DATE_MODIFIED} DESC"
            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }

            try {
                context.contentResolver.query(collection, projection, null, null, sortOrder)?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                    val bucketCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                    val durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
                    val wCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH)
                    val hCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)
                    val modCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_MODIFIED)

                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idCol)
                        val name = cursor.getString(nameCol) ?: "video_$id.mp4"
                        val bucket = cursor.getString(bucketCol)?.takeIf { it.isNotBlank() } ?: "Other"
                        val dur = cursor.getLong(durCol).coerceAtLeast(0L)
                        val w = cursor.getInt(wCol).coerceAtLeast(0)
                        val h = cursor.getInt(hCol).coerceAtLeast(0)
                        val mod = cursor.getLong(modCol)
                        val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)

                        items.add(
                            GalleryVideoItem(
                                id = id,
                                uri = uri,
                                displayName = name,
                                bucketName = bucket,
                                durationMs = dur,
                                width = w,
                                height = h,
                                dateModifiedSec = mod
                            )
                        )
                        bucketCounts[bucket] = (bucketCounts[bucket] ?: 0) + 1
                    }
                }
            } catch (_: Throwable) {
            }

            val folders = buildList {
                add(GalleryFolderBucket("All", items.size))
                bucketCounts.entries
                    .sortedByDescending { it.value }
                    .forEach { (bName, cnt) -> add(GalleryFolderBucket(bName, cnt)) }
            }

            items to folders
        }

    suspend fun loadThumbnail(context: Context, item: GalleryVideoItem): Bitmap? {
        thumbCache.get(item.id)?.takeIf { !it.isRecycled }?.let { return it }

        return withContext(Dispatchers.IO) {
            thumbCache.get(item.id)?.takeIf { !it.isRecycled }?.let { return@withContext it }

            var bmp: Bitmap? = null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                bmp = try {
                    context.contentResolver.loadThumbnail(item.uri, Size(260, 320), null)
                } catch (_: Throwable) {
                    null
                }
            }

            if (bmp == null) {
                val mmr = MediaMetadataRetriever()
                bmp = try {
                    mmr.setDataSource(context, item.uri)
                    val sampleUs = if (item.durationMs > 600L) 300_000L else 0L
                    val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                        mmr.getScaledFrameAtTime(sampleUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 260, 320)
                            ?: mmr.getScaledFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 260, 320)
                    } else {
                        mmr.getFrameAtTime(sampleUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                            ?: mmr.getFrameAtTime(0L)
                    }
                    raw?.let { scaleDown(it, 280) }
                } catch (_: Throwable) {
                    null
                } finally {
                    try {
                        mmr.release()
                    } catch (_: Throwable) {
                    }
                }
            }

            if (bmp != null && !bmp.isRecycled) {
                thumbCache.put(item.id, bmp)
            }
            bmp
        }
    }

    private fun scaleDown(src: Bitmap, maxDim: Int): Bitmap {
        val side = max(src.width, src.height)
        if (side <= maxDim) return src
        val ratio = maxDim.toFloat() / side.toFloat()
        val dstW = max(1, (src.width * ratio).toInt())
        val dstH = max(1, (src.height * ratio).toInt())
        val scaled = Bitmap.createScaledBitmap(src, dstW, dstH, true)
        if (scaled !== src) src.recycle()
        return scaled
    }
}
