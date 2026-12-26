package com.chopchop.app.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import com.chopchop.app.R
import kotlin.math.roundToInt

/**
 * Optical flashlight-lens circular power button (Option C):
 * - Thick chamfered metallic bezel that catches warm golden rim-light when ON.
 * - Deep smoked optical glass lens with a curved top specular glass reflection.
 * - Radiant LED core that expands from the center outward when ignited, with crisp ⏻ symbol.
 * - Tactile physical depression + cast shadow + seamless ambient halo + expanding pulse ring.
 */
class TorchPowerButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var onToggleListener: (() -> Unit)? = null

    private var torchOn: Boolean = false
    private var litProgress: Float = 0f
    private var pressProgress: Float = 0f // 0 = resting, 1 = fully depressed
    private var pulseProgress: Float = 1f // 0..1 expanding ring
    private var isPressedInside: Boolean = false

    private var litAnimator: ValueAnimator? = null
    private var pressAnimator: ValueAnimator? = null
    private var pulseAnimator: ValueAnimator? = null

    private val density = resources.displayMetrics.density
    private val lensClipPath = Path()
    private val iconArcRect = RectF()
    private val bezelSheenRect = RectF()
    private val glassGlareRect = RectF()

    private var cx = 0f
    private var cy = 0f
    private var bezelRadius = 0f
    private var lensRadius = 0f

    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pulseRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.8f * density
    }
    private val dropShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bezelOffPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bezelOnPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bezelBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.1f * density
    }
    private val bezelSheenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 1.4f * density
    }
    private val lensDarkPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lensCorePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lensRimShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.4f * density
        color = Color.argb(165, 0, 0, 0)
    }
    private val glassGlarePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val iconShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 2.6f * density
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 2.6f * density
    }

    init {
        isClickable = true
        isFocusable = true
        updateContentDescription()
    }

    fun setTorchOn(on: Boolean, animate: Boolean) {
        if (torchOn == on && (animate || litProgress == if (on) 1f else 0f)) return
        val turnedOn = on && !torchOn
        torchOn = on
        updateContentDescription()

        val target = if (on) 1f else 0f
        litAnimator?.cancel()
        if (!animate) {
            litProgress = target
            pulseProgress = 1f
            invalidate()
            return
        }

        litAnimator = ValueAnimator.ofFloat(litProgress, target).apply {
            duration = if (on) 280L else 210L
            interpolator = DecelerateInterpolator(1.8f)
            addUpdateListener {
                litProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }

        if (turnedOn) {
            pulseAnimator?.cancel()
            pulseProgress = 0f
            pulseAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 460L
                interpolator = DecelerateInterpolator(1.7f)
                addUpdateListener {
                    pulseProgress = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }
    }

    override fun onDetachedFromWindow() {
        litAnimator?.cancel()
        pressAnimator?.cancel()
        pulseAnimator?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        cx = w * 0.5f
        cy = h * 0.5f
        val minDim = minOf(w, h).toFloat()
        bezelRadius = minDim * 0.32f
        lensRadius = minDim * 0.268f

        lensClipPath.reset()
        lensClipPath.addCircle(cx, cy, lensRadius, Path.Direction.CW)

        val sheenR = bezelRadius - 1.2f * density
        bezelSheenRect.set(cx - sheenR, cy - sheenR, cx + sheenR, cy + sheenR)

        glassGlareRect.set(
            cx - lensRadius * 0.72f,
            cy - lensRadius * 0.88f,
            cx + lensRadius * 0.72f,
            cy - lensRadius * 0.14f
        )

        val iconR = lensRadius * 0.37f
        iconArcRect.set(cx - iconR, cy - iconR, cx + iconR, cy + iconR)

        rebuildShaders()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (bezelRadius <= 0f) return

        // 1. Seamless warm ambient bloom behind the lens when ON
        if (litProgress > 0.01f) {
            haloPaint.alpha = (litProgress * 255f).roundToInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, bezelRadius * 1.52f, haloPaint)
        }

        // 2. Expanding luminous pulse ring on activation
        if (pulseProgress < 0.99f) {
            val ringRadius = bezelRadius * (1.0f + pulseProgress * 0.40f)
            val ringAlpha = ((1f - pulseProgress) * (1f - pulseProgress) * 195f).roundToInt()
            pulseRingPaint.color = Color.argb(ringAlpha.coerceIn(0, 255), 255, 224, 138)
            canvas.drawCircle(cx, cy, ringRadius, pulseRingPaint)
        }

        // 3. Physical press depression & collapsing drop shadow
        val scale = 1f - pressProgress * 0.065f
        val offsetY = (pressProgress - 0.15f) * 2.4f * density
        val shadowOffsetY = (1f - pressProgress) * 4.5f * density + 1.5f * density

        dropShadowPaint.alpha = ((1f - pressProgress * 0.50f) * 210f).roundToInt().coerceIn(0, 255)
        canvas.drawCircle(cx, cy + shadowOffsetY, bezelRadius * scale * 1.04f, dropShadowPaint)

        canvas.save()
        canvas.translate(0f, offsetY)
        canvas.scale(scale, scale, cx, cy)

        // 4. Thick chamfered metallic bezel
        canvas.drawCircle(cx, cy, bezelRadius, bezelOffPaint)
        if (litProgress > 0.01f) {
            bezelOnPaint.alpha = (litProgress * 255f).roundToInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, bezelRadius, bezelOnPaint)
        }
        bezelBorderPaint.color = blendColor(
            Color.parseColor("#474A5A"),
            Color.parseColor("#88FFE49C"),
            litProgress
        )
        canvas.drawCircle(cx, cy, bezelRadius, bezelBorderPaint)

        bezelSheenPaint.color = Color.argb(
            (55 + litProgress * 85).roundToInt().coerceIn(0, 255),
            255,
            246,
            215
        )
        canvas.drawArc(bezelSheenRect, 200f, 115f, false, bezelSheenPaint)

        // 5. Smoked optical glass lens + expanding radiant LED core
        canvas.save()
        canvas.clipPath(lensClipPath)

        canvas.drawCircle(cx, cy, lensRadius, lensDarkPaint)

        if (litProgress > 0.01f) {
            val coreScale = 0.35f + 0.65f * litProgress
            lensCorePaint.alpha = (litProgress * 255f).roundToInt().coerceIn(0, 255)
            canvas.save()
            canvas.scale(coreScale, coreScale, cx, cy)
            canvas.drawCircle(cx, cy, lensRadius * 1.02f, lensCorePaint)
            canvas.restore()
        }

        // Curved optical glass dome specular reflection near top
        canvas.drawOval(glassGlareRect, glassGlarePaint)

        // Inner recessed shadow around glass perimeter
        canvas.drawCircle(cx, cy, lensRadius - 0.6f * density, lensRimShadowPaint)

        canvas.restore()

        // 6. Crisp ⏻ power symbol centered over the optical lens
        val stemTop = iconArcRect.top - 2.6f * density
        val stemBottom = cy - 0.8f * density

        iconShadowPaint.color = if (litProgress > 0.5f) {
            Color.argb((litProgress * 95f).roundToInt(), 255, 248, 220)
        } else {
            Color.argb(((1f - litProgress) * 150f).roundToInt(), 0, 0, 0)
        }
        canvas.save()
        canvas.translate(0f, 1.0f * density)
        canvas.drawArc(iconArcRect, -55f, 290f, false, iconShadowPaint)
        canvas.drawLine(cx, stemTop, cx, stemBottom, iconShadowPaint)
        canvas.restore()

        iconPaint.color = blendColor(
            Color.parseColor("#9B9DAB"),
            Color.parseColor("#19130A"),
            litProgress
        )
        canvas.drawArc(iconArcRect, -55f, 290f, false, iconPaint)
        canvas.drawLine(cx, stemTop, cx, stemBottom, iconPaint)

        canvas.restore()
    }

    private fun rebuildShaders() {
        if (bezelRadius <= 0f || lensRadius <= 0f) return

        haloPaint.shader = RadialGradient(
            cx,
            cy,
            (bezelRadius * 1.52f).coerceAtLeast(1f),
            intArrayOf(
                Color.argb(105, 242, 201, 107),
                Color.argb(34, 255, 162, 34),
                Color.TRANSPARENT
            ),
            floatArrayOf(0.42f, 0.70f, 0.98f),
            Shader.TileMode.CLAMP
        )

        dropShadowPaint.shader = RadialGradient(
            cx,
            cy,
            (bezelRadius * 1.08f).coerceAtLeast(1f),
            intArrayOf(Color.argb(220, 0, 0, 0), Color.argb(95, 0, 0, 0), Color.TRANSPARENT),
            floatArrayOf(0.72f, 0.88f, 1f),
            Shader.TileMode.CLAMP
        )

        bezelOffPaint.shader = LinearGradient(
            cx - bezelRadius * 0.7f,
            cy - bezelRadius * 0.7f,
            cx + bezelRadius * 0.7f,
            cy + bezelRadius * 0.7f,
            intArrayOf(
                Color.parseColor("#3E4150"),
                Color.parseColor("#1B1C24"),
                Color.parseColor("#2C2E3B")
            ),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )

        bezelOnPaint.shader = LinearGradient(
            cx - bezelRadius * 0.7f,
            cy - bezelRadius * 0.7f,
            cx + bezelRadius * 0.7f,
            cy + bezelRadius * 0.7f,
            intArrayOf(
                Color.parseColor("#62563D"),
                Color.parseColor("#23201B"),
                Color.parseColor("#473E2D")
            ),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )

        lensDarkPaint.shader = RadialGradient(
            cx,
            cy,
            lensRadius.coerceAtLeast(1f),
            intArrayOf(
                Color.parseColor("#1D1F28"),
                Color.parseColor("#0D0E13"),
                Color.parseColor("#07080B")
            ),
            floatArrayOf(0f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )

        lensCorePaint.shader = RadialGradient(
            cx,
            cy,
            (lensRadius * 1.02f).coerceAtLeast(1f),
            intArrayOf(
                Color.parseColor("#FFFEF2"),
                Color.parseColor("#FFD866"),
                Color.parseColor("#E5961C"),
                Color.parseColor("#6E3B06")
            ),
            floatArrayOf(0f, 0.36f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )

        glassGlarePaint.shader = LinearGradient(
            cx,
            glassGlareRect.top,
            cx,
            glassGlareRect.bottom,
            Color.argb(66, 255, 255, 255),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
    }

    private fun isInsideHitCircle(x: Float, y: Float): Boolean {
        val dx = x - cx
        val dy = y - cy
        val hitR = (bezelRadius * 1.18f).coerceAtLeast(24f * density)
        return dx * dx + dy * dy <= hitR * hitR
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!isInsideHitCircle(event.x, event.y)) return false
                isPressedInside = true
                animatePressTo(1f, durationMs = 85L, overshoot = false)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!isPressedInside && pressProgress == 0f) return false
                val inside = isInsideHitCircle(event.x, event.y)
                if (inside != isPressedInside) {
                    isPressedInside = inside
                    animatePressTo(
                        target = if (inside) 1f else 0f,
                        durationMs = if (inside) 85L else 180L,
                        overshoot = false
                    )
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val inside = isPressedInside && isInsideHitCircle(event.x, event.y)
                isPressedInside = false
                if (inside) {
                    animatePressTo(0f, durationMs = 280L, overshoot = true)
                    performClick()
                } else if (pressProgress > 0f) {
                    animatePressTo(0f, durationMs = 180L, overshoot = false)
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                isPressedInside = false
                animatePressTo(0f, durationMs = 180L, overshoot = false)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        super.performClick()
        onToggleListener?.invoke()
        return true
    }

    private fun animatePressTo(target: Float, durationMs: Long, overshoot: Boolean) {
        pressAnimator?.cancel()
        pressAnimator = ValueAnimator.ofFloat(pressProgress, target).apply {
            duration = durationMs
            interpolator = if (overshoot) OvershootInterpolator(2.4f) else DecelerateInterpolator()
            addUpdateListener {
                pressProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun updateContentDescription() {
        contentDescription = context.getString(
            if (torchOn) R.string.a11y_power_turn_off else R.string.a11y_power_turn_on
        )
    }

    private fun blendColor(from: Int, to: Int, ratio: Float): Int {
        val t = ratio.coerceIn(0f, 1f)
        val a = (Color.alpha(from) + (Color.alpha(to) - Color.alpha(from)) * t).roundToInt()
        val r = (Color.red(from) + (Color.red(to) - Color.red(from)) * t).roundToInt()
        val g = (Color.green(from) + (Color.green(to) - Color.green(from)) * t).roundToInt()
        val b = (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * t).roundToInt()
        return Color.argb(a, r, g, b)
    }
}
