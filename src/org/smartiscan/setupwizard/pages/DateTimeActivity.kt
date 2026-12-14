package org.smartiscan.setupwizard.pages

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import android.text.format.DateFormat
import android.util.Log
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import java.util.Calendar
import java.util.Date
import java.util.TimeZone
import org.smartiscan.sdk.theme.ThemeManager
import org.smartiscan.setupwizard.R
import org.smartiscan.setupwizard.frame.WizardPageActivity
import org.smartiscan.ui.app.DatePickerDialog
import org.smartiscan.ui.app.TimePickerDialog
import org.smartiscan.ui.widget.ListItem
import org.smartiscan.ui.widget.ListItemSwitch
import org.smartiscan.ui.widget.ListItemText

/**
 * "设置日期和时间" (A11 DateTimeSettingsFragment in wizard mode, SettingsSmartisan-43, spec-b 8): the clock card
 * (theme app.setupwizard.banner.date, a drawn clock when the theme has none), the date / time / timezone rows (always
 * enabled, the auto switch is hidden as in the A11 wizard) and the "24 小时制" switch. Date and time go through
 * [AlarmManager.setTime], the timezone through [TimeZoneActivity]. auto_time* is not touched (user 2026-12-13, Q14).
 */
class DateTimeActivity : WizardPageActivity() {
    override val pageId = "datetime"
    override fun titleText(): CharSequence = getString(R.string.datetime_title)
    override fun nextLabel(): CharSequence = getString(R.string.setup_locale_next)

    private lateinit var dateRow: ListItemText
    private lateinit var timeRow: ListItemText
    private lateinit var zoneRow: ListItemText
    private lateinit var hour24: ListItemSwitch

    private val tick = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // The process default zone follows the broadcast later than this receiver may run.
            if (intent.action == Intent.ACTION_TIMEZONE_CHANGED) TimeZone.setDefault(null)
            refresh()
        }
    }

    override fun onCreateContent(parent: FrameLayout) {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        val side = px(30f)
        val banner = ThemeManager.from(this).getDrawable("app.setupwizard.banner.date")
        val group = LinearLayout.LayoutParams(-1, -2).apply { leftMargin = side; rightMargin = side }

        col.addView(View(this).apply {
            if (banner != null) {
                background = banner
            } else {
                background = ThemeManager.from(this@DateTimeActivity).getDrawable("widget.list.bg.top")
                foreground = ClockFallback(this@DateTimeActivity)
            }
        }, LinearLayout.LayoutParams(-1, px(BANNER_HEIGHT)).apply {
            leftMargin = side; rightMargin = side; topMargin = px(TOP_MARGIN)
        })

        dateRow = row(R.string.datetime_date, ListItem.GroupPosition.MIDDLE) { pickDate() }
        timeRow = row(R.string.datetime_time, ListItem.GroupPosition.MIDDLE) { pickTime() }
        zoneRow = row(R.string.datetime_zone, ListItem.GroupPosition.BOTTOM) {
            startActivity(Intent(this, TimeZoneActivity::class.java))
        }
        for (r in listOf(dateRow, timeRow, zoneRow)) col.addView(r, group)

        hour24 = ListItemSwitch(this).apply {
            setTitle(R.string.datetime_24h)
            groupPosition = ListItem.GroupPosition.SINGLE
            isChecked = DateFormat.is24HourFormat(this@DateTimeActivity)
            setOnCheckedChangeListener { _, on ->
                Settings.System.putString(contentResolver, Settings.System.TIME_12_24, if (on) "24" else "12")
                refresh()
            }
        }
        col.addView(hour24, LinearLayout.LayoutParams(-1, -2).apply {
            leftMargin = side; rightMargin = side; topMargin = px(35f); bottomMargin = px(35f)
        })

        val scroll = ScrollView(this).apply { isFillViewport = true; clipChildren = false }
        scroll.addView(col)
        parent.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        refresh()
    }

    private fun row(title: Int, position: ListItem.GroupPosition, click: () -> Unit) = ListItemText(this).apply {
        setTitle(title)
        groupPosition = position
        setOnClickListener { click() }
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        registerReceiver(tick, filter)
        refresh()
    }

    override fun onStop() {
        unregisterReceiver(tick)
        super.onStop()
    }

    /** A11 updateTimeAndDateDisplay: the three values and the switch follow the system. */
    private fun refresh() {
        if (!::zoneRow.isInitialized) return
        val now = Date()
        dateRow.setSubtitle(DateFormat.getDateFormat(this).format(now))
        timeRow.setSubtitle(DateFormat.getTimeFormat(this).format(now))
        zoneRow.setSubtitle(gmtText(TimeZone.getDefault(), now.time, shortHour = true))
        val is24 = DateFormat.is24HourFormat(this)
        if (hour24.isChecked != is24) hour24.isChecked = is24
    }

    private fun pickDate() {
        val c = Calendar.getInstance()
        DatePickerDialog(this, { _, y, m, d ->
            val t = Calendar.getInstance()
            t.set(y, m, d)
            setSystemTime(t.timeInMillis)
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
    }

    private fun pickTime() {
        val c = Calendar.getInstance()
        TimePickerDialog(this, { _, h, m ->
            val t = Calendar.getInstance()
            t.set(Calendar.HOUR_OF_DAY, h)
            t.set(Calendar.MINUTE, m)
            t.set(Calendar.SECOND, 0)
            t.set(Calendar.MILLISECOND, 0)
            setSystemTime(t.timeInMillis)
        }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), DateFormat.is24HourFormat(this)).show()
    }

    /** A11 setDate / setTime: nothing after 2038-01-19 03:14:07 UTC (the 32-bit limit). */
    private fun setSystemTime(millis: Long) {
        if (millis / 1000 < Int.MAX_VALUE) {
            try {
                getSystemService(AlarmManager::class.java).setTime(millis)
            } catch (e: SecurityException) {
                Log.w(TAG, "setTime refused", e)
            }
        }
        refresh()
    }

    companion object {
        private const val TAG = "SmartiscanSetupWizard"

        // Design px; measured on the emulator so the card spans y 282~733 as in A11 wz-datetime.png.
        private const val TOP_MARGIN = 42f
        private const val BANNER_HEIGHT = 452f

        /**
         * A11 ZonePicker.getTimezoneText / the "gmt" summary: GMT+8:00 ([shortHour], date page value) or the
         * zero padded GMT+08:00 of the list rows.
         */
        fun gmtText(tz: TimeZone, atMillis: Long, shortHour: Boolean): String {
            val offset = tz.getOffset(atMillis)
            val minutes = Math.abs(offset) / 60000
            val h = minutes / 60
            val m = minutes % 60
            val sign = if (offset < 0) '-' else '+'
            return if (shortHour) String.format(java.util.Locale.ROOT, "GMT%c%d:%02d", sign, h, m) else String.format("GMT%c%02d:%02d", sign, h, m)
        }
    }
}
