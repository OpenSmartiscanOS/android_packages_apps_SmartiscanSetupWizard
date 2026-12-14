package org.smartiscan.setupwizard.frame

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.Toast
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import org.smartiscan.setupwizard.R
import org.smartiscan.setupwizard.WizardFlow
import org.smartiscan.setupwizard.WizardState
import org.smartiscan.ui.Design
import org.smartiscan.ui.widget.LongButton
import org.smartiscan.ui.widget.SmallButton
import org.smartiscan.ui.widget.TitleBar

/**
 * One wizard page (A11 BaseActivity, spec-a 1.4, 3.1~3.4): white status bar area and title bar (120), the page
 * content, and the white bottom bar (150 + bottom inset) with the large "next" button (600 x 100, 25 from the bar
 * top). Pages fill [onCreateContent], may veto [onNext], and move on only with [goNext]; the page order is
 * [WizardFlow]'s. Slide transitions are the A11 framework ones (300 ms, decelerate quad).
 */
abstract class WizardPageActivity : Activity() {
    /** ARROW: title bar arrow and system back; NO_ARROW: no arrow, the system back still goes back (A11 grid page); BLOCKED: neither. */
    enum class BackMode { ARROW, NO_ARROW, BLOCKED }
    enum class SkipMode { NONE, RIGHT_BUTTON }

    abstract val pageId: String
    abstract fun titleText(): CharSequence
    open val backMode: BackMode = BackMode.ARROW
    open val skipMode: SkipMode = SkipMode.NONE
    open fun nextLabel(): CharSequence = getString(R.string.next_step)

    /** False for pages without the bottom button (A11 WLAN page: only the title bar "skip"). */
    open val showBottomBar: Boolean = true

    /** Content background (A11 win_background; the complete page is white). */
    open val contentBackground: Int = 0xFFF2F2F2.toInt()

    /** Fills the area between the title bar and the bottom bar. */
    abstract fun onCreateContent(parent: FrameLayout)

    /** The bottom button was tapped: return true to go to the next page (the page writes its choice here). */
    open fun onNext(): Boolean = true

    /** The title bar "skip" was tapped. */
    open fun onSkip() = goNext()

    protected lateinit var titleBar: TitleBar
        private set
    protected lateinit var nextButton: LongButton
        private set
    protected lateinit var content: FrameLayout
        private set
    private lateinit var header: FrameLayout
    private lateinit var bottomBar: FrameLayout
    private var disabledToast = 0
    private var toast: Toast? = null
    private val backCallback = OnBackInvokedCallback { if (backMode != BackMode.BLOCKED) goBack() }

    protected fun px(v: Float) = Design.px(this, v)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A finished setup (e.g. a stale task) must not show pages again (A11 BaseActivity / checkValidity).
        if (WizardState.isSetupComplete(this) && pageId != COMPLETE_ID) {
            finishAndRemoveTask()
            return
        }
        if (intent.getBooleanExtra(EXTRA_NO_ANIM, false)) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
        } else {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, R.anim.slide_in_from_right, R.anim.slide_out_to_left)
        }
        overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, R.anim.slide_in_from_left, R.anim.slide_out_to_right)
        WizardState.setReached(this, pageId)
        live.add(this)
        buildFrame()
        onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, backCallback)
    }

    override fun onDestroy() {
        live.remove(this)
        onBackInvokedDispatcher.unregisterOnBackInvokedCallback(backCallback)
        super.onDestroy()
    }

    override fun onStop() {
        super.onStop()
        toast?.cancel()
    }

    private fun buildFrame() {
        val root = FrameLayout(this)
        root.setBackgroundColor(contentBackground)

        // Header: the status bar area and the title bar on white (A11 status bar 120 + title bar 120).
        header = FrameLayout(this)
        header.setBackgroundColor(Color.WHITE)
        titleBar = TitleBar(this)
        titleBar.setTitle(titleText())
        header.addView(titleBar, FrameLayout.LayoutParams(-1, -2))
        if (backMode == BackMode.ARROW) titleBar.addLeftIcon("widget.titlebar.back").setOnClickListener { goBack() }
        if (skipMode == SkipMode.RIGHT_BUTTON) {
            titleBar.addRightView(SmallButton(this).apply {
                buttonStyle = SmallButton.Style.STANDARD
                setText(R.string.skip)
                setOnClickListener { onSkip() }
            })
        }

        content = FrameLayout(this)
        root.addView(content, FrameLayout.LayoutParams(-1, -1))
        onCreateContent(content)

        // Bottom bar: white, 1 px #DDDDDD on top, a ~30 px shadow above it (A11 ShadowFrameLayout bottom type).
        bottomBar = FrameLayout(this)
        bottomBar.setBackgroundColor(Color.WHITE)
        val line = View(this).apply { setBackgroundColor(0xFFDDDDDD.toInt()) }
        bottomBar.addView(line, FrameLayout.LayoutParams(-1, maxOf(1, px(1f)), Gravity.TOP))
        nextButton = LongButton(this).apply {
            buttonStyle = LongButton.Style.HIGHLIGHT
            isShrink = true
            text = nextLabel()
            setOnClickListener { if (onNext()) goNext() }
        }
        bottomBar.addView(nextButton, FrameLayout.LayoutParams(px(600f), px(100f), Gravity.CENTER_HORIZONTAL or Gravity.TOP)
            .apply { topMargin = px(25f) })
        val shadow = View(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, intArrayOf(0x06000000, 0x00000000))
        }
        root.addView(shadow, FrameLayout.LayoutParams(-1, px(30f), Gravity.BOTTOM))
        root.addView(bottomBar, FrameLayout.LayoutParams(-1, px(150f), Gravity.BOTTOM))
        if (!showBottomBar) {
            shadow.visibility = View.GONE
            bottomBar.visibility = View.GONE
        }

        // The header (status bar area + title bar) is added last so its shadow lies over the content.
        root.addView(header, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))

        root.setOnApplyWindowInsetsListener { _, ins ->
            val b = ins.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            header.setPadding(b.left, b.top, b.right, 0)
            bottomBar.layoutParams.height = px(150f) + b.bottom
            (shadow.layoutParams as FrameLayout.LayoutParams).bottomMargin = px(150f) + b.bottom
            header.post {
                (content.layoutParams as FrameLayout.LayoutParams).apply {
                    topMargin = header.height
                    bottomMargin = if (showBottomBar) px(150f) + b.bottom else b.bottom
                }
                content.requestLayout()
            }
            bottomBar.requestLayout()
            ins
        }
        setContentView(root)
    }

    /**
     * Enables the bottom button; disabled it is at alpha 25/255 and a tap shows [toastRes] (A11 NextStepButton and
     * LicenseActivity, spec-a 3.3).
     */
    fun setNextEnabled(enabled: Boolean, toastRes: Int = 0) {
        nextButton.isEnabled = enabled
        nextButton.background?.alpha = if (enabled) 255 else 25
        disabledToast = toastRes
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN && !nextButton.isEnabled && disabledToast != 0) {
            val r = android.graphics.Rect()
            if (nextButton.getGlobalVisibleRect(r) && r.contains(ev.rawX.toInt(), ev.rawY.toInt())) {
                if (toast == null) toast = Toast.makeText(this, disabledToast, Toast.LENGTH_SHORT)
                toast?.show()
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    /** Opens the next page of [WizardFlow] (slide in from the right). */
    fun goNext() {
        val next = WizardFlow.next(this, pageId) ?: return
        startActivity(Intent(this, next.activity))
    }

    /** Back to the previous page of the stack (slide in from the left). */
    fun goBack() = finish()

    /** Closes the other wizard pages without animation (they lie under this one; the complete page's exit). */
    fun finishOtherPages() {
        for (page in live.toList()) {
            if (page === this) continue
            page.overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
            page.finish()
        }
    }

    companion object {
        const val EXTRA_NO_ANIM = "org.smartiscan.setupwizard.extra.NO_ANIM"
        const val COMPLETE_ID = "complete"

        /** Pages alive in this process (main thread only). */
        private val live = LinkedHashSet<WizardPageActivity>()
    }
}
