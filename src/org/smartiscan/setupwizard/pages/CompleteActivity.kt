package org.smartiscan.setupwizard.pages

import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.widget.FrameLayout
import android.view.ViewGroup
import android.widget.TextView
import org.smartiscan.setupwizard.R
import org.smartiscan.setupwizard.WizardApp
import org.smartiscan.setupwizard.WizardFinish
import org.smartiscan.setupwizard.frame.PageDots
import org.smartiscan.setupwizard.frame.WizardPageActivity
import org.smartiscan.setupwizard.frame.WizardPager
import org.smartiscan.sdk.theme.ThemeManager
import org.smartiscan.ui.Design

/**
 * "成功设置手机" (A11 SetupWizardCompleteActivity, SetupWizard-06/-11, spec-a 6): white, no back, three gesture
 * pages (title + description; the videos are theme videos, MovieView; without them the text is centred
 * in the pager) with page dots 240 above the bottom bar, and "开始使用手机" which runs the finish actions (2.2)
 * and slides the page up and out over the desktop (3.5).
 */
class CompleteActivity : WizardPageActivity() {
    override val pageId = COMPLETE_ID
    override val backMode = BackMode.BLOCKED
    override val contentBackground = 0xFFFFFFFF.toInt()
    override fun titleText(): CharSequence = getString(R.string.wizard_complete_title)
    override fun nextLabel(): CharSequence = getString(R.string.wizard_complete_text)

    private class Lesson(val titleRes: Int, val descRes: Int, val videoKey: String)

    private val lessons = listOf(
        Lesson(R.string.frame_home_title, R.string.frame_home_desc, "app.setupwizard.video.home_overview"),
        Lesson(R.string.frame_back_title, R.string.frame_back_desc, "app.setupwizard.video.back"),
        Lesson(R.string.frame_switch_title, R.string.frame_switch_desc, "app.setupwizard.video.switch_app"),
    )
    private val pages = ArrayList<GesturePage>()
    private lateinit var pager: WizardPager
    private var resumed = false
    private var themes: ThemeManager? = null
    private var themeListener: ThemeManager.ThemeListener? = null

    override fun onCreateContent(parent: FrameLayout) {
        pager = WizardPager(this)
        for (l in lessons) {
            val page = GesturePage(this, l)
            pages.add(page)
            pager.addPage(page)
        }
        parent.addView(pager, FrameLayout.LayoutParams(-1, -1))
        val dots = PageDots(this, lessons.size)
        pager.onPageSelected = { i -> dots.select(i); updatePlaying() }
        parent.addView(dots, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
            .apply { bottomMargin = px(240f) - px(150f) })
        val tm = ThemeManager.from(this)
        themes = tm
        val l = ThemeManager.ThemeListener { pages.forEach { it.reload() } }
        themeListener = l
        tm.addListener(mainExecutor, l)
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        updatePlaying()
    }

    override fun onPause() {
        resumed = false
        updatePlaying()
        super.onPause()
    }

    override fun onDestroy() {
        themeListener?.let { themes?.removeListener(it) }
        themeListener = null
        super.onDestroy()
    }

    /** Only the page in view plays, and only while the activity is resumed (spec-a 6.3). */
    private fun updatePlaying() {
        pages.forEachIndexed { i, p -> p.movie.setActive(resumed && i == pager.currentPage) }
    }

    /**
     * One gesture lesson (A11 fragment_movie_animation, spec-a 6.1). With a theme video: a movie area (page height
     * minus 540) holding the 480 x 952 video centred, and the title 105 below the area's bottom, the description 30
     * below the title. Without: title and description as one block centred in the page.
     */
    private inner class GesturePage(context: android.content.Context, lesson: Lesson) : ViewGroup(context) {
        val movie = MovieView(context, lesson.videoKey)
        private val title = TextView(context).apply {
            setText(lesson.titleRes)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(context, 42.5f))
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0x9A000000.toInt())
            gravity = Gravity.CENTER_HORIZONTAL
        }
        private val desc = TextView(context).apply {
            setText(lesson.descRes)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(context, 37.5f))
            setTextColor(0x66000000)
            gravity = Gravity.CENTER_HORIZONTAL
            setLineSpacing(Design.pxF(context, 7.5f), 1f)
        }
        private var hasVideo = false

        init {
            addView(movie)
            addView(title)
            addView(desc)
            reload(first = true)
        }

        fun reload(first: Boolean = false) {
            val has = movie.available()
            if (has != hasVideo || first) {
                hasVideo = has
                movie.visibility = if (has) VISIBLE else GONE
                requestLayout()
            }
            movie.reload()
        }

        override fun onMeasure(wSpec: Int, hSpec: Int) {
            val w = MeasureSpec.getSize(wSpec)
            val h = MeasureSpec.getSize(hSpec)
            val textW = MeasureSpec.makeMeasureSpec(w - 2 * px(150f), MeasureSpec.EXACTLY)
            title.measure(textW, MeasureSpec.UNSPECIFIED)
            desc.measure(textW, MeasureSpec.UNSPECIFIED)
            if (hasVideo) movie.measure(
                MeasureSpec.makeMeasureSpec(px(480f), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(px(952f), MeasureSpec.EXACTLY))
            setMeasuredDimension(w, h)
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val w = r - l
            val h = b - t
            val textH = title.measuredHeight + px(30f) + desc.measuredHeight
            var y = if (hasVideo) {
                val area = h - px(540f)
                val vl = (w - movie.measuredWidth) / 2
                val vt = (area - movie.measuredHeight) / 2
                movie.layout(vl, vt, vl + movie.measuredWidth, vt + movie.measuredHeight)
                area + px(105f)
            } else (h - textH) / 2
            val tl = px(150f)
            title.layout(tl, y, tl + title.measuredWidth, y + title.measuredHeight)
            y += title.measuredHeight + px(30f)
            desc.layout(tl, y, tl + desc.measuredWidth, y + desc.measuredHeight)
        }
    }

    override fun onNext(): Boolean {
        nextButton.isEnabled = false
        val app = application as WizardApp
        Thread {
            WizardFinish.run(app, primaryUser = true)
            runOnUiThread {
                app.releaseStatusBar()
                slideOutToDesktop(app)
            }
        }.start()
        return false
    }

    /**
     * A11 exit (spec-a 3.5: desktop stays, anim_fake; the page slides up and out, bottom_out 400 ms accelerate
     * decelerate). A16 hands "app -> home" transitions to the launcher's remote animation, which ignores custom
     * activity transitions (it slid the page down), so the slide happens inside this window, which is translucent
     * over the wallpaper from the start (theme WizardTheme.OverWallpaper; turning translucent here started a system
     * cross-fade): the pages below close silently, the page moves up, then it closes and HOME starts without
     * animation.
     */
    private fun slideOutToDesktop(app: WizardApp) {
        finishOtherPages()
        val page = window.decorView
        val content = (page as android.view.ViewGroup).getChildAt(0) ?: page
        content.animate()
            .translationY(-page.height.toFloat())
            .setDuration(EXIT_MS)
            .setInterpolator(android.view.animation.AccelerateDecelerateInterpolator())
            .withEndAction {
                overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
                finish()
                val noAnim = android.app.ActivityOptions.makeCustomAnimation(app, 0, 0).toBundle()
                app.startActivity(WizardFinish.homeIntent(), noAnim)
            }
            .start()
    }

    companion object {
        /** A11 bottom_out: config_mediumAnimTime. */
        private const val EXIT_MS = 400L
    }
}
