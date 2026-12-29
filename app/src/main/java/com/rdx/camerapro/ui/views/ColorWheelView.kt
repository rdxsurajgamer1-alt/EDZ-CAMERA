package com.rdx.camerapro.ui.views

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

class ColorWheelView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var hue: Float = 0f
        private set
    var saturation: Float = 0f
        private set

    var onColorChanged: ((hue: Float, sat: Float) -> Unit)? = null

    private val wheelPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val satOverlayPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(80, 255, 255, 255)
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    private val handleOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 5f
    }
    private val handleInnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val handleShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(110, 0, 0, 0)
        style = Paint.Style.STROKE
        strokeWidth = 8f
    }

    private var cx = 0f
    private var cy = 0f
    private var radius = 0f

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        cx = w / 2f
        cy = h / 2f
        radius = min(w, h) / 2f - 14f
        if (radius > 0f) {
            val colors = intArrayOf(
                Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN,
                Color.BLUE, Color.MAGENTA, Color.RED
            )
            wheelPaint.shader = SweepGradient(cx, cy, colors, null)
            satOverlayPaint.shader = RadialGradient(
                cx, cy, radius,
                Color.WHITE, Color.TRANSPARENT,
                Shader.TileMode.CLAMP
            )
        }
    }

    fun setHueSat(newHue: Float, newSat: Float) {
        hue = ((newHue % 360f) + 360f) % 360f
        saturation = newSat.coerceIn(0f, 1f)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (radius <= 0f) return
        canvas.drawCircle(cx, cy, radius, wheelPaint)
        canvas.drawCircle(cx, cy, radius, satOverlayPaint)
        canvas.drawCircle(cx, cy, radius, borderPaint)

        val angleRad = Math.toRadians(hue.toDouble())
        val dist = saturation * radius
        val hx = cx + (cos(angleRad) * dist).toFloat()
        val hy = cy + (sin(angleRad) * dist).toFloat()

        canvas.drawCircle(hx, hy, 18f, handleShadowPaint)
        canvas.drawCircle(hx, hy, 18f, handleOuterPaint)
        canvas.drawCircle(hx, hy, 4f, handleInnerPaint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (radius <= 0f) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val dx = event.x - cx
                val dy = event.y - cy
                val dist = hypot(dx, dy)
                saturation = (dist / radius).coerceIn(0f, 1f)
                var angle = atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI
                if (angle < 0) angle += 360.0
                hue = angle.toFloat()
                invalidate()
                onColorChanged?.invoke(hue, saturation)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
