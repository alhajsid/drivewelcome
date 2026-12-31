package com.alhajsid.drivewelcome

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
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
    /** Puck position offset as fraction of size (home card keeps
     *  the puck clear of the location text at 130% scale). */
    var puckOffsetX: Float = 0f
    var puckOffsetY: Float = 0f

    @Volatile var lat: Double? = null
        private set
    @Volatile var lon: Double? = null
        private set
    @Volatile var hasFix: Boolean = false
        private set
    var onFixChanged: (() -> Unit)? = null
    @Volatile var bearingDeg: Float? = null
        private set

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true }
    private val tileCache = HashMap<String, Bitmap>()
    private var mosaicCache: Bitmap? = null
    private var mosaicKey: String = ""
    @Volatile private var tileVersion: Int = 0
    private val fetching = HashSet<String>()
    private val tileExecutor = java.util.concurrent.Executors.newFixedThreadPool(3) { r ->
        Thread(r, "map-tile").apply { isDaemon = true }
    }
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
        // Night-map palette classifier (v1.4.1 P0 root fix,
        // prototyped offline on the seeded Pune tiles). A colour
        // matrix cannot separate black label text from road
        // casing, and at full resolution the white label halo
        // becomes bright text. So: half-size the tile first
        // (label strokes dissolve into land), then classify each
        // pixel by the known OSM Carto palette into a designed
        // night palette. Labels/POI/casing (lum<185) -> land;
        // white/pale-yellow road fills -> bright slate (roads are
        // now the brightest network); warm major roads -> amber;
        // park/water -> deep green/blue; buildings ~= land so no
        // label ghost can read against them. Verified in stills:
        // "Kasba Peth"/POI squares gone, roads brighter.
        fun nightPixel(r: Int, g: Int, b: Int): Int {
            val lum = (r * 299 + g * 587 + b * 114) / 1000
            val sat = maxOf(r, g, b) - minOf(r, g, b)
            val land = (19 shl 16) or (27 shl 8) or 39
            val rgb = when {
                lum < 185 -> land
                sat > 42 && g >= r && g >= b -> (20 shl 16) or (42 shl 8) or 37
                sat > 30 && b > r + 12 -> (17 shl 16) or (41 shl 8) or 63
                r >= 238 && sat > 52 && r > b + 44 -> {
                    // Muted amber (v1.4.2 P1): landuse patches read
                    // loud on the home card; majors stay legible.
                    val t = ((lum - 185) / 70f).coerceIn(0f, 1f)
                    ((96 + 50 * t).toInt() shl 16) or
                        ((77 + 42 * t).toInt() shl 8) or (51 + 26 * t).toInt()
                }
                lum >= 252 && sat <= 14 -> (98 shl 16) or (118 shl 8) or 144
                lum >= 248 && r - b >= 18 && sat <= 30 ->
                    (88 shl 16) or (104 shl 8) or 126
                lum < 228 -> (22 shl 16) or (30 shl 8) or 43
                else -> land
            }
            return (0xFF shl 24) or rgb
        }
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
        if (loc.hasBearing()) bearingDeg = loc.bearing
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
        // Cached tiles decode inline: instant map on wake, no thread race
        val cachedFile = File(context.cacheDir, "tiles/${z}_${x}_$y.png")
        if (cachedFile.exists() && cachedFile.length() > 0) {
            try {
                BitmapFactory.decodeFile(cachedFile.absolutePath, BitmapFactory.Options().apply {
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    })?.let { bmp ->
                    synchronized(tileCache) { tileCache[key] = bmp }
                    tileVersion++
                    return
                }
            } catch (_: Exception) { /* fall through to network */ }
        }
        synchronized(fetching) { if (!fetching.add(key)) return }
        tileExecutor.execute {
            var bmp: Bitmap? = null
            val cacheFile = File(context.cacheDir, "tiles/${z}_${x}_$y.png")
            try {
                if (cacheFile.exists() && cacheFile.length() > 0) {
                    bmp = BitmapFactory.decodeFile(cacheFile.absolutePath, BitmapFactory.Options().apply {
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    })
                }
                if (bmp == null) {
                    val url = URL("https://tile.openstreetmap.org/$z/$x/$y.png")
                    val conn = url.openConnection() as HttpURLConnection
                    conn.setRequestProperty("User-Agent", "DriveWelcome/1.0 (open-source car launcher)")
                    conn.connectTimeout = 6000
                    conn.readTimeout = 8000
                    conn.inputStream.use { input ->
                        val bytes = input.readBytes()
                        bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
                            inPreferredConfig = Bitmap.Config.ARGB_8888
                        })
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
                tileVersion++
                main.post { invalidate() }
            }
        }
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
        // Tiles at 2x (512px): the old 768px magnification made
        // every POI label giant and readable (v1.4.0 P0). At 512
        // the same zoom shows more road network, smaller labels.
        val tilePx = 512f
        val originX = w / 2 + w * puckOffsetX - ((cx - cx.toInt()) * tilePx).toFloat() + panX
        val originY = h / 2 + h * puckOffsetY - ((cy - cy.toInt()) * tilePx).toFloat() + panY
        val maxTile = 1 shl z

        // Background while tiles load / offline
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = if (theme.dark) 0xFF0D1622.toInt() else 0xFFE8EEF3.toInt()
        canvas.drawRect(0f, 0f, w, h, paint)

        paint.color = 0xFFFFFFFF.toInt()
        paint.alpha = 255
        paint.shader = null
        // Dark-styled tiles: invert + desaturate + blue-shift the light
        // OSM raster into a premium night map (roads glow pale on deep
        // blue-black, water/parks stay tinted). Light theme: as-is.
        paint.colorFilter = null
        // v1.4.2 P0 root fix — tile seams: each tile used to be
        // half-sized + classified + upscaled SEPARATELY, so the
        // sampling grid reset at every tile edge: roads/amber
        // majors stepped sideways across seams, classified pixels
        // were 4 screen px (chunky), isolated warm/green pixels
        // became amber dot noise + green label ghosts. Now the
        // visible tiles are stitched into ONE mosaic first, then
        // blurred (binomial sigma~1: label strokes dissolve, road
        // fills survive — prototyped offline on the seeded Pune
        // tiles), classified, despeckled and drawn in a single
        // drawBitmap, so classifier continuity crosses seams and
        // classified pixels are 2 screen px, not 4.
        val tilesWide = (w / 512).toInt() + 3
        val tilesHigh = (h / 512).toInt() + 3
        val dxMin = -tilesWide / 2; val dyMin = -tilesHigh / 2
        val cols = tilesWide + 1; val rows = tilesHigh + 1
        val centerTx = cx.toInt(); val centerTy = cy.toInt()
        val key = "$z/${centerTx + dxMin}/${centerTy + dyMin}/${cols}x$rows/" +
            "${theme.dark}/$tileVersion"
        var drewAny = false
        val mosaic = if (mosaicKey == key) mosaicCache else {
            buildMosaic(z, centerTx + dxMin, centerTy + dyMin, cols, rows, maxTile)
                .also { mosaicCache = it; mosaicKey = key }
        }
        if (mosaic != null) {
            val left = originX + dxMin * tilePx
            val top = originY + dyMin * tilePx
            canvas.drawBitmap(mosaic, null,
                RectF(left, top, left + cols * tilePx, top + rows * tilePx), paint)
            drewAny = true
        }
        paint.colorFilter = null
        if (drewAny && theme.dark) {
            // Recede POI/label clutter under the chrome (v1.3.5 jury).
            // Light compress only: classifier output is already
            // night-dark with bright roads (v1.4.1).
            paint.color = Themes.withAlpha(0xFF0A1420.toInt(), 30)
            canvas.drawRect(0f, 0f, w, h, paint)
        }

        if (!drewAny) {
            drawOfflinePattern(canvas, w, h)
        }
        // No drawn route (v1.3.9 P1): a fabricated route to nowhere
        // is a placeholder. Real routing lives in the nav app; here
        // the puck + place + destination card carry the screen.
        val px = w / 2 + w * puckOffsetX + panX
        val py = h / 2 + h * puckOffsetY + panY
        paint.style = Paint.Style.FILL
        // Heading puck (v1.3.7): soft heading cone + halo + ring.
        val heading = bearingDeg ?: 0f
        paint.color = Themes.withAlpha(accent, 44)
        val coneR = Ui.dp(context, 52f).toFloat()
        val cone = Path().apply {
            moveTo(px, py)
            val a1 = Math.toRadians((heading - 28).toDouble())
            val a2 = Math.toRadians((heading + 28).toDouble())
            lineTo(px + coneR * kotlin.math.sin(a1).toFloat(),
                py - coneR * kotlin.math.cos(a1).toFloat())
            arcTo(RectF(px - coneR, py - coneR, px + coneR, py + coneR),
                heading - 90f - 28f, 56f, false)
            close()
        }
        canvas.drawPath(cone, paint)
        paint.color = Themes.withAlpha(accent, 52)
        canvas.drawCircle(px, py, Ui.dp(context, 34f).toFloat(), paint)
        paint.color = 0xFFFFFFFF.toInt()
        canvas.drawCircle(px, py, Ui.dp(context, 13f).toFloat(), paint)
        paint.color = accent
        canvas.drawCircle(px, py, Ui.dp(context, 9f).toFloat(), paint)

        drawAttribution(canvas, w, h)
    }

    /** Stitch visible tiles, blur, classify, despeckle (dark). */
    private fun buildMosaic(z: Int, tx0: Int, ty0: Int, cols: Int,
                            rows: Int, maxTile: Int): Bitmap? {
        val mw = cols * 256; val mh = rows * 256
        val mosaic = Bitmap.createBitmap(mw, mh, Bitmap.Config.ARGB_8888)
        val c = Canvas(mosaic)
        val fill = Paint().apply {
            color = if (theme.dark) 0xFF131B27.toInt() else 0xFFF2EFE9.toInt()
        }
        c.drawRect(0f, 0f, mw.toFloat(), mh.toFloat(), fill)
        var any = false
        val tp = Paint(Paint.FILTER_BITMAP_FLAG)
        for (ry in 0 until rows) {
            val ty = ty0 + ry
            if (ty !in 0 until maxTile) continue
            for (rx in 0 until cols) {
                val tx = tx0 + rx
                val wrappedX = ((tx % maxTile) + maxTile) % maxTile
                val raw = synchronized(tileCache) { tileCache["$z/$wrappedX/$ty"] }
                    ?: continue
                c.drawBitmap(raw, null,
                    RectF(rx * 256f, ry * 256f, (rx + 1) * 256f, (ry + 1) * 256f), tp)
                any = true
            }
        }
        if (!any || !theme.dark) return if (any) mosaic else null
        val px = IntArray(mw * mh)
        mosaic.getPixels(px, 0, mw, 0, 0, mw, mh)
        val blurred = binomialBlur(px, mw, mh)
        val out = IntArray(mw * mh)
        for (k in blurred.indices) {
            val col = blurred[k]
            out[k] = nightPixel((col shr 16) and 0xFF, (col shr 8) and 0xFF, col and 0xFF)
        }
        // Despeckle: isolated amber/green/blue class pixels (POI
        // dots, label ghosts) with <4 same-class neighbours -> land.
        fun cls(col: Int): Int {
            val r = (col shr 16) and 0xFF; val g = (col shr 8) and 0xFF; val b = col and 0xFF
            return when {
                r > 80 && r > b + 30 -> 1 // amber
                g > 38 && g > r + 15 -> 2 // green
                b > 55 && b > r + 25 -> 3 // water
                else -> 0
            }
        }
        val land = (0xFF shl 24) or (19 shl 16) or (27 shl 8) or 39
        val cleaned = out.copyOf()
        for (y in 1 until mh - 1) {
            for (x in 1 until mw - 1) {
                val k = y * mw + x
                val cl = cls(out[k])
                if (cl == 0) continue
                var same = 0
                for (dy in -1..1) for (dx in -1..1)
                    if (cls(out[k + dy * mw + dx]) == cl) same++
                if (same < 4) cleaned[k] = land
            }
        }
        mosaic.setPixels(cleaned, 0, mw, 0, 0, mw, mh)
        return mosaic
    }

    /** Separable [1,3,1]/5 blur (sigma ~0.7): label strokes
     *  dissolve, minor-road fills stay continuous (sigma 1 made
     *  minor streets dashed — offline-prototyped both). */
    private fun binomialBlur(src: IntArray, w: Int, h: Int): IntArray {
        val tmp = IntArray(src.size)
        val out = IntArray(src.size)
        fun pass(inp: IntArray, dst: IntArray, horizontal: Boolean) {
            for (y in 0 until h) {
                for (x in 0 until w) {
                    var r = 0; var g = 0; var b = 0
                    for (i in -1..1) {
                        val wt = if (i == 0) 3 else 1
                        val sx = if (horizontal) (x + i).coerceIn(0, w - 1) else x
                        val sy = if (horizontal) y else (y + i).coerceIn(0, h - 1)
                        val col = inp[sy * w + sx]
                        r += wt * ((col shr 16) and 0xFF)
                        g += wt * ((col shr 8) and 0xFF)
                        b += wt * (col and 0xFF)
                    }
                    dst[y * w + x] = (0xFF shl 24) or
                        ((r / 5) shl 16) or ((g / 5) shl 8) or (b / 5)
                }
            }
        }
        pass(src, tmp, true)
        pass(tmp, out, false)
        return out
    }

    private fun drawAttribution(canvas: Canvas, w: Float, h: Float) {
        paint.color = Themes.withAlpha(if (theme.dark) 0xFFFFFFFF.toInt() else 0xFF0F172A.toInt(), 170)
        paint.textAlign = Paint.Align.RIGHT
        paint.typeface = Ui.FONT
        paint.textSize = Ui.sp(context, 11f)
        // Roomy attribution with a soft backing so it never crowds
        // the map edge or the bottom chrome.
        val label = "© OpenStreetMap contributors"
        val tw = paint.measureText(label)
        paint.color = Themes.withAlpha(0xFF050A0F.toInt(), 150)
        canvas.drawRoundRect(w - tw - Ui.dp(context, 28f), h - Ui.dp(context, 34f),
            w - Ui.dp(context, 12f), h - Ui.dp(context, 10f),
            Ui.dp(context, 8f).toFloat(), Ui.dp(context, 8f).toFloat(), paint)
        paint.color = Themes.withAlpha(if (theme.dark) 0xFFFFFFFF.toInt() else 0xFF0F172A.toInt(), 205)
        canvas.drawText(label, w - Ui.dp(context, 20f), h - Ui.dp(context, 17f), paint)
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
        val block = Ui.dp(context, 72f).toFloat()
        var row = 0
        var y = -block * 0.4f
        while (y < h) {
            var col = 0
            var x = -block * 0.3f + if (row % 2 == 0) 0f else block * 0.45f
            while (x < w) {
                val seed = (row * 7 + col * 13) % 5
                paint.color = Themes.withAlpha(
                    if (dark) 0xFF9DB8D2.toInt() else 0xFFFFFFFF.toInt(),
                    if (dark) 4 + seed * 2 else 30 + seed * 8,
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
        paint.color = Themes.withAlpha(0xFF22C55E.toInt(), if (dark) 24 else 48)
        canvas.drawOval(RectF(w * 0.72f, h * 0.10f, w * 0.96f, h * 0.34f), paint)
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = Ui.dp(context, 9f).toFloat()
        paint.color = Themes.withAlpha(0xFF38BDF8.toInt(), if (dark) 42 else 70)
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
            paint.color = Themes.withAlpha(0xFFFFFFFF.toInt(), 150)
            paint.pathEffect = android.graphics.DashPathEffect(floatArrayOf(9f, 8f), 0f)
            canvas.drawPath(path, paint)
            paint.pathEffect = null
        }
        paint.alpha = 255
    }
}
