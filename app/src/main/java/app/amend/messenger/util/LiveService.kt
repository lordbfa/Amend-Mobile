package app.amend.messenger.util

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.amend.messenger.AmendApp
import kotlinx.coroutines.launch

/**
 * Keeps amend's relay connection open while the app is in the background, so
 * messages arrive and notify instantly — without Google's push servers.
 *
 * Android requires a visible (but silent, minimised) notification for this.
 * Uses the "remote messaging" foreground-service type made for chat apps.
 */
class LiveService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    /**
     * SOS trigger that works even with the phone locked: pressing the power button
     * 4 times quickly toggles the screen 4 times within a few seconds.
     */
    private val powerPattern = PressPattern(presses = 4, windowMs = 3_000)
    private var lastScreenAction: String? = null
    private var lastScreenAt = 0L
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val action = intent.action
            if (action != Intent.ACTION_SCREEN_ON && action != Intent.ACTION_SCREEN_OFF) return
            val now = System.currentTimeMillis()
            val repeat = action == lastScreenAction
            val tooFast = now - lastScreenAt < MIN_PRESS_GAP_MS
            lastScreenAction = action
            lastScreenAt = now
            if (!SosPrefs(context).enabled || !SosPrefs(context).powerTrigger) return
            // During any call (amend, phone, WhatsApp…) the proximity sensor switches the screen
            // off and on as the phone moves to the ear: never count that as button presses.
            if (inAnyCall(context)) { powerPattern.reset(); return }
            // A real power press always flips the screen; the same event twice, or events closer
            // together than a finger can press, come from something else (sensors, covers).
            if (repeat || tooFast) { powerPattern.reset(); return }
            if (powerPattern.press(now)) SosManager.trigger(context)
        }
    }

    private fun inAnyCall(context: Context): Boolean {
        if (CallManager.state.value.active) return true
        val audio = context.getSystemService(android.media.AudioManager::class.java) ?: return false
        return audio.mode == android.media.AudioManager.MODE_IN_CALL ||
            audio.mode == android.media.AudioManager.MODE_IN_COMMUNICATION ||
            audio.mode == android.media.AudioManager.MODE_RINGTONE
    }

    override fun onCreate() {
        super.onCreate()
        goForeground()
        StepTracker.start(this, "live")
        val filter = android.content.IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        watchNetwork()
        KeepAlive.schedule(this)
    }

    /** When the phone changes network (Wi-Fi ↔ mobile), the old connections are dead: reconnect now. */
    private var networkCallback: android.net.ConnectivityManager.NetworkCallback? = null

    private fun watchNetwork() {
        val cm = getSystemService(android.net.ConnectivityManager::class.java) ?: return
        val cb = object : android.net.ConnectivityManager.NetworkCallback() {
            private var current: android.net.Network? = null
            override fun onAvailable(network: android.net.Network) {
                val first = current == null
                if (current == network) return
                current = network
                // the first call only reports the network we are already on
                if (!first) (application as AmendApp).repository.value?.onNetworkChanged()
            }
        }
        networkCallback = runCatching { cm.registerDefaultNetworkCallback(cb); cb }.getOrNull()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        goForeground()
        val repo = (application as AmendApp).repository.value
        if (repo == null || !repo.eco.value.instantNotifications) {
            stopSelf()
            return START_NOT_STICKY
        }
        isRunning = true
        repo.goOnline()
        return START_STICKY
    }

    private fun goForeground() {
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING else 0
        try {
            ServiceCompat.startForeground(this, Notifications.LIVE_ID, Notifications.liveConnection(this), type)
        } catch (e: Exception) {
            // Not allowed right now (e.g. started from the background on Android 12+): give up quietly,
            // periodic background sync still delivers messages.
            stopSelf()
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screenReceiver) }
        networkCallback?.let { cb -> runCatching { getSystemService(android.net.ConnectivityManager::class.java)?.unregisterNetworkCallback(cb) } }
        KeepAlive.cancel(this)
        StepTracker.stop("live")
        isRunning = false
        if (!AppVisibility.isForeground) (application as AmendApp).repository.value?.goOffline()
        super.onDestroy()
    }

    companion object {
        /** Faster than this between two screen changes can't be a person pressing the button. */
        private const val MIN_PRESS_GAP_MS = 120L

        @Volatile var isRunning = false
            private set

        /** Starts the service if instant notifications are on. Safe to call repeatedly. */
        fun start(context: Context) {
            val repo = (context.applicationContext as AmendApp).repository.value ?: return
            if (!repo.eco.value.instantNotifications) return
            try {
                ContextCompat.startForegroundService(context, Intent(context, LiveService::class.java))
            } catch (e: Exception) {
                // Background start restrictions — the app will start it next time it's opened.
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, LiveService::class.java))
        }
    }
}

/** After the phone reboots or amend is updated: restarts the live connection and sets the safety alarms again. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                LiveService.start(context)
                runCatching { CheckIn.rearm(context) }
                runCatching { FakeCall.rearm(context) }
            }
        }
    }
}

/**
 * Wakes the phone briefly every ~10 minutes, even in Doze, while instant notifications are on,
 * and checks that the relay connections still work. A sleeping phone can't notice that the
 * mobile network quietly dropped an idle connection (its own keep-alive pings don't run while
 * the processor sleeps), and then messages would only arrive the next time amend was opened.
 */
object KeepAlive {
    private const val INTERVAL_MS = 10 * 60 * 1000L
    private const val REQUEST = 7_710

    private fun intent(context: Context) = android.app.PendingIntent.getBroadcast(
        context, REQUEST, Intent(context, KeepAliveReceiver::class.java),
        android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
    )

    fun schedule(context: Context) {
        val am = context.getSystemService(android.app.AlarmManager::class.java) ?: return
        // inexact and Doze-friendly: Android lets this run at most every ~9 minutes while idle
        runCatching {
            am.setAndAllowWhileIdle(
                android.app.AlarmManager.ELAPSED_REALTIME_WAKEUP,
                android.os.SystemClock.elapsedRealtime() + INTERVAL_MS,
                intent(context),
            )
        }
    }

    fun cancel(context: Context) {
        runCatching { context.getSystemService(android.app.AlarmManager::class.java)?.cancel(intent(context)) }
    }
}

class KeepAliveReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? AmendApp ?: return
        if (!LiveService.isRunning) {
            // the live service was stopped by the system: bring it back (allowed from an alarm
            // only for some apps), otherwise periodic background sync takes over
            LiveService.start(app)
            return
        }
        val repo = app.repository.value ?: return
        val pending = goAsync()
        val wake = runCatching {
            context.getSystemService(android.os.PowerManager::class.java)
                ?.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "amend:keepalive")
                ?.apply { acquire(30_000) }
        }.getOrNull()
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            try {
                // a reconnect fetches whatever arrived meanwhile; give it a moment to come in
                if (repo.ensureAlive() == 0) kotlinx.coroutines.delay(8_000)
            } catch (e: Throwable) {
            } finally {
                KeepAlive.schedule(app)
                runCatching { if (wake?.isHeld == true) wake.release() }
                pending.finish()
            }
        }
    }
}
