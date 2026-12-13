package org.smartiscan.setupwizard.frame

import android.animation.ValueAnimator
import android.content.Context
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import org.smartiscan.ui.Design

/**
 * A horizontal pager with the behaviour of the support-v4 ViewPager A11's complete page used (spec-a 6.2): fling
 * from 400 dp/s and 25 dp, settle with the quintic decelerate (t - 1)^5 + 1, duration from the fling speed or the
 * distance, at most 600 ms, no over-scroll. Children are full-size pages side by side; [onPageSelected] fires when
 * a page settles.
 */
class WizardPager(context: Context) : ViewGroup(context) {
    var onPageSelected: ((Int) -> Unit)? = null
    var currentPage = 0
        private set

    private val touchSlop = ViewConfiguration.get(context).scaledPagingTouchSlop
    private val minFling = Design.pxF(context, 1000f)
    private val flingDistance = Design.pxF(context, 62.5f)
    private var velocity: VelocityTracker? = null
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var dragging = false
    private var settle: ValueAnimator? = null

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        val cw = MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY)
        val ch = MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
        for (i in 0 until childCount) getChildAt(i).measure(cw, ch)
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        for (i in 0 until childCount) getChildAt(i).layout(i * w, 0, (i + 1) * w, b - t)
        if (changed && settle == null) scrollTo(currentPage * w, 0)
    }

    private val maxScroll get() = (childCount - 1).coerceAtLeast(0) * width

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x; downY = ev.y; lastX = ev.x
                dragging = settle != null
                settle?.cancel(); settle = null
                velocity?.recycle(); velocity = VelocityTracker.obtain()
                velocity?.addMovement(ev)
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = abs(ev.x - downX)
                if (!dragging && dx > touchSlop && dx * 0.5f > abs(ev.y - downY)) {
                    dragging = true
                    lastX = ev.x
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                velocity?.addMovement(ev)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (!dragging) release()
        }
        return dragging
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        velocity?.addMovement(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> return true
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && abs(ev.x - downX) > touchSlop) { dragging = true; lastX = ev.x }
                if (dragging) {
                    val nx = (scrollX + (lastX - ev.x)).roundToInt().coerceIn(0, maxScroll)
                    scrollTo(nx, 0)
                    lastX = ev.x
                }
            }
            MotionEvent.ACTION_UP -> {
                if (dragging) {
                    velocity?.computeCurrentVelocity(1000)
                    val v = velocity?.xVelocity ?: 0f
                    snap(targetPage(v, ev.x - downX), v)
                }
                release()
            }
            MotionEvent.ACTION_CANCEL -> {
                if (dragging) snap(currentPage, 0f)
                release()
            }
        }
        return true
    }

    private fun release() {
        dragging = false
        velocity?.recycle(); velocity = null
    }

    /** ViewPager.determineTargetPage: a fling goes by its direction, otherwise round with 0.4 / 0.6. */
    private fun targetPage(v: Float, totalDx: Float): Int {
        if (width == 0) return currentPage
        val pos = scrollX.toFloat() / width
        val base = floor(pos).toInt()
        val offset = pos - base
        val page = if (abs(v) > minFling && abs(totalDx) > flingDistance) {
            if (v > 0) base else base + 1
        } else {
            val truncator = if (base >= currentPage) 0.4f else 0.6f
            base + (offset + truncator).toInt()
        }
        return page.coerceIn(0, childCount - 1)
    }

    /** ViewPager.smoothScrollTo duration and the quintic interpolator. */
    private fun snap(page: Int, v: Float) {
        val w = width
        val target = page * w
        val dx = target - scrollX
        val done = {
            if (page != currentPage) {
                currentPage = page
                onPageSelected?.invoke(page)
            }
        }
        if (dx == 0 || w == 0) { done(); return }
        val half = w / 2f
        val ratio = min(1f, abs(dx).toFloat() / w)
        val distance = half + half * sin(((ratio - 0.5f) * 0.3f * Math.PI / 2).toFloat())
        val speed = abs(v)
        val duration = if (speed > 0) 4 * (1000 * abs(distance / speed)).roundToInt()
        else ((abs(dx).toFloat() / w + 1) * 100).toInt()
        val from = scrollX
        settle = ValueAnimator.ofFloat(0f, 1f).apply {
            this.duration = min(duration, 600).toLong()
            setInterpolator { t -> val u = t - 1f; u * u * u * u * u + 1f }
            addUpdateListener { scrollTo(from + (dx * it.animatedFraction).roundToInt(), 0) }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (settle === animation) settle = null
                    done()
                }
            })
            start()
        }
    }

    override fun canScrollHorizontally(direction: Int): Boolean =
        if (direction < 0) scrollX > 0 else scrollX < maxScroll

    fun addPage(view: View) = addView(view, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
}
