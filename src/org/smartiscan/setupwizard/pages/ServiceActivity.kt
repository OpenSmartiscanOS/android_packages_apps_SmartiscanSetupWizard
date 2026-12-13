package org.smartiscan.setupwizard.pages

import android.location.LocationManager
import android.os.Process
import android.util.TypedValue
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.smartiscan.sdk.theme.ThemeManager
import org.smartiscan.setupwizard.R
import org.smartiscan.setupwizard.frame.WizardPageActivity
import org.smartiscan.ui.Design
import org.smartiscan.ui.widget.ListItem
import org.smartiscan.ui.widget.ListItemSwitch

/**
 * "服务" (A11 ServiceActivity, SetupWizard-10/-04, spec-a 5): no back; the location picture card (theme
 * app.setupwizard.service_location, 27.5 below the content top), the "定位服务" switch joined to it, and the tips
 * text (33.75 px #80000000, 75 side padding). The user experience programme of A11 is left out (user 2026-12-13).
 * The switch shows the real location state and writes only when the user flips it.
 */
class ServiceActivity : WizardPageActivity() {
    override val pageId = "service"
    override val backMode = BackMode.BLOCKED
    override fun titleText(): CharSequence = getString(R.string.service_title)

    override fun onCreateContent(parent: FrameLayout) {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        val side = px(30f)
        val picture = ThemeManager.from(this).getDrawable("app.setupwizard.service_location")
        if (picture != null) {
            val card = View(this).apply { background = picture }
            col.addView(card, LinearLayout.LayoutParams(-1, picture.intrinsicHeight.coerceAtLeast(px(458f)))
                .apply { topMargin = px(27.5f) })
        }
        val location = getSystemService(LocationManager::class.java)
        val user = Process.myUserHandle()
        val row = ListItemSwitch(this).apply {
            setTitle(R.string.location_title)
            groupPosition = if (picture != null) ListItem.GroupPosition.BOTTOM else ListItem.GroupPosition.SINGLE
            isChecked = location.isLocationEnabledForUser(user)
            setOnCheckedChangeListener { _, on -> location.setLocationEnabledForUser(on, user) }
        }
        col.addView(row, LinearLayout.LayoutParams(-1, -2).apply {
            leftMargin = side; rightMargin = side
            if (picture == null) topMargin = px(27.5f)
        })
        val tips = TextView(this).apply {
            setText(R.string.location_tips)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(context, 33.75f))
            setTextColor(0x80000000.toInt())
            setShadowLayer(0.1f, 0f, Design.pxF(context, 2f), 0x2DFFFFFF)
            setPadding(px(75f), 0, px(75f), 0)
        }
        col.addView(tips, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = px(7.5f); bottomMargin = px(35f)
        })
        val scroll = ScrollView(this).apply { isFillViewport = true; clipChildren = false }
        scroll.addView(col)
        parent.addView(scroll, FrameLayout.LayoutParams(-1, -1).apply { bottomMargin = px(43.75f) })
    }
}
