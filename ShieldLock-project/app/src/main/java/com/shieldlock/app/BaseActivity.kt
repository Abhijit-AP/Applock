package com.shieldlock.app

import android.os.Bundle
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity

/** Base for screens inside Shield Lock: hides content from screenshots/recents, requires the master unlock. */
abstract class BaseActivity : AppCompatActivity() {
    open val requiresAuth: Boolean get() = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
    }

    override fun onStart() {
        super.onStart()
        Session.onStart()
        if (requiresAuth && !Session.unlocked) onNeedAuth()
    }

    open fun onNeedAuth() {
        routeAuth()
    }

    override fun onStop() {
        super.onStop()
        Session.onStop()
    }
}
