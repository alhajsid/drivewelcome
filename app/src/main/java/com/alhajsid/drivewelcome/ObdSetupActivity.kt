package com.alhajsid.drivewelcome

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import com.alhajsid.drivewelcome.obd.BluetoothPermissions
import com.alhajsid.drivewelcome.obd.ObdEngine

/**
 * OBD2 setup: pick a paired ELM327 adapter, test it, demo mode,
 * fault-code reading. Auto-reconnect on wake is handled by the engine.
 */
class ObdSetupActivity : BaseActivity() {
    private var statusText: TextView? = null
    private lateinit var contentRef: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val (root, content) = scaffold("OBD2 adapter",
            "Live speed, RPM, coolant and battery from your car")
        contentRef = content
        setContentView(root)
        render()
    }

    override fun onResume() {
        super.onResume()
        if (::contentRef.isInitialized) render()
    }

    private fun render() {
        val content = contentRef
        content.removeAllViews()
        // 3-step guide
        val steps = Ui.row(this).apply { gravity = Gravity.CENTER_VERTICAL }
        listOf("1  Plug in adapter", "2  Pair in Bluetooth", "3  Pick your adapter").forEachIndexed { i, step ->
            // Hairline steps (v1.3.7): number accent, no slabs.
            steps.addView(Ui.text(this, step, 14.5f,
                if (i == 2) accent else theme.subText, Ui.FONT_MED, Gravity.CENTER).apply {
                background = null
                setPadding(Ui.dp(this@ObdSetupActivity, 18f), Ui.dp(this@ObdSetupActivity, 14f),
                    Ui.dp(this@ObdSetupActivity, 18f), Ui.dp(this@ObdSetupActivity, 14f))
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply {
                    marginEnd = Ui.dp(this@ObdSetupActivity, 12f)
                }
            })
        }
        content.addView(steps)
        content.addView(Ui.spacer(this, 0f, 18f))

        // Current state card
        // One state, hairline rows (v1.3.7) — no slab stack.
        content.addView(hairline())
        val stateCard = Ui.col(this).apply {
            setPadding(Ui.dp(this@ObdSetupActivity, 4f), Ui.dp(this@ObdSetupActivity, 16f),
                Ui.dp(this@ObdSetupActivity, 4f), Ui.dp(this@ObdSetupActivity, 16f))
        }
        val adapterName = prefs.adapterName
        stateCard.addView(Ui.text(this,
            when {
                prefs.demoMode -> "No adapter yet — showing demo data"
                adapterName != null -> "Adapter: $adapterName"
                else -> "No adapter selected"
            }, 21f, theme.text, Ui.FONT_LIGHT))
        statusText = Ui.text(this,
            when {
                prefs.demoMode -> "The cluster is simulated until you pick your real ELM327 adapter below."
                adapterName != null -> "DriveWelcome reconnects automatically every time the screen wakes."
                else -> "Plug an ELM327 Bluetooth adapter into your car's OBD port, pair it in Bluetooth settings, then pick it below."
            }, 14f, theme.subText)
        stateCard.addView(statusText)
        content.addView(stateCard)
        content.addView(hairline())

        // Live preview: what the cluster will show
        val data = ObdEngine.data
        val preview = Ui.row(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@ObdSetupActivity, 4f), Ui.dp(this@ObdSetupActivity, 14f),
                Ui.dp(this@ObdSetupActivity, 24f), Ui.dp(this@ObdSetupActivity, 18f))
        }
        val previewItems = listOf(
            "SPEED" to (data.speedKmh?.let { "%.0f km/h".format(it) } ?: "—"),
            "RPM" to (data.rpm?.let { "%,.0f".format(it) } ?: "—"),
            "COOLANT" to (data.coolantC?.let { "%.0f°C".format(it) } ?: "—"),
            "BATTERY" to (data.voltage?.let { "%.1f V".format(it) } ?: "—"),
            "FUEL" to (data.fuelPct?.let { "%.0f%%".format(it) } ?: "—"),
            "GEAR" to data.gear,
        )
        for ((lab, value) in previewItems) {
            val cell = Ui.col(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }
            cell.addView(Ui.text(this, lab, 12f, theme.subText, Ui.FONT_MED, letterSpacing = 0.18f))
            cell.addView(Ui.spacer(this, 0f, 4f))
            // Demo numerals recede (v1.4.1 P1): simulated values
            // must not shout like live data.
            cell.addView(Ui.text(this, value, if (prefs.demoMode) 24f else 30f,
                if (prefs.demoMode) theme.subText else theme.text, Ui.FONT_NUM))
            preview.addView(cell)
        }
        preview.addView(Ui.ghostButton(this, "Open cluster", theme) {
            startActivity(Intent(this, GaugesActivity::class.java))
        })
        content.addView(preview)
        content.addView(Ui.spacer(this, 0f, 14f))

        // Demo toggle
        content.addView(toggleRow("Demo data (until an adapter is picked)", prefs.demoMode) { on ->
            prefs.demoMode = on
            ObdEngine.stopFully()
            ObdEngine.resume(this)
            render()
        })

        // Adapter list area is always present with a clear state, and
        // there is exactly one primary action for the current state.
        content.addView(sectionTitle("Paired adapters"))
        val adapter = bluetoothAdapter()
        when {
            !BluetoothPermissions.hasConnect(this) -> {
                content.addView(adapterState(
                    "Bluetooth permission needed",
                    "Allow Bluetooth so DriveWelcome can find your paired ELM327 adapter.",
                    "Allow Bluetooth") {
                    if (Build.VERSION.SDK_INT >= 31) {
                        requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT,
                            Manifest.permission.BLUETOOTH_SCAN), 61)
                    }
                })
            }
            adapter == null -> content.addView(adapterState(
                "Bluetooth is not available",
                "This screen has no Bluetooth radio, so a wireless adapter cannot connect. Demo mode still works."))
            !adapter.isEnabled -> {
                content.addView(adapterState(
                    "Bluetooth is off",
                    "Turn Bluetooth on, pair your ELM327 adapter, then come back here to pick it.",
                    "Turn Bluetooth on") {
                    try { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) } catch (_: Exception) {}
                })
            }
            else -> {
                val bonded = bondedDevices(adapter)
                if (bonded.isEmpty()) {
                    content.addView(adapterState(
                        "No paired devices yet",
                        "Pair your ELM327 adapter in Bluetooth settings first (PIN is usually 1234 or 0000), then it will appear here.",
                        "Open Bluetooth settings") {
                        try { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) } catch (_: Exception) {}
                    })
                } else {
                    val sorted = bonded.sortedByDescending { (name, _) ->
                        val n = name.lowercase()
                        when {
                            n.contains("obd") || n.contains("elm") -> 3
                            n.contains("vlink") || n.contains("vgate") || n.contains("icar") -> 2
                            else -> 0
                        }
                    }
                    for ((name, mac) in sorted) content.addView(deviceRow(name, mac))
                    if (prefs.adapterMac != null) {
                        content.addView(Ui.spacer(this, 0f, 14f))
                        val row = Ui.row(this)
                        row.addView(Ui.primaryButton(this, "Test adapter", accent) { testAdapter() })
                        row.addView(Ui.spacer(this, 12f))
                        row.addView(Ui.ghostButton(this, "Read fault codes", theme) { readFaultCodes() })
                        row.addView(Ui.spacer(this, 12f))
                        row.addView(Ui.ghostButton(this, "Forget adapter", theme) {
                            prefs.forgetAdapter()
                            ObdEngine.stopFully()
                            render()
                        })
                        content.addView(row)
                    }
                }
            }
        }
        content.addView(Ui.spacer(this, 0f, 16f))
    }

    /** Designed empty/state area; the primary action lives INSIDE
     *  the state composition, connected to its explanation. */
    private fun adapterState(title: String, body: String,
                             actionLabel: String? = null,
                             action: (() -> Unit)? = null): LinearLayout =
        Ui.col(this).apply {
            setPadding(Ui.dp(this@ObdSetupActivity, 26f), Ui.dp(this@ObdSetupActivity, 22f),
                Ui.dp(this@ObdSetupActivity, 26f), Ui.dp(this@ObdSetupActivity, 22f))
            gravity = Gravity.CENTER_HORIZONTAL
            addView(IconView(this@ObdSetupActivity).apply {
                icon = "bluetooth"; tint = accent
                layoutParams = LinearLayout.LayoutParams(
                    Ui.dp(this@ObdSetupActivity, 40f), Ui.dp(this@ObdSetupActivity, 40f))
            })
            addView(Ui.spacer(this@ObdSetupActivity, 0f, 12f))
            addView(Ui.text(this@ObdSetupActivity, title, 18f, theme.text,
                Ui.FONT_MED, Gravity.CENTER))
            addView(Ui.spacer(this@ObdSetupActivity, 0f, 6f))
            addView(Ui.text(this@ObdSetupActivity, body, 15f, theme.subText,
                Ui.FONT, Gravity.CENTER).apply {
                setLineSpacing(0f, 1.3f)
                layoutParams = LinearLayout.LayoutParams(
                    Ui.dp(this@ObdSetupActivity, 640f), -2)
            })
            if (actionLabel != null && action != null) {
                addView(Ui.spacer(this@ObdSetupActivity, 0f, 18f))
                addView(Ui.primaryButton(this@ObdSetupActivity, actionLabel, accent, action))
            }
        }

    private fun hairline(): android.view.View = android.view.View(this).apply {
        layoutParams = LinearLayout.LayoutParams(-1, 1)
        setBackgroundColor(Themes.withAlpha(theme.text, 26))
    }

    private fun toggleRow(label: String, value: Boolean, onChange: (Boolean) -> Unit): LinearLayout {
        val wrap = Ui.col(this)
        val row = Ui.row(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@ObdSetupActivity, 4f), Ui.dp(this@ObdSetupActivity, 14f),
                Ui.dp(this@ObdSetupActivity, 4f), Ui.dp(this@ObdSetupActivity, 14f))
        }
        row.addView(Ui.text(this, label, 16f, theme.text, Ui.FONT_MED).apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        row.addView(Ui.switchView(this, theme, accent, value) { onChange(it) })
        wrap.addView(row)
        wrap.addView(hairline())
        return wrap
    }

    private fun deviceRow(name: String, mac: String): LinearLayout {
        val selected = prefs.adapterMac == mac
        val row = Ui.row(this).apply {
            background = null
            setPadding(Ui.dp(this@ObdSetupActivity, 18f), Ui.dp(this@ObdSetupActivity, 12f),
                Ui.dp(this@ObdSetupActivity, 18f), Ui.dp(this@ObdSetupActivity, 12f))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = Ui.dp(this@ObdSetupActivity, 8f)
            }
            setOnClickListener {
                prefs.adapterMac = mac
                prefs.adapterName = name
                prefs.demoMode = false
                ObdEngine.stopFully()
                ObdEngine.resume(this@ObdSetupActivity)
                toast("$name selected")
                render()
            }
        }
        val texts = Ui.col(this).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        texts.addView(Ui.text(this, name, 16f, theme.text, Ui.FONT_MED))
        texts.addView(Ui.text(this, if (selected) "Connected adapter" else "Bluetooth adapter", 13f, theme.subText))
        row.addView(texts)
        if (selected) row.addView(Ui.text(this, "✓ Selected", 14f, accent, Ui.FONT_BOLD))
        return row
    }

    private fun bluetoothAdapter(): BluetoothAdapter? = try {
        (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    } catch (_: Exception) { null }

    @SuppressLint("MissingPermission")
    private fun bondedDevices(adapter: BluetoothAdapter): List<Pair<String, String>> = try {
        adapter.bondedDevices?.map { (it.name ?: "Bluetooth device") to it.address } ?: emptyList()
    } catch (_: Exception) { emptyList() }

    private fun testAdapter() {
        val mac = prefs.adapterMac ?: return
        statusText?.text = "Testing adapter… (ignition on works best)"
        Thread {
            val result = ObdEngine.testAdapter(this, mac)
            runOnUiThread {
                statusText?.text = result.message
                if (result.ok) {
                    ObdEngine.resume(this)
                }
            }
        }.apply { isDaemon = true; start() }
    }

    private fun readFaultCodes() {
        statusText?.text = "Reading fault codes…"
        ObdEngine.resume(this)
        ObdEngine.requestDtcs { codes, error ->
            statusText?.text = when {
                error == "DEMO" && codes != null ->
                    "DEMO fault codes:\n" + codes.joinToString("\n") { "${it.code} — ${it.description}" }
                codes == null -> error ?: "Could not read fault codes"
                codes.isEmpty() -> "✓ No fault codes stored. Your car is happy."
                else -> "Fault codes found:\n" +
                    codes.joinToString("\n") { "${it.code} — ${it.description}" }
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>,
                                            grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        render()
    }
}
