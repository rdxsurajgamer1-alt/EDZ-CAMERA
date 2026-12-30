package com.rdx.camerapro.processing

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.camera.core.ImageProxy
import kotlin.math.max
import kotlin.math.min

object ImageUtils {

    fun imageProxyToBitmap(image: ImageProxy, mirrorHorizontal: Boolean): Bitmap? {
        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val rotation = image.imageInfo.rotationDegrees
        val matrix = Matrix().apply {
            if (rotation != 0) postRotate(rotation.toFloat())
            if (mirrorHorizontal) postScale(-1f, 1f, raw.width / 2f, raw.height / 2f)
        }
        val transformed = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        if (transformed != raw) raw.recycle()
        return transformed
    }

    fun cropToAspect(src: Bitmap, ratioWidthOverHeight: Float): Bitmap {
        if (ratioWidthOverHeight <= 0f) return src
        val w = src.width
        val h = src.height
        val targetRatio = if (h > w) 1f / ratioWidthOverHeight else ratioWidthOverHeight
        val currentRatio = w.toFloat() / h.toFloat()

        val cropW: Int
        val cropH: Int
        if (currentRatio > targetRatio) {
            cropH = h
            cropW = (h * targetRatio).toInt().coerceIn(1, w)
        } else {
            cropW = w
            cropH = (w / targetRatio).toInt().coerceIn(1, h)
        }
        val x = (w - cropW) / 2
        val y = (h - cropH) / 2
        if (x == 0 && y == 0 && cropW == w && cropH == h) return src
        return Bitmap.createBitmap(src, x, y, cropW, cropH)
    }

    /**
     * Fast separable box-blur approximation (multi-pass stack blur style)
     * used for both background bokeh blur and skin surface smoothing.
     */
    fun fastBlur(src: Bitmap, radius: Int): Bitmap {
        val r = radius.coerceIn(1, 25)
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)

        val wm = w - 1
        val hm = h - 1
        val wh = w * h
        val div = r + r + 1

        val red = IntArray(wh)
        val green = IntArray(wh)
        val blue = IntArray(wh)
        val vmin = IntArray(max(w, h))

        var divsum = (div + 1) shr 1
        divsum *= divsum
        val dv = IntArray(256 * divsum)
        for (i in dv.indices) dv[i] = i / divsum

        var yw = 0
        var yi = 0
        val stack = Array(div) { IntArray(3) }
        val r1 = r + 1

        for (y in 0 until h) {
            var rinsum = 0; var ginsum = 0; var binsum = 0
            var routsum = 0; var goutsum = 0; var boutsum = 0
            var rsum = 0; var gsum = 0; var bsum = 0

            for (i in -r..r) {
                val p = pix[yi + min(wm, max(i, 0))]
                val sir = stack[i + r]
                sir[0] = (p and 0xff0000) shr 16
                sir[1] = (p and 0x00ff00) shr 8
                sir[2] = p and 0x0000ff
                val rbs = r1 - kotlin.math.abs(i)
                rsum += sir[0] * rbs
                gsum += sir[1] * rbs
                bsum += sir[2] * rbs
                if (i > 0) {
                    rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2]
                } else {
                    routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2]
                }
            }
            var stackpointer = r
            for (x in 0 until w) {
                red[yi] = dv[rsum]
                green[yi] = dv[gsum]
                blue[yi] = dv[bsum]
                rsum -= routsum; gsum -= goutsum; bsum -= boutsum
                val stackstart = (stackpointer - r + div) % div
                val sir = stack[stackstart]
                routsum -= sir[0]; goutsum -= sir[1]; boutsum -= sir[2]
                if (y == 0) vmin[x] = min(x + r + 1, wm)
                val p = pix[yw + vmin[x]]
                sir[0] = (p and 0xff0000) shr 16
                sir[1] = (p and 0x00ff00) shr 8
                sir[2] = p and 0x0000ff
                rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2]
                rsum += rinsum; gsum += ginsum; bsum += binsum
                stackpointer = (stackpointer + 1) % div
                val sir2 = stack[stackpointer]
                routsum += sir2[0]; goutsum += sir2[1]; boutsum += sir2[2]
                rinsum -= sir2[0]; ginsum -= sir2[1]; binsum -= sir2[2]
                yi++
            }
            yw += w
        }

        for (x in 0 until w) {
            var rinsum = 0; var ginsum = 0; var binsum = 0
            var routsum = 0; var goutsum = 0; var boutsum = 0
            var rsum = 0; var gsum = 0; var bsum = 0
            var yp = -r * w
            for (i in -r..r) {
                yi = max(0, yp) + x
                val sir = stack[i + r]
                sir[0] = red[yi]; sir[1] = green[yi]; sir[2] = blue[yi]
                val rbs = r1 - kotlin.math.abs(i)
                rsum += red[yi] * rbs; gsum += green[yi] * rbs; bsum += blue[yi] * rbs
                if (i > 0) {
                    rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2]
                } else {
                    routsum += sir[0]; goutsum += sir[1]; boutsum += sir[2]
                }
                if (i < hm) yp += w
            }
            yi = x
            var stackpointer = r
            for (y in 0 until h) {
                pix[yi] = (0xff000000.toInt()) or (dv[rsum] shl 16) or (dv[gsum] shl 8) or dv[bsum]
                rsum -= routsum; gsum -= goutsum; bsum -= boutsum
                val stackstart = (stackpointer - r + div) % div
                val sir = stack[stackstart]
                routsum -= sir[0]; goutsum -= sir[1]; boutsum -= sir[2]
                if (x == 0) vmin[y] = min(y + r1, hm) * w
                val p = x + vmin[y]
                sir[0] = red[p]; sir[1] = green[p]; sir[2] = blue[p]
                rinsum += sir[0]; ginsum += sir[1]; binsum += sir[2]
                rsum += rinsum; gsum += ginsum; bsum += binsum
                stackpointer = (stackpointer + 1) % div
                val sir2 = stack[stackpointer]
                routsum += sir2[0]; goutsum += sir2[1]; boutsum += sir2[2]
                rinsum -= sir2[0]; ginsum -= sir2[1]; binsum -= sir2[2]
                yi += w
            }
        }
        return Bitmap.createBitmap(pix, w, h, Bitmap.Config.ARGB_8888)
    }

    fun applySharpness(src: Bitmap, sharpnessAmount: Int): Bitmap {
        if (sharpnessAmount <= 0) return src
        val amt = (sharpnessAmount / 100f) * 0.7f
        val blurred = fastBlur(src, 2)
        val w = src.width
        val h = src.height
        val origPix = IntArray(w * h)
        val blurPix = IntArray(w * h)
        src.getPixels(origPix, 0, w, 0, 0, w, h)
        blurred.getPixels(blurPix, 0, w, 0, 0, w, h)
        blurred.recycle()

        for (i in origPix.indices) {
            val op = origPix[i]
            val bp = blurPix[i]
            val or = (op shr 16) and 0xff
            val og = (op shr 8) and 0xff
            val ob = op and 0xff
            val br = (bp shr 16) and 0xff
            val bg = (bp shr 8) and 0xff
            val bb = bp and 0xff

            val nr = (or + ((or - br) * amt)).toInt().coerceIn(0, 255)
            val ng = (og + ((og - bg) * amt)).toInt().coerceIn(0, 255)
            val nb = (ob + ((ob - bb) * amt)).toInt().coerceIn(0, 255)
            origPix[i] = (op and 0xff000000.toInt()) or (nr shl 16) or (ng shl 8) or nb
        }
        return Bitmap.createBitmap(origPix, w, h, Bitmap.Config.ARGB_8888)
    }

    fun applyPop(src: Bitmap, amount: Int): Bitmap {
        if (amount <= 0) return src
        val f = (amount / 100f).coerceIn(0f, 1f)
        val blur = fastBlur(src, 4)
        val w = src.width
        val h = src.height
        val orig = IntArray(w * h)
        val bl = IntArray(w * h)
        src.getPixels(orig, 0, w, 0, 0, w, h)
        blur.getPixels(bl, 0, w, 0, 0, w, h)
        blur.recycle()
        for (i in orig.indices) {
            val op = orig[i]; val bp = bl[i]
            var r = (op shr 16) and 0xFF; var g = (op shr 8) and 0xFF; var b = op and 0xFF
            val br = (bp shr 16) and 0xFF; val bg = (bp shr 8) and 0xFF; val bb = bp and 0xFF
            r = (r + (r - br) * f * 0.65f).toInt().coerceIn(0, 255)
            g = (g + (g - bg) * f * 0.65f).toInt().coerceIn(0, 255)
            b = (b + (b - bb) * f * 0.65f).toInt().coerceIn(0, 255)
            val avg = (r + g + b) / 3f
            r = (avg + (r - avg) * (1f + f * 0.35f)).toInt().coerceIn(0, 255)
            g = (avg + (g - avg) * (1f + f * 0.35f)).toInt().coerceIn(0, 255)
            b = (avg + (b - avg) * (1f + f * 0.35f)).toInt().coerceIn(0, 255)
            orig[i] = (op and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
        }
        return Bitmap.createBitmap(orig, w, h, Bitmap.Config.ARGB_8888)
    }

    fun applyDenoise(src: Bitmap, amount: Int): Bitmap {
        if (amount <= 0) return src
        val f = (amount / 100f).coerceIn(0f, 1f)
        val radius = (1 + (f * 3f).toInt()).coerceIn(1, 4)
        val blur = fastBlur(src, radius)
        val w = src.width
        val h = src.height
        val orig = IntArray(w * h)
        val bl = IntArray(w * h)
        src.getPixels(orig, 0, w, 0, 0, w, h)
        blur.getPixels(bl, 0, w, 0, 0, w, h)
        blur.recycle()
        val threshold = 16f + f * 26f
        for (i in orig.indices) {
            val op = orig[i]; val bp = bl[i]
            val r = (op shr 16) and 0xFF; val g = (op shr 8) and 0xFF; val b = op and 0xFF
            val br = (bp shr 16) and 0xFF; val bg = (bp shr 8) and 0xFF; val bb = bp and 0xFF
            val diff = (kotlin.math.abs(r - br) + kotlin.math.abs(g - bg) + kotlin.math.abs(b - bb)) / 3f
            if (diff < threshold) {
                val blend = ((1f - diff / threshold) * f * 0.9f).coerceIn(0f, 0.9f)
                val nr = (r + (br - r) * blend).toInt().coerceIn(0, 255)
                val ng = (g + (bg - g) * blend).toInt().coerceIn(0, 255)
                val nb = (b + (bb - b) * blend).toInt().coerceIn(0, 255)
                orig[i] = (op and 0xFF000000.toInt()) or (nr shl 16) or (ng shl 8) or nb
            }
        }
        return Bitmap.createBitmap(orig, w, h, Bitmap.Config.ARGB_8888)
    }
}
