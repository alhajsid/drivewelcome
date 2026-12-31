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

    fun text(
        ctx: Context, s: String, sizeSp: Float, color: Int,
        font: Typeface = FONT, gravity: Int = Gravity.START, letterSpacing: Float = 0f,
    ): TextView = TextView(ctx).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setTextColor(color)
        typeface = font
        this.gravity = gravity
        if (letterSpacing != 0f) this.letterSpacing = letterSpacing
        includeFontPadding = false
    }

    fun glass(ctx: Context, theme: DwTheme, radiusDp: Float = 20f): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(ctx, radiusDp).toFloat()
            setColor(theme.card)
            setStroke(dp(ctx, 1f).coerceAtLeast(1), theme.cardStroke)
        }

    fun pill(ctx: Context, fill: Int, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(ctx, 999f).toFloat()
            setColor(fill)
            if (stroke != null) setStroke(dp(ctx, 1f).coerceAtLeast(1), stroke)
        }

    fun primaryButton(ctx: Context, label: String, accent: Int, onClick: () -> Unit): Button =
        Button(ctx).apply {
            text = label
            isAllCaps = false
            typeface = FONT_MED
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(0xFF06121A.toInt())
            background = pill(ctx, accent)
            stateListAnimator = null
            minHeight = dp(ctx, 52f)
            setPadding(dp(ctx, 28f), 0, dp(ctx, 28f), 0)
            setOnClickListener { onClick() }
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
            minHeight = dp(ctx, 48f)
            setPadding(dp(ctx, 22f), 0, dp(ctx, 22f), 0)
            setOnClickListener { onClick() }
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

/** Full-screen themed background: vertical gradient + horizon glow (+ sport slash). */
class BackgroundView(ctx: Context, private val theme: DwTheme, private val accent: Int) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        paint.shader = LinearGradient(0f, 0f, 0f, h, theme.bgTop, theme.bgBottom, Shader.TileMode.CLAMP)
        paint.style = Paint.Style.FILL
        canvas.drawRect(0f, 0f, w, h, paint)

        // Horizon glow behind the car
        val glowColor = Themes.withAlpha(accent, if (theme.dark) 70 else 55)
        paint.shader = RadialGradient(
            w * 0.5f, h * 0.78f, w * 0.55f,
            glowColor, Themes.withAlpha(accent, 0), Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null

        when (theme.key) {
            "aurora" -> {
                // Soft aurora ribbons top-right
                for (i in 0..2) {
                    paint.color = Themes.withAlpha(accent, 16 - i * 4)
                    val path = android.graphics.Path().apply {
                        moveTo(w * (0.35f + i * 0.08f), 0f)
                        cubicTo(w * 0.65f, h * (0.10f + i * 0.05f), w * 0.8f, h * 0.02f, w, h * (0.16f + i * 0.06f))
                        lineTo(w, 0f); close()
                    }
                    canvas.drawPath(path, paint)
                }
            }
            "sport" -> {
                // Diagonal slash + pinstripes
                paint.color = Themes.withAlpha(accent, 26)
                val slash = android.graphics.Path().apply {
                    moveTo(w * 0.62f, 0f); lineTo(w * 0.78f, 0f)
                    lineTo(w * 0.55f, h); lineTo(w * 0.39f, h); close()
                }
                canvas.drawPath(slash, paint)
                paint.color = Themes.withAlpha(accent, 60)
                val thin = android.graphics.Path().apply {
                    moveTo(w * 0.795f, 0f); lineTo(w * 0.81f, 0f)
                    lineTo(w * 0.58f, h); lineTo(w * 0.565f, h); close()
                }
                canvas.drawPath(thin, paint)
            }
            "studio" -> {
                // Lit showroom floor disc
                paint.shader = RadialGradient(
                    w * 0.5f, h * 0.82f, w * 0.42f,
                    0xFFFFFFFF.toInt(), Themes.withAlpha(0xFFFFFFFF.toInt(), 0), Shader.TileMode.CLAMP,
                )
                canvas.drawOval(RectF(w * 0.08f, h * 0.58f, w * 0.92f, h * 1.06f), paint)
                paint.shader = null
            }
        }
    }
}
