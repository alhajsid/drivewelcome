package com.alhajsid.drivewelcome

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.alhajsid.drivewelcome.obd.ObdData
import com.alhajsid.drivewelcome.obd.ObdEngine
import com.alhajsid.drivewelcome.obd.ObdState

/** Sport gauges: speed, RPM, coolant, voltage + trip/fuel stats. */
class GaugesActivity : BaseActivity() {
    private var speedGauge: GaugeView? = null
    private var rpmGauge: GaugeView? = null
    private var coolantGauge: GaugeView? = null
    private var voltageGauge: GaugeView? = null
    private var statusText: TextView? = null
    private var statsText: TextView? = null

    private val listener: (ObdData) -> Unit = { update(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = rootLayout()
        val outer = Ui.col(this).apply {
            setPadding(Ui.dp(this@GaugesActivity, 24f), Ui.dp(this@GaugesActivity, 16f),
                Ui.dp(this@GaugesActivity, 24f), Ui.dp(this@GaugesActivity, 14f))
        }
        val header = Ui.row(this)
        val back = Ui.text(this, "‹", 34f, theme.text, Ui.FONT_LIGHT, Gravity.CENTER).apply {
            background = Ui.pill(this@GaugesActivity, theme.card, theme.cardStroke)
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@GaugesActivity, 52f), Ui.dp(this@GaugesActivity, 52f))
            setOnClickListener { finish() }
            contentDescription = "Back"
        }
        header.addView(back)
        header.addView(Ui.spacer(this, 16f))
        val titles = Ui.col(this).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        titles.addView(Ui.text(this, "Sport gauges", 26f, theme.text, Ui.FONT_MED))
        statusText = Ui.text(this, "", 14f, theme.subText)
        titles.addView(statusText)
        header.addView(titles)
        header.addView(Ui.ghostButton(this, "OBD setup", theme) {
            startActivity(Intent(this, ObdSetupActivity::class.java))
        })
        outer.addView(header)
        outer.addView(Ui.spacer(this, 0f, 8f))

        val gauges = Ui.row(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
            gravity = Gravity.CENTER_VERTICAL
        }
        speedGauge = gauge("Speed", if (prefs.useMph) "mph" else "km/h",
            0.0, if (prefs.useMph) 140.0 else 220.0, accent, 1.25f)
        gauges.addView(speedGauge)
        rpmGauge = gauge("Engine", "rpm x1000", 0.0, 8.0, 0xFFF87171.toInt(), 1.25f).apply {
            redlineFrom = 6.5
            valueFormat = { "%.1f".format(it) }
        }
        gauges.addView(rpmGauge)
        coolantGauge = gauge("Coolant", "°C", 40.0, 130.0, 0xFFFB923C.toInt(), 0.9f).apply {
            redlineFrom = 110.0
        }
        gauges.addView(coolantGauge)
        voltageGauge = gauge("Battery", "volts", 10.0, 16.0, 0xFF4ADE80.toInt(), 0.9f).apply {
            valueFormat = { "%.1f".format(it) }
        }
        gauges.addView(voltageGauge)
        outer.addView(gauges)

        val statsCard = Ui.row(this).apply {
            background = Ui.glass(this@GaugesActivity, theme)
            setPadding(Ui.dp(this@GaugesActivity, 20f), Ui.dp(this@GaugesActivity, 12f),
                Ui.dp(this@GaugesActivity, 20f), Ui.dp(this@GaugesActivity, 12f))
        }
        statsText = Ui.text(this, "", 16f, theme.text, Ui.FONT_MED).apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        statsCard.addView(statsText)
        statsCard.addView(Ui.ghostButton(this, "Reset trip", theme) {
            ObdEngine.resetTrip()
            toast("Trip reset")
        })
        outer.addView(statsCard)
        root.addView(outer, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        update(ObdEngine.data)
    }

    private fun gauge(label: String, unit: String, min: Double, max: Double,
                      color: Int, weight: Float): GaugeView = GaugeView(this).apply {
        this.label = label; this.unit = unit
        minValue = min; maxValue = max
        accent = color; theme = this@GaugesActivity.theme
        layoutParams = LinearLayout.LayoutParams(0, -1, weight)
    }

    override fun onResume() {
        super.onResume()
        ObdEngine.addListener(listener)
        ObdEngine.resume(this)
    }

    override fun onPause() {
        super.onPause()
        ObdEngine.removeListener(listener)
        ObdEngine.pause()
    }

    private fun update(data: ObdData) {
        speedGauge?.value = data.speedKmh?.let { if (prefs.useMph) it * 0.621371 else it }
        rpmGauge?.value = data.rpm?.div(1000.0)
        coolantGauge?.value = data.coolantC
        voltageGauge?.value = data.voltage
        statusText?.text = when (data.state) {
            ObdState.LIVE -> "Live from your car" + if (data.detail.isNotBlank()) " · ${data.detail}" else ""
            ObdState.DEMO -> "DEMO mode — simulated data (turn off in OBD setup)"
            ObdState.SEARCHING -> "Connecting to adapter…"
            ObdState.WAITING_IGNITION -> "Adapter connected — turn the ignition on"
            ObdState.BLUETOOTH_OFF -> "Bluetooth is off"
            ObdState.NO_PERMISSION -> "Bluetooth permission needed"
            ObdState.DISCONNECTED -> "Disconnected — reconnecting automatically"
            ObdState.NO_ADAPTER -> "No OBD adapter set up yet"
        }
        val gear = data.gear
        val fuel = data.avgKmPerL?.let { "%.1f km/l avg".format(it) } ?: "— km/l"
        val load = data.loadPct?.let { "Load %.0f%%".format(it) } ?: "Load —"
        val throttle = data.throttlePct?.let { "Throttle %.0f%%".format(it) } ?: "Throttle —"
        val intake = data.intakeC?.let { "Intake %.0f°C".format(it) } ?: "Intake —"
        statsText?.text = "Gear $gear    ·    $fuel    ·    $load    ·    $throttle    ·    $intake"
    }
}
