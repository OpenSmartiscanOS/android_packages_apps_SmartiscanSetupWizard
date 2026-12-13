package org.smartiscan.setupwizard

import android.app.Application
import android.app.StatusBarManager

/**
 * Holds the [StatusBarManager] whose token keeps the status bar in setup mode (spec-a 3.6): the disable is tied to
 * that object and ends with the process, so it is renewed on every process start while the setup is not complete
 * (LOS SetupWizardApp does the same; A11 only did it in the entry and lost it after a process death).
 */
class WizardApp : Application() {
    lateinit var statusBar: StatusBarManager
        private set

    override fun onCreate() {
        super.onCreate()
        statusBar = getSystemService(StatusBarManager::class.java)
        if (!WizardState.isSetupComplete(this)) statusBar.setDisabledForSetup(true)
    }

    /** Ends the setup mode of the status bar (complete, or a branch that skips the wizard). */
    fun releaseStatusBar() = statusBar.setDisabledForSetup(false)
}
