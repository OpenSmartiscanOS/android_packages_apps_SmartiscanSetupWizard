package org.smartiscan.setupwizard.pages

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import org.smartiscan.sdk.theme.ThemeManager
import org.smartiscan.setupwizard.R
import org.smartiscan.setupwizard.frame.WizardPageActivity
import org.smartiscan.ui.Design
import org.smartiscan.ui.OneHandMode
import org.smartiscan.ui.widget.ListItem
import org.smartiscan.ui.widget.ListItemCheck

/**
 * "左右手模式" (A11 OneHandModeSettingsActivity, SetupWizard-08/-12, spec-a 4). A11 R2 skipped it; we show the
 * T2/U1/M1 layout (user 2026-12-13): phone sketch 447.5 x 781.7 centred 125 below the content top, key labels
 * beside and below it (26.25 px #5F5F5F), the two choices at the content bottom. Choosing writes at once.
 * Only keys the device has are labelled (config_onehand_*; houji: the right side only).
 */
class OneHandActivity : WizardPageActivity() {
    override val pageId = "onehand"
    override fun titleText(): CharSequence = getString(R.string.one_hand_mode_title)

    private lateinit var leftLabel: TextView
    private lateinit var rightLabel: TextView
    private lateinit var navLeft: TextView
    private lateinit var navRight: TextView
    private lateinit var rightRow: ListItemCheck
    private lateinit var leftRow: ListItemCheck

    override fun onCreateContent(parent: FrameLayout) {
        val hasLeft = resources.getBoolean(R.bool.config_onehand_left_key)
        val hasRight = resources.getBoolean(R.bool.config_onehand_right_keys)
        val hasNav = resources.getBoolean(R.bool.config_onehand_nav_keys)
        val w = px(447.5f)
        val h = px(781.7f)
        val sketch = View(this)
        sketch.background = ThemeManager.from(this).getDrawable("app.setupwizard.onehand_phone")
            ?: PhoneSketch(this, hasLeft, hasRight)
        val sketchLeft = (Design.shortSide(this) - w) / 2
        parent.addView(sketch, FrameLayout.LayoutParams(w, h, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
            .apply { topMargin = px(125f) })

        val labelTop = px(125f) + px(355f)
        leftLabel = label().also {
            parent.addView(it, FrameLayout.LayoutParams(sketchLeft - px(12.5f), -2, Gravity.TOP or Gravity.LEFT)
                .apply { topMargin = labelTop })
            it.gravity = Gravity.RIGHT
            it.visibility = if (hasLeft) View.VISIBLE else View.INVISIBLE
        }
        rightLabel = label().also {
            parent.addView(it, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.LEFT)
                .apply { topMargin = labelTop; leftMargin = sketchLeft + w + px(12.5f) })
            it.visibility = if (hasRight) View.VISIBLE else View.INVISIBLE
        }
        // "回到桌面" under the sketch, the menu / back labels 17.5 (Korean 50) to its sides.
        val gap = px(if (resources.configuration.locales[0].language == "ko") 50f else 17.5f)
        val nav = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        navLeft = label()
        navRight = label()
        val home = label().apply { setText(R.string.text_home) }
        nav.addView(navLeft, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = gap })
        nav.addView(home, LinearLayout.LayoutParams(-2, -2))
        nav.addView(navRight, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = gap })
        nav.visibility = if (hasNav) View.VISIBLE else View.INVISIBLE
        parent.addView(nav, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
            .apply { topMargin = px(125f) + h + px(6.65f) })

        // The two choices at the content bottom: right hand above left hand (A11 layout_above / alignParentBottom).
        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        rightRow = choice(R.string.one_hand_mode_right_hand_prefer, ListItem.GroupPosition.TOP, OneHandMode.RIGHT)
        leftRow = choice(R.string.one_hand_mode_left_hand_prefer, ListItem.GroupPosition.BOTTOM, OneHandMode.LEFT)
        rows.addView(rightRow, LinearLayout.LayoutParams(-1, -2))
        rows.addView(leftRow, LinearLayout.LayoutParams(-1, -2))
        parent.addView(rows, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
            leftMargin = px(30f); rightMargin = px(30f)
        })
        show(OneHandMode.get(this))
    }

    private fun label() = TextView(this).apply {
        // dp in A11 (10.5dp = 26.25 px), not scaled by the font size
        setTextSize(TypedValue.COMPLEX_UNIT_PX, px(26.25f).toFloat())
        setTextColor(0xFF5F5F5F.toInt())
    }

    private fun choice(text: Int, position: ListItem.GroupPosition, mode: Int) = ListItemCheck(this).apply {
        setTitle(text)
        groupPosition = position
        setOnClickListener { choose(mode) }
    }

    /** A11 OneHandModeSettingsActivity: the choice is written right away, the labels follow (spec-a 4.3, 4.4). */
    private fun choose(mode: Int) {
        val cr = contentResolver
        val right = mode == OneHandMode.RIGHT
        Settings.Secure.putInt(cr, OneHandMode.KEY, mode)
        Settings.Secure.putInt(cr, KEY_HARDWARE_BUTTONS, if (right) 1 else 0)
        Settings.Secure.putInt(cr, KEY_SWITCHING_ORIENTATION, if (right) 0 else 1)
        Settings.Secure.putInt(cr, KEY_DIALPAD_LEFT, if (right) 0 else 1)
        show(mode)
    }

    private fun show(mode: Int) {
        val right = mode == OneHandMode.RIGHT
        rightRow.isChecked = right
        leftRow.isChecked = !right
        leftLabel.setText(if (right) R.string.text_brightness else R.string.text_volume)
        rightLabel.setText(if (right) R.string.text_volume else R.string.text_brightness)
        navLeft.setText(if (right) R.string.text_menu else R.string.text_back)
        navRight.setText(if (right) R.string.text_back else R.string.text_menu)
    }

    /** Fallback sketch without the theme picture: a phone outline with the side keys the device has. */
    private class PhoneSketch(context: Context, private val left: Boolean, private val right: Boolean) :
        android.graphics.drawable.Drawable() {
        private val s = Design.scale(context)
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4f * s
            color = 0xFFBFBFBF.toInt()
        }

        override fun draw(canvas: Canvas) {
            val b = bounds
            val inset = 24f * s
            val body = RectF(b.left + inset, b.top + 4f * s, b.right - inset, b.bottom - 4f * s)
            canvas.drawRoundRect(body, 60f * s, 60f * s, paint)
            // A11 picture: one key on the left (y 318 of 938), three on the right (188 / 233 / 374)
            fun key(x: Float, y0: Float, len: Float) =
                canvas.drawLine(x, b.top + y0 * s * 5 / 6, x, b.top + (y0 + len) * s * 5 / 6, paint)
            if (left) key(body.left - 6f * s, 280f, 80f)
            if (right) { key(body.right + 6f * s, 160f, 50f); key(body.right + 6f * s, 215f, 40f); key(body.right + 6f * s, 340f, 70f) }
        }

        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(cf: android.graphics.ColorFilter?) { paint.colorFilter = cf }
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }

    companion object {
        const val KEY_HARDWARE_BUTTONS = "smartiscan_key_hardware_buttons"
        const val KEY_SWITCHING_ORIENTATION = "smartiscan_launcher_switching_orientation"
        const val KEY_DIALPAD_LEFT = "smartiscan_dialpad_left_mode"
    }
}
