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

data class GalleryPickerMemory(
    val folderName: String = "All",
    val firstVisibleItemIndex: Int = 0,
    val firstVisibleItemScrollOffset: Int = 0
)

// Fast in-app MediaStore video gallery loader + bounded LRU thumbnail cache +
// persisted folder/scroll memory so reopening the picker lands right where you left off.
object MediaGalleryLoader {

    private const val PREFS_NAME = "captionsapp_gallery_picker_v1"
    private const val KEY_FOLDER = "last_folder"
    private const val KEY_SCROLL_INDEX = "last_scroll_index"
    private const val KEY_SCROLL_OFFSET = "last_scroll_offset"

    @Volatile
    private var inMemoryPickerState: GalleryPickerMemory? = null

    private val thumbCache = object : LruCache<Long, Bitmap>(22 * 1024 * 1024) {
        override fun sizeOf(key: Long, value: Bitmap): Int = value.byteCount
    }

    fun loadPickerMemory(context: Context): GalleryPickerMemory {
        inMemoryPickerState?.let { return it }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val restored = GalleryPickerMemory(
            folderName = prefs.getString(KEY_FOLDER, "All") ?: "All",
            firstVisibleItemIndex = prefs.getInt(KEY_SCROLL_INDEX, 0).coerceAtLeast(0),
            firstVisibleItemScrollOffset = prefs.getInt(KEY_SCROLL_OFFSET, 0).coerceAtLeast(0)
        )
        inMemoryPickerState = restored
        return restored
    }

    fun savePickerMemory(
        context: Context,
        folderName: String,
        firstVisibleItemIndex: Int,
        firstVisibleItemScrollOffset: Int
    ) {
        val clean = GalleryPickerMemory(
            folderName = folderName.ifBlank { "All" },
            firstVisibleItemIndex = firstVisibleItemIndex.coerceAtLeast(0),
            firstVisibleItemScrollOffset = firstVisibleItemScrollOffset.coerceAtLeast(0)
        )
        inMemoryPickerState = clean
        try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_FOLDER, clean.folderName)
                .putInt(KEY_SCROLL_INDEX, clean.firstVisibleItemIndex)
                .putInt(KEY_SCROLL_OFFSET, clean.firstVisibleItemScrollOffset)
                .apply()
        } catch (_: Throwable) {
        }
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
