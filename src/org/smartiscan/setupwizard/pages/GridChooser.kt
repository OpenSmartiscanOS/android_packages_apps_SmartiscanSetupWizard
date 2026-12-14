package org.smartiscan.setupwizard.pages

import android.app.Activity
import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.smartiscan.sdk.theme.ThemeManager
import org.smartiscan.ui.Design

/**
 * The body of the grid page and the grid theme page (A11 launcher_choose / grid_theme_choose, spec-b 5.3): a
 * white preview area with the large picture (582 x 1260) under the phone frame, and the option strip (254 high
 * at the content bottom) with the thumbnails (pitch 219), the "selected" mark on the chosen one and the
 * titles (25 px, #333333 chosen / #999999 not). Pictures are theme keys (app.setupwizard.grid.* / gridtheme.*)
 * with drawn stand-ins when the theme has none.
 */
class GridChooser(
    private val activity: Activity,
    parent: FrameLayout,
    private val options: List<Option>,
    selected: Int,
    private val onSelected: (Int) -> Unit,
) {
    /** [previewKey] / [thumbKey]: theme keys; [fallback]: the text drawn without them (the grid number). */
    class Option(val label: String, val thumbKey: String, val previewKey: String, val fallback: String, val color: Int)

    var selected = selected
        private set
    private val tm = ThemeManager.from(activity)
    private val preview = ImageView(activity).apply { scaleType = ImageView.ScaleType.FIT_XY }
    private val marks = ArrayList<View>()
    private val titles = ArrayList<TextView>()

    private fun px(v: Float) = Design.px(activity, v)

    init {
        val area = FrameLayout(activity).apply { setBackgroundColor(0xFFFFFFFF.toInt()) }
        area.addView(preview, FrameLayout.LayoutParams(px(582f), px(1260f), Gravity.CENTER))
        val frame = ImageView(activity).apply {
            // A11: a 714 x 1490.5 box, the 714 x 1604 xxhdpi picture fitted to its height (x 0.929 = 663.4 wide)
            scaleType = ImageView.ScaleType.FIT_XY
            setImageDrawable(tm.getDrawable("app.setupwizard.grid.phone_frame") ?: PhoneOutline(activity))
        }
        // A11 body y 423~1738: 22 below the centred position (the picture is not symmetric)
        area.addView(frame, FrameLayout.LayoutParams(px(663.4f), px(1490.5f), Gravity.CENTER).apply { topMargin = px(22f) })
        parent.addView(area, FrameLayout.LayoutParams(-1, -1).apply { bottomMargin = px(254f) })

        val bar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = tm.getDrawable("app.setupwizard.grid.slider_bg") ?: BarBackground(activity)
        }
        options.forEachIndexed { i, o -> bar.addView(item(i, o), LinearLayout.LayoutParams(px(219f), -1)) }
        parent.addView(bar, FrameLayout.LayoutParams(-1, px(254f), Gravity.BOTTOM))
        show()
    }

    private fun item(i: Int, o: Option): View {
        val box = FrameLayout(activity).apply { isClickable = true; setOnClickListener { select(i) } }
        val tw = px(86f)
        val th = px(156f)
        val thumb = ImageView(activity).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageDrawable(tm.getDrawable(o.thumbKey) ?: LabelDrawable(activity, o.fallback, o.color, 20f, 10f))
        }
        box.addView(thumb, FrameLayout.LayoutParams(tw, th, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = px(36f) })
        val mark = ImageView(activity).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setImageDrawable(tm.getDrawable("app.setupwizard.grid.option_selected") ?: SelectedMark(activity, 55f, true))
        }
        marks.add(mark)
        box.addView(mark, FrameLayout.LayoutParams(tw, th, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = px(36f) })
        val title = TextView(activity).apply {
            text = o.label
            includeFontPadding = false
            setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(activity, 25f))
        }
        titles.add(title)
        box.addView(title, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = px(198f) })
        return box
    }

    fun select(i: Int) {
        if (i == selected) return
        selected = i
        show()
        onSelected(i)
    }

    private fun show() {
        val o = options[selected]
        val d: Drawable = tm.getDrawable(o.previewKey) ?: LabelDrawable(activity, o.fallback, o.color, 80f, 24f)
        preview.setImageDrawable(d)
        marks.forEachIndexed { i, v -> v.visibility = if (i == selected) View.VISIBLE else View.INVISIBLE }
        titles.forEachIndexed { i, t -> t.setTextColor(if (i == selected) 0xFF333333.toInt() else 0xFF999999.toInt()) }
    }
}
