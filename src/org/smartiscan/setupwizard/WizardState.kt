package org.smartiscan.setupwizard

import android.content.Context
import android.provider.Settings

/** Setup completion flag and the page the user reached (resume after a reboot, spec-a 1.6). */
object WizardState {
    private const val PREFS = "wizard_state"
    private const val KEY_REACHED = "reached"

    fun isSetupComplete(context: Context): Boolean =
        Settings.Secure.getInt(context.contentResolver, Settings.Secure.USER_SETUP_COMPLETE, 0) == 1

    /** The last page shown, or null at the first start. */
    fun reached(context: Context): String? = prefs(context).getString(KEY_REACHED, null)

    fun setReached(context: Context, pageId: String) {
        prefs(context).edit().putString(KEY_REACHED, pageId).apply()
    }

    fun clear(context: Context) {
        prefs(context).edit().clear().commit()
    }

    /**
     * Device protected storage: after a reboot with a lock set on the fingerprint page the entry runs before the
     * first unlock (the app is direct boot aware, so the HOME role keeps qualifying while the user is locked).
     */
    private fun prefs(context: Context) =
        context.createDeviceProtectedStorageContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
