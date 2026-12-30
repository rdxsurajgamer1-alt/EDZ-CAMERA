package com.rdx.camerapro.processing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import com.rdx.camerapro.camera.CameraSettings
import com.rdx.camerapro.camera.ColorFilterPreset
import com.rdx.camerapro.camera.ColorWheelState
import kotlin.math.abs

object ColorGradingEngine {

    private val CHANNEL_HUES = floatArrayOf(0f, 30f, 60f, 120f, 180f, 230f, 275f, 320f)
    private val CH_R = floatArrayOf(1.0f, 0.9f, 0.7f, 0.0f, 0.0f, 0.0f, 0.6f, 0.85f)
    private val CH_G = floatArrayOf(0.0f, 0.5f, 0.8f, 1.0f, 0.8f, 0.1f, 0.0f, 0.0f)
    private val CH_B = floatArrayOf(0.0f, 0.0f, 0.0f, 0.0f, 0.85f, 1.0f, 0.9f, 0.7f)

    fun buildColorMatrix(settings: CameraSettings): ColorMatrix {
        val result = ColorMatrix()
        val intensity = (settings.filterIntensity / 100f).coerceIn(0f, 1f)

        val presetMatrix = when (settings.filterPreset) {
            ColorFilterPreset.NATURAL -> ColorMatrix()
            ColorFilterPreset.CINEMATIC -> ColorMatrix(floatArrayOf(
                1.08f, 0.02f, -0.02f, 0f, -8f,
                0.01f, 1.02f, 0.01f, 0f, -4f,
                -0.02f, 0.04f, 0.96f, 0f, 4f,
                0f, 0f, 0f, 1f, 0f
            ))
            ColorFilterPreset.TEAL_BLUE -> ColorMatrix(floatArrayOf(
                0.92f, 0.05f, 0.0f, 0f, -10f,
                0.0f, 1.05f, 0.06f, 0f, 2f,
                0.0f, 0.12f, 1.18f, 0f, 14f,
                0f, 0f, 0f, 1f, 0f
            ))
            ColorFilterPreset.WARM_FILM -> ColorMatrix(floatArrayOf(
                1.16f, 0.04f, 0.0f, 0f, 10f,
                0.03f, 1.05f, 0.0f, 0f, 4f,
                0.0f, 0.0f, 0.84f, 0f, -12f,
                0f, 0f, 0f, 1f, 0f
            ))
            ColorFilterPreset.CUSTOM -> ColorMatrix()
        }

        val identity = ColorMatrix().array
        val target = presetMatrix.array
        val blended = FloatArray(20)
        for (i in 0 until 20) blended[i] = identity[i] + (target[i] - identity[i]) * intensity
        result.set(blended)

        val sat = (1f + settings.saturation / 50f).coerceIn(0f, 2f)
        val satMatrix = ColorMatrix()
        satMatrix.setSaturation(sat)
        result.postConcat(satMatrix)

        var rScale = 1f; var gScale = 1f; var bScale = 1f
        var rOff = 0f; var gOff = 0f; var bOff = 0f
        var rgCross = 0f; var gbCross = 0f; var brCross = 0f

        for (idx in 0 until 8) {
            val ch = settings.colorMix[idx]
            if (ch.hueShift == 0 && ch.satShift == 0 && ch.lumShift == 0) continue
            val sF = ch.satShift / 50f
            val lF = ch.lumShift / 50f
            val hF = ch.hueShift / 50f

            rScale += sF * 0.45f * CH_R[idx]
            gScale += sF * 0.45f * CH_G[idx]
            bScale += sF * 0.45f * CH_B[idx]

            rOff += lF * 46f * CH_R[idx]
            gOff += lF * 46f * CH_G[idx]
            bOff += lF * 46f * CH_B[idx]

            rgCross += hF * 0.35f * CH_R[idx]
            gbCross += hF * 0.35f * CH_G[idx]
            brCross += hF * 0.35f * CH_B[idx]
        }

        val mixMatrix = ColorMatrix(floatArrayOf(
            rScale.coerceIn(0.25f, 2.0f), rgCross.coerceIn(-0.6f, 0.6f), (-brCross).coerceIn(-0.6f, 0.6f), 0f, rOff,
            (-rgCross).coerceIn(-0.6f, 0.6f), gScale.coerceIn(0.25f, 2.0f), gbCross.coerceIn(-0.6f, 0.6f), 0f, gOff,
            brCross.coerceIn(-0.6f, 0.6f), (-gbCross).coerceIn(-0.6f, 0.6f), bScale.coerceIn(0.25f, 2.0f), 0f, bOff,
            0f, 0f, 0f, 1f, 0f
        ))
        result.postConcat(mixMatrix)

        val contrastScale = (1f + settings.contrast / 100f).coerceIn(0.5f, 1.7f)
        val brightnessOffset = settings.brightness * 1.8f
        val translate = (-0.5f * contrastScale + 0.5f) * 255f + brightnessOffset
        val cbMatrix = ColorMatrix(floatArrayOf(
            contrastScale, 0f, 0f, 0f, translate,
            0f, contrastScale, 0f, 0f, translate,
            0f, 0f, contrastScale, 0f, translate,
            0f, 0f, 0f, 1f, 0f
        ))
        result.postConcat(cbMatrix)

        if (settings.warmth != 0) {
            val w = settings.warmth / 50f
            val warmMatrix = ColorMatrix(floatArrayOf(
                1f + w * 0.14f, 0f, 0f, 0f, w * 10f,
                0f, 1f + w * 0.04f, 0f, 0f, w * 2f,
                0f, 0f, 1f - w * 0.14f, 0f, -w * 10f,
                0f, 0f, 0f, 1f, 0f
            ))
            result.postConcat(warmMatrix)
        }

        applyWheelToMatrix(result, settings.shadowsWheel, 0)
        applyWheelToMatrix(result, settings.midtonesWheel, 1)
        applyWheelToMatrix(result, settings.highlightsWheel, 2)
        applyWheelToMatrix(result, settings.globalWheel, 3)

        return result
    }

    private fun applyWheelToMatrix(target: ColorMatrix, wheel: ColorWheelState, mode: Int) {
        if (wheel.sat <= 0.005f && wheel.luminance == 0) return
        val rgb = Color.HSVToColor(floatArrayOf(wheel.hue, 1f, 1f))
        val rN = (Color.red(rgb) / 255f) - 0.5f
        val gN = (Color.green(rgb) / 255f) - 0.5f
        val bN = (Color.blue(rgb) / 255f) - 0.5f
        val s = wheel.sat.coerceIn(0f, 1f)
        val lum = wheel.luminance.toFloat()

        val mat = when (mode) {
            0 -> ColorMatrix(floatArrayOf(
                1f, 0f, 0f, 0f, rN * s * 65f + lum * 0.7f,
                0f, 1f, 0f, 0f, gN * s * 65f + lum * 0.7f,
                0f, 0f, 1f, 0f, bN * s * 65f + lum * 0.7f,
                0f, 0f, 0f, 1f, 0f
            ))
            1 -> ColorMatrix(floatArrayOf(
                1f + rN * s * 0.25f, 0f, 0f, 0f, rN * s * 28f + lum * 0.9f,
                0f, 1f + gN * s * 0.25f, 0f, 0f, gN * s * 28f + lum * 0.9f,
                0f, 0f, 1f + bN * s * 0.25f, 0f, bN * s * 28f + lum * 0.9f,
                0f, 0f, 0f, 1f, 0f
            ))
            2 -> ColorMatrix(floatArrayOf(
                1f + rN * s * 0.45f, 0f, 0f, 0f, lum * 0.75f,
                0f, 1f + gN * s * 0.45f, 0f, 0f, lum * 0.75f,
                0f, 0f, 1f + bN * s * 0.45f, 0f, lum * 0.75f,
                0f, 0f, 0f, 1f, 0f
            ))
            else -> ColorMatrix(floatArrayOf(
                1f + rN * s * 0.30f, 0f, 0f, 0f, rN * s * 32f + lum * 1.2f,
                0f, 1f + gN * s * 0.30f, 0f, 0f, gN * s * 32f + lum * 1.2f,
                0f, 0f, 1f + bN * s * 0.30f, 0f, bN * s * 32f + lum * 1.2f,
                0f, 0f, 0f, 1f, 0f
            ))
        }
        target.postConcat(mat)
    }

    private fun applyColorMixPixels(src: Bitmap, settings: CameraSettings): Bitmap {
        val hasMix = settings.colorMix.any { it.hueShift != 0 || it.satShift != 0 || it.lumShift != 0 }
        if (!hasMix) return src
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)
        val hsv = FloatArray(3)
        for (i in pix.indices) {
            val c = pix[i]
            Color.colorToHSV(c, hsv)
            val pxHue = hsv[0]
            var hueDelta = 0f; var satDelta = 0f; var lumDelta = 0f
            for (chIdx in 0 until 8) {
                val ch = settings.colorMix[chIdx]
                if (ch.hueShift == 0 && ch.satShift == 0 && ch.lumShift == 0) continue
                var dist = abs(pxHue - CHANNEL_HUES[chIdx])
                if (dist > 180f) dist = 360f - dist
                val band = if (chIdx == 0 || chIdx == 1) 30f else 42f
                if (dist < band) {
                    val weight = (1f - dist / band) * hsv[1]
                    hueDelta += (ch.hueShift / 50f) * 35f * weight
                    satDelta += (ch.satShift / 50f) * 0.78f * weight
                    lumDelta += (ch.lumShift / 50f) * 0.45f * weight
                }
            }
            if (hueDelta != 0f || satDelta != 0f || lumDelta != 0f) {
                hsv[0] = ((hsv[0] + hueDelta) % 360f + 360f) % 360f
                hsv[1] = (hsv[1] + satDelta).coerceIn(0f, 1f)
                hsv[2] = (hsv[2] + lumDelta).coerceIn(0f, 1f)
                pix[i] = Color.HSVToColor(Color.alpha(c), hsv)
            }
        }
        return Bitmap.createBitmap(pix, w, h, Bitmap.Config.ARGB_8888)
    }

    fun applyColorGrading(src: Bitmap, settings: CameraSettings): Bitmap {
        val output = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(buildColorMatrix(settings))
        }
        canvas.drawBitmap(src, 0f, 0f, paint)
        val mixed = applyColorMixPixels(output, settings)
        if (mixed != output) output.recycle()
        return if (settings.sharpness > 0) {
            val sharpened = ImageUtils.applySharpness(mixed, settings.sharpness)
            if (sharpened != mixed) mixed.recycle()
            sharpened
        } else mixed
    }
}
