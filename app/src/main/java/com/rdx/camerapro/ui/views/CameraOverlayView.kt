package com.rdx.camerapro.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

class CameraOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var gridMode: Int = 1 // 0=Off, 1=3x3, 2=Golden, 3=Crosshair
        set(value) {
            field = value
            invalidate()
        }

    var showHistogram: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    var showZebra: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    var histogramData: FloatArray = FloatArray(32)
        set(value) {
            field = value
            if (showHistogram) postInvalidate()
        }

    var overexposedFraction: Float = 0f
        set(value) {
            field = value
            if (showZebra) postInvalidate()
        }

    private var focusPoint: PointF? = null
    private var focusLocked: Boolean = false
    private val hideFocusRunnable = Runnable {
        focusPoint = null
        invalidate()
    }

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(115, 255, 255, 255)
        strokeWidth = 1.5f
        style = Paint.Style.STROKE
    }

    private val focusPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F5A623")
        strokeWidth = 3f
        style = Paint.Style.STROKE
    }

    private val histBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(150, 12, 12, 16)
        style = Paint.Style.FILL
    }

    private val histBarPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(220, 0, 212, 255)
        style = Paint.Style.FILL
    }

    private val zebraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(70, 255, 59, 48)
        strokeWidth = 3f
        style = Paint.Style.STROKE
    }

    fun showFocusRing(x: Float, y: Float, locked: Boolean) {
        removeCallbacks(hideFocusRunnable)
        focusPoint = PointF(x, y)
        focusLocked = locked
        focusPaint.color = if (locked) Color.parseColor("#FF3B30") else Color.parseColor("#F5A623")
        invalidate()
        if (!locked) {
            postDelayed(hideFocusRunnable, 1800L)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()

        // 1. Grid lines
        when (gridMode) {
            1 -> { // 3x3 Rule of thirds
                canvas.drawLine(w / 3f, 0f, w / 3f, h, gridPaint)
                canvas.drawLine(2f * w / 3f, 0f, 2f * w / 3f, h, gridPaint)
                canvas.drawLine(0f, h / 3f, w, h / 3f, gridPaint)
                canvas.drawLine(0f, 2f * h / 3f, w, 2f * h / 3f, gridPaint)
            }
            2 -> { // Golden ratio
                val g1 = 0.382f
                val g2 = 0.618f
                canvas.drawLine(w * g1, 0f, w * g1, h, gridPaint)
                canvas.drawLine(w * g2, 0f, w * g2, h, gridPaint)
                canvas.drawLine(0f, h * g1, w, h * g1, gridPaint)
                canvas.drawLine(0f, h * g2, w, h * g2, gridPaint)
            }
            3 -> { // Crosshair
                val cx = w / 2f
                val cy = h / 2f
                canvas.drawLine(cx - 48f, cy, cx + 48f, cy, gridPaint)
                canvas.drawLine(cx, cy - 48f, cx, cy + 48f, gridPaint)
                canvas.drawCircle(cx, cy, 18f, gridPaint)
            }
        }

        // 2. Zebra warning stripes along top border when highlights clip
        if (showZebra && overexposedFraction > 0.04f) {
            val stripeStep = 22f
            val alpha = (overexposedFraction * 450f).toInt().coerceIn(50, 140)
            zebraPaint.color = Color.argb(alpha, 255, 59, 48)
            var x = -h * 0.25f
            while (x < w + 40f) {
                canvas.drawLine(x, 0f, x + 56f, 56f, zebraPaint)
                x += stripeStep
            }
        }

        // 3. Live Histogram (top-right compact DSLR box)
        if (showHistogram && histogramData.isNotEmpty()) {
            val hw = 210f
            val hh = 86f
            val left = w - hw - 24f
            val top = 265f
            val rect = RectF(left, top, left + hw, top + hh)
            canvas.drawRoundRect(rect, 10f, 10f, histBgPaint)

            val pad = 8f
            val barW = (hw - pad * 2f) / histogramData.size
            for (i in histogramData.indices) {
                val barH = histogramData[i].coerceIn(0f, 1f) * (hh - pad * 2f)
                val bx = left + pad + i * barW
                canvas.drawRect(bx, top + hh - pad - barH, bx + barW - 1f, top + hh - pad, histBarPaint)
            }
        }

        // 4. Focus ring
        focusPoint?.let { pt ->
            val r = 56f
            canvas.drawCircle(pt.x, pt.y, r, focusPaint)
            canvas.drawCircle(pt.x, pt.y, 6f, focusPaint)
            if (focusLocked) {
                val lockPath = Path().apply {
                    addRect(pt.x - 10f, pt.y - r - 20f, pt.x + 10f, pt.y - r - 4f, Path.Direction.CW)
                }
                canvas.drawPath(lockPath, focusPaint)
            }
        }
    }
}
