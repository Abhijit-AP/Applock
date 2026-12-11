package com.shieldlock.app

import android.os.Bundle
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.biometric.BiometricPrompt
import com.google.android.material.button.MaterialButton

/** Shown when the passcode data is missing but an encrypted backup exists. */
class RestoreActivity : BaseActivity() {
    override val requiresAuth: Boolean get() = false
    private var prompted = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_restore)
        findViewById<MaterialButton>(R.id.btnRestore).setOnClickListener { restore() }
        findViewById<MaterialButton>(R.id.btnNew).setOnClickListener {
            startActivity(SetupActivity.intent(this, false))
            finish()
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                finishAffinity()
            }
        })
    }

    override fun onResume() {
        super.onResume()
        if (Passcode.isSet(this)) {
            finish()
            return
        }
        if (!prompted) {
            prompted = true
            restore()
        }
    }

    private fun restore() {
        val cipher = Passcode.decryptCipher()
        if (cipher == null || !Bio.available(this, true)) {
            Toast.makeText(
                this,
                "Biometric backup isn't available. Set a new passcode instead.",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        Bio.prompt(
            this, "Restore passcode", "Confirm with your fingerprint or face", "Cancel",
            true, BiometricPrompt.CryptoObject(cipher),
            onSuccess = { result ->
                val c = result.cryptoObject?.cipher
                if (c != null && Passcode.restore(this, c)) {
                    Session.unlock()
                    Toast.makeText(this, "Passcode restored", Toast.LENGTH_LONG).show()
                    finish()
                } else {
                    Toast.makeText(this, "Couldn't restore the backup", Toast.LENGTH_LONG).show()
                }
            }
        )
    }
}
