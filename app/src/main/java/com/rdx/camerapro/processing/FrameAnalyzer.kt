package com.rdx.camerapro.processing

import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy

data class FrameMetrics(
    val histogram: FloatArray, // 32 normalized bins
    val averageLuminance: Float, // 0..255
    val overexposedFraction: Float // 0..1
)

class FrameAnalyzer(
    private val onMetrics: (FrameMetrics) -> Unit
) : ImageAnalysis.Analyzer {

    private var lastUpdateMs = 0L

    override fun analyze(image: ImageProxy) {
        val now = System.currentTimeMillis()
        if (now - lastUpdateMs < 140L) {
            image.close()
            return
        }
        lastUpdateMs = now

        try {
            val yPlane = image.planes.firstOrNull()
            if (yPlane != null) {
                val buffer = yPlane.buffer
                val step = 16
                val bins = IntArray(32)
                var total = 0
                var sumLum = 0L
                var overexposed = 0

                val limit = buffer.remaining()
                var i = 0
                while (i < limit) {
                    val yVal = buffer.get(i).toInt() and 0xFF
                    bins[(yVal / 8).coerceIn(0, 31)]++
                    sumLum += yVal
                    if (yVal >= 242) overexposed++
                    total++
                    i += step
                }

                if (total > 0) {
                    val maxBin = bins.maxOrNull()?.coerceAtLeast(1) ?: 1
                    val norm = FloatArray(32) { idx -> bins[idx].toFloat() / maxBin }
                    onMetrics(
                        FrameMetrics(
                            histogram = norm,
                            averageLuminance = sumLum.toFloat() / total,
                            overexposedFraction = overexposed.toFloat() / total
                        )
                    )
                }
            }
        } catch (_: Exception) {
        } finally {
            image.close()
        }
    }
}
