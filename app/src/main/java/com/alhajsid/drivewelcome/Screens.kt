package com.alhajsid.drivewelcome

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Base activity: applies the user's display-scale to the WHOLE UI
 * (density), so the setting visibly scales the home screen itself,
 * not just settings text.
 */
abstract class BaseActivity : Activity() {
    protected lateinit var prefs: Prefs
    protected val theme: DwTheme get() = Themes.byKey(prefs.themeVariant)
    protected val accent: Int get() = prefs.accentColor

    override fun attachBaseContext(newBase: Context) {
        val scale = Prefs(newBase).uiScalePercent / 100f
        if (scale == 1f) {
            Ui.typeFloorSp = DwTokens.TYPE_MIN_SP
            super.attachBaseContext(newBase)
            return
        }
        val config = Configuration(newBase.resources.configuration)
        val metrics = newBase.resources.displayMetrics
        config.densityDpi = (metrics.densityDpi * scale).toInt().coerceAtLeast(72)
        // Do NOT also scale fontScale: sp already follows density, so
        // scaling both made type scale with the square (illegible at
        // 80%, overflowing at 130%). One factor, everything together.
        Ui.typeFloorSp = if (scale < 1f) DwTokens.TYPE_MIN_SP / scale
            else DwTokens.TYPE_MIN_SP
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        Ui.immersive(this)
    }

    override fun onResume() {
        super.onResume()
        Ui.immersive(this)
    }

    /** Themed full-screen root with background. */
    protected fun rootLayout(): FrameLayout {
        val root = FrameLayout(this)
        root.addView(BackgroundView(this, theme, accent),
            FrameLayout.LayoutParams(-1, -1))
        return root
    }

    /** Standard screen scaffold: title bar + scrollable content. */
    protected fun scaffold(title: String, subtitle: String? = null): Pair<FrameLayout, LinearLayout> {
        val root = rootLayout()
        val outer = Ui.col(this)
        outer.setPadding(Ui.dp(this, DwTokens.MARGIN_DP), Ui.dp(this, 24f), Ui.dp(this, DwTokens.MARGIN_DP), Ui.dp(this, 20f))

        val header = Ui.row(this)
        val back = Ui.text(this, "‹", 38f, theme.text, Ui.FONT_LIGHT, Gravity.CENTER).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@BaseActivity, 52f), Ui.dp(this@BaseActivity, 52f))
            Ui.pressable(this)
            setOnClickListener { finish() }
            contentDescription = "Back"
        }
        header.addView(back)
        header.addView(Ui.spacer(this, 16f))
        val titles = Ui.col(this)
        titles.addView(Ui.text(this, title, 34f, theme.text, Ui.FONT_DISPLAY))
        if (subtitle != null) {
            titles.addView(Ui.text(this, subtitle, 15f, theme.subText))
        }
        header.addView(titles)
        outer.addView(header)
        outer.addView(Ui.spacer(this, 0f, 16f))

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            // Fading edge + generous bottom inset (v1.4.0 P0): a row
            // at the viewport edge melts instead of slicing, and the
            // last row can always scroll fully clear of the frame.
            isVerticalFadingEdgeEnabled = true
            setFadingEdgeLength(Ui.dp(this@BaseActivity, 18f))
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        }
        val content = Ui.col(this).apply {
            setPadding(0, 0, 0, Ui.dp(this@BaseActivity, 56f))
        }
        scroll.addView(content)
        outer.addView(scroll)
        root.addView(outer, FrameLayout.LayoutParams(-1, -1))
        outer.alpha = 0f
        outer.animate().alpha(1f).setDuration(DwTokens.MOTION_MS).start()
        return root to content
    }

    protected fun sectionTitle(s: String): TextView =
        Ui.text(this, s.uppercase(), 12f, theme.subText, Ui.FONT_MED, letterSpacing = 0.20f).apply {
            setPadding(0, Ui.dp(this@BaseActivity, 14f), 0, Ui.dp(this@BaseActivity, 8f))
        }

    /** Flat open group — no card box (user feedback: cards everywhere
     *  read cheap; hairlines + negative space instead). */
    protected fun card(): LinearLayout = Ui.col(this).apply {
        setPadding(0, Ui.dp(this@BaseActivity, 6f), 0, Ui.dp(this@BaseActivity, 6f))
    }

    protected fun toast(msg: String) {
        android.widget.Toast.makeText(this, msg, android.widget.Toast.LENGTH_SHORT).show()
    }

    protected fun initials(): String {
        val name = prefs.ownerName.trim()
        if (name.isEmpty()) return "DW"
        val parts = name.split(Regex("\\s+")).filter { it.isNotEmpty() }
        return if (parts.size >= 2) "${parts[0].first()}${parts[1].first()}"
        else name.take(2)
    }
}
