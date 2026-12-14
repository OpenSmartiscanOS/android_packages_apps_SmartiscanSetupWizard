package org.smartiscan.setupwizard.pages

import android.app.AlarmManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ListView
import android.icu.text.Collator
import android.icu.text.TimeZoneNames
import android.icu.util.TimeZone as IcuTimeZone
import java.util.Locale
import java.util.concurrent.Executors
import org.smartiscan.setupwizard.R
import org.smartiscan.setupwizard.frame.WizardPageActivity
import org.smartiscan.ui.widget.ListItem
import org.smartiscan.ui.widget.ListItemCheck

/**
 * The timezone list (A11 ZonePickerActivity / ZonePicker, spec-b 8.3), a page of its own like A11: the title bar
 * arrow and the system back return to the date page, a tap on a row sets the zone and returns. It lies on the
 * wizard stack with the id of the date page, so a reboot resumes on the date page.
 *
 * The list is built from public ICU data (Q15): one row per city (the canonical location zones, about 400), sorted by
 * UTC offset and then by name. The row shows the city and "GMT+08:00" and ticks the current zone.
 * It is built on a worker thread; rows are views of a plain [ListView] (recycled), so a few hundred rows scroll
 * without cost.
 */
class TimeZoneActivity : WizardPageActivity() {
    override val pageId = "datetime"
    override val showBottomBar = false
    override fun titleText(): CharSequence = getString(R.string.datetime_zone_title)

    private class Zone(val name: String, val offset: Int, val gmt: String, val id: String)

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var zones: List<Zone> = emptyList()
    private var current = -1
    private lateinit var list: ListView
    private val adapter = object : BaseAdapter() {
        override fun getCount() = zones.size
        override fun getItem(position: Int) = zones[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = (convertView as? ListItemCheck) ?: ListItemCheck(this@TimeZoneActivity).apply {
                layoutParams = AbsListView.LayoutParams(-1, -2)
            }
            val z = zones[position]
            row.setTitle(z.name)
            row.setSummary(z.gmt)
            row.groupPosition = when (position) {
                0 -> if (zones.size == 1) ListItem.GroupPosition.SINGLE else ListItem.GroupPosition.TOP
                zones.size - 1 -> ListItem.GroupPosition.BOTTOM
                else -> ListItem.GroupPosition.MIDDLE
            }
            row.isChecked = position == current
            row.setOnClickListener { choose(z) }
            return row
        }
    }

    override fun onCreateContent(parent: FrameLayout) {
        list = ListView(this).apply {
            divider = null
            dividerHeight = 0
            selector = ColorDrawable(Color.TRANSPARENT)
            cacheColorHint = Color.TRANSPARENT
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            clipToPadding = false
            // The cards sit 30 from the sides (as the other pages); 35 above the first and below the last row.
            setPadding(px(30f), px(35f), px(30f), px(35f))
        }
        list.adapter = adapter
        parent.addView(list, FrameLayout.LayoutParams(-1, -1))
        val locale = resources.configuration.locales[0]
        io.execute {
            val built = build(locale)
            main.post {
                if (isDestroyed) return@post
                zones = built.first
                current = built.second
                adapter.notifyDataSetChanged()
                if (current >= 0) list.setSelectionFromTop(current, px(400f))
            }
        }
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private fun choose(z: Zone) {
        try {
            getSystemService(AlarmManager::class.java).setTimeZone(z.id)
        } catch (e: SecurityException) {
            Log.w(TAG, "setTimeZone(${z.id}) refused", e)
        }
        java.util.TimeZone.setDefault(null)
        finish()
    }

    /**
     * The rows and the index of the current zone (-1 when none matches): one row per city (ICU canonical location
     * zones, about 400), labelled with the localized exemplar city ("上海", "香港"; user 2026-12-14), sorted by offset
     * and then by name. Cities with the same name get their region name appended.
     */
    private fun build(locale: Locale): Pair<List<Zone>, Int> {
        val now = System.currentTimeMillis()
        val names = TimeZoneNames.getInstance(locale)
        val ids = IcuTimeZone.getAvailableIDs(IcuTimeZone.SystemTimeZoneType.CANONICAL_LOCATION, null, null)
        val cities = ids.associateWith { id ->
            names.getExemplarLocationName(id)?.takeIf { it.isNotEmpty() }
                ?: id.substringAfterLast('/').replace('_', ' ')
        }
        val duplicated = cities.values.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
        val collator = Collator.getInstance(locale)
        val rows = ids.map { id ->
            val offset = IcuTimeZone.getTimeZone(id).getOffset(now)
            var name = cities.getValue(id)
            if (name in duplicated) {
                val region = IcuTimeZone.getRegion(id)
                val regionName = Locale.Builder().setRegion(region).build().getDisplayCountry(locale)
                if (regionName.isNotEmpty()) name = "$name ($regionName)"
            }
            Zone(name, offset, gmt(offset), id)
        }.sortedWith { a, b -> if (a.offset != b.offset) a.offset.compareTo(b.offset) else collator.compare(a.name, b.name) }

        val here = IcuTimeZone.getCanonicalID(java.util.TimeZone.getDefault().id) ?: java.util.TimeZone.getDefault().id
        var index = rows.indexOfFirst { it.id == here }
        if (index < 0) {
            val offset = java.util.TimeZone.getDefault().getOffset(now)
            index = rows.indexOfFirst { it.offset == offset }
        }
        return rows to index
    }

    private fun gmt(offset: Int): String = DateTimeActivity.gmtText(
        java.util.SimpleTimeZone(offset, "gmt"), 0L, shortHour = false)

    private companion object {
        const val TAG = "SmartiscanSetupWizard"
    }
}
