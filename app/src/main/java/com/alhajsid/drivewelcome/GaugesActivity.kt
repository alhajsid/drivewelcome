package com.alhajsid.drivewelcome

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.alhajsid.drivewelcome.obd.ObdData
import com.alhajsid.drivewelcome.obd.ObdEngine
import com.alhajsid.drivewelcome.obd.ObdState

/**
 * Typographic EV-style instrument cluster (v1.3): giant direct speed
 * numeral centre, coolant/voltage pills left, RPM + gear right,
 * flat readout strip below. No dials, no arcs, no rainbow.
 */
class GaugesActivity : BaseActivity() {
    private var statusText: TextView? = null
    private var demoPill: TextView? = null
    private var speedText: TextView? = null
    private var rpmText: TextView? = null
    private var gearText: TextView? = null
    private var coolantText: TextView? = null
    private var voltageText: TextView? = null
    private var readoutValues: List<TextView> = emptyList()
    private var rpmArc: RpmArcView? = null
    private val listener: (ObdData) -> Unit = { update(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = rootLayout()
        root.addView(BlobAuroraView(this, accent,
            alphaScale = if (theme.dark) 0.26f else 0.18f).apply {
                intensity = 0.9f
                colors = listOf(0xFF14C8B4.toInt(), 0xFF7C6FE0.toInt(),
                    0xFF2DD4BF.toInt(), 0xFF8B5CF6.toInt(), 0xFF14C8B4.toInt())
            },
            FrameLayout.LayoutParams(-1, -1))
        val outer = Ui.col(this).apply {
            setPadding(Ui.dp(this@GaugesActivity, DwTokens.MARGIN_DP), Ui.dp(this@GaugesActivity, 24f),
                Ui.dp(this@GaugesActivity, DwTokens.MARGIN_DP), Ui.dp(this@GaugesActivity, 20f))
        }
        val header = Ui.row(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val back = Ui.text(this, "‹", 38f, theme.text, Ui.FONT_LIGHT, Gravity.CENTER).apply {
            layoutParams = LinearLayout.LayoutParams(
                Ui.dp(this@GaugesActivity, 52f), Ui.dp(this@GaugesActivity, 52f))
            Ui.pressable(this)
            setOnClickListener { finish() }
            contentDescription = "Back"
        }
        header.addView(back)
        header.addView(Ui.spacer(this, 12f))
        val titles = Ui.col(this).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        titles.addView(Ui.text(this, "Instrument cluster", 32f, theme.text, Ui.FONT_LIGHT))
        statusText = Ui.text(this, "", 14f, theme.subText)
        titles.addView(statusText)
        header.addView(titles)
        demoPill = Ui.text(this, "● Demo data", 12.5f, accent, Ui.FONT_MED, Gravity.CENTER).apply {
            setPadding(Ui.dp(this@GaugesActivity, 8f), Ui.dp(this@GaugesActivity, 6f),
                Ui.dp(this@GaugesActivity, 8f), Ui.dp(this@GaugesActivity, 6f))
            visibility = View.GONE
        }
        header.addView(demoPill)
        header.addView(Ui.spacer(this, 12f))
        header.addView(Ui.ghostButton(this, "OBD setup", theme) {
            startActivity(Intent(this, ObdSetupActivity::class.java))
        })
        outer.addView(header)

        val cluster = Ui.row(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
            gravity = Gravity.CENTER_VERTICAL
        }
        // Left: coolant / voltage pills
        val left = Ui.col(this).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@GaugesActivity, 196f), -2)
        }
        val coolant = pill("COOLANT"); coolantText = coolant.second; left.addView(coolant.first)
        val voltage = pill("BATTERY", hairline = false); voltageText = voltage.second; left.addView(voltage.first)
        cluster.addView(left)
        cluster.addView(Ui.spacer(this, 24f))

        // Centre: giant speed numeral
        val centre = Ui.col(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            gravity = Gravity.CENTER_HORIZONTAL
        }
        centre.addView(Ui.text(this, "SPEED", 13f, theme.subText, Ui.FONT_MED,
            Gravity.CENTER, letterSpacing = 0.28f))
        speedText = Ui.text(this, "—", 208f, theme.text, Ui.FONT_NUM, Gravity.CENTER)
        centre.addView(speedText)
        centre.addView(Ui.text(this, if (prefs.useMph) "mph" else "km/h",
            18f, theme.subText, Ui.FONT_MED, Gravity.CENTER))
        centre.addView(Ui.spacer(this, 0f, 18f))
        // Arc is RPM, not speed (v1.4.1 P1): label it explicitly
        // so the 0-7 ticks under "km/h" are unambiguous.
        centre.addView(Ui.text(this, "ENGINE SPEED  ·  RPM ×1000", 12f,
            accent, Ui.FONT_MED, Gravity.CENTER, letterSpacing = 0.22f))
        centre.addView(Ui.spacer(this, 0f, 6f))
        // RPM segment bar under the speed — fills the centre void
        // with live information, redline at the right (jury).
        val segRow = RpmArcView(this, accent, theme).apply {
            layoutParams = LinearLayout.LayoutParams(
                Ui.dp(this@GaugesActivity, 580f), Ui.dp(this@GaugesActivity, 74f)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            }
        }
        rpmArc = segRow
        centre.addView(segRow)
        centre.addView(Ui.spacer(this, 0f, 8f))
        val segLabels = Ui.row(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                Ui.dp(this@GaugesActivity, 560f), -2).apply {
                gravity = Gravity.CENTER_HORIZONTAL
            }
        }
        // Tick labels aligned to the segment grid: 0..7 (×1000 rpm).
        for (tick in 0..7) {
            segLabels.addView(Ui.text(this, tick.toString(), 12f, theme.subText,
                Ui.FONT_NUM_MED, Gravity.CENTER).apply {
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            })
        }
        centre.addView(segLabels)
        cluster.addView(centre)
        cluster.addView(Ui.spacer(this, 24f))

        // Right: RPM direct + gear
        val right = Ui.col(this).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@GaugesActivity, 220f), -2)
            gravity = Gravity.END
        }
        right.addView(label("RPM", Gravity.END))
        rpmText = Ui.text(this, "—", 80f, theme.subText, Ui.FONT_NUM, Gravity.END)
        right.addView(rpmText)
        right.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 1).apply {
                topMargin = Ui.dp(this@GaugesActivity, 18f)
                bottomMargin = Ui.dp(this@GaugesActivity, 18f)
            }
            setBackgroundColor(Themes.withAlpha(theme.text, 26))
        })
        right.addView(label("GEAR", Gravity.END))
        gearText = Ui.text(this, "—", 88f, theme.subText, Ui.FONT_NUM, Gravity.END).apply {
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.END }
        }
        right.addView(gearText)
        cluster.addView(right)
        outer.addView(cluster)

        // Bottom strip
        outer.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 1)
            setBackgroundColor(Themes.withAlpha(theme.text, 30))
        })
        val stats = Ui.row(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(this@GaugesActivity, 16f), 0, 0)
        }
        val labels = listOf("FUEL", "AVG FUEL", "ENGINE LOAD", "THROTTLE", "INTAKE")
        readoutValues = labels.map { lab ->
            val cell = Ui.col(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }
            cell.addView(label(lab, Gravity.START))
            cell.addView(Ui.spacer(this, 0f, 4f))
            val value = Ui.text(this, "—", 38f, theme.text, Ui.FONT_NUM)
            cell.addView(value)
            stats.addView(cell)
            value
        }
        // Reset integrated as a quiet aligned action (v1.3.7).
        stats.addView(Ui.text(this, "Reset trip", 15f, accent, Ui.FONT_MED,
            Gravity.CENTER).apply {
            setPadding(Ui.dp(this@GaugesActivity, 16f), Ui.dp(this@GaugesActivity, 14f),
                Ui.dp(this@GaugesActivity, 4f), Ui.dp(this@GaugesActivity, 14f))
            minHeight = Ui.dp(this@GaugesActivity, 52f)
            isClickable = true
            Ui.pressable(this)
            setOnClickListener { ObdEngine.resetTrip(); toast("Trip reset") }
        })
        outer.addView(stats)
        root.addView(outer, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        update(ObdEngine.data)
    }

    private fun label(text: String, gravity: Int): TextView =
        Ui.text(this, text, 12f, theme.subText, Ui.FONT_MED, gravity, letterSpacing = 0.20f)

    /** Bare telemetry block: accent tick + caps label + big numeral +
     *  hairline. Same language as the home rails, no card/pill mix. */
    /** Rectangular RPM segment (not a pill/dot). */
    private fun segmentBg(color: Int) =
        android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
            cornerRadius = Ui.dp(this@GaugesActivity, 3f).toFloat()
            setColor(color)
        }

    private fun pill(name: String, hairline: Boolean = true): Pair<LinearLayout, TextView> {
        val col = Ui.col(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2)
        }
        val labelRow = Ui.row(this).apply { gravity = Gravity.CENTER_VERTICAL }
        labelRow.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                Ui.dp(this@GaugesActivity, 16f), Ui.dp(this@GaugesActivity, 2.5f))
            background = Ui.pill(this@GaugesActivity, accent)
        })
        labelRow.addView(Ui.spacer(this, 8f))
        labelRow.addView(label(name, Gravity.START))
        col.addView(labelRow)
        col.addView(Ui.spacer(this, 0f, 6f))
        val value = Ui.text(this, "—", 58f, theme.subText, Ui.FONT_NUM)
        col.addView(value)
        if (hairline) col.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 1).apply {
                topMargin = Ui.dp(this@GaugesActivity, 18f)
                bottomMargin = Ui.dp(this@GaugesActivity, 18f)
            }
            setBackgroundColor(Themes.withAlpha(theme.text, 26))
        })
        return col to value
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
        val live = data.state == ObdState.LIVE || data.state == ObdState.DEMO
        demoPill?.visibility = if (data.state == ObdState.DEMO) View.VISIBLE else View.GONE
        val speed = data.speedKmh?.let { if (prefs.useMph) it * 0.621371 else it }
        speedText?.text = if (live && speed != null) "%.0f".format(speed) else "—"
        speedText?.setTextColor(if (live) theme.text else theme.subText)
        rpmText?.text = if (live && data.rpm != null) "%,.0f".format(data.rpm) else "—"
        rpmText?.setTextColor(when { !live -> theme.subText; (data.rpm ?: 0.0) > 6000 -> DwTokens.DANGER; else -> theme.text })
        val rpmFrac = if (live && data.rpm != null)
            (data.rpm / 7000.0).coerceIn(0.0, 1.0) else 0.0
        rpmArc?.frac = rpmFrac.toFloat()
        gearText?.text = if (live) data.gear else "—"
        gearText?.setTextColor(if (live) theme.text else theme.subText)
        coolantText?.text = if (live && data.coolantC != null) "%.0f°C".format(data.coolantC) else "—"
        coolantText?.setTextColor(when {
            live && (data.coolantC ?: 0.0) > 105 -> DwTokens.DANGER
            live && (data.coolantC ?: 0.0) > 98 -> DwTokens.WARN
            else -> if (live) theme.text else theme.subText
        })
        voltageText?.text = if (live && data.voltage != null) "%.1f V".format(data.voltage) else "—"
        voltageText?.setTextColor(when {
            live && data.voltage != null && (data.voltage < 11.8 || data.voltage > 15.2) -> DwTokens.DANGER
            live && data.voltage != null && data.voltage < 12.4 -> DwTokens.WARN
            else -> if (live) theme.text else theme.subText
        })
        statusText?.text = when (data.state) {
            ObdState.LIVE -> "Live from your car" + if (data.detail.isNotBlank()) " · ${data.detail}" else ""
            ObdState.DEMO -> "Simulated data — turn off in OBD setup"
            ObdState.SEARCHING -> "Connecting to adapter…"
            ObdState.WAITING_IGNITION -> "Adapter connected — turn the ignition on"
            ObdState.BLUETOOTH_OFF -> "Bluetooth is off"
            ObdState.NO_PERMISSION -> "Bluetooth permission needed"
            ObdState.DISCONNECTED -> "Disconnected — reconnecting automatically"
            ObdState.NO_ADAPTER -> "No OBD adapter set up yet"
        }
        val values = listOf(
            if (live && data.fuelPct != null) "%.0f%%".format(data.fuelPct) else "—",
            data.avgKmPerL?.let { "%.1f km/l".format(it) } ?: "—",
            data.loadPct?.let { "%.0f%%".format(it) } ?: "—",
            data.throttlePct?.let { "%.0f%%".format(it) } ?: "—",
            data.intakeC?.let { "%.0f°C".format(it) } ?: "—",
        )
        readoutValues.forEachIndexed { i, tv -> tv.text = values.getOrElse(i) { "—" } }
        readoutValues.getOrNull(0)?.setTextColor(
            if (live && data.fuelPct != null && data.fuelPct < 15) DwTokens.WARN else theme.text)
    }
}

/** Refined RPM arc (v1.3.8): fine ticks along a shallow arc, a
 *  glowing accent sweep to the current value, amber/redline ticks
 *  always visible — no segmented blocks. */
class RpmArcView(ctx: android.content.Context, private val accent: Int,
                 private val theme: DwTheme) : View(ctx) {
    var frac: Float = 0f
        set(v) { field = v.coerceIn(0f, 1f); invalidate() }
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(canvas: android.graphics.Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        // Shallow arc that actually fits the view (v1.3.9 P0: the old
        // centre sat below the view and the arc was invisible).
        // Chord half-width + sagitta define the circle exactly.
        val cx = w / 2
        val half = w * 0.455f
        val sag = h * 0.46f
        val radius = (half * half + sag * sag) / (2f * sag)
        val cy = h * 0.20f + radius
        val halfDeg = Math.toDegrees(
            kotlin.math.asin((half / radius).toDouble())).toFloat()
        val start = -90f - halfDeg; val sweep = halfDeg * 2f
        // Track arc
        paint.style = android.graphics.Paint.Style.STROKE
        paint.strokeCap = android.graphics.Paint.Cap.ROUND
        paint.strokeWidth = h * 0.11f
        paint.color = Themes.withAlpha(theme.text, 64)
        val rect = android.graphics.RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        canvas.drawArc(rect, start, sweep, false, paint)
        // Glow + core sweep
        if (frac > 0.01f) {
            paint.strokeWidth = h * 0.20f
            paint.color = Themes.withAlpha(accent, 52)
            canvas.drawArc(rect, start, sweep * frac, false, paint)
            paint.strokeWidth = h * 0.10f
            paint.color = accent
            canvas.drawArc(rect, start, sweep * frac, false, paint)
        }
        // Ticks: minor every 250rpm, major every 1000, redline zone
        for (i in 0..28) {
            val f = i / 28f
            val ang = Math.toRadians((start + sweep * f).toDouble())
            val major = i % 4 == 0
            val r1 = radius + h * 0.10f
            val r2 = radius + h * if (major) 0.26f else 0.18f
            paint.strokeWidth = if (major) 3f else 1.8f
            paint.color = when {
                f >= 0.86f -> Themes.withAlpha(DwTokens.DANGER, if (f <= frac) 255 else 150)
                f >= 0.72f -> Themes.withAlpha(DwTokens.WARN, if (f <= frac) 255 else 120)
                f <= frac -> Themes.withAlpha(accent, 220)
                else -> Themes.withAlpha(theme.text, 70)
            }
            canvas.drawLine(cx + r1 * kotlin.math.cos(ang).toFloat(),
                cy + r1 * kotlin.math.sin(ang).toFloat(),
                cx + r2 * kotlin.math.cos(ang).toFloat(),
                cy + r2 * kotlin.math.sin(ang).toFloat(), paint)
        }
        paint.style = android.graphics.Paint.Style.FILL
    }
}
