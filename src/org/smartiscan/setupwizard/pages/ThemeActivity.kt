package org.smartiscan.setupwizard.pages

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.smartiscan.sdk.theme.ThemeInfo
import org.smartiscan.sdk.theme.ThemeManager
import org.smartiscan.setupwizard.R
import org.smartiscan.setupwizard.frame.WizardPageActivity
import org.smartiscan.themepicker.ThemeActions
import org.smartiscan.themepicker.ThemeCatalog
import org.smartiscan.ui.Design
import org.smartiscan.ui.app.ProgressDialog

/**
 * "桌面主题" (SetupWizard-23, no A11 page, spec-b 7): the installed themes as the P1.1b list (two columns of tiles,
 * the phone frame with the small preview) from the shared SmartiscanThemePicker library. A tap selects (the dot
 * from the theme page on the frame); Next with the current theme goes on, otherwise: the theme is applied behind
 * the loading dialog (up to 60 s), then, if the theme has wallpapers, the P1.1b wallpaper question, then the
 * system actions (wallpaper, Monet seed, sounds) and the next page. A failure shows a toast and stays here.
 * Not shown without a theme pack (placeholder default and themes without previews do not count).
 */
class ThemeActivity : WizardPageActivity() {
    override val pageId = "theme"
    override fun titleText(): CharSequence = getString(R.string.theme_title)

    private lateinit var grid: LinearLayout
    private var themes: List<ThemeInfo> = emptyList()
    private var selectedId: String? = null
    private val tm get() = ThemeManager.from(this)
    private val main = Handler(Looper.getMainLooper())
    private var busy = false
    private var dialog: ProgressDialog? = null
    private var listener: ThemeManager.ThemeListener? = null
    private var timeout: Runnable? = null

    override fun onCreateContent(parent: FrameLayout) {
        val scroll = ScrollView(this).apply {
            overScrollMode = View.OVER_SCROLL_ALWAYS
            isVerticalScrollBarEnabled = false
            ThemeCatalog.tiledBackground(this@ThemeActivity)?.let { background = it }
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(this).apply {
            setText(R.string.theme_local)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(this@ThemeActivity, 37.5f))
            setTextColor(0x80000000.toInt())
            setPadding(px(75f), px(27.5f), 0, px(2.5f))
        })
        grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(grid, LinearLayout.LayoutParams(-1, -2))
        col.addView(View(this), LinearLayout.LayoutParams(-1, px(5f)))
        scroll.addView(col)
        parent.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        themes = ThemeCatalog.pickable(this, cells())
        selectedId = themes.firstOrNull { it.isCurrent }?.id
        refresh()
    }

    private fun cells() = Settings.Secure.getInt(contentResolver, GridActivity.MODE, 20)

    private fun refresh() {
        grid.removeAllViews()
        val rows = (themes.size + 1) / 2
        for (r in 0 until rows) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (c in 0 until 2) {
                val t = themes.getOrNull(r * 2 + c)
                val pos = when {
                    rows == 1 -> "single"
                    r == 0 -> "top"
                    r == rows - 1 -> "bottom"
                    else -> "mid"
                }
                val bgKey = "launcher.picker.tile_${pos}_${if (c == 0) "left" else "right"}"
                row.addView(if (t != null) tile(t, bgKey) else View(this).apply { background = tm.getDrawable(bgKey) },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
            }
            grid.addView(row, LinearLayout.LayoutParams(-1, -2))
        }
    }

    private fun tile(t: ThemeInfo, bgKey: String): View {
        val v = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            minimumHeight = px(606.25f)
            background = tm.getDrawable(bgKey)
            isClickable = true
            setOnClickListener { if (!busy) { selectedId = t.id; refresh() } }
        }
        val phone = FrameLayout(this)
        val preview = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_XY }
        phone.addView(preview, FrameLayout.LayoutParams(px(177.5f), px(350f), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = px(20f) })
        phone.addView(ImageView(this).apply { background = tm.getDrawable("launcher.picker.phone_small") }, FrameLayout.LayoutParams(-2, -2))
        if (t.id == selectedId) {
            phone.addView(ImageView(this).apply {
                setImageDrawable(tm.getDrawable("launcher.picker.dot_selected") ?: SelectedMark(this@ThemeActivity, 55f, false))
            }, FrameLayout.LayoutParams(px(120f), px(120f), Gravity.BOTTOM or Gravity.END))
        }
        v.addView(phone, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = px(67.5f) })
        ThemeCatalog.preview(this, t.id, ThemeCatalog.previewNames(cells(), false)) { preview.setImageDrawable(it) }
        v.addView(TextView(this).apply {
            text = ThemeCatalog.name(t)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(this@ThemeActivity, 37.5f))
            setTextColor(0xCC000000.toInt())
            isSingleLine = true
            ellipsize = android.text.TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = px(20f) })
        if (t.isCurrent) {
            v.addView(TextView(this).apply {
                setText(R.string.theme_current)
                setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(this@ThemeActivity, 25f))
                setTextColor(0x66000000)
            }, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = -px(5f); bottomMargin = px(10f) })
        }
        return v
    }

    /** Next: false while the chosen theme is applied; the page moves on itself when that is done. */
    override fun onNext(): Boolean {
        if (busy) return false
        val t = themes.firstOrNull { it.id == selectedId } ?: return true
        if (t.isCurrent) return true
        apply(t)
        return false
    }

    private fun apply(t: ThemeInfo) {
        busy = true
        dialog = ThemeActions.loadingDialog(this).also { it.show() }
        var done = false
        val applied = Runnable {
            if (done) return@Runnable
            done = true
            stopWaiting()
            afterApplied(t)
        }
        val l = ThemeManager.ThemeListener { info -> if (info.id == t.id) main.post(applied) }
        listener = l
        tm.addListener(mainExecutor, l)
        val failed = Runnable { if (!done) { done = true; fail("timeout ${t.id}", null) } }
        timeout = failed
        main.postDelayed(failed, ThemeActions.APPLY_TIMEOUT_MS)
        val app = applicationContext
        Thread {
            try {
                val m = ThemeManager.from(app)
                if (m.current?.id == t.id) main.post(applied) else m.apply(t.id)
            } catch (e: Exception) {
                main.post { if (!done) { done = true; fail("apply ${t.id}", e) } }
            }
        }.start()
    }

    private fun stopWaiting() {
        listener?.let { tm.removeListener(it) }
        listener = null
        timeout?.let { main.removeCallbacks(it) }
        timeout = null
    }

    private fun fail(what: String, e: Exception?) {
        Log.w(TAG, what, e)
        stopWaiting()
        dialog?.dismiss()
        dialog = null
        busy = false
        Toast.makeText(this, R.string.setup_theme_apply_failed, Toast.LENGTH_SHORT).show()
    }

    /** The theme is current: the wallpaper question if it has wallpapers (the API only sees the current theme's keys), then the system actions. */
    private fun afterApplied(t: ThemeInfo) {
        dialog?.dismiss()
        dialog = null
        if (isDestroyed) return
        val hasWallpaper = try {
            tm.openWallpaper("wallpaper.home.default")?.use { true } ?: tm.openWallpaper("wallpaper.lock.default")?.use { true } ?: false
        } catch (e: Exception) {
            false
        }
        if (hasWallpaper) ThemeActions.ask(this, t) { systemActions(t, it) } else systemActions(t, false)
    }

    private fun systemActions(t: ThemeInfo, wallpaper: Boolean) {
        dialog = ThemeActions.loadingDialog(this).also { it.show() }
        ThemeActions.systemActions(applicationContext, t.id, wallpaper) {
            dialog?.dismiss()
            dialog = null
            busy = false
            if (!isDestroyed) goNext()
        }
    }

    override fun onDestroy() {
        stopWaiting()
        dialog?.dismiss()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "SetupWizardTheme"

        /** The page shows when a theme pack is installed (the placeholder default and themes without previews do not count). */
        fun hasThemes(context: Context): Boolean = try {
            ThemeCatalog.pickable(context, Settings.Secure.getInt(context.contentResolver, GridActivity.MODE, 20)).isNotEmpty()
        } catch (e: Exception) {
            false
        }
    }
}
