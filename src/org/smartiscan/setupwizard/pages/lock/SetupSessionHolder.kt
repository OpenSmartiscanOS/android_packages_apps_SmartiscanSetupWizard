package org.smartiscan.setupwizard.pages.lock

import android.content.Context
import android.hardware.fingerprint.FingerprintManager
import java.util.concurrent.Executors
import org.smartiscan.sdk.setup.SetupManager

/**
 * The credential session of the fingerprint step (spec-b 9.5). It lives in this process only: it is never put in a
 * Bundle or on disk. When the process dies the system drops the proof (death of the session binder), and the intro
 * page asks for the credential again.
 */
object SetupSessionHolder {
    @Volatile
    var session: SetupManager.Session? = null
        private set

    /** Single worker for the (binder) SetupManager calls: they must not run on the main thread. */
    val io = Executors.newSingleThreadExecutor()

    fun set(s: SetupManager.Session) {
        val old = session
        session = s
        if (old != null && old !== s) io.execute { old.close() }
    }

    /** Drops the proof (the system removes the gatekeeper handle and cancels an enrolment). */
    fun close() {
        val s = session ?: return
        session = null
        io.execute { s.close() }
    }

    /** The fingerprint hardware is there and no fingerprint is enrolled yet (spec-b 9.1; the page order's test). */
    fun fingerprintStepNeeded(context: Context): Boolean {
        val fm = context.getSystemService(FingerprintManager::class.java) ?: return false
        return try {
            fm.isHardwareDetected && !fm.hasEnrolledFingerprints()
        } catch (e: SecurityException) {
            false
        }
    }
}
