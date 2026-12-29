package com.rdx.camerapro.ui.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import kotlin.math.abs

class LevelIndicatorView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var rollDegrees: Float = 0f
        set(value) {
            field = value.coerceIn(-45f, 45f)
            invalidate()
        }

    private val refPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(120, 255, 255, 255)
        strokeWidth = 2.5f
    }

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#34C759")
        strokeWidth = 4f
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val half = width * 0.32f

        // Static reference ticks
        canvas.drawLine(cx - half - 18f, cy, cx - half, cy, refPaint)
        canvas.drawLine(cx + half, cy, cx + half + 18f, cy, refPaint)

        val isLevel = abs(rollDegrees) < 2.2f
        barPaint.color = if (isLevel) Color.parseColor("#34C759") else Color.parseColor("#F5A623")

        canvas.save()
        canvas.rotate(-rollDegrees, cx, cy)
        canvas.drawLine(cx - half * 0.85f, cy, cx + half * 0.85f, cy, barPaint)
        canvas.drawCircle(cx, cy, 5f, barPaint)
        canvas.restore()
    }
}
