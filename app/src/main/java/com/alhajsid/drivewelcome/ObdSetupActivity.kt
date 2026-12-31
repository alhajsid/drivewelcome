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

        // Current state card
        val stateCard = card()
        val adapterName = prefs.adapterName
        stateCard.addView(Ui.text(this,
            when {
                prefs.demoMode -> "DEMO mode is ON — gauges show simulated data"
                adapterName != null -> "Adapter: $adapterName"
                else -> "No adapter selected"
            }, 17f, theme.text, Ui.FONT_MED))
        statusText = Ui.text(this,
            when {
                prefs.demoMode -> "Turn demo off below to use your real adapter."
                adapterName != null -> "DriveWelcome reconnects automatically every time the screen wakes."
                else -> "Plug an ELM327 Bluetooth adapter into your car's OBD port, pair it in Bluetooth settings, then pick it below."
            }, 14f, theme.subText)
        stateCard.addView(statusText)
        content.addView(stateCard)
        content.addView(Ui.spacer(this, 0f, 14f))

        // Demo toggle
        content.addView(toggleRow("Demo mode (simulated gauges)", prefs.demoMode) { on ->
            prefs.demoMode = on
            ObdEngine.stopFully()
            ObdEngine.resume(this)
            render()
        })

        if (!BluetoothPermissions.hasConnect(this)) {
            content.addView(Ui.spacer(this, 0f, 8f))
            content.addView(Ui.primaryButton(this, "Allow Bluetooth", accent) {
                if (Build.VERSION.SDK_INT >= 31) {
                    requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT,
                        Manifest.permission.BLUETOOTH_SCAN), 61)
                }
            })
            return
        }

        val adapter = bluetoothAdapter()
        if (adapter == null) {
            content.addView(Ui.text(this, "Bluetooth is not available on this device.", 15f, theme.subText))
            return
        }
        if (!adapter.isEnabled) {
            content.addView(Ui.spacer(this, 0f, 8f))
            content.addView(Ui.primaryButton(this, "Turn Bluetooth on", accent) {
                try { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) } catch (_: Exception) {}
            })
            return
        }

        content.addView(sectionTitle("Paired devices"))
        val bonded = bondedDevices(adapter)
        if (bonded.isEmpty()) {
            content.addView(Ui.text(this,
                "No paired Bluetooth devices. Pair your ELM327 adapter in Bluetooth settings first (PIN is usually 1234 or 0000).",
                15f, theme.subText))
            content.addView(Ui.spacer(this, 0f, 10f))
            content.addView(Ui.primaryButton(this, "Open Bluetooth settings", accent) {
                try { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) } catch (_: Exception) {}
            })
        } else {
            // Likely OBD adapters first
            val sorted = bonded.sortedByDescending { (name, _) ->
                val n = name.lowercase()
                when {
                    n.contains("obd") || n.contains("elm") -> 3
                    n.contains("vlink") || n.contains("vgate") || n.contains("icar") -> 2
                    else -> 0
                }
            }
            for ((name, mac) in sorted) {
                content.addView(deviceRow(name, mac))
            }
        }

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

    private fun toggleRow(label: String, value: Boolean, onChange: (Boolean) -> Unit): LinearLayout {
        val row = Ui.row(this).apply {
            background = Ui.glass(this@ObdSetupActivity, theme, 14f)
            setPadding(Ui.dp(this@ObdSetupActivity, 18f), Ui.dp(this@ObdSetupActivity, 12f),
                Ui.dp(this@ObdSetupActivity, 18f), Ui.dp(this@ObdSetupActivity, 12f))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = Ui.dp(this@ObdSetupActivity, 10f)
            }
        }
        row.addView(Ui.text(this, label, 16f, theme.text, Ui.FONT_MED).apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        row.addView(Ui.text(this, if (value) "ON" else "OFF", 13f,
            if (value) 0xFF06121A.toInt() else theme.subText, Ui.FONT_BOLD, Gravity.CENTER).apply {
            background = Ui.pill(this@ObdSetupActivity, if (value) accent else theme.card, theme.cardStroke)
            setPadding(Ui.dp(this@ObdSetupActivity, 18f), Ui.dp(this@ObdSetupActivity, 8f),
                Ui.dp(this@ObdSetupActivity, 18f), Ui.dp(this@ObdSetupActivity, 8f))
            setOnClickListener { onChange(!value) }
        })
        return row
    }

    private fun deviceRow(name: String, mac: String): LinearLayout {
        val selected = prefs.adapterMac == mac
        val row = Ui.row(this).apply {
            background = if (selected) Ui.pill(this@ObdSetupActivity, Themes.withAlpha(accent, 40), accent)
                else Ui.glass(this@ObdSetupActivity, theme, 14f)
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
        texts.addView(Ui.text(this, mac, 12f, theme.subText))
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
