package com.alhajsid.drivewelcome

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** Shared premium UI helpers: glass cards, gradient backgrounds, type. */
object Ui {
    fun dp(ctx: Context, v: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, ctx.resources.displayMetrics).toInt()

    fun sp(ctx: Context, v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, ctx.resources.displayMetrics)

    val FONT: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    val FONT_MED: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    val FONT_LIGHT: Typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
    val FONT_BOLD: Typeface = Typeface.create("sans-serif", Typeface.BOLD)
    /** Automotive numerals (v1.3.6 jury): condensed light/medium
     *  system faces — distinctive cluster digits, tabular via tnum,
     *  no bundled-font licence risk. */
    val FONT_NUM: Typeface = Typeface.create("sans-serif-condensed-light", Typeface.NORMAL)
    val FONT_NUM_MED: Typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
    /** Display face (v1.3.7): condensed light for titles/numerals — one tabular automotive voice. */
    val FONT_DISPLAY: Typeface = Typeface.create("sans-serif-condensed-light", Typeface.NORMAL)

    /** Minimum type size; raised at <100% display scale so small text
     *  never drops below ~12 effective sp (set in BaseActivity). */
    var typeFloorSp: Float = DwTokens.TYPE_MIN_SP

    fun text(
        ctx: Context, s: String, sizeSp: Float, color: Int,
        font: Typeface = FONT, gravity: Int = Gravity.START, letterSpacing: Float = 0f,
    ): TextView = TextView(ctx).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp.coerceAtLeast(typeFloorSp))
        fontFeatureSettings = "tnum"
        setTextColor(color)
        typeface = font
        this.gravity = gravity
        if (letterSpacing != 0f) this.letterSpacing = letterSpacing
        includeFontPadding = true
    }

    fun glass(ctx: Context, theme: DwTheme, radiusDp: Float = 16f): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(ctx, radiusDp).toFloat()
            setColor(if (theme.dark) 0x14FFFFFF else 0xB3FFFFFF.toInt())
            setStroke(dp(ctx, 1f).coerceAtLeast(1),
                if (theme.dark) 0x24FFFFFF else 0x1F0F172A)
        }

    /** Accent-tinted glass for hero widgets (music / projection). */
    fun glassAccent(ctx: Context, theme: DwTheme, accent: Int, radiusDp: Float = 16f): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(ctx, radiusDp).toFloat()
            setColor(Themes.withAlpha(accent, if (theme.dark) 26 else 30))
            setStroke(dp(ctx, 1f).coerceAtLeast(1), Themes.withAlpha(accent, 72))
        }

    /** Soft depth: elevation shadow + press scale feedback. */
    fun elevate(view: View, ctx: Context, dpElev: Float = 10f) {
        view.elevation = dp(ctx, dpElev).toFloat()
        view.outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
        view.clipToOutline = false
    }

    fun pressable(view: View) {
        view.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN ->
                    v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(DwTokens.MOTION_FAST_MS).start()
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL ->
                    v.animate().scaleX(1f).scaleY(1f).setDuration(DwTokens.MOTION_MS)
                        .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
            }
            false
        }
    }

    /** Staggered entrance: fade + rise, premium motion (250-400ms, decelerate). */
    fun enterStagger(views: List<View>, baseDelayMs: Long = 0) {
        views.forEachIndexed { i, v ->
            v.alpha = 0f
            v.translationY = 26f
            v.animate().alpha(1f).translationY(0f)
                .setStartDelay(baseDelayMs + i * 70L)
                .setDuration(DwTokens.MOTION_SLOW_MS)
                .setInterpolator(android.view.animation.DecelerateInterpolator(1.6f))
                .start()
        }
    }

    fun pill(ctx: Context, fill: Int, stroke: Int? = null,
             radiusDp: Float = 16f): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            // v1.4.1 P0 root cause: radius 20dp on 36-44dp chips is
            // >= h/2, so GradientDrawable flat-cuts the top arc of
            // every unselected chip (zoom-verified setup/settings).
            // 16dp is strictly under h/2 for every pill user (chips
            // 44dp, buttons 52dp, search ~48dp); small bars/dots pass
            // an explicit tiny radius.
            cornerRadius = dp(ctx, radiusDp).toFloat()
            setColor(fill)
            if (stroke != null) setStroke(dp(ctx, 1f).coerceAtLeast(1), stroke)
        }

    /** Make/selection chip (v1.4.2 P0 root fix): FIXED height,
     *  no font padding, centred text. The old wrap-content TextView
     *  chips in baseline-aligned rows were shifted up by the row's
     *  baseline maths and clipped by the row's top edge — every
     *  chip's top corners flat-cut while bottom arcs stayed whole
     *  (zoom-proven setup-01 + settings-top, selected included).
     *  Callers must also set baselineAligned=false + clipChildren=
     *  false on chip rows (see chipRow helpers). */
    fun chip(ctx: Context, label: String, selected: Boolean,
             accent: Int, theme: DwTheme): TextView =
        text(ctx, if (selected) "✓  $label" else label, 14f,
            if (selected) 0xFF06121A.toInt() else theme.text,
            if (selected) FONT_BOLD else FONT_MED, Gravity.CENTER).apply {
            background = pill(ctx,
                if (selected) accent else Themes.withAlpha(theme.text, 14),
                if (selected) accent else Themes.withAlpha(theme.text, 70))
            includeFontPadding = false
            setPadding(dp(ctx, 16f), 0, dp(ctx, 16f), 0)
            layoutParams = LinearLayout.LayoutParams(-2, dp(ctx, 44f)).apply {
                marginEnd = dp(ctx, 9f)
                bottomMargin = dp(ctx, 9f)
            }
            isClickable = true
        }

    /** Circular disc background (NP transport language). */
    fun disc(fill: Int, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(fill)
            if (stroke != null) setStroke(1, stroke)
        }

    fun primaryButton(ctx: Context, label: String, accent: Int, onClick: () -> Unit): Button =
        Button(ctx).apply {
            text = label
            isAllCaps = false
            typeface = FONT_MED
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(0xFF0B0F14.toInt())
            background = pill(ctx, accent)
            stateListAnimator = null
            minHeight = dp(ctx, 52f)
            layoutParams = LinearLayout.LayoutParams(-2, -2)
            setPadding(dp(ctx, 28f), 0, dp(ctx, 28f), 0)
            setOnClickListener { onClick() }
            pressable(this)
        }

    fun ghostButton(ctx: Context, label: String, theme: DwTheme, onClick: () -> Unit): Button =
        Button(ctx).apply {
            text = label
            isAllCaps = false
            typeface = FONT_MED
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(theme.text)
            background = pill(ctx, theme.card, theme.cardStroke)
            stateListAnimator = null
            minHeight = dp(ctx, 52f)
            layoutParams = LinearLayout.LayoutParams(-2, -2)
            setPadding(dp(ctx, 22f), 0, dp(ctx, 22f), 0)
            setOnClickListener { onClick() }
        }


    fun plural(n: Int, one: String, many: String = one + "s"): String =
        "$n ${if (n == 1) one else many}"

    /** Real switch: 56x32 track, sliding knob, accent when on. */
    fun switchView(ctx: Context, theme: DwTheme, accent: Int, checked: Boolean,
                   onChange: (Boolean) -> Unit): View {
        var on = checked
        val track = android.widget.FrameLayout(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(dp(ctx, 56f), dp(ctx, 32f))
            contentDescription = if (on) "On" else "Off"
            isClickable = true
        }
        val knob = View(ctx).apply {
            layoutParams = android.widget.FrameLayout.LayoutParams(dp(ctx, 26f), dp(ctx, 26f),
                Gravity.CENTER_VERTICAL or Gravity.START).apply { leftMargin = dp(ctx, 3f) }
            background = pill(ctx, 0xFFF4F7FB.toInt(), radiusDp = 12f)
            elevation = dp(ctx, 2f).toFloat()
        }
        fun render(animate: Boolean) {
            track.background = pill(ctx,
                if (on) accent else Themes.withAlpha(theme.text, if (theme.dark) 36 else 44),
                radiusDp = 15f)
            val target = if (on) dp(ctx, 24f).toFloat() else 0f
            if (animate) knob.animate().translationX(target)
                .setDuration(DwTokens.MOTION_MS)
                .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
            else knob.translationX = target
            track.contentDescription = if (on) "On" else "Off"
        }
        track.addView(knob)
        render(false)
        pressable(track)
        track.setOnClickListener { on = !on; render(true); onChange(on) }
        return track
    }

    fun row(ctx: Context, gravity: Int = Gravity.CENTER_VERTICAL): LinearLayout =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            this.gravity = gravity
        }

    fun col(ctx: Context): LinearLayout =
        LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

    fun spacer(ctx: Context, wDp: Float = 0f, hDp: Float = 0f): View = View(ctx).apply {
        layoutParams = LinearLayout.LayoutParams(dp(ctx, wDp), dp(ctx, hDp))
    }

    fun immersive(activity: Activity) {
        try {
            immersiveInternal(activity)
        } catch (_: Exception) {
            // Decor not created yet (early onCreate / tests) — retry on decor post
            try {
                activity.window.decorView.post {
                    try { immersiveInternal(activity) } catch (_: Exception) {}
                }
            } catch (_: Exception) {}
        }
    }

    private fun immersiveInternal(activity: Activity) {
        if (Build.VERSION.SDK_INT >= 30) {
            activity.window.insetsController?.let {
                it.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            activity.window.decorView.systemUiVisibility =
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE
        }
        activity.window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}

/** Full-screen themed background: near-black studio gradient matched to
 *  the photoreal car assets, one soft horizon glow, gentle vignette.
 *  Deliberately quiet — the car is the picture, chrome stays minimal. */
class BackgroundView(ctx: Context, private val theme: DwTheme, private val accent: Int) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        paint.shader = LinearGradient(0f, 0f, 0f, h, theme.bgTop, theme.bgBottom, Shader.TileMode.CLAMP)
        paint.style = Paint.Style.FILL
        canvas.drawRect(0f, 0f, w, h, paint)

        // Soft horizon glow low behind the car (echoes the asset's teal
        // horizon line, kept very subtle so it never reads as a panel)
        val sport = theme.key == "sport"
        val glowColor = Themes.withAlpha(
            if (sport) Themes.SPORT_ACCENT else accent,
            if (sport) 26 else if (theme.dark) 22 else 30)
        paint.shader = RadialGradient(
            w * 0.5f, h * 0.82f, w * 0.52f,
            glowColor, Themes.withAlpha(accent, 0), Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
        if (sport) {
            // Sport red is an accent, never a slab (v1.3.5 jury):
            // one thin horizon line low in frame, nothing else.
            paint.shader = LinearGradient(0f, 0f, w, 0f,
                intArrayOf(Themes.withAlpha(Themes.SPORT_ACCENT, 0),
                    Themes.withAlpha(Themes.SPORT_ACCENT, 120),
                    Themes.withAlpha(Themes.SPORT_ACCENT, 0)),
                floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            canvas.drawRect(w * 0.08f, h * 0.80f, w * 0.92f, h * 0.80f + 2f, paint)
            paint.shader = null
        }

        if (theme.key == "studio") {
            paint.shader = RadialGradient(
                w * 0.5f, h * 0.84f, w * 0.42f,
                Themes.withAlpha(0xFFDCE6F2.toInt(), 42),
                Themes.withAlpha(0xFFDCE6F2.toInt(), 0), Shader.TileMode.CLAMP,
            )
            canvas.drawOval(RectF(w * 0.08f, h * 0.60f, w * 0.92f, h * 1.06f), paint)
            paint.shader = null
        }
        if (theme.dark) {
            // Vignette: corners fall to black like a studio photograph
            paint.shader = RadialGradient(
                w * 0.5f, h * 0.46f, w * 0.72f,
                Themes.withAlpha(0xFF000000.toInt(), 0),
                Themes.withAlpha(0xFF000000.toInt(), 110), Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 0f, w, h, paint)
            paint.shader = null
        }
    }
}

/**
 * Blob / aurora background visualizer (v1.3, alhaj's direction):
 * 3-4 soft radial colour blobs that slowly drift and pulse while music
 * plays and settle to a quiet aurora when paused. No bars, no lines.
 * Colours come from the artwork when available (see AlbumArt.dominantColors).
 */
class BlobAuroraView(
    ctx: Context,
    private val accent: Int,
    private val alphaScale: Float = 1f,
    private val fadeTop: Boolean = false,
) : View(ctx) {
    var playing: Boolean = false
        set(v) { field = v; postInvalidateOnAnimation() }
    var intensity: Float = 0.9f
    var focusX: Float = -1f
    var focusY: Float = -1f
    var focusRadius: Float = 0.30f
    /** Restrained teal/violet only (v1.3.6 jury): no amber/brown/gold. */
    var colors: List<Int> = listOf(0xFF14C8B4.toInt(), 0xFF7C6FE0.toInt(),
        0xFF2DD4BF.toInt(), 0xFF8B5CF6.toInt(), accent)
        set(v) { if (v.isNotEmpty()) { field = v; invalidate() } }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var energy = 0.85f

    /**
     * Blob aurora glow (v1.3.9, alhaj's explicit direction): large
     * soft radial colour blobs that slowly drift and breathe while
     * music plays and settle quiet when paused. No bars, no lines,
     * no diagonal ribbon stripes anywhere.
     */
    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        val layer = if (fadeTop) canvas.saveLayer(0f, 0f, w, h, null) else -1
        val target = if (playing) 1f else 0.45f
        energy += (target - energy) * if (playing) 0.05f else 0.03f
        val t = System.currentTimeMillis() / 1000.0
        val speed = if (playing) 0.16 else 0.045
        // baseX, baseY (fractions), radius (fraction of max dim),
        // drift phase, colour index. Blobs overlap into one aurora
        // field; hot cores keep them luminous, never muddy wash.
        val blobs = arrayOf(
            floatArrayOf(0.16f, 0.30f, 0.34f, 0.0f, 0f),
            floatArrayOf(0.38f, 0.66f, 0.40f, 1.9f, 1f),
            floatArrayOf(0.62f, 0.26f, 0.36f, 3.7f, 2f),
            floatArrayOf(0.84f, 0.62f, 0.38f, 5.3f, 3f),
            floatArrayOf(0.52f, 0.88f, 0.34f, 2.8f, 4f),
        )
        paint.style = Paint.Style.FILL
        paint.shader = null
        for ((i, b) in blobs.withIndex()) {
            val phase = b[3] + (t * speed).toFloat()
            var cx = w * b[0] + w * 0.035f * kotlin.math.sin(phase.toDouble()).toFloat()
            var cy = h * b[1] + h * 0.045f * kotlin.math.cos(phase * 0.83).toFloat()
            if (focusX >= 0f) {
                // Orbit the artwork: blobs ring the focus point.
                val ang = phase * 0.35f + i * 1.2566f
                cx = w * focusX + w * focusRadius * kotlin.math.cos(ang.toDouble()).toFloat()
                cy = h * focusY + h * focusRadius * 0.92f * kotlin.math.sin(ang.toDouble()).toFloat()
            }
            val breathe = 0.88f + 0.22f * energy *
                (0.5f + 0.5f * kotlin.math.sin(phase * 1.31).toFloat())
            val r = maxOf(w, h) * b[2] * breathe
            val col = colors[b[4].toInt() % colors.size]
            val baseA = ((58 + 52 * energy) * intensity * alphaScale).toInt().coerceIn(0, 255)
            // Wide halo -> luminous core, three soft passes.
            for ((rMul, aMul) in listOf(1f to 0.42f, 0.62f to 0.62f, 0.34f to 0.85f)) {
                paint.shader = RadialGradient(cx, cy, r * rMul,
                    Themes.withAlpha(Themes.shade(col, 0.16f), (baseA * aMul).toInt()),
                    Themes.withAlpha(col, 0), Shader.TileMode.CLAMP)
                canvas.drawCircle(cx, cy, r * rMul, paint)
            }
        }
        paint.shader = null
        if (fadeTop) {
            paint.xfermode = android.graphics.PorterDuffXfermode(
                android.graphics.PorterDuff.Mode.DST_IN)
            paint.shader = LinearGradient(0f, 0f, 0f, h * 0.42f,
                0x00000000, 0xFF000000.toInt(), Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, paint)
            paint.shader = null
            paint.xfermode = null
            canvas.restoreToCount(layer)
        }
        if (playing || kotlin.math.abs(target - energy) > 0.01f) postInvalidateOnAnimation()
    }
}

/** Back-compat name; now the blob aurora, never bars. */
typealias VisualizerView = BlobAuroraView

/**
 * Flat paint chip (v1.3.3 jury: no marble/rainbow swatches): solid
 * paint with a whisper of top light for a metallic feel, fine rim,
 * selection ring only — the chip itself never changes colour.
 */
class PaintChipView(
    ctx: Context,
    private val color: Int,
    private val selected: Boolean,
    private val ringColor: Int,
) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(canvas: Canvas) {
        // Reset alpha: the rim stroke below sets a translucent
        // colour; leftover paint alpha would dim the shader on
        // redraw — the muddy-swatch bug (v1.3.5 jury).
        paint.alpha = 255
        val w = width.toFloat(); val h = height.toFloat()
        val cx = w / 2; val cy = h / 2
        val r = minOf(w, h) / 2f
        if (selected) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = r * 0.09f
            paint.color = ringColor
            canvas.drawCircle(cx, cy, r - paint.strokeWidth / 2, paint)
            paint.style = Paint.Style.FILL
        }
        val chipR = r * if (selected) 0.80f else 0.94f
        // Material swatch (v1.3.8): soft top light + deep base +
        // fine rim, like automotive paint — depth, not flat disc,
        // and no hard gloss ball.
        paint.shader = LinearGradient(cx - chipR, cy - chipR, cx + chipR * 0.4f, cy + chipR,
            intArrayOf(Themes.shade(color, 0.34f), color, Themes.shade(color, -0.30f)),
            floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, chipR, paint)
        paint.shader = RadialGradient(cx - chipR * 0.38f, cy - chipR * 0.42f, chipR * 0.85f,
            Themes.withAlpha(0xFFFFFFFF.toInt(), 64), Themes.withAlpha(0xFFFFFFFF.toInt(), 0),
            Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, chipR, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.2f
        paint.color = Themes.withAlpha(0xFFFFFFFF.toInt(), 70)
        canvas.drawCircle(cx, cy, chipR - 0.6f, paint)
        if (selected) {
            paint.strokeWidth = r * 0.11f
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.ROUND
            val lum = (0.299f * ((color shr 16) and 0xFF) +
                0.587f * ((color shr 8) and 0xFF) + 0.114f * (color and 0xFF))
            paint.color = if (lum > 150f) 0xFF0B0F14.toInt() else 0xFFFFFFFF.toInt()
            val tick = android.graphics.Path().apply {
                moveTo(cx - chipR * 0.42f, cy + chipR * 0.02f)
                lineTo(cx - chipR * 0.12f, cy + chipR * 0.34f)
                lineTo(cx + chipR * 0.46f, cy - chipR * 0.36f)
            }
            canvas.drawPath(tick, paint)
        }
        paint.style = Paint.Style.FILL
    }
}
