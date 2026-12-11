package com.shieldlock.app

import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.materialswitch.MaterialSwitch

data class AppItem(val pkg: String, val label: String, val icon: Drawable)

class AppAdapter(
    private val onToggle: (AppItem, Boolean) -> Unit
) : RecyclerView.Adapter<AppAdapter.VH>() {

    var items: List<AppItem> = emptyList()
    val locked = HashSet<String>()

    class VH(v: View) : RecyclerView.ViewHolder(v) {
        val icon: ImageView = v.findViewById(R.id.appIcon)
        val name: TextView = v.findViewById(R.id.appName)
        val state: TextView = v.findViewById(R.id.appState)
        val toggle: MaterialSwitch = v.findViewById(R.id.appSwitch)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false))

    override fun getItemCount(): Int = items.size

    private fun showState(h: VH, on: Boolean) {
        h.state.text = if (on) "Locked" else "Not locked"
        h.state.setTextColor(
            ContextCompat.getColor(h.itemView.context, if (on) R.color.primary else R.color.text2)
        )
    }

    override fun onBindViewHolder(h: VH, position: Int) {
        val item = items[position]
        h.icon.setImageDrawable(item.icon)
        h.name.text = item.label
        h.toggle.setOnCheckedChangeListener(null)
        val on = locked.contains(item.pkg)
        h.toggle.isChecked = on
        showState(h, on)
        h.toggle.setOnCheckedChangeListener { _, checked ->
            showState(h, checked)
            onToggle(item, checked)
        }
        h.itemView.setOnClickListener { h.toggle.toggle() }
    }
}

class MainActivity : BaseActivity() {
    private lateinit var adapter: AppAdapter
    private lateinit var subtitle: TextView
    private lateinit var progress: ProgressBar
    private lateinit var banner: View
    private lateinit var bannerText: TextView
    private var all: List<AppItem> = emptyList()
    private var query = ""
    private var loaded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        subtitle = findViewById(R.id.subtitle)
        progress = findViewById(R.id.progress)
        banner = findViewById(R.id.banner)
        bannerText = findViewById(R.id.bannerText)

        adapter = AppAdapter { item, on ->
            Store.setLocked(this, item.pkg, on)
            if (on) adapter.locked.add(item.pkg) else adapter.locked.remove(item.pkg)
            updateCount()
            ensureService()
        }
        val list = findViewById<RecyclerView>(R.id.list)
        list.layoutManager = LinearLayoutManager(this)
        list.adapter = adapter
        list.itemAnimator = null

        findViewById<ImageButton>(R.id.btnSettings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        findViewById<MaterialButton>(R.id.bannerBtn).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        findViewById<EditText>(R.id.search).addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString()?.trim().orEmpty()
                applyFilter()
            }
        })
    }

    override fun onResume() {
        super.onResume()
        if (!Session.unlocked || !Passcode.isSet(this)) return
        if (!loaded) loadApps()
        updateBanner()
        ensureService()
    }

    private fun loadApps() {
        loaded = true
        progress.visibility = View.VISIBLE
        Thread {
            val pm = packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            @Suppress("DEPRECATION")
            val resolved = pm.queryIntentActivities(intent, 0)
            val locked = Store.lockedApps(this)
            val apps = resolved
                .distinctBy { it.activityInfo.packageName }
                .filter { it.activityInfo.packageName != packageName }
                .map { AppItem(it.activityInfo.packageName, it.loadLabel(pm).toString(), it.loadIcon(pm)) }
                .sortedWith(
                    compareByDescending<AppItem> { locked.contains(it.pkg) }
                        .thenBy { it.label.lowercase() }
                )
            runOnUiThread {
                all = apps
                adapter.locked.clear()
                adapter.locked.addAll(locked)
                progress.visibility = View.GONE
                applyFilter()
                updateCount()
            }
        }.start()
    }

    private fun applyFilter() {
        adapter.items = if (query.isEmpty()) all
        else all.filter { it.label.contains(query, ignoreCase = true) }
        adapter.notifyDataSetChanged()
    }

    private fun updateCount() {
        val n = adapter.locked.size
        subtitle.text = if (n == 1) "1 app locked" else "$n apps locked"
    }

    private fun updateBanner() {
        val missing = mutableListOf<String>()
        if (!Perms.hasUsage(this)) missing.add("usage access")
        if (!Perms.hasOverlay(this)) missing.add("display over other apps")
        if (missing.isEmpty()) {
            banner.visibility = View.GONE
        } else {
            bannerText.text = "Grant " + missing.joinToString(" and ") + " so locking can start"
            banner.visibility = View.VISIBLE
        }
    }

    private fun ensureService() {
        if (Store.serviceEnabled(this) && Perms.hasUsage(this) && Perms.hasOverlay(this)) {
            ContextCompat.startForegroundService(this, Intent(this, AppLockService::class.java))
        }
    }
}
