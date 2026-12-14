package org.smartiscan.setupwizard.pages

import android.content.Context
import android.provider.Settings
import android.widget.FrameLayout
import org.smartiscan.setupwizard.R
import org.smartiscan.setupwizard.frame.WizardPageActivity

/**
 * "选择默认桌面" (A11 LauncherChooseActivity, wizard form, SettingsSmartisan-41, spec-b 5): no title bar arrow
 * (the system back still goes back), the 12 / 20 grid choice (config_setup_launcher_grids) with the large
 * preview. Next writes smartiscan_launcher_mode and smartiscan_launcher_overview (A11 launcher_mode and
 * multi_block_mode); the desktop reads them in onResume. Shown when at least two grids are offered.
 */
class GridActivity : WizardPageActivity() {
    override val pageId = "grid"
    override val backMode = BackMode.NO_ARROW
    override val contentBackground = 0xFFFFFFFF.toInt()
    override fun titleText(): CharSequence = getString(R.string.grid_title)

    private lateinit var grids: List<Int>
    private lateinit var chooser: GridChooser

    override fun onCreateContent(parent: FrameLayout) {
        grids = options(this)
        val current = Settings.Secure.getInt(contentResolver, MODE, DEFAULT_MODE)
        val initial = grids.indexOf(current).let { if (it < 0) grids.lastIndex else it }
        chooser = GridChooser(this, parent, grids.map { n ->
            GridChooser.Option(getString(label(n)), "app.setupwizard.grid.thumb_$n", "app.setupwizard.grid.preview_$n",
                n.toString(), if (n == 12) 0xFF3A7BD5.toInt() else 0xFF6FA3E8.toInt())
        }, initial) { }
    }

    override fun onNext(): Boolean {
        val n = grids[chooser.selected]
        Settings.Secure.putInt(contentResolver, MODE, n)
        Settings.Secure.putInt(contentResolver, OVERVIEW, OVERVIEWS.getValue(n))
        return true
    }

    private fun label(n: Int) = when (n) {
        9 -> R.string.grid_9
        12 -> R.string.grid_12
        16 -> R.string.grid_16
        else -> R.string.grid_20
    }

    companion object {
        /** The keys of the desktop (LauncherSettings.MODE / OVERVIEW; the desktop reads them in onResume). */
        const val MODE = "smartiscan_launcher_mode"
        const val OVERVIEW = "smartiscan_launcher_overview"
        private const val DEFAULT_MODE = 20

        /** The grids of the desktop (GridMode) and their page overview (A11 multi_block_mode: 9 -> 36, 12 -> 48, 16 -> 64, 20 -> 80). */
        private val OVERVIEWS = mapOf(9 to 36, 12 to 48, 16 to 64, 20 to 80)

        /** The configured grids the desktop supports, in the configured order; 20 alone if none is left (spec-b 5.2). */
        fun options(context: Context): List<Int> {
            val list = context.resources.getStringArray(R.array.config_setup_launcher_grids)
                .mapNotNull { it.trim().toIntOrNull() }.filter { it in OVERVIEWS }.distinct()
            return list.ifEmpty { listOf(20) }
        }
    }
}
