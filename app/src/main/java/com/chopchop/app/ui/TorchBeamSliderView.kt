package com.chopchop.app.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.util.AttributeSet
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.DecelerateInterpolator
import android.widget.SeekBar
import androidx.core.content.ContextCompat
import com.chopchop.app.R
import kotlin.math.roundToInt

/**
 * Dedicated brightness slider built directly from the ChopChop icon vector assets:
 * - Renders the slim Obsidian phone profile (`ic_logo_phone` / `ic_logo_phone_off`),
 *   ambient background glow (`ic_launcher_background`), and curved axe-blade light beam
 *   (`ic_logo_beam`) at the icon's signature -18° tilt.
 * - Brightness (10%..100%) is always adjustable by sliding or tapping, even when the
 *   flashlight is OFF: when OFF, the preset beam length is rendered as a crisp dashed
 *   outline so the user can pre-tune brightness without turning on the LED.
 */
class TorchBeamSliderView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    companion object {
        const val MIN_PERCENT = 10
        const val MAX_PERCENT = 100

        private const val ICON_VIEWPORT = 108f
        private const val ICON_ROTATION_DEG = -18f
        private const val ICON_TRANSLATE_X = -1.5f
        private const val ICON_TRANSLATE_Y = 2.5f
        private const val LED_PIVOT_X = 44f
        private const val LED_PIVOT_Y = 43f
        private const val BEAM_TIP_X = 81f
        private const val BEAM_MIN_RADIUS = 11f
        private const val BEAM_MAX_RADIUS = 40f

        internal fun xToPercent(x: Float, startX: Float, endX: Float): Int {
            if (endX <= startX) return MAX_PERCENT
            val t = ((x - startX) / (endX - startX)).coerceIn(0f, 1f)
            return (MIN_PERCENT + t * (MAX_PERCENT - MIN_PERCENT)).roundToInt()
                .coerceIn(MIN_PERCENT, MAX_PERCENT)
        }

        internal fun percentToClipRadius(percent: Int): Float {
            val clamped = percent.coerceIn(MIN_PERCENT, MAX_PERCENT)
            val t = (clamped - MIN_PERCENT) / (MAX_PERCENT - MIN_PERCENT).toFloat()
            return BEAM_MIN_RADIUS + t * (BEAM_MAX_RADIUS - BEAM_MIN_RADIUS)
        }
    }

    interface Listener {
        fun onBrightnessChanged(percent: Int)
        fun onBrightnessFinished(percent: Int)
    }

    var listener: Listener? = null

    private var torchOnState: Boolean = false

    var isTorchOn: Boolean
        get() = torchOnState
        set(value) {
            if (torchOnState != value) {
                torchOnState = value
                animateBeamState(value)
                updateAccessibility()
            }
        }

    fun setTorchOnImmediate(on: Boolean) {
        beamAnimator?.cancel()
        val changed = torchOnState != on
        torchOnState = on
        beamAnimProgress = if (on) 1f else 0f
        if (changed) updateAccessibility()
        invalidate()
    }

    var brightnessPercent: Int = MAX_PERCENT
        set(value) {
            val clamped = value.coerceIn(MIN_PERCENT, MAX_PERCENT)
            if (field != clamped) {
                field = clamped
                updateAccessibility()
                invalidate()
            }
        }

    var supportsBrightness: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                isClickable = hasTorchHardware && value
                updateAccessibility()
                invalidate()
            }
        }

    var hasTorchHardware: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                isEnabled = value
                isClickable = value && supportsBrightness
                alpha = if (value) 1.0f else 0.45f
                updateAccessibility()
                invalidate()
            }
        }

    private val density = resources.displayMetrics.density
    private fun sp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)

    private val bgGlowDrawable: Drawable? =
        ContextCompat.getDrawable(context, R.drawable.ic_launcher_background)?.mutate()
    private val beamGhostDrawable: Drawable? =
        ContextCompat.getDrawable(context, R.drawable.ic_logo_beam)?.mutate()
    private val beamActiveDrawable: Drawable? =
        ContextCompat.getDrawable(context, R.drawable.ic_logo_beam)?.mutate()
    private val phoneLitDrawable: Drawable? =
        ContextCompat.getDrawable(context, R.drawable.ic_logo_phone)?.mutate()
    private val phoneOffDrawable: Drawable? =
        ContextCompat.getDrawable(context, R.drawable.ic_logo_phone_off)?.mutate()

    private val cardRect = RectF()
    private val cardClipPath = Path()
    private val beamClipPath = Path()
    private val axeOutlinePath = Path()
    private val dashedClipPath = Path()
    private val dashedResultPath = Path()

    private var iconLeft = 0f
    private var iconTop = 0f
    private var iconSize = 0f
    private var slideStartX = 0f
    private var slideEndX = 0f
    private var dashedCacheIconSize = -1f
    private var dashedCachePercent = -1

    private var isSliding = false
    private var beamAnimProgress = 0f
    private var beamAnimator: ValueAnimator? = null

    private val cardBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#0E1016")
    }
    private val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.25f * density
    }
    private val dashedFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#16FFFFFF")
    }
    private val dashedStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#8CA8A8B6")
        pathEffect = DashPathEffect(floatArrayOf(5f * density, 4.5f * density), 0f)
    }
    private val statusTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.RIGHT
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textSize = sp(18f)
        fontFeatureSettings = "tnum"
    }

    init {
        isClickable = true
        isFocusable = true
        updateAccessibility()
    }

    override fun onDetachedFromWindow() {
        beamAnimator?.cancel()
        super.onDetachedFromWindow()
    }

    private fun animateBeamState(targetOn: Boolean) {
        beamAnimator?.cancel()
        val target = if (targetOn) 1f else 0f
        beamAnimator = ValueAnimator.ofFloat(beamAnimProgress, target).apply {
            duration = if (targetOn) 240L else 190L
            interpolator = DecelerateInterpolator(1.8f)
            addUpdateListener {
                beamAnimProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val pad = 1.5f * density
        cardRect.set(pad, pad, w - pad, h - pad)
        val cornerR = 24f * density
        cardClipPath.reset()
        cardClipPath.addRoundRect(cardRect, cornerR, cornerR, Path.Direction.CW)

        iconSize = minOf(w * 1.18f, h * 1.24f)
        iconLeft = (w - iconSize) * 0.5f
        iconTop = (h - iconSize) * 0.5f

        val sizeInt = iconSize.roundToInt().coerceAtLeast(1)
        beamGhostDrawable?.setBounds(0, 0, sizeInt, sizeInt)
        beamActiveDrawable?.setBounds(0, 0, sizeInt, sizeInt)
        phoneLitDrawable?.setBounds(0, 0, sizeInt, sizeInt)
        phoneOffDrawable?.setBounds(0, 0, sizeInt, sizeInt)
        bgGlowDrawable?.setBounds(0, 0, w, h)

        val unit = iconSize / ICON_VIEWPORT
        slideStartX = iconLeft + (LED_PIVOT_X + ICON_TRANSLATE_X) * unit
        slideEndX = iconLeft + (BEAM_TIP_X + ICON_TRANSLATE_X) * unit

        // Precompute exact axe-head path in scaled icon coordinates for OFF dashed outline
        axeOutlinePath.reset()
        axeOutlinePath.moveTo(44f * unit, 40.4f * unit)
        axeOutlinePath.cubicTo(56f * unit, 37.8f * unit, 68f * unit, 31.5f * unit, 76f * unit, 26f * unit)
        axeOutlinePath.cubicTo(81f * unit, 38f * unit, 81f * unit, 53f * unit, 76f * unit, 65f * unit)
        axeOutlinePath.cubicTo(67.5f * unit, 57f * unit, 56f * unit, 49.5f * unit, 44f * unit, 45.6f * unit)
        axeOutlinePath.close()
        dashedCacheIconSize = -1f
    }

    private fun ensureDashedBeamPath(unit: Float, presetRadius: Float) {
        if (dashedCacheIconSize == iconSize && dashedCachePercent == brightnessPercent) return
        dashedCacheIconSize = iconSize
        dashedCachePercent = brightnessPercent
        dashedClipPath.reset()
        dashedClipPath.addCircle(LED_PIVOT_X * unit, LED_PIVOT_Y * unit, presetRadius, Path.Direction.CW)
        dashedResultPath.reset()
        dashedResultPath.op(axeOutlinePath, dashedClipPath, Path.Op.INTERSECT)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f || iconSize <= 0f) return

        val cornerR = 24f * density
        val anim = beamAnimProgress.coerceIn(0f, 1f)
        val baseIntensity = 0.35f + 0.65f * ((brightnessPercent - MIN_PERCENT) / 90f)
        val intensity = baseIntensity * anim

        // 1. Clipped obsidian stage + ambient radial glow when ON
        canvas.save()
        canvas.clipPath(cardClipPath)
        canvas.drawRoundRect(cardRect, cornerR, cornerR, cardBgPaint)
        if (anim > 0.01f && bgGlowDrawable != null) {
            bgGlowDrawable.alpha = (intensity * 255f).roundToInt().coerceIn(0, 255)
            bgGlowDrawable.draw(canvas)
        }

        // 2. Render exact icon artwork in 108x108 space + -18° tilt
        val unit = iconSize / ICON_VIEWPORT
        canvas.save()
        canvas.translate(iconLeft + ICON_TRANSLATE_X * unit, iconTop + ICON_TRANSLATE_Y * unit)
        canvas.rotate(ICON_ROTATION_DEG, 54f * unit, 54f * unit)

        val presetRadius = if (supportsBrightness) {
            percentToClipRadius(brightnessPercent) * unit
        } else {
            BEAM_MAX_RADIUS * unit
        }

        // Faint full-range silhouette showing 100% reach
        if (supportsBrightness && beamGhostDrawable != null) {
            beamGhostDrawable.alpha = (18 + anim * 8).roundToInt()
            beamGhostDrawable.draw(canvas)
        }

        // Dashed outline of current preset brightness when OFF (fades out cleanly as beam blooms ON)
        if (supportsBrightness && anim < 0.99f) {
            val offFactor = 1f - anim
            ensureDashedBeamPath(unit, presetRadius)
            dashedFillPaint.alpha = (22 * offFactor).roundToInt()
            dashedStrokePaint.alpha = (150 * offFactor).roundToInt()
            canvas.drawPath(dashedResultPath, dashedFillPaint)
            canvas.drawPath(dashedResultPath, dashedStrokePaint)
        }

        // Active sunlit golden beam when ON (concentric radial clip from LED keeps origin width fixed)
        if (anim > 0.01f && beamActiveDrawable != null) {
            val clipRadius = presetRadius * anim
            beamActiveDrawable.alpha = ((150 + baseIntensity * 105) * anim).roundToInt().coerceIn(0, 255)
            canvas.save()
            beamClipPath.reset()
            beamClipPath.addCircle(LED_PIVOT_X * unit, LED_PIVOT_Y * unit, clipRadius, Path.Direction.CW)
            canvas.clipPath(beamClipPath)
            beamActiveDrawable.draw(canvas)
            canvas.restore()
        }

        // Slim obsidian phone asset layered cleanly on top
        (if (anim > 0.35f) phoneLitDrawable else phoneOffDrawable)?.draw(canvas)

        canvas.restore()
        canvas.restore()

        // 3. Stage border
        cardBorderPaint.color = if (anim > 0.01f) {
            Color.argb(((70 + baseIntensity * 65) * anim).roundToInt().coerceAtLeast(38), 242, 201, 107)
        } else {
            Color.parseColor("#26262E")
        }
        canvas.drawRoundRect(cardRect, cornerR, cornerR, cardBorderPaint)

        // 4. Top-right brightness readout (always shows preset %; amber when ON, muted when OFF)
        val readout = when {
            supportsBrightness -> context.getString(R.string.percent_format, brightnessPercent)
            isTorchOn -> context.getString(R.string.torch_state_on)
            else -> context.getString(R.string.torch_state_off)
        }
        statusTextPaint.color = if (isTorchOn) {
            context.getColor(R.color.accent_torch_on)
        } else {
            Color.parseColor("#8A8A95")
        }
        canvas.drawText(readout, w - 20f * density, 32f * density, statusTextPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled || !supportsBrightness) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isSliding = true
                parent?.requestDisallowInterceptTouchEvent(true)
                updateBrightnessFromX(event.x)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (isSliding) {
                    updateBrightnessFromX(event.x)
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (isSliding) {
                    isSliding = false
                    parent?.requestDisallowInterceptTouchEvent(false)
                    listener?.onBrightnessFinished(brightnessPercent)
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
        if (hasTorchHardware && supportsBrightness) {
            info.className = SeekBar::class.java.name
            info.rangeInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                AccessibilityNodeInfo.RangeInfo(
                    AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT,
                    MIN_PERCENT.toFloat(),
                    MAX_PERCENT.toFloat(),
                    brightnessPercent.toFloat()
                )
            } else {
                @Suppress("DEPRECATION")
                AccessibilityNodeInfo.RangeInfo.obtain(
                    AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT,
                    MIN_PERCENT.toFloat(),
                    MAX_PERCENT.toFloat(),
                    brightnessPercent.toFloat()
                )
            }
            if (isEnabled) {
                if (brightnessPercent < MAX_PERCENT) {
                    info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
                }
                if (brightnessPercent > MIN_PERCENT) {
                    info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
                }
                info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS)
            }
        }
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        if (super.performAccessibilityAction(action, arguments)) return true
        if (!isEnabled || !hasTorchHardware || !supportsBrightness) return false
        val target = when (action) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ->
                (brightnessPercent + 10).coerceIn(MIN_PERCENT, MAX_PERCENT)
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD ->
                (brightnessPercent - 10).coerceIn(MIN_PERCENT, MAX_PERCENT)
            AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id -> {
                val raw = arguments?.getFloat(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE,
                    brightnessPercent.toFloat()
                ) ?: return false
                raw.roundToInt().coerceIn(MIN_PERCENT, MAX_PERCENT)
            }
            else -> return false
        }
        if (target != brightnessPercent) {
            brightnessPercent = target
            listener?.onBrightnessChanged(target)
            listener?.onBrightnessFinished(target)
            sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_SELECTED)
        }
        return true
    }

    private fun updateBrightnessFromX(x: Float) {
        val nextPercent = xToPercent(x, slideStartX, slideEndX)
        if (nextPercent != brightnessPercent) {
            brightnessPercent = nextPercent
            listener?.onBrightnessChanged(nextPercent)
        }
    }

    private fun updateAccessibility() {
        contentDescription = when {
            !hasTorchHardware -> context.getString(R.string.status_no_torch)
            supportsBrightness && isTorchOn ->
                context.getString(R.string.a11y_beam_on_percent, brightnessPercent)
            supportsBrightness ->
                context.getString(R.string.a11y_beam_off_percent, brightnessPercent)
            isTorchOn -> context.getString(R.string.a11y_beam_on)
            else -> context.getString(R.string.a11y_beam_off)
        }
    }
}
