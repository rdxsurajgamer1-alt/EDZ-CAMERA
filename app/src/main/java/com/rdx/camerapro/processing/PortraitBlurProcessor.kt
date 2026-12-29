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

    /**
     * Real on-device AI Portrait Background Blur (DSLR-style bokeh).
     * Uses ML Kit Selfie Segmentation confidence mask with smooth edge feathering
     * around hair, ears, and shoulders so the subject stays crisp and sharp.
     */
    suspend fun applyPortraitBlur(src: Bitmap, blurIntensity: Int): Bitmap {
        if (blurIntensity <= 0) return src
        val mask = segment(src) ?: return src

        val w = src.width
        val h = src.height
        val maskW = mask.width
        val maskH = mask.height
        val buffer = mask.buffer
        buffer.rewind()

        val maskFloats = FloatArray(maskW * maskH)
        for (i in maskFloats.indices) {
            maskFloats[i] = buffer.float
        }

        // Create heavily blurred background on downscaled copy for smooth creamy bokeh
        val downScale = 0.25f
        val bw = (w * downScale).toInt().coerceAtLeast(16)
        val bh = (h * downScale).toInt().coerceAtLeast(16)
        val small = Bitmap.createScaledBitmap(src, bw, bh, true)
        val radius = ((blurIntensity / 100f) * 20f).toInt().coerceIn(2, 24)
        val blurPass1 = ImageUtils.fastBlur(small, radius)
        val blurPass2 = ImageUtils.fastBlur(blurPass1, (radius * 0.7f).toInt().coerceAtLeast(1))
        small.recycle()
        blurPass1.recycle()
        val bgBlurred = Bitmap.createScaledBitmap(blurPass2, w, h, true)
        blurPass2.recycle()

        // Composite sharp foreground over blurred background with smooth edge feathering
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
                val rawConf = maskFloats[maskRow + mx]
                // Smoothstep feathering around edges (hair, ears, body contour)
                val alpha = smoothStep(0.32f, 0.78f, rawConf)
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
                .addOnSuccessListener { mask ->
                    if (cont.isActive) cont.resume(mask)
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(null)
                }
        }
}
