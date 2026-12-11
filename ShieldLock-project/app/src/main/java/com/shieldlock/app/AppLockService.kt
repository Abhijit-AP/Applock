package com.shieldlock.app

import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import androidx.core.content.ContextCompat

/**
 * Watches which app is in the foreground using UsageStatsManager (no AccessibilityService),
 * and covers locked apps with [LockActivity].
 */
class AppLockService : Service() {
    private lateinit var usm: UsageStatsManager
    private lateinit var thread: HandlerThread
    private lateinit var handler: Handler
    private var running = false
    private var lastEventTs = 0L
    private var lastLaunchAt = 0L

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            Guard.reset()
            Session.lock()
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            try {
                poll()
            } catch (_: Exception) {
            }
            if (running) handler.postDelayed(this, 250)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                Notifs.ID_RUN, Notifs.running(this), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(Notifs.ID_RUN, Notifs.running(this))
        }
        usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        thread = HandlerThread("shield-watch").also { it.start() }
        handler = Handler(thread.looper)
        ContextCompat.registerReceiver(
            this, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Perms.hasUsage(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!Passcode.isSet(this)) {
            // The passcode went missing (e.g. after a restart). Ask the user to restore it.
            if (Passcode.hasBackup(this)) Notifs.restoreNeeded(this)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!running) {
            running = true
            lastEventTs = System.currentTimeMillis()
            handler.post(tick)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        try {
            handler.removeCallbacksAndMessages(null)
            thread.quitSafely()
            unregisterReceiver(screenOff)
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    private fun poll() {
        val now = System.currentTimeMillis()
        val events = usm.queryEvents(lastEventTs, now + 1000)
        val e = UsageEvents.Event()
        var pkg: String? = null
        var cls: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            if (e.timeStamp <= lastEventTs) continue
            lastEventTs = e.timeStamp
            if (e.eventType != UsageEvents.Event.ACTIVITY_RESUMED) continue
            val p = e.packageName ?: continue
            if (p == packageName) continue // our own lock / settings screens
            if (p != Guard.unlockedPkg) Guard.unlockedPkg = null
            pkg = p
            cls = e.className
        }
        if (pkg != null) evaluate(pkg, cls, now)
    }

    private fun evaluate(pkg: String, cls: String?, now: Long) {
        if (now - lastLaunchAt < 400) return

        // Protected system screens: device-admin removal and usage-access revocation.
        if (Perms.adminActive(this) && isGuardScreen(pkg, cls) && now > Guard.guardUntil) {
            launch(LockActivity.MODE_GUARD, pkg, now)
            return
        }
        if (pkg != Guard.unlockedPkg && Store.lockedApps(this).contains(pkg)) {
            launch(LockActivity.MODE_APP, pkg, now)
        }
    }

    private fun isGuardScreen(pkg: String, cls: String?): Boolean {
        if (cls == null) return false
        val settingsLike = pkg.contains("settings", ignoreCase = true) ||
            pkg.contains("samsung", ignoreCase = true)
        if (!settingsLike) return false
        return cls.contains("DeviceAdmin", ignoreCase = true) ||
            cls.contains("UsageAccess", ignoreCase = true)
    }

    private fun launch(mode: Int, pkg: String, now: Long) {
        lastLaunchAt = now
        try {
            startActivity(LockActivity.intent(this, mode, pkg))
        } catch (_: Exception) {
        }
    }
}
