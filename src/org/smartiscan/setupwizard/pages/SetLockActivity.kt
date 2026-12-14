package org.smartiscan.setupwizard.pages

import android.animation.ObjectAnimator
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Arrays
import org.smartiscan.sdk.setup.SetupManager
import org.smartiscan.setupwizard.R
import org.smartiscan.setupwizard.frame.WizardPageActivity
import org.smartiscan.setupwizard.pages.lock.SetupPatternGrid
import org.smartiscan.setupwizard.pages.lock.SetupPinDots
import org.smartiscan.setupwizard.pages.lock.SetupPinPad
import org.smartiscan.setupwizard.pages.lock.SetupSessionHolder
import org.smartiscan.ui.Design
import org.smartiscan.ui.Fonts
import org.smartiscan.ui.widget.SmallButton

/**
 * The set-lock page of the fingerprint step (A11 ChooseLockPattern / ChooseLockPassword in the wizard, spec-b 9.3):
 * a pattern, a 4 or 6 digit PIN or a password, entered twice, or (mode VERIFY) the credential the device has, entered
 * once. Light page, drawn here (not the lockscreen controls, Q18). FLAG_SECURE (Q21).
 *
 * The credential is a ByteArray that goes into [SetupManager] (which wipes it) and into nothing else: no Bundle, no
 * log, no Toast. The first entry is kept only until the second one is compared and wiped on every other path and in
 * onDestroy. On success the [SetupManager.Session] goes to [SetupSessionHolder] and the page returns RESULT_OK.
 */
class SetLockActivity : WizardPageActivity() {
    override val pageId = "fingerprint"
    override val backMode = BackMode.NO_ARROW
    override val showBottomBar = false
    override val contentBackground: Int = Color.WHITE

    private enum class Kind { PATTERN, PIN4, PIN6, PASSWORD }
    private enum class Stage { INTRO, CONFIRM }

    private val verify get() = intent.getBooleanExtra(EXTRA_VERIFY, false)
    private lateinit var kind: Kind
    private var stage = Stage.INTRO
    private var busy = false

    private lateinit var header: TextView
    private lateinit var left: SmallButton
    private lateinit var right: SmallButton
    private var dots: SetupPinDots? = null
    private var grid: SetupPatternGrid? = null
    private var field: EditText? = null

    // PIN entry and the first entry of the two (wiped by [wipe]).
    private val digits = ByteArray(PIN_MAX)
    private var digitCount = 0
    private var first: ByteArray? = null
    private var firstPattern: List<Int>? = null

    override fun titleText(): CharSequence {
        kind = kindOf(intent)
        return getString(
            when {
                verify -> R.string.lock_verify_title
                kind == Kind.PATTERN -> R.string.lock_type_pattern
                kind == Kind.PIN4 -> R.string.lock_type_pin4
                kind == Kind.PIN6 -> R.string.lock_type_pin6
                else -> R.string.lock_type_password
            }
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Debuggable builds only: a screenshot of the page can be taken when started with extra NO_SECURE (spec-b 9.3.3).
        val noSecure = android.os.Build.TYPE != "user" && intent.getBooleanExtra(EXTRA_NO_SECURE, false)
        if (!noSecure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    private fun kindOf(i: android.content.Intent): Kind = when (i.getIntExtra(EXTRA_TYPE, 0)) {
        TYPE_PATTERN -> Kind.PATTERN
        TYPE_PIN4 -> Kind.PIN4
        TYPE_PIN6 -> Kind.PIN6
        else -> Kind.PASSWORD
    }

    private val variablePin get() = verify && kind.let { it == Kind.PIN4 || it == Kind.PIN6 }
    private fun pinLength() = when {
        variablePin -> 0
        kind == Kind.PIN4 -> 4
        else -> 6
    }

    override fun onCreateContent(parent: FrameLayout) {
        kind = kindOf(intent)
        left = SmallButton(this).apply {
            buttonStyle = SmallButton.Style.BACK
            setText(R.string.lock_cancel)
            setOnClickListener { onLeft() }
        }
        titleBar.addLeftView(left)
        right = SmallButton(this).apply {
            buttonStyle = SmallButton.Style.HIGHLIGHT
            setOnClickListener { onRight() }
        }
        titleBar.addRightView(right)
        right.visibility = View.GONE

        header = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(context, if (kind == Kind.PATTERN) 45f else 35f))
            setTextColor(HEADER_NORMAL)
            gravity = Gravity.CENTER
            typeface = Fonts.typeface(context, Fonts.WEIGHT_REGULAR)
        }
        when (kind) {
            Kind.PATTERN -> buildPattern(parent)
            Kind.PIN4, Kind.PIN6 -> buildPin(parent)
            Kind.PASSWORD -> buildPassword(parent)
        }
        resetHeader()
    }

    // ---- builders ----

    private fun buildPattern(parent: FrameLayout) {
        val g = SetupPatternGrid(this)
        grid = g
        g.listener = object : SetupPatternGrid.Listener {
            override fun onPatternStart() = onPatternStartDrawing()

            override fun onPatternDetected(cells: List<Int>) = onPattern(cells)
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        col.addView(header, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = px(30f) })
        col.addView(g, LinearLayout.LayoutParams(-2, -2))
        parent.addView(col, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL))
    }

    private fun buildPin(parent: FrameLayout) {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        // A11 choose_lock_pwd_header_text_margin_top = 620 on the screen, below the 240 of status bar and title bar.
        col.addView(header, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(PIN_HEADER_TOP - 240f) })
        val d = SetupPinDots(this).apply { slots = pinLength() }
        dots = d
        col.addView(d, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(50f) })
        parent.addView(col, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))
        val pad = SetupPinPad(this)
        pad.listener = object : SetupPinPad.Listener {
            override fun onDigit(digit: Int) = onPinDigit(digit)
            override fun onDelete() = onPinDelete()
        }
        parent.addView(pad, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        if (variablePin) {
            right.setText(R.string.lock_btn_ok)
            right.visibility = View.VISIBLE
            enableRight(false)
        }
    }

    private fun buildPassword(parent: FrameLayout) {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(header, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(PASSWORD_HEADER_TOP - 240f) })
        val f = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            filters = arrayOf(InputFilter.LengthFilter(PASSWORD_MAX))
            // The text is the credential: never put it into the saved instance state (an EditText always freezes
            // its text, so its state saving is off as a whole).
            isSaveEnabled = false
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(context, 54f))
            setTextColor(0xFF333333.toInt())
            background = null
            isSingleLine = true
            setOnEditorActionListener { _, id, _ ->
                if (id == EditorInfo.IME_ACTION_DONE) { onRight(); true } else false
            }
        }
        field = f
        col.addView(f, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = px(60f); leftMargin = px(90f); rightMargin = px(90f)
        })
        val line = View(this).apply { setBackgroundColor(0xFFE0E0E0.toInt()) }
        col.addView(line, LinearLayout.LayoutParams(-1, maxOf(1, px(2f))).apply { leftMargin = px(90f); rightMargin = px(90f) })
        parent.addView(col, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))
        right.setText(if (verify) R.string.lock_btn_ok else R.string.lock_btn_continue)
        right.visibility = View.VISIBLE
        f.post {
            f.requestFocus()
            getSystemService(InputMethodManager::class.java)?.showSoftInput(f, 0)
        }
    }

    // ---- header and title bar buttons ----

    private fun setHeader(text: CharSequence, warning: Boolean) {
        header.text = text
        header.setTextColor(if (warning) HEADER_WARNING else HEADER_NORMAL)
        dots?.wrong = warning
        grid?.wrong = warning
    }

    private fun resetHeaderColor() {
        header.setTextColor(HEADER_NORMAL)
        grid?.wrong = false
    }

    private fun resetHeader() {
        val res = when {
            verify -> R.string.lock_verify_header
            kind == Kind.PATTERN -> if (stage == Stage.INTRO) R.string.lock_pattern_intro else R.string.lock_pattern_confirm
            kind == Kind.PASSWORD -> if (stage == Stage.INTRO) R.string.lock_pwd_choose else R.string.lock_pwd_confirm
            else -> if (stage == Stage.INTRO) R.string.lock_pin_choose else R.string.lock_pin_confirm
        }
        setHeader(getString(res), false)
    }

    private fun enableRight(on: Boolean) {
        right.isEnabled = on
        right.alpha = if (on) 1f else 0.4f
    }

    private fun onLeft() {
        if (busy) return
        if (kind == Kind.PATTERN && !verify && onPatternLeft()) return
        goBack()
    }

    private fun onRight() {
        if (busy) return
        when (kind) {
            Kind.PATTERN -> onPatternRight()
            Kind.PASSWORD -> onPasswordRight()
            else -> if (variablePin && digitCount >= PIN_MIN) submit(SetupManager.CREDENTIAL_PIN, digits.copyOf(digitCount))
        }
    }

    // ---- pattern (A11 ChooseLockPattern.Stage) ----
    //
    // Introduction (cancel, no right button) -> drawing ("完成后松开手指", cancel disabled) -> < 4 points: ChoiceTooShort
    // (left "清除", red, drawn again at once) / >= 4: NeedToConfirm (cancel) -> same: ChoiceConfirmed (right "确定"
    // saves) / different: ConfirmWrong (right "重新绘制", red, drawing again compares again). Wrong patterns clear
    // after 2 s. A11 shows a tick icon for "确定"; no theme key has it, so it is the text button.

    private enum class PatternStage { INTRO, TOO_SHORT, NEED_CONFIRM, CONFIRM_WRONG, CONFIRMED }

    private var pStage = PatternStage.INTRO
    private val clearGrid = Runnable { grid?.clear() }

    private fun onPatternStartDrawing() {
        if (busy) return
        grid?.removeCallbacks(clearGrid)
        grid?.wrong = false
        if (verify) { resetHeaderColor(); return }
        header.setTextColor(HEADER_NORMAL)
        header.setText(R.string.lock_pattern_inprogress)
        left.isEnabled = false
        right.visibility = View.GONE
    }

    private fun updatePatternStage(st: PatternStage) {
        pStage = st
        left.isEnabled = true
        val g = grid ?: return
        g.removeCallbacks(clearGrid)
        when (st) {
            PatternStage.INTRO -> {
                firstPattern = null
                g.clear(); g.inputEnabled = true
                setHeader(getString(R.string.lock_pattern_intro), false)
                left.setText(R.string.lock_cancel)
                right.visibility = View.GONE
            }
            PatternStage.TOO_SHORT -> {
                g.inputEnabled = true
                setHeader(getString(R.string.lock_pattern_too_short, PATTERN_MIN), true)
                shake(header)
                left.setText(R.string.lock_btn_clear)
                right.visibility = View.GONE
                g.postDelayed(clearGrid, 2000)
            }
            PatternStage.NEED_CONFIRM -> {
                g.clear(); g.inputEnabled = true
                setHeader(getString(R.string.lock_pattern_confirm), false)
                left.setText(R.string.lock_cancel)
                right.visibility = View.GONE
            }
            PatternStage.CONFIRM_WRONG -> {
                g.inputEnabled = true
                setHeader(getString(R.string.lock_pattern_mismatch), true)
                shake(header)
                left.setText(R.string.lock_cancel)
                right.setText(R.string.lock_btn_redraw)
                right.visibility = View.VISIBLE
                enableRight(true)
                g.postDelayed(clearGrid, 2000)
            }
            PatternStage.CONFIRMED -> {
                g.inputEnabled = false
                setHeader(getString(R.string.lock_pattern_confirmed), false)
                left.setText(R.string.lock_cancel)
                right.setText(R.string.lock_btn_ok)
                right.visibility = View.VISIBLE
                enableRight(true)
            }
        }
    }

    private fun onPattern(cells: List<Int>) {
        if (busy) return
        if (verify) {
            if (cells.size < PATTERN_MIN) {
                setHeader(getString(R.string.lock_pattern_too_short, PATTERN_MIN), true)
                shake(header)
                grid?.postDelayed(clearGrid, 2000)
                return
            }
            submit(SetupManager.CREDENTIAL_PATTERN, patternBytes(cells))
            return
        }
        when (pStage) {
            PatternStage.INTRO, PatternStage.TOO_SHORT -> {
                if (cells.size < PATTERN_MIN) { updatePatternStage(PatternStage.TOO_SHORT); return }
                firstPattern = cells
                updatePatternStage(PatternStage.NEED_CONFIRM)
            }
            PatternStage.NEED_CONFIRM, PatternStage.CONFIRM_WRONG -> {
                updatePatternStage(if (cells == firstPattern) PatternStage.CONFIRMED else PatternStage.CONFIRM_WRONG)
            }
            PatternStage.CONFIRMED -> Unit
        }
    }

    private fun onPatternLeft(): Boolean {
        if (pStage == PatternStage.TOO_SHORT) { updatePatternStage(PatternStage.INTRO); return true }
        return false
    }

    private fun onPatternRight() {
        if (verify) return
        when (pStage) {
            PatternStage.CONFIRM_WRONG -> updatePatternStage(PatternStage.INTRO)
            PatternStage.CONFIRMED -> firstPattern?.let { submit(SetupManager.CREDENTIAL_PATTERN, patternBytes(it)) }
            else -> Unit
        }
    }

    private fun patternBytes(cells: List<Int>) = ByteArray(cells.size) { ('1'.code + cells[it]).toByte() }

    // ---- PIN ----

    private fun onPinDigit(d: Int) {
        if (busy || digitCount >= PIN_MAX) return
        if (pinLength() > 0 && digitCount >= pinLength()) return
        if (header.currentTextColor == HEADER_WARNING) resetHeader()
        digits[digitCount++] = ('0'.code + d).toByte()
        dots?.filled = digitCount
        if (variablePin) enableRight(digitCount >= PIN_MIN)
        if (pinLength() > 0 && digitCount == pinLength()) onPinFull()
    }

    private fun onPinDelete() {
        if (busy || digitCount == 0) return
        digits[--digitCount] = 0
        dots?.filled = digitCount
        if (variablePin) enableRight(digitCount >= PIN_MIN)
    }

    private fun onPinFull() {
        val entry = digits.copyOf(digitCount)
        clearDigits()
        when (stage) {
            Stage.INTRO -> {
                first = entry
                stage = Stage.CONFIRM
                resetHeader()
            }
            Stage.CONFIRM -> {
                val f = first
                if (f != null && MessageDigest.isEqual(f, entry)) {
                    Arrays.fill(entry, 0)
                    first = null
                    submit(SetupManager.CREDENTIAL_PIN, f)
                } else {
                    Arrays.fill(entry, 0)
                    wipeFirst()
                    stage = Stage.INTRO
                    setHeader(getString(R.string.lock_pin_mismatch), true)
                    shake(header)
                }
            }
        }
    }

    // ---- password ----

    private fun fieldBytes(): ByteArray? {
        val f = field ?: return null
        val text = f.text
        val chars = CharArray(text.length)
        text.getChars(0, text.length, chars, 0)
        try {
            val buf = StandardCharsets.UTF_8.encode(CharBuffer.wrap(chars))
            val out = ByteArray(buf.remaining())
            buf.get(out)
            if (buf.hasArray()) Arrays.fill(buf.array(), 0)
            return out
        } finally {
            Arrays.fill(chars, '\u0000')
        }
    }

    private fun onPasswordRight() {
        val f = field ?: return
        val bytes = fieldBytes() ?: return
        // Printable ASCII only (what the system accepts without "invalid characters").
        if (bytes.any { it < 32 || it > 126 }) {
            Arrays.fill(bytes, 0)
            f.text.clear()
            setHeader(getString(R.string.lock_pwd_illegal), true)
            shake(header)
            return
        }
        if (verify) {
            f.text.clear()
            submit(SetupManager.CREDENTIAL_PASSWORD, bytes)
            return
        }
        if (bytes.size < PIN_MIN) {
            Arrays.fill(bytes, 0)
            f.text.clear()
            setHeader(getString(R.string.lock_pwd_too_short, PIN_MIN), true)
            shake(header)
            return
        }
        f.text.clear()
        when (stage) {
            Stage.INTRO -> {
                first = bytes
                stage = Stage.CONFIRM
                resetHeader()
                right.setText(R.string.lock_btn_ok)
            }
            Stage.CONFIRM -> {
                val prev = first
                if (prev != null && MessageDigest.isEqual(prev, bytes)) {
                    wipeFirst()
                    submit(SetupManager.CREDENTIAL_PASSWORD, bytes)
                } else {
                    Arrays.fill(bytes, 0)
                    wipeFirst()
                    stage = Stage.INTRO
                    setHeader(getString(R.string.lock_pwd_mismatch), true)
                    shake(header)
                    right.setText(R.string.lock_btn_continue)
                }
            }
        }
    }

    // ---- hand over ----

    private fun submit(type: Int, credential: ByteArray) {
        busy = true
        clearDigits()
        val appContext: Context = applicationContext
        SetupSessionHolder.io.execute {
            val out = IntArray(1)
            val manager = SetupManager.from(appContext)
            // The SDK wipes [credential] before it returns, whatever the result.
            val session = if (verify) manager.verifyLockCredential(type, credential, out)
            else manager.setInitialLockCredential(type, credential, out)
            runOnUiThread { onResult(session, out[0]) }
        }
    }

    private fun onResult(session: SetupManager.Session?, code: Int) {
        busy = false
        if (isDestroyed) {
            session?.let { s -> SetupSessionHolder.io.execute { s.close() } }
            return
        }
        if (session != null) {
            SetupSessionHolder.set(session)
            if (!verify) Toast.makeText(this, R.string.lock_success, Toast.LENGTH_SHORT).show()
            setResult(RESULT_OK)
            finish()
            return
        }
        val message = when (code) {
            SetupManager.RESULT_WRONG_CREDENTIAL -> R.string.lock_wrong
            SetupManager.RESULT_THROTTLED -> R.string.lock_throttled
            else -> R.string.lock_failed
        }
        // A failed set starts over; a failed verify keeps the page for the next try.
        stage = Stage.INTRO
        if (kind == Kind.PATTERN && !verify) updatePatternStage(PatternStage.INTRO)
        grid?.apply { clear(); inputEnabled = true }
        field?.text?.clear()
        setHeader(getString(message), true)
        shake(header)
        if (kind == Kind.PASSWORD) right.setText(if (verify) R.string.lock_btn_ok else R.string.lock_btn_continue)
    }

    // ---- wiping ----

    private fun clearDigits() {
        Arrays.fill(digits, 0)
        digitCount = 0
        dots?.filled = 0
        if (variablePin) enableRight(false)
    }

    private fun wipeFirst() {
        first?.let { Arrays.fill(it, 0) }
        first = null
    }

    override fun onDestroy() {
        clearDigits()
        wipeFirst()
        firstPattern = null
        field?.text?.clear()
        super.onDestroy()
    }

    /** A11 shakeAnimator: 25 px over 400 ms. */
    private fun shake(v: View) {
        val d = Design.pxF(this, 25f)
        ObjectAnimator.ofFloat(v, View.TRANSLATION_X, 0f, -d, d, -d, d, -d / 2, d / 2, 0f).setDuration(400).start()
    }

    companion object {
        const val EXTRA_TYPE = "org.smartiscan.setupwizard.extra.LOCK_TYPE"
        const val EXTRA_NO_SECURE = "org.smartiscan.setupwizard.extra.NO_SECURE"
        const val EXTRA_VERIFY = "org.smartiscan.setupwizard.extra.LOCK_VERIFY"
        const val TYPE_PATTERN = 1
        const val TYPE_PIN4 = 2
        const val TYPE_PIN6 = 3
        const val TYPE_PASSWORD = 4

        private const val PIN_MIN = 4
        private const val PIN_MAX = 16
        private const val PASSWORD_MAX = 16
        private const val PATTERN_MIN = 4
        private const val PIN_HEADER_TOP = 620f
        private const val PASSWORD_HEADER_TOP = 627.5f
        private const val HEADER_NORMAL = 0x66000000
        private val HEADER_WARNING = 0xFFD44D44.toInt()
    }
}
