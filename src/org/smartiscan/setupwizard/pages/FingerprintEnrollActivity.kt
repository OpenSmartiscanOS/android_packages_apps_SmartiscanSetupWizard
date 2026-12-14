package org.smartiscan.setupwizard.pages

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.graphics.Typeface
import android.hardware.fingerprint.FingerprintManager
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import org.smartiscan.sdk.setup.SetupManager
import org.smartiscan.sdk.theme.ThemeManager
import org.smartiscan.setupwizard.R
import org.smartiscan.setupwizard.frame.WizardPageActivity
import org.smartiscan.setupwizard.pages.lock.SetupSessionHolder
import org.smartiscan.ui.Design
import org.smartiscan.ui.widget.SmallButton

/**
 * "录入指纹" (A11 FrontFingerprintEnrollingActivity, SettingsSmartisan-45, spec-b 9.4): the 636 x 636 picture, the
 * "录入中心/边缘指纹 k/n" progress line, the tips line and, when it is enrolled, "完成" and "录入下一个指纹".
 *
 * What differs from A11 (user 2026-12-13, Q16/Q17): the sensor of an under-display reader is shown by the A16
 * SystemUI overlay (FingerprintManager.enroll starts it), so this page draws no sensor window; the HAL step count
 * splits into a centre part and an edge part by text only, with no "continue" bar and no transition animation.
 * The enrolment itself runs in system_server ([SetupManager.Session.startFingerprintEnroll]); this page gets the
 * progress. FLAG_SECURE like the set-lock pages.
 */
class FingerprintEnrollActivity : WizardPageActivity() {
    override val pageId = "fingerprint"
    /** A11: the arrow cancels while scanning; once enrolled it is gone and back does nothing. */
    override val backMode: BackMode
        get() = if (state == State.ENROLLED || state == State.DONE) BackMode.BLOCKED else BackMode.ARROW
    override fun titleText(): CharSequence = getString(R.string.fp_enroll_title)
    override fun nextLabel(): CharSequence = getString(R.string.fp_finish)
    override val contentBackground: Int = 0xFFFFFFFF.toInt()

    private enum class State { INIT, ENROLLING, ENROLLED, DONE, ERROR }

    private val main = Handler(Looper.getMainLooper())
    private var state = State.INIT
    private var total = 0          // HAL steps (first remaining + 1), 0 until the first progress
    private var remaining = -1
    private var enrolledHere = 0
    private var maxFingerprints = 5

    private lateinit var art: FingerprintProgressView
    private lateinit var edgeView: ImageView
    private lateinit var resultView: ImageView
    private lateinit var badge: ImageView
    private lateinit var progressText: TextView
    private lateinit var tips: TextView
    private lateinit var another: TextView
    private var retry: SmallButton? = null
    private var tipsBlink: ObjectAnimator? = null
    private val liftTip = Runnable { showTip(getString(R.string.fp_lift), blink = true) }
    private var pressed = false

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        if (isFinishing) return
        // Debuggable builds only: screenshots possible with extra NO_SECURE (same as SetLockActivity).
        val noSecure = android.os.Build.TYPE != "user" && intent.getBooleanExtra(SetLockActivity.EXTRA_NO_SECURE, false)
        if (!noSecure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (SetupSessionHolder.session == null) {
            finish()
            return
        }
        SetupSessionHolder.io.execute {
            val max = SetupManager.from(applicationContext).getMaxFingerprints()
            if (max > 0) main.post { maxFingerprints = max }
        }
        nextButton.visibility = View.INVISIBLE
        start()
    }

    override fun onCreateContent(parent: FrameLayout) {
        val themes = ThemeManager.from(this)
        val size = px(ART_SIZE)
        val illustration = FrameLayout(this)
        edgeView = ImageView(this).apply {
            setImageDrawable(themes.getDrawable("app.setupwizard.fp.edge_part"))
            visibility = View.GONE
        }
        illustration.addView(edgeView, FrameLayout.LayoutParams(-1, -1))
        art = FingerprintProgressView(this)
        illustration.addView(art, FrameLayout.LayoutParams(-1, -1))
        resultView = ImageView(this).apply { alpha = 0f }
        illustration.addView(resultView, FrameLayout.LayoutParams(-1, -1))
        badge = ImageView(this).apply { visibility = View.INVISIBLE }
        illustration.addView(badge, FrameLayout.LayoutParams(px(84f), px(84f), Gravity.BOTTOM or Gravity.RIGHT)
            .apply { bottomMargin = px(172f); rightMargin = px(172f) })
        // A11 positions are from the screen top; the header (status bar + title bar) is 240 of them.
        parent.addView(illustration, FrameLayout.LayoutParams(size, size, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
            .apply { topMargin = px(378f - HEADER) })

        progressText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(context, 54f))
            setTextColor(0x99000000.toInt())
            typeface = Typeface.DEFAULT_BOLD
            setLineSpacing(Design.pxF(context, 3f), 1f)
            gravity = Gravity.CENTER
        }
        parent.addView(progressText, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
            .apply { topMargin = px(1041f - HEADER) })

        tips = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(context, 42f))
            setTextColor(TIPS_NORMAL)
            gravity = Gravity.CENTER
            setLineSpacing(Design.pxF(context, 20f), 1f)
        }
        parent.addView(tips, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
            .apply { topMargin = px(1150f - HEADER); leftMargin = px(180f); rightMargin = px(180f) })

        another = TextView(this).apply {
            setText(R.string.fp_add_another)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(context, 39f))
            setTextColor(0xFF5079D9.toInt())
            gravity = Gravity.CENTER_HORIZONTAL
            visibility = View.INVISIBLE
            setOnClickListener { restart() }
        }
        parent.addView(another, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
            .apply { bottomMargin = px(60f) })
        render()
    }

    // ---- the enrolment ----

    private val listener = object : SetupManager.FingerprintEnrollListener {
        override fun onProgress(remaining: Int) {
            if (state == State.DONE || state == State.ERROR) return
            if (total == 0) total = remaining + 1
            this@FingerprintEnrollActivity.remaining = remaining
            state = if (remaining == 0) State.ENROLLED else State.ENROLLING
            if (remaining == 0) {
                enrolledHere++
                art.setProgress(total, total)
                // A11: 100 ms after the last piece's animation has ended
                main.postDelayed({ if (state == State.ENROLLED) finishEnroll() }, art.pendingMs() + DONE_DELAY)
            }
            render()
        }

        override fun onHelp(code: Int, message: String) {
            if (state != State.ENROLLING && state != State.INIT) return
            val text = when (code) {
                1, 2 -> getString(R.string.fp_area_small)
                5 -> getString(R.string.fp_too_fast)
                SAME_AREA -> getString(R.string.fp_same_area)
                else -> message.ifEmpty { null }
            } ?: return
            showTip(text, blink = true)
        }

        override fun onPointerDown() {
            pressed = true
            main.postDelayed(liftTip, 1000)
        }

        override fun onPointerUp() {
            pressed = false
            main.removeCallbacks(liftTip)
            if (tips.text == getString(R.string.fp_lift)) showTip(defaultTip(), blink = false)
        }

        override fun onError(code: Int, message: String) {
            if (state == State.DONE || state == State.ENROLLED) return
            main.removeCallbacks(liftTip)
            if (code == CANCELED && state == State.INIT && restarting) return
            state = State.ERROR
            showError(message.ifEmpty { getString(R.string.fp_error_generic) })
            render()
        }
    }

    private var restarting = false

    private fun start() {
        val session = SetupSessionHolder.session ?: run { finish(); return }
        state = State.INIT
        total = 0
        remaining = -1
        art.reset()
        restarting = false
        render()
        SetupSessionHolder.io.execute {
            val r = session.startFingerprintEnroll({ main.post(it) }, listener)
            if (r != SetupManager.RESULT_OK) main.post { listener.onError(r, "") }
        }
    }

    /** "录入下一个指纹" / the error "重试": a new enrolment of the same session (A11 reset, 200 ms later). */
    private fun restart() {
        val session = SetupSessionHolder.session ?: return
        restarting = true
        removeRetry()
        another.visibility = View.INVISIBLE
        nextButton.visibility = View.INVISIBLE
        if (titleBar.getLeftViewCount() == 0) titleBar.addLeftIcon("widget.titlebar.back").setOnClickListener { goBack() }
        state = State.INIT
        total = 0
        remaining = -1
        art.reset()
        resultView.alpha = 0f
        badge.visibility = View.INVISIBLE
        tips.setTextColor(TIPS_NORMAL)
        render()
        SetupSessionHolder.io.execute {
            session.cancelFingerprintEnroll()
            main.postDelayed({ start() }, 200)
        }
    }

    private fun finishEnroll() {
        state = State.DONE
        main.removeCallbacks(liftTip)
        titleBar.removeAllLeftViews()
        val themes = ThemeManager.from(this)
        resultView.setImageDrawable(themes.getDrawable("app.setupwizard.fp.enroll_correct") ?: ResultMark(this, true))
        resultView.animate().alpha(1f).setDuration(100).setInterpolator(DecelerateInterpolator()).start()
        themes.getDrawable("app.setupwizard.fp.badge_correct")?.let {
            badge.setImageDrawable(it)
            badge.visibility = View.VISIBLE
            badge.scaleX = 0f; badge.scaleY = 0f
            badge.animate().scaleX(1f).scaleY(1f).setStartDelay(150).setDuration(150)
                .setInterpolator(OvershootInterpolator()).start()
        }
        nextButton.visibility = View.VISIBLE
        another.visibility = if (enrolledHere < maxFingerprints) View.VISIBLE else View.INVISIBLE
        render()
    }

    private fun showError(text: CharSequence) {
        val themes = ThemeManager.from(this)
        showTip(text, blink = true)
        // The error picture replaces the line art; the title bar gets "重试" (A11 activate_dlg_positive).
        resultView.setImageDrawable(themes.getDrawable("app.setupwizard.fp.enroll_error") ?: ResultMark(this, false))
        resultView.alpha = 1f
        themes.getDrawable("app.setupwizard.fp.badge_error")?.let {
            badge.setImageDrawable(it)
            badge.visibility = View.VISIBLE
        }
        if (retry == null) {
            retry = SmallButton(this).apply {
                buttonStyle = SmallButton.Style.STANDARD
                setText(R.string.fp_retry)
                setOnClickListener { restart() }
            }
            titleBar.addRightView(retry!!)
        }
    }

    private fun removeRetry() {
        retry?.let { titleBar.removeAllRightViews() }
        retry = null
    }

    // ---- display ----

    private fun centreSteps() = (total + 1) / 2
    private fun edgeSteps() = total / 2
    private fun done() = if (total == 0) 0 else total - remaining.coerceAtLeast(0)
    private fun inEdge() = total > 0 && done() >= centreSteps() && state != State.INIT && remaining > 0

    private fun defaultTip() = getString(if (inEdge()) R.string.fp_tip_edge else R.string.fp_tip_front)

    private fun render() {
        if (state == State.ERROR) {
            progressText.text = ""
        } else {
            progressText.text = when {
                total == 0 -> getString(R.string.fp_center_start)
                done() < centreSteps() -> getString(R.string.fp_center_progress, done(), centreSteps())
                else -> getString(R.string.fp_edge_progress, done() - centreSteps(), edgeSteps())
            }
        }
        art.setProgress(done(), total)
        edgeView.visibility = if (inEdge() && state == State.ENROLLING) View.VISIBLE else View.GONE
        art.visibility = if (state == State.DONE || state == State.ERROR) View.INVISIBLE else View.VISIBLE
        if (state == State.INIT || state == State.ENROLLING) {
            if (tipsBlink == null && !pressedTipShown()) showTip(defaultTip(), blink = false)
        }
        if (state == State.DONE) showTip(getString(R.string.fp_done_tip), blink = false)
    }

    private fun pressedTipShown() = tips.text == getString(R.string.fp_lift) ||
        tips.text == getString(R.string.fp_area_small) || tips.text == getString(R.string.fp_too_fast) ||
        tips.text == getString(R.string.fp_same_area)

    /** A11 updateTipsView: the text, and a blink of 3 x 200 ms for hints (alpha 1 -> 0, reversing). */
    private fun showTip(text: CharSequence, blink: Boolean) {
        tipsBlink?.cancel()
        tipsBlink = null
        tips.alpha = 1f
        tips.setTextColor(if (state == State.ERROR) TIPS_ERROR else TIPS_NORMAL)
        tips.text = text
        if (blink) {
            tipsBlink = ObjectAnimator.ofFloat(tips, View.ALPHA, 1f, 0f).apply {
                duration = 200
                repeatCount = 2
                repeatMode = ValueAnimator.REVERSE
                start()
            }
        }
    }

    // ---- leaving ----

    override fun onNext(): Boolean {
        // 完成: the credential proof is done with; the next page is the complete page.
        main.removeCallbacksAndMessages(null)
        SetupSessionHolder.close()
        return true
    }

    private fun cancelEnroll() {
        val session = SetupSessionHolder.session ?: return
        SetupSessionHolder.io.execute { session.cancelFingerprintEnroll() }
    }

    override fun onStop() {
        super.onStop()
        // A11: leaving the page while it scans cancels and ends it (BaseFingerprintEnrollingActivity.onStop).
        if (state == State.INIT || state == State.ENROLLING) {
            cancelEnroll()
            if (!isChangingConfigurations) finish()
        }
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        tipsBlink?.cancel()
        if (state != State.DONE) cancelEnroll()
        super.onDestroy()
    }

    private companion object {
        const val HEADER = 240f
        const val ART_SIZE = 636f
        const val DONE_DELAY = 100L
        const val SAME_AREA = 1106
        const val CANCELED = 5
        const val TIPS_NORMAL = 0x80000000.toInt()
        const val TIPS_ERROR = 0xFFD44D44.toInt()
    }
}
