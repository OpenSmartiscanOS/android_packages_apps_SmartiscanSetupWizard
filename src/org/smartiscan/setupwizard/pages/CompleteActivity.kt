package org.smartiscan.setupwizard.pages

import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import org.smartiscan.setupwizard.R
import org.smartiscan.setupwizard.WizardApp
import org.smartiscan.setupwizard.WizardFinish
import org.smartiscan.setupwizard.frame.PageDots
import org.smartiscan.setupwizard.frame.WizardPageActivity
import org.smartiscan.setupwizard.frame.WizardPager
import org.smartiscan.ui.Design

/**
 * "成功设置手机" (A11 SetupWizardCompleteActivity, SetupWizard-06/-11, spec-a 6): white, no back, three gesture
 * pages (title + description; the videos come from the theme in a later stage, without them the text is centred
 * in the pager) with page dots 240 above the bottom bar, and "开始使用手机" which runs the finish actions (2.2)
 * and slides the page up and out over the desktop (3.5).
 */
class CompleteActivity : WizardPageActivity() {
    override val pageId = COMPLETE_ID
    override val backMode = BackMode.BLOCKED
    override val contentBackground = 0xFFFFFFFF.toInt()
    override fun titleText(): CharSequence = getString(R.string.wizard_complete_title)
    override fun nextLabel(): CharSequence = getString(R.string.wizard_complete_text)

    private val gestures = listOf(
        R.string.frame_home_title to R.string.frame_home_desc,
        R.string.frame_back_title to R.string.frame_back_desc,
        R.string.frame_switch_title to R.string.frame_switch_desc,
    )

    override fun onCreateContent(parent: FrameLayout) {
        val pager = WizardPager(this)
        for ((title, desc) in gestures) pager.addPage(gesturePage(title, desc))
        parent.addView(pager, FrameLayout.LayoutParams(-1, -1))
        val dots = PageDots(this, gestures.size)
        pager.onPageSelected = dots::select
        parent.addView(dots, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
            .apply { bottomMargin = px(240f) - px(150f) })
    }

    /** Title 42.5 bold #9A000000, 30 above the description 37.5 #66000000 (line spacing 7.5, 150 side padding). */
    private fun gesturePage(titleRes: Int, descRes: Int): LinearLayout {
        val page = LinearLayout(this)
        page.orientation = LinearLayout.VERTICAL
        page.gravity = Gravity.CENTER
        val title = TextView(this).apply {
            setText(titleRes)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(context, 42.5f))
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0x9A000000.toInt())
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val desc = TextView(this).apply {
            setText(descRes)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(context, 37.5f))
            setTextColor(0x66000000)
            gravity = Gravity.CENTER_HORIZONTAL
            setLineSpacing(Design.pxF(context, 7.5f), 1f)
        }
        page.setPadding(px(150f), 0, px(150f), 0)
        page.addView(title, LinearLayout.LayoutParams(-1, -2))
        page.addView(desc, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(30f) })
        return page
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
