package org.smartiscan.setupwizard

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import org.smartiscan.setupwizard.pages.CompleteActivity
import org.smartiscan.setupwizard.pages.DateTimeActivity
import org.smartiscan.setupwizard.pages.FingerprintIntroActivity
import org.smartiscan.setupwizard.pages.lock.SetupSessionHolder
import org.smartiscan.setupwizard.pages.GridActivity
import org.smartiscan.setupwizard.pages.GridThemeActivity
import org.smartiscan.setupwizard.pages.ThemeActivity
import org.smartiscan.setupwizard.pages.LanguageActivity
import org.smartiscan.setupwizard.pages.OneHandActivity
import org.smartiscan.setupwizard.pages.ServiceActivity
import org.smartiscan.setupwizard.pages.WlanActivity

/**
 * The page order (user 2026-12-13, spec-a 1.3), the only place it is written. A page shows when it is implemented
 * ([Page.activity] not null) and [Page.shouldShow] is true at the moment of the jump (not cached), so the A11
 * branches "service -> fingerprint or complete" follow from the table.
 */
object WizardFlow {
    class Page(
        val id: String,
        val activity: Class<out Activity>?,
        val shouldShow: (Context) -> Boolean = { true },
    )

    val pages: List<Page> = listOf(
        Page("language", LanguageActivity::class.java),
        Page("wlan", WlanActivity::class.java) {
            it.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI)
        },
        Page("onehand", OneHandActivity::class.java),
        Page("grid", GridActivity::class.java) { GridActivity.options(it).size >= 2 },
        Page("gridtheme", GridThemeActivity::class.java),
        Page("theme", ThemeActivity::class.java) { ThemeActivity.hasThemes(it) },
        Page("datetime", DateTimeActivity::class.java),
        Page("service", ServiceActivity::class.java) {
            it.packageManager.hasSystemFeature(PackageManager.FEATURE_LOCATION)
        },
        Page("fingerprint", FingerprintIntroActivity::class.java) { SetupSessionHolder.fingerprintStepNeeded(it) },
        Page("complete", CompleteActivity::class.java),
    )

    private fun visible(context: Context, page: Page) = page.activity != null && page.shouldShow(context)

    /** The first page after [fromId] that shows (null id: the first page of all). */
    fun next(context: Context, fromId: String?): Page? {
        val start = if (fromId == null) 0 else pages.indexOfFirst { it.id == fromId } + 1
        return pages.drop(start).firstOrNull { visible(context, it) }
    }

    /**
     * The back stack to rebuild after a reboot: every page that shows from the first one up to [reachedId] (or only
     * the first page when nothing was reached or the reached page no longer shows).
     */
    fun resumeStack(context: Context, reachedId: String?): List<Page> {
        val shown = pages.filter { visible(context, it) }
        if (shown.isEmpty()) return emptyList()
        val upTo = shown.indexOfFirst { it.id == reachedId }
        return if (upTo < 0) shown.take(1) else shown.take(upTo + 1)
    }
}
