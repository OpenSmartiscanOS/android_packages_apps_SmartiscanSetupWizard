package org.smartiscan.setupwizard.pages

import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.smartiscan.sdk.setup.SetupManager
import org.smartiscan.sdk.theme.ThemeManager
import org.smartiscan.setupwizard.R
import org.smartiscan.setupwizard.frame.WizardPageActivity
import org.smartiscan.setupwizard.pages.lock.SetupSessionHolder
import org.smartiscan.ui.Design
import org.smartiscan.ui.app.AlertDialog
import org.smartiscan.ui.app.MenuDialog

/**
 * "设置指纹解锁" (A11 FingerprintEnrollWizardActivity in wizard mode, SettingsSmartisan-44, spec-b 9.2): the banner
 * (theme app.setupwizard.banner.fingerprint, line art when the theme has none), three tips, "开始设置", and the
 * title bar "跳过" with a confirm dialog. No back.
 *
 * "开始设置": a device that has a credential asks for it once ([SetLockActivity] in verify mode); one without a
 * credential first goes through "设置锁屏密码" -> the type menu -> the set-lock page. Either way a session
 * ([SetupSessionHolder]) results and [FingerprintEnrollActivity] opens. Only the SDK sees the credential.
 */
class FingerprintIntroActivity : WizardPageActivity() {
    override val pageId = "fingerprint"
    override val backMode = BackMode.BLOCKED
    override val skipMode = SkipMode.RIGHT_BUTTON
    override fun titleText(): CharSequence = getString(R.string.fp_title)
    override fun nextLabel(): CharSequence = getString(R.string.fp_begin)

    private val main = Handler(Looper.getMainLooper())
    private var checking = false

    override fun onCreateContent(parent: FrameLayout) {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        val side = px(30f)
        val banner = ThemeManager.from(this).getDrawable("app.setupwizard.banner.fingerprint")
        // A11 draws the picture at its own height (467; the card shows 450 of it, the rest is transparent) and the tips
        // keep their position: the first tip's top margin takes up the difference. Measured: stretching it to 450 made the art 9 px short.
        val bannerHeight = banner?.intrinsicHeight?.takeIf { it > 0 } ?: px(BANNER_HEIGHT)
        val bannerUp = if (banner != null) px(5f) else 0 // measured: the picture's art sits 5 px lower in it than in the A11 card
        val tipsShift = bannerHeight - px(BANNER_HEIGHT) - bannerUp
        col.addView(View(this).apply { background = banner ?: FingerprintBannerFallback(this@FingerprintIntroActivity) },
            LinearLayout.LayoutParams(-1, bannerHeight).apply {
                leftMargin = side; rightMargin = side; topMargin = px(BANNER_TOP) - bannerUp
            })
        // 3 tips: 77 from the left, 33.75 px #787878; gaps 20 (A11 fingerprint_setup_tips margins)
        for ((i, res) in intArrayOf(R.string.fp_tip1, R.string.fp_tip2, R.string.fp_tip3).withIndex()) {
            col.addView(TextView(this).apply {
                setText(res)
                setTextSize(TypedValue.COMPLEX_UNIT_PX, Design.textPx(context, 33.75f))
                setTextColor(0xFF787878.toInt())
                // A11 wz-fp.png: 40 px line pitch, paragraphs 106 px apart (2 lines + 26)
                includeFontPadding = false
                isFallbackLineSpacing = false
                lineHeight = px(40f)
            }, LinearLayout.LayoutParams(-1, -2).apply {
                leftMargin = px(77f); rightMargin = px(77f)
                topMargin = if (i == 0) px(TIPS_TOP) - tipsShift else px(26f)
            })
        }
        val scroll = ScrollView(this).apply { isFillViewport = true; clipChildren = false }
        scroll.addView(col)
        col.setPadding(0, 0, 0, px(40f))
        parent.addView(scroll, FrameLayout.LayoutParams(-1, -1))
    }

    override fun onNext(): Boolean {
        begin()
        return false
    }

    override fun onSkip() {
        AlertDialog.Builder(this)
            .setTitle(R.string.fp_skip_title)
            .setMessage(R.string.fp_skip_message)
            .setCancelable(false)
            .setPositiveButton(R.string.skip) { _, _ ->
                SetupSessionHolder.close()
                goNext()
            }
            .setNegativeButton(R.string.fp_continue_enroll, null)
            .show()
    }

    private fun begin() {
        if (checking) return
        if (SetupSessionHolder.session != null) {
            openEnroll()
            return
        }
        checking = true
        SetupSessionHolder.io.execute {
            val type = SetupManager.from(applicationContext).getLockCredentialType()
            main.post {
                checking = false
                if (isDestroyed) return@post
                when (type) {
                    SetupManager.CREDENTIAL_NONE -> askSetLock()
                    SetupManager.CREDENTIAL_PATTERN -> verify(SetLockActivity.TYPE_PATTERN)
                    SetupManager.CREDENTIAL_PIN -> verify(SetLockActivity.TYPE_PIN4)
                    SetupManager.CREDENTIAL_PASSWORD -> verify(SetLockActivity.TYPE_PASSWORD)
                    else -> android.widget.Toast.makeText(this, R.string.lock_failed, android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    /** A11 setup_lockscreen dialog, then the type menu (no wallet entry). */
    private fun askSetLock() {
        AlertDialog.Builder(this)
            .setTitle(R.string.lock_setup_title)
            .setMessage(R.string.lock_setup_message)
            .setCancelable(false)
            .setPositiveButton(R.string.lock_setup_positive) { _, _ -> chooseType() }
            .setNegativeButton(R.string.lock_cancel, null)
            .show()
    }

    private fun chooseType() {
        val menu = MenuDialog(this)
        menu.titleView.setText(R.string.lock_type_title)
        menu.setItems(
            arrayOf(
                getString(R.string.lock_type_pattern), getString(R.string.lock_type_pin4),
                getString(R.string.lock_type_pin6), getString(R.string.lock_type_password),
            )
        ) { dialog, which ->
            dialog.dismiss()
            val type = when (which) {
                0 -> SetLockActivity.TYPE_PATTERN
                1 -> SetLockActivity.TYPE_PIN4
                2 -> SetLockActivity.TYPE_PIN6
                else -> SetLockActivity.TYPE_PASSWORD
            }
            startActivityForResult(Intent(this, SetLockActivity::class.java).putExtra(SetLockActivity.EXTRA_TYPE, type), REQ_LOCK)
        }
        menu.setPositiveButtonGone()
        menu.setNegativeButton { menu.dismiss() }
        menu.show()
    }

    private fun verify(type: Int) {
        startActivityForResult(
            Intent(this, SetLockActivity::class.java)
                .putExtra(SetLockActivity.EXTRA_TYPE, type).putExtra(SetLockActivity.EXTRA_VERIFY, true),
            REQ_LOCK,
        )
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_LOCK && resultCode == RESULT_OK && SetupSessionHolder.session != null) openEnroll()
    }

    private fun openEnroll() {
        startActivityForResult(Intent(this, FingerprintEnrollActivity::class.java), REQ_ENROLL)
    }

    override fun onDestroy() {
        // A page that is gone for good takes the credential proof with it.
        if (isFinishing) SetupSessionHolder.close()
        super.onDestroy()
    }

    private companion object {
        const val REQ_LOCK = 1
        const val REQ_ENROLL = 2
        const val BANNER_TOP = 33f
        const val BANNER_HEIGHT = 450f
        const val TIPS_TOP = 17f
    }
}
