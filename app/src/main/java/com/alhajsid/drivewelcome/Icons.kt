package com.alhajsid.drivewelcome

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

/**
 * Hand-drawn vector icons (stroke style, round caps — CarPlay/Material-like).
 * No emoji, no text glyphs like "AA"/"CP" on premium surfaces.
 */
class IconView(ctx: Context) : View(ctx) {
    var icon: String = "apps"
        set(v) { field = v; invalidate() }
    var tint: Int = 0xFFFFFFFF.toInt()
        set(v) { field = v; invalidate() }
    var filled: Boolean = false
        set(v) { field = v; invalidate() }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val s = minOf(w, h)
        val cx = w / 2f; val cy = h / 2f
        val u = s / 24f // 24-unit grid
        paint.color = tint
        paint.strokeWidth = 2.0f * u // one stroke weight, whole family (v1.3.7)
        fill.color = tint
        fun x(v: Float) = cx + (v - 12f) * u
        fun y(v: Float) = cy + (v - 12f) * u
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            canvas.drawLine(x(x1), y(y1), x(x2), y(y2), paint)
        fun circle(cxu: Float, cyu: Float, r: Float, filledC: Boolean = false) =
            canvas.drawCircle(x(cxu), y(cyu), r * u, if (filledC) fill else paint)
        fun rrect(l: Float, t: Float, r: Float, b: Float, rad: Float, filledC: Boolean = false) =
            canvas.drawRoundRect(RectF(x(l), y(t), x(r), y(b)), rad * u, rad * u,
                if (filledC) fill else paint)
        fun path(filledC: Boolean = false, block: Path.() -> Unit) {
            val p = Path().apply(block)
            canvas.drawPath(p, if (filledC) fill else paint)
        }
        // Filled shape with round-joined stroke of the same colour, so
        // triangles get soft modern corners instead of sharp spikes.
        fun roundedPath(block: Path.() -> Unit) {
            val p = Path().apply(block)
            canvas.drawPath(p, fill)
            val old = paint.strokeWidth
            paint.strokeWidth = 2.0f * u
            canvas.drawPath(p, paint)
            paint.strokeWidth = old
        }
        fun Path.m(vx: Float, vy: Float) = moveTo(x(vx), y(vy))
        fun Path.l(vx: Float, vy: Float) = lineTo(x(vx), y(vy))
        fun Path.c(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) =
            cubicTo(x(x1), y(y1), x(x2), y(y2), x(x3), y(y3))

        when (icon) {
            "apps" -> {
                rrect(4f, 4f, 10.5f, 10.5f, 2f); rrect(13.5f, 4f, 20f, 10.5f, 2f)
                rrect(4f, 13.5f, 10.5f, 20f, 2f); rrect(13.5f, 13.5f, 20f, 20f, 2f)
            }
            "navigate" -> path {
                m(21f, 3f); l(10.5f, 13.5f); m(21f, 3f); l(14f, 21f); l(10.5f, 13.5f); l(3f, 10f); close()
            }
            "gauge" -> {
                path { m(4f, 16f); c(4f, 9f, 7.5f, 5f, 12f, 5f); c(16.5f, 5f, 20f, 9f, 20f, 16f) }
                line(12f, 16f, 15.5f, 10f); circle(12f, 16f, 1.4f, true)
                line(4.5f, 19.5f, 19.5f, 19.5f)
            }
            "home" -> {
                path { m(4f, 11f); l(12f, 4f); l(20f, 11f) }
                path { m(6.5f, 9.5f); l(6.5f, 20f); l(17.5f, 20f); l(17.5f, 9.5f) }
                path { m(10f, 20f); l(10f, 14.5f); l(14f, 14.5f); l(14f, 20f) }
            }
            "music" -> {
                path { m(9f, 18f); l(9f, 6f); l(20f, 4f); l(20f, 16f) }
                circle(6.5f, 18f, 2.6f); circle(17.5f, 16f, 2.6f)
            }
            "settings" -> {
                circle(12f, 12f, 3.1f)
                circle(12f, 12f, 6.6f)
                val old = paint.strokeWidth
                paint.strokeWidth = 2.0f * u
                for (i in 0 until 6) {
                    val a = i * Math.PI / 3 + Math.PI / 6
                    line(12f + 6.6f * cos(a).toFloat(), 12f + 6.6f * sin(a).toFloat(),
                        12f + 8.7f * cos(a).toFloat(), 12f + 8.7f * sin(a).toFloat())
                }
                paint.strokeWidth = old
            }
            "play" -> roundedPath { m(9.3f, 6.2f); l(18.4f, 12f); l(9.3f, 17.8f); close() }
            "pause" -> {
                rrect(7.1f, 5.6f, 10.3f, 18.4f, 1.6f, true)
                rrect(13.7f, 5.6f, 16.9f, 18.4f, 1.6f, true)
            }
            "next" -> {
                roundedPath { m(5.6f, 6.6f); l(13.4f, 12f); l(5.6f, 17.4f); close() }
                rrect(15.9f, 6.1f, 18.3f, 17.9f, 1.2f, true)
            }
            "prev" -> {
                roundedPath { m(18.4f, 6.6f); l(10.6f, 12f); l(18.4f, 17.4f); close() }
                rrect(5.7f, 6.1f, 8.1f, 17.9f, 1.2f, true)
            }
            "eq" -> {
                line(6f, 4f, 6f, 20f); line(12f, 4f, 12f, 20f); line(18f, 4f, 18f, 20f)
                circle(6f, 9f, 2.2f, true); circle(12f, 15f, 2.2f, true); circle(18f, 7f, 2.2f, true)
            }
            "map" -> {
                path {
                    m(12f, 21f); c(12f, 21f, 5f, 15.5f, 5f, 10f)
                    c(5f, 6f, 8f, 3.5f, 12f, 3.5f); c(16f, 3.5f, 19f, 6f, 19f, 10f)
                    c(19f, 15.5f, 12f, 21f, 12f, 21f)
                }
                circle(12f, 10f, 2.6f)
            }
            "car" -> {
                path {
                    m(4f, 16f); l(5.5f, 10.5f); c(6f, 8.5f, 7.5f, 7f, 10f, 7f)
                    l(14f, 7f); c(16.5f, 7f, 18f, 8.5f, 18.5f, 10.5f); l(20f, 16f)
                    l(20f, 18.5f); l(17.5f, 18.5f); m(4f, 16f); l(4f, 18.5f); l(6.5f, 18.5f)
                    m(6.5f, 16f); l(17.5f, 16f)
                }
                circle(7.5f, 18.5f, 1.8f); circle(16.5f, 18.5f, 1.8f)
            }
            // Android Auto: rounded screen + play triangle (original glyph)
            "androidauto" -> {
                rrect(3f, 5f, 21f, 17f, 3.5f)
                path(filledC = true) { m(10.5f, 8.5f); l(16f, 11f); l(10.5f, 13.5f); close() }
                line(8f, 20.5f, 16f, 20.5f)
            }
            // CarPlay: car silhouette + play (original glyph)
            "carplay" -> {
                path {
                    m(3.5f, 15f); l(5f, 9.5f); c(5.5f, 7.5f, 7f, 6f, 9.5f, 6f)
                    l(14.5f, 6f); c(17f, 6f, 18.5f, 7.5f, 19f, 9.5f); l(20.5f, 15f)
                    l(20.5f, 17.5f); l(18f, 17.5f); m(3.5f, 15f); l(3.5f, 17.5f); l(6f, 17.5f)
                }
                circle(7f, 17.8f, 1.7f); circle(17f, 17.8f, 1.7f)
                path(filledC = true) { m(10.8f, 9.8f); l(14.2f, 11.8f); l(10.8f, 13.8f); close() }
            }
            "bluetooth" -> path {
                m(7f, 8f); l(17f, 16f); l(12f, 20.5f); l(12f, 3.5f); l(17f, 8f); l(7f, 16f)
            }
            "phone" -> {
                rrect(7f, 3f, 17f, 21f, 2.5f); line(10.5f, 18f, 13.5f, 18f)
            }
            "heart" -> path(filledC = filled) {
                m(12f, 20f); c(6f, 16f, 3.5f, 13f, 3.5f, 9.8f)
                c(3.5f, 6.8f, 5.8f, 5f, 8.2f, 5f); c(10f, 5f, 11.4f, 6f, 12f, 7.2f)
                c(12.6f, 6f, 14f, 5f, 15.8f, 5f); c(18.2f, 5f, 20.5f, 6.8f, 20.5f, 9.8f)
                c(20.5f, 13f, 18f, 16f, 12f, 20f)
            }
            "search" -> { circle(10.5f, 10.5f, 6.5f); line(15.5f, 15.5f, 20.5f, 20.5f) }
            "shuffle" -> {
                path { m(4f, 7f); c(9f, 7f, 15f, 17f, 20f, 17f) }
                path { m(4f, 17f); c(7f, 17f, 9f, 14.5f, 11f, 12f) }
                path { m(13.5f, 9.5f); c(15.5f, 7.8f, 17.5f, 7f, 20f, 7f) }
                path { m(17f, 4.5f); l(20.5f, 7f); l(17f, 9.5f) }
                path { m(17f, 14.5f); l(20.5f, 17f); l(17f, 19.5f) }
            }
            "repeat" -> {
                path { m(17f, 4f); l(20.5f, 7.5f); l(17f, 11f) }
                path { m(20.5f, 7.5f); l(8f, 7.5f); c(5f, 7.5f, 4f, 9.5f, 4f, 12f); l(4f, 14f) }
                path { m(7f, 20f); l(3.5f, 16.5f); l(7f, 13f) }
                path { m(3.5f, 16.5f); l(16f, 16.5f); c(19f, 16.5f, 20f, 14.5f, 20f, 12f); l(20f, 10f) }
            }
            "queue" -> {
                line(4f, 6f, 20f, 6f); line(4f, 12f, 20f, 12f); line(4f, 18f, 13f, 18f)
                path(filledC = true) { m(16f, 15.5f); l(20.5f, 18f); l(16f, 20.5f); close() }
            }
            "clock" -> {
                circle(12f, 12f, 8.5f); line(12f, 7.5f, 12f, 12f); line(12f, 12f, 15.5f, 14f)
            }
            "folder" -> {
                path {
                    m(3.5f, 18.5f); l(3.5f, 7f); c(3.5f, 5.9f, 4.4f, 5f, 5.5f, 5f)
                    l(9.5f, 5f); l(11.5f, 7.8f); l(18.5f, 7.8f)
                    c(19.6f, 7.8f, 20.5f, 8.7f, 20.5f, 9.8f); l(20.5f, 18.5f)
                    c(20.5f, 19.6f, 19.6f, 20.5f, 18.5f, 20.5f)
                    l(5.5f, 20.5f); c(4.4f, 20.5f, 3.5f, 19.6f, 3.5f, 18.5f); close()
                }
                line(3.5f, 11f, 20.5f, 11f)
            }
            "camera" -> {
                rrect(3.5f, 7f, 20.5f, 19f, 2.5f); circle(12f, 13f, 3.6f)
                path { m(8.5f, 7f); l(10f, 4.5f); l(14f, 4.5f); l(15.5f, 7f) }
            }
            "check" -> path { m(4.5f, 12.5f); l(9.5f, 17.5f); l(19.5f, 6.5f) }
            "info" -> {
                circle(12f, 12f, 8.5f)
                circle(12f, 8f, 1.3f, true)
                line(12f, 11.5f, 12f, 16.5f)
            }
            "trash" -> {
                line(4.5f, 6.5f, 19.5f, 6.5f)
                path { m(9.5f, 6.5f); l(10f, 4f); l(14f, 4f); l(14.5f, 6.5f) }
                path { m(6.5f, 6.5f); l(7.5f, 19.5f); l(16.5f, 19.5f); l(17.5f, 6.5f) }
                line(10f, 10f, 10.4f, 16f); line(14f, 10f, 13.6f, 16f)
            }
            "chevron" -> path { m(9f, 5f); l(16f, 12f); l(9f, 19f) }
            else -> circle(12f, 12f, 7f)
        }
    }
}
