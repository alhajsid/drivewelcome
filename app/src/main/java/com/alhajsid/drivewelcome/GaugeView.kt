package com.alhajsid.drivewelcome

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Premium arc gauge (speed / RPM / temp / voltage). */
class GaugeView(ctx: Context) : View(ctx) {
    var label: String = ""
        set(v) { field = v; invalidate() }
    var unit: String = ""
        set(v) { field = v; invalidate() }
    var value: Double? = null
        set(v) { field = v; invalidate() }
    var minValue: Double = 0.0
    var maxValue: Double = 100.0
    var redlineFrom: Double? = null
    var accent: Int = 0xFF22D3EE.toInt()
        set(v) { field = v; invalidate() }
    var theme: DwTheme = Themes.AURORA
        set(v) { field = v; invalidate() }
    var valueFormat: (Double) -> String = { "%.0f".format(it) }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var displayed = -1f // snap on first draw, then smooth

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val cx = w / 2; val cy = h * 0.56f
        val r = min(w, h) * 0.44f
        val startAngle = 135f
        val sweep = 270f

        val target = value?.let {
            ((it - minValue) / (maxValue - minValue)).toFloat().coerceIn(0f, 1f)
        } ?: 0f
        // Smooth needle
        if (displayed < 0f) displayed = target
        if (kotlin.math.abs(displayed - target) > 0.001f) {
            displayed += (target - displayed) * 0.22f
            postInvalidateOnAnimation()
        } else displayed = target

        val arcRect = RectF(cx - r, cy - r, cx + r, cy + r)
        val stroke = r * 0.11f

        // Track
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        p.strokeWidth = stroke
        p.color = Themes.withAlpha(theme.text, 26)
        p.shader = null
        canvas.drawArc(arcRect, startAngle, sweep, false, p)

        // Redline zone
        redlineFrom?.let { rl ->
            val frac = ((rl - minValue) / (maxValue - minValue)).toFloat().coerceIn(0f, 1f)
            p.color = Themes.withAlpha(0xFFEF4444.toInt(), 150)
            canvas.drawArc(arcRect, startAngle + sweep * frac, sweep * (1f - frac), false, p)
        }

        // Value arc with gradient
        p.alpha = 255
        if (displayed > 0.003f) {
            p.shader = SweepGradient(cx, cy,
                intArrayOf(Themes.shade(accent, -0.25f), accent, Themes.shade(accent, 0.45f), accent),
                floatArrayOf(0f, 0.35f, 0.75f, 1f))
            canvas.drawArc(arcRect, startAngle, sweep * displayed, false, p)
            p.shader = null
            // Glow dot at tip
            val tipAngle = Math.toRadians((startAngle + sweep * displayed).toDouble())
            val tx = cx + r * cos(tipAngle).toFloat()
            val ty = cy + r * sin(tipAngle).toFloat()
            p.style = Paint.Style.FILL
            p.color = Themes.withAlpha(accent, 80)
            canvas.drawCircle(tx, ty, stroke * 1.15f, p)
            p.color = 0xFFFFFFFF.toInt()
            canvas.drawCircle(tx, ty, stroke * 0.42f, p)
        }

        // Ticks
        p.alpha = 255
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.BUTT
        for (i in 0..20) {
            val frac = i / 20f
            val ang = Math.toRadians((startAngle + sweep * frac).toDouble())
            val major = i % 5 == 0
            val r1 = r - stroke * 0.95f
            val r2 = r1 - if (major) r * 0.10f else r * 0.055f
            p.strokeWidth = if (major) 3f else 2f
            p.color = Themes.withAlpha(theme.text, if (major) 170 else 90)
            canvas.drawLine(
                cx + r1 * cos(ang).toFloat(), cy + r1 * sin(ang).toFloat(),
                cx + r2 * cos(ang).toFloat(), cy + r2 * sin(ang).toFloat(), p)
        }
        p.style = Paint.Style.FILL

        // Value text
        p.alpha = 255
        p.textAlign = Paint.Align.CENTER
        p.typeface = Ui.FONT_LIGHT
        p.color = theme.text
        p.textSize = r * 0.52f
        val valueText = value?.let { valueFormat(it) } ?: "—"
        canvas.drawText(valueText, cx, cy + r * 0.16f, p)

        p.typeface = Ui.FONT_MED
        p.color = accent
        p.textSize = r * 0.17f
        canvas.drawText(unit.uppercase(), cx, cy + r * 0.42f, p)

        p.color = theme.subText
        p.textSize = r * 0.15f
        p.letterSpacing = 0.18f
        canvas.drawText(label.uppercase(), cx, cy + r * 0.66f, p)
        p.letterSpacing = 0f
    }
}
