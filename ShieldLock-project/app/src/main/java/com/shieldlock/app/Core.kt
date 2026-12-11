package com.shieldlock.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences

/** dp -> px */
fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

/** Sends the user to the home screen. */
fun Activity.goHome() {
    startActivity(
        Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
    finish()
}

/** Decides which screen is needed to get the user authenticated (setup / restore / unlock). */
fun Activity.routeAuth() {
    val i = when {
        !Passcode.isSet(this) && Passcode.hasBackup(this) -> Intent(this, RestoreActivity::class.java)
        !Passcode.isSet(this) -> SetupActivity.intent(this, false)
        else -> LockActivity.intent(this, LockActivity.MODE_MASTER, null)
    }
    startActivity(i)
}

/** Simple settings + locked-app list storage. */
object Store {
    private const val NAME = "shield_prefs"
    @Volatile private var cached: SharedPreferences? = null

    /**
     * Kept in device-protected storage so it is readable straight after a restart,
     * and migrated once from the old credential-protected location.
     */
    fun prefs(c: Context): SharedPreferences {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val app = c.applicationContext
            val dp = app.createDeviceProtectedStorageContext()
            try {
                dp.moveSharedPreferencesFrom(app, NAME)
            } catch (_: Exception) {
            }
            val p = dp.getSharedPreferences(NAME, Context.MODE_PRIVATE)
            cached = p
            return p
        }
    }

    fun lockedApps(c: Context): Set<String> =
        HashSet(prefs(c).getStringSet("locked", emptySet()) ?: emptySet())

    fun setLocked(c: Context, pkg: String, on: Boolean) {
        val s = lockedApps(c).toMutableSet()
        if (on) s.add(pkg) else s.remove(pkg)
        prefs(c).edit().putStringSet("locked", s).apply()
    }

    fun biometricEnabled(c: Context) = prefs(c).getBoolean("bio", true)
    fun setBiometricEnabled(c: Context, v: Boolean) = prefs(c).edit().putBoolean("bio", v).apply()

    fun serviceEnabled(c: Context) = prefs(c).getBoolean("service", true)
    fun setServiceEnabled(c: Context, v: Boolean) = prefs(c).edit().putBoolean("service", v).apply()
}

/** Whether the in-app master lock is currently open. */
object Session {
    @Volatile var unlocked = false
    private var visible = 0
    private var backgroundedAt = 0L
    private const val GRACE_MS = 15_000L

    fun unlock() {
        unlocked = true
        backgroundedAt = System.currentTimeMillis()
    }

    fun lock() {
        unlocked = false
    }

    fun onStart() {
        if (visible == 0 && unlocked && System.currentTimeMillis() - backgroundedAt > GRACE_MS) {
            unlocked = false
        }
        visible++
    }

    fun onStop() {
        visible--
        if (visible <= 0) {
            visible = 0
            backgroundedAt = System.currentTimeMillis()
        }
    }
}

/** State shared between the lock service and the lock screen. */
object Guard {
    /** The locked app the user has just unlocked (stays open until they leave it). */
    @Volatile var unlockedPkg: String? = null

    /** Until this time, protected system screens (device admin etc.) are allowed through. */
    @Volatile var guardUntil = 0L

    fun reset() {
        unlockedPkg = null
        guardUntil = 0L
    }
}
