package org.smartiscan.setupwizard

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import org.smartiscan.setupwizard.frame.WizardPageActivity

/**
 * HOME while the setup is not complete (spec-a 2.1). No UI: rebuilds the page stack up to the page reached before
 * a reboot (1.6) and finishes. A secondary user, or a setup that is already complete, finishes at once.
 */
class WizardEntryActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val primary = Process.myUserHandle() == UserHandle.SYSTEM
        val stack = WizardFlow.resumeStack(this, WizardState.reached(this))
        if (!primary || WizardState.isSetupComplete(this) || stack.isEmpty()) {
            // Secondary users skip the wizard (user 2026-12-13); a finished setup only disables the entry again.
            // A NoDisplay activity must finish before onResume, so the work goes on with the application context.
            val app = application as WizardApp
            Thread {
                WizardFinish.run(app, primary)
                app.mainExecutor.execute {
                    app.releaseStatusBar()
                    app.startActivity(WizardFinish.homeIntent())
                }
            }.start()
            finish()
            return
        }
        val intents = stack.mapIndexed { i, page ->
            Intent(this, page.activity).apply {
                if (i == 0) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    putExtra(WizardPageActivity.EXTRA_NO_ANIM, true)
                }
            }
        }
        startActivities(intents.toTypedArray())
        finish()
        overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
    }
}
