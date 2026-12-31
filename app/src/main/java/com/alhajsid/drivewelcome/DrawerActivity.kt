package com.alhajsid.drivewelcome

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.widget.EditText
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout

/** App drawer: every app incl. system / no-launcher-entry apps, searchable. */
class DrawerActivity : BaseActivity() {
    private lateinit var grid: GridLayout
    private var allApps: List<AppEntry> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val (root, content) = scaffold("Apps", "All apps on this device")
        val search = EditText(this).apply {
            hint = "Search apps…"
            setTextColor(theme.text)
            setHintTextColor(theme.subText)
            textSize = 16f
            typeface = Ui.FONT
            background = Ui.glass(this@DrawerActivity, theme, 14f)
            setPadding(Ui.dp(this@DrawerActivity, 18f), Ui.dp(this@DrawerActivity, 12f),
                Ui.dp(this@DrawerActivity, 18f), Ui.dp(this@DrawerActivity, 12f))
            layoutParams = LinearLayout.LayoutParams(-1, -2)
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) = renderGrid(s?.toString() ?: "")
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        content.addView(search)
        content.addView(Ui.spacer(this, 0f, 14f))
        grid = GridLayout(this).apply { columnCount = 6 }
        grid.addView(Ui.text(this, "Loading apps…", 15f, theme.subText))
        content.addView(grid)
        setContentView(root)

        Thread {
            val apps = Apps.allApps(this)
            runOnUiThread {
                allApps = apps
                renderGrid("")
            }
        }.apply { isDaemon = true; start() }
    }

    private fun renderGrid(query: String) {
        if (!::grid.isInitialized) return
        grid.removeAllViews()
        val q = query.trim().lowercase()
        val filtered = if (q.isEmpty()) allApps
            else allApps.filter { it.label.lowercase().contains(q) || it.pkg.lowercase().contains(q) }
        val cellW = (resources.displayMetrics.widthPixels - Ui.dp(this, 56f)) / 6
        for (app in filtered) {
            val cell = Ui.col(this).apply {
                gravity = Gravity.CENTER
                background = Ui.glass(this@DrawerActivity, theme, 16f)
                setPadding(Ui.dp(this@DrawerActivity, 8f), Ui.dp(this@DrawerActivity, 12f),
                    Ui.dp(this@DrawerActivity, 8f), Ui.dp(this@DrawerActivity, 10f))
                layoutParams = GridLayout.LayoutParams().apply {
                    width = cellW - Ui.dp(this@DrawerActivity, 10f)
                    height = Ui.dp(this@DrawerActivity, 104f)
                    setMargins(Ui.dp(this@DrawerActivity, 5f), Ui.dp(this@DrawerActivity, 5f),
                        Ui.dp(this@DrawerActivity, 5f), Ui.dp(this@DrawerActivity, 5f))
                }
                contentDescription = app.label
                setOnClickListener {
                    if (!Apps.launch(this@DrawerActivity, app.pkg)) {
                        toast("Could not open ${app.label}")
                    }
                }
            }
            val icon = ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(Ui.dp(this@DrawerActivity, 48f), Ui.dp(this@DrawerActivity, 48f))
                setImageDrawable(app.icon)
            }
            cell.addView(icon)
            cell.addView(Ui.spacer(this, 0f, 6f))
            cell.addView(Ui.text(this, app.label, 12f, theme.text, Ui.FONT_MED, Gravity.CENTER).apply {
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
            })
            grid.addView(cell)
        }
        if (filtered.isEmpty() && allApps.isNotEmpty()) {
            grid.addView(Ui.text(this, "No apps match \"$query\"", 15f, theme.subText))
        }
    }
}

/** Pick which app the Android Auto / CarPlay shortcut opens. */
class AppPickerActivity : BaseActivity() {
    companion object {
        const val EXTRA_MODE = "mode"
        const val MODE_AA = "aa"
        const val MODE_CARPLAY = "carplay"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val mode = intent.getStringExtra(EXTRA_MODE) ?: MODE_AA
        val isCarplay = mode == MODE_CARPLAY
        val (root, content) = scaffold(
            if (isCarplay) "Choose CarPlay app" else "Choose Android Auto app",
            "Likely projection apps first, then everything else")
        setContentView(root)

        Thread {
            val candidates = Apps.projectionCandidates(this)
            val candidatePkgs = candidates.map { it.pkg }.toSet()
            val rest = Apps.allApps(this).filter { it.pkg !in candidatePkgs }
            runOnUiThread {
                if (candidates.isNotEmpty()) {
                    content.addView(sectionTitle("Detected on this device"))
                    for (app in candidates) content.addView(appRow(app, isCarplay))
                }
                content.addView(sectionTitle("All apps"))
                for (app in rest) content.addView(appRow(app, isCarplay))
            }
        }.apply { isDaemon = true; start() }
    }

    private fun appRow(app: AppEntry, isCarplay: Boolean): LinearLayout {
        val selected = (if (isCarplay) prefs.carplayPackage else prefs.aaPackage) == app.pkg
        val row = Ui.row(this).apply {
            background = if (selected) Ui.pill(this@AppPickerActivity, Themes.withAlpha(accent, 40), accent)
                else Ui.glass(this@AppPickerActivity, theme, 14f)
            setPadding(Ui.dp(this@AppPickerActivity, 16f), Ui.dp(this@AppPickerActivity, 10f),
                Ui.dp(this@AppPickerActivity, 16f), Ui.dp(this@AppPickerActivity, 10f))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = Ui.dp(this@AppPickerActivity, 8f)
            }
            setOnClickListener {
                if (isCarplay) prefs.carplayPackage = app.pkg else prefs.aaPackage = app.pkg
                toast("${app.label} will open from the home screen")
                finish()
            }
        }
        val icon = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@AppPickerActivity, 42f), Ui.dp(this@AppPickerActivity, 42f))
            setImageDrawable(app.icon)
        }
        row.addView(icon)
        row.addView(Ui.spacer(this, 14f))
        val texts = Ui.col(this).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        texts.addView(Ui.text(this, app.label, 16f, theme.text, Ui.FONT_MED))
        texts.addView(Ui.text(this, app.pkg, 12f, theme.subText))
        row.addView(texts)
        if (selected) row.addView(Ui.text(this, "✓", 18f, accent, Ui.FONT_BOLD))
        return row
    }
}
