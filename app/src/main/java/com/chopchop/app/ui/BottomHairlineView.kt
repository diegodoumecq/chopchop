package com.chopchop.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.roundToInt

/**
 * Edge-to-edge minimal hairline divider that dips in a concave arc beneath the
 * centered power button (G.03) and illuminates the active tab's half in warm amber (G.07).
 */
class BottomHairlineView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val hairlinePath = Path()

    private val leftActivePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.25f * density
        strokeCap = Paint.Cap.ROUND
    }
    private val rightActivePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.25f * density
        strokeCap = Paint.Cap.ROUND
    }

    // 0f = left tab (Control) active, 1f = right tab (Settings) active
    private var tabProgress = 0f

    fun setTabProgress(progress: Float) {
        val clamped = progress.coerceIn(0f, 1f)
        if (tabProgress != clamped) {
            tabProgress = clamped
            invalidate()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return

        val widthF = w.toFloat()
        val cx = widthF * 0.5f
        val lineY = (h * 0.44f).coerceAtLeast(18f * density)
        val shoulder = (54f * density).coerceAtMost(cx * 0.65f)
        val ctrlX = shoulder * 0.72f
        val dipDepth = (38f * density).coerceAtMost(h - lineY - 3f * density)

        hairlinePath.reset()
        hairlinePath.moveTo(0f, lineY)
        hairlinePath.lineTo(cx - shoulder, lineY)
        hairlinePath.cubicTo(
            cx - ctrlX,
            lineY,
            cx - ctrlX + 2f * density,
            lineY + dipDepth,
            cx,
            lineY + dipDepth
        )
        hairlinePath.cubicTo(
            cx + ctrlX - 2f * density,
            lineY + dipDepth,
            cx + ctrlX,
            lineY,
            cx + shoulder,
            lineY
        )
        hairlinePath.lineTo(widthF, lineY)

        val neutral = Color.parseColor("#2A2A33")
        val warmEdge = Color.argb(56, 242, 201, 107)
        val warmPeak = Color.parseColor("#F2C96B")
        val warmMid = Color.parseColor("#6E5D3B")

        leftActivePaint.shader = LinearGradient(
            0f,
            lineY,
            widthF,
            lineY,
            intArrayOf(warmEdge, warmPeak, warmMid, neutral, neutral),
            floatArrayOf(0f, 0.27f, 0.45f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )

        rightActivePaint.shader = LinearGradient(
            0f,
            lineY,
            widthF,
            lineY,
            intArrayOf(neutral, neutral, warmMid, warmPeak, warmEdge),
            floatArrayOf(0f, 0.45f, 0.55f, 0.73f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (hairlinePath.isEmpty) return

        val leftAlpha = ((1f - tabProgress) * 255f).roundToInt().coerceIn(0, 255)
        if (leftAlpha > 0) {
            leftActivePaint.alpha = leftAlpha
            canvas.drawPath(hairlinePath, leftActivePaint)
        }

        val rightAlpha = (tabProgress * 255f).roundToInt().coerceIn(0, 255)
        if (rightAlpha > 0) {
            rightActivePaint.alpha = rightAlpha
            canvas.drawPath(hairlinePath, rightActivePaint)
        }
    }
}
