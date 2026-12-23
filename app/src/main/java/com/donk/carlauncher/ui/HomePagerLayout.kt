package com.donk.carlauncher.ui

import android.animation.ValueAnimator
import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import kotlin.math.abs

/**
 * Vertical two-page pager. Page 0 (home tiles) sits on top, page 1 (all apps)
 * physically below it — both are peers in one surface, not overlays.
 * Swiping up on page 0 drags the whole surface up to reveal page 1;
 * swiping down on page 1 returns. Horizontal drags are left to the
 * pages' own scroll views.
 */
class HomePagerLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : ViewGroup(context, attrs) {

    var currentPage: Int = 0
        private set
    var onPageChanged: ((Int) -> Unit)? = null

    /**
     * Continuous swipe progress: 0 = home page fully visible, 1 = apps page
     * fully visible. Fired on every offset change (drags and animations) and
     * once layout is known, so overlays can follow the swipe continuously.
     */
    var onPageProgress: ((Float) -> Unit)? = null

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var pageHeight = 0
    private var offset = 0f
    private var downX = 0f
    private var downY = 0f
    private var baseOffset = 0f
    private var dragging = false
    private var animator: ValueAnimator? = null

    init {
        clipChildren = true
    }

    override fun generateDefaultLayoutParams(): LayoutParams =
        LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        pageHeight = height
        for (i in 0 until childCount) {
            getChildAt(i).measure(
                MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
            )
        }
        setMeasuredDimension(width, height)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until childCount) {
            val child = getChildAt(i)
            child.layout(0, i * pageHeight, child.measuredWidth, (i + 1) * pageHeight)
        }
        applyOffset()
    }

    fun setPage(page: Int, animated: Boolean = true) {
        val target = page.coerceIn(0, (childCount - 1).coerceAtLeast(0))
        animateOffsetTo(-target * pageHeight.toFloat(), animated)
        setCurrentPage(target)
    }

    private fun setCurrentPage(page: Int) {
        if (currentPage != page) {
            currentPage = page
            onPageChanged?.invoke(page)
        }
    }

    private fun animateOffsetTo(target: Float, animated: Boolean) {
        animator?.cancel()
        if (!animated || pageHeight == 0) {
            offset = target
            applyOffset()
            return
        }
        animator = ValueAnimator.ofFloat(offset, target).apply {
            duration = 250
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                offset = it.animatedValue as Float
                applyOffset()
            }
            start()
        }
    }

    private fun applyOffset() {
        for (i in 0 until childCount) {
            getChildAt(i).translationY = offset
        }
        if (pageHeight > 0) {
            onPageProgress?.invoke((-offset / pageHeight).coerceIn(0f, 1f))
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                baseOffset = offset
                dragging = false
                animator?.cancel()
            }
            MotionEvent.ACTION_MOVE -> {
                if (!dragging) {
                    val dy = ev.y - downY
                    val dx = ev.x - downX
                    if (abs(dy) > touchSlop && abs(dy) > abs(dx) * 1.2f) {
                        val towardOtherPage =
                            (currentPage == 0 && dy < 0) || (currentPage == 1 && dy > 0)
                        if (towardOtherPage) {
                            dragging = true
                            return true
                        }
                    }
                }
            }
        }
        return false
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!dragging) return super.onTouchEvent(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                offset = (baseOffset + (ev.y - downY))
                    .coerceIn(-pageHeight.toFloat(), 0f)
                applyOffset()
            }
            MotionEvent.ACTION_UP -> {
                val target = if (offset <= -pageHeight / 2f) 1 else 0
                animateOffsetTo(-target * pageHeight.toFloat(), true)
                setCurrentPage(target)
                dragging = false
            }
            MotionEvent.ACTION_CANCEL -> {
                animateOffsetTo(-currentPage * pageHeight.toFloat(), true)
                dragging = false
            }
        }
        return true
    }
}
