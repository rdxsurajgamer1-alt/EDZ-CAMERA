package com.rdx.camerapro.processing

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import com.rdx.camerapro.camera.CameraSettings
import com.rdx.camerapro.camera.ColorFilterPreset

object ColorGradingEngine {

    fun buildColorMatrix(settings: CameraSettings): ColorMatrix {
        val result = ColorMatrix()
        val intensity = (settings.filterIntensity / 100f).coerceIn(0f, 1f)

        // Preset base matrix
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

        // Blend identity -> presetMatrix by intensity
        val identity = ColorMatrix().array
        val target = presetMatrix.array
        val blended = FloatArray(20)
        for (i in 0 until 20) {
            blended[i] = identity[i] + (target[i] - identity[i]) * intensity
        }
        result.set(blended)

        // Saturation (-50..50 -> 0.5..1.5)
        val sat = (1f + settings.saturation / 50f).coerceIn(0f, 2f)
        val satMatrix = ColorMatrix()
        satMatrix.setSaturation(sat)
        result.postConcat(satMatrix)

        // Contrast & Brightness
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

        // Warmth (-50..50)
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

        return result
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
        } else {
            output
        }
    }
}
