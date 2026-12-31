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
            background = Ui.pill(this@DrawerActivity, theme.card, theme.cardStroke)
            setPadding(Ui.dp(this@DrawerActivity, 22f), Ui.dp(this@DrawerActivity, 14f),
                Ui.dp(this@DrawerActivity, 22f), Ui.dp(this@DrawerActivity, 14f))
            layoutParams = LinearLayout.LayoutParams(-1, -2)
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) = renderGrid(s?.toString() ?: "")
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        content.addView(search)
        content.addView(android.view.View(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 1)
            setBackgroundColor(Themes.withAlpha(theme.text, 40))
        })
        content.addView(Ui.spacer(this, 0f, 18f))
        grid = GridLayout(this).apply { columnCount = 7 }
        grid.addView(Ui.text(this, "Loading apps…", 15f, theme.subText))
        content.addView(grid)
        setContentView(root)

        Thread {
            // iMotor family (music/FM/contacts) pinned first when the
            // head unit ships them — dock defaults (alhaj 2027-01-01).
            val family = Apps.imotorDockDefaults(this).values.toSet()
            val apps = Apps.allApps(this)
                .sortedByDescending { it.pkg in family }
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
        // Balanced grid (v1.4.1 P1): 15 apps in 7 cols left a lone
        // 3rd-row icon over a void. Small counts use fewer, larger
        // columns so rows fill evenly (15 -> 5x3).
        val cols = when {
            filtered.size <= 8 -> 4
            filtered.size <= 15 -> 5
            filtered.size <= 24 -> 6
            else -> 7
        }
        grid.columnCount = cols
        val cellW = (resources.displayMetrics.widthPixels - Ui.dp(this, 72f)) / cols
        // Denser deliberate grid (v1.3.5 jury): packed rows with a
        // capped icon, composed from the top — no sparse huge gaps
        // between rows, no giant icons.
        // Fill the available height (v1.3.9 P1: 14 apps left a 40%
        // void). Rows distribute over the screen; icons scale up.
        val rowsCount = ((filtered.size + cols - 1) / cols).coerceAtLeast(1)
        val availH = resources.displayMetrics.heightPixels - Ui.dp(this, 214f)
        val cellH = (availH / rowsCount).coerceIn(Ui.dp(this, 136f), Ui.dp(this, 252f))
        val iconDp = (cellH / resources.displayMetrics.density - 58f).coerceIn(88f, 142f)
        for (app in filtered) {
            val cell = Ui.col(this).apply {
                gravity = Gravity.CENTER
                setPadding(Ui.dp(this@DrawerActivity, 8f), Ui.dp(this@DrawerActivity, 10f),
                    Ui.dp(this@DrawerActivity, 8f), Ui.dp(this@DrawerActivity, 8f))
                layoutParams = GridLayout.LayoutParams().apply {
                    width = cellW - Ui.dp(this@DrawerActivity, 10f)
                    height = cellH
                    setMargins(Ui.dp(this@DrawerActivity, 5f), Ui.dp(this@DrawerActivity, 5f),
                        Ui.dp(this@DrawerActivity, 5f), Ui.dp(this@DrawerActivity, 5f))
                }
                contentDescription = app.label
                Ui.pressable(this)
                setOnClickListener {
                    if (!Apps.launch(this@DrawerActivity, app.pkg)) {
                        toast("Could not open ${app.label}")
                    }
                }
                setOnLongClickListener {
                    AppOptions.show(this@DrawerActivity, app.pkg, app.label,
                        accent, theme)
                    true
                }
            }
            if (app.icon != null) {
                val icon = ImageView(this).apply {
                    layoutParams = LinearLayout.LayoutParams(Ui.dp(this@DrawerActivity, iconDp), Ui.dp(this@DrawerActivity, iconDp))
                    setImageDrawable(app.icon)
                }
                cell.addView(icon)
            } else {
                cell.addView(AppIconTileView(this, app.label, app.pkg).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        Ui.dp(this@DrawerActivity, iconDp), Ui.dp(this@DrawerActivity, iconDp))
                    contentDescription = app.label
                })
            }
            cell.addView(Ui.spacer(this, 0f, 6f))
            cell.addView(Ui.text(this, app.label, 15f, theme.text, Ui.FONT_MED, Gravity.CENTER).apply {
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
    private var pickerContent: LinearLayout? = null
    private var pickerCandidates: List<AppEntry> = emptyList()
    private var pickerRest: List<AppEntry> = emptyList()
    private var pickerCarplay: Boolean = false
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
            "Suggested apps first, then everything else")
        pickerCarplay = isCarplay
        // Search first — long app lists are unusable without it.
        val search = EditText(this).apply {
            hint = "Search apps…"
            setTextColor(theme.text)
            setHintTextColor(theme.subText)
            textSize = 16f
            typeface = Ui.FONT
            background = null
            setPadding(Ui.dp(this@AppPickerActivity, 4f), Ui.dp(this@AppPickerActivity, 12f),
                Ui.dp(this@AppPickerActivity, 4f), Ui.dp(this@AppPickerActivity, 12f))
            layoutParams = LinearLayout.LayoutParams(-1, -2)
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) = renderPicker(s?.toString() ?: "")
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        content.addView(search)
        content.addView(android.view.View(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 1)
            setBackgroundColor(Themes.withAlpha(theme.text, 40))
        })
        content.addView(Ui.spacer(this, 0f, 8f))
        pickerContent = Ui.col(this)
        content.addView(pickerContent)
        setContentView(root)

        Thread {
            val candidates = Apps.projectionCandidates(this)
            val candidatePkgs = candidates.map { it.pkg }.toSet()
            val rest = Apps.allApps(this).filter { it.pkg !in candidatePkgs }
            runOnUiThread {
                pickerCandidates = candidates
                pickerRest = rest
                renderPicker("")
            }
        }.apply { isDaemon = true; start() }
    }

    private fun renderPicker(query: String) {
        val content = pickerContent ?: return
        content.removeAllViews()
        val q = query.trim().lowercase()
        fun match(app: AppEntry) = q.isEmpty() ||
            app.label.lowercase().contains(q) || app.pkg.lowercase().contains(q)
        val candidates = pickerCandidates.filter(::match)
        val rest = pickerRest.filter(::match)
        fun gridOf(apps: List<AppEntry>, cols: Int = 3): android.widget.GridLayout =
            android.widget.GridLayout(this).apply {
                columnCount = cols
                for (app in apps) {
                    val row = appRow(app, pickerCarplay)
                    row.layoutParams = android.widget.GridLayout.LayoutParams().apply {
                        width = (resources.displayMetrics.widthPixels -
                            Ui.dp(this@AppPickerActivity, 72f)) / cols
                        height = Ui.dp(this@AppPickerActivity, 76f)
                    }
                    addView(row)
                }
            }
        if (candidates.isNotEmpty()) {
            content.addView(sectionTitle("Suggested for you"))
            // Suggested fills its row — no void beside two cards.
            // Same 3-column grid as All apps — suggested rows align
            // with the rest, check sits on its row (v1.3.6 jury).
            content.addView(gridOf(candidates, cols = 3))
        }
        if (rest.isNotEmpty()) {
            content.addView(sectionTitle("All apps"))
            content.addView(gridOf(rest))
        }
        if (candidates.isEmpty() && rest.isEmpty() && pickerRest.isNotEmpty()) {
            content.addView(Ui.text(this, "No apps match \"$query\"",
                15f, theme.subText))
        }
        // Edge padding so the last row never hugs the screen bottom.
        content.addView(Ui.spacer(this, 0f, 24f))
    }


    /** Step 2: choose the inner screen (exported activity) that
     *  opens for this mode, with test-launch before assigning. */
    private fun renderActivityStep(app: AppEntry) {
        val content = pickerContent ?: return
        content.removeAllViews()
        val modeName = if (pickerCarplay) "CarPlay" else "Android Auto"
        content.addView(Ui.text(this, "STEP 2 — CHOOSE OPENING SCREEN",
            11f, theme.subText, Ui.FONT_MED, letterSpacing = 0.16f))
        content.addView(Ui.spacer(this, 0f, 6f))
        content.addView(Ui.text(this,
            "${app.label} — which screen opens $modeName?",
            22f, theme.text, Ui.FONT_MED))
        content.addView(Ui.spacer(this, 0f, 8f))
        content.addView(Ui.text(this,
            "One app can hold both CarPlay and Android Auto. Test a " +
            "screen, then assign the one that opens $modeName directly.",
            14.5f, theme.subText).apply { setLineSpacing(0f, 1.3f) })
        content.addView(Ui.spacer(this, 0f, 12f))
        // Auto-mapped single-app receivers (iMotor .AndroidAuto /
        // .Carplay) show as selected even before the user assigns
        // anything — that IS the effective opening screen (P1).
        val assigned = (if (pickerCarplay) prefs.carplayComponent
            else prefs.aaComponent)?.takeIf { it.isNotBlank() }
            ?: Apps.defaultComponent(this, app.pkg, pickerCarplay)
        fun activityRow(title: String, subtitle: String, component: String?) {
            val isSel = assigned == component ||
                (component == null && assigned.isNullOrBlank())
            val row = Ui.row(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                background = Ui.glass(this@AppPickerActivity, theme, 16f)
                setPadding(Ui.dp(this@AppPickerActivity, 18f),
                    Ui.dp(this@AppPickerActivity, 8f),
                    Ui.dp(this@AppPickerActivity, 18f),
                    Ui.dp(this@AppPickerActivity, 8f))
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                    bottomMargin = Ui.dp(this@AppPickerActivity, 7f)
                }
            }
            val texts = Ui.col(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            }
            texts.addView(Ui.text(this,
                if (isSel) "✓  $title" else title, 16.5f,
                if (isSel) accent else theme.text,
                if (isSel) Ui.FONT_BOLD else Ui.FONT_MED))
            // Package/component names shown ONLY here, in advanced step 2.
            texts.addView(Ui.text(this, subtitle, 12.5f, theme.subText))
            row.addView(texts)
            row.addView(Ui.ghostButton(this, "Test", theme) {
                val ok = if (component == null) Apps.launch(this, app.pkg)
                    else Apps.launchComponent(this, component)
                if (!ok) toast("That screen could not be opened")
            })
            row.addView(Ui.spacer(this, 10f))
            // One loud primary at most: the selected row. The rest
            // are quiet ghost actions (v1.4.0 P1).
            val useAction = {
                if (pickerCarplay) prefs.carplayComponent = component
                else prefs.aaComponent = component
                toast("$modeName will open ${app.label} — $title")
                finish()
            }
            row.addView(if (isSel) Ui.primaryButton(this, "Use for $modeName", accent, useAction)
                else Ui.ghostButton(this, "Use for $modeName", theme, useAction))
            content.addView(row)
        }
        activityRow("Default opening screen",
            "${app.pkg} (app decides)", null)
        val activities = Apps.exportedActivities(this, app.pkg)
        if (activities.isEmpty()) {
            content.addView(Ui.text(this,
                "This app does not expose inner screens, so the default " +
                "opening screen is the right choice.",
                14.5f, theme.subText))
            content.addView(Ui.spacer(this, 0f, 12f))
        } else {
            for ((label, className) in activities) {
                activityRow(label, className, "${app.pkg}/$className")
            }
        }
        content.addView(Ui.ghostButton(this, "← Back to app list", theme) {
            renderPicker("")
        })
        content.addView(Ui.spacer(this, 0f, 24f))
    }

    private fun appRow(app: AppEntry, isCarplay: Boolean): LinearLayout {
        val selected = (if (isCarplay) prefs.carplayPackage else prefs.aaPackage) == app.pkg
        val wrap = Ui.col(this)
        val row = Ui.row(this).apply {
            // Clean list row with a hairline — no giant cards
            // (v1.3.5 jury). Selected: accent label + check.
            // Selected = accent bar + check, same row language as
            // every other row (v1.3.7) — no inconsistent slab.
            background = null
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@AppPickerActivity, 10f), Ui.dp(this@AppPickerActivity, 8f),
                Ui.dp(this@AppPickerActivity, 14f), Ui.dp(this@AppPickerActivity, 8f))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = Ui.dp(this@AppPickerActivity, 8f)
            }
            setOnClickListener {
                if (isCarplay) prefs.carplayPackage = app.pkg else prefs.aaPackage = app.pkg
                // Step 2: choose inner screen (activity) for this mode.
                renderActivityStep(app)
            }
        }
        row.addView(android.view.View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                Ui.dp(this@AppPickerActivity, 3f), Ui.dp(this@AppPickerActivity, 44f)).apply {
                marginEnd = Ui.dp(this@AppPickerActivity, 12f) }
            background = Ui.pill(this@AppPickerActivity,
                if (selected) accent else 0x00000000)
        })
        if (app.icon != null) {
            row.addView(ImageView(this).apply {
                layoutParams = LinearLayout.LayoutParams(Ui.dp(this@AppPickerActivity, 50f), Ui.dp(this@AppPickerActivity, 50f))
                setImageDrawable(app.icon)
            })
        } else {
            row.addView(AppIconTileView(this, app.label, app.pkg).apply {
                layoutParams = LinearLayout.LayoutParams(
                    Ui.dp(this@AppPickerActivity, 50f), Ui.dp(this@AppPickerActivity, 50f))
                contentDescription = app.label
            })
        }
        row.addView(Ui.spacer(this, 14f))
        val texts = Ui.col(this).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        texts.addView(Ui.text(this, app.label, 16.5f,
            if (selected) accent else theme.text,
            if (selected) Ui.FONT_BOLD else Ui.FONT_MED).apply {
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        texts.addView(Ui.text(this,
            // No repeated "Installed app" filler (v1.4.0 P1):
            // subtitle only when it says something real.
            when {
                selected -> "Selected — opens from home"
                Apps.isSingleAppProjection(this@AppPickerActivity, app.pkg) ->
                    "CarPlay + Android Auto in one app"
                app.isSystem -> "System app"
                else -> ""
            },
            12.5f, theme.subText).apply {
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        row.addView(texts)
        if (selected) row.addView(IconView(this).apply {
            icon = "check"; tint = accent
            layoutParams = LinearLayout.LayoutParams(
                Ui.dp(this@AppPickerActivity, 26f), Ui.dp(this@AppPickerActivity, 26f))
            contentDescription = "Selected"
        })
        wrap.addView(row)
        wrap.addView(android.view.View(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 1).apply {
                leftMargin = Ui.dp(this@AppPickerActivity, 70f)
                rightMargin = Ui.dp(this@AppPickerActivity, 10f)
            }
            setBackgroundColor(Themes.withAlpha(theme.text, 24))
        })
        return wrap
    }
}
