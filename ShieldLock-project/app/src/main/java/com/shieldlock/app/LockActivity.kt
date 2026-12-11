package com.shieldlock.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity

/**
 * The passcode screen. Used three ways:
 *  - MODE_MASTER: opening Shield Lock itself
 *  - MODE_APP:    covering a locked app
 *  - MODE_GUARD:  protecting uninstall / device-admin screens
 */
class LockActivity : AppCompatActivity() {
    companion object {
        const val MODE_MASTER = 0
        const val MODE_APP = 1
        const val MODE_GUARD = 2
        private const val X_MODE = "mode"
        private const val X_PKG = "pkg"

        fun intent(c: Context, mode: Int, pkg: String?): Intent =
            Intent(c, LockActivity::class.java)
                .putExtra(X_MODE, mode)
                .putExtra(X_PKG, pkg)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_NO_ANIMATION or
                        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                )
    }

    private lateinit var pad: PinPadView
    private lateinit var icon: ImageView
    private lateinit var title: TextView
    private lateinit var sub: TextView
    private var mode = MODE_MASTER
    private var pkg: String? = null
    private var baseSub = ""
    private var autoPrompted = false
    private val handler = Handler(Looper.getMainLooper())

    private val lockoutTicker = object : Runnable {
        override fun run() {
            val ms = Passcode.lockoutMs(this@LockActivity)
            if (ms > 0) {
                sub.text = "Too many attempts. Try again in ${(ms + 999) / 1000}s"
                pad.inputEnabled = false
                handler.postDelayed(this, 500)
            } else if (!pad.inputEnabled) {
                sub.text = baseSub
                pad.reset()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        setContentView(R.layout.activity_lock)
        pad = findViewById(R.id.pad)
        icon = findViewById(R.id.lockIcon)
        title = findViewById(R.id.lockTitle)
        sub = findViewById(R.id.lockSub)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                goHome()
            }
        })

        pad.onComplete = { pin -> check(pin) }
        pad.onBiometric = { promptBio() }
        bind(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        bind(intent)
    }

    private fun bind(i: Intent) {
        mode = i.getIntExtra(X_MODE, MODE_MASTER)
        pkg = i.getStringExtra(X_PKG)
        autoPrompted = false

        when (mode) {
            MODE_APP -> {
                val p = pkg
                var label = "this app"
                try {
                    if (p != null) {
                        label = packageManager.getApplicationLabel(
                            packageManager.getApplicationInfo(p, 0)
                        ).toString()
                        icon.setImageDrawable(packageManager.getApplicationIcon(p))
                    }
                } catch (_: Exception) {
                    icon.setImageResource(R.drawable.ic_shield)
                }
                icon.background = null
                icon.setPadding(0, 0, 0, 0)
                title.text = label
                baseSub = "Enter your passcode to open"
            }
            MODE_GUARD -> {
                showShield()
                title.text = "Confirm it's you"
                baseSub = "Passcode required to change protection settings"
            }
            else -> {
                showShield()
                title.text = "Welcome back"
                baseSub = "Enter your passcode"
            }
        }
        sub.text = baseSub
        pad.length = Passcode.length(this)
        pad.showBiometric = biometricUsable()
        handler.removeCallbacks(lockoutTicker)
        handler.post(lockoutTicker)
    }

    private fun showShield() {
        icon.setImageResource(R.drawable.ic_shield)
        icon.setBackgroundResource(R.drawable.bg_icon_tile)
        val p = dp(22)
        icon.setPadding(p, p, p, p)
    }

    private fun biometricUsable() = Store.biometricEnabled(this) && Bio.available(this)

    override fun onResume() {
        super.onResume()
        if (!Passcode.isSet(this)) {
            // Passcode data is missing; send the user to the restore / setup flow.
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            finish()
            return
        }
        if (!autoPrompted && biometricUsable() && Passcode.lockoutMs(this) == 0L) {
            autoPrompted = true
            promptBio()
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun promptBio() {
        if (!biometricUsable()) return
        Bio.prompt(
            this, "Unlock", null, "Use passcode", false, null,
            onSuccess = { success() }
        )
    }

    private fun check(pin: String) {
        if (Passcode.verify(this, pin)) {
            success()
        } else {
            pad.error()
            if (Passcode.lockoutMs(this) > 0) {
                handler.removeCallbacks(lockoutTicker)
                handler.postDelayed(lockoutTicker, 450)
            } else {
                sub.text = "Wrong passcode, try again"
            }
        }
    }

    private fun success() {
        when (mode) {
            MODE_MASTER -> Session.unlock()
            MODE_APP -> Guard.unlockedPkg = pkg
            MODE_GUARD -> Guard.guardUntil = System.currentTimeMillis() + 60_000L
        }
        finish()
        overridePendingTransition(0, 0)
    }
}
