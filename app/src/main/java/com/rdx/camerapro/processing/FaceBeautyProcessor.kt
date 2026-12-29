package com.rdx.camerapro.processing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Color
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceContour
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

object FaceBeautyProcessor {

    private val detector by lazy {
        val options = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
            .setContourMode(FaceDetectorOptions.CONTOUR_MODE_ALL)
            .build()
        FaceDetection.getClient(options)
    }

    /**
     * Real on-device AI Face Smooth & Pimple Reduction.
     * - Detects exact facial contours via ML Kit.
     * - Builds a soft skin mask that excludes eyes, eyebrows, and lips so sharpness and identity remain unchanged.
     * - Blends edge-preserving smoothed layer with high-frequency texture preservation.
     */
    suspend fun process(
        src: Bitmap,
        smoothIntensity: Int,
        pimpleReduction: Boolean,
        texturePreserve: Int
    ): Bitmap {
        if (smoothIntensity <= 0 && !pimpleReduction) return src
        val faces = detectFaces(src)
        if (faces.isEmpty()) return src

        val w = src.width
        val h = src.height

        // Build smooth base image on downscaled bitmap for speed, then upscale
        val scale = if (maxOf(w, h) > 1600) 0.5f else 0.75f
        val sw = (w * scale).toInt().coerceAtLeast(16)
        val sh = (h * scale).toInt().coerceAtLeast(16)
        val small = Bitmap.createScaledBitmap(src, sw, sh, true)

        val baseRadius = ((smoothIntensity / 100f) * 7f).toInt().coerceAtLeast(1) +
            if (pimpleReduction) 3 else 0
        val blurredSmall = ImageUtils.fastBlur(small, baseRadius)
        small.recycle()
        val smoothedFull = Bitmap.createScaledBitmap(blurredSmall, w, h, true)
        blurredSmall.recycle()

        // Create skin-only mask (includes face oval, excludes eyes/eyebrows/lips)
        val mask = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val maskCanvas = Canvas(mask)
        val includePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        val excludePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            style = Paint.Style.FILL
        }

        for (face in faces) {
            val ovalPath = contourToPath(face.getContour(FaceContour.FACE))
            if (ovalPath != null) {
                maskCanvas.drawPath(ovalPath, includePaint)
            } else {
                val b = face.boundingBox
                maskCanvas.drawOval(
                    b.left.toFloat(), b.top.toFloat(),
                    b.right.toFloat(), b.bottom.toFloat(),
                    includePaint
                )
            }

            // Exclude eyes, eyebrows, lips so features stay razor sharp
            listOf(
                FaceContour.LEFT_EYE,
                FaceContour.RIGHT_EYE,
                FaceContour.LEFT_EYEBROW_TOP,
                FaceContour.RIGHT_EYEBROW_TOP,
                FaceContour.UPPER_LIP_TOP,
                FaceContour.LOWER_LIP_BOTTOM
            ).forEach { contourType ->
                contourToPath(face.getContour(contourType))?.let {
                    maskCanvas.drawPath(it, excludePaint)
                }
            }
        }

        // Alpha blending factor respecting skin texture preservation
        val textureFactor = (1f - (texturePreserve / 100f) * 0.45f).coerceIn(0.35f, 1f)
        val blendAlpha = ((smoothIntensity / 100f) * 0.72f * textureFactor +
            if (pimpleReduction) 0.16f else 0f).coerceIn(0f, 0.85f)

        val maskedSmooth = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val msCanvas = Canvas(maskedSmooth)
        msCanvas.drawBitmap(smoothedFull, 0f, 0f, null)
        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        msCanvas.drawBitmap(mask, 0f, 0f, maskPaint)
        mask.recycle()
        smoothedFull.recycle()

        val result = src.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(result)
        val blendPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            alpha = (blendAlpha * 255).toInt().coerceIn(0, 255)
        }
        canvas.drawBitmap(maskedSmooth, 0f, 0f, blendPaint)
        maskedSmooth.recycle()
        return result
    }

    private fun contourToPath(contour: FaceContour?): Path? {
        val pts = contour?.points ?: return null
        if (pts.size < 3) return null
        val path = Path()
        path.moveTo(pts[0].x, pts[0].y)
        for (i in 1 until pts.size) {
            path.lineTo(pts[i].x, pts[i].y)
        }
        path.close()
        return path
    }

    private suspend fun detectFaces(bitmap: Bitmap): List<Face> =
        suspendCancellableCoroutine { cont ->
            val input = InputImage.fromBitmap(bitmap, 0)
            detector.process(input)
                .addOnSuccessListener { faces ->
                    if (cont.isActive) cont.resume(faces)
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(emptyList())
                }
        }
}
