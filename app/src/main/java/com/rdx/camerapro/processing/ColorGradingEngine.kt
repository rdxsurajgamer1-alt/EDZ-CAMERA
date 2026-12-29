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

object ColorGradingEngine {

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
        for (i in 0 until 20) {
            blended[i] = identity[i] + (target[i] - identity[i]) * intensity
        }
        result.set(blended)

        val sat = (1f + settings.saturation / 50f).coerceIn(0f, 2f)
        val satMatrix = ColorMatrix()
        satMatrix.setSaturation(sat)
        result.postConcat(satMatrix)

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

    fun applyColorGrading(src: Bitmap, settings: CameraSettings): Bitmap {
        val output = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(buildColorMatrix(settings))
        }
        canvas.drawBitmap(src, 0f, 0f, paint)
        return if (settings.sharpness > 0) {
            val sharpened = ImageUtils.applySharpness(output, settings.sharpness)
            if (sharpened != output) output.recycle()
            sharpened
        } else output
    }
}
