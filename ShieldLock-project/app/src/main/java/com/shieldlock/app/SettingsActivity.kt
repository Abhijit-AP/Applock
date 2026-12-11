package com.shieldlock.app

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch

/** Small bottom sheet that asks for the current passcode. */
object PinDialog {
    fun show(a: BaseActivity, title: String, onOk: () -> Unit, onCancel: () -> Unit = {}) {
        val v = a.layoutInflater.inflate(R.layout.dialog_pin, null)
        val pad = v.findViewById<PinPadView>(R.id.pad)
        v.findViewById<TextView>(R.id.dialogTitle).text = title
        pad.length = Passcode.length(a)
        val d = BottomSheetDialog(a)
        d.setContentView(v)
        d.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        var done = false
        pad.onComplete = { pin ->
            if (Passcode.verify(a, pin)) {
                done = true
                d.dismiss()
                onOk()
            } else {
                pad.error()
            }
        }
        d.setOnDismissListener { if (!done) onCancel() }
        d.show()
    }
}

class SettingsActivity : BaseActivity() {
    private class Row(
        val view: View,
        val check: () -> Boolean,
        val action: () -> Unit
    )

    private val rows = mutableListOf<Row>()
    private lateinit var swBio: MaterialSwitch
    private lateinit var swService: MaterialSwitch
    private lateinit var swUninstall: MaterialSwitch
    private lateinit var backupText: TextView

    private val notifLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        swBio = findViewById(R.id.swBio)
        swService = findViewById(R.id.swService)
        swUninstall = findViewById(R.id.swUninstall)
        backupText = findViewById(R.id.backupText)

        findViewById<ImageButton>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<MaterialButton>(R.id.btnChange).setOnClickListener {
            startActivity(SetupActivity.intent(this, true))
        }
        findViewById<MaterialButton>(R.id.btnBackup).setOnClickListener {
            val ok = Passcode.refreshBackup(this)
            Toast.makeText(
                this,
                if (ok) "Backup updated" else "Backup failed. Make sure a fingerprint is enrolled.",
                Toast.LENGTH_LONG
            ).show()
            refresh()
        }

        addPermRow(
            "Usage access", "Lets Shield Lock see which app is open",
            { Perms.hasUsage(this) }, { startActivity(Perms.usageIntent(this)) }
        )
        addPermRow(
            "Display over other apps", "Lets the lock screen appear on top of apps",
            { Perms.hasOverlay(this) }, { startActivity(Perms.overlayIntent(this)) }
        )
        addPermRow(
            "Notifications", "Needed for the always-on protection notice",
            { Perms.hasNotifications(this) },
            {
                if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        )
        addPermRow(
            "Unrestricted battery", "Stops Samsung from stopping the lock. Also add the app to 'Never sleeping apps'",
            { Perms.hasBatteryExemption(this) },
            {
                try {
                    startActivity(Perms.batteryIntent(this))
                } catch (_: Exception) {
                    startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            }
        )
    }

    private fun addPermRow(title: String, desc: String, check: () -> Boolean, action: () -> Unit) {
        val container = findViewById<android.widget.LinearLayout>(R.id.permContainer)
        val v = layoutInflater.inflate(R.layout.row_perm, container, false)
        v.findViewById<TextView>(R.id.permTitle).text = title
        v.findViewById<TextView>(R.id.permDesc).text = desc
        v.findViewById<MaterialButton>(R.id.permBtn).setOnClickListener { action() }
        container.addView(v)
        rows.add(Row(v, check, action))
    }

    override fun onResume() {
        super.onResume()
        if (Session.unlocked) refresh()
    }

    private fun refresh() {
        for (r in rows) {
            val ok = r.check()
            val status = r.view.findViewById<TextView>(R.id.permStatus)
            status.text = if (ok) "On" else "Off"
            status.setTextColor(ContextCompat.getColor(this, if (ok) R.color.success else R.color.danger))
            status.setBackgroundResource(if (ok) R.drawable.bg_chip_ok else R.drawable.bg_chip_bad)
            r.view.findViewById<MaterialButton>(R.id.permBtn).visibility = if (ok) View.GONE else View.VISIBLE
        }

        swBio.setOnCheckedChangeListener(null)
        swBio.isChecked = Store.biometricEnabled(this) && Bio.available(this)
        swBio.setOnCheckedChangeListener { _, on ->
            if (on && !Bio.available(this)) {
                Toast.makeText(this, "Add a fingerprint or face in Android settings first", Toast.LENGTH_LONG).show()
                swBio.isChecked = false
            } else {
                Store.setBiometricEnabled(this, on)
            }
        }

        swService.setOnCheckedChangeListener(null)
        swService.isChecked = Store.serviceEnabled(this)
        swService.setOnCheckedChangeListener { _, on ->
            Store.setServiceEnabled(this, on)
            val i = Intent(this, AppLockService::class.java)
            if (on) ContextCompat.startForegroundService(this, i) else stopService(i)
        }

        swUninstall.setOnCheckedChangeListener(null)
        swUninstall.isChecked = Perms.adminActive(this)
        swUninstall.setOnCheckedChangeListener { _, on ->
            if (on) {
                startActivity(Perms.adminIntent(this))
            } else {
                PinDialog.show(
                    this, "Enter passcode to turn off",
                    onOk = {
                        Perms.removeAdmin(this)
                        refresh()
                    },
                    onCancel = { refresh() }
                )
            }
        }

        backupText.text = if (Passcode.hasBackup(this))
            "An encrypted backup exists. If the phone loses your passcode, restore it with biometrics."
        else
            "No backup yet. Add a fingerprint and tap Back up now."
    }
}
