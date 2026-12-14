package org.smartiscan.setupwizard.pages

import android.content.BroadcastReceiver
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.StateListDrawable
import android.net.NetworkInfo
import android.net.wifi.ScanResult
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.smartiscan.sdk.theme.ThemeManager
import org.smartiscan.setupwizard.R
import org.smartiscan.setupwizard.frame.WizardPageActivity
import org.smartiscan.ui.Design
import org.smartiscan.ui.app.AlertDialog
import org.smartiscan.ui.widget.ListItem
import org.smartiscan.ui.widget.ListItemSwitch
import org.smartiscan.ui.widget.ListItemText

/**
 * "无线网络" (A11 WifiPickerActivity / WifiSettings in wizard mode without activation, SettingsSmartisan-39,
 * spec-b 4): back arrow, "跳过" on the right and no bottom button (A11: connecting does not move on). Banner
 * (theme app.setupwizard.banner.wifi) joined to the WLAN switch, the state tips, the access points (connected,
 * saved, then by signal), "手动添加网络". A16 calls: WifiManager with NETWORK_SETTINGS (platform signed, reads
 * scan results without the location switch), no SDK. The A11 QR code row, per-network details page (the button opens
 * the system Wi-Fi settings) and activation are left out (user 2026-12-13). The A11 password page slides up as a page; here it is a dialog until the A11 layout is
 * captured (spec-b 14 #2).
 */
class WlanActivity : WizardPageActivity() {
    override val pageId = "wlan"
    override val skipMode = SkipMode.RIGHT_BUTTON
    override val showBottomBar = false
    override fun titleText(): CharSequence = getString(R.string.wifi_settings_title)

    private lateinit var wifi: WifiManager
    private lateinit var switchRow: ListItemSwitch
    private lateinit var tips: TextView
    private lateinit var apBox: LinearLayout
    private val main = Handler(Looper.getMainLooper())
    private var connectingSsid: String? = null
    private var detailedState: NetworkInfo.DetailedState? = null
    private val savedHere = HashSet<String>()

    private val scanTick = object : Runnable {
        override fun run() {
            if (wifi.isWifiEnabled) {
                @Suppress("DEPRECATION")
                if (!wifi.startScan()) Toast.makeText(this@WlanActivity, R.string.wifi_fail_to_scan, Toast.LENGTH_SHORT).show()
            }
            main.postDelayed(this, SCAN_INTERVAL_MS)
        }
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                WifiManager.NETWORK_STATE_CHANGED_ACTION -> {
                    @Suppress("DEPRECATION")
                    val info = intent.getParcelableExtra(WifiManager.EXTRA_NETWORK_INFO, NetworkInfo::class.java)
                    @Suppress("DEPRECATION")
                    detailedState = info?.detailedState
                }
            }
            refresh()
        }
    }

    override fun onCreateContent(parent: FrameLayout) {
        wifi = getSystemService(WifiManager::class.java)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; clipChildren = false }
        val side = px(30f)
        val banner = ThemeManager.from(this).getDrawable("app.setupwizard.banner.wifi")
        if (banner != null) {
            col.addView(View(this).apply { background = banner },
                LinearLayout.LayoutParams(-1, px(459f)).apply { topMargin = px(35f) })
        }
        switchRow = ListItemSwitch(this).apply {
            setTitle(R.string.wifi_settings_title)
            groupPosition = if (banner != null) ListItem.GroupPosition.BOTTOM else ListItem.GroupPosition.SINGLE
            isChecked = wifi.isWifiEnabled
            setOnCheckedChangeListener { _, on ->
                @Suppress("DEPRECATION")
                wifi.isWifiEnabled = on
                refresh()
            }
        }
        col.addView(switchRow, LinearLayout.LayoutParams(-1, -2).apply {
            leftMargin = side; rightMargin = side
            if (banner == null) topMargin = px(35f)
        })
        tips = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(context, 33.75f))
            setTextColor(0xFF787878.toInt())
            setPadding(px(75f), px(7.5f), px(75f), 0)
        }
        col.addView(tips, LinearLayout.LayoutParams(-1, -2))
        apBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(apBox, LinearLayout.LayoutParams(-1, -2).apply {
            leftMargin = side; rightMargin = side; topMargin = px(35f)
        })
        val add = ListItemText(this).apply {
            setTitle(R.string.wifi_add_network)
            titleView.gravity = Gravity.CENTER
            setArrowVisible(false)
            groupPosition = ListItem.GroupPosition.SINGLE
            setOnClickListener { showAddNetwork() }
        }
        col.addView(add, LinearLayout.LayoutParams(-1, -2).apply {
            leftMargin = side; rightMargin = side; topMargin = px(35f); bottomMargin = px(35f)
        })
        val scroll = ScrollView(this).apply { isFillViewport = true }
        scroll.addView(col)
        parent.addView(scroll, FrameLayout.LayoutParams(-1, -1))
    }

    override fun onResume() {
        super.onResume()
        registerReceiver(receiver, IntentFilter().apply {
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
            addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
        }, RECEIVER_NOT_EXPORTED)
        main.post(scanTick)
        refresh()
    }

    override fun onPause() {
        unregisterReceiver(receiver)
        main.removeCallbacks(scanTick)
        super.onPause()
    }

    // ---- list ----

    private class Ap(val ssid: String, val level: Int, val secured: Boolean, val sae: Boolean, val connected: Boolean)

    private fun currentSsid(): String? {
        @Suppress("DEPRECATION")
        val info = wifi.connectionInfo ?: return null
        @Suppress("DEPRECATION")
        val ssid = info.ssid?.removeSurrounding("\"") ?: return null
        return ssid.takeIf { it.isNotEmpty() && it != WifiManager.UNKNOWN_SSID.removeSurrounding("<", ">") && it != "<unknown ssid>" }
    }

    private fun refresh() {
        val state = wifi.wifiState
        switchRow.isChecked = state == WifiManager.WIFI_STATE_ENABLED || state == WifiManager.WIFI_STATE_ENABLING
        val results: List<ScanResult> = if (state == WifiManager.WIFI_STATE_ENABLED) wifi.scanResults else emptyList()
        val connected = currentSsid()
        val aps = results.filter { !it.SSID.isNullOrEmpty() }
            .groupBy { it.SSID }
            .map { (ssid, list) ->
                val best = list.maxBy { it.level }
                val caps = best.capabilities.orEmpty()
                Ap(ssid, best.level, caps.contains("WPA") || caps.contains("WEP") || caps.contains("SAE"),
                    caps.contains("SAE") && !caps.contains("PSK"), ssid == connected)
            }
            .sortedWith(compareByDescending<Ap> { it.connected }.thenByDescending { it.ssid in savedHere }.thenByDescending { it.level })
        tips.visibility = View.VISIBLE
        tips.setText(when (state) {
            WifiManager.WIFI_STATE_ENABLING -> R.string.wifi_starting
            WifiManager.WIFI_STATE_DISABLING -> R.string.wifi_stopping
            WifiManager.WIFI_STATE_ENABLED -> R.string.wifi_empty_list_wifi_on
            else -> R.string.wifi_empty_list_wifi_off
        })
        if (aps.isNotEmpty()) tips.visibility = View.GONE
        apBox.removeAllViews()
        apBox.visibility = if (aps.isEmpty()) View.GONE else View.VISIBLE
        aps.forEachIndexed { i, ap ->
            val row = ListItemText(this).apply {
                val arrowView = getArrowView()
                title = ap.ssid
                val key = if (ap.secured) "app.setupwizard.wifi.signal_lock_${bars(ap.level)}" else "app.setupwizard.wifi.signal_${bars(ap.level)}"
                setIcon(ThemeManager.from(context).getDrawable(key) ?: SignalGlyph(Design.scale(context), bars(ap.level), ap.secured))
                summary = summaryOf(ap)
                // A11: the round detail button is on every row, enabled only for connected or saved networks.
                setArrowVisible(true)
                setupDetailButton(arrowView, ap.connected || ap.ssid in savedHere)
                groupPosition = when {
                    aps.size == 1 -> ListItem.GroupPosition.SINGLE
                    i == 0 -> ListItem.GroupPosition.TOP
                    i == aps.size - 1 -> ListItem.GroupPosition.BOTTOM
                    else -> ListItem.GroupPosition.MIDDLE
                }
                setOnClickListener { onApClicked(ap) }
            }
            apBox.addView(row, LinearLayout.LayoutParams(-1, -2))
        }
    }

    /**
     * A11 AccessPointView.mDetailArrowView (arrow_round_s_btn_*, 90x120 design px). Public API has no per-network
     * details intent, so the button opens the A16 Wi-Fi settings page (Settings.ACTION_WIFI_SETTINGS).
     */
    private fun setupDetailButton(v: ImageView, enabled: Boolean) {
        v.isDuplicateParentStateEnabled = false
        v.setImageDrawable(ThemeManager.from(this).getDrawable("app.setupwizard.wifi.detail")
            ?: detailFallback(Design.scale(this)))
        v.scaleType = ImageView.ScaleType.CENTER
        v.isEnabled = enabled
        v.isClickable = enabled
        v.setOnClickListener {
            try {
                startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
            } catch (_: ActivityNotFoundException) {
            }
        }
    }

    private fun detailFallback(s: Float) = StateListDrawable().apply {
        addState(intArrayOf(-android.R.attr.state_enabled), DetailGlyph(s, 0x4DB4B4B4))
        addState(intArrayOf(android.R.attr.state_pressed), DetailGlyph(s, 0xFFD0D0D0.toInt()))
        addState(intArrayOf(), DetailGlyph(s, 0xFFFFFFFF.toInt()))
    }

    /** Fallback detail button without the theme pictures: a round button with a grey right arrow. */
    private class DetailGlyph(private val s: Float, private val face: Int) : android.graphics.drawable.Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun getIntrinsicWidth() = (90 * s).toInt()
        override fun getIntrinsicHeight() = (120 * s).toInt()
        override fun draw(canvas: Canvas) {
            val cx = bounds.exactCenterX()
            val cy = bounds.exactCenterY()
            val r = 33f * s
            p.style = Paint.Style.FILL; p.color = face
            canvas.drawCircle(cx, cy, r, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f * s; p.color = 0xFFB4B4B4.toInt()
            canvas.drawCircle(cx, cy, r, p)
            p.strokeWidth = 4f * s; p.color = 0xFF787878.toInt(); p.strokeCap = Paint.Cap.ROUND
            canvas.drawLine(cx - 4f * s, cy - 10f * s, cx + 6f * s, cy, p)
            canvas.drawLine(cx + 6f * s, cy, cx - 4f * s, cy + 10f * s, p)
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }

    private fun bars(level: Int) = WifiManager.calculateSignalLevel(level, 4).coerceIn(0, 3)

    private fun summaryOf(ap: Ap): CharSequence? {
        if (ap.connected) return getString(R.string.wifi_connected)
        if (ap.ssid == connectingSsid) {
            @Suppress("DEPRECATION")
            return when (detailedState) {
                NetworkInfo.DetailedState.OBTAINING_IPADDR -> getString(R.string.wifi_obtaining_ip)
                NetworkInfo.DetailedState.FAILED -> getString(R.string.wifi_failed_connect_message)
                else -> getString(R.string.wifi_connecting)
            }
        }
        if (ap.ssid in savedHere) return getString(R.string.wifi_remembered)
        return null
    }

    // ---- connect ----

    private fun onApClicked(ap: Ap) {
        if (ap.connected) return  // A11: details page; the wizard has none
        if (!ap.secured || ap.ssid in savedHere) {
            connect(config(ap.ssid, ap.secured, ap.sae, null))
            return
        }
        askPassword(ap.ssid) { pw -> connect(config(ap.ssid, true, ap.sae, pw)) }
    }

    private fun config(ssid: String, secured: Boolean, sae: Boolean, password: String?): WifiConfiguration =
        WifiConfiguration().apply {
            SSID = "\"" + ssid + "\""
            if (!secured) {
                setSecurityParams(WifiConfiguration.SECURITY_TYPE_OPEN)
            } else {
                setSecurityParams(if (sae) WifiConfiguration.SECURITY_TYPE_SAE else WifiConfiguration.SECURITY_TYPE_PSK)
                if (password != null) preSharedKey = "\"" + password + "\""
            }
        }

    private fun connect(config: WifiConfiguration) {
        val ssid = config.SSID.removeSurrounding("\"")
        connectingSsid = ssid
        wifi.connect(config, object : WifiManager.ActionListener {
            override fun onSuccess() {
                main.post { savedHere.add(ssid); refresh() }
            }

            override fun onFailure(reason: Int) {
                main.post {
                    connectingSsid = null
                    Toast.makeText(this@WlanActivity, R.string.wifi_failed_connect_message, Toast.LENGTH_SHORT).show()
                    refresh()
                }
            }
        })
        refresh()
    }

    private fun passwordField() = EditText(this).apply {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        setSingleLine()
        setHint(R.string.wifi_password)
    }

    private fun askPassword(ssid: String, then: (String) -> Unit) {
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(50f), px(25f), px(50f), 0)
        }
        val field = passwordField()
        body.addView(field)
        body.addView(showPassword(field))
        AlertDialog.Builder(this)
            .setTitle(ssid)
            .setView(body)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.wifi_save) { _, _ ->
                val pw = field.text.toString()
                if (pw.length >= 8) then(pw)
                else Toast.makeText(this, R.string.wifi_failed_connect_message, Toast.LENGTH_SHORT).show()
            }
            .show()
    }

    private fun showPassword(field: EditText) = CheckBox(this).apply {
        setText(R.string.wifi_show_password)
        setOnCheckedChangeListener { _, on ->
            field.inputType = InputType.TYPE_CLASS_TEXT or
                if (on) InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD else InputType.TYPE_TEXT_VARIATION_PASSWORD
            field.setSelection(field.text.length)
        }
    }

    /** "手动添加网络": SSID, security (open / WPA·WPA2 PSK / WPA3 SAE), password. */
    private fun showAddNetwork() {
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(50f), px(25f), px(50f), 0)
        }
        val ssidField = EditText(this).apply { setSingleLine(); setHint(R.string.wifi_ssid) }
        val securities = resources.getStringArray(R.array.wifi_security_entries)
        var security = 1
        val securityRow = TextView(this).apply {
            text = getString(R.string.wifi_security) + ": " + securities[security]
            setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(context, 37.5f))
            setPadding(0, px(25f), 0, px(25f))
        }
        val pwField = passwordField()
        securityRow.setOnClickListener {
            AlertDialog.Builder(this).setTitle(R.string.wifi_security)
                .setSingleChoiceItems(securities, security) { d, which ->
                    security = which
                    securityRow.text = getString(R.string.wifi_security) + ": " + securities[which]
                    pwField.visibility = if (which == 0) View.GONE else View.VISIBLE
                    d.dismiss()
                }.show()
        }
        body.addView(ssidField)
        body.addView(securityRow)
        body.addView(pwField)
        body.addView(showPassword(pwField))
        AlertDialog.Builder(this)
            .setTitle(R.string.wifi_add_network)
            .setView(body)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.wifi_save) { _, _ ->
                val ssid = ssidField.text.toString().trim()
                if (ssid.isEmpty()) return@setPositiveButton
                val pw = pwField.text.toString()
                if (security != 0 && pw.length < 8) {
                    Toast.makeText(this, R.string.wifi_failed_save_message, Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                connect(config(ssid, security != 0, security == 2, if (security == 0) null else pw))
            }
            .show()
    }

    /** Fallback signal icon without the theme pictures: arcs (0..3 lit) and a lock for secured networks. */
    private class SignalGlyph(private val s: Float, private val bars: Int, private val lock: Boolean) :
        android.graphics.drawable.Drawable() {
        private val on = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 5f * s; color = 0xFF666666.toInt(); strokeCap = Paint.Cap.ROUND
        }
        private val off = Paint(on).apply { color = 0x33666666 }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF666666.toInt() }

        override fun getIntrinsicWidth() = (55 * s).toInt()
        override fun getIntrinsicHeight() = (55 * s).toInt()
        override fun draw(canvas: Canvas) {
            val cx = bounds.exactCenterX()
            val by = bounds.bottom - 8f * s
            for (i in 0..3) {
                val r = (10f + i * 12f) * s
                canvas.drawArc(RectF(cx - r, by - r, cx + r, by + r), 225f, 90f, false, if (i <= bars) on else off)
            }
            if (lock) canvas.drawRect(bounds.right - 14f * s, bounds.bottom - 14f * s, bounds.right.toFloat(), bounds.bottom.toFloat(), fill)
        }

        override fun setAlpha(alpha: Int) { on.alpha = alpha; off.alpha = alpha / 5 }
        override fun setColorFilter(cf: android.graphics.ColorFilter?) { on.colorFilter = cf; off.colorFilter = cf }
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }

    companion object {
        private const val SCAN_INTERVAL_MS = 10_000L
    }
}
