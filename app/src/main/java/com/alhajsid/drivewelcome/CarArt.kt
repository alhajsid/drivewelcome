package com.alhajsid.drivewelcome

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Original premium side-profile car illustrations drawn in code — six body
 * styles with realistic proportions (defined hood/trunk, compact glasshouse
 * with pillars, wheel-arch wells, split-spoke alloys), live colour.
 * No brand artwork, no copied assets. Also renders the user's own car photo
 * (rounded, floor-faded) when they upload one.
 */
class CarView(ctx: Context) : View(ctx) {
    var bodyStyle: String = "sedan"
        set(v) { field = v; invalidate() }
    var carColor: Int = 0xFFC0C6CE.toInt()
        set(v) { field = v; invalidate() }
    var photo: Bitmap? = null
        set(v) { field = v; invalidate() }
    var darkBg: Boolean = true
        set(v) { field = v; invalidate() }
    var accent: Int = 0xFF22D3EE.toInt()
        set(v) { field = v; invalidate() }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    companion object {
        val STYLES = listOf(
            "sedan" to "Sedan",
            "hatch" to "Hatchback",
            "suv" to "SUV",
            "coupe" to "Coupe",
            "pickup" to "Pickup",
            "wagon" to "Wagon",
        )
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        val photoBmp = photo
        if (photoBmp != null) {
            drawPhoto(canvas, photoBmp, w, h)
            return
        }
        val scale = min(w / 1000f, h / 400f)
        val ox = (w - 1000f * scale) / 2f
        val oy = (h - 400f * scale) / 2f
        canvas.save()
        canvas.translate(ox, oy)
        canvas.scale(scale, scale)
        drawCar(canvas)
        canvas.restore()
    }

    private fun drawPhoto(canvas: Canvas, bmp: Bitmap, w: Float, h: Float) {
        p.shader = RadialGradient(w / 2, h * 0.92f, w * 0.42f,
            Themes.withAlpha(0xFF000000.toInt(), if (darkBg) 150 else 70),
            Themes.withAlpha(0xFF000000.toInt(), 0), Shader.TileMode.CLAMP)
        canvas.drawOval(RectF(w * 0.08f, h * 0.78f, w * 0.92f, h * 1.02f), p)
        p.shader = null
        val dst = RectF(w * 0.02f, h * 0.04f, w * 0.98f, h * 0.94f)
        val srcRatio = bmp.width.toFloat() / bmp.height
        val dstRatio = dst.width() / dst.height()
        val src = if (srcRatio > dstRatio) {
            val sw = (bmp.height * dstRatio).toInt()
            Rect((bmp.width - sw) / 2, 0, (bmp.width + sw) / 2, bmp.height)
        } else {
            val sh = (bmp.width / dstRatio).toInt()
            Rect(0, (bmp.height - sh) / 2, bmp.width, (bmp.height + sh) / 2)
        }
        canvas.save()
        val clip = Path().apply { addRoundRect(dst, h * 0.06f, h * 0.06f, Path.Direction.CW) }
        canvas.clipPath(clip)
        p.isFilterBitmap = true
        canvas.drawBitmap(bmp, src, dst, p)
        p.shader = LinearGradient(0f, dst.bottom - h * 0.28f, 0f, dst.bottom,
            Themes.withAlpha(0xFF000000.toInt(), 0),
            Themes.withAlpha(0xFF000000.toInt(), if (darkBg) 160 else 60), Shader.TileMode.CLAMP)
        canvas.drawRect(dst, p)
        p.shader = null
        canvas.restore()
        p.color = Themes.withAlpha(accent, 180)
        p.style = Paint.Style.FILL
        canvas.drawRoundRect(RectF(w * 0.18f, h * 0.955f, w * 0.82f, h * 0.97f), h * 0.01f, h * 0.01f, p)
    }

    // ---- geometry (design space 1000x400, ground y=352, front = left) ----

    private data class Spec(
        val body: Path,
        val glass: Path,
        val frontWheelX: Float,
        val rearWheelX: Float,
        val wheelR: Float,
        val beltY: Float,
        val sillY: Float,
        val doorLines: List<Float>,
        val handles: List<Float>,
        val pillarXs: List<Float>,
        val mirrorX: Float,
        val roofRail: Boolean = false,
        val cladding: Boolean = false,
        val bed: Boolean = false,
    )

    /** Append sill + wheel-arch cutouts to a top-profile path, then close. */
    private fun finishBody(top: Path, fx: Float, rx: Float, archR: Float, sillY: Float): Path {
        top.lineTo(rx + archR, sillY)
        top.arcTo(RectF(rx - archR, sillY - archR, rx + archR, sillY + archR), 0f, -180f, false)
        top.lineTo(fx + archR, sillY)
        top.arcTo(RectF(fx - archR, sillY - archR, fx + archR, sillY + archR), 0f, -180f, false)
        top.lineTo(88f, sillY + 2f)
        top.close()
        return top
    }

    private fun spec(style: String): Spec = when (style) {
        "hatch" -> Spec(
            body = finishBody(Path().apply {
                moveTo(62f, 292f)
                cubicTo(50f, 266f, 58f, 244f, 96f, 232f)
                cubicTo(170f, 218f, 268f, 210f, 348f, 202f)
                cubicTo(392f, 160f, 428f, 128f, 482f, 116f)
                cubicTo(560f, 100f, 660f, 102f, 726f, 120f)
                cubicTo(800f, 142f, 862f, 182f, 900f, 222f)
                cubicTo(922f, 250f, 920f, 288f, 894f, 296f)
            }, 220f, 786f, 63f, 296f),
            glass = Path().apply {
                moveTo(378f, 196f)
                cubicTo(414f, 156f, 448f, 132f, 492f, 124f)
                cubicTo(565f, 110f, 652f, 112f, 712f, 128f)
                cubicTo(776f, 148f, 828f, 174f, 852f, 196f)
                close()
            },
            frontWheelX = 220f, rearWheelX = 786f, wheelR = 50f, beltY = 204f, sillY = 296f,
            doorLines = listOf(374f, 552f, 722f), handles = listOf(494f, 664f),
            pillarXs = listOf(552f), mirrorX = 390f,
        )
        "suv" -> Spec(
            body = finishBody(Path().apply {
                moveTo(66f, 288f)
                cubicTo(54f, 256f, 62f, 230f, 104f, 218f)
                cubicTo(180f, 206f, 272f, 198f, 344f, 190f)
                cubicTo(382f, 140f, 416f, 108f, 478f, 98f)
                cubicTo(600f, 86f, 742f, 88f, 826f, 106f)
                cubicTo(882f, 118f, 914f, 146f, 926f, 196f)
                cubicTo(932f, 240f, 928f, 284f, 902f, 292f)
            }, 222f, 784f, 69f, 292f),
            glass = Path().apply {
                moveTo(374f, 184f)
                cubicTo(404f, 138f, 434f, 114f, 486f, 106f)
                cubicTo(600f, 96f, 722f, 98f, 798f, 114f)
                cubicTo(842f, 124f, 868f, 150f, 876f, 184f)
                close()
            },
            frontWheelX = 222f, rearWheelX = 784f, wheelR = 56f, beltY = 192f, sillY = 292f,
            doorLines = listOf(378f, 562f, 738f), handles = listOf(504f, 680f),
            pillarXs = listOf(562f, 728f), mirrorX = 390f,
            roofRail = true, cladding = true,
        )
        "coupe" -> Spec(
            body = finishBody(Path().apply {
                moveTo(56f, 294f)
                cubicTo(44f, 272f, 54f, 250f, 94f, 240f)
                cubicTo(190f, 226f, 310f, 216f, 404f, 206f)
                cubicTo(462f, 166f, 508f, 140f, 566f, 132f)
                cubicTo(640f, 124f, 716f, 140f, 784f, 172f)
                cubicTo(856f, 198f, 922f, 216f, 944f, 242f)
                cubicTo(954f, 266f, 946f, 290f, 920f, 297f)
            }, 222f, 792f, 63f, 297f),
            glass = Path().apply {
                moveTo(432f, 198f)
                cubicTo(478f, 164f, 518f, 146f, 570f, 142f)
                cubicTo(636f, 138f, 700f, 152f, 756f, 180f)
                cubicTo(776f, 190f, 792f, 196f, 800f, 198f)
                close()
            },
            frontWheelX = 222f, rearWheelX = 792f, wheelR = 50f, beltY = 208f, sillY = 297f,
            doorLines = listOf(420f, 748f), handles = listOf(688f),
            pillarXs = listOf(612f), mirrorX = 434f,
        )
        "pickup" -> Spec(
            body = finishBody(Path().apply {
                moveTo(64f, 290f)
                cubicTo(52f, 260f, 62f, 236f, 104f, 226f)
                cubicTo(182f, 214f, 272f, 206f, 340f, 196f)
                cubicTo(376f, 148f, 408f, 116f, 468f, 106f)
                cubicTo(532f, 98f, 588f, 106f, 614f, 132f)
                cubicTo(630f, 152f, 636f, 178f, 638f, 204f)
                lineTo(908f, 204f)
                cubicTo(932f, 206f, 942f, 224f, 940f, 258f)
                cubicTo(938f, 284f, 926f, 294f, 900f, 296f)
            }, 222f, 798f, 67f, 296f),
            glass = Path().apply {
                moveTo(368f, 190f)
                cubicTo(396f, 146f, 424f, 120f, 472f, 114f)
                cubicTo(528f, 108f, 572f, 116f, 594f, 138f)
                cubicTo(606f, 154f, 612f, 172f, 614f, 190f)
                close()
            },
            frontWheelX = 222f, rearWheelX = 798f, wheelR = 54f, beltY = 198f, sillY = 296f,
            doorLines = listOf(366f, 540f, 622f), handles = listOf(482f, 564f),
            pillarXs = listOf(540f), mirrorX = 380f,
            cladding = true, bed = true,
        )
        "wagon" -> Spec(
            body = finishBody(Path().apply {
                moveTo(58f, 292f)
                cubicTo(46f, 270f, 52f, 248f, 86f, 237f)
                cubicTo(150f, 222f, 256f, 212f, 352f, 204f)
                cubicTo(398f, 164f, 434f, 132f, 488f, 120f)
                cubicTo(600f, 104f, 738f, 106f, 824f, 128f)
                cubicTo(884f, 144f, 922f, 180f, 934f, 228f)
                cubicTo(940f, 260f, 932f, 290f, 904f, 296f)
            }, 218f, 788f, 63f, 296f),
            glass = Path().apply {
                moveTo(382f, 198f)
                cubicTo(416f, 158f, 450f, 134f, 494f, 128f)
                cubicTo(602f, 114f, 726f, 116f, 806f, 136f)
                cubicTo(858f, 150f, 892f, 176f, 902f, 198f)
                close()
            },
            frontWheelX = 218f, rearWheelX = 788f, wheelR = 50f, beltY = 206f, sillY = 296f,
            doorLines = listOf(372f, 548f, 724f), handles = listOf(490f, 666f),
            pillarXs = listOf(548f, 728f), mirrorX = 388f,
            roofRail = true,
        )
        else -> Spec( // sedan
            body = finishBody(Path().apply {
                moveTo(58f, 292f)
                cubicTo(46f, 272f, 50f, 250f, 82f, 238f)
                cubicTo(140f, 222f, 250f, 212f, 352f, 204f)
                cubicTo(400f, 168f, 432f, 138f, 478f, 126f)
                cubicTo(540f, 112f, 612f, 112f, 668f, 126f)
                cubicTo(730f, 142f, 786f, 176f, 838f, 196f)
                cubicTo(892f, 204f, 934f, 214f, 948f, 238f)
                cubicTo(956f, 262f, 950f, 288f, 926f, 296f)
            }, 218f, 788f, 63f, 296f),
            glass = Path().apply {
                moveTo(382f, 198f)
                cubicTo(418f, 162f, 448f, 140f, 486f, 132f)
                cubicTo(545f, 122f, 608f, 124f, 656f, 136f)
                cubicTo(706f, 150f, 752f, 176f, 786f, 198f)
                close()
            },
            frontWheelX = 218f, rearWheelX = 788f, wheelR = 50f, beltY = 206f, sillY = 296f,
            doorLines = listOf(372f, 548f, 724f), handles = listOf(490f, 666f),
            pillarXs = listOf(548f), mirrorX = 388f,
        )
    }

    private fun strokePath(canvas: Canvas, path: Path, color: Int, width: Float) {
        p.style = Paint.Style.STROKE
        p.strokeWidth = width
        p.strokeCap = Paint.Cap.ROUND
        p.color = color
        p.shader = null
        canvas.drawPath(path, p)
        p.style = Paint.Style.FILL
        p.alpha = 255
    }

    private fun poly(canvas: Canvas, pts: List<Pair<Float, Float>>, color: Int) {
        val path = Path()
        pts.forEachIndexed { i, pt -> if (i == 0) path.moveTo(pt.first, pt.second) else path.lineTo(pt.first, pt.second) }
        path.close()
        p.style = Paint.Style.FILL
        p.shader = null
        p.color = color
        canvas.drawPath(path, p)
        p.alpha = 255
    }

    private fun drawCar(canvas: Canvas) {
        val s = spec(bodyStyle)
        val groundY = 352f
        val wheelCy = groundY - s.wheelR
        val archR = s.wheelR + 13f
        val belt = s.beltY

        // Floor shadow + subtle accent underglow + reflection hint
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(500f, groundY, 470f,
            Themes.withAlpha(0xFF000000.toInt(), if (darkBg) 175 else 85),
            Themes.withAlpha(0xFF000000.toInt(), 0), Shader.TileMode.CLAMP)
        canvas.drawOval(RectF(50f, groundY - 20f, 960f, groundY + 30f), p)
        p.shader = RadialGradient(500f, groundY + 4f, 420f,
            Themes.withAlpha(accent, if (darkBg) 62 else 28),
            Themes.withAlpha(accent, 0), Shader.TileMode.CLAMP)
        canvas.drawOval(RectF(140f, groundY - 10f, 880f, groundY + 22f), p)
        p.shader = null

        // Body paint: light top -> base -> dark lower (metallic falloff)
        p.shader = LinearGradient(0f, 92f, 0f, 305f,
            intArrayOf(
                Themes.shade(carColor, 0.34f),
                Themes.shade(carColor, 0.06f),
                carColor,
                Themes.shade(carColor, -0.38f),
            ),
            floatArrayOf(0f, 0.38f, 0.58f, 1f), Shader.TileMode.CLAMP)
        canvas.drawPath(s.body, p)
        p.shader = null

        // Sculpted shading clipped to body: shoulder light, door concavity, lower shade
        canvas.save()
        canvas.clipPath(s.body)
        p.shader = LinearGradient(60f, 0f, 950f, 0f,
            intArrayOf(
                Themes.withAlpha(0xFFFFFFFF.toInt(), 0),
                Themes.withAlpha(0xFFFFFFFF.toInt(), 42),
                Themes.withAlpha(0xFFFFFFFF.toInt(), 0),
            ),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRect(RectF(40f, belt + 6f, 960f, belt + 34f), p)
        p.shader = LinearGradient(0f, belt + 44f, 0f, 302f,
            Themes.withAlpha(0xFF000000.toInt(), 0),
            Themes.withAlpha(0xFF000000.toInt(), 72), Shader.TileMode.CLAMP)
        canvas.drawRect(RectF(40f, belt + 44f, 960f, 304f), p)
        p.shader = null
        // Character crease
        strokePath(canvas, Path().apply {
            moveTo(112f, belt + 30f)
            cubicTo(380f, belt + 18f, 660f, belt + 20f, 905f, belt + 36f)
        }, Themes.withAlpha(0xFFFFFFFF.toInt(), 78), 3f)
        strokePath(canvas, Path().apply {
            moveTo(120f, belt + 68f)
            cubicTo(400f, belt + 58f, 660f, belt + 60f, 890f, belt + 72f)
        }, Themes.withAlpha(0xFF000000.toInt(), 34), 7f)
        canvas.restore()

        // Wheel-arch wells + lip highlight
        for (wx in listOf(s.frontWheelX, s.rearWheelX)) {
            p.color = if (darkBg) 0xFF04060A.toInt() else 0xFF10161F.toInt()
            p.style = Paint.Style.FILL
            canvas.drawCircle(wx, s.sillY, archR, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 3f
            p.color = Themes.withAlpha(Themes.shade(carColor, 0.55f), 165)
            canvas.drawArc(
                RectF(wx - archR - 1f, s.sillY - archR - 1f, wx + archR + 1f, s.sillY + archR + 1f),
                182f, 176f, false, p,
            )
            p.style = Paint.Style.FILL
            p.alpha = 255
        }

        // Glasshouse
        p.shader = LinearGradient(0f, 96f, 0f, belt,
            intArrayOf(0xFF4A6680.toInt(), 0xFF16283C.toInt(), 0xFF0B1826.toInt()),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        canvas.drawPath(s.glass, p)
        p.shader = null
        canvas.save()
        canvas.clipPath(s.glass)
        // Pillars in body colour
        p.color = Themes.shade(carColor, -0.10f)
        for (px in s.pillarXs) {
            canvas.drawRect(RectF(px - 7f, 84f, px + 9f, belt), p)
        }
        // Reflection streaks
        poly(canvas, listOf(470f to belt, 590f to 92f, 648f to 92f, 542f to belt),
            Themes.withAlpha(0xFFFFFFFF.toInt(), 36))
        poly(canvas, listOf(682f to belt, 782f to 98f, 812f to 98f, 722f to belt),
            Themes.withAlpha(0xFFFFFFFF.toInt(), 20))
        canvas.restore()
        // Chrome window surround
        strokePath(canvas, s.glass, Themes.withAlpha(0xFFE2E8F0.toInt(), if (darkBg) 120 else 170), 2.2f)

        // Roof rail
        if (s.roofRail) {
            strokePath(canvas, Path().apply {
                moveTo(505f, 104f)
                cubicTo(625f, 94f, 750f, 98f, 824f, 118f)
            }, Themes.withAlpha(0xFFCBD5E1.toInt(), 175), 4f)
        }

        // Hood + trunk shut lines
        strokePath(canvas, Path().apply {
            moveTo(122f, belt + 18f)
            cubicTo(240f, belt + 10f, 330f, belt + 2f, 366f, belt - 2f)
        }, Themes.withAlpha(0xFF000000.toInt(), 58), 2f)
        if (bodyStyle == "sedan") {
            strokePath(canvas, Path().apply {
                moveTo(802f, belt - 2f)
                cubicTo(862f, belt + 4f, 918f, belt + 14f, 940f, belt + 26f)
            }, Themes.withAlpha(0xFF000000.toInt(), 58), 2f)
        }

        // Door shut lines + handles
        for (dx in s.doorLines) {
            strokePath(canvas, Path().apply {
                moveTo(dx, belt + 4f); lineTo(dx + 4f, s.sillY - 6f)
            }, Themes.withAlpha(0xFF000000.toInt(), 84), 2.4f)
        }
        p.color = Themes.withAlpha(0xFF000000.toInt(), 125)
        for (hx in s.handles) {
            canvas.drawRoundRect(RectF(hx, belt + 18f, hx + 40f, belt + 26f), 4f, 4f, p)
        }
        p.alpha = 255

        // Side skirt / cladding
        p.color = Themes.withAlpha(0xFF070C13.toInt(), if (s.cladding) 165 else 105)
        canvas.drawRoundRect(
            RectF(s.frontWheelX + archR + 8f, s.sillY - 11f, s.rearWheelX - archR - 8f, s.sillY + 3f),
            6f, 6f, p,
        )
        p.alpha = 255

        // Pickup bed panel
        if (s.bed) {
            strokePath(canvas, Path().apply { moveTo(638f, 204f); lineTo(638f, 292f) },
                Themes.withAlpha(0xFF000000.toInt(), 92), 3f)
            strokePath(canvas, Path().apply { moveTo(652f, 224f); lineTo(926f, 224f) },
                Themes.withAlpha(0xFFFFFFFF.toInt(), 72), 3f)
        }

        // Headlight: smoked swept lens integrated into nose + DRL strip
        val head = listOf(
            60f to belt + 40f, 112f to belt + 25f, 198f to belt + 22f,
            172f to belt + 38f, 92f to belt + 46f, 62f to belt + 46f,
        )
        val headPath = Path().apply {
            head.forEachIndexed { i, pt -> if (i == 0) moveTo(pt.first, pt.second) else lineTo(pt.first, pt.second) }
            close()
        }
        p.shader = LinearGradient(60f, belt + 20f, 200f, belt + 48f,
            intArrayOf(0xFFDCEEF8.toInt(), 0xFF7FA8C4.toInt(), 0xFF2C4A61.toInt()),
            null, Shader.TileMode.CLAMP)
        p.style = Paint.Style.FILL
        canvas.drawPath(headPath, p)
        p.shader = null
        strokePath(canvas, Path().apply {
            moveTo(74f, belt + 40f); lineTo(146f, belt + 29f); lineTo(192f, belt + 29f)
        }, accent, 4f)
        // Projector dots
        p.color = Themes.withAlpha(0xFFFFFFFF.toInt(), 215)
        canvas.drawCircle(104f, belt + 37f, 5f, p)
        canvas.drawCircle(138f, belt + 34f, 4f, p)
        p.alpha = 255

        // Front intake with slats
        p.color = Themes.withAlpha(0xFF08101A.toInt(), 225)
        canvas.drawRoundRect(RectF(54f, 262f, 134f, 285f), 8f, 8f, p)
        p.alpha = 255
        for (i in 0..2) {
            strokePath(canvas, Path().apply {
                moveTo(63f, 268f + i * 6f); lineTo(125f, 268f + i * 6f)
            }, Themes.withAlpha(0xFF94A9BC.toInt(), 130), 2f)
        }

        // Taillight: swept red lens + light strip
        val tail = if (bodyStyle == "sedan" || bodyStyle == "coupe") listOf(
            938f to belt + 22f, 884f to belt + 14f, 830f to belt + 18f,
            858f to belt + 34f, 924f to belt + 38f,
        ) else listOf(
            924f to belt + 20f, 882f to belt + 13f, 842f to belt + 17f,
            868f to belt + 33f, 918f to belt + 37f,
        )
        p.shader = LinearGradient(830f, 0f, 945f, 0f,
            intArrayOf(0xFF991B1B.toInt(), 0xFFEF4444.toInt()), null, Shader.TileMode.CLAMP)
        val tailPath = Path().apply {
            tail.forEachIndexed { i, pt -> if (i == 0) moveTo(pt.first, pt.second) else lineTo(pt.first, pt.second) }
            close()
        }
        canvas.drawPath(tailPath, p)
        p.shader = null
        strokePath(canvas, Path().apply {
            moveTo(926f, belt + 28f); lineTo(880f, belt + 22f); lineTo(852f, belt + 24f)
        }, Themes.withAlpha(0xFFFECACA.toInt(), 220), 3f)

        // Mirror on stalk at A-pillar base
        val mx = s.mirrorX
        strokePath(canvas, Path().apply {
            moveTo(mx + 14f, belt - 4f); lineTo(mx - 2f, belt - 20f)
        }, Themes.shade(carColor, -0.22f), 7f)
        p.color = Themes.shade(carColor, -0.04f)
        p.style = Paint.Style.FILL
        canvas.drawRoundRect(RectF(mx - 40f, belt - 40f, mx + 8f, belt - 14f), 10f, 10f, p)
        p.color = 0xFF22364A.toInt()
        canvas.drawRoundRect(RectF(mx - 35f, belt - 36f, mx + 3f, belt - 18f), 8f, 8f, p)

        // Fuel flap (not on pickup bed)
        if (!s.bed) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = 2f
            p.color = Themes.withAlpha(0xFF000000.toInt(), 62)
            canvas.drawOval(RectF(s.rearWheelX - 104f, belt + 30f, s.rearWheelX - 80f, belt + 54f), p)
            p.style = Paint.Style.FILL
            p.alpha = 255
        }

        // Exhaust tip tucked under rear bumper
        p.color = 0xFF5A6470.toInt()
        canvas.drawRoundRect(RectF(898f, s.sillY, 934f, s.sillY + 10f), 5f, 5f, p)
        p.color = 0xFF11161C.toInt()
        canvas.drawRoundRect(RectF(922f, s.sillY + 2f, 932f, s.sillY + 8f), 3f, 3f, p)

        // Wheels
        drawWheel(canvas, s.frontWheelX, wheelCy, s.wheelR)
        drawWheel(canvas, s.rearWheelX, wheelCy, s.wheelR)
    }

    private fun drawWheel(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        p.alpha = 255
        p.style = Paint.Style.FILL
        // Tyre with sidewall shading
        p.shader = RadialGradient(cx, cy, r,
            intArrayOf(0xFF23282F.toInt(), 0xFF0A0C0F.toInt()),
            floatArrayOf(0.68f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, r, p)
        p.shader = null
        p.style = Paint.Style.STROKE
        p.strokeWidth = 3f
        p.color = Themes.withAlpha(0xFF8A95A3.toInt(), 120)
        canvas.drawCircle(cx, cy, r * 0.92f, p)
        p.style = Paint.Style.FILL
        p.alpha = 255
        // Brake disc
        p.color = 0xFF343A42.toInt()
        canvas.drawCircle(cx, cy, r * 0.55f, p)
        // Rim lip
        p.style = Paint.Style.STROKE
        p.strokeWidth = 5f
        p.color = 0xFFD2DAE4.toInt()
        canvas.drawCircle(cx, cy, r * 0.66f, p)
        // Five split spokes (10) with metallic gradient feel
        p.strokeCap = Paint.Cap.ROUND
        p.strokeWidth = r * 0.13f
        p.color = 0xFFCBD6E1.toInt()
        for (i in 0 until 5) {
            val base = Math.toRadians((i * 72 - 90).toDouble())
            for (off in listOf(-0.16, 0.16)) {
                val a = base + off
                canvas.drawLine(
                    cx + (r * 0.14f * cos(a)).toFloat(), cy + (r * 0.14f * sin(a)).toFloat(),
                    cx + (r * 0.64f * cos(a)).toFloat(), cy + (r * 0.64f * sin(a)).toFloat(), p,
                )
            }
        }
        p.style = Paint.Style.FILL
        // Hub + lug nuts + accent centre
        p.color = 0xFFE1E7EE.toInt()
        canvas.drawCircle(cx, cy, r * 0.17f, p)
        p.color = 0xFF505A66.toInt()
        for (i in 0 until 5) {
            val a = Math.toRadians((i * 72 - 90).toDouble())
            canvas.drawCircle(
                cx + (r * 0.10f * cos(a)).toFloat(),
                cy + (r * 0.10f * sin(a)).toFloat(), 3f, p,
            )
        }
        p.color = accent
        canvas.drawCircle(cx, cy, 4f, p)
        p.alpha = 255
    }
}

/** Startup emblems drawn in code (generic, no brand marks) + initials/photo. */
class LogoView(ctx: Context) : View(ctx) {
    var style: String = "ring"
        set(v) { field = v; invalidate() }
    var initials: String = "DW"
        set(v) { field = v; invalidate() }
    var accent: Int = 0xFF22D3EE.toInt()
        set(v) { field = v; invalidate() }
    var photo: Bitmap? = null
        set(v) { field = v; invalidate() }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    companion object {
        val STYLES = listOf(
            "ring" to "Ring", "wing" to "Wing", "bolt" to "Bolt",
            "shield" to "Shield", "initials" to "Initials", "photo" to "My logo", "none" to "None",
        )
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val cx = w / 2; val cy = h / 2
        val r = min(w, h) / 2 * 0.92f
        when (style) {
            "none" -> return
            "photo" -> {
                val bmp = photo
                if (bmp != null) {
                    canvas.save()
                    val clip = Path().apply { addCircle(cx, cy, r, Path.Direction.CW) }
                    canvas.clipPath(clip)
                    val side = min(bmp.width, bmp.height)
                    val src = Rect((bmp.width - side) / 2, (bmp.height - side) / 2,
                        (bmp.width + side) / 2, (bmp.height + side) / 2)
                    p.isFilterBitmap = true
                    canvas.drawBitmap(bmp, src, RectF(cx - r, cy - r, cx + r, cy + r), p)
                    canvas.restore()
                    ring(canvas, cx, cy, r)
                } else ring(canvas, cx, cy, r)
            }
            "initials" -> {
                p.shader = RadialGradient(cx, cy - r * 0.3f, r * 1.4f,
                    Themes.shade(accent, 0.25f), Themes.shade(accent, -0.35f), Shader.TileMode.CLAMP)
                canvas.drawCircle(cx, cy, r, p)
                p.shader = null
                p.color = 0xFFFFFFFF.toInt()
                p.textAlign = Paint.Align.CENTER
                p.typeface = Ui.FONT_BOLD
                p.textSize = r * (if (initials.length > 2) 0.62f else 0.82f)
                val fm = p.fontMetrics
                canvas.drawText(initials.uppercase().take(3), cx, cy - (fm.ascent + fm.descent) / 2, p)
            }
            "wing" -> {
                ring(canvas, cx, cy, r)
                p.color = accent
                for (side in listOf(-1f, 1f)) {
                    for (i in 0..2) {
                        val y = cy - r * 0.28f + i * r * 0.30f
                        val len = r * (0.78f - i * 0.16f)
                        val path = Path().apply {
                            moveTo(cx + side * r * 0.10f, y)
                            cubicTo(cx + side * len * 0.6f, y - r * 0.16f,
                                cx + side * len, y - r * 0.10f, cx + side * len, y + r * 0.02f)
                            cubicTo(cx + side * len * 0.6f, y + r * 0.10f,
                                cx + side * r * 0.10f, y + r * 0.14f, cx + side * r * 0.10f, y)
                            close()
                        }
                        canvas.drawPath(path, p)
                    }
                }
                p.color = 0xFFFFFFFF.toInt()
                canvas.drawCircle(cx, cy, r * 0.13f, p)
            }
            "bolt" -> {
                ring(canvas, cx, cy, r)
                p.shader = LinearGradient(cx, cy - r, cx, cy + r,
                    Themes.shade(accent, 0.35f), Themes.shade(accent, -0.2f), Shader.TileMode.CLAMP)
                val bolt = Path().apply {
                    moveTo(cx + r * 0.22f, cy - r * 0.72f)
                    lineTo(cx - r * 0.34f, cy + r * 0.14f)
                    lineTo(cx - r * 0.02f, cy + r * 0.14f)
                    lineTo(cx - r * 0.22f, cy + r * 0.72f)
                    lineTo(cx + r * 0.38f, cy - r * 0.16f)
                    lineTo(cx + r * 0.04f, cy - r * 0.16f)
                    close()
                }
                canvas.drawPath(bolt, p)
                p.shader = null
            }
            "shield" -> {
                p.shader = LinearGradient(cx, cy - r, cx, cy + r,
                    Themes.shade(accent, 0.2f), Themes.shade(accent, -0.4f), Shader.TileMode.CLAMP)
                val shield = Path().apply {
                    moveTo(cx, cy - r * 0.92f)
                    cubicTo(cx + r * 0.55f, cy - r * 0.72f, cx + r * 0.78f, cy - r * 0.66f, cx + r * 0.78f, cy - r * 0.30f)
                    cubicTo(cx + r * 0.78f, cy + r * 0.35f, cx + r * 0.45f, cy + r * 0.78f, cx, cy + r * 0.95f)
                    cubicTo(cx - r * 0.45f, cy + r * 0.78f, cx - r * 0.78f, cy + r * 0.35f, cx - r * 0.78f, cy - r * 0.30f)
                    cubicTo(cx - r * 0.78f, cy - r * 0.66f, cx - r * 0.55f, cy - r * 0.72f, cx, cy - r * 0.92f)
                    close()
                }
                canvas.drawPath(shield, p)
                p.shader = null
                p.color = 0xFFFFFFFF.toInt()
                p.textAlign = Paint.Align.CENTER
                p.typeface = Ui.FONT_BOLD
                p.textSize = r * 0.72f
                val fm = p.fontMetrics
                canvas.drawText(initials.uppercase().take(2), cx, cy - (fm.ascent + fm.descent) / 2, p)
            }
            else -> { // ring
                ring(canvas, cx, cy, r)
                p.style = Paint.Style.STROKE
                p.strokeWidth = r * 0.07f
                p.color = Themes.withAlpha(accent, 140)
                canvas.drawCircle(cx, cy, r * 0.72f, p)
                p.style = Paint.Style.FILL
                p.color = 0xFFFFFFFF.toInt()
                p.textAlign = Paint.Align.CENTER
                p.typeface = Ui.FONT_BOLD
                p.textSize = r * 0.66f
                val fm = p.fontMetrics
                canvas.drawText(initials.uppercase().take(2), cx, cy - (fm.ascent + fm.descent) / 2, p)
            }
        }
    }

    private fun ring(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        p.style = Paint.Style.STROKE
        p.strokeWidth = r * 0.09f
        p.shader = LinearGradient(cx - r, cy - r, cx + r, cy + r,
            Themes.shade(accent, 0.45f), Themes.shade(accent, -0.3f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, r * 0.94f, p)
        p.shader = null
        p.style = Paint.Style.FILL
    }
}
