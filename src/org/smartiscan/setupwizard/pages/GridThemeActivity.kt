package org.smartiscan.setupwizard.pages

import android.provider.Settings
import android.widget.FrameLayout
import org.smartiscan.setupwizard.R
import org.smartiscan.setupwizard.frame.WizardPageActivity

/**
 * "选择主题" (A11 GridThemeChooseActivity, wizard form, SettingsSmartisan-42, spec-b 6): material (0) or
 * transparent (1) cells of the desktop, thumbnails and large preview following the grid chosen before. The title
 * bar has the back arrow (A11 code, no wizard capture). Next writes smartiscan_launcher_grid_theme.
 */
class GridThemeActivity : WizardPageActivity() {
    override val pageId = "gridtheme"
    override val contentBackground = 0xFFFFFFFF.toInt()
    override fun titleText(): CharSequence = getString(R.string.gridtheme_title)

    private lateinit var chooser: GridChooser

    override fun onCreateContent(parent: FrameLayout) {
        // A11 shows the 12 pictures for 9 and the 20 pictures for 16
        val mode = Settings.Secure.getInt(contentResolver, GridActivity.MODE, 20)
        val n = if (mode >= 16) 20 else 12
        val current = Settings.Secure.getInt(contentResolver, KEY, 1)
        chooser = GridChooser(this, parent, listOf(
            GridChooser.Option(getString(R.string.gridtheme_material), "app.setupwizard.gridtheme.thumb_material_$n",
                "app.setupwizard.grid.preview_$n", getString(R.string.gridtheme_material), 0xFF3A7BD5.toInt()),
            GridChooser.Option(getString(R.string.gridtheme_transparent), "app.setupwizard.gridtheme.thumb_transparent_$n",
                "app.setupwizard.gridtheme.preview_transparent_$n", getString(R.string.gridtheme_transparent), 0xFF8AA7C8.toInt()),
        ), if (current == 0) 0 else 1) { }
    }

    override fun onNext(): Boolean {
        Settings.Secure.putInt(contentResolver, KEY, chooser.selected)
        return true
    }

    companion object {
        /** 0 = material, 1 = transparent (A11 launcher_grid_theme; the desktop's LauncherSettings.GRID_THEME, default 1). */
        const val KEY = "smartiscan_launcher_grid_theme"
    }
}
