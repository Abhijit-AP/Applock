package com.shieldlock.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import com.google.android.material.button.MaterialButtonToggleGroup

/** Create a passcode (first run) or change it (verify old, enter new, confirm). */
class SetupActivity : BaseActivity() {
    companion object {
        private const val X_CHANGE = "change"
        fun intent(c: Context, change: Boolean): Intent =
            Intent(c, SetupActivity::class.java).putExtra(X_CHANGE, change)
    }

    private enum class Step { VERIFY, NEW, CONFIRM }

    private val change: Boolean by lazy { intent.getBooleanExtra(X_CHANGE, false) }
    override val requiresAuth: Boolean get() = change

    private lateinit var pad: PinPadView
    private lateinit var title: TextView
    private lateinit var sub: TextView
    private lateinit var group: MaterialButtonToggleGroup
    private var step = Step.NEW
    private var first = ""
    private var newLen = 6

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_setup)
        pad = findViewById(R.id.pad)
        title = findViewById(R.id.setupTitle)
        sub = findViewById(R.id.setupSub)
        group = findViewById(R.id.lenGroup)
        step = if (change) Step.VERIFY else Step.NEW

        group.check(R.id.len6)
        group.addOnButtonCheckedListener { _, id, checked ->
            if (checked && step == Step.NEW) {
                newLen = if (id == R.id.len4) 4 else 6
                pad.length = newLen
            }
        }
        pad.onComplete = { pin -> onPin(pin) }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (change) finish() else finishAffinity()
            }
        })
        render()
    }

    private fun render() {
        when (step) {
            Step.VERIFY -> {
                title.text = "Current passcode"
                sub.text = "Enter your existing passcode first"
                group.visibility = android.view.View.GONE
                pad.length = Passcode.length(this)
            }
            Step.NEW -> {
                title.text = if (change) "New passcode" else "Create a passcode"
                sub.text = "This protects Shield Lock and your locked apps"
                group.visibility = android.view.View.VISIBLE
                pad.length = newLen
            }
            Step.CONFIRM -> {
                title.text = "Confirm passcode"
                sub.text = "Enter it once more"
                group.visibility = android.view.View.GONE
                pad.length = newLen
            }
        }
        pad.reset()
    }

    private fun onPin(pin: String) {
        when (step) {
            Step.VERIFY -> {
                if (Passcode.verify(this, pin)) {
                    step = Step.NEW
                    render()
                } else {
                    pad.error()
                    sub.text = "Wrong passcode, try again"
                }
            }
            Step.NEW -> {
                first = pin
                step = Step.CONFIRM
                render()
            }
            Step.CONFIRM -> {
                if (pin == first) {
                    val backedUp = Passcode.set(this, pin)
                    Session.unlock()
                    val msg = if (backedUp) "Passcode saved and backed up"
                    else "Passcode saved. Add a fingerprint, then use Settings > Back up now"
                    Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                    finish()
                } else {
                    step = Step.NEW
                    render()
                    sub.text = "Passcodes didn't match, start again"
                    pad.error()
                }
            }
        }
    }
}
