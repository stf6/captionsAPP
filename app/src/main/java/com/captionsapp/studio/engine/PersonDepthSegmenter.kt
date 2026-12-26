package com.captionsapp.studio.engine

import android.graphics.Bitmap
import android.graphics.Color
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.Segmenter
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// 100% Offline Person Depth Segmentation Engine powered by bundled ML Kit Selfie Segmentation.
// Produces smooth foreground person cutouts + silhouette outline masks for real-time Preview and Media3 Export.
object PersonDepthSegmenter {

    data class PreviewDepthResult(
        val cutoutBitmap: Bitmap,
        val edgeGlowBitmap: Bitmap?,
        val maskCoverage: Float
    )

    data class RawMaskData(
        val width: Int,
        val height: Int,
        val maskAlphaBytes: ByteArray
    )

    private val previewLock = Any()
    private val exportLock = Any()

    @Volatile
    private var previewSegmenter: Segmenter? = null

    private fun getPreviewSegmenter(): Segmenter {
        return previewSegmenter ?: synchronized(previewLock) {
            previewSegmenter ?: createSegmenter().also { previewSegmenter = it }
        }
    }

    fun createExportSegmenter(): Segmenter = createSegmenter()

    private fun createSegmenter(): Segmenter {
        val options = SelfieSegmenterOptions.Builder()
            .setDetectorMode(SelfieSegmenterOptions.STREAM_MODE)
            .enableRawSizeMask()
            .build()
        return Segmentation.getClient(options)
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val denom = max(0.001f, edge1 - edge0)
        val t = ((x - edge0) / denom).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    // Synchronous raw 8-bit confidence mask extraction used inside Media3 OpenGL export thread.
    fun segmentMaskBytesSync(segmenter: Segmenter, uprightSmallBitmap: Bitmap): RawMaskData? {
        return try {
            synchronized(exportLock) {
                val input = InputImage.fromBitmap(uprightSmallBitmap, 0)
                val mask = Tasks.await(segmenter.process(input))
                val mw = mask.width
                val mh = mask.height
                val buf: ByteBuffer = mask.buffer
                buf.rewind()
                val total = mw * mh
                val out = ByteArray(total)
                for (i in 0 until total) {
                    val conf = buf.float.coerceIn(0f, 1f)
                    out[i] = (conf * 255f).roundToInt().coerceIn(0, 255).toByte()
                }
                RawMaskData(mw, mh, out)
            }
        } catch (_: Throwable) {
            null
        }
    }

    // Async real-time preview cutout & silhouette edge builder.
    suspend fun segmentForPreview(
        srcFrameBitmap: Bitmap,
        threshold: Float,
        edgeSoftness: Float,
        computeEdgeGlow: Boolean,
        edgeColorArgb: Int
    ): PreviewDepthResult? = withContext(Dispatchers.Default) {
        if (srcFrameBitmap.isRecycled || srcFrameBitmap.width <= 1 || srcFrameBitmap.height <= 1) {
            return@withContext null
        }

        val maskData = try {
            synchronized(previewLock) {
                val seg = getPreviewSegmenter()
                val input = InputImage.fromBitmap(srcFrameBitmap, 0)
                val mask = Tasks.await(seg.process(input))
                val mw = mask.width
                val mh = mask.height
                val buf = mask.buffer
                buf.rewind()
                val floats = FloatArray(mw * mh)
                for (i in floats.indices) {
                    floats[i] = buf.float.coerceIn(0f, 1f)
                }
                Triple(mw, mh, floats)
            }
        } catch (_: Throwable) {
            return@withContext null
        }

        val (mw, mh, maskFloats) = maskData
        val low = (threshold - edgeSoftness).coerceIn(0.05f, 0.92f)
        val high = (threshold + edgeSoftness).coerceIn(low + 0.02f, 0.99f)

        val sw = srcFrameBitmap.width
        val sh = srcFrameBitmap.height
        val srcPixels = IntArray(sw * sh)
        srcFrameBitmap.getPixels(srcPixels, 0, sw, 0, 0, sw, sh)
        val outPixels = IntArray(sw * sh)

        var personCount = 0
        val scaleX = (mw - 1).toFloat() / max(1, sw - 1).toFloat()
        val scaleY = (mh - 1).toFloat() / max(1, sh - 1).toFloat()

        for (y in 0 until sh) {
            val myF = y * scaleY
            val y0 = myF.toInt().coerceIn(0, mh - 1)
            val y1 = min(mh - 1, y0 + 1)
            val fy = myF - y0
            val row0 = y0 * mw
            val row1 = y1 * mw
            val outRow = y * sw

            for (x in 0 until sw) {
                val mxF = x * scaleX
                val x0 = mxF.toInt().coerceIn(0, mw - 1)
                val x1 = min(mw - 1, x0 + 1)
                val fx = mxF - x0

                val v00 = maskFloats[row0 + x0]
                val v10 = maskFloats[row0 + x1]
                val v01 = maskFloats[row1 + x0]
                val v11 = maskFloats[row1 + x1]
                val top = v00 + (v10 - v00) * fx
                val bot = v01 + (v11 - v01) * fx
                val conf = top + (bot - top) * fy

                val alphaF = smoothstep(low, high, conf)
                if (alphaF > 0.01f) {
                    if (alphaF > 0.5f) personCount += 1
                    val px = srcPixels[outRow + x]
                    val a = (alphaF * 255f).roundToInt().coerceIn(0, 255)
                    outPixels[outRow + x] = (a shl 24) or (px and 0x00FFFFFF)
                } else {
                    outPixels[outRow + x] = 0
                }
            }
        }

        val cutout = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
        cutout.setPixels(outPixels, 0, sw, 0, 0, sw, sh)

        val edgeBmp: Bitmap? = if (computeEdgeGlow) {
            buildSilhouetteEdgeBitmap(mw, mh, maskFloats, low, high, edgeColorArgb)
        } else {
            null
        }

        val coverage = personCount.toFloat() / max(1, sw * sh).toFloat()
        PreviewDepthResult(cutout, edgeBmp, coverage)
    }

    private fun buildSilhouetteEdgeBitmap(
        mw: Int,
        mh: Int,
        maskFloats: FloatArray,
        low: Float,
        high: Float,
        colorArgb: Int
    ): Bitmap {
        val pixels = IntArray(mw * mh)
        val rBase = Color.red(colorArgb)
        val gBase = Color.green(colorArgb)
        val bBase = Color.blue(colorArgb)
        val rCore = min(255, (rBase + 255) / 2)
        val gCore = min(255, (gBase + 255) / 2)
        val bCore = min(255, (bBase + 255) / 2)

        val radInner = max(2, min(mw, mh) / 72)
        val radOuter = max(4, min(mw, mh) / 34)

        for (y in 0 until mh) {
            for (x in 0 until mw) {
                val center = smoothstep(low, high, maskFloats[y * mw + x])

                var maxNear = center
                var minNear = center
                var maxWide = center

                // 8-direction neighbor check for crisp silhouette edge + soft outer halo
                val offsets = arrayOf(
                    radInner to 0, -radInner to 0, 0 to radInner, 0 to -radInner,
                    radInner to radInner, -radInner to radInner, radInner to -radInner, -radInner to -radInner
                )
                for ((dx, dy) in offsets) {
                    val nx = (x + dx).coerceIn(0, mw - 1)
                    val ny = (y + dy).coerceIn(0, mh - 1)
                    val v = smoothstep(low, high, maskFloats[ny * mw + nx])
                    if (v > maxNear) maxNear = v
                    if (v < minNear) minNear = v
                }

                val wideOffsets = arrayOf(
                    radOuter to 0, -radOuter to 0, 0 to radOuter, 0 to -radOuter,
                    radOuter to radOuter, -radOuter to radOuter, radOuter to -radOuter, -radOuter to -radOuter
                )
                for ((dx, dy) in wideOffsets) {
                    val nx = (x + dx).coerceIn(0, mw - 1)
                    val ny = (y + dy).coerceIn(0, mh - 1)
                    val v = smoothstep(low, high, maskFloats[ny * mw + nx])
                    if (v > maxWide) maxWide = v
                }

                val tightEdge = (maxNear - minNear).coerceIn(0f, 1f)
                val outerHalo = (maxWide - center).coerceIn(0f, 1f) * 0.72f
                val combined = (tightEdge * 1.15f + outerHalo * 0.65f).coerceIn(0f, 1f)

                if (combined > 0.02f) {
                    val coreMix = (tightEdge * 1.1f).coerceIn(0f, 1f)
                    val r = (rBase + (rCore - rBase) * coreMix).roundToInt().coerceIn(0, 255)
                    val g = (gBase + (gCore - gBase) * coreMix).roundToInt().coerceIn(0, 255)
                    val b = (bBase + (bCore - bBase) * coreMix).roundToInt().coerceIn(0, 255)
                    val a = (combined * 255f).roundToInt().coerceIn(0, 255)
                    pixels[y * mw + x] = Color.argb(a, r, g, b)
                }
            }
        }

        return Bitmap.createBitmap(mw, mh, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, mw, 0, 0, mw, mh)
        }
    }
}
