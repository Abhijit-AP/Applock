package com.shieldlock.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.admin.DeviceAdminReceiver
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class AdminReceiver : DeviceAdminReceiver() {
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence =
        "Removing this lets Shield Lock be uninstalled. You will be asked for your passcode first."
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Touching isSet() silently restores the passcode if the phone dropped it during the restart.
        if (Passcode.isSet(context)) {
            context.getSystemService(android.app.NotificationManager::class.java)
                .cancel(Notifs.ID_RESTORE)
        }
        if (Store.serviceEnabled(context) && Perms.hasUsage(context)) {
            ContextCompat.startForegroundService(context, Intent(context, AppLockService::class.java))
        }
    }
}

object Notifs {
    private const val CH_RUN = "protection"
    private const val CH_ALERT = "alerts"
    const val ID_RUN = 1
    const val ID_RESTORE = 2

    private fun ensureChannels(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_RUN, "Protection status", NotificationManager.IMPORTANCE_MIN)
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_ALERT, "Alerts", NotificationManager.IMPORTANCE_HIGH)
        )
    }

    private fun openApp(c: Context): PendingIntent = PendingIntent.getActivity(
        c, 0, Intent(c, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    fun running(c: Context): android.app.Notification {
        ensureChannels(c)
        return NotificationCompat.Builder(c, CH_RUN)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle("Shield Lock is protecting your apps")
            .setContentIntent(openApp(c))
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
    }

    fun restoreNeeded(c: Context) {
        ensureChannels(c)
        val n = NotificationCompat.Builder(c, CH_ALERT)
            .setSmallIcon(R.drawable.ic_shield)
            .setContentTitle("Passcode needs restoring")
            .setContentText("Tap and use your fingerprint to restore it. Your apps are not locked until then.")
            .setContentIntent(openApp(c))
            .setAutoCancel(true)
            .build()
        c.getSystemService(NotificationManager::class.java).notify(ID_RESTORE, n)
    }
}
