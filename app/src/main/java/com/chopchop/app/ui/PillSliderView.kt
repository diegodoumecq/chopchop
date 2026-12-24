package com.chopchop.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.roundToInt

/**
 * Tactile pill-bar slider in the Obsidian palette (replaces stock blue SeekBar).
 */
class PillSliderView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    interface Listener {
        fun onChanged(value: Int, fromUser: Boolean)
        fun onDragFinished(value: Int)
    }

    var listener: Listener? = null

    var minValue: Int = 0
        set(value) {
            field = value
            progress = progress.coerceIn(minValue, maxValue)
        }

    var maxValue: Int = 100
        set(value) {
            field = value.coerceAtLeast(minValue + 1)
            progress = progress.coerceIn(minValue, maxValue)
        }

    var progress: Int = 50
        set(value) {
            val clamped = value.coerceIn(minValue, maxValue)
            if (field != clamped) {
                field = clamped
                invalidate()
            }
        }

    private val density = resources.displayMetrics.density
    private val trackRect = RectF()
    private val fillRect = RectF()
    private var isDragging = false

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#23232A")
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E4E4DE")
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val radius = 10f * density
        trackRect.set(0f, 0f, w, h)
        canvas.drawRoundRect(trackRect, radius, radius, trackPaint)

        val fraction = (progress - minValue).toFloat() / (maxValue - minValue).toFloat()
        val minCapsule = (h * 0.9f).coerceAtMost(w)
        val fillW = (minCapsule + fraction * (w - minCapsule)).coerceIn(minCapsule, w)
        fillRect.set(0f, 0f, fillW, h)
        canvas.drawRoundRect(fillRect, radius, radius, fillPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isDragging = true
                parent?.requestDisallowInterceptTouchEvent(true)
                updateFromX(event.x)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (isDragging) {
                    updateFromX(event.x)
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (isDragging) {
                    isDragging = false
                    parent?.requestDisallowInterceptTouchEvent(false)
                    listener?.onDragFinished(progress)
                    if (event.actionMasked == MotionEvent.ACTION_UP) {
                        performClick()
                    }
                    return true
                }
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean = super.performClick()

    private fun updateFromX(x: Float) {
        val w = width.toFloat()
        if (w <= 0f) return
        val t = (x / w).coerceIn(0f, 1f)
        val next = (minValue + t * (maxValue - minValue)).roundToInt().coerceIn(minValue, maxValue)
        if (next != progress) {
            progress = next
            listener?.onChanged(next, true)
        }
    }
}
