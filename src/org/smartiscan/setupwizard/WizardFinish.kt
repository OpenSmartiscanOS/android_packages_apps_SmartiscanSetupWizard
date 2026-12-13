package org.smartiscan.setupwizard

import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Process
import android.provider.Settings
import android.util.Log
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The end of the setup (A11 SetupWizardCompleteActivity.notifyWizardCompleted, spec-a 2.2), in this order:
 * completion flags, HOME role to the Smartisan desktop (before the entry is disabled, so the role does not fall
 * back to the wizard), disable the entry, release the status bar. The caller then starts HOME and finishes.
 * Binder calls only; run it off the main thread ([run] blocks up to [ROLE_TIMEOUT_MS] on the role callback).
 */
object WizardFinish {
    private const val TAG = "SmartiscanSetupWizard"
    const val LAUNCHER_PACKAGE = "org.smartiscan.launcher"
    private const val ROLE_TIMEOUT_MS = 5000L

    fun run(context: Context, primaryUser: Boolean) {
        val cr = context.contentResolver
        if (primaryUser) Settings.Global.putInt(cr, Settings.Global.DEVICE_PROVISIONED, 1)
        Settings.Secure.putInt(cr, Settings.Secure.USER_SETUP_COMPLETE, 1)
        giveHomeRole(context)
        context.packageManager.setComponentEnabledSetting(
            ComponentName(context, WizardEntryActivity::class.java),
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP,
        )
        WizardState.clear(context)
    }

    /** HOME role to the Smartisan desktop; a failure or timeout is logged (the desktop still wins by priority). */
    private fun giveHomeRole(context: Context) {
        val roles = context.getSystemService(RoleManager::class.java) ?: return
        val done = CountDownLatch(1)
        var ok = false
        try {
            roles.addRoleHolderAsUser(RoleManager.ROLE_HOME, LAUNCHER_PACKAGE, 0, Process.myUserHandle(),
                context.mainExecutor) { result ->
                ok = result
                done.countDown()
            }
            if (!done.await(ROLE_TIMEOUT_MS, TimeUnit.MILLISECONDS)) Log.w(TAG, "HOME role: no answer")
            else if (!ok) Log.w(TAG, "HOME role: refused for $LAUNCHER_PACKAGE")
        } catch (e: RuntimeException) {
            Log.w(TAG, "HOME role", e)
        }
    }

    fun homeIntent(): Intent = Intent(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_HOME)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
