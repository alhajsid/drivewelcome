package com.alhajsid.drivewelcome

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.security.SecureRandom

/** QR code rendered from the in-house encoder. */
class QrView(ctx: Context, private val accent: Int = 0xFF4FA8BC.toInt()) : View(ctx) {
    var matrix: Array<BooleanArray>? = null
        set(v) { field = v; invalidate() }
    private val paint = Paint()

    override fun onDraw(canvas: Canvas) {
        val m = matrix ?: run {
            // Designed offline state: dashed frame, Wi-Fi glyph, copy —
            // never a giant grey placeholder box.
            val r = minOf(width, height).toFloat() * 0.92f
            val left = (width - r) / 2; val top = (height - r) / 2
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2.5f
            paint.pathEffect = android.graphics.DashPathEffect(
                floatArrayOf(14f, 10f), 0f)
            paint.color = Themes.withAlpha(accent, 170)
            canvas.drawRoundRect(left, top, left + r, top + r, 36f, 36f, paint)
            paint.pathEffect = null
            // Wi-Fi arcs + dot
            paint.strokeCap = Paint.Cap.ROUND
            paint.color = accent
            val cx = width / 2f; val cy = height / 2f - r * 0.10f
            for (i in 0..2) {
                val rad = r * (0.10f + i * 0.085f)
                paint.strokeWidth = r * 0.028f
                canvas.drawArc(
                    android.graphics.RectF(cx - rad, cy - rad, cx + rad, cy + rad),
                    -140f, 100f, false, paint)
            }
            paint.style = Paint.Style.FILL
            canvas.drawCircle(cx, cy, r * 0.030f, paint)
            paint.color = 0xFFF4F7FB.toInt()
            paint.textAlign = Paint.Align.CENTER
            paint.typeface = Ui.FONT_MED
            paint.textSize = Ui.sp(context, 17f)
            canvas.drawText("Waiting for Wi-Fi", cx, cy + r * 0.22f, paint)
            paint.color = 0xFF93A1B0.toInt()
            paint.typeface = Ui.FONT
            paint.textSize = Ui.sp(context, 13.5f)
            canvas.drawText("Your QR code appears here", cx, cy + r * 0.31f, paint)
            canvas.drawText("once this screen is connected", cx, cy + r * 0.385f, paint)
            return
        }
        val quiet = 4
        val modules = m.size + quiet * 2
        // Integer cell size + no anti-aliasing: clean modules, no
        // grid lines bleeding between cells (v1.3.3 P0).
        val cell = (minOf(width, height) / modules).coerceAtLeast(1)
        val side = cell * modules
        val ox = (width - side) / 2f
        val oy = (height - side) / 2f
        // Soft off-white rounded card, modules inset by the quiet
        // zone — no harsh white square, no odd indent (jury).
        paint.isAntiAlias = true
        paint.color = 0xFFF4F6F8.toInt()
        canvas.drawRoundRect(ox, oy, ox + side, oy + side,
            side * 0.055f, side * 0.055f, paint)
        paint.isAntiAlias = false
        paint.color = 0xFF14202E.toInt()
        for (y in m.indices) {
            for (x in m[y].indices) {
                if (m[y][x]) {
                    canvas.drawRect(
                        ox + (x + quiet) * cell, oy + (y + quiet) * cell,
                        ox + (x + quiet + 1) * cell, oy + (y + quiet + 1) * cell, paint)
                }
            }
        }
        paint.isAntiAlias = true
    }
}

/**
 * Scan QR with phone (same Wi-Fi / head-unit hotspot) -> upload car photo
 * directly to this device. Local network only, one-time token.
 */
class PhotoUploadActivity : BaseActivity() {
    companion object {
        /** Screenshot harness seed: pretend Wi-Fi is up at this URL so
         *  a real QR renders. Null in production. */
        var testOverrideUrl: String? = null
    }
    private var server: UploadServer? = null
    private var statusText: TextView? = null
    private var urlText: TextView? = null
    private var qrView: QrView? = null
    private var preview: CarView? = null
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val (root, content) = scaffold("Upload your car photo",
            "Scan with your phone camera — same Wi-Fi as this screen")
        val row = Ui.row(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@PhotoUploadActivity, 12f), Ui.dp(this@PhotoUploadActivity, 8f),
                Ui.dp(this@PhotoUploadActivity, 12f), Ui.dp(this@PhotoUploadActivity, 8f))
        }

        val left = Ui.col(this).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        qrView = QrView(this, accent).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@PhotoUploadActivity, 330f),
                Ui.dp(this@PhotoUploadActivity, 330f))
            contentDescription = "QR code for photo upload"
        }
        left.addView(qrView)
        left.addView(Ui.spacer(this, 0f, 16f))
        urlText = Ui.text(this, "Starting…", 16f, theme.text, Ui.FONT_MED, Gravity.CENTER)
        left.addView(Ui.text(this, "No camera? Type this address in your phone browser:",
            13f, theme.subText, Ui.FONT, Gravity.CENTER))
        left.addView(Ui.spacer(this, 0f, 6f))
        left.addView(urlText)
        left.addView(Ui.spacer(this, 0f, 10f))
        statusText = Ui.text(this, "Waiting for your photo…", 14f, accent,
            Ui.FONT_MED, Gravity.CENTER)
        left.addView(statusText)
        left.addView(Ui.spacer(this, 0f, 16f))
        val actions = Ui.row(this).apply { gravity = Gravity.CENTER }
        actions.addView(Ui.primaryButton(this, "Retry connection", accent) {
            server?.stop(); startServer()
        })
        actions.addView(Ui.spacer(this, 10f))
        actions.addView(Ui.ghostButton(this, "Open Wi-Fi settings", theme) {
            try {
                startActivity(android.content.Intent(android.provider.Settings.ACTION_WIFI_SETTINGS))
            } catch (_: Exception) { toast("Wi-Fi settings not available on this screen") }
        })
        left.addView(actions)
        row.addView(left)

        // Instructions beside the QR, car preview below them —
        // balanced columns, no bottom void.
        val right = Ui.col(this).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1.15f) }
        right.addView(Ui.text(this, "How it works", 22f, theme.text, Ui.FONT_LIGHT))
        right.addView(Ui.spacer(this, 0f, 12f))
        right.addView(Ui.text(this,
            "1.  Connect your phone to the same Wi-Fi / hotspot as this screen\n\n" +
            "2.  Scan the QR code with your phone camera\n\n" +
            "3.  Choose a side photo of your car\n\n" +
            "The photo travels only over your local Wi-Fi — no internet, no account.",
            16f, theme.subText).apply { setLineSpacing(0f, 1.25f) })
        right.addView(Ui.spacer(this, 0f, 8f))
        preview = CarView(this).apply {
            bodyStyle = prefs.bodyStyle; carColor = prefs.carColor
            darkBg = theme.dark; accent = this@PhotoUploadActivity.accent
            photo = if (prefs.carSource == "photo") Photos.loadCar(this@PhotoUploadActivity) else null
            layoutParams = LinearLayout.LayoutParams(-1, Ui.dp(this@PhotoUploadActivity, 230f))
        }
        right.addView(preview)
        row.addView(right)
        content.addView(row)
        setContentView(root)
        startServer()
    }

    private fun startServer() {
        testOverrideUrl?.let { url ->
            urlText?.text = url
            statusText?.text = "Waiting for your photo…"
            try { qrView?.matrix = Qr.encode(url) } catch (_: Exception) {}
            return
        }
        val token = ByteArray(9).also { SecureRandom().nextBytes(it) }
            .joinToString("") { "%02x".format(it) }
        val srv = UploadServer(token) { bytes ->
            val ok = Photos.saveCarFromBytes(this, bytes)
            if (ok) {
                prefs.carSource = "photo"
                handler.post {
                    statusText?.text = "✓ Photo received — this is your car now"
                    statusText?.setTextColor(accent)
                    preview?.photo = Photos.loadCar(this)
                    toast("Car photo saved")
                }
            }
            ok
        }
        server = srv
        if (!srv.start()) {
            statusText?.text = "Could not start the upload server on this device"
            return
        }
        val ip = UploadServer.localIp(this)
        if (ip == null) {
            urlText?.text = "No Wi-Fi connection"
            statusText?.text = "Connect this screen to Wi-Fi or your phone hotspot, then reopen this page"
            return
        }
        val url = "http://$ip:${srv.port}/u/$token"
        urlText?.text = url
        try {
            qrView?.matrix = Qr.encode(url)
        } catch (_: Exception) {
            statusText?.text = "Type the address above into your phone browser"
        }
    }

    override fun onDestroy() {
        server?.stop()
        server = null
        super.onDestroy()
    }
}
