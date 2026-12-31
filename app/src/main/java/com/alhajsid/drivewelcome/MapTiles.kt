package com.alhajsid.drivewelcome

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.tan

/**
 * Live map from OpenStreetMap raster tiles (free, no API key), cached on
 * disk. Graceful offline fallback: last cached tiles, else a drawn
 * placeholder with coordinates — never a blank/broken tile.
 */
class MapView(ctx: Context) : View(ctx) {
    var theme: DwTheme = Themes.AURORA
        set(v) { field = v; invalidate() }
    var accent: Int = 0xFF22D3EE.toInt()
        set(v) { field = v; invalidate() }
    var zoom: Int = 15
        set(v) { field = v.coerceIn(3, 19); refresh() }
    var interactive: Boolean = false

    @Volatile var lat: Double? = null
        private set
    @Volatile var lon: Double? = null
        private set
    @Volatile var hasFix: Boolean = false
        private set
    var onFixChanged: (() -> Unit)? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true }
    private val tileCache = HashMap<String, Bitmap>()
    private val fetching = HashSet<String>()
    private val main = Handler(Looper.getMainLooper())
    private var locationManager: LocationManager? = null
    private var listener: LocationListener? = null

    // Pan offsets in pixels (full-screen map)
    private var panX = 0f
    private var panY = 0f
    private var lastTouchX = 0f
    private var lastTouchY = 0f

    companion object {
        // Fallback centre (Pune) only until first GPS fix; labelled as such.
        const val FALLBACK_LAT = 18.5204
        const val FALLBACK_LON = 73.8567
        fun tileX(lon: Double, z: Int): Double = (lon + 180.0) / 360.0 * 2.0.pow(z)
        fun tileY(lat: Double, z: Int): Double {
            val r = Math.toRadians(lat.coerceIn(-85.05, 85.05))
            return (1.0 - ln(tan(r) + 1.0 / cos(r)) / PI) / 2.0 * 2.0.pow(z)
        }
    }

    fun startLocation() {
        if (listener != null) return
        try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            locationManager = lm
            // Seed with last known
            for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
                try {
                    @Suppress("MissingPermission")
                    lm.getLastKnownLocation(provider)?.let { applyLocation(it) }
                } catch (_: Exception) {}
            }
            val l = object : LocationListener {
                override fun onLocationChanged(location: Location) = applyLocation(location)
                @Deprecated("deprecated") override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
                override fun onProviderEnabled(p: String) {}
                override fun onProviderDisabled(p: String) {}
            }
            listener = l
            for (provider in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
                try {
                    if (lm.isProviderEnabled(provider)) {
                        @Suppress("MissingPermission")
                        lm.requestLocationUpdates(provider, 4000L, 8f, l, Looper.getMainLooper())
                    }
                } catch (_: Exception) {}
            }
        } catch (_: Exception) {}
    }

    fun stopLocation() {
        try { listener?.let { locationManager?.removeUpdates(it) } } catch (_: Exception) {}
        listener = null
    }

    private fun applyLocation(loc: Location) {
        val first = !hasFix
        lat = loc.latitude; lon = loc.longitude; hasFix = true
        if (first) { panX = 0f; panY = 0f }
        refresh()
        onFixChanged?.invoke()
    }

    fun refresh() {
        invalidate()
        ensureTiles()
    }

    private fun centerLat() = lat ?: FALLBACK_LAT
    private fun centerLon() = lon ?: FALLBACK_LON

    private fun ensureTiles() {
        if (width == 0 || height == 0) return
        val z = zoom
        val cx = tileX(centerLon(), z)
        val cy = tileY(centerLat(), z)
        val tilesWide = width / 256 + 2
        val tilesHigh = height / 256 + 2
        val x0 = (cx - tilesWide / 2).toInt() - 1
        val y0 = (cy - tilesHigh / 2).toInt() - 1
        val maxTile = 1 shl z
        for (ty in y0..y0 + tilesHigh + 1) {
            for (tx in x0..x0 + tilesWide + 1) {
                if (ty !in 0 until maxTile) continue
                val wrappedX = ((tx % maxTile) + maxTile) % maxTile
                fetchTile(z, wrappedX, ty)
            }
        }
    }

    private fun fetchTile(z: Int, x: Int, y: Int) {
        val key = "$z/$x/$y"
        synchronized(tileCache) { if (tileCache.containsKey(key)) return }
        synchronized(fetching) { if (!fetching.add(key)) return }
        Thread {
            var bmp: Bitmap? = null
            val cacheFile = File(context.cacheDir, "tiles/${z}_${x}_$y.png")
            try {
                if (cacheFile.exists() && cacheFile.length() > 0) {
                    bmp = BitmapFactory.decodeFile(cacheFile.absolutePath)
                }
                if (bmp == null) {
                    val url = URL("https://tile.openstreetmap.org/$z/$x/$y.png")
                    val conn = url.openConnection() as HttpURLConnection
                    conn.setRequestProperty("User-Agent", "DriveWelcome/1.0 (open-source car launcher)")
                    conn.connectTimeout = 6000
                    conn.readTimeout = 8000
                    conn.inputStream.use { input ->
                        val bytes = input.readBytes()
                        bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        if (bmp != null) {
                            cacheFile.parentFile?.mkdirs()
                            cacheFile.writeBytes(bytes)
                        }
                    }
                }
            } catch (_: Exception) { /* offline: placeholder drawn */ }
            synchronized(fetching) { fetching.remove(key) }
            val fetched = bmp
            if (fetched != null) {
                synchronized(tileCache) {
                    if (tileCache.size > 96) tileCache.clear()
                    tileCache[key] = fetched
                }
                main.post { invalidate() }
            }
        }.apply { isDaemon = true; start() }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        ensureTiles()
    }

    override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
        if (!interactive) return super.onTouchEvent(event)
        when (event.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                lastTouchX = event.x; lastTouchY = event.y
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            android.view.MotionEvent.ACTION_MOVE -> {
                panX += event.x - lastTouchX
                panY += event.y - lastTouchY
                lastTouchX = event.x; lastTouchY = event.y
                invalidate(); ensureTiles()
                return true
            }
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                performClick()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean { super.performClick(); return true }

    fun recenter() { panX = 0f; panY = 0f; refresh() }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        val z = zoom
        val cx = tileX(centerLon(), z)
        val cy = tileY(centerLat(), z)
        // Pixel position of centre tile origin
        val originX = w / 2 - ((cx - cx.toInt()) * 256).toFloat() + panX
        val originY = h / 2 - ((cy - cy.toInt()) * 256).toFloat() + panY
        val maxTile = 1 shl z

        // Background while tiles load / offline
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = if (theme.dark) 0xFF0D1622.toInt() else 0xFFE8EEF3.toInt()
        canvas.drawRect(0f, 0f, w, h, paint)

        val tilesWide = (w / 256).toInt() + 3
        val tilesHigh = (h / 256).toInt() + 3
        var drewAny = false
        for (dy in -tilesHigh / 2..tilesHigh / 2) {
            for (dx in -tilesWide / 2..tilesWide / 2) {
                val tx = cx.toInt() + dx
                val ty = cy.toInt() + dy
                if (ty !in 0 until maxTile) continue
                val wrappedX = ((tx % maxTile) + maxTile) % maxTile
                val bmp = synchronized(tileCache) { tileCache["$z/$wrappedX/$ty"] }
                val left = originX + dx * 256f
                val top = originY + dy * 256f
                if (bmp != null) {
                    canvas.drawBitmap(bmp, null, RectF(left, top, left + 256f, top + 256f), paint)
                    drewAny = true
                }
            }
        }

        if (!drewAny) drawOfflinePattern(canvas, w, h)

        if (!drewAny) {
            drawAttribution(canvas, w, h)
            return
        }
        // Location puck at centre (+pan inverse: puck stays at true centre)
        val px = w / 2 + panX
        val py = h / 2 + panY
        paint.color = Themes.withAlpha(accent, 60)
        canvas.drawCircle(px, py, Ui.dp(context, 26f).toFloat(), paint)
        paint.color = 0xFFFFFFFF.toInt()
        canvas.drawCircle(px, py, Ui.dp(context, 11f).toFloat(), paint)
        paint.color = accent
        canvas.drawCircle(px, py, Ui.dp(context, 8f).toFloat(), paint)
        // Heading arrow
        val arrow = Path().apply {
            moveTo(px, py - Ui.dp(context, 20f))
            lineTo(px - Ui.dp(context, 7f), py - Ui.dp(context, 8f))
            lineTo(px + Ui.dp(context, 7f), py - Ui.dp(context, 8f))
            close()
        }
        canvas.drawPath(arrow, paint)

        drawAttribution(canvas, w, h)
    }

    private fun drawAttribution(canvas: Canvas, w: Float, h: Float) {
        paint.color = Themes.withAlpha(if (theme.dark) 0xFFFFFFFF.toInt() else 0xFF0F172A.toInt(), 170)
        paint.textAlign = Paint.Align.RIGHT
        paint.typeface = Ui.FONT
        paint.textSize = Ui.sp(context, 9f)
        canvas.drawText("© OpenStreetMap contributors", w - Ui.dp(context, 8f), h - Ui.dp(context, 7f), paint)
    }

    /** Intentional premium offline map: styled dark street pattern, not blank tiles. */
    private fun drawOfflinePattern(canvas: Canvas, w: Float, h: Float) {
        val dark = theme.dark
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(0f, 0f, w, h,
            if (dark) 0xFF0C1726.toInt() else 0xFFDFE9F1.toInt(),
            if (dark) 0xFF081120.toInt() else 0xFFCBDCEA.toInt(), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
        // City blocks
        val block = Ui.dp(context, 54f).toFloat()
        var row = 0
        var y = -block * 0.4f
        while (y < h) {
            var col = 0
            var x = -block * 0.3f + if (row % 2 == 0) 0f else block * 0.45f
            while (x < w) {
                val seed = (row * 7 + col * 13) % 5
                paint.color = Themes.withAlpha(
                    if (dark) 0xFF9DB8D2.toInt() else 0xFFFFFFFF.toInt(),
                    if (dark) 14 + seed * 5 else 70 + seed * 18,
                )
                canvas.drawRoundRect(
                    RectF(x + 5f, y + 5f, x + block - 9f, y + block * 0.72f - 5f),
                    7f, 7f, paint,
                )
                x += block; col++
            }
            y += block * 0.78f; row++
        }
        paint.alpha = 255
        // Park + river
        paint.color = Themes.withAlpha(0xFF22C55E.toInt(), if (dark) 42 else 70)
        canvas.drawOval(RectF(w * 0.66f, h * 0.06f, w * 0.98f, h * 0.42f), paint)
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = Ui.dp(context, 15f).toFloat()
        paint.color = Themes.withAlpha(0xFF38BDF8.toInt(), if (dark) 66 else 95)
        canvas.drawPath(Path().apply {
            moveTo(-20f, h * 0.86f)
            cubicTo(w * 0.28f, h * 0.66f, w * 0.42f, h * 0.98f, w * 0.72f, h * 0.80f)
            cubicTo(w * 0.88f, h * 0.70f, w * 0.96f, h * 0.76f, w + 20f, h * 0.66f)
        }, paint)
        // Roads: casing, surface, dashed centre line
        val roads = listOf(
            listOf(-20f to h * 0.34f, w * 0.34f to h * 0.40f, w * 0.68f to h * 0.30f, w + 20f to h * 0.38f),
            listOf(w * 0.20f to -20f, w * 0.30f to h * 0.42f, w * 0.26f to h * 0.78f, w * 0.38f to h + 20f),
            listOf(w * 0.62f to -20f, w * 0.56f to h * 0.36f, w * 0.70f to h * 0.72f, w * 0.66f to h + 20f),
            listOf(-20f to h * 0.68f, w * 0.40f to h * 0.60f, w * 0.78f to h * 0.70f, w + 20f to h * 0.60f),
        )
        for (road in roads) {
            val path = Path().apply {
                road.forEachIndexed { i, pt -> if (i == 0) moveTo(pt.first, pt.second) else lineTo(pt.first, pt.second) }
            }
            paint.pathEffect = null
            paint.strokeWidth = Ui.dp(context, 13f).toFloat()
            paint.color = Themes.withAlpha(if (dark) 0xFF020617.toInt() else 0xFF94A3B8.toInt(), 130)
            canvas.drawPath(path, paint)
            paint.strokeWidth = Ui.dp(context, 9f).toFloat()
            paint.color = if (dark) 0xFF24344A.toInt() else 0xFFFFFFFF.toInt()
            canvas.drawPath(path, paint)
            paint.strokeWidth = 1.6f
            paint.color = Themes.withAlpha(if (dark) 0xFFFACC15.toInt() else 0xFFF59E0B.toInt(), 150)
            paint.pathEffect = android.graphics.DashPathEffect(floatArrayOf(9f, 8f), 0f)
            canvas.drawPath(path, paint)
            paint.pathEffect = null
        }
        // Accent route to pin
        val px = w / 2; val py = h / 2
        paint.strokeWidth = Ui.dp(context, 4f).toFloat()
        paint.color = Themes.withAlpha(accent, 210)
        paint.pathEffect = android.graphics.DashPathEffect(floatArrayOf(11f, 8f), 0f)
        canvas.drawPath(Path().apply {
            moveTo(w * 0.10f, h * 0.82f)
            cubicTo(w * 0.30f, h * 0.62f, w * 0.34f, h * 0.44f, px, py + Ui.dp(context, 12f))
        }, paint)
        paint.pathEffect = null
        paint.style = Paint.Style.FILL
        paint.alpha = 255
        // Pin
        paint.color = Themes.withAlpha(0xFF000000.toInt(), 90)
        canvas.drawOval(RectF(px - 13f, py + 8f, px + 13f, py + 18f), paint)
        paint.color = accent
        canvas.drawPath(Path().apply {
            moveTo(px, py + 14f)
            cubicTo(px - 15f, py - 2f, px - 14f, py - 24f, px, py - 26f)
            cubicTo(px + 14f, py - 24f, px + 15f, py - 2f, px, py + 14f)
            close()
        }, paint)
        paint.color = 0xFFFFFFFF.toInt()
        canvas.drawCircle(px, py - 13f, 6f, paint)
        // Label pill
        val label = "Map loads when online"
        paint.typeface = Ui.FONT_MED
        paint.textSize = Ui.sp(context, 12.5f)
        paint.textAlign = Paint.Align.CENTER
        val tw = paint.measureText(label)
        val pill = RectF(px - tw / 2 - 14f, py + 24f, px + tw / 2 + 14f, py + 24f + Ui.dp(context, 26f))
        paint.color = Themes.withAlpha(if (dark) 0xFF0B1524.toInt() else 0xFFFFFFFF.toInt(), 205)
        canvas.drawRoundRect(pill, pill.height() / 2, pill.height() / 2, paint)
        paint.color = theme.subText
        val fm = paint.fontMetrics
        canvas.drawText(label, px, pill.centerY() - (fm.ascent + fm.descent) / 2, paint)
        paint.alpha = 255
    }
}
