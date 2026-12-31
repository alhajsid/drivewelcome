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
class QrView(ctx: Context) : View(ctx) {
    var matrix: Array<BooleanArray>? = null
        set(v) { field = v; invalidate() }
    private val paint = Paint()

    override fun onDraw(canvas: Canvas) {
        val m = matrix ?: return
        val quiet = 4
        val modules = m.size + quiet * 2
        val cell = minOf(width, height).toFloat() / modules
        val ox = (width - cell * modules) / 2
        val oy = (height - cell * modules) / 2
        paint.color = 0xFFFFFFFF.toInt()
        canvas.drawRoundRect(ox, oy, ox + cell * modules, oy + cell * modules,
            cell * 2, cell * 2, paint)
        paint.color = 0xFF0A1226.toInt()
        for (y in m.indices) {
            for (x in m[y].indices) {
                if (m[y][x]) {
                    canvas.drawRect(
                        ox + (x + quiet) * cell, oy + (y + quiet) * cell,
                        ox + (x + quiet + 1) * cell, oy + (y + quiet + 1) * cell, paint)
                }
            }
        }
    }
}

/**
 * Scan QR with phone (same Wi-Fi / head-unit hotspot) -> upload car photo
 * directly to this device. Local network only, one-time token.
 */
class PhotoUploadActivity : BaseActivity() {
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
        val row = Ui.row(this).apply { gravity = Gravity.CENTER_VERTICAL }

        val left = Ui.col(this).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        qrView = QrView(this).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@PhotoUploadActivity, 280f),
                Ui.dp(this@PhotoUploadActivity, 280f))
            contentDescription = "QR code for photo upload"
        }
        left.addView(qrView)
        left.addView(Ui.spacer(this, 0f, 10f))
        urlText = Ui.text(this, "Starting…", 15f, accent, Ui.FONT_MED, Gravity.CENTER)
        left.addView(urlText)
        statusText = Ui.text(this, "Waiting for your photo…", 14f, theme.subText,
            Ui.FONT, Gravity.CENTER)
        left.addView(statusText)
        row.addView(left)

        val right = Ui.col(this).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1.2f) }
        preview = CarView(this).apply {
            bodyStyle = prefs.bodyStyle; carColor = prefs.carColor
            darkBg = theme.dark; accent = this@PhotoUploadActivity.accent
            photo = if (prefs.carSource == "photo") Photos.loadCar(this@PhotoUploadActivity) else null
            layoutParams = LinearLayout.LayoutParams(-1, Ui.dp(this@PhotoUploadActivity, 240f))
        }
        right.addView(preview)
        right.addView(Ui.spacer(this, 0f, 10f))
        right.addView(Ui.text(this,
            "1. Connect your phone to the same Wi-Fi / hotspot as this screen\n" +
            "2. Scan the QR code with your phone camera\n" +
            "3. Choose a side photo of your car\n\n" +
            "The photo travels only over your local Wi-Fi — no internet, no account.",
            15f, theme.subText))
        row.addView(right)
        content.addView(row)
        setContentView(root)
        startServer()
    }

    private fun startServer() {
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
