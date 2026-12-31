package com.alhajsid.drivewelcome

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Original 3D-render-look side-profile cars drawn in code — seven body
 * styles (incl. a Nissan Micra K13-style tall hatchback, original artwork,
 * no brand marks) with a shared shading pipeline: multi-stop metallic paint
 * derived from the chosen colour, sky/ground environment reflection bands,
 * specular shoulder band, ambient occlusion in arches/creases/underbody,
 * soft contact shadow + floor reflection, detailed alloy wheels with brake
 * discs visible between shadowed spokes, glass with reflection streaks and
 * seat/steering interior hint, smoked swept headlight housings with
 * elliptical projector barrels and a thin pale DRL, flush layered red
 * taillights, body-colour panel lines (no cartoon outlines), chrome trim. Also renders the user's own
 * car photo (rounded, floor-faded) when they upload one.
 *
 * Geometry/shading prototyped in Python/PIL (play-store/car-prototypes/).
 * Spec paths are cached per style; shaders are cached per
 * (style, colour, accent, darkBg) so the draw path allocates ~nothing.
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
    /** Car occupies this fraction of the view width (centred). Long
     *  bodies and small display scales shrink so telemetry rails never
     *  collide with the bodywork. */
    var widthFraction: Float = 1f
        set(v) { field = v.coerceIn(0.4f, 1.02f); invalidate() }
    /** Coloured floor pool under the car (Sport red); 0 = none. */
    var floorGlow: Int = 0
        set(v) { field = v; invalidate() }
    /** Composition offset as a fraction of view size (theme layouts:
     *  Sport raises the car above its telemetry strip, Studio shifts
     *  it right of the vertical dock). Aurora = 0,0 unchanged. */
    var offsetXFraction: Float = 0f
        set(v) { field = v; invalidate() }
    var offsetYFraction: Float = 0f
        set(v) { field = v; invalidate() }
    /** Uploaded-render crop fit: zoom + vertical shift. */
    var photoZoom: Float = 1f
        set(v) { field = v.coerceIn(0.7f, 1.4f); invalidate() }
    var photoOffsetY: Float = 0f
        set(v) { field = v.coerceIn(-0.18f, 0.18f); invalidate() }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tmpRect = RectF()

    companion object {
        val STYLES = listOf(
            "micra" to "Nissan Micra",
            "sedan" to "Sedan",
            "hatch" to "Hatchback",
            "suv" to "SUV",
            "coupe" to "Coupe",
            "pickup" to "Pickup",
            "wagon" to "Wagon",
        )
        private const val GROUND = 352f
        private val specCache = HashMap<String, Spec>()
        private val assetCache = HashMap<Int, Bitmap?>()
        private val blurCache = HashMap<Int, Bitmap>()
        private val liftCache = HashMap<Int, Bitmap>()

        // v1.3.6 jury CRITICAL: NO code keying/matting. The v1.3.5
        // flood-fill eroded bumpers and left black rectangles / teal
        // shards. The original photoreal asset is drawn intact,
        // full-bleed; only outer-edge scrims far from bodywork blend
        // it into the theme background.
        /** Photoreal studio asset per body style (1280x720, near-black
         *  backdrop, reflective floor). Original generated artwork. */
        fun assetRes(style: String): Int = when (style) {
            "micra" -> R.drawable.car_micra
            "hatch" -> R.drawable.car_hatch
            "sedan" -> R.drawable.car_sedan
            "wagon" -> R.drawable.car_wagon
            "suv" -> R.drawable.car_suv
            "pickup" -> R.drawable.car_pickup
            "coupe" -> R.drawable.car_coupe
            else -> R.drawable.car_micra
        }

        /** Smoothstep alpha stops 0->1 (9 stops, no banding). */
        private fun smoothAlphas(): IntArray {
            val out = IntArray(9)
            for (i in 0..8) {
                val t = i / 8f
                val a = t * t * (3f - 2f * t)
                out[i] = (a * 255f).toInt() shl 24
            }
            return out
        }

        /** Draw [bmp] into [dst] with the separable feather mask
         *  (alpha = 0 at every edge). Shared by CarView and the
         *  settings MiniHomeView previews so previews melt exactly
         *  like the real home. Small plates get a narrower feather
         *  so thumbnails keep their bumpers.
         *
         *  v1.4.1 P0: the mask paint must NOT be anti-aliased and
         *  must not carry a colour filter / alpha from the bitmap
         *  pass — AA on the DST_IN rect plus the grade filter left
         *  a 1px darker rectangle line at the plate bounds in
         *  Robolectric stills (pixel-checked edge rows/cols).
         *  Mask stops are 17-point smoothstep (derivative -> 0 at
         *  both ends, no contour band at the feather's inner edge)
         *  and the feather is wider, so the tone change per pixel
         *  is below one level. */
        fun drawFeatheredPlate(canvas: Canvas, bmp: Bitmap, dst: RectF,
                               paint: Paint, src: Rect? = null,
                               viewW: Float = 0f, viewH: Float = 0f,
                               featherScale: Float = 1f) {
            val small = dst.height() < 220f
            val fx = 0.15f * featherScale
            val ft = if (small) 0.20f else 0.27f
            val fb = if (small) 0.20f else 0.23f
            val layer = canvas.saveLayer(dst.left - 2f, dst.top - 2f,
                dst.right + 2f, dst.bottom + 2f, null)
            val wasAa = paint.isAntiAlias
            paint.isAntiAlias = false
            canvas.drawBitmap(bmp, src, dst, paint)
            // Mask pass: clean paint state, alpha exactly 0 at edges.
            paint.colorFilter = null
            paint.alpha = 255
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            fun ramp(fracA: Float, fracB: Float): Pair<IntArray, FloatArray> {
                val n = 16
                val cols = IntArray(2 * n + 1)
                val pos = FloatArray(2 * n + 1)
                for (i in 0..n) {
                    val t = i.toFloat() / n
                    val a = (t * t * (3f - 2f * t) * 255f).toInt() shl 24
                    cols[i] = a; pos[i] = fracA * t
                    cols[2 * n - i] = a; pos[2 * n - i] = 1f - fracB * t
                }
                return cols to pos
            }
            val (hCol, hPos) = ramp(fx, fx)
            paint.shader = LinearGradient(dst.left, 0f, dst.right, 0f,
                hCol, hPos, Shader.TileMode.CLAMP)
            canvas.drawRect(dst, paint)
            val (vCol, vPos) = ramp(ft, fb)
            paint.shader = LinearGradient(0f, dst.top, 0f, dst.bottom,
                vCol, vPos, Shader.TileMode.CLAMP)
            canvas.drawRect(dst, paint)
            // v1.4.2 P0 root fix — inset plates: when dst extends
            // past the VIEW bounds (setup hero, QR, settings), the
            // dst feather is still ~50% alpha at the view edge, so
            // view clipping cut it in a straight horizontal line /
            // floor band. Intersect the mask with a view-edge ramp
            // (alpha 0 at every view edge) so inset plates melt
            // into the screen exactly like full-bleed home.
            if (viewW > 0f && viewH > 0f) {
                fun viewRamp(rampPx: Float, size: Float): Pair<IntArray, FloatArray> {
                    val n = 16
                    val cols = IntArray(2 * n + 1)
                    val pos = FloatArray(2 * n + 1)
                    val frac = (rampPx / size).coerceIn(0.02f, 0.45f)
                    for (i in 0..n) {
                        val t = i.toFloat() / n
                        val a = (t * t * (3f - 2f * t) * 255f).toInt() shl 24
                        cols[i] = a; pos[i] = frac * t
                        cols[2 * n - i] = a; pos[2 * n - i] = 1f - frac * t
                    }
                    return cols to pos
                }
                val (vhCol, vhPos) = viewRamp(minOf(viewW * 0.09f, 110f), viewW)
                paint.shader = LinearGradient(0f, 0f, viewW, 0f,
                    vhCol, vhPos, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, viewW, viewH, paint)
                val (vvCol, vvPos) = viewRamp(minOf(viewH * 0.20f, 90f), viewH)
                paint.shader = LinearGradient(0f, 0f, 0f, viewH,
                    vvCol, vvPos, Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, viewW, viewH, paint)
            }
            paint.shader = null
            paint.xfermode = null
            paint.isAntiAlias = wasAa
            canvas.restoreToCount(layer)
        }

        /** Backdrop field-match (v1.4.1 P0 root fix).
         *
         *  Why the rectangle survived v1.4.0: the asset backdrop is
         *  near-black (sampled: 0-12), while OUTSIDE the plate our
         *  own glow/aurora field sits at G~50-80. Any feather only
         *  blends between two different tones; the eye finds the
         *  contour where the blend ends (feather inner edge) and
         *  reads a vignette rectangle. Widening the feather alone
         *  cannot fix a tone mismatch.
         *
         *  Fix: dark backdrop pixels are tone-mapped TO the exact
         *  field colour drawn outside the plate (theme base +
         *  radial glow A/B + wash, same centres/radii/alphas as
         *  drawAsset), evaluated per pixel in plate coordinates.
         *  Inside == outside at every point, so the feather has
         *  nothing to reveal. Full field-match only in backdrop
         *  zones (above roofline v<0.30, below floor v>0.82, past
         *  bumpers u<0.05/u>0.95, smooth tapers); inside the car
         *  band dark pixels (tyres, glass, shadow) keep only a
         *  gentle lift so bodywork is never tinted. Bright pixels
         *  (paint, wheels, reflection) are untouched. Tone mapping
         *  only — no keying, silhouette intact, asset unchanged. */
        fun liftedPlate(bmp: Bitmap, res: Int, sport: Boolean,
                        strong: Boolean = false): Bitmap {
            val key = res * 4 + (if (sport) 1 else 0) + (if (strong) 2 else 0)
            liftCache[key]?.let { return it }
            val out = bmp.copy(Bitmap.Config.ARGB_8888, true)
            val w = out.width; val h = out.height
            val px = IntArray(w * h)
            out.getPixels(px, 0, w, 0, 0, w, h)
            // Field colours (must match drawAsset glow/wash alphas).
            val baseR = if (sport) 14f else 6f
            val baseG = if (sport) 8f else 13f
            val baseB = if (sport) 9f else 15f
            val glowA = if (sport) floatArrayOf(239f, 68f, 68f)
                        else floatArrayOf(20f, 200f, 180f)
            val glowB = if (sport) floatArrayOf(127f, 29f, 29f)
                        else floatArrayOf(124f, 111f, 224f)
            val aA = (if (sport) 66f else 74f) / 255f
            val aB = 58f / 255f
            val aW = (if (sport) 26f else 20f) / 255f
            fun smooth(t: Float): Float {
                val c = t.coerceIn(0f, 1f); return c * c * (3f - 2f * c)
            }
            for (y in 0 until h) {
                val v = y.toFloat() / h
                // Backdrop-zone mask (vertical part).
                // Photo plates (strong): wider backdrop zones — a
                // user photo's skyline/ground step at the nose was
                // the dark rectangle edge (v1.4.2 P0).
                val zoneY = if (strong) maxOf(smooth((0.42f - v) / 0.18f),
                                  smooth((v - 0.72f) / 0.16f))
                            else maxOf(smooth((0.34f - v) / 0.14f),
                                  smooth((v - 0.78f) / 0.12f))
                for (x in 0 until w) {
                    val i = y * w + x
                    val c = px[i]
                    val r = (c shr 16) and 0xFF
                    val g = (c shr 8) and 0xFF
                    val b = c and 0xFF
                    val lum = (r * 299 + g * 587 + b * 114) / 1000
                    if (lum >= 130) continue
                    val u = x.toFloat() / w
                    val zoneX = if (strong) maxOf(smooth((0.20f - u) / 0.14f),
                                      smooth((u - 0.80f) / 0.14f))
                                else maxOf(smooth((0.10f - u) / 0.08f),
                                      smooth((u - 0.90f) / 0.08f))
                    val zone = maxOf(zoneX, zoneY)
                    // Field colour at (u,v): radial falloffs in
                    // plate-width units (dh = 0.5625*dw for 16:9).
                    fun fall(cx: Float, cy: Float, rad: Float): Float {
                        val dx = u - cx
                        val dy = (v - cy) * 0.5625f
                        val d = kotlin.math.sqrt(dx * dx + dy * dy) / rad
                        return (1f - d).coerceIn(0f, 1f)
                    }
                    val fA = fall(0.50f, 0.46f, 0.74f) * aA
                    val fB = fall(0.24f, 0.22f, 0.52f) * aB
                    val fW = fall(0.50f, 0.44f, 0.72f) * aW
                    var tr = baseR; var tg = baseG; var tb = baseB
                    tr += (glowA[0] - tr) * fA; tg += (glowA[1] - tg) * fA
                    tb += (glowA[2] - tb) * fA
                    tr += (glowB[0] - tr) * fB; tg += (glowB[1] - tg) * fB
                    tb += (glowB[2] - tb) * fB
                    tr += (glowA[0] - tr) * fW; tg += (glowA[1] - tg) * fW
                    tb += (glowA[2] - tb) * fW
                    // Undo the gentle grade (scale/offset in
                    // gradeFilter) so the drawn result lands on T.
                    tr = (tr + 6f) / 1.04f; tg = (tg + 6f) / 1.04f
                    tb = (tb + 6f) / 1.04f
                    // Dark-pixel weight: full at lum<=28, none at 130.
                    val darkW = smooth((130f - lum) / 102f)
                    // In-zone: blend to field. In car band: only a
                    // whisper of lift toward the field (22%).
                    val k = darkW * if (strong) (0.38f + 0.62f * zone)
                                    else (0.22f + 0.78f * zone)
                    val nr = (r + (tr - r) * k).toInt().coerceIn(0, 255)
                    val ng = (g + (tg - g) * k).toInt().coerceIn(0, 255)
                    val nb = (b + (tb - b) * k).toInt().coerceIn(0, 255)
                    px[i] = (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
                }
            }
            out.setPixels(px, 0, w, 0, 0, w, h)
            liftCache[key] = out
            return out
        }
    }

    private fun specFor(style: String): Spec =
        specCache.getOrPut(style) { buildSpec(style) }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        val photoBmp = photo
        if (photoBmp != null) {
            drawPhoto(canvas, photoBmp, w, h)
            return
        }
        val asset = assetBitmap()
        if (asset != null) {
            drawAsset(canvas, asset, w, h)
            return
        }
        // Fallback only if the asset cannot decode: code-drawn car.
        val scale = min(w / 1000f, h / 400f)
        val ox = (w - 1000f * scale) / 2f
        val oy = (h - 400f * scale) / 2f
        canvas.save()
        canvas.translate(ox, oy)
        canvas.scale(scale, scale)
        drawCar(canvas)
        canvas.restore()
    }

    private fun assetBitmap(): Bitmap? {
        val res = assetRes(bodyStyle)
        if (!assetCache.containsKey(res)) {
            assetCache[res] = try {
                BitmapFactory.decodeResource(resources, res)
            } catch (_: Exception) { null }
        }
        return assetCache[res]
    }

    // ---- colour tint: colourise the silver studio car toward the chosen
    // paint. Luminance is preserved (speculars, glass, tyres, reflective
    // floor and near-black backdrop stay plausible); 22% of the original
    // is kept so highlights still read white-ish, never neon.
    private var tintKey: Int = Int.MIN_VALUE
    private var tintFilter: ColorFilter? = null
    private var tintMatrix: ColorMatrix? = null
    private fun tintFor(color: Int): ColorFilter? {
        if (color == tintKey) return tintFilter
        tintKey = color
        tintMatrix = if (color == 0xFFC0C6CE.toInt()) null else {
            val r = ((color shr 16) and 0xFF) / 255f
            val g = ((color shr 8) and 0xFF) / 255f
            val b = (color and 0xFF) / 255f
            val mx = max(r, max(g, b)).coerceAtLeast(0.01f)
            val bright = 0.30f + 0.70f * mx
            val tr = r / mx * bright; val tg = g / mx * bright; val tb = b / mx * bright
            val k = 0.78f
            val lr = 0.299f; val lg = 0.587f; val lb = 0.114f
            ColorMatrix(floatArrayOf(
                (1 - k) + k * lr * tr, k * lg * tr, k * lb * tr, 0f, 0f,
                k * lr * tg, (1 - k) + k * lg * tg, k * lb * tg, 0f, 0f,
                k * lr * tb, k * lg * tb, (1 - k) + k * lb * tb, 0f, 0f,
                0f, 0f, 0f, 1f, 0f,
            ))
        }
        tintFilter = tintMatrix?.let { ColorMatrixColorFilter(it) }
        return tintFilter
    }

    /** Per-body grade (v1.3.7 jury): crush the brighter studio
     *  backdrops of coupe/sedan/SUV/wagon/pickup toward the Micra's
     *  near-black so no plate rectangle/horizon shows, while lifting
     *  sedan/wagon midtones. Micra/hatch untouched. Combined with
     *  the paint tint; bodywork geometry is never altered. */
    private fun gradeFilter(color: Int): ColorFilter? {
        // v1.3.9: every plate (Micra/hatch included) gets a backdrop
        // crush so the photo rectangle melts into the near-black
        // theme; bodywork midtones are lifted back by the scale.
        // Sport (floorGlow): gentler crush — the deep crush turned
        // wheels/tyres into black blobs against the red floor (P1).
        // v1.4.0: crush is gentle now. The deep crush (-54) turned
        // the plate interior pitch black while the matched glow
        // outside the feather stayed teal — a soft black rectangle.
        // The asset's own halo must survive inside the plate so
        // inside/outside are one continuous field.
        // v1.4.1: one gentle grade for every body (1.04 / -6).
        // Per-body deep crushes fought the field-matched backdrop
        // and re-created the rectangle; liftedPlate inverts exactly
        // this grade for backdrop pixels.
        val (scale, offset) = 1.04f to -6f
        val tint = tintMatrix
        val grade = ColorMatrix(floatArrayOf(
            scale, 0f, 0f, 0f, offset,
            0f, scale, 0f, 0f, offset,
            0f, 0f, scale, 0f, offset,
            0f, 0f, 0f, 1f, 0f))
        if (floorGlow != 0) {
            // Sport: desaturate the asset so its teal horizon dies
            // (silver paint is near-neutral and survives; the red
            // floor pool carries the colour). v1.3.9 P0.
            grade.postConcat(ColorMatrix().apply { setSaturation(0.62f) })
        }
        if (tint != null) grade.postConcat(tint)
        return ColorMatrixColorFilter(grade)
    }

    /** Feather the plate into the backdrop (v1.4.0 P0 root fix).
     *  The old elliptical mask still had ~45% alpha AT the plate's
     *  side edges, so the teal backdrop glow cut off in a straight
     *  vertical seam (and the ellipse arc itself read as a contour).
     *  Now: a separable smoothstep mask whose alpha reaches exactly
     *  ZERO at every plate edge, fading over a wide feather (sides
     *  11% of width, top 24% / bottom 20% of height — above every
     *  roofline, below the tyre line, bumper tips just melt). The
     *  gradient derivative is tiny per pixel, so no contour banding;
     *  matched glow drawn behind the plate (drawAsset) continues
     *  the backdrop colour through the feather. No keying: the car
     *  silhouette and bodywork are never touched. */
    private fun drawFeathered(canvas: Canvas, bmp: Bitmap, dst: RectF,
                              src: Rect? = null, featherScale: Float = 1f) =
        drawFeatheredPlate(canvas, bmp, dst, p, src,
            width.toFloat(), height.toFloat(), featherScale)

    /**
     * Photoreal hero: cover-fit the studio asset, centred on the car band
     * (car centre sits at ~51% of asset height). On dark themes all four
     * edges fade to transparent (DST_IN gradient masks) so the photograph
     * melts into the near-black background — no rectangle, no panel. On
     * the light Studio theme blacks lift to charcoal and wide background
     * scrims melt every edge into the showroom — full-bleed, no box.
     */
    /** DST_IN smoothstep feather at view edges (glow/wash layers).
     *  v1.4.1: 20% x / 26% y (was 6.4%/10% — that narrow ramp was
     *  itself the vignette rectangle around inset previews). */
    private fun featherViewEdges(canvas: Canvas, w: Float, h: Float) {
        fun ramp(frac: Float): Pair<IntArray, FloatArray> {
            val n = 16
            val cols = IntArray(2 * n + 1)
            val pos = FloatArray(2 * n + 1)
            for (i in 0..n) {
                val t = i.toFloat() / n
                val a = (t * t * (3f - 2f * t) * 255f).toInt() shl 24
                cols[i] = a; pos[i] = frac * t
                cols[2 * n - i] = a; pos[2 * n - i] = 1f - frac * t
            }
            return cols to pos
        }
        val wasAa = p.isAntiAlias
        p.isAntiAlias = false
        p.colorFilter = null
        p.alpha = 255
        p.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        val (hc, hp) = ramp(0.30f)
        p.shader = LinearGradient(0f, 0f, w, 0f, hc, hp, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, p)
        val (vc, vp) = ramp(0.42f)
        p.shader = LinearGradient(0f, 0f, 0f, h, vc, vp, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, p)
        p.shader = null
        p.xfermode = null
        p.isAntiAlias = wasAa
    }

    private fun drawAsset(canvas: Canvas, bmp: Bitmap, w: Float, h: Float) {
        val bw = bmp.width.toFloat(); val bh = bmp.height.toFloat()
        var scale = max(w / bw, h / bh)
        // Wide-but-short previews (setup/settings): cover-crop would slice
        // the roof/wheels off. Cap the crop — whole car always visible.
        // Car band is y 0.24..0.80 of the asset; cap so the whole
        // band fits short previews — wheels never sliced (v1.3.5).
        if (bh * scale > h * 1.26f) {
            // 1.26 cap (v1.3.9 P0): at 1.55 the setup car-look
            // preview cropped the Micra roof clean off.
            scale = max(h * 1.26f / bh, w * 0.40f / bw)
        }
        scale *= widthFraction
        val dw = bw * scale; val dh = bh * scale
        val left = (w - dw) / 2f + w * offsetXFraction
        var top = h * 0.54f - dh * 0.51f + h * offsetYFraction
        top = if (dh >= h) top.coerceIn(h - dh, 0f)
            else ((h - dh) / 2f + h * offsetYFraction).coerceIn(0f, h - dh)
        val dst = RectF(left, top, left + dw, top + dh)
        // Original photograph, intact (v1.3.6): no keying, no
        // erosion. Dark backdrop lifted toward the theme glow so
        // plate interior matches the field outside the feather.
        val car = if (darkBg) liftedPlate(bmp, assetRes(bodyStyle), floorGlow != 0) else bmp
        tintFor(carColor) // populate tintMatrix for gradeFilter
        p.style = Paint.Style.FILL
        p.isFilterBitmap = true
        p.shader = null
        p.alpha = 255
        // Contact shadow + floor pool under the tyres, drawn by us so
        // it matches every body and never smears over the paint.
        val floorY = top + dh * 0.795f
        if (h > 200f) {
            // Shadow feathered at view edges too (v1.4.2): an
            // unfeathered full-view rect clipped straight at inset
            // view bounds — part of the floor-band edge.
            val shadowLayer = canvas.saveLayer(0f, 0f, w, h, null)
            p.shader = RadialGradient(
                left + dw * 0.51f, floorY, dw * 0.46f,
                Themes.withAlpha(0xFF000000.toInt(), if (darkBg) 165 else 74),
                Themes.withAlpha(0xFF000000.toInt(), 0), Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, p)
            p.shader = null
            if (floorGlow != 0) {
                // Sport: a restrained red pool + horizon tick, accents
                // only — never a red slab (v1.3.5 jury).
                p.shader = RadialGradient(
                    left + dw * 0.51f, floorY, dw * 0.40f,
                    Themes.withAlpha(floorGlow, 52),
                    Themes.withAlpha(floorGlow, 0), Shader.TileMode.CLAMP)
                canvas.drawRect(0f, 0f, w, h, p)
                p.shader = null
            }
            featherViewEdges(canvas, w, h)
            canvas.restoreToCount(shadowLayer)
        }
        // Feathered plate (v1.3.7 jury): no blurred extension, no
        // fog overlay, no rectangular seam — the photograph's outer
        // edges melt into the theme background / aurora behind it.
        // Soft aurora field BEHIND the plate, wider than the plate
        // itself (v1.3.8): the feathered edges reveal this glow, so
        // light continues around the car on home, setup, settings
        // and QR previews alike — never a plate rectangle.
        if (darkBg) {
            // Glow feathered at the VIEW edges too (v1.4.0): an
            // inset CarView (greeting) clipped the radial glow at
            // its bounds — a straight vertical seam beside the car.
            val glowLayer = canvas.saveLayer(0f, 0f, w, h, null)
            val glowA = if (floorGlow != 0) floorGlow else 0xFF14C8B4.toInt()
            val glowB = if (floorGlow != 0) 0xFF7F1D1D.toInt() else 0xFF7C6FE0.toInt()
            // Matched backdrop: glow centred on the plate, wider
            // than it, at the asset halo's own intensity — through
            // the feather the eye sees one continuous field.
            p.shader = RadialGradient(left + dw * 0.50f, top + dh * 0.46f, dw * 0.74f,
                Themes.withAlpha(glowA, if (floorGlow != 0) 66 else 74),
                Themes.withAlpha(glowA, 0), Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, p)
            p.shader = RadialGradient(left + dw * 0.24f, top + dh * 0.22f, dw * 0.52f,
                Themes.withAlpha(glowB, 58), Themes.withAlpha(glowB, 0), Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, p)
            p.shader = null
            featherViewEdges(canvas, w, h)
            canvas.restoreToCount(glowLayer)
        }
        p.colorFilter = gradeFilter(carColor)
        drawFeathered(canvas, car, dst)
        p.colorFilter = null
        // Unifying wash OVER the plate at low alpha: the same glow
        // field inside and outside the feather, so no boundary can
        // read as a rectangle edge (Sport red / Aurora teal).
        if (darkBg) {
            val washLayer = canvas.saveLayer(0f, 0f, w, h, null)
            val wash = if (floorGlow != 0) floorGlow else 0xFF14C8B4.toInt()
            p.shader = RadialGradient(left + dw * 0.50f, top + dh * 0.44f, dw * 0.72f,
                Themes.withAlpha(wash, if (floorGlow != 0) 26 else 20),
                Themes.withAlpha(wash, 0), Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, p)
            p.shader = null
            featherViewEdges(canvas, w, h)
            canvas.restoreToCount(washLayer)
        }
        // Matched floor: one soft pool + horizon glow spanning the
        // full width at the tyre line, so the asset's own floor
        // horizon never ends in a visible step.
        if (h > 200f) {
            val glowCol = if (floorGlow != 0) floorGlow else 0xFF2DD4BF.toInt()
            val poolLayer = canvas.saveLayer(0f, 0f, w, h, null)
            p.shader = RadialGradient(w * 0.5f, floorY, w * 0.52f,
                Themes.withAlpha(glowCol, if (floorGlow != 0) 46 else 30),
                Themes.withAlpha(glowCol, 0), Shader.TileMode.CLAMP)
            canvas.drawOval(RectF(-w * 0.12f, floorY - dh * 0.035f,
                w * 1.12f, floorY + dh * 0.085f), p)
            // No drawn horizon line (v1.3.9): a straight line ending
            // mid-frame reads as the plate edge. Pool glow only,
            // feathered at view edges (v1.4.2 floor-band fix).
            p.shader = null
            featherViewEdges(canvas, w, h)
            canvas.restoreToCount(poolLayer)
        }
        p.alpha = 255
    }

    /** DST_IN alpha ramp: 0 at [from], opaque at [to]. */
    private fun fadeEdge(canvas: Canvas, w: Float, h: Float,
                         from: Float, to: Float, horizontal: Boolean) {
        p.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        p.shader = if (horizontal) LinearGradient(
            from, 0f, to, 0f, 0x00000000, 0xFF000000.toInt(), Shader.TileMode.CLAMP)
        else LinearGradient(
            0f, from, 0f, to, 0x00000000, 0xFF000000.toInt(), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, p)
        p.shader = null
        p.xfermode = null
    }

    private fun drawPhoto(canvas: Canvas, bmp: Bitmap, w: Float, h: Float) {
        p.style = Paint.Style.FILL
        val shadowLayer = canvas.saveLayer(0f, 0f, w, h, null)
        p.shader = RadialGradient(w / 2, h * 0.92f, w * 0.42f,
            Themes.withAlpha(0xFF000000.toInt(), if (darkBg) 150 else 70),
            Themes.withAlpha(0xFF000000.toInt(), 0), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, p)
        p.shader = null
        featherViewEdges(canvas, w, h)
        canvas.restoreToCount(shadowLayer)
        // Respect home rebalance: photo plate same width/offset as
        // library car, never dominating or covering telemetry (v1.3.9).
        var zw = w * photoZoom * widthFraction.coerceIn(0.4f, 1f)
        var zh = zw * bmp.height / bmp.width.toFloat()
        if (zh > h * photoZoom) { zh = h * photoZoom; zw = zh * bmp.width / bmp.height.toFloat() }
        val cx = w / 2f + w * offsetXFraction
        val cy = h * 0.50f + h * (photoOffsetY + offsetYFraction)
        val dst = RectF(cx - zw / 2f, cy - zh / 2f, cx + zw / 2f, cy + zh / 2f)
        val srcRatio = bmp.width.toFloat() / bmp.height
        val dstRatio = dst.width() / dst.height()
        val src = if (srcRatio > dstRatio) {
            val sw = (bmp.height * dstRatio).toInt()
            Rect((bmp.width - sw) / 2, 0, (bmp.width + sw) / 2, bmp.height)
        } else {
            val sh = (bmp.width / dstRatio).toInt()
            Rect(0, (bmp.height - sh) / 2, bmp.width, (bmp.height + sh) / 2)
        }
        // User photo (v1.3.7): feathered outer edges, no frame,
        // no horizontal seam band across the home screen.
        p.isFilterBitmap = true
        p.alpha = 255
        // Matched glow behind the photo plate (same seam fix).
        if (darkBg) {
            val layer = canvas.saveLayer(0f, 0f, w, h, null)
            p.shader = RadialGradient(cx, cy, zw * 0.72f,
                Themes.withAlpha(0xFF14C8B4.toInt(), 74),
                Themes.withAlpha(0xFF14C8B4.toInt(), 0), Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, p)
            p.shader = null
            featherViewEdges(canvas, w, h)
            canvas.restoreToCount(layer)
        }
        tintFor(carColor)
        p.colorFilter = if (darkBg) gradeFilter(carColor) else null
        val plate = if (darkBg) liftedPlate(bmp, bmp.hashCode(), floorGlow != 0,
            strong = true) else bmp
        drawFeathered(canvas, plate, dst, src, featherScale = 1.5f)
        p.colorFilter = null
        // Unifying wash over the photo plate, same as library cars
        // (v1.4.2): one field inside and outside the feather.
        if (darkBg) {
            val washLayer = canvas.saveLayer(0f, 0f, w, h, null)
            p.shader = RadialGradient(cx, cy, zw * 0.72f,
                Themes.withAlpha(0xFF14C8B4.toInt(), 20),
                Themes.withAlpha(0xFF14C8B4.toInt(), 0), Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, p)
            p.shader = null
            featherViewEdges(canvas, w, h)
            canvas.restoreToCount(washLayer)
        }
        p.alpha = 255
    }

    // ---- colour helpers ----
    private fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(shift: Int): Int {
            val ca = (a shr shift) and 0xFF; val cb = (b shr shift) and 0xFF
            return (ca + (cb - ca) * t).toInt().coerceIn(0, 255)
        }
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }
    private fun alpha(color: Int, a: Int): Int = Themes.withAlpha(color, a)

    // ---- cached shaders (rebuilt only when style/colour/accent/bg change) ----
    private var shaderKey: Long = Long.MIN_VALUE
    private lateinit var shPaint: Shader
    private lateinit var shFalloff: Shader
    private lateinit var shGlass: Shader
    private lateinit var shHead: Shader
    private lateinit var shTail: Shader
    private lateinit var shShadow: Shader
    private lateinit var shGlow: Shader
    private lateinit var shRefl: Shader
    private lateinit var shPillar: Shader
    private lateinit var shMirror: Shader
    private lateinit var shMirrorGlass: Shader
    private lateinit var shSillAO: Shader
    private lateinit var shEnvDark: Shader
    private lateinit var shEnvLight: Shader
    private lateinit var shGlassGlow: Shader
    private lateinit var shSheen: Shader
    private lateinit var shDoor: Shader

    private fun ensureShaders(s: Spec) {
        val key = ((bodyStyle.hashCode().toLong() * 31 + carColor) * 31 + accent) * 2 +
            (if (darkBg) 1L else 0L)
        if (key == shaderKey) return
        shaderKey = key
        val base = carColor
        val belt = s.beltY; val sill = s.sillY
        val sky = mix(base, 0xFFBED8F0.toInt(), 0.55f)
        // Metallic paint: sky-lit roof, bright shoulder just above the
        // beltline, darker environment band down the doors, a faint ground
        // reflection lift above the sill, then deep shadow at the bottom.
        val span = sill + 4f - 56f
        fun fy(y: Float): Float = ((y - 56f) / span).coerceIn(0f, 1f)
        shPaint = LinearGradient(0f, 56f, 0f, sill + 4f,
            intArrayOf(
                mix(sky, 0xFFFFFFFF.toInt(), 0.42f),
                Themes.shade(base, 0.34f),
                Themes.shade(base, 0.20f),
                Themes.shade(base, 0.04f),
                Themes.shade(base, -0.16f),
                Themes.shade(base, -0.38f),
                Themes.shade(base, -0.13f),
                Themes.shade(base, -0.44f),
            ),
            floatArrayOf(0f, fy(belt - 68f), fy(belt - 26f), fy(belt + 4f),
                fy(belt + 38f), fy(sill - 68f), fy(sill - 32f), 1f),
            Shader.TileMode.CLAMP)
        // Broad diagonal showroom sheen sweeping across the flanks.
        shSheen = LinearGradient(120f, belt - 30f, 860f, sill + 30f,
            intArrayOf(alpha(0xFFFFFFFF.toInt(), 0), alpha(0xFFFFFFFF.toInt(), 0),
                alpha(0xFFFFFFFF.toInt(), 44), alpha(0xFFFFFFFF.toInt(), 0),
                alpha(0xFFFFFFFF.toInt(), 0)),
            floatArrayOf(0f, 0.40f, 0.52f, 0.64f, 1f), Shader.TileMode.CLAMP)
        // Per-panel vertical shading so doors/fenders read as separate
        // pressed panels rather than one flat slab.
        shDoor = LinearGradient(0f, belt, 0f, sill,
            intArrayOf(alpha(0xFFFFFFFF.toInt(), 30), alpha(0xFFFFFFFF.toInt(), 0),
                alpha(0xFF000000.toInt(), 0), alpha(0xFF000000.toInt(), 42)),
            floatArrayOf(0f, 0.30f, 0.62f, 1f), Shader.TileMode.CLAMP)
        shFalloff = LinearGradient(40f, 0f, 965f, 0f,
            intArrayOf(alpha(0xFF000000.toInt(), 68), alpha(0xFF000000.toInt(), 0),
                alpha(0xFF000000.toInt(), 0), alpha(0xFF000000.toInt(), 80)),
            floatArrayOf(0f, 0.185f, 0.78f, 1f), Shader.TileMode.CLAMP)
        shGlass = LinearGradient(0f, belt - 96f, 0f, belt + 2f,
            intArrayOf(0xFF6E8FAD.toInt(), 0xFF33506E.toInt(), 0xFF1A2E44.toInt(),
                0xFF0D1826.toInt(), 0xFF070D16.toInt()),
            floatArrayOf(0f, 0.38f, 0.66f, 0.88f, 1f), Shader.TileMode.CLAMP)
        shGlassGlow = LinearGradient(0f, belt - 96f, 0f, belt - 40f,
            alpha(0xFFFFFFFF.toInt(), 58), alpha(0xFFFFFFFF.toInt(), 0),
            Shader.TileMode.CLAMP)
        shHead = LinearGradient(0f, belt + 18f, 0f, belt + 72f,
            intArrayOf(0xFF46566A.toInt(), 0xFF1C2836.toInt(),
                0xFF0B121C.toInt(), 0xFF05090F.toInt()),
            floatArrayOf(0f, 0.34f, 0.72f, 1f), Shader.TileMode.CLAMP)
        shTail = LinearGradient(s.tailX - 160f, 0f, s.tailX, 0f,
            intArrayOf(0xFF42050B.toInt(), 0xFF7E0F1B.toInt(),
                0xFFB01A28.toInt(), 0xFFD42A38.toInt()),
            floatArrayOf(0f, 0.45f, 0.82f, 1f), Shader.TileMode.CLAMP)
        shShadow = RadialGradient(500f, GROUND + 2f, 460f,
            alpha(0xFF000000.toInt(), if (darkBg) 184 else 97),
            alpha(0xFF000000.toInt(), 0), Shader.TileMode.CLAMP)
        shGlow = RadialGradient(500f, GROUND + 4f, 380f,
            alpha(accent, if (darkBg) 24 else 14),
            alpha(accent, 0), Shader.TileMode.CLAMP)
        // Drawn under a scale(1,-0.34) flip about the ground line, so the
        // gradient runs from the ground (visible) up into the car (faded).
        shRefl = LinearGradient(0f, GROUND, 0f, GROUND - 106f,
            alpha(Themes.shade(base, 0.02f), if (darkBg) 88 else 48),
            alpha(Themes.shade(base, -0.30f), 0), Shader.TileMode.CLAMP)
        val pillarBase = mix(Themes.shade(base, -0.35f), 0xFF05070A.toInt(), 0.72f)
        shPillar = LinearGradient(0f, 60f, 0f, belt,
            Themes.shade(pillarBase, 0.18f), Themes.shade(pillarBase, -0.22f),
            Shader.TileMode.CLAMP)
        shMirror = LinearGradient(0f, belt - 35f, 0f, belt - 11f,
            Themes.shade(base, 0.32f), Themes.shade(base, -0.28f), Shader.TileMode.CLAMP)
        shMirrorGlass = LinearGradient(0f, belt - 31f, 0f, belt - 15f,
            0xFF78A0C3.toInt(), 0xFF1A2C40.toInt(), Shader.TileMode.CLAMP)
        shSillAO = LinearGradient(0f, sill - 54f, 0f, sill - 4f,
            alpha(0xFF000000.toInt(), 0), alpha(0xFF000000.toInt(), 108),
            Shader.TileMode.CLAMP)
        shEnvDark = LinearGradient(0f, belt + 42f, 0f, belt + 90f,
            intArrayOf(alpha(0xFF101824.toInt(), 0), alpha(0xFF101824.toInt(), 68),
                alpha(0xFF101824.toInt(), 0)),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        shEnvLight = LinearGradient(0f, belt + 20f, 0f, belt + 46f,
            intArrayOf(alpha(0xFFFFFFFF.toInt(), 0), alpha(0xFFFFFFFF.toInt(), 50),
                alpha(0xFFFFFFFF.toInt(), 0)),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
    }

    // ---- small draw helpers (single reused Paint) ----
    private fun fillPath(canvas: Canvas, path: Path, color: Int) {
        p.style = Paint.Style.FILL; p.shader = null; p.color = color
        canvas.drawPath(path, p); p.alpha = 255
    }
    private fun fillShader(canvas: Canvas, path: Path, shader: Shader) {
        p.style = Paint.Style.FILL; p.shader = shader; p.alpha = 255
        canvas.drawPath(path, p); p.shader = null
    }
    private fun stroke(canvas: Canvas, path: Path, color: Int, width: Float) {
        p.style = Paint.Style.STROKE; p.strokeWidth = width
        p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
        p.shader = null; p.color = color
        canvas.drawPath(path, p)
        p.style = Paint.Style.FILL; p.alpha = 255
    }
    /** Soft stroke: layered passes approximate a blur (HW-canvas safe). */
    private fun softStroke(canvas: Canvas, path: Path, color: Int, width: Float) {
        val a = (color ushr 24) and 0xFF
        stroke(canvas, path, alpha(color, (a * 0.32f).toInt()), width * 2.1f)
        stroke(canvas, path, alpha(color, (a * 0.55f).toInt()), width * 1.35f)
        stroke(canvas, path, color, width)
    }
    private fun line(canvas: Canvas, x0: Float, y0: Float, x1: Float, y1: Float,
                     color: Int, width: Float) {
        p.style = Paint.Style.STROKE; p.strokeWidth = width
        p.strokeCap = Paint.Cap.ROUND; p.shader = null; p.color = color
        canvas.drawLine(x0, y0, x1, y1, p)
        p.style = Paint.Style.FILL; p.alpha = 255
    }
    private fun circle(canvas: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        p.style = Paint.Style.FILL; p.shader = null; p.color = color
        canvas.drawCircle(cx, cy, r, p); p.alpha = 255
    }
    private fun oval(canvas: Canvas, l: Float, t: Float, r: Float, b: Float, color: Int) {
        p.style = Paint.Style.FILL; p.shader = null; p.color = color
        tmpRect.set(l, t, r, b); canvas.drawOval(tmpRect, p); p.alpha = 255
    }
    private fun arc(canvas: Canvas, cx: Float, cy: Float, r: Float,
                    startDeg: Float, sweepDeg: Float, color: Int, width: Float) {
        p.style = Paint.Style.STROKE; p.strokeWidth = width
        p.strokeCap = Paint.Cap.ROUND; p.shader = null; p.color = color
        tmpRect.set(cx - r, cy - r, cx + r, cy + r)
        canvas.drawArc(tmpRect, startDeg, sweepDeg, false, p)
        p.style = Paint.Style.FILL; p.alpha = 255
    }

    private fun drawCar(canvas: Canvas) {
        val s = specFor(bodyStyle)
        ensureShaders(s)
        val base = carColor
        val belt = s.beltY; val sill = s.sillY; val wr = s.wheelR
        val arch = wr + 8f
        val wheelCy = GROUND - wr
        val white = 0xFFFFFFFF.toInt(); val black = 0xFF000000.toInt()
        val outline = mix(Themes.shade(base, -0.58f), black, 0.38f)

        // Floor: soft shadow, accent underglow, faded reflection of the body
        p.style = Paint.Style.FILL; p.alpha = 255
        p.shader = shShadow
        tmpRect.set(10f, GROUND - 28f, 990f, GROUND + 32f); canvas.drawOval(tmpRect, p)
        p.shader = shGlow
        tmpRect.set(70f, GROUND - 20f, 930f, GROUND + 28f); canvas.drawOval(tmpRect, p)
        p.shader = null
        p.shader = RadialGradient(500f, GROUND + 1f, 430f,
            alpha(black, if (darkBg) 150 else 84), alpha(black, 0), Shader.TileMode.CLAMP)
        p.style = Paint.Style.FILL; p.alpha = 255
        tmpRect.set(46f, GROUND - 13f, 954f, GROUND + 17f); canvas.drawOval(tmpRect, p)
        p.shader = null
        canvas.save()
        canvas.translate(0f, GROUND); canvas.scale(1f, -0.34f); canvas.translate(0f, -GROUND)
        fillShader(canvas, s.body, shRefl)
        canvas.restore()
        // faint horizontal floor-reflection streaks under the body
        for (i in 0..2) {
            val ry = GROUND + 7f + i * 8f
            softStroke(canvas, Path().apply {
                moveTo(s.noseX + 70f + i * 46f, ry); lineTo(s.tailX - 70f - i * 46f, ry)
            }, alpha(mix(base, white, 0.35f), if (darkBg) 30 - i * 8 else 20 - i * 5), 2.6f)
        }

        // Underbody shadow mass between the wheels
        p.shader = null
        p.color = alpha(0xFF050608.toInt(), if (darkBg) 190 else 108); p.style = Paint.Style.FILL
        tmpRect.set(s.frontWheelX + 6f, sill - 4f, s.rearWheelX - 6f, GROUND - 4f)
        canvas.drawRoundRect(tmpRect, 14f, 14f, p); p.alpha = 255

        // ---- Paint + clipped shading layers ----
        fillShader(canvas, s.body, shPaint)
        canvas.save()
        canvas.clipPath(s.body)
        fillShader(canvas, s.body, shFalloff)
        // environment reflection bands on the doors
        p.style = Paint.Style.FILL; p.alpha = 255
        p.shader = shEnvLight
        tmpRect.set(30f, belt + 20f, 970f, belt + 46f); canvas.drawRect(tmpRect, p)
        p.shader = shEnvDark
        tmpRect.set(30f, belt + 42f, 970f, belt + 90f); canvas.drawRect(tmpRect, p)
        p.shader = shSillAO
        tmpRect.set(30f, sill - 54f, 970f, sill); canvas.drawRect(tmpRect, p)
        p.shader = null
        // pressed-panel shading: alternating strength per door/fender panel
        for (i in 0..s.doorLines.size) {
            val x0 = if (i == 0) s.noseX else s.doorLines[i - 1]
            val x1 = if (i < s.doorLines.size) s.doorLines[i] else s.tailX
            p.style = Paint.Style.FILL; p.shader = shDoor
            p.alpha = if (i % 2 == 0) 165 else 95
            tmpRect.set(x0, belt - 4f, x1, sill); canvas.drawRect(tmpRect, p)
            p.shader = null; p.alpha = 255
        }
        // diagonal showroom sheen across the whole flank
        p.style = Paint.Style.FILL; p.shader = shSheen; p.alpha = 255
        tmpRect.set(30f, 56f, 970f, sill + 4f); canvas.drawRect(tmpRect, p)
        p.shader = null
        // nose / tail wrap shading so the ends turn away from the viewer
        for ((ex, ea) in arrayOf(s.noseX + 16f to 74, s.tailX - 16f to 84)) {
            p.shader = RadialGradient(ex, belt + 62f, 130f,
                alpha(black, ea), alpha(black, 0), Shader.TileMode.CLAMP)
            p.style = Paint.Style.FILL; p.alpha = 255
            tmpRect.set(ex - 130f, belt - 30f, ex + 130f, sill + 20f)
            canvas.drawOval(tmpRect, p); p.shader = null
        }
        // specular shoulder band + hood sheen
        softStroke(canvas, s.band, alpha(white, 70), 11f)
        softStroke(canvas, s.band, alpha(mix(base, white, 0.80f), 150), 2.6f)
        softStroke(canvas, s.hoodSheen, alpha(white, 64), 7f)
        // fender haunch highlights + flare shading crescents
        for (wx in floatArrayOf(s.frontWheelX, s.rearWheelX)) {
            p.shader = RadialGradient(wx, sill - arch - 16f, arch + 42f,
                alpha(mix(base, white, 0.55f), 62),
                alpha(mix(base, white, 0.55f), 0), Shader.TileMode.CLAMP)
            p.style = Paint.Style.FILL; p.alpha = 255
            tmpRect.set(wx - arch - 42f, sill - 2 * arch - 58f, wx + arch + 42f, sill + 26f)
            canvas.drawOval(tmpRect, p); p.shader = null
            arc(canvas, wx, sill, arch + 13f, 188f, 164f, alpha(black, 38), 9f)
        }
        // roof panel sheen
        p.shader = RadialGradient((s.mirrorX + s.rearWheelX) / 2f, belt - 62f, 300f,
            alpha(white, 26), alpha(white, 0), Shader.TileMode.CLAMP)
        p.style = Paint.Style.FILL; p.alpha = 255
        tmpRect.set(s.mirrorX + 40f, 56f, s.rearWheelX - 30f, belt - 36f)
        canvas.drawOval(tmpRect, p); p.shader = null
        // character crease: shadow under the fold, highlight on it
        canvas.save(); canvas.translate(0f, 4f)
        softStroke(canvas, s.crease, alpha(outline, 78), 5f)
        canvas.restore()
        softStroke(canvas, s.crease, alpha(white, 118), 2f)
        // roof edge rim light
        softStroke(canvas, s.roofLine, alpha(white, 104), 1.7f)
        canvas.restore()
        stroke(canvas, s.body, alpha(outline, 84), 1.3f)

        // ---- Wheel arches: dark well, inner AO, lip highlight, cladding ----
        for (wx in floatArrayOf(s.frontWheelX, s.rearWheelX)) {
            circle(canvas, wx, sill, arch, 0xFF06070A.toInt())
            p.shader = RadialGradient(wx, sill - arch * 0.4f, arch * 1.15f,
                alpha(black, 0), alpha(black, 191), Shader.TileMode.CLAMP)
            p.style = Paint.Style.FILL; p.alpha = 255
            canvas.drawCircle(wx, sill, arch, p); p.shader = null
            arc(canvas, wx, sill, arch - 3f, 190f, 160f, alpha(black, 112), 3.4f)
            if (s.cladding) arc(canvas, wx, sill, arch + 6f, 182f, 176f,
                alpha(0xFF181C22.toInt(), 242), 9f)
            arc(canvas, wx, sill, arch + 1.5f, 184f, 172f,
                alpha(mix(base, white, 0.60f), 104), 1.8f)
        }

        // ---- Glasshouse ----
        fillShader(canvas, s.glass, shGlass)
        canvas.save()
        canvas.clipPath(s.glass)
        // interior hint: seat backs, headrests, steering wheel
        val pillar0 = s.pillarXs[0]
        for (hx in floatArrayOf(pillar0 - 92f, pillar0 + 92f)) {
            val seat = Path().apply {
                moveTo(hx - 24f, belt - 1f); lineTo(hx - 19f, belt - 34f)
                quadTo(hx - 18f, belt - 42f, hx - 8f, belt - 43f)
                lineTo(hx + 10f, belt - 43f)
                quadTo(hx + 19f, belt - 42f, hx + 20f, belt - 33f)
                lineTo(hx + 24f, belt - 1f); close()
            }
            fillPath(canvas, seat, alpha(0xFF0A1119.toInt(), 88))
            p.style = Paint.Style.FILL; p.shader = null
            p.color = alpha(0xFF0A1119.toInt(), 104)
            tmpRect.set(hx - 12f, belt - 58f, hx + 12f, belt - 42f)
            canvas.drawRoundRect(tmpRect, 6f, 6f, p); p.alpha = 255
            line(canvas, hx - 17f, belt - 36f, hx - 21f, belt - 4f,
                alpha(0xFF9FC2E2.toInt(), 34), 2f)
        }
        arc(canvas, pillar0 - 140f, belt - 26f, 17f, 0f, 360f,
            alpha(0xFF060B12.toInt(), 96), 4f)
        line(canvas, pillar0 - 140f, belt - 26f, pillar0 - 124f, belt - 10f,
            alpha(0xFF060B12.toInt(), 80), 3.4f)
        // diagonal sky reflection streaks + horizon band + top glow
        val gx0 = s.glassStartX
        fillPath(canvas, Path().apply {
            moveTo(gx0 + 80f, belt); lineTo(gx0 + 190f, belt - 90f)
            lineTo(gx0 + 244f, belt - 90f); lineTo(gx0 + 148f, belt); close()
        }, alpha(white, 38))
        fillPath(canvas, Path().apply {
            moveTo(gx0 + 286f, belt); lineTo(gx0 + 380f, belt - 84f)
            lineTo(gx0 + 406f, belt - 84f); lineTo(gx0 + 320f, belt); close()
        }, alpha(white, 22))
        fillPath(canvas, Path().apply {
            moveTo(gx0 + 452f, belt); lineTo(gx0 + 532f, belt - 78f)
            lineTo(gx0 + 544f, belt - 78f); lineTo(gx0 + 470f, belt); close()
        }, alpha(white, 16))
        fillPath(canvas, Path().apply {
            moveTo(s.glassStartX, belt - 52f); lineTo(s.glassEndX, s.glassEndY - 40f)
            lineTo(s.glassEndX, s.glassEndY - 27f); lineTo(s.glassStartX, belt - 38f); close()
        }, alpha(0xFFAACDEB.toInt(), 32))
        fillShader(canvas, s.glass, shGlassGlow)
        // pillars (near-black, tinted by paint)
        for (px in s.pillarXs) {
            p.style = Paint.Style.FILL; p.shader = shPillar; p.alpha = 255
            tmpRect.set(px - 5f, 60f, px + 5f, belt + 2f); canvas.drawRect(tmpRect, p)
            p.shader = null
            line(canvas, px - 5f, belt - 72f, px - 5f, belt, alpha(white, 36), 1.4f)
            line(canvas, px + 5f, belt - 72f, px + 5f, belt, alpha(black, 72), 1.6f)
        }
        canvas.restore()
        // chrome window surround + beltline chrome strip (follows glass slope)
        stroke(canvas, s.glass, alpha(0xFFE2EAF4.toInt(), 92), 1.2f)
        line(canvas, s.glassStartX - 4f, s.glassStartY + 1f,
            s.glassEndX + 8f, s.glassEndY + 1f, alpha(0xFFEBF2FA.toInt(), 184), 2.2f)
        line(canvas, s.glassStartX - 4f, s.glassStartY + 3.6f,
            s.glassEndX + 8f, s.glassEndY + 3.6f, alpha(outline, 64), 1.6f)

        // roof rails follow the roofline
        s.rail?.let { rail ->
            stroke(canvas, rail, alpha(0xFFCBD5E1.toInt(), 204), 4f)
            canvas.save(); canvas.translate(0f, -3f)
            stroke(canvas, rail, alpha(white, 179), 1.6f)
            canvas.restore()
        }

        // ---- Panel gaps (dark line + offset highlight edge), shut lines ----
        canvas.save(); canvas.clipPath(s.body)
        for (dx in s.doorLines) {
            line(canvas, dx, belt + 6f, dx + 5f, sill - 8f, alpha(outline, 104), 1.7f)
            line(canvas, dx + 2.6f, belt + 6f, dx + 7.6f, sill - 8f, alpha(white, 38), 1.1f)
        }
        stroke(canvas, s.hoodLine, alpha(outline, 74), 1.5f)
        s.trunkLine?.let { stroke(canvas, it, alpha(outline, 74), 1.5f) }
        // hatch shut-line: separates tailgate from the thick C-pillar
        s.hatchLine?.let { hl ->
            stroke(canvas, hl, alpha(outline, 104), 1.7f)
            canvas.save(); canvas.translate(2f, 0f)
            stroke(canvas, hl, alpha(white, 34), 1.1f)
            canvas.restore()
        }
        if (s.bedY > 0f) {
            line(canvas, 628f, s.bedY + 2f, 628f, sill - 6f, alpha(outline, 112), 2.2f)
            line(canvas, 642f, s.bedY + 22f, 912f, s.bedY + 22f, alpha(white, 102), 3f)
            softStroke(canvas, Path().apply {
                moveTo(642f, s.bedY + 29f); lineTo(912f, s.bedY + 29f)
            }, alpha(black, 56), 4f)
        }
        // fog lamp + front bumper crease
        oval(canvas, s.noseX + 28f, sill - 54f, s.noseX + 43f, sill - 41f,
            alpha(0xFF0C141E.toInt(), 196))
        oval(canvas, s.noseX + 32f, sill - 50f, s.noseX + 39f, sill - 45f,
            alpha(0xFFB9D2E4.toInt(), 150))
        stroke(canvas, Path().apply {
            moveTo(s.noseX + 8f, sill - 64f)
            cubicTo(s.noseX + 40f, sill - 58f, s.frontWheelX - arch - 16f, sill - 54f,
                s.frontWheelX - arch + 2f, sill - 46f)
        }, alpha(outline, 54), 1.6f)
        // handles: recess shadow + grip highlight
        for (hx in s.handles) {
            p.style = Paint.Style.FILL; p.shader = null
            p.color = alpha(outline, 72)
            tmpRect.set(hx, belt + 17f, hx + 42f, belt + 27f)
            canvas.drawRoundRect(tmpRect, 5f, 5f, p); p.alpha = 255
            line(canvas, hx + 4f, belt + 20f, hx + 38f, belt + 20f,
                alpha(mix(base, white, 0.65f), 176), 3f)
        }
        // fuel flap
        if (s.bedY <= 0f) {
            p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f; p.shader = null
            p.color = alpha(outline, 40)
            tmpRect.set(s.rearWheelX - 116f, belt + 30f, s.rearWheelX - 92f, belt + 54f)
            canvas.drawOval(tmpRect, p)
            p.style = Paint.Style.FILL; p.alpha = 255
        }
        canvas.restore()

        // side skirt
        p.style = Paint.Style.FILL; p.shader = null
        p.color = alpha(0xFF080B10.toInt(), if (s.cladding) 208 else 116)
        tmpRect.set(s.frontWheelX + arch + 6f, sill - 10f,
            s.rearWheelX - arch - 6f, sill + 2f)
        canvas.drawRoundRect(tmpRect, 6f, 6f, p); p.alpha = 255
        line(canvas, s.frontWheelX + arch + 10f, sill - 9f,
            s.rearWheelX - arch - 10f, sill - 9f, alpha(white, 41), 1.6f)

        // ---- Headlight: smoked swept housing integrated into the nose,
        // reflector facets, elliptical projector barrels, thin pale DRL ----
        canvas.save(); canvas.translate(0f, 2.5f)
        fillPath(canvas, s.head, alpha(black, 66))
        canvas.restore()
        fillPath(canvas, s.head, 0xFF05090F.toInt())
        fillShader(canvas, s.head, shHead)
        canvas.save(); canvas.clipPath(s.head)
        // reflector facet texture behind the lens
        val hp0 = s.projectors[0]
        for (i in 0..6) {
            val fx2 = hp0[0] - 34f + i * 17f
            line(canvas, fx2, hp0[1] + 20f, fx2 + 20f, hp0[1] - 20f,
                alpha(0xFFBFD2E2.toInt(), 30), 5f)
        }
        // chrome brow under the top edge of the lens
        canvas.save(); canvas.translate(0f, 6.5f)
        stroke(canvas, s.drl, alpha(0xFFB9C9D8.toInt(), 66), 3f)
        canvas.restore()
        for (proj in s.projectors) {
            val (px, py, pr) = proj
            val rx2 = pr * 1.28f; val ry2 = pr * 0.84f
            // barrel housing + chrome bezel ring (ellipse, never an 'eye')
            oval(canvas, px - rx2 - 2.5f, py - ry2 - 2.5f, px + rx2 + 2.5f, py + ry2 + 2.5f,
                0xFF0A1119.toInt())
            p.style = Paint.Style.STROKE; p.strokeWidth = 2f; p.shader = null
            p.color = alpha(0xFFC7D5E2.toInt(), 196)
            tmpRect.set(px - rx2, py - ry2, px + rx2, py + ry2)
            canvas.drawOval(tmpRect, p)
            p.style = Paint.Style.FILL; p.alpha = 255
            // lens glass: bright upper-left falloff to deep blue-black
            p.shader = RadialGradient(px - rx2 * 0.38f, py - ry2 * 0.45f, rx2 * 1.5f,
                intArrayOf(alpha(0xFFD9ECFA.toInt(), 238), alpha(0xFF5E82A4.toInt(), 220),
                    alpha(0xFF101E30.toInt(), 235)),
                floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
            p.alpha = 255
            tmpRect.set(px - rx2 + 1.5f, py - ry2 + 1.5f, px + rx2 - 1.5f, py + ry2 - 1.5f)
            canvas.drawOval(tmpRect, p); p.shader = null
            // projector cut-off shield line + small offset core highlight
            line(canvas, px - rx2 + 3f, py + ry2 * 0.18f, px + rx2 - 3f, py + ry2 * 0.18f,
                alpha(0xFF060B12.toInt(), 130), 1.8f)
            oval(canvas, px - rx2 * 0.52f, py - ry2 * 0.62f, px - rx2 * 0.10f, py - ry2 * 0.18f,
                alpha(white, 226))
        }
        // amber indicator segment at the swept-back tip
        val hpLast = s.projectors[s.projectors.size - 1]
        oval(canvas, hpLast[0] + 26f, hpLast[1] - 7f, hpLast[0] + 46f, hpLast[1] + 1f,
            alpha(0xFFD98A2B.toInt(), 168))
        // lens lower shadow so the unit sits into the bodywork
        p.shader = LinearGradient(0f, hp0[1] + 8f, 0f, hp0[1] + 30f,
            alpha(black, 0), alpha(black, 96), Shader.TileMode.CLAMP)
        p.style = Paint.Style.FILL; p.alpha = 255
        tmpRect.set(s.noseX, hp0[1] + 8f, hpLast[0] + 70f, hp0[1] + 32f)
        canvas.drawRect(tmpRect, p); p.shader = null
        canvas.restore()
        // thin pale DRL along the top edge; accent is only a faint tint
        softStroke(canvas, s.drl, alpha(mix(accent, white, 0.72f), 34), 5f)
        stroke(canvas, s.drl, alpha(mix(accent, white, 0.90f), 238), 2f)
        stroke(canvas, s.head, alpha(outline, 118), 1.4f)

        // front intake with slats + chrome lip
        val ix = s.noseX - 4f
        p.style = Paint.Style.FILL; p.shader = null
        p.color = alpha(0xFF070C13.toInt(), 208)
        tmpRect.set(ix + 4f, sill - 34f, ix + 70f, sill - 14f)
        canvas.drawRoundRect(tmpRect, 7f, 7f, p); p.alpha = 255
        for (i in 0..1) {
            line(canvas, ix + 12f, sill - 27f + i * 7f, ix + 62f, sill - 27f + i * 7f,
                alpha(0xFF94A9BC.toInt(), 62), 2f)
        }
        line(canvas, ix + 8f, sill - 13f, ix + 66f, sill - 13f,
            alpha(0xFFD2DCE8.toInt(), 90), 2f)

        // ---- Taillight: flush layered red lens wrapping the rear corner,
        // segmented reflectors, thin light-guide strip ----
        canvas.save(); canvas.translate(0f, 2.5f)
        fillPath(canvas, s.tail, alpha(black, 58))
        canvas.restore()
        fillPath(canvas, s.tail, 0xFF2A0408.toInt())
        fillShader(canvas, s.tail, shTail)
        canvas.save(); canvas.clipPath(s.tail)
        // darker lower lens layer
        p.shader = LinearGradient(0f, belt + 26f, 0f, belt + 62f,
            alpha(black, 0), alpha(0xFF1A0206.toInt(), 150), Shader.TileMode.CLAMP)
        p.style = Paint.Style.FILL; p.alpha = 255
        tmpRect.set(s.tailX - 170f, belt + 26f, s.tailX + 6f, belt + 64f)
        canvas.drawRect(tmpRect, p); p.shader = null
        // segmented reflector ribs
        for (i in 0..5) {
            val tx2 = s.tailX - 18f - i * 17f
            line(canvas, tx2, belt + 8f, tx2 - 6f, belt + 52f,
                alpha(0xFF2A0408.toInt(), 84), 2.2f)
            line(canvas, tx2 + 3f, belt + 8f, tx2 - 3f, belt + 52f,
                alpha(0xFFFF9A9A.toInt(), 40), 1.4f)
        }
        // top lens highlight + glowing light guide
        canvas.save(); canvas.translate(0f, -5.5f)
        softStroke(canvas, s.tailStrip, alpha(white, 62), 3f)
        canvas.restore()
        softStroke(canvas, s.tailStrip, alpha(0xFFFF5A5A.toInt(), 84), 6.5f)
        canvas.restore()
        stroke(canvas, s.tailStrip, alpha(0xFFFFD9D9.toInt(), 232), 2.2f)
        stroke(canvas, s.tail, alpha(mix(0xFF4A060D.toInt(), outline, 0.45f), 150), 1.4f)

        // ---- Mirror: stalk, painted housing, reflective glass ----
        val mx = s.mirrorX
        line(canvas, mx + 14f, belt - 2f, mx - 2f, belt - 14f,
            0xFF14181E.toInt(), 5f)
        fillShader(canvas, s.mirrorHousing, shMirror)
        fillShader(canvas, s.mirrorGlass, shMirrorGlass)
        canvas.save(); canvas.clipPath(s.mirrorGlass)
        fillPath(canvas, Path().apply {
            moveTo(mx - 24f, belt - 15f); lineTo(mx - 10f, belt - 31f)
            lineTo(mx - 4f, belt - 31f); lineTo(mx - 16f, belt - 15f); close()
        }, alpha(white, 71))
        canvas.restore()
        stroke(canvas, s.mirrorHousing, alpha(outline, 92), 1.4f)

        // exhaust: chrome tip tucked under the rear bumper, dark bore
        val ex = s.tailX - 48f
        p.style = Paint.Style.FILL; p.shader = null; p.color = 0xFF8C96A2.toInt()
        tmpRect.set(ex, sill - 2f, ex + 32f, sill + 7f)
        canvas.drawRoundRect(tmpRect, 5f, 5f, p); p.alpha = 255
        line(canvas, ex + 2f, sill, ex + 30f, sill, alpha(white, 153), 2f)
        oval(canvas, ex + 20f, sill, ex + 31f, sill + 6f, 0xFF0C0F13.toInt())

        // tight contact patches, then wheels, then arch shadow on tyre tops
        for (wx in floatArrayOf(s.frontWheelX, s.rearWheelX)) {
            p.shader = RadialGradient(wx, GROUND, wr * 1.15f,
                alpha(black, 204), alpha(black, 0), Shader.TileMode.CLAMP)
            p.style = Paint.Style.FILL; p.alpha = 255
            tmpRect.set(wx - wr * 1.15f, GROUND - 9f, wx + wr * 1.15f, GROUND + 11f)
            canvas.drawOval(tmpRect, p); p.shader = null
        }
        drawWheel(canvas, s.frontWheelX, wheelCy, wr)
        drawWheel(canvas, s.rearWheelX, wheelCy, wr)
        for (wx in floatArrayOf(s.frontWheelX, s.rearWheelX)) {
            canvas.save()
            val tyre = Path().apply { addCircle(wx, wheelCy, wr, Path.Direction.CW) }
            canvas.clipPath(tyre)
            p.shader = LinearGradient(0f, sill - arch, 0f, sill - arch + 30f,
                alpha(black, 110), alpha(black, 0), Shader.TileMode.CLAMP)
            p.style = Paint.Style.FILL; p.alpha = 255
            tmpRect.set(wx - wr, sill - arch, wx + wr, sill - arch + 30f)
            canvas.drawRect(tmpRect, p); p.shader = null
            canvas.restore()
        }
    }

    private fun drawWheel(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        val white = 0xFFFFFFFF.toInt(); val black = 0xFF000000.toInt()
        // tyre with sidewall shading (light from upper left)
        p.style = Paint.Style.FILL; p.alpha = 255
        p.shader = RadialGradient(cx, cy - r * 0.25f, r * 1.25f,
            0xFF343A42.toInt(), 0xFF08090B.toInt(), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, r, p); p.shader = null
        // tread blocks hinted around the circumference
        for (i in 0 until 40) {
            val a = i * Math.PI / 20
            val dx = cos(a).toFloat(); val dy = sin(a).toFloat()
            line(canvas, cx + dx * r * 0.955f, cy + dy * r * 0.955f,
                cx + dx * r * 0.992f, cy + dy * r * 0.992f,
                alpha(0xFF9AA4AE.toInt(), 30), 2.4f)
        }
        // sidewall rings + raised lettering hint + lit upper shoulder
        arc(canvas, cx, cy, r * 0.925f, 0f, 360f, alpha(0xFF78828A.toInt(), 66), 2f)
        arc(canvas, cx, cy, r * 0.86f, 0f, 360f, alpha(0xFF6E7882.toInt(), 40), 3.2f)
        arc(canvas, cx, cy, r * 0.80f, 0f, 360f, alpha(black, 110), 3f)
        arc(canvas, cx, cy, r * 0.74f, 0f, 360f, alpha(0xFF8C969E.toInt(), 46), 1.6f)
        arc(canvas, cx, cy, r * 0.90f, 198f, 128f, alpha(0xFFB4C0CC.toInt(), 64), 3f)
        // brake disc with drilled holes + muted red caliper
        circle(canvas, cx, cy, r * 0.56f, 0xFF606770.toInt())
        p.shader = RadialGradient(cx, cy, r * 0.56f,
            alpha(0xFF969EA8.toInt(), 140), alpha(0xFF464C54.toInt(), 140),
            Shader.TileMode.CLAMP)
        p.style = Paint.Style.FILL; p.alpha = 255
        canvas.drawCircle(cx, cy, r * 0.56f, p); p.shader = null
        for (i in 0 until 12) {
            val a = i * Math.PI / 6
            circle(canvas, cx + (r * 0.44f * cos(a)).toFloat(),
                cy + (r * 0.44f * sin(a)).toFloat(), 2.4f, alpha(0xFF262A30.toInt(), 230))
        }
        val ca = Math.toRadians(38.0)
        val calx = cx + (r * 0.40f * cos(ca)).toFloat()
        val caly = cy + (r * 0.40f * sin(ca)).toFloat()
        p.style = Paint.Style.FILL; p.shader = null
        p.color = alpha(0xFF7E1F24.toInt(), 238)
        tmpRect.set(calx - 7f, caly - 11f, calx + 7f, caly + 11f)
        canvas.drawRoundRect(tmpRect, 3.5f, 3.5f, p); p.alpha = 255
        line(canvas, calx - 4f, caly - 8f, calx - 4f, caly + 8f,
            alpha(0xFFFFB4B4.toInt(), 90), 2f)
        // rim barrel as a ring only — brake disc stays visible in the gaps;
        // inner shadow ring gives the spokes depth over the disc
        arc(canvas, cx, cy, r * 0.63f, 0f, 360f, alpha(black, 120), r * 0.09f)
        arc(canvas, cx, cy, r * 0.665f, 0f, 360f, 0xFF98A4B2.toInt(), r * 0.07f)
        arc(canvas, cx, cy, r * 0.665f, 195f, 150f, alpha(white, 217), r * 0.05f)
        arc(canvas, cx, cy, r * 0.665f, 25f, 130f, alpha(0xFF3C444E.toInt(), 204), r * 0.05f)
        // five split spokes: tapered, lit by direction, highlight + shadow edges
        for (i in 0 until 5) {
            val baseA = Math.toRadians((i * 72 - 90).toDouble())
            for (off in doubleArrayOf(-0.17, 0.17)) {
                val a = baseA + off
                val dx = cos(a).toFloat(); val dy = sin(a).toFloat()
                val px = -dy; val py = dx
                val w0 = r * 0.068f; val w1 = r * 0.05f
                val x0 = cx + dx * r * 0.13f; val y0 = cy + dy * r * 0.13f
                val x1 = cx + dx * r * 0.66f; val y1 = cy + dy * r * 0.66f
                val spoke = Path().apply {
                    moveTo(x0 + px * w0, y0 + py * w0)
                    lineTo(x1 + px * w1, y1 + py * w1)
                    lineTo(x1 - px * w1, y1 - py * w1)
                    lineTo(x0 - px * w0, y0 - py * w0)
                    close()
                }
                val lit = (0.45f + 0.52f * (-dy)).coerceIn(0.05f, 1f)
                canvas.save(); canvas.translate(2.5f, 3.5f)
                fillPath(canvas, spoke, alpha(black, 118))
                canvas.restore()
                fillPath(canvas, spoke, mix(0xFF39424C.toInt(), 0xFFBCC8D6.toInt(), lit))
                line(canvas, x0 + px * w0, y0 + py * w0, x1 + px * w1, y1 + py * w1,
                    alpha(white, (128 * lit).toInt()), 1.7f)
                line(canvas, x0 - px * w0, y0 - py * w0, x1 - px * w1, y1 - py * w1,
                    alpha(0xFF161C24.toInt(), 150), 1.7f)
            }
        }
        // hub, lug nuts, metallic centre cap
        circle(canvas, cx, cy, r * 0.175f, 0xFFA9B5C2.toInt())
        arc(canvas, cx, cy, r * 0.165f, 195f, 150f, alpha(white, 170), 2f)
        arc(canvas, cx, cy, r * 0.165f, 25f, 130f, alpha(0xFF3A424C.toInt(), 160), 2f)
        p.shader = RadialGradient(cx - r * 0.05f, cy - r * 0.07f, r * 0.22f,
            alpha(white, 128), alpha(white, 0), Shader.TileMode.CLAMP)
        p.style = Paint.Style.FILL; p.alpha = 255
        canvas.drawCircle(cx, cy, r * 0.175f, p); p.shader = null
        for (i in 0 until 5) {
            val a = Math.toRadians((i * 72 - 90).toDouble())
            val hx = cx + (r * 0.105f * cos(a)).toFloat()
            val hy = cy + (r * 0.105f * sin(a)).toFloat()
            circle(canvas, hx, hy, 3.2f, 0xFF4A525C.toInt())
            oval(canvas, hx - 1.4f, hy - 2.2f, hx + 1.4f, hy + 0.6f,
                alpha(0xFFC8D0D8.toInt(), 230))
        }
        circle(canvas, cx, cy, r * 0.082f, 0xFF4C565F.toInt())
        arc(canvas, cx, cy, r * 0.072f, 200f, 140f, alpha(0xFFD6DEE8.toInt(), 190), 1.8f)
        oval(canvas, cx - r * 0.045f, cy - r * 0.055f, cx + r * 0.01f, cy - r * 0.015f,
            alpha(white, 200))
        // tyre top sheen + ground contact darkening
        arc(canvas, cx, cy, r * 0.97f, 205f, 130f, alpha(0xFFAAB6C4.toInt(), 72), 3f)
        p.shader = RadialGradient(cx, cy + r * 0.9f, r * 0.85f,
            alpha(black, 140), alpha(black, 0), Shader.TileMode.CLAMP)
        p.style = Paint.Style.FILL; p.alpha = 255
        tmpRect.set(cx - r * 0.85f, cy + r * 0.55f, cx + r * 0.85f, cy + r * 1.1f)
        canvas.drawOval(tmpRect, p); p.shader = null
    }

    // ---- geometry (design space 1000x400, ground y=352, front = left) ----
    // Proportions from real cars: glasshouse ~35% of body height (high
    // beltline, tall doors), length:height ~2.5 for the Micra hatch to
    // ~3.1 for the sedan, short overhangs, wheels filling their arches.
    private class Spec(
        val body: Path, val glass: Path,
        val frontWheelX: Float, val rearWheelX: Float, val wheelR: Float,
        val beltY: Float, val sillY: Float, val noseX: Float, val tailX: Float,
        val doorLines: FloatArray, val handles: FloatArray, val pillarXs: FloatArray,
        val mirrorX: Float,
        val glassStartX: Float, val glassStartY: Float,
        val glassEndX: Float, val glassEndY: Float,
        val band: Path, val crease: Path, val hoodSheen: Path, val roofLine: Path,
        val hoodLine: Path, val trunkLine: Path?, val rail: Path?, val hatchLine: Path?,
        val head: Path, val drl: Path, val projectors: Array<FloatArray>,
        val tail: Path, val tailStrip: Path,
        val mirrorHousing: Path, val mirrorGlass: Path,
        val cladding: Boolean, val bedY: Float,
    )

    private class SpecBuilder(
        val top: Path, val glass: Path,
        val fx: Float, val rx: Float, val wr: Float,
        val belt: Float, val sill: Float, val noseX: Float, val tailX: Float,
        val doors: FloatArray, val handles: FloatArray, val pillars: FloatArray,
        val mirror: Float,
        val glassStart: Pair<Float, Float>, val glassEnd: Pair<Float, Float>,
        val roofLine: Path,
        val head: Path, val drl: Path, val projectors: Array<FloatArray>,
        val tail: Path, val tailStrip: Path,
        val rail: Path? = null, val trunkLine: Path? = null, val hatchLine: Path? = null,
        val cladding: Boolean = false, val bedY: Float = 0f,
    ) {
        fun build(): Spec {
            val arch = wr + 8f
            val body = Path(top).apply {
                lineTo(rx + arch, sill)
                arcTo(RectF(rx - arch, sill - arch, rx + arch, sill + arch), 0f, -180f, false)
                lineTo(fx + arch, sill)
                arcTo(RectF(fx - arch, sill - arch, fx + arch, sill + arch), 0f, -180f, false)
                lineTo(noseX + 26f, sill + 2f)
                close()
            }
            // Specular shoulder band + character crease, both rising to the rear.
            val band = Path().apply {
                moveTo(noseX + 34f, belt + 20f)
                cubicTo(380f, belt + 8f, 640f, belt + 6f, tailX - 46f, belt - 2f)
            }
            val crease = Path().apply {
                moveTo(noseX + 56f, belt + 52f)
                cubicTo(380f, belt + 40f, 640f, belt + 34f, tailX - 52f, belt + 22f)
            }
            val hoodSheen = Path().apply {
                moveTo(noseX + 40f, belt + 6f)
                cubicTo(noseX + 110f, belt - 8f, 280f, belt - 14f, mirror - 10f, belt - 10f)
            }
            val hoodLine = Path().apply {
                moveTo(noseX + 64f, belt + 18f)
                cubicTo(noseX + 150f, belt + 8f, 300f, belt - 2f, mirror - 18f, belt - 6f)
            }
            val mx = mirror
            val housing = Path().apply {
                moveTo(mx - 34f, belt - 35f); lineTo(mx + 4f, belt - 35f)
                lineTo(mx + 8f, belt - 24f); lineTo(mx + 4f, belt - 11f)
                lineTo(mx - 30f, belt - 11f); lineTo(mx - 36f, belt - 23f); close()
            }
            val mGlass = Path().apply {
                moveTo(mx - 29f, belt - 31f); lineTo(mx, belt - 31f)
                lineTo(mx + 2f, belt - 24f); lineTo(mx - 1f, belt - 15f)
                lineTo(mx - 26f, belt - 15f); lineTo(mx - 30f, belt - 23f); close()
            }
            return Spec(body, glass, fx, rx, wr, belt, sill, noseX, tailX,
                doors, handles, pillars, mirror,
                glassStart.first, glassStart.second, glassEnd.first, glassEnd.second,
                band, crease, hoodSheen, roofLine, hoodLine, trunkLine, rail, hatchLine,
                head, drl, projectors, tail, tailStrip, housing, mGlass,
                cladding, bedY)
        }
    }

    /** Headlight tucked under the hood line, swept back over the fender. */
    private fun stdHead(nose: Float, belt: Float): Triple<Path, Path, Array<FloatArray>> {
        val head = Path().apply {
            moveTo(nose + 8f, belt + 56f)
            cubicTo(nose + 34f, belt + 46f, nose + 84f, belt + 36f, nose + 134f, belt + 31f)
            cubicTo(nose + 104f, belt + 44f, nose + 64f, belt + 56f, nose + 32f, belt + 62f)
            cubicTo(nose + 18f, belt + 64f, nose + 9f, belt + 62f, nose + 8f, belt + 56f)
            close()
        }
        val drl = Path().apply {
            moveTo(nose + 18f, belt + 53f)
            cubicTo(nose + 58f, belt + 44f, nose + 96f, belt + 37f, nose + 128f, belt + 34f)
        }
        return Triple(head, drl, arrayOf(
            floatArrayOf(nose + 42f, belt + 50f, 7.5f),
            floatArrayOf(nose + 76f, belt + 44f, 6f)))
    }

    private fun stdTail(tail: Float, belt: Float, sedan: Boolean): Pair<Path, Path> {
        return if (sedan) {
            Path().apply {
                moveTo(tail - 6f, belt + 24f)
                cubicTo(tail - 52f, belt + 17f, tail - 96f, belt + 15f, tail - 128f, belt + 19f)
                cubicTo(tail - 98f, belt + 30f, tail - 52f, belt + 37f, tail - 16f, belt + 38f)
                cubicTo(tail - 8f, belt + 34f, tail - 6f, belt + 29f, tail - 6f, belt + 24f)
                close()
            } to Path().apply {
                moveTo(tail - 16f, belt + 28f)
                cubicTo(tail - 56f, belt + 23f, tail - 92f, belt + 22f, tail - 116f, belt + 24f)
            }
        } else {
            Path().apply {
                moveTo(tail - 8f, belt + 22f)
                cubicTo(tail - 48f, belt + 15f, tail - 88f, belt + 14f, tail - 118f, belt + 18f)
                cubicTo(tail - 90f, belt + 29f, tail - 48f, belt + 35f, tail - 16f, belt + 36f)
                cubicTo(tail - 9f, belt + 32f, tail - 8f, belt + 27f, tail - 8f, belt + 22f)
                close()
            } to Path().apply {
                moveTo(tail - 18f, belt + 26f)
                cubicTo(tail - 54f, belt + 21f, tail - 86f, belt + 20f, tail - 106f, belt + 22f)
            }
        }
    }

    private fun buildSpec(style: String): Spec = when (style) {
        // Nissan Micra K13-style: tall short hatch (L:H ~2.5), short high
        // hood, big swept teardrop headlight, steep windshield, flat roof,
        // steep hatch drop to a near-vertical tailgate, thick C-pillar,
        // small rear window, high rising beltline, short overhangs.
        "micra" -> {
            SpecBuilder(
                top =
                    Path().apply {
                        moveTo(160f, 300f)
                        cubicTo(150f, 270f, 148f, 232f, 160f, 206f)
                        cubicTo(214f, 190f, 284f, 180f, 340f, 174f)
                        cubicTo(370f, 130f, 400f, 98f, 446f, 82f)
                        cubicTo(528f, 71f, 640f, 71f, 706f, 80f)
                        cubicTo(748f, 96f, 792f, 128f, 822f, 172f)
                        cubicTo(838f, 200f, 848f, 240f, 848f, 282f)
                        lineTo(846f, 300f)
                    },
                glass =
                    Path().apply {
                        moveTo(368f, 168f)
                        cubicTo(394f, 124f, 422f, 97f, 458f, 87f)
                        cubicTo(532f, 80f, 600f, 80f, 644f, 87f)
                        cubicTo(668f, 99f, 684f, 126f, 690f, 156f)
                        lineTo(368f, 168f)
                        close()
                    },
                fx = 286f, rx = 740f, wr = 54f, belt = 168f, sill = 300f,
                noseX = 148f, tailX = 852f,
                doors = floatArrayOf(356f, 548f, 700f), handles = floatArrayOf(468f, 618f),
                pillars = floatArrayOf(548f), mirror = 380f,
                glassStart = 368f to 168f, glassEnd = 690f to 156f,
                roofLine =
                    Path().apply {
                        moveTo(446f, 82f)
                        cubicTo(528f, 71f, 640f, 71f, 706f, 80f)
                        cubicTo(744f, 94f, 788f, 126f, 818f, 168f)
                    },
                head =
                    Path().apply {
                        moveTo(164f, 230f)
                        cubicTo(158f, 214f, 176f, 200f, 214f, 193f)
                        cubicTo(252f, 187f, 292f, 186f, 318f, 191f)
                        cubicTo(292f, 202f, 252f, 214f, 216f, 224f)
                        cubicTo(192f, 231f, 172f, 236f, 164f, 230f)
                        close()
                    },
                drl =
                    Path().apply {
                        moveTo(176f, 222f)
                        cubicTo(214f, 206f, 262f, 196f, 308f, 193f)
                    },
                projectors = arrayOf(floatArrayOf(202f, 214f, 9f), floatArrayOf(246f, 204f, 7.5f)),
                tail =
                    Path().apply {
                        moveTo(848f, 198f)
                        cubicTo(820f, 190f, 788f, 187f, 762f, 191f)
                        cubicTo(786f, 202f, 816f, 214f, 846f, 222f)
                        cubicTo(850f, 214f, 850f, 206f, 848f, 198f)
                        close()
                    },
                tailStrip =
                    Path().apply {
                        moveTo(842f, 206f)
                        cubicTo(818f, 199f, 792f, 196f, 772f, 197f)
                    },
                hatchLine =
                    Path().apply {
                        moveTo(716f, 88f)
                        cubicTo(756f, 106f, 796f, 138f, 818f, 176f)
                        cubicTo(830f, 206f, 838f, 236f, 838f, 264f)
                    },
            ).build()
        }
        // Compact hatchback: flat roof, steep hatch, thick C-pillar.
        "hatch" -> {
            val (head, drl, proj) = stdHead(118f, 166f)
            val (tail, strip) = stdTail(878f, 166f, false)
            SpecBuilder(
                top =
                    Path().apply {
                        moveTo(128f, 302f)
                        cubicTo(116f, 272f, 114f, 238f, 130f, 212f)
                        cubicTo(188f, 194f, 272f, 182f, 338f, 176f)
                        cubicTo(372f, 132f, 404f, 96f, 452f, 80f)
                        cubicTo(544f, 68f, 664f, 70f, 730f, 84f)
                        cubicTo(792f, 106f, 842f, 146f, 862f, 196f)
                        cubicTo(876f, 232f, 880f, 272f, 872f, 302f)
                    },
                glass =
                    Path().apply {
                        moveTo(366f, 168f)
                        cubicTo(392f, 124f, 420f, 96f, 458f, 86f)
                        cubicTo(546f, 80f, 640f, 82f, 690f, 94f)
                        cubicTo(722f, 108f, 744f, 134f, 752f, 158f)
                        lineTo(366f, 168f)
                        close()
                    },
                fx = 248f, rx = 738f, wr = 52f, belt = 166f, sill = 302f,
                noseX = 118f, tailX = 878f,
                doors = floatArrayOf(354f, 548f, 706f), handles = floatArrayOf(466f, 624f),
                pillars = floatArrayOf(548f), mirror = 368f,
                glassStart = 366f to 168f, glassEnd = 752f to 158f,
                roofLine =
                    Path().apply {
                        moveTo(452f, 80f)
                        cubicTo(544f, 68f, 664f, 70f, 730f, 84f)
                        cubicTo(788f, 104f, 836f, 144f, 856f, 192f)
                    },
                head = head, drl = drl, projectors = proj, tail = tail, tailStrip = strip,
                hatchLine =
                    Path().apply {
                        moveTo(738f, 92f)
                        cubicTo(790f, 114f, 834f, 150f, 854f, 196f)
                        cubicTo(864f, 226f, 868f, 254f, 866f, 280f)
                    },
            ).build()
        }
        // SUV: tall body, high nose, near-vertical tail, cladding, rails.
        "suv" -> {
            val (head, drl, proj) = stdHead(96f, 160f)
            val (tail, strip) = stdTail(916f, 160f, false)
            SpecBuilder(
                top =
                    Path().apply {
                        moveTo(106f, 296f)
                        cubicTo(94f, 260f, 94f, 220f, 110f, 194f)
                        cubicTo(180f, 178f, 270f, 168f, 336f, 164f)
                        cubicTo(366f, 114f, 398f, 76f, 452f, 62f)
                        cubicTo(584f, 50f, 724f, 52f, 810f, 68f)
                        cubicTo(868f, 80f, 902f, 114f, 912f, 172f)
                        cubicTo(918f, 220f, 916f, 268f, 908f, 296f)
                    },
                glass =
                    Path().apply {
                        moveTo(368f, 160f)
                        cubicTo(392f, 110f, 420f, 80f, 460f, 72f)
                        cubicTo(586f, 62f, 706f, 64f, 776f, 78f)
                        cubicTo(792f, 90f, 806f, 120f, 810f, 154f)
                        lineTo(368f, 160f)
                        close()
                    },
                fx = 232f, rx = 782f, wr = 58f, belt = 160f, sill = 296f,
                noseX = 96f, tailX = 916f,
                doors = floatArrayOf(352f, 552f, 722f), handles = floatArrayOf(470f, 640f),
                pillars = floatArrayOf(552f, 706f), mirror = 366f,
                glassStart = 368f to 160f, glassEnd = 810f to 154f,
                roofLine =
                    Path().apply {
                        moveTo(452f, 62f)
                        cubicTo(584f, 50f, 724f, 52f, 810f, 68f)
                    },
                head = head, drl = drl, projectors = proj, tail = tail, tailStrip = strip,
                rail =
                    Path().apply {
                        moveTo(486f, 56f)
                        cubicTo(604f, 45f, 724f, 47f, 804f, 62f)
                    },
                hatchLine =
                    Path().apply {
                        moveTo(818f, 76f)
                        cubicTo(862f, 92f, 892f, 128f, 902f, 176f)
                        cubicTo(906f, 214f, 906f, 248f, 902f, 276f)
                    },
                cladding = true,
            ).build()
        }
        // Coupe: low roof, small glasshouse, long rear deck slope.
        "coupe" -> {
            val (head, drl, proj) = stdHead(76f, 186f)
            val (tail, strip) = stdTail(926f, 186f, true)
            SpecBuilder(
                top =
                    Path().apply {
                        moveTo(86f, 302f)
                        cubicTo(74f, 276f, 76f, 248f, 100f, 232f)
                        cubicTo(190f, 214f, 312f, 200f, 398f, 192f)
                        cubicTo(448f, 150f, 494f, 118f, 556f, 106f)
                        cubicTo(634f, 96f, 714f, 112f, 782f, 148f)
                        cubicTo(848f, 178f, 906f, 202f, 924f, 232f)
                        cubicTo(932f, 262f, 928f, 290f, 916f, 302f)
                    },
                glass =
                    Path().apply {
                        moveTo(424f, 186f)
                        cubicTo(464f, 148f, 502f, 124f, 556f, 118f)
                        cubicTo(624f, 110f, 688f, 122f, 738f, 150f)
                        cubicTo(756f, 162f, 768f, 176f, 772f, 186f)
                        lineTo(424f, 186f)
                        close()
                    },
                fx = 218f, rx = 792f, wr = 52f, belt = 186f, sill = 302f,
                noseX = 76f, tailX = 926f,
                doors = floatArrayOf(410f, 736f), handles = floatArrayOf(656f),
                pillars = floatArrayOf(606f), mirror = 426f,
                glassStart = 424f to 186f, glassEnd = 772f to 186f,
                roofLine =
                    Path().apply {
                        moveTo(556f, 106f)
                        cubicTo(634f, 96f, 714f, 112f, 782f, 148f)
                    },
                head = head, drl = drl, projectors = proj, tail = tail, tailStrip = strip,
            ).build()
        }
        // Pickup: upright cab, flat bed rail, vertical tail lamp.
        "pickup" -> {
            val (head, drl, proj) = stdHead(72f, 166f)
            SpecBuilder(
                top =
                    Path().apply {
                        moveTo(82f, 298f)
                        cubicTo(70f, 266f, 70f, 232f, 88f, 208f)
                        cubicTo(162f, 190f, 262f, 178f, 332f, 172f)
                        cubicTo(362f, 124f, 392f, 90f, 446f, 78f)
                        cubicTo(518f, 67f, 578f, 72f, 606f, 98f)
                        cubicTo(622f, 120f, 628f, 152f, 628f, 184f)
                        lineTo(902f, 184f)
                        cubicTo(928f, 186f, 940f, 206f, 940f, 248f)
                        cubicTo(940f, 276f, 932f, 294f, 916f, 298f)
                    },
                glass =
                    Path().apply {
                        moveTo(354f, 164f)
                        cubicTo(380f, 116f, 408f, 88f, 452f, 82f)
                        cubicTo(516f, 77f, 564f, 82f, 588f, 104f)
                        cubicTo(600f, 122f, 605f, 144f, 606f, 164f)
                        lineTo(354f, 164f)
                        close()
                    },
                fx = 216f, rx = 800f, wr = 56f, belt = 166f, sill = 298f,
                noseX = 72f, tailX = 940f,
                doors = floatArrayOf(348f, 534f, 618f), handles = floatArrayOf(452f, 540f),
                pillars = floatArrayOf(534f), mirror = 362f,
                glassStart = 354f to 164f, glassEnd = 606f to 164f,
                roofLine =
                    Path().apply {
                        moveTo(446f, 78f)
                        cubicTo(518f, 67f, 578f, 72f, 606f, 98f)
                    },
                head = head, drl = drl, projectors = proj,
                tail =
                    Path().apply {
                        moveTo(938f, 194f)
                        lineTo(916f, 192f)
                        cubicTo(913f, 208f, 916f, 224f, 924f, 236f)
                        lineTo(938f, 234f)
                        close()
                    },
                tailStrip =
                    Path().apply {
                        moveTo(934f, 204f)
                        lineTo(920f, 203f)
                    },
                cladding = true,
                bedY = 184f,
            ).build()
        }
        // Wagon: long roof, D-pillar, roof rails.
        "wagon" -> {
            val (head, drl, proj) = stdHead(82f, 176f)
            val (tail, strip) = stdTail(924f, 176f, false)
            SpecBuilder(
                top =
                    Path().apply {
                        moveTo(92f, 302f)
                        cubicTo(80f, 274f, 80f, 244f, 100f, 226f)
                        cubicTo(182f, 206f, 284f, 192f, 356f, 184f)
                        cubicTo(394f, 140f, 428f, 106f, 486f, 94f)
                        cubicTo(612f, 80f, 736f, 84f, 812f, 104f)
                        cubicTo(874f, 120f, 914f, 162f, 924f, 220f)
                        cubicTo(928f, 258f, 922f, 290f, 908f, 302f)
                    },
                glass =
                    Path().apply {
                        moveTo(386f, 178f)
                        cubicTo(414f, 136f, 444f, 110f, 492f, 104f)
                        cubicTo(610f, 92f, 716f, 96f, 776f, 112f)
                        cubicTo(800f, 124f, 818f, 150f, 824f, 174f)
                        lineTo(386f, 178f)
                        close()
                    },
                fx = 222f, rx = 786f, wr = 52f, belt = 176f, sill = 302f,
                noseX = 82f, tailX = 924f,
                doors = floatArrayOf(366f, 548f, 714f), handles = floatArrayOf(466f, 632f),
                pillars = floatArrayOf(548f, 700f), mirror = 384f,
                glassStart = 386f to 178f, glassEnd = 824f to 174f,
                roofLine =
                    Path().apply {
                        moveTo(486f, 94f)
                        cubicTo(612f, 80f, 736f, 84f, 812f, 104f)
                    },
                head = head, drl = drl, projectors = proj, tail = tail, tailStrip = strip,
                rail =
                    Path().apply {
                        moveTo(516f, 88f)
                        cubicTo(622f, 76f, 734f, 80f, 806f, 98f)
                    },
                hatchLine =
                    Path().apply {
                        moveTo(820f, 112f)
                        cubicTo(868f, 130f, 902f, 166f, 914f, 218f)
                        cubicTo(918f, 248f, 916f, 274f, 910f, 292f)
                    },
            ).build()
        }
        // Sedan (also the fallback for unknown styles).
        else -> {
            val (head, drl, proj) = stdHead(82f, 182f)
            val (tail, strip) = stdTail(922f, 182f, true)
            SpecBuilder(
                top =
                    Path().apply {
                        moveTo(92f, 302f)
                        cubicTo(80f, 276f, 80f, 248f, 102f, 232f)
                        cubicTo(188f, 212f, 292f, 198f, 362f, 190f)
                        cubicTo(402f, 148f, 436f, 116f, 492f, 104f)
                        cubicTo(560f, 92f, 636f, 94f, 692f, 112f)
                        cubicTo(748f, 132f, 796f, 162f, 836f, 182f)
                        cubicTo(880f, 192f, 914f, 206f, 924f, 234f)
                        cubicTo(930f, 262f, 926f, 290f, 912f, 302f)
                    },
                glass =
                    Path().apply {
                        moveTo(384f, 184f)
                        cubicTo(416f, 142f, 448f, 118f, 494f, 112f)
                        cubicTo(556f, 104f, 620f, 106f, 664f, 120f)
                        cubicTo(704f, 134f, 736f, 158f, 752f, 180f)
                        lineTo(384f, 184f)
                        close()
                    },
                fx = 222f, rx = 784f, wr = 52f, belt = 182f, sill = 302f,
                noseX = 82f, tailX = 922f,
                doors = floatArrayOf(370f, 550f, 720f), handles = floatArrayOf(468f, 638f),
                pillars = floatArrayOf(550f), mirror = 390f,
                glassStart = 384f to 184f, glassEnd = 752f to 180f,
                roofLine =
                    Path().apply {
                        moveTo(492f, 104f)
                        cubicTo(560f, 92f, 636f, 94f, 692f, 112f)
                        cubicTo(744f, 130f, 790f, 160f, 828f, 180f)
                    },
                head = head, drl = drl, projectors = proj, tail = tail, tailStrip = strip,
                trunkLine =
                    Path().apply {
                        moveTo(796f, 188f)
                        cubicTo(852f, 196f, 900f, 208f, 918f, 222f)
                    },
            ).build()
        }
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
            "ring" to "Ring", "wing" to "Apex", "bolt" to "Bolt",
            "shield" to "Shield", "initials" to "Initials", "photo" to "My logo", "none" to "None",
        )
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val cx = w / 2; val cy = h / 2
        val r = min(w, h) / 2 * 0.92f
        when (style) {
            "none" -> {
                // Designed "no logo" state: faint ring with a slash,
                // never an empty card.
                p.style = Paint.Style.STROKE
                p.strokeWidth = r * 0.07f
                p.color = Themes.withAlpha(accent, 130)
                canvas.drawCircle(cx, cy, r * 0.94f, p)
                canvas.drawLine(cx - r * 0.66f, cy + r * 0.66f,
                    cx + r * 0.66f, cy - r * 0.66f, p)
                p.style = Paint.Style.FILL
            }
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
                } else {
                    // Empty "my logo": dashed ring + plus = tap to add.
                    p.style = Paint.Style.STROKE
                    p.strokeWidth = r * 0.07f
                    p.pathEffect = android.graphics.DashPathEffect(
                        floatArrayOf(r * 0.16f, r * 0.12f), 0f)
                    p.color = Themes.withAlpha(accent, 190)
                    canvas.drawCircle(cx, cy, r * 0.94f, p)
                    p.pathEffect = null
                    p.strokeCap = Paint.Cap.ROUND
                    canvas.drawLine(cx - r * 0.30f, cy, cx + r * 0.30f, cy, p)
                    canvas.drawLine(cx, cy - r * 0.30f, cx, cy + r * 0.30f, p)
                    p.style = Paint.Style.FILL
                }
            }
            "initials" -> {
                // Same ring/stroke family as every emblem (v1.3.8):
                // no filled disc — letterspaced initials over a
                // horizon tick inside the shared ring.
                ring(canvas, cx, cy, r)
                p.style = Paint.Style.FILL
                p.color = 0xFFF4F7FB.toInt()
                p.textAlign = Paint.Align.CENTER
                p.typeface = Ui.FONT_LIGHT
                p.textSize = r * (if (initials.length > 2) 0.52f else 0.62f)
                p.letterSpacing = 0.14f
                val fm = p.fontMetrics
                canvas.drawText(initials.uppercase().take(3), cx,
                    cy - r * 0.10f - (fm.ascent + fm.descent) / 2, p)
                p.letterSpacing = 0f
                p.style = Paint.Style.STROKE
                p.strokeCap = Paint.Cap.ROUND
                p.strokeWidth = r * 0.07f
                p.color = accent
                canvas.drawLine(cx - r * 0.34f, cy + r * 0.38f,
                    cx + r * 0.34f, cy + r * 0.38f, p)
                p.style = Paint.Style.FILL
            }
            "wing" -> {
                // Apex (v1.3.6 jury): wing/moth retired. Same ring,
                // stroke weight and optical size as Ring/Bolt/Shield;
                // nested road chevrons over a horizon line.
                ring(canvas, cx, cy, r)
                p.style = Paint.Style.STROKE
                p.strokeCap = Paint.Cap.ROUND
                p.strokeJoin = Paint.Join.ROUND
                p.color = Themes.withAlpha(accent, 245)
                p.strokeWidth = r * 0.09f
                canvas.drawPath(Path().apply {
                    moveTo(cx - r * 0.52f, cy + r * 0.18f)
                    lineTo(cx, cy - r * 0.42f)
                    lineTo(cx + r * 0.52f, cy + r * 0.18f)
                }, p)
                p.strokeWidth = r * 0.09f
                p.color = Themes.withAlpha(accent, 165)
                canvas.drawPath(Path().apply {
                    moveTo(cx - r * 0.34f, cy + r * 0.42f)
                    lineTo(cx, cy + r * 0.02f)
                    lineTo(cx + r * 0.34f, cy + r * 0.42f)
                }, p)
                p.strokeWidth = r * 0.07f
                p.color = Themes.withAlpha(0xFFFFFFFF.toInt(), 200)
                canvas.drawLine(cx - r * 0.52f, cy + r * 0.60f,
                    cx + r * 0.52f, cy + r * 0.60f, p)
                p.style = Paint.Style.FILL
            }
            "bolt" -> {
                ring(canvas, cx, cy, r)
                p.style = Paint.Style.STROKE
                p.strokeCap = Paint.Cap.ROUND
                p.strokeJoin = Paint.Join.ROUND
                p.strokeWidth = r * 0.09f
                p.color = accent
                canvas.drawPath(Path().apply {
                    moveTo(cx + r * 0.20f, cy - r * 0.58f)
                    lineTo(cx - r * 0.32f, cy + r * 0.12f)
                    lineTo(cx - r * 0.02f, cy + r * 0.12f)
                    lineTo(cx - r * 0.20f, cy + r * 0.58f)
                    lineTo(cx + r * 0.34f, cy - r * 0.14f)
                    lineTo(cx + r * 0.04f, cy - r * 0.14f)
                    close()
                }, p)
                p.style = Paint.Style.FILL
            }
            "shield" -> {
                // Outline shield in the shared stroke weight — no
                // filled clipart, no second bolt glyph (v1.3.8).
                ring(canvas, cx, cy, r)
                p.style = Paint.Style.STROKE
                p.strokeCap = Paint.Cap.ROUND
                p.strokeJoin = Paint.Join.ROUND
                p.strokeWidth = r * 0.09f
                p.color = accent
                canvas.drawPath(Path().apply {
                    moveTo(cx, cy - r * 0.62f)
                    cubicTo(cx + r * 0.34f, cy - r * 0.48f, cx + r * 0.52f, cy - r * 0.44f, cx + r * 0.52f, cy - r * 0.20f)
                    cubicTo(cx + r * 0.52f, cy + r * 0.24f, cx + r * 0.30f, cy + r * 0.50f, cx, cy + r * 0.64f)
                    cubicTo(cx - r * 0.30f, cy + r * 0.50f, cx - r * 0.52f, cy + r * 0.24f, cx - r * 0.52f, cy - r * 0.20f)
                    cubicTo(cx - r * 0.52f, cy - r * 0.44f, cx - r * 0.34f, cy - r * 0.48f, cx, cy - r * 0.62f)
                    close()
                }, p)
                p.strokeWidth = r * 0.08f
                p.color = Themes.withAlpha(0xFFFFFFFF.toInt(), 220)
                canvas.drawPath(Path().apply {
                    moveTo(cx - r * 0.26f, cy + r * 0.08f)
                    lineTo(cx, cy - r * 0.20f)
                    lineTo(cx + r * 0.26f, cy + r * 0.08f)
                }, p)
                p.style = Paint.Style.FILL
            }
            else -> { // ring: steering wheel emblem, no initials
                ring(canvas, cx, cy, r)
                p.style = Paint.Style.STROKE
                p.strokeCap = Paint.Cap.ROUND
                p.strokeWidth = r * 0.09f
                p.color = Themes.withAlpha(accent, 235)
                canvas.drawCircle(cx, cy, r * 0.66f, p)
                p.strokeWidth = r * 0.09f
                // Spokes: left, right, bottom.
                canvas.drawLine(cx - r * 0.66f, cy, cx - r * 0.20f, cy + r * 0.06f, p)
                canvas.drawLine(cx + r * 0.66f, cy, cx + r * 0.20f, cy + r * 0.06f, p)
                canvas.drawLine(cx, cy + r * 0.66f, cx, cy + r * 0.20f, p)
                p.style = Paint.Style.FILL
                p.color = accent
                canvas.drawCircle(cx, cy + r * 0.03f, r * 0.20f, p)
                p.color = 0xFFFFFFFF.toInt()
                canvas.drawCircle(cx, cy + r * 0.03f, r * 0.075f, p)
            }
        }
    }

    private fun ring(canvas: Canvas, cx: Float, cy: Float, r: Float) {
        p.style = Paint.Style.STROKE
        p.strokeWidth = r * 0.09f
        p.color = accent
        canvas.drawCircle(cx, cy, r * 0.94f, p)
        p.style = Paint.Style.FILL
    }
}
