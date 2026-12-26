package com.chopchop.app.ui

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.OverScroller
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Lightweight zero-dependency horizontal pager for smooth 1:1 touch swiping
 * and velocity-aware fling snapping between sibling screens.
 */
class TabPagerLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : ViewGroup(context, attrs, defStyleAttr) {

    companion object {
        private const val MIN_SETTLE_DURATION_MS = 180
        private const val MAX_SETTLE_DURATION_MS = 320

        internal fun resolveTargetPage(
            scrollX: Int,
            pageWidth: Int,
            velocityX: Float,
            minFlingVelocity: Float,
            pageCount: Int
        ): Int {
            if (pageCount <= 1 || pageWidth <= 0) return 0
            val maxPage = pageCount - 1
            val exactPage = (scrollX.toFloat() / pageWidth.toFloat()).coerceIn(0f, maxPage.toFloat())
            return when {
                velocityX <= -minFlingVelocity -> (floor(exactPage.toDouble()).toInt() + 1).coerceIn(0, maxPage)
                velocityX >= minFlingVelocity -> (ceil(exactPage.toDouble()).toInt() - 1).coerceIn(0, maxPage)
                else -> exactPage.roundToInt().coerceIn(0, maxPage)
            }
        }
    }

    var onScrollProgressChanged: ((Float) -> Unit)? = null
    var onPageSelected: ((Int) -> Unit)? = null

    var currentPage: Int = 0
        private set

    private val pageWidth: Int
        get() = (width - paddingLeft - paddingRight).coerceAtLeast(0)

    private val touchSlop: Int
    private val minFlingVelocity: Float
    private val maxFlingVelocity: Float
    private val scroller = OverScroller(context, DecelerateInterpolator(1.6f))

    private var velocityTracker: VelocityTracker? = null
    private var activePointerId = MotionEvent.INVALID_POINTER_ID
    private var downX = 0f
    private var downY = 0f
    private var dragStartX = 0f
    private var dragStartScrollX = 0
    private var isDragging = false
    private var verticalLocked = false
    private var lastReportedProgress = -1f

    init {
        val vc = ViewConfiguration.get(context)
        touchSlop = vc.scaledTouchSlop
        minFlingVelocity = vc.scaledMinimumFlingVelocity.toFloat().coerceAtLeast(350f)
        maxFlingVelocity = vc.scaledMaximumFlingVelocity.toFloat()
    }

    fun setCurrentPage(page: Int, animate: Boolean) {
        val count = childCount
        if (count == 0) {
            currentPage = page.coerceAtLeast(0)
            return
        }
        val target = page.coerceIn(0, count - 1)
        val changed = target != currentPage
        currentPage = target
        updateChildAccessibility()

        val widthPx = pageWidth
        if (widthPx <= 0) {
            if (changed) onPageSelected?.invoke(target)
            return
        }

        val targetScrollX = target * widthPx
        if (!animate) {
            scroller.abortAnimation()
            scrollTo(targetScrollX, 0)
            dispatchScrollProgress()
        } else {
            val dx = targetScrollX - scrollX
            if (dx != 0) {
                val fraction = (abs(dx).toFloat() / widthPx.toFloat()).coerceIn(0f, 1f)
                val duration = (MIN_SETTLE_DURATION_MS +
                    (MAX_SETTLE_DURATION_MS - MIN_SETTLE_DURATION_MS) * fraction).roundToInt()
                scroller.abortAnimation()
                scroller.startScroll(scrollX, 0, dx, 0, duration)
                postInvalidateOnAnimation()
            } else {
                dispatchScrollProgress()
            }
        }
        if (changed) {
            onPageSelected?.invoke(target)
        }
    }

    override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
        if (disallowIntercept) {
            isDragging = false
            verticalLocked = false
            activePointerId = MotionEvent.INVALID_POINTER_ID
            resetVelocityTracker()
        }
        super.requestDisallowInterceptTouchEvent(disallowIntercept)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val widthSize = MeasureSpec.getSize(widthMeasureSpec)
        val heightSize = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(widthSize, heightSize)

        val childWSpec = MeasureSpec.makeMeasureSpec(
            (widthSize - paddingLeft - paddingRight).coerceAtLeast(0),
            MeasureSpec.EXACTLY
        )
        val childHSpec = MeasureSpec.makeMeasureSpec(
            (heightSize - paddingTop - paddingBottom).coerceAtLeast(0),
            MeasureSpec.EXACTLY
        )
        for (i in 0 until childCount) {
            getChildAt(i).measure(childWSpec, childHSpec)
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val widthPx = (r - l - paddingLeft - paddingRight).coerceAtLeast(0)
        val top = paddingTop
        val bottom = (b - t - paddingBottom).coerceAtLeast(top)
        for (i in 0 until childCount) {
            val left = paddingLeft + i * widthPx
            getChildAt(i).layout(left, top, left + widthPx, bottom)
        }

        val clampedPage = if (childCount > 0) currentPage.coerceIn(0, childCount - 1) else 0
        currentPage = clampedPage
        if (!isDragging && scroller.isFinished && widthPx > 0) {
            val expectedScrollX = clampedPage * widthPx
            if (scrollX != expectedScrollX) {
                scrollTo(expectedScrollX, 0)
            }
            dispatchScrollProgress()
        }
        updateChildAccessibility()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (childCount <= 1 || pageWidth <= 0) return false

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePointerId = ev.getPointerId(0)
                downX = ev.x
                downY = ev.y
                dragStartX = ev.x
                dragStartScrollX = scrollX
                verticalLocked = false
                resetVelocityTracker()
                velocityTracker = VelocityTracker.obtain().also { it.addMovement(ev) }

                if (!scroller.isFinished) {
                    scroller.abortAnimation()
                    isDragging = true
                    return true
                }
                isDragging = false
            }

            MotionEvent.ACTION_MOVE -> {
                if (verticalLocked) return false
                val idx = ev.findPointerIndex(activePointerId)
                if (idx < 0) return false
                val x = ev.getX(idx)
                val y = ev.getY(idx)
                val dx = x - downX
                val dy = y - downY
                val absDx = abs(dx)
                val absDy = abs(dy)

                if (absDx > touchSlop && absDx > absDy * 1.15f) {
                    isDragging = true
                    dragStartX = x
                    dragStartScrollX = scrollX
                    parent?.requestDisallowInterceptTouchEvent(true)
                    velocityTracker?.addMovement(ev)
                    return true
                } else if (absDy > touchSlop && absDy > absDx) {
                    verticalLocked = true
                }
            }

            MotionEvent.ACTION_POINTER_UP -> {
                handleSecondaryPointerUp(ev)
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isDragging = false
                verticalLocked = false
                activePointerId = MotionEvent.INVALID_POINTER_ID
                resetVelocityTracker()
            }
        }
        return isDragging
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val widthPx = pageWidth
        if (childCount <= 1 || widthPx <= 0) return false

        if (velocityTracker == null) {
            velocityTracker = VelocityTracker.obtain()
        }
        velocityTracker?.addMovement(ev)

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!scroller.isFinished) {
                    scroller.abortAnimation()
                }
                activePointerId = ev.getPointerId(0)
                downX = ev.x
                downY = ev.y
                dragStartX = ev.x
                dragStartScrollX = scrollX
                verticalLocked = false
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val idx = ev.findPointerIndex(activePointerId)
                if (idx < 0) return true
                val x = ev.getX(idx)
                if (!isDragging && abs(x - downX) > touchSlop) {
                    isDragging = true
                    dragStartX = x
                    dragStartScrollX = scrollX
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                if (isDragging) {
                    val maxScroll = (childCount - 1) * widthPx
                    val nextScroll = (dragStartScrollX + (dragStartX - x).roundToInt())
                        .coerceIn(0, maxScroll)
                    if (nextScroll != scrollX) {
                        scrollTo(nextScroll, 0)
                        dispatchScrollProgress()
                    }
                }
                return true
            }

            MotionEvent.ACTION_POINTER_UP -> {
                handleSecondaryPointerUp(ev)
                return true
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (isDragging) {
                    val velocityX = velocityTracker?.let {
                        it.computeCurrentVelocity(1000, maxFlingVelocity)
                        it.getXVelocity(activePointerId)
                    } ?: 0f
                    val target = resolveTargetPage(
                        scrollX = scrollX,
                        pageWidth = widthPx,
                        velocityX = velocityX,
                        minFlingVelocity = minFlingVelocity,
                        pageCount = childCount
                    )
                    isDragging = false
                    verticalLocked = false
                    activePointerId = MotionEvent.INVALID_POINTER_ID
                    resetVelocityTracker()
                    setCurrentPage(target, animate = true)
                    if (ev.actionMasked == MotionEvent.ACTION_UP) {
                        performClick()
                    }
                } else {
                    verticalLocked = false
                    activePointerId = MotionEvent.INVALID_POINTER_ID
                    resetVelocityTracker()
                }
                return true
            }
        }
        return super.onTouchEvent(ev)
    }

    override fun performClick(): Boolean = super.performClick()

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollTo(scroller.currX, 0)
            dispatchScrollProgress()
            postInvalidateOnAnimation()
        }
    }

    override fun onDetachedFromWindow() {
        scroller.abortAnimation()
        resetVelocityTracker()
        super.onDetachedFromWindow()
    }

    private fun handleSecondaryPointerUp(ev: MotionEvent) {
        val pointerIndex = ev.actionIndex
        if (ev.getPointerId(pointerIndex) == activePointerId) {
            val newIndex = if (pointerIndex == 0) 1 else 0
            if (newIndex < ev.pointerCount) {
                activePointerId = ev.getPointerId(newIndex)
                val newX = ev.getX(newIndex)
                downX = newX
                dragStartX = newX
                dragStartScrollX = scrollX
            }
        }
    }

    private fun dispatchScrollProgress() {
        val widthPx = pageWidth
        if (widthPx <= 0 || childCount <= 1) return
        val maxPage = (childCount - 1).toFloat()
        val progress = (scrollX.toFloat() / widthPx.toFloat()).coerceIn(0f, maxPage)
        if (progress != lastReportedProgress) {
            lastReportedProgress = progress
            onScrollProgressChanged?.invoke(progress)
        }
    }

    private fun updateChildAccessibility() {
        for (i in 0 until childCount) {
            getChildAt(i).importantForAccessibility = if (i == currentPage) {
                IMPORTANT_FOR_ACCESSIBILITY_YES
            } else {
                IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            }
        }
    }

    private fun resetVelocityTracker() {
        velocityTracker?.recycle()
        velocityTracker = null
    }
}
