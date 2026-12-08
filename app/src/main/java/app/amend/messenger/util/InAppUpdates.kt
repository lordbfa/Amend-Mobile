package app.amend.messenger.util

import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.InstallStateUpdatedListener
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.InstallStatus
import com.google.android.play.core.install.model.UpdateAvailability

/**
 * Gets new versions to people without waiting for Google Play's own auto-update, which only
 * runs on Wi-Fi, while charging and while amend is not running — and amend's live connection
 * keeps it running, so Play's auto-update can be held back for days.
 *
 * - Normal update: downloaded in the background while amend is open (Google Play asks once),
 *   then installed quietly the next time amend leaves the screen.
 * - Urgent update (in-app update priority 4–5 in the Play release, e.g. a security or SOS fix):
 *   a full-screen Google Play update screen.
 *
 * Only works for the Google Play install; GitHub builds simply find no update.
 */
class InAppUpdates(private val activity: ComponentActivity) {
    // created on first use: the activity has no context yet while it is being constructed
    private val manager: AppUpdateManager? by lazy { runCatching { AppUpdateManagerFactory.create(activity.applicationContext) }.getOrNull() }
    private var downloaded = false
    private var askedThisRun = false

    private val launcher: ActivityResultLauncher<IntentSenderRequest> =
        activity.registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { /* declined or done */ }

    private val listener = InstallStateUpdatedListener { state ->
        if (state.installStatus() == InstallStatus.DOWNLOADED) downloaded = true
    }

    /** Call from onStart: checks Google Play for a newer version. */
    fun check() {
        val m = manager ?: return
        runCatching { m.registerListener(listener) }
        m.appUpdateInfo.addOnSuccessListener { info ->
            when {
                // finished downloading earlier: install the next time amend goes to the background
                info.installStatus() == InstallStatus.DOWNLOADED -> downloaded = true
                // an urgent update that was started but not finished: show it again
                info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS ->
                    start(m, info, AppUpdateType.IMMEDIATE)
                info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE && !askedThisRun -> {
                    val urgent = info.updatePriority() >= URGENT_PRIORITY
                    when {
                        urgent && info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE) -> start(m, info, AppUpdateType.IMMEDIATE)
                        info.isUpdateTypeAllowed(AppUpdateType.FLEXIBLE) -> start(m, info, AppUpdateType.FLEXIBLE)
                    }
                }
            }
        }
    }

    /** Call from onStop: a downloaded update installs while amend is off the screen. */
    fun installIfReady() {
        val m = manager ?: return
        if (downloaded) runCatching { m.completeUpdate() }
    }

    fun release() {
        if (askedThisRun || downloaded) runCatching { manager?.unregisterListener(listener) }
    }

    private fun start(m: AppUpdateManager, info: com.google.android.play.core.appupdate.AppUpdateInfo, type: Int) {
        askedThisRun = true
        runCatching { m.startUpdateFlowForResult(info, launcher, AppUpdateOptions.newBuilder(type).build()) }
    }

    companion object {
        /** Play release "in-app update priority" from which the update is shown full screen. */
        private const val URGENT_PRIORITY = 4
    }
}
