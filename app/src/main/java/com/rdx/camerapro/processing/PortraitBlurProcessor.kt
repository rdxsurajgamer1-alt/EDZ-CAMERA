package com.rdx.camerapro.processing

import android.graphics.Bitmap
import android.graphics.Color
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.SegmentationMask
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

object PortraitBlurProcessor {

    private val segmenter by lazy {
        val options = SelfieSegmenterOptions.Builder()
            .setDetectorMode(SelfieSegmenterOptions.SINGLE_IMAGE_MODE)
            .build()
        Segmentation.getClient(options)
    }

    suspend fun applyPortraitBlur(src: Bitmap, blurIntensity: Int): Bitmap {
        if (blurIntensity <= 0) return src
        val mask = segment(src) ?: return src

        val w = src.width
        val h = src.height
        val maskW = mask.width
        val maskH = mask.height
        val buffer = mask.buffer
        buffer.rewind()

        val rawMask = FloatArray(maskW * maskH)
        for (i in rawMask.indices) rawMask[i] = buffer.float

        // 3x3 erosion tightening to blur near-body background objects cleanly
        val eroded = FloatArray(maskW * maskH)
        for (y in 0 until maskH) {
            val y0 = (y - 1).coerceAtLeast(0)
            val y1 = (y + 1).coerceAtMost(maskH - 1)
            for (x in 0 until maskW) {
                val x0 = (x - 1).coerceAtLeast(0)
                val x1 = (x + 1).coerceAtMost(maskW - 1)
                var minNeighbor = 1f
                for (ny in y0..y1) {
                    val row = ny * maskW
                    for (nx in x0..x1) {
                        val v = rawMask[row + nx]
                        if (v < minNeighbor) minNeighbor = v
                    }
                }
                eroded[y * maskW + x] = rawMask[y * maskW + x] * 0.45f + minNeighbor * 0.55f
            }
        }

        // Soft 3x3 feather around hair & ears
        val smoothMask = FloatArray(maskW * maskH)
        for (y in 0 until maskH) {
            val y0 = (y - 1).coerceAtLeast(0)
            val y1 = (y + 1).coerceAtMost(maskH - 1)
            for (x in 0 until maskW) {
                val x0 = (x - 1).coerceAtLeast(0)
                val x1 = (x + 1).coerceAtMost(maskW - 1)
                var sum = 0f
                var count = 0
                for (ny in y0..y1) {
                    val row = ny * maskW
                    for (nx in x0..x1) { sum += eroded[row + nx]; count++ }
                }
                smoothMask[y * maskW + x] = sum / count
            }
        }

        // 3-pass creamy DSLR bokeh blur
        val downScale = if (blurIntensity >= 65) 0.18f else 0.25f
        val bw = (w * downScale).toInt().coerceAtLeast(16)
        val bh = (h * downScale).toInt().coerceAtLeast(16)
        val small = Bitmap.createScaledBitmap(src, bw, bh, true)
        val radius = ((blurIntensity / 100f) * 24f).toInt().coerceIn(2, 24)
        val p1 = ImageUtils.fastBlur(small, radius)
        val p2 = ImageUtils.fastBlur(p1, radius)
        val p3 = ImageUtils.fastBlur(p2, (radius * 0.75f).toInt().coerceAtLeast(1))
        small.recycle(); p1.recycle(); p2.recycle()
        val bgBlurred = Bitmap.createScaledBitmap(p3, w, h, true)
        p3.recycle()

        val fgPixels = IntArray(w * h)
        val bgPixels = IntArray(w * h)
        val outPixels = IntArray(w * h)
        src.getPixels(fgPixels, 0, w, 0, 0, w, h)
        bgBlurred.getPixels(bgPixels, 0, w, 0, 0, w, h)
        bgBlurred.recycle()

        for (y in 0 until h) {
            val my = (y * maskH / h).coerceIn(0, maskH - 1)
            val rowOffset = y * w
            val maskRow = my * maskW
            for (x in 0 until w) {
                val mx = (x * maskW / w).coerceIn(0, maskW - 1)
                val alpha = smoothStep(0.56f, 0.88f, smoothMask[maskRow + mx])
                val inv = 1f - alpha
                val fg = fgPixels[rowOffset + x]
                val bg = bgPixels[rowOffset + x]
                val r = (Color.red(fg) * alpha + Color.red(bg) * inv).toInt().coerceIn(0, 255)
                val g = (Color.green(fg) * alpha + Color.green(bg) * inv).toInt().coerceIn(0, 255)
                val b = (Color.blue(fg) * alpha + Color.blue(bg) * inv).toInt().coerceIn(0, 255)
                outPixels[rowOffset + x] = Color.argb(255, r, g, b)
            }
        }
        return Bitmap.createBitmap(outPixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private suspend fun segment(bitmap: Bitmap): SegmentationMask? =
        suspendCancellableCoroutine { cont ->
            val input = InputImage.fromBitmap(bitmap, 0)
            segmenter.process(input)
                .addOnSuccessListener { mask -> if (cont.isActive) cont.resume(mask) }
                .addOnFailureListener { if (cont.isActive) cont.resume(null) }
        }
}
