package org.smartiscan.setupwizard.pages

import android.app.LocaleManager
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.Settings
import android.telephony.TelephonyManager
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.Locale
import java.util.concurrent.Executors
import org.smartiscan.sdk.setup.SetupManager
import org.smartiscan.sdk.theme.ThemeManager
import org.smartiscan.setupwizard.R
import org.smartiscan.setupwizard.frame.WizardPageActivity
import org.smartiscan.ui.Design
import org.smartiscan.ui.app.AlertDialog
import org.smartiscan.ui.widget.ListItem
import org.smartiscan.ui.widget.ListItemCheck

/**
 * "欢迎" (A11 LocalePickerFragment in wizard mode, SettingsSmartisan-38, spec-b 3): no back, ⓘ device info on the
 * right, "请选择系统语言" and the five languages of our strings (fixed list, labels in their own language). A tap
 * makes the language the first system language at once (SetupManager, the system recreates the page in the new
 * language); the other languages of the list stay. A second finger held 5 s turns on the screen reader when the
 * device configures one (config_setup_screen_reader, empty by default).
 */
class LanguageActivity : WizardPageActivity() {
    override val pageId = "language"
    override val backMode = BackMode.BLOCKED
    override fun titleText(): CharSequence = getString(R.string.setup_locale_title)

    /** A11 Settings button_next_step (ja 次のステップ, ko 다음 단계), not the wizard package string. */
    override fun nextLabel(): CharSequence = getString(R.string.setup_locale_next)

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val rows = ArrayList<Pair<String, ListItemCheck>>()
    private val readerTimeout = Runnable { enableScreenReader() }
    private var readerArmed = false

    override fun onCreateContent(parent: FrameLayout) {
        titleBar.addRightView(infoButton())
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val head = TextView(this).apply {
            setText(R.string.setup_locale_list_title)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(context, 33.75f))
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFF787878.toInt())
            includeFontPadding = false
        }
        col.addView(head, LinearLayout.LayoutParams(-2, -2).apply {
            // wz-locale.png: subtitle 276~307, card top 325 (the row background adds its own 8 px inset)
            leftMargin = px(77f); topMargin = px(26f); bottomMargin = px(10f)
        })
        val tags = resources.getStringArray(R.array.setup_locale_tags)
        val labels = resources.getStringArray(R.array.setup_locale_labels)
        val first = systemFirstLocale()
        for (i in tags.indices) {
            val row = ListItemCheck(this).apply {
                title = labels[i]
                groupPosition = when (i) {
                    0 -> ListItem.GroupPosition.TOP
                    tags.size - 1 -> ListItem.GroupPosition.BOTTOM
                    else -> ListItem.GroupPosition.MIDDLE
                }
                isChecked = sameLocale(Locale.forLanguageTag(tags[i]), first)
                setOnClickListener { choose(tags[i]) }
            }
            rows.add(tags[i] to row)
            col.addView(row, LinearLayout.LayoutParams(-1, -2).apply { leftMargin = px(30f); rightMargin = px(30f) })
        }
        val scroll = ScrollView(this).apply { isFillViewport = true }
        scroll.addView(col)
        parent.addView(scroll, FrameLayout.LayoutParams(-1, -1))
    }

    private fun systemFirstLocale(): Locale? =
        getSystemService(LocaleManager::class.java)?.systemLocales?.takeIf { !it.isEmpty }?.get(0)

    private fun sameLocale(a: Locale, b: Locale?) =
        b != null && a.language == b.language && a.country == b.country

    /** A11 setLocale: no confirmation; the configuration change brings the new language to this page. */
    private fun choose(tag: String) {
        for ((t, row) in rows) row.isChecked = t == tag
        io.execute {
            if (!SetupManager.from(this).setSystemLocale(tag)) Log.w(TAG, "setSystemLocale($tag) refused")
        }
    }

    override fun onDestroy() {
        main.removeCallbacks(readerTimeout)
        io.shutdown()
        super.onDestroy()
    }

    // ---- ⓘ device info (A11 device_info_layout) ----

    private fun infoButton(): View {
        val v = ImageView(this)
        val d = ThemeManager.from(this).getDrawable("app.setupwizard.titlebar.info")
        if (d != null) v.setImageDrawable(d) else v.setImageDrawable(InfoGlyph(Design.scale(this)))
        v.scaleType = ImageView.ScaleType.CENTER
        // wz-locale.png: the ⓘ glyph spans x 998~1041; the title bar keeps the view's right edge, so a 24 px
        // right padding moves the glyph 24 px left onto the A11 position (measured on the emulator).
        v.setPadding(0, 0, px(24f), 0)
        v.layoutParams = LinearLayout.LayoutParams(px(114f), px(90f))
        v.contentDescription = getString(R.string.setup_device_info_title)
        v.setOnClickListener { showDeviceInfo() }
        return v
    }

    private fun showDeviceInfo() {
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(50f), px(50f), px(50f), px(50f))
        }
        fun group(title: Int, value: String?) {
            if (value.isNullOrEmpty()) return
            body.addView(TextView(this).apply {
                setText(title)
                setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(context, 37.5f))
                setTextColor(0xFF999999.toInt())
            })
            body.addView(TextView(this).apply {
                text = value
                setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(context, 30f))
                setTextColor(0xFF333333.toInt())
            }, LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = px(25f) })
        }
        group(R.string.setup_model_number, android.os.Build.MODEL)
        group(R.string.setup_storage_capacity, storageText())
        group(R.string.setup_status_imei, imeiText())
        AlertDialog.Builder(this)
            .setTitle(R.string.setup_device_info_title)
            .setView(body)
            .setCancelable(false)
            .setNegativeButton(R.string.setup_dlg_close, null)
            .setPositiveButton(R.string.setup_dlg_confirm, null)
            .show()
    }

    /** A11 getStorageVersion: total internal bytes rounded up to a power of two, in GB or TB. */
    private fun storageText(): String {
        val total = StatFs(Environment.getDataDirectory().path).totalBytes
        var gb = 1L
        while (gb * 1_000_000_000L < total) gb *= 2
        return if (gb >= 1024) "${gb / 1024} TB" else "$gb GB"
    }

    private fun imeiText(): String? = try {
        val tm = getSystemService(TelephonyManager::class.java)
        (0 until (tm?.activeModemCount ?: 0)).mapNotNull { tm?.getImei(it) }.joinToString("\n")
    } catch (e: SecurityException) {
        null
    }

    // ---- screen reader: a second finger held 5 s (A11 GestureDetector) ----

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_POINTER_DOWN -> if (ev.actionIndex == 1 && screenReader() != null) {
                readerArmed = true
                main.postDelayed(readerTimeout, READER_HOLD_MS)
                return true
            } else cancelReader()
            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> cancelReader()
        }
        if (readerArmed) return true
        return super.dispatchTouchEvent(ev)
    }

    private fun cancelReader() {
        readerArmed = false
        main.removeCallbacks(readerTimeout)
    }

    private fun screenReader(): String? = getString(R.string.config_setup_screen_reader).takeIf { it.isNotEmpty() }

    private fun enableScreenReader() {
        readerArmed = false
        val service = screenReader() ?: return
        val cr = contentResolver
        val enabled = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
        if (enabled.split(':').contains(service)) return
        Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            if (enabled.isEmpty()) service else "$enabled:$service")
        Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
    }

    /** Fallback ⓘ without the theme picture: grey disc with a white "i" (A11 43 x 43). */
    private class InfoGlyph(private val s: Float) : android.graphics.drawable.Drawable() {
        private val disc = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFB2B2B2.toInt() }
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            textSize = 30f * s
        }

        override fun getIntrinsicWidth() = (43 * s).toInt()
        override fun getIntrinsicHeight() = (43 * s).toInt()
        override fun draw(canvas: Canvas) {
            val r = bounds.width().coerceAtMost(bounds.height()) / 2f
            canvas.drawCircle(bounds.exactCenterX(), bounds.exactCenterY(), r, disc)
            canvas.drawText("i", bounds.exactCenterX(), bounds.exactCenterY() - (text.ascent() + text.descent()) / 2, text)
        }

        override fun setAlpha(alpha: Int) { disc.alpha = alpha; text.alpha = alpha }
        override fun setColorFilter(cf: android.graphics.ColorFilter?) { disc.colorFilter = cf }
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }

    companion object {
        private const val TAG = "SmartiscanSetupWizard"
        private const val READER_HOLD_MS = 5000L
    }
}
