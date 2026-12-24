package com.chopchop.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.SeekBar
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

    init {
        isClickable = true
        isFocusable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val left = paddingLeft.toFloat()
        val top = paddingTop.toFloat()
        val right = (width - paddingRight).toFloat()
        val bottom = (height - paddingBottom).toFloat()
        val w = right - left
        val h = bottom - top
        if (w <= 0f || h <= 0f) return

        val radius = 10f * density
        trackRect.set(left, top, right, bottom)
        canvas.drawRoundRect(trackRect, radius, radius, trackPaint)

        val fraction = (progress - minValue).toFloat() / (maxValue - minValue).toFloat()
        val minCapsule = (h * 0.9f).coerceAtMost(w)
        val fillW = (minCapsule + fraction * (w - minCapsule)).coerceIn(minCapsule, w)
        fillRect.set(left, top, left + fillW, bottom)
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

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = SeekBar::class.java.name
        info.rangeInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            AccessibilityNodeInfo.RangeInfo(
                AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT,
                minValue.toFloat(),
                maxValue.toFloat(),
                progress.toFloat()
            )
        } else {
            @Suppress("DEPRECATION")
            AccessibilityNodeInfo.RangeInfo.obtain(
                AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT,
                minValue.toFloat(),
                maxValue.toFloat(),
                progress.toFloat()
            )
        }
        if (isEnabled) {
            if (progress < maxValue) {
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
            }
            if (progress > minValue) {
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
            }
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS)
        }
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        if (super.performAccessibilityAction(action, arguments)) return true
        if (!isEnabled) return false
        val step = ((maxValue - minValue) / 20).coerceAtLeast(1)
        val target = when (action) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> (progress + step).coerceIn(minValue, maxValue)
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> (progress - step).coerceIn(minValue, maxValue)
            AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id -> {
                val raw = arguments?.getFloat(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE,
                    progress.toFloat()
                ) ?: return false
                raw.roundToInt().coerceIn(minValue, maxValue)
            }
            else -> return false
        }
        if (target != progress) {
            progress = target
            listener?.onChanged(target, true)
            listener?.onDragFinished(target)
            sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_SELECTED)
        }
        return true
    }

    private fun updateFromX(x: Float) {
        val left = paddingLeft.toFloat()
        val w = (width - paddingLeft - paddingRight).toFloat()
        if (w <= 0f) return
        val t = ((x - left) / w).coerceIn(0f, 1f)
        val next = (minValue + t * (maxValue - minValue)).roundToInt().coerceIn(minValue, maxValue)
        if (next != progress) {
            progress = next
            listener?.onChanged(next, true)
        }
    }
}
