package com.alhajsid.drivewelcome

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

/**
 * Generated premium app-icon tile (v1.3.1 jury): when a package has no
 * usable icon drawable (some head-unit system apps, screenshot harness),
 * draw a real-looking icon — saturated gradient squircle, gloss, and a
 * crisp white glyph chosen by app category — never a letter initial.
 * On a real device the app's own icon is always preferred.
 */
class AppIconTileView(
    ctx: Context,
    private val label: String,
    private val pkg: String,
) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private data class Spec(val top: Int, val bottom: Int, val glyph: String)

    private fun spec(): Spec {
        val hay = (pkg + " " + label).lowercase()
        fun has(vararg keys: String) = keys.any { hay.contains(it) }
        return when {
            has("maps", "navigation", "waze") ->
                Spec(0xFFF8FAFC.toInt(), 0xFFE2E8F0.toInt(), "maps")
            has("youtube.music", "ytmusic") ->
                Spec(0xFF1F1F1F.toInt(), 0xFF000000.toInt(), "ytmusic")
            has("spotify") ->
                Spec(0xFF191414.toInt(), 0xFF191414.toInt(), "spotify")
            has("music", "audio", "player") ->
                Spec(0xFF22C55E.toInt(), 0xFF15803D.toInt(), "waves")
            has("whatsapp") ->
                Spec(0xFF25D366.toInt(), 0xFF128C7E.toInt(), "whatsapp")
            has("messenger", "telegram", "message", "chat") ->
                Spec(0xFF2DD4BF.toInt(), 0xFF0F766E.toInt(), "chat")
            has("chrome") ->
                Spec(0xFFFFFFFF.toInt(), 0xFFF1F5F9.toInt(), "chrome")
            has("browser", "firefox", "opera") ->
                Spec(0xFF38BDF8.toInt(), 0xFF2563EB.toInt(), "compass")
            has("vending", "play store") ->
                Spec(0xFFFFFFFF.toInt(), 0xFFF1F5F9.toInt(), "playstore")
            has("store", "market") ->
                Spec(0xFF818CF8.toInt(), 0xFF6D28D9.toInt(), "bag")
            has("camera") ->
                Spec(0xFF475569.toInt(), 0xFF1E293B.toInt(), "camera")
            has("gallery", "photos", "album") ->
                Spec(0xFFFFFFFF.toInt(), 0xFFF8FAFC.toInt(), "photos")
            has("dialer", "phone", "call") ->
                Spec(0xFF4ADE80.toInt(), 0xFF16A34A.toInt(), "phone")
            has("fmradio", "radio") ->
                Spec(0xFFF472B6.toInt(), 0xFFBE185D.toInt(), "radio")
            has("documentsui", "files", "file", "explorer") ->
                Spec(0xFFFFFFFF.toInt(), 0xFFF1F5F9.toInt(), "files")
            has("settings") ->
                Spec(0xFF94A3B8.toInt(), 0xFF475569.toInt(), "gear")
            has("projection", "android auto", "gearhead") ->
                Spec(0xFF2F9E6E.toInt(), 0xFF177E7A.toInt(), "androidauto")
            has("carplay", "zlink", "tlink", "autokit", "carlink") ->
                Spec(0xFF111827.toInt(), 0xFF000000.toInt(), "carplay")
            has("youtube", "video", "tv") ->
                Spec(0xFFF87171.toInt(), 0xFFDC2626.toInt(), "play")
            has("clock", "alarm") ->
                Spec(0xFF334155.toInt(), 0xFF0F172A.toInt(), "clock")
            has("calendar") ->
                Spec(0xFFFFFFFF.toInt(), 0xFFE2E8F0.toInt(), "calendar")
            has("mail", "gmail") ->
                Spec(0xFFF8FAFC.toInt(), 0xFFCBD5E1.toInt(), "mail")
            else -> {
                val palettes = listOf(
                    0xFF38BDF8.toInt() to 0xFF1D4ED8.toInt(),
                    0xFFA78BFA.toInt() to 0xFF6D28D9.toInt(),
                    0xFF34D399.toInt() to 0xFF047857.toInt(),
                    0xFFFB923C.toInt() to 0xFFC2410C.toInt(),
                    0xFFF472B6.toInt() to 0xFF9D174D.toInt(),
                    0xFF2DD4BF.toInt() to 0xFF0F766E.toInt(),
                )
                val (t, b) = palettes[kotlin.math.abs(pkg.hashCode()) % palettes.size]
                Spec(t, b, "grid")
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        val s = spec()
        val r = minOf(w, h) * 0.27f
        val rect = RectF(1f, 1f, w - 1f, h - 1f)
        // Gradient squircle + gloss + hairline
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(0f, 0f, w * 0.35f, h, s.top, s.bottom, Shader.TileMode.CLAMP)
        canvas.drawRoundRect(rect, r, r, paint)
        paint.shader = LinearGradient(
            0f, 0f, 0f, h * 0.55f, 0x38FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
        canvas.drawRoundRect(rect, r, r, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.4f
        paint.color = 0x2EFFFFFF
        canvas.drawRoundRect(rect, r, r, paint)

        // Glyph in a 24-unit grid, white (dark ink on light tiles)
        val light = s.glyph in listOf("calendar", "mail", "playstore", "chrome", "maps", "photos", "files")
        val ink = if (light) 0xFF1E293B.toInt() else 0xFFFFFFFF.toInt()
        val u = minOf(w, h) / 24f
        val cx = w / 2f; val cy = h / 2f
        fun x(v: Float) = cx + (v - 12f) * u
        fun y(v: Float) = cy + (v - 12f) * u
        paint.color = ink
        paint.strokeWidth = 2.1f * u
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            canvas.drawLine(x(x1), y(y1), x(x2), y(y2), paint)
        fun circle(cxu: Float, cyu: Float, rad: Float, filled: Boolean = false) {
            paint.style = if (filled) Paint.Style.FILL else Paint.Style.STROKE
            canvas.drawCircle(x(cxu), y(cyu), rad * u, paint)
            paint.style = Paint.Style.STROKE
        }
        fun path(filled: Boolean = false, block: Path.() -> Unit) {
            paint.style = if (filled) Paint.Style.FILL else Paint.Style.STROKE
            canvas.drawPath(Path().apply(block), paint)
            paint.style = Paint.Style.STROKE
        }
        fun Path.m(vx: Float, vy: Float) = moveTo(x(vx), y(vy))
        fun Path.l(vx: Float, vy: Float) = lineTo(x(vx), y(vy))
        fun Path.c(a: Float, b: Float, c: Float, d: Float, e: Float, f: Float) =
            cubicTo(x(a), y(b), x(c), y(d), x(e), y(f))

        when (s.glyph) {
            "playstore" -> {
                // Multicolour Play triangle on white
                paint.style = Paint.Style.FILL
                paint.color = 0xFF00D2FF.toInt()
                path(filled = true) { m(6.5f, 4.5f); l(6.5f, 19.5f); l(13.5f, 12f); close() }
                paint.color = 0xFF00F076.toInt()
                path(filled = true) { m(6.5f, 4.5f); l(16.8f, 10.2f); l(13.5f, 12f); close() }
                paint.color = 0xFFFFCE00.toInt()
                path(filled = true) { m(13.5f, 12f); l(16.8f, 10.2f); l(19.2f, 12f); l(16.8f, 13.8f); close() }
                paint.color = 0xFFFF3A44.toInt()
                path(filled = true) { m(6.5f, 19.5f); l(13.5f, 12f); l(16.8f, 13.8f); close() }
            }
            "whatsapp" -> {
                // White speech bubble with the phone handset inside
                paint.color = 0xFFFFFFFF.toInt()
                path(filled = true) {
                    m(12f, 3.6f); c(16.9f, 3.6f, 20.6f, 7.2f, 20.6f, 11.8f)
                    c(20.6f, 16.4f, 16.9f, 20f, 12f, 20f)
                    c(10.5f, 20f, 9.1f, 19.7f, 7.8f, 19.1f)
                    l(3.9f, 20.4f); l(5f, 16.6f)
                    c(4.1f, 15.2f, 3.4f, 13.6f, 3.4f, 11.8f)
                    c(3.4f, 7.2f, 7.1f, 3.6f, 12f, 3.6f); close()
                }
                paint.color = 0xFF128C7E.toInt()
                paint.style = Paint.Style.FILL
                // handset: classic receiver silhouette, centred
                path(filled = true) {
                    m(9.2f, 7.6f); c(8.7f, 7.6f, 8.2f, 8f, 8.3f, 8.6f)
                    c(8.7f, 12.4f, 11.6f, 15.3f, 15.4f, 15.7f)
                    c(16f, 15.8f, 16.4f, 15.3f, 16.4f, 14.8f); l(16.4f, 13.4f)
                    c(16.4f, 13f, 16.1f, 12.7f, 15.7f, 12.6f); l(14f, 12.1f)
                    c(13.6f, 12f, 13.2f, 12.2f, 13f, 12.5f); l(12.4f, 13.2f)
                    c(11.1f, 12.5f, 11.5f, 12.9f, 10.8f, 11.6f)
                    c(10.6f, 10.9f, 11.5f, 11.3f, 11.5f, 10.6f)
                    c(11.5f, 10.2f, 11.8f, 9.8f, 11.4f, 9.6f); l(10.8f, 8.4f)
                    c(10.6f, 7.9f, 10.1f, 7.6f, 9.6f, 7.6f); close()
                }
            }
            "spotify" -> {
                paint.color = 0xFF1DB954.toInt()
                circle(12f, 12f, 8.6f, filled = true)
                paint.color = 0xFF191414.toInt()
                paint.strokeWidth = 1.9f * u
                for (i in 0 until 3) {
                    val yy = 9.2f + i * 2.9f
                    val inset = i * 0.9f
                    path { m(6.4f + inset, yy + 1f); c(9.5f, yy - 1.3f, 14.5f, yy - 1.3f, 17.6f - inset, yy + 1f) }
                }
            }
            "ytmusic" -> {
                paint.color = 0xFFFF0000.toInt()
                circle(12f, 12f, 8.4f, filled = true)
                paint.color = 0xFFFFFFFF.toInt()
                path(filled = true) { m(10f, 8.6f); l(16f, 12f); l(10f, 15.4f); close() }
            }
            "chrome" -> {
                // Red / yellow / green segments around a blue core
                paint.style = Paint.Style.FILL
                paint.color = 0xFFEA4335.toInt()
                canvas.drawArc(RectF(x(3.6f), y(3.6f), x(20.4f), y(20.4f)), 180f, 180f, true, paint)
                paint.color = 0xFFFBBC05.toInt()
                canvas.drawArc(RectF(x(3.6f), y(3.6f), x(20.4f), y(20.4f)), 0f, 120f, true, paint)
                paint.color = 0xFF34A853.toInt()
                canvas.drawArc(RectF(x(3.6f), y(3.6f), x(20.4f), y(20.4f)), 60f, 120f, true, paint)
                paint.color = 0xFFFFFFFF.toInt()
                circle(12f, 12f, 4.6f, filled = true)
                paint.color = 0xFF4285F4.toInt()
                circle(12f, 12f, 3.9f, filled = true)
            }
            "maps" -> {
                // Pale map, road bands, red pin
                paint.style = Paint.Style.FILL
                paint.color = 0xFFC8E6C9.toInt()
                canvas.drawRect(x(3f), y(3f), x(21f), y(21f), paint)
                paint.color = 0xFFFFF59D.toInt()
                path(filled = true) { m(3f, 15f); l(21f, 8f); l(21f, 12f); l(3f, 19f); close() }
                paint.color = 0xFFFFFFFF.toInt()
                path(filled = true) { m(9f, 3f); l(12f, 3f); l(16f, 21f); l(13f, 21f); close() }
                paint.color = 0xFFEA4335.toInt()
                path(filled = true) {
                    m(13.5f, 19.5f); c(13.5f, 19.5f, 8.6f, 14.8f, 8.6f, 10.8f)
                    c(8.6f, 8f, 10.8f, 5.8f, 13.5f, 5.8f); c(16.2f, 5.8f, 18.4f, 8f, 18.4f, 10.8f)
                    c(18.4f, 14.8f, 13.5f, 19.5f, 13.5f, 19.5f)
                }
                paint.color = 0xFFFFFFFF.toInt()
                circle(13.5f, 10.8f, 2.1f, filled = true)
            }
            "photos" -> {
                // Four-petal pinwheel
                val petalCols = listOf(0xFFEA4335.toInt(), 0xFFFBBC05.toInt(),
                    0xFF34A853.toInt(), 0xFF4285F4.toInt())
                for (i in 0 until 4) {
                    canvas.save()
                    canvas.rotate(i * 90f, x(12f), y(12f))
                    paint.color = petalCols[i]
                    paint.style = Paint.Style.FILL
                    canvas.drawOval(RectF(x(12f), y(4.2f), x(16.4f), y(12f)), paint)
                    canvas.restore()
                }
            }
            "files" -> {
                paint.color = 0xFF4285F4.toInt()
                path(filled = true) {
                    m(4f, 18.8f); l(4f, 7.4f); c(4f, 6.4f, 4.8f, 5.6f, 5.8f, 5.6f)
                    l(9.8f, 5.6f); l(11.8f, 8.2f); l(18.2f, 8.2f)
                    c(19.2f, 8.2f, 20f, 9f, 20f, 10f); l(20f, 18.8f)
                    c(20f, 19.8f, 19.2f, 20.6f, 18.2f, 20.6f)
                    l(5.8f, 20.6f); c(4.8f, 20.6f, 4f, 19.8f, 4f, 18.8f); close()
                }
                paint.color = Themes.withAlpha(0xFFFFFFFF.toInt(), 90)
                path(filled = true) { m(4f, 11f); l(20f, 11f); l(20f, 13f); l(4f, 13f); close() }
            }
            "pin" -> {
                // Folded-map base + pin
                paint.color = Themes.withAlpha(0xFFFFFFFF.toInt(), 90)
                path { m(4f, 19f); l(9f, 17.5f); l(15f, 19f); l(20f, 17.5f); l(20f, 6f); l(15f, 7.5f); l(9f, 6f); l(4f, 7.5f); close() }
                paint.color = 0xFFFFFFFF.toInt()
                path(filled = true) {
                    m(12f, 19.5f); c(12f, 19.5f, 6.8f, 14.6f, 6.8f, 10.6f)
                    c(6.8f, 7.6f, 9.1f, 5.4f, 12f, 5.4f); c(14.9f, 5.4f, 17.2f, 7.6f, 17.2f, 10.6f)
                    c(17.2f, 14.6f, 12f, 19.5f, 12f, 19.5f)
                }
                paint.color = s.bottom
                circle(12f, 10.6f, 2.3f, filled = true)
            }
            "playnote" -> {
                circle(12f, 12f, 7.6f)
                path(filled = true) { m(10.2f, 8.8f); l(15.8f, 12f); l(10.2f, 15.2f); close() }
            }
            "waves" -> {
                for (i in 0 until 3) {
                    val yy = 8.6f + i * 3.4f
                    path { m(5.5f, yy + 1.2f); c(9f, yy - 1.4f, 15f, yy - 1.4f, 18.5f, yy + 1.2f) }
                }
            }
            "chat" -> {
                path(filled = true) {
                    m(12f, 4.8f); c(16.8f, 4.8f, 20.4f, 8f, 20.4f, 12f)
                    c(20.4f, 16f, 16.8f, 19.2f, 12f, 19.2f)
                    c(10.6f, 19.2f, 9.3f, 18.9f, 8.1f, 18.4f)
                    l(4.6f, 19.8f); l(5.6f, 16.2f)
                    c(4.4f, 15f, 3.6f, 13.6f, 3.6f, 12f)
                    c(3.6f, 8f, 7.2f, 4.8f, 12f, 4.8f); close()
                }
                paint.color = s.bottom
                circle(8.4f, 12f, 1.25f, filled = true)
                circle(12f, 12f, 1.25f, filled = true)
                circle(15.6f, 12f, 1.25f, filled = true)
            }
            "compass" -> {
                circle(12f, 12f, 8f)
                path(filled = true) { m(15.8f, 8.2f); l(13.4f, 13.4f); l(8.2f, 15.8f); l(10.6f, 10.6f); close() }
                paint.color = s.bottom
                circle(12f, 12f, 1.2f, filled = true)
            }
            "bag" -> {
                path(filled = true) {
                    m(5.5f, 8f); l(18.5f, 8f); l(17.6f, 19.4f)
                    c(17.5f, 20.2f, 16.8f, 20.6f, 16f, 20.6f)
                    l(8f, 20.6f); c(7.2f, 20.6f, 6.5f, 20.2f, 6.4f, 19.4f); close()
                }
                path { m(9f, 10.5f); l(9f, 7f); c(9f, 5f, 10.3f, 3.8f, 12f, 3.8f); c(13.7f, 3.8f, 15f, 5f, 15f, 7f); l(15f, 10.5f) }
            }
            "camera" -> {
                path { m(8.5f, 7.5f); l(10f, 5f); l(14f, 5f); l(15.5f, 7.5f) }
                canvas.drawRoundRect(RectF(x(3.8f), y(7.5f), x(20.2f), y(19f)), 2.4f * u, 2.4f * u, paint)
                circle(12f, 13.2f, 3.7f)
                circle(17.2f, 10.2f, 0.95f, filled = true)
            }
            "mountain" -> {
                circle(16.6f, 7.6f, 2.1f, filled = true)
                path(filled = true) {
                    m(3.6f, 19.4f); l(9.6f, 10.6f); l(13.4f, 15.6f); l(15.8f, 12.6f); l(20.4f, 19.4f); close()
                }
            }
            "phone" -> path(filled = true) {
                m(6.8f, 3.8f); c(6f, 3.8f, 5.2f, 4.6f, 5.4f, 5.6f)
                c(6.2f, 12.4f, 11.6f, 17.8f, 18.4f, 18.6f)
                c(19.4f, 18.8f, 20.2f, 18f, 20.2f, 17.2f); l(20.2f, 14.8f)
                c(20.2f, 14.1f, 19.7f, 13.5f, 19f, 13.3f); l(15.9f, 12.4f)
                c(15.3f, 12.2f, 14.6f, 12.5f, 14.2f, 13f); l(13.2f, 14.2f)
                c(10.8f, 12.9f, 11.1f, 13.2f, 9.8f, 10.8f)
                c(9.5f, 9.4f, 11f, 9.8f, 11.2f, 8.6f)
                c(11.5f, 8.2f, 11.8f, 7.5f, 11.6f, 6.9f); l(10.7f, 4.9f)
                c(10.5f, 4.2f, 9.9f, 3.8f, 9.2f, 3.8f); close()
            }
            "radio" -> {
                circle(12f, 13.5f, 2f, filled = true)
                for (rad in listOf(4.6f, 7.4f)) {
                    canvas.drawArc(RectF(x(12f - rad), y(13.5f - rad), x(12f + rad), y(13.5f + rad)),
                        -145f, 110f, false, paint)
                    canvas.drawArc(RectF(x(12f - rad), y(13.5f - rad), x(12f + rad), y(13.5f + rad)),
                        -35f, 110f, false, paint)
                }
                line(12f, 16.5f, 12f, 20f)
            }
            "folder" -> {
                path(filled = true) {
                    m(3.8f, 18.6f); l(3.8f, 7.2f); c(3.8f, 6.2f, 4.6f, 5.4f, 5.6f, 5.4f)
                    l(9.6f, 5.4f); l(11.6f, 8f); l(18.4f, 8f)
                    c(19.4f, 8f, 20.2f, 8.8f, 20.2f, 9.8f); l(20.2f, 18.6f)
                    c(20.2f, 19.6f, 19.4f, 20.4f, 18.4f, 20.4f)
                    l(5.6f, 20.4f); c(4.6f, 20.4f, 3.8f, 19.6f, 3.8f, 18.6f); close()
                }
            }
            "gear" -> {
                // Real gear: eight teeth + ring + hub hole
                paint.style = Paint.Style.FILL
                paint.color = ink
                for (i in 0 until 8) {
                    canvas.save()
                    canvas.rotate(i * 45f, x(12f), y(12f))
                    canvas.drawRoundRect(
                        RectF(x(10.7f), y(3.4f), x(13.3f), y(7.4f)), 0.8f * u, 0.8f * u, paint)
                    canvas.restore()
                }
                circle(12f, 12f, 6.1f, filled = true)
                paint.color = s.bottom
                circle(12f, 12f, 2.9f, filled = true)
            }
            "androidauto" -> {
                // Android Auto: rounded dashboard screen + play triangle
                // + stand — deliberately unlike the CarPlay car glyph.
                canvas.drawRoundRect(RectF(x(3.6f), y(5.2f), x(20.4f), y(16.8f)),
                    3.2f * u, 3.2f * u, paint)
                path(filled = true) { m(10.4f, 8.4f); l(15.6f, 11f); l(10.4f, 13.6f); close() }
                line(8f, 20.2f, 16f, 20.2f)
            }
            "carplay" -> {
                path {
                    m(3.8f, 15.4f); l(5.2f, 9.8f); c(5.7f, 7.8f, 7.2f, 6.4f, 9.6f, 6.4f)
                    l(14.4f, 6.4f); c(16.8f, 6.4f, 18.3f, 7.8f, 18.8f, 9.8f); l(20.2f, 15.4f)
                    l(20.2f, 17.8f); l(17.8f, 17.8f); m(3.8f, 15.4f); l(3.8f, 17.8f); l(6.2f, 17.8f)
                }
                circle(7.2f, 18f, 1.7f); circle(16.8f, 18f, 1.7f)
                path(filled = true) { m(10.9f, 10f); l(14.1f, 12f); l(10.9f, 14f); close() }
            }
            "play" -> path(filled = true) { m(9f, 6.4f); l(18.2f, 12f); l(9f, 17.6f); close() }
            "clock" -> {
                circle(12f, 12f, 8.2f); line(12f, 7.6f, 12f, 12f); line(12f, 12f, 15.4f, 14f)
            }
            "calendar" -> {
                paint.color = 0xFFEF4444.toInt()
                canvas.drawRoundRect(RectF(x(4f), y(5f), x(20f), y(9.4f)), 1.6f * u, 1.6f * u, paint)
                paint.color = ink
                canvas.drawRoundRect(RectF(x(4f), y(5f), x(20f), y(19.6f)), 1.8f * u, 1.8f * u, paint)
                circle(12f, 14.6f, 1.7f, filled = true)
            }
            "mail" -> {
                canvas.drawRoundRect(RectF(x(3.6f), y(6f), x(20.4f), y(18f)), 2f * u, 2f * u, paint)
                path { m(4.4f, 7.4f); l(12f, 13f); l(19.6f, 7.4f) }
            }
            else -> { // grid
                for (gx in listOf(6.2f, 13.4f)) for (gy in listOf(6.2f, 13.4f)) {
                    paint.style = Paint.Style.FILL
                    canvas.drawRoundRect(
                        RectF(x(gx), y(gy), x(gx + 4.4f), y(gy + 4.4f)), 1.3f * u, 1.3f * u, paint)
                }
                paint.style = Paint.Style.STROKE
            }
        }
    }
}
