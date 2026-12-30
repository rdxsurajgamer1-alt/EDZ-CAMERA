package com.rdx.camerapro.processing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceContour
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.max

object FaceBeautyProcessor {

    private val detector by lazy {
        val options = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
            .setContourMode(FaceDetectorOptions.CONTOUR_MODE_ALL)
            .build()
        FaceDetection.getClient(options)
    }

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
                maskCanvas.drawOval(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), includePaint)
            }
            listOf(
                FaceContour.LEFT_EYE,
                FaceContour.RIGHT_EYE,
                FaceContour.LEFT_EYEBROW_TOP,
                FaceContour.RIGHT_EYEBROW_TOP,
                FaceContour.UPPER_LIP_TOP,
                FaceContour.LOWER_LIP_BOTTOM
            ).forEach { type ->
                contourToPath(face.getContour(type))?.let { maskCanvas.drawPath(it, excludePaint) }
            }
        }

        val refScale = if (max(w, h) > 1600) 0.35f else 0.5f
        val rw = (w * refScale).toInt().coerceAtLeast(16)
        val rh = (h * refScale).toInt().coerceAtLeast(16)
        val smallSrc = Bitmap.createScaledBitmap(src, rw, rh, true)

        val spotBlurSmall = ImageUtils.fastBlur(smallSrc, 10)
        val smoothRadius = ((smoothIntensity / 100f) * 8f).toInt().coerceIn(2, 10)
        val lowFreqSmall = ImageUtils.fastBlur(smallSrc, smoothRadius)
        smallSrc.recycle()

        val spotRef = Bitmap.createScaledBitmap(spotBlurSmall, w, h, true)
        spotBlurSmall.recycle()
        val lowFreq = Bitmap.createScaledBitmap(lowFreqSmall, w, h, true)
        lowFreqSmall.recycle()

        val origPix = IntArray(w * h)
        val maskPix = IntArray(w * h)
        val spotPix = IntArray(w * h)
        val lowPix = IntArray(w * h)
        val outPix = IntArray(w * h)

        src.getPixels(origPix, 0, w, 0, 0, w, h)
        mask.getPixels(maskPix, 0, w, 0, 0, w, h)
        spotRef.getPixels(spotPix, 0, w, 0, 0, w, h)
        lowFreq.getPixels(lowPix, 0, w, 0, 0, w, h)
        mask.recycle(); spotRef.recycle(); lowFreq.recycle()

        val texKeep = (0.28f + (texturePreserve / 100f) * 0.67f).coerceIn(0.28f, 0.95f)
        val smoothStrength = (smoothIntensity / 100f).coerceIn(0f, 1f) * 0.82f

        for (i in origPix.indices) {
            val op = origPix[i]
            val maskAlpha = ((maskPix[i] ushr 24) and 0xFF) / 255f
            if (maskAlpha < 0.05f) {
                outPix[i] = op
                continue
            }

            var r = (op shr 16) and 0xFF
            var g = (op shr 8) and 0xFF
            var b = op and 0xFF

            val sp = spotPix[i]
            val sr = (sp shr 16) and 0xFF
            val sg = (sp shr 8) and 0xFF
            val sb = sp and 0xFF

            if (pimpleReduction) {
                val redExcess = ((r - g) - (sr - sg)).toFloat()
                val origLum = 0.299f * r + 0.587f * g + 0.114f * b
                val refLum = 0.299f * sr + 0.587f * sg + 0.114f * sb
                val darkDeficit = refLum - origLum

                var healWeight = 0f
                if (redExcess > 6f) healWeight = max(healWeight, ((redExcess - 6f) / 18f).coerceIn(0f, 1f))
                if (darkDeficit > 10f && origLum > 42f) healWeight = max(healWeight, ((darkDeficit - 10f) / 26f).coerceIn(0f, 0.85f))

                if (healWeight > 0f) {
                    val hw = (healWeight * 0.82f * maskAlpha).coerceIn(0f, 0.85f)
                    r = (r + (sr - r) * hw).toInt().coerceIn(0, 255)
                    g = (g + (sg - g) * hw).toInt().coerceIn(0, 255)
                    b = (b + (sb - b) * hw).toInt().coerceIn(0, 255)
                }
            }

            if (smoothStrength > 0f) {
                val lp = lowPix[i]
                val lr = (lp shr 16) and 0xFF
                val lg = (lp shr 8) and 0xFF
                val lb = lp and 0xFF

                val nr = (lr + (r - lr) * texKeep).toInt().coerceIn(0, 255)
                val ng = (lg + (g - lg) * texKeep).toInt().coerceIn(0, 255)
                val nb = (lb + (b - lb) * texKeep).toInt().coerceIn(0, 255)

                val bw = (smoothStrength * maskAlpha).coerceIn(0f, 0.85f)
                r = (r + (nr - r) * bw).toInt().coerceIn(0, 255)
                g = (g + (ng - g) * bw).toInt().coerceIn(0, 255)
                b = (b + (nb - b) * bw).toInt().coerceIn(0, 255)
            }

            outPix[i] = (op and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
        }

        return Bitmap.createBitmap(outPix, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun contourToPath(contour: FaceContour?): Path? {
        val pts = contour?.points ?: return null
        if (pts.size < 3) return null
        val path = Path()
        path.moveTo(pts[0].x, pts[0].y)
        for (i in 1 until pts.size) path.lineTo(pts[i].x, pts[i].y)
        path.close()
        return path
    }

    private suspend fun detectFaces(bitmap: Bitmap): List<Face> =
        suspendCancellableCoroutine { cont ->
            val input = InputImage.fromBitmap(bitmap, 0)
            detector.process(input)
                .addOnSuccessListener { faces -> if (cont.isActive) cont.resume(faces) }
                .addOnFailureListener { if (cont.isActive) cont.resume(emptyList()) }
        }
}
