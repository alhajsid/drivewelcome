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
            super.attachBaseContext(newBase)
            return
        }
        val config = Configuration(newBase.resources.configuration)
        val metrics = newBase.resources.displayMetrics
        config.densityDpi = (metrics.densityDpi * scale).toInt().coerceAtLeast(72)
        config.fontScale = config.fontScale * scale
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
        outer.setPadding(Ui.dp(this, 28f), Ui.dp(this, 20f), Ui.dp(this, 28f), Ui.dp(this, 16f))

        val header = Ui.row(this)
        val back = Ui.text(this, "‹", 34f, theme.text, Ui.FONT_LIGHT, Gravity.CENTER).apply {
            background = Ui.pill(this@BaseActivity, theme.card, theme.cardStroke)
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@BaseActivity, 52f), Ui.dp(this@BaseActivity, 52f))
            setOnClickListener { finish() }
            contentDescription = "Back"
        }
        header.addView(back)
        header.addView(Ui.spacer(this, 16f))
        val titles = Ui.col(this)
        titles.addView(Ui.text(this, title, 26f, theme.text, Ui.FONT_MED))
        if (subtitle != null) {
            titles.addView(Ui.text(this, subtitle, 14f, theme.subText))
        }
        header.addView(titles)
        outer.addView(header)
        outer.addView(Ui.spacer(this, 0f, 16f))

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        }
        val content = Ui.col(this)
        scroll.addView(content)
        outer.addView(scroll)
        root.addView(outer, FrameLayout.LayoutParams(-1, -1))
        return root to content
    }

    protected fun sectionTitle(s: String): TextView =
        Ui.text(this, s.uppercase(), 12f, accent, Ui.FONT_MED, letterSpacing = 0.16f).apply {
            setPadding(0, Ui.dp(this@BaseActivity, 18f), 0, Ui.dp(this@BaseActivity, 10f))
        }

    protected fun card(): LinearLayout = Ui.col(this).apply {
        background = Ui.glass(this@BaseActivity, theme)
        setPadding(Ui.dp(this@BaseActivity, 20f), Ui.dp(this@BaseActivity, 16f),
            Ui.dp(this@BaseActivity, 20f), Ui.dp(this@BaseActivity, 16f))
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
