package com.alhajsid.drivewelcome

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

/**
 * Settings: identity, car look, logo, greeting, themes (whole-layout),
 * accent, display scale, projection shortcuts, OBD.
 */
class SettingsActivity : BaseActivity() {
    private lateinit var contentRef: LinearLayout

    companion object {
        private const val REQ_PHOTO = 71
        private const val REQ_LOGO = 72
        private const val REQ_SOUND = 73
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val (root, content) = scaffold("Settings", "Make it yours")
        contentRef = content
        setContentView(root)
        render()
    }

    override fun onResume() {
        super.onResume()
        if (::contentRef.isInitialized) render()
    }

    private fun render() {
        val content = contentRef
        content.removeAllViews()

        // ---- You & car ----
        content.addView(sectionTitle("You and your car"))
        val identity = Ui.row(this).apply { gravity = Gravity.TOP }
        val nameCol = Ui.col(this).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        nameCol.addView(label("Your name"))
        nameCol.addView(Ui.spacer(this, 0f, 8f))
        nameCol.addView(textInput(prefs.ownerName, "Your name") { prefs.ownerName = it })
        identity.addView(nameCol)
        identity.addView(Ui.spacer(this, 20f))
        val carCol = Ui.col(this).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        carCol.addView(label("Your car"))
        carCol.addView(Ui.spacer(this, 0f, 8f))
        carCol.addView(textInput(prefs.carName, "Make, model, variant") { prefs.carName = it })
        identity.addView(carCol)
        content.addView(identity)
        // Brand welcome make selection (typography + initial emblem)
        content.addView(Ui.spacer(this, 0f, 12f))
        content.addView(label("Car make — brand welcome"))
        content.addView(Ui.spacer(this, 0f, 8f))
        val makeWrap = Ui.col(this).apply { clipChildren = false; clipToPadding = false }
        for (chunk in Brands.MAKES.chunked(6)) {
        // v1.4.2 P0: no baseline shift / row-top clipping on chips.
        val makeRow = Ui.row(this).apply {
            gravity = Gravity.TOP; isBaselineAligned = false
            clipChildren = false; clipToPadding = false
            setPadding(0, Ui.dp(this@SettingsActivity, 2f), 0, 0)
        }
        for (make in chunk) {
            val isSel = prefs.carMake.equals(make, ignoreCase = true)
            makeRow.addView(Ui.chip(this, make, isSel, accent, theme).apply {
                setOnClickListener {
                    prefs.carMake = make
                    val model = Brands.modelOf(prefs.carName, make)
                    prefs.carModel = model
                    prefs.carName = listOf(make, model)
                        .filter { it.isNotBlank() }.joinToString(" ")
                    render()
                }
            })
        }
        makeWrap.addView(makeRow)
        }
        content.addView(makeWrap)

        // ---- Car look ----
        content.addView(sectionTitle("Car look"))
        val look = card()
        val preview = CarView(this).apply {
            bodyStyle = prefs.bodyStyle; carColor = prefs.carColor
            darkBg = theme.dark; accent = this@SettingsActivity.accent
            photo = if (prefs.carSource == "photo") Photos.loadCar(this@SettingsActivity) else null
            layoutParams = LinearLayout.LayoutParams(-1, Ui.dp(this@SettingsActivity, 140f))
        }
        look.addView(preview)
        look.addView(Ui.spacer(this, 0f, 8f))
        // Body styles
        val styleRow = Ui.row(this)
        for ((key, labelText) in CarView.STYLES) {
            val isSel = prefs.carSource == "library" && prefs.bodyStyle == key
            val cell = Ui.col(this).apply {
                gravity = Gravity.CENTER
                background = null
                setPadding(Ui.dp(this@SettingsActivity, 6f), Ui.dp(this@SettingsActivity, 6f),
                    Ui.dp(this@SettingsActivity, 6f), Ui.dp(this@SettingsActivity, 6f))
                layoutParams = LinearLayout.LayoutParams(0, Ui.dp(this@SettingsActivity, 86f), 1f).apply {
                    marginEnd = Ui.dp(this@SettingsActivity, 8f)
                }
                setOnClickListener {
                    prefs.bodyStyle = key; prefs.carSource = "library"; render()
                }
            }
            cell.addView(CarView(this).apply {
                bodyStyle = key; carColor = prefs.carColor
                darkBg = theme.dark; accent = this@SettingsActivity.accent
                layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
            })
            cell.addView(Ui.text(this, labelText, 12f,
                if (isSel) theme.text else theme.subText, Ui.FONT_MED, Gravity.CENTER))
            cell.addView(Ui.spacer(this, 0f, 5f))
            cell.addView(View(this).apply {
                layoutParams = LinearLayout.LayoutParams(Ui.dp(this@SettingsActivity, 26f), Ui.dp(this@SettingsActivity, 3f))
                background = Ui.pill(this@SettingsActivity,
                    if (isSel) accent else 0x00000000)
            })
            styleRow.addView(cell)
        }
        look.addView(styleRow)
        look.addView(Ui.spacer(this, 0f, 12f))
        // Colours
        val colorScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; isHorizontalFadingEdgeEnabled = false }
        val colorRow = Ui.row(this)
        for ((color, name) in Themes.CAR_COLORS) {
            val cell = Ui.col(this).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(Ui.dp(this@SettingsActivity, 106f), -2).apply {
                    marginEnd = Ui.dp(this@SettingsActivity, 8f)
                }
                Ui.pressable(this)
                contentDescription = name
                setOnClickListener {
                    prefs.carColor = color; prefs.carSource = "library"; render()
                }
            }
            cell.addView(PaintChipView(this, color, prefs.carColor == color, theme.text).apply {
                layoutParams = LinearLayout.LayoutParams(
                    Ui.dp(this@SettingsActivity, 46f), Ui.dp(this@SettingsActivity, 46f))
            })
            cell.addView(Ui.spacer(this, 0f, 6f))
            cell.addView(Ui.text(this, name, 13f,
                if (prefs.carColor == color) theme.text else theme.subText,
                Ui.FONT_MED, Gravity.CENTER))
            colorRow.addView(cell)
        }
        colorScroll.addView(colorRow)
        look.addView(colorScroll)
        look.addView(Ui.spacer(this, 0f, 14f))
        val photoRow = Ui.row(this)
        photoRow.addView(Ui.primaryButton(this, "Upload car photo (QR)", accent) {
            startActivity(Intent(this, PhotoUploadActivity::class.java))
        })
        photoRow.addView(Ui.spacer(this, 12f))
        photoRow.addView(Ui.ghostButton(this, "Choose photo file", theme) { pickFile(REQ_PHOTO, "image/*") })
        if (prefs.carSource == "photo") {
            photoRow.addView(Ui.spacer(this, 12f))
            photoRow.addView(Ui.ghostButton(this, "Remove photo", theme) {
                prefs.carSource = "library"; Photos.deleteCar(this); render()
            })
        }
        photoRow.addView(Ui.spacer(this, 12f))
        photoRow.addView(Ui.ghostButton(this, "Make your own car render", theme) {
            startActivity(Intent(this, RenderPromptActivity::class.java))
        })
        look.addView(photoRow)
        content.addView(look)

        // ---- Logo ----
        content.addView(sectionTitle("Startup logo"))
        val logoCard = card()
        val logoRow = Ui.row(this).apply { gravity = Gravity.CENTER_VERTICAL }
        logoRow.addView(LogoView(this).apply {
            style = prefs.logoStyle; initials = initials(); accent = this@SettingsActivity.accent
            photo = if (prefs.logoStyle == "photo") Photos.loadLogo(this@SettingsActivity) else null
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@SettingsActivity, 96f), Ui.dp(this@SettingsActivity, 96f))
        })
        logoRow.addView(Ui.spacer(this, 18f))
        val logoGrid = Ui.row(this).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        for ((key, labelText) in LogoView.STYLES) {
            val isSel = prefs.logoStyle == key
            val cell = Ui.col(this).apply {
                gravity = Gravity.CENTER
                background = null
                setPadding(Ui.dp(this@SettingsActivity, 4f), Ui.dp(this@SettingsActivity, 8f),
                    Ui.dp(this@SettingsActivity, 4f), Ui.dp(this@SettingsActivity, 8f))
                layoutParams = LinearLayout.LayoutParams(0, Ui.dp(this@SettingsActivity, 96f), 1f).apply {
                    marginEnd = Ui.dp(this@SettingsActivity, 8f)
                }
                setOnClickListener {
                    prefs.logoStyle = key
                    if (key == "photo" && Photos.loadLogo(this@SettingsActivity) == null) {
                        pickFile(REQ_LOGO, "image/*")
                    }
                    render()
                }
            }
            cell.addView(LogoView(this).apply {
                style = key; initials = initials(); accent = this@SettingsActivity.accent
                photo = if (key == "photo") Photos.loadLogo(this@SettingsActivity) else null
                layoutParams = LinearLayout.LayoutParams(Ui.dp(this@SettingsActivity, 56f), Ui.dp(this@SettingsActivity, 56f))
            })
            cell.addView(Ui.text(this, labelText, 12f,
                if (isSel) theme.text else theme.subText, Ui.FONT_MED, Gravity.CENTER))
            cell.addView(Ui.spacer(this, 0f, 5f))
            cell.addView(View(this).apply {
                layoutParams = LinearLayout.LayoutParams(Ui.dp(this@SettingsActivity, 26f), Ui.dp(this@SettingsActivity, 3f))
                background = Ui.pill(this@SettingsActivity,
                    if (isSel) accent else 0x00000000)
            })
            logoGrid.addView(cell)
        }
        logoRow.addView(logoGrid)
        logoCard.addView(logoRow)
        logoCard.addView(Ui.spacer(this, 0f, 10f))
        logoCard.addView(Ui.ghostButton(this, "Upload my own logo image", theme) {
            pickFile(REQ_LOGO, "image/*")
        })
        content.addView(logoCard)

        // ---- Greeting ----
        content.addView(sectionTitle("Welcome greeting"))
        // Two-column denser (v1.3.7): greeting toggles side by side.
        val greetCols = Ui.row(this)
        greetCols.addView(toggleRow("Welcome screen on every start", prefs.greetingEnabled) {
            prefs.greetingEnabled = it; render()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply {
            marginEnd = Ui.dp(this@SettingsActivity, 28f) } })
        greetCols.addView(toggleRow("Voice greeting (speaks your name)", prefs.voiceGreeting) {
            prefs.voiceGreeting = it; render()
        }.apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
        content.addView(greetCols)
        val soundRow = Ui.row(this)
        soundRow.addView(Ui.ghostButton(this,
            prefs.welcomeSoundName?.let { "Welcome sound: $it" } ?: "Set custom welcome sound", theme) {
            pickFile(REQ_SOUND, "audio/*")
        })
        if (prefs.welcomeSoundName != null) {
            soundRow.addView(Ui.spacer(this, 12f))
            soundRow.addView(Ui.ghostButton(this, "Remove sound", theme) {
                prefs.welcomeSoundUri = null; prefs.welcomeSoundName = null; render()
            })
        }
        soundRow.addView(Ui.spacer(this, 12f))
        soundRow.addView(Ui.primaryButton(this, "Preview greeting", accent) {
            startActivity(Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(Greeting.EXTRA_GREET, true)
            })
        })
        content.addView(soundRow)

        // ---- Theme (whole layout) ----
        content.addView(sectionTitle("Home layout & theme"))
        val themeRow = Ui.row(this)
        for (t in Themes.ALL) {
            val isSel = prefs.themeVariant == t.key
            val cell = Ui.col(this).apply {
                // Same frame for every preview (v1.3.6 jury); selected
                // gets an accent ring, label row carries the check.
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                    cornerRadius = Ui.dp(this@SettingsActivity, 18f).toFloat()
                    setColor(Themes.withAlpha(0xFFFFFFFF.toInt(), if (isSel) 18 else 8))
                    setStroke(Ui.dp(this@SettingsActivity, if (isSel) 2f else 1f).coerceAtLeast(1),
                        if (isSel) accent else Themes.withAlpha(theme.text, 36))
                }
                setPadding(Ui.dp(this@SettingsActivity, 12f), Ui.dp(this@SettingsActivity, 12f),
                    Ui.dp(this@SettingsActivity, 12f), Ui.dp(this@SettingsActivity, 12f))
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply {
                    marginEnd = Ui.dp(this@SettingsActivity, 10f)
                }
                setOnClickListener {
                    prefs.themeVariant = t.key
                    recreate()
                }
            }
            // Mini layout sketch
            cell.addView(MiniHomeView(this, t, accent, prefs.bodyStyle, prefs.carColor).apply {
                layoutParams = LinearLayout.LayoutParams(-1, Ui.dp(this@SettingsActivity, 192f))
            })
            cell.addView(Ui.spacer(this, 0f, 10f))
            val labelRow = Ui.row(this).apply {
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(-1, -2)
            }
            if (isSel) {
                labelRow.addView(IconView(this).apply {
                    icon = "check"; tint = accent
                    layoutParams = LinearLayout.LayoutParams(
                        Ui.dp(this@SettingsActivity, 18f), Ui.dp(this@SettingsActivity, 18f))
                })
                labelRow.addView(Ui.spacer(this, 6f))
            }
            labelRow.addView(Ui.text(this, t.label, 16f, theme.text, Ui.FONT_MED, Gravity.CENTER))
            cell.addView(labelRow)
            cell.addView(Ui.text(this, when (t.key) {
                "sport" -> "Telemetry strip, big speed"
                "studio" -> "Graphite studio, side dock"
                else -> "Car hero, telemetry rails"
            }, 12.5f, theme.subText, Ui.FONT, Gravity.CENTER).apply {
                maxLines = 2
                setLineSpacing(0f, 1.2f)
            })
            themeRow.addView(cell)
        }
        content.addView(themeRow)
        content.addView(Ui.spacer(this, 0f, 14f))

        // Accent colours
        content.addView(label("Accent colour"))
        content.addView(Ui.spacer(this, 0f, 8f))
        val accentScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; isHorizontalFadingEdgeEnabled = false }
        val accentRow = Ui.row(this)
        for ((color, name) in Themes.ACCENTS) {
            val cell = Ui.col(this).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(Ui.dp(this@SettingsActivity, 106f), -2).apply {
                    marginEnd = Ui.dp(this@SettingsActivity, 8f)
                }
                Ui.pressable(this)
                contentDescription = name
                setOnClickListener {
                    prefs.accentColor = color
                    recreate()
                }
            }
            cell.addView(PaintChipView(this, color, prefs.accentColor == color, theme.text).apply {
                layoutParams = LinearLayout.LayoutParams(
                    Ui.dp(this@SettingsActivity, 46f), Ui.dp(this@SettingsActivity, 46f))
            })
            cell.addView(Ui.spacer(this, 0f, 6f))
            cell.addView(Ui.text(this, name, 13f,
                if (prefs.accentColor == color) theme.text else theme.subText,
                Ui.FONT_MED, Gravity.CENTER))
            accentRow.addView(cell)
        }
        accentScroll.addView(accentRow)
        content.addView(accentScroll)

        // Display scale
        content.addView(Ui.spacer(this, 0f, 16f))
        val scalePanel = Ui.col(this).apply {
            setPadding(Ui.dp(this@SettingsActivity, 4f), Ui.dp(this@SettingsActivity, 10f),
                Ui.dp(this@SettingsActivity, 4f), Ui.dp(this@SettingsActivity, 4f))
        }
        val scaleHead = Ui.row(this).apply { gravity = Gravity.CENTER_VERTICAL }
        scaleHead.addView(Ui.text(this, "Display scale", 16f, theme.text, Ui.FONT_MED).apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        val scaleLabel = Ui.text(this, "${prefs.uiScalePercent}%", 20f, accent, Ui.FONT_NUM_MED, Gravity.END)
        scaleHead.addView(scaleLabel)
        scalePanel.addView(scaleHead)
        scalePanel.addView(Ui.text(this,
            "Car, telemetry, dock and spacing scale together around the centred home.",
            13f, theme.subText))
        content.addView(scalePanel)
        val seek = SeekBar(this).apply {
            max = 50 // 80..130
            progress = prefs.uiScalePercent - 80
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    scaleLabel.text = "${progress + 80}%"
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    prefs.uiScalePercent = (sb?.progress ?: 20) + 80
                    recreate()
                }
            })
        }
        scalePanel.addView(seek)
        // Tick labels under the slider: 80 / 100 / 130
        val ticks = Ui.row(this).apply {
            setPadding(Ui.dp(this@SettingsActivity, 14f), 0,
                Ui.dp(this@SettingsActivity, 14f), Ui.dp(this@SettingsActivity, 6f))
        }
        ticks.addView(Ui.text(this, "80%", 12f, theme.subText, Ui.FONT_MED))
        ticks.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 0.4f)
        })
        ticks.addView(Ui.text(this, "100%", 12f, theme.subText, Ui.FONT_MED))
        ticks.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 0.6f)
        })
        ticks.addView(Ui.text(this, "130%", 12f, theme.subText, Ui.FONT_MED))
        scalePanel.addView(ticks)

        content.addView(toggleRow("Speed in mph (instead of km/h)", prefs.useMph) {
            prefs.useMph = it; render()
        })

        // ---- Shortcuts & OBD ----
        content.addView(sectionTitle("Shortcuts & car data"))
        val shortcutCols = Ui.row(this).apply { gravity = Gravity.TOP }
        val shortcutLeft = Ui.col(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply {
                marginEnd = Ui.dp(this@SettingsActivity, 28f) } }
        val shortcutRight = Ui.col(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        shortcutCols.addView(shortcutLeft); shortcutCols.addView(shortcutRight)
        content.addView(shortcutCols)
        shortcutLeft.addView(navRow("Android Auto app",
            (Apps.labelOf(this, prefs.aaPackage) ?: "Auto-detect") +
                if (prefs.aaComponent.isNullOrBlank()) " · default screen"
                else " · custom screen") {
            startActivity(Intent(this, AppPickerActivity::class.java).apply {
                putExtra(AppPickerActivity.EXTRA_MODE, AppPickerActivity.MODE_AA)
            })
        })
        shortcutRight.addView(navRow("CarPlay app",
            (Apps.labelOf(this, prefs.carplayPackage) ?: "Auto-detect") +
                if (prefs.carplayComponent.isNullOrBlank()) " · default screen"
                else " · custom screen") {
            startActivity(Intent(this, AppPickerActivity::class.java).apply {
                putExtra(AppPickerActivity.EXTRA_MODE, AppPickerActivity.MODE_CARPLAY)
            })
        })
        shortcutLeft.addView(navRow("OBD2 adapter",
            when {
                prefs.demoMode -> "Demo mode"
                prefs.adapterName != null -> prefs.adapterName!!
                else -> "Not set up"
            }) {
            startActivity(Intent(this, ObdSetupActivity::class.java))
        })
        shortcutRight.addView(navRow("Run setup wizard again", "Name, car, logo, greeting, permissions") {
            startActivity(Intent(this, SetupActivity::class.java))
        })

        content.addView(Ui.spacer(this, 0f, 18f))
        content.addView(Ui.text(this,
            "DriveWelcome 1.4.2 · Free & open source · No ads, no account.\n" +
            "Your photo, name and car data stay on this device.",
            13f, theme.subText, Ui.FONT, Gravity.CENTER))
        content.addView(Ui.spacer(this, 0f, 56f))
    }

    private fun label(s: String): TextView =
        Ui.text(this, s.uppercase(), 11f, theme.subText, Ui.FONT_MED, letterSpacing = 0.16f)

    private fun textInput(value: String, hint: String, onSave: (String) -> Unit): EditText =
        EditText(this).apply {
            setText(value)
            setHint(hint)
            setTextColor(theme.text)
            setHintTextColor(theme.subText)
            textSize = 17f
            typeface = Ui.FONT
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            background = Ui.glass(this@SettingsActivity, theme, 14f)
            setPadding(Ui.dp(this@SettingsActivity, 16f), Ui.dp(this@SettingsActivity, 12f),
                Ui.dp(this@SettingsActivity, 16f), Ui.dp(this@SettingsActivity, 12f))
            layoutParams = LinearLayout.LayoutParams(-1, -2)
            setOnFocusChangeListener { _, hasFocus ->
                if (!hasFocus) onSave(text.toString())
            }
            setOnEditorActionListener { _, _, _ -> onSave(text.toString()); true }
        }

    private fun hairline(): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(-1, 1)
        setBackgroundColor(Themes.withAlpha(theme.text, 26))
    }

    private fun toggleRow(labelText: String, value: Boolean, onChange: (Boolean) -> Unit): LinearLayout {
        // Grouped row (v1.3.6 jury): label + switch share one surface,
        // switch never orphans at the far edge of empty space.
        // Hairline row, no slab (v1.3.7 jury).
        val wrap = Ui.col(this)
        val row = Ui.row(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@SettingsActivity, 4f), Ui.dp(this@SettingsActivity, 14f),
                Ui.dp(this@SettingsActivity, 4f), Ui.dp(this@SettingsActivity, 14f))
        }
        row.addView(Ui.text(this, labelText, 16f, theme.text, Ui.FONT_MED).apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        row.addView(Ui.switchView(this, theme, accent, value) { onChange(it) })
        wrap.addView(row)
        wrap.addView(hairline())
        return wrap
    }

    private fun navRow(title: String, value: String, onClick: () -> Unit): LinearLayout {
        // Hairline row on the background — no card stack (v1.3.3).
        val wrap = Ui.col(this)
        val row = Ui.row(this).apply {
            setPadding(Ui.dp(this@SettingsActivity, 4f), Ui.dp(this@SettingsActivity, 14f),
                Ui.dp(this@SettingsActivity, 4f), Ui.dp(this@SettingsActivity, 14f))
            Ui.pressable(this)
            setOnClickListener { onClick() }
        }
        val texts = Ui.col(this).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        texts.addView(Ui.text(this, title, 16f, theme.text, Ui.FONT_MED))
        texts.addView(Ui.text(this, value, 13f, theme.subText))
        row.addView(texts)
        row.addView(Ui.text(this, "›", 24f, theme.subText, Ui.FONT_LIGHT))
        wrap.addView(row)
        wrap.addView(hairline())
        return wrap
    }

    private fun pickFile(request: Int, mime: String) {
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = mime
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            }, request)
        } catch (_: Exception) {
            toast("No file picker on this device")
        }
    }

    @Deprecated("deprecated")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) { render(); return }
        val uri: Uri = data?.data ?: run { render(); return }
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) {}
        when (requestCode) {
            REQ_PHOTO -> {
                val ok = readBytes(uri)?.let { Photos.saveCarFromBytes(this, it) } == true
                if (ok) { prefs.carSource = "photo"; toast("Car photo saved") }
                else toast("Could not read that photo")
            }
            REQ_LOGO -> {
                val ok = readBytes(uri)?.let { Photos.saveLogoFromBytes(this, it) } == true
                if (ok) { prefs.logoStyle = "photo"; toast("Logo saved") }
                else toast("Could not read that image")
            }
            REQ_SOUND -> {
                prefs.welcomeSoundUri = uri.toString()
                prefs.welcomeSoundName = displayName(uri) ?: "Custom sound"
                toast("Welcome sound set")
            }
        }
        render()
    }

    private fun readBytes(uri: Uri): ByteArray? = try {
        contentResolver.openInputStream(uri)?.use { it.readBytes() }
    } catch (_: Exception) { null }

    private fun displayName(uri: Uri): String? = try {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    } catch (_: Exception) { null }
}

/**
 * WYSIWYG miniature home (v1.3.5 jury): each preview is the actual
 * layout scaled down — same greeting/clock, same telemetry rails /
 * strip / row with labels, same dock with music cluster and every
 * action label, same left rail on Studio, backdrop-keyed car and
 * aurora orbs behind it. What you pick is what you get.
 */
class MiniHomeView(
    ctx: android.content.Context,
    private val t: DwTheme,
    private val accent: Int,
    private val bodyStyle: String,
    private val carColor: Int,
) : android.view.View(ctx) {
    private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

    companion object {
        private val cache = HashMap<Int, android.graphics.Bitmap?>()
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        val sport = t.key == "sport"
        val studio = t.key == "studio"
        val acc = if (sport) Themes.SPORT_ACCENT else accent
        val ink = t.text
        val sub = t.subText
        val clip = android.graphics.Path().apply {
            addRoundRect(0f, 0f, w, h, 14f, 14f, android.graphics.Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(clip)
        p.shader = android.graphics.LinearGradient(0f, 0f, 0f, h, t.bgTop, t.bgBottom,
            android.graphics.Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, p)
        p.shader = null
        // Intact photoreal asset full-frame (v1.3.6: no keying),
        // aurora ribbons as soft fields over its backdrop bands.
        val res = CarView.assetRes(bodyStyle)
        val bmp = cache.getOrPut(res) {
            try { android.graphics.BitmapFactory.decodeResource(resources, res) }
            catch (_: Exception) { null }
        }
        if (bmp != null) {
            p.isFilterBitmap = true
            p.shader = null
            // Photo as a middle band so preview type sits on scrims,
            // not across bodywork (v1.3.6 legibility).
            val dw = w * when { studio -> 0.66f; sport -> 0.60f; else -> 0.62f }
            val dh = dw * bmp.height / bmp.width
            val cxOff = if (studio) w * 0.08f else w * 0.03f
            val cyFrac = when { sport -> 0.315f; studio -> 0.63f; else -> 0.58f }
            val dst = android.graphics.RectF((w - dw) / 2f + cxOff,
                h * cyFrac - dh / 2f, (w + dw) / 2f + cxOff, h * cyFrac + dh / 2f)
            // Same glow field behind the plate as the real home
            // (v1.4.1 P0): liftedPlate field-matches to this, so
            // preview plate has no rectangle either.
            val glowA = if (sport) Themes.SPORT_ACCENT else 0xFF14C8B4.toInt()
            val glowB = if (sport) 0xFF7F1D1D.toInt() else 0xFF7C6FE0.toInt()
            p.shader = android.graphics.RadialGradient(
                dst.centerX(), dst.top + dst.height() * 0.46f, dst.width() * 0.74f,
                Themes.withAlpha(glowA, if (sport) 66 else 74),
                Themes.withAlpha(glowA, 0), android.graphics.Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, p)
            p.shader = android.graphics.RadialGradient(
                dst.left + dst.width() * 0.24f, dst.top + dst.height() * 0.22f,
                dst.width() * 0.52f,
                Themes.withAlpha(glowB, 58), Themes.withAlpha(glowB, 0),
                android.graphics.Shader.TileMode.CLAMP)
            canvas.drawRect(0f, 0f, w, h, p)
            p.shader = null
            CarView.drawFeatheredPlate(canvas, CarView.liftedPlate(bmp, res, sport), dst, p,
                viewW = w, viewH = h)
        }
        val ribbonCols = if (sport) listOf(Themes.SPORT_ACCENT, 0xFFDC2626.toInt())
            else if (studio) listOf(0xFF64748B.toInt(), 0xFF14C8B4.toInt())
            else listOf(0xFF14C8B4.toInt(), 0xFF7C6FE0.toInt())
        ribbonCols.forEachIndexed { i, col ->
            canvas.save()
            canvas.translate(w * (0.36f + i * 0.30f), h * (0.10f + i * 0.09f))
            canvas.rotate(-11f)
            canvas.scale(1f, 0.30f)
            p.shader = android.graphics.RadialGradient(0f, 0f, w * 0.52f,
                Themes.withAlpha(col, if (studio) 44 else 74),
                Themes.withAlpha(col, 0), android.graphics.Shader.TileMode.CLAMP)
            canvas.drawCircle(0f, 0f, w * 0.52f, p)
            canvas.restore()
        }
        p.shader = null
        // Top/bottom scrims so preview text stays legible.
        p.shader = android.graphics.LinearGradient(0f, 0f, 0f, h * 0.34f,
            Themes.withAlpha(0xFF05070A.toInt(), 205),
            Themes.withAlpha(0xFF05070A.toInt(), 0), android.graphics.Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h * 0.34f, p)
        p.shader = android.graphics.LinearGradient(0f, h * 0.78f, 0f, h,
            Themes.withAlpha(0xFF05070A.toInt(), 0),
            Themes.withAlpha(0xFF05070A.toInt(), 215), android.graphics.Shader.TileMode.CLAMP)
        canvas.drawRect(0f, h * 0.78f, w, h, p)
        p.shader = null

        fun text(s: String, x: Float, y: Float, size: Float, color: Int,
                 align: android.graphics.Paint.Align = android.graphics.Paint.Align.LEFT,
                 font: android.graphics.Typeface = Ui.FONT) {
            p.color = color; p.typeface = font; p.textSize = size; p.textAlign = align
            p.letterSpacing = 0f
            canvas.drawText(s, x, y, p)
        }
        fun glyph(icon: String, cx: Float, cy: Float, size: Float, tint: Int) {
            val iv = IconView(context).apply { this.icon = icon; this.tint = tint }
            val sz = size.toInt().coerceAtLeast(6)
            iv.measure(android.view.View.MeasureSpec.makeMeasureSpec(sz, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(sz, android.view.View.MeasureSpec.EXACTLY))
            iv.layout(0, 0, sz, sz)
            canvas.save(); canvas.translate(cx - size / 2, cy - size / 2)
            iv.draw(canvas); canvas.restore()
        }
        // Simplified large layout-only preview (v1.3.7): name, clock,
        // telemetry values and dock icons at legible size — no
        // microtext anywhere.
        val greetX = if (studio) w * 0.145f else w * 0.045f
        text("Alhaj", greetX, h * 0.150f, h * 0.130f, ink, font = Ui.FONT_DISPLAY)
        if (sport) text("MIDNIGHT SPORT", greetX, h * 0.215f, h * 0.052f,
            Themes.SPORT_ACCENT, font = Ui.FONT_BOLD)
        text("4:05 PM", w * 0.955f, h * 0.140f, h * 0.130f, ink,
            android.graphics.Paint.Align.RIGHT, Ui.FONT_NUM)
        // No date/OBD microtext in previews (v1.3.6: legible only).

        fun dock(x0: Float, actions: List<Triple<String, String, Boolean>>) {
            val y0 = h * 0.845f; val y1 = h * 0.965f
            p.color = if (sport) 0xCC140607.toInt() else 0xB30A1016.toInt()
            p.style = android.graphics.Paint.Style.FILL
            canvas.drawRoundRect(x0, y0, w * 0.97f, y1, h * 0.045f, h * 0.045f, p)
            p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = 1.2f
            p.color = if (sport) Themes.withAlpha(Themes.SPORT_ACCENT, 140)
                else Themes.withAlpha(ink, 55)
            canvas.drawRoundRect(x0, y0, w * 0.97f, y1, h * 0.045f, h * 0.045f, p)
            p.style = android.graphics.Paint.Style.FILL
            val midY = (y0 + y1) / 2
            // Music cluster: art, title/artist, prev/play/next.
            val art = h * 0.085f
            p.color = Themes.withAlpha(acc, 215)
            canvas.drawRoundRect(x0 + w * 0.018f, midY - art / 2,
                x0 + w * 0.018f + art, midY + art / 2, 4f, 4f, p)
            glyph("music", x0 + w * 0.018f + art / 2, midY, art * 0.7f, 0xFFFFFFFF.toInt())
            val tx = x0 + w * 0.018f + art + w * 0.016f
            text("Kesariya", tx, midY + h * 0.024f, h * 0.072f, ink, font = Ui.FONT_MED)
            val playX = x0 + (w * 0.97f - x0) * if (actions.isEmpty()) 0.88f else 0.40f
            glyph("prev", playX - h * 0.085f, midY, h * 0.06f, ink)
            p.color = acc
            canvas.drawCircle(playX, midY, h * 0.042f, p)
            glyph("pause", playX, midY, h * 0.055f,
                if (sport) 0xFFFFFFFF.toInt() else 0xFF06121A.toInt())
            glyph("next", playX + h * 0.085f, midY, h * 0.06f, ink)
            if (actions.isEmpty()) return
            val divX = x0 + (w * 0.97f - x0) * 0.485f
            p.color = Themes.withAlpha(ink, 45)
            canvas.drawRect(divX, y0 + h * 0.025f, divX + 1.2f, y1 - h * 0.025f, p)
            val startX = divX + w * 0.012f
            val stepX = (w * 0.97f - startX) / actions.size
            actions.forEachIndexed { i, (icon, _, dot) ->
                val lx = startX + stepX * (i + 0.5f)
                glyph(icon, lx, midY, h * 0.075f, ink)
                if (dot) {
                    p.color = acc
                    canvas.drawCircle(lx + h * 0.045f, midY + h * 0.040f, h * 0.013f, p)
                }
            }
        }
        val dockActions = listOf(
            Triple("apps", "Apps", false),
            Triple("navigate", "Navigate", false),
            Triple("music", "Music", false),
            Triple("settings", "Settings", false))

        fun telemetryCell(label: String, value: String, x: Float, y: Float,
                          size: Float, end: Boolean = false,
                          valueColor: Int = ink) {
            val align = if (end) android.graphics.Paint.Align.RIGHT
                else android.graphics.Paint.Align.LEFT
            p.color = acc
            val tickW = h * 0.045f
            canvas.drawRoundRect(if (end) x - tickW else x, y - h * 0.052f,
                if (end) x else x + tickW, y - h * 0.040f, 2f, 2f, p)
            text(label, if (end) x - tickW - w * 0.008f else x + tickW + w * 0.008f,
                y - h * 0.042f, h * 0.056f, sub, align, Ui.FONT_MED)
            text(value, x, y + size * 0.82f, size, valueColor, align,
                if (sport) Ui.FONT_MED else Ui.FONT_LIGHT)
        }

        when {
            sport -> {
                // Scrim so strip labels never sit on the floor
                // reflection (v1.4.1 P1).
                p.shader = android.graphics.LinearGradient(0f, h * 0.52f, 0f, h * 0.84f,
                    Themes.withAlpha(0xFF05070A.toInt(), 0),
                    Themes.withAlpha(0xFF05070A.toInt(), 225),
                    android.graphics.Shader.TileMode.CLAMP)
                canvas.drawRect(0f, h * 0.60f, w, h * 0.84f, p)
                p.shader = null
                val y = h * 0.720f
                val cells = listOf(
                    Triple("SPEED", "68", 0.045f), Triple("RPM", "2,534", 0.38f),
                    Triple("COOLANT", "91°C", 0.68f))
                cells.forEachIndexed { i, (lab, v, fx) ->
                    telemetryCell(lab, v, w * fx, y,
                        if (i == 0) h * 0.165f else h * 0.105f,
                        valueColor = if (i == 0) Themes.SPORT_ACCENT else ink)
                }
                dock(w * 0.03f, dockActions)
            }
            studio -> {
                p.color = 0xCC0A0E13.toInt()
                canvas.drawRect(0f, 0f, w * 0.115f, h, p)
                p.color = Themes.withAlpha(ink, 40)
                canvas.drawRect(w * 0.115f, 0f, w * 0.115f + 1.2f, h, p)
                listOf("apps", "navigate", "gauge", "music",
                    "androidauto", "carplay", "settings").forEachIndexed { i, icon ->
                    val ly = h * (0.085f + i * 0.137f)
                    glyph(icon, w * 0.057f, ly, h * 0.078f, ink)
                }
                val y = h * 0.285f
                listOf(Triple("SPEED", "68", 0.145f), Triple("RPM", "2,534", 0.40f),
                    Triple("COOLANT", "91°C", 0.63f))
                    .forEachIndexed { i, (lab, v, fx) ->
                        telemetryCell(lab, v, w * fx, y,
                            if (i == 0) h * 0.100f else h * 0.088f)
                    }
                dock(w * 0.145f, emptyList())
            }
            else -> {
                // Two readouts in clear corners + map-card hint right:
                // nothing printed across the car (v1.3.9 P1).
                telemetryCell("SPEED", "72", w * 0.045f, h * 0.340f, h * 0.160f)
                telemetryCell("RPM", "2,674", w * 0.045f, h * 0.580f, h * 0.100f)
                // Mini projection+map card, top-right under clock
                val cardX = w * 0.665f; val cardY = h * 0.235f
                val cardW = w * 0.305f; val cardH = h * 0.40f
                p.color = 0xD90C1219.toInt()
                canvas.drawRoundRect(cardX, cardY, cardX + cardW, cardY + cardH,
                    h * 0.05f, h * 0.05f, p)
                // Dark map, not a solid teal rectangle: slate field,
                // pale road strokes, accent puck (matches home card).
                p.color = 0xFF101A26.toInt()
                canvas.drawRoundRect(cardX + w * 0.012f, cardY + h * 0.02f,
                    cardX + cardW - w * 0.012f, cardY + cardH * 0.62f,
                    h * 0.035f, h * 0.035f, p)
                // Road network like the real classified night map:
                // many thin pale streets + one amber arterial.
                p.style = android.graphics.Paint.Style.STROKE
                p.strokeCap = android.graphics.Paint.Cap.ROUND
                val mx = cardX + w * 0.012f; val my = cardY + h * 0.02f
                val mw = cardW - w * 0.024f; val mh = cardH * 0.60f
                // Faint irregular street hints only (v1.4.2 P1):
                // the old ruled grid + amber diagonal read as a
                // fake road diagram, not the real night map.
                p.strokeWidth = h * 0.006f
                p.color = Themes.withAlpha(0xFF8FA8BE.toInt(), 62)
                val streets = listOf(
                    listOf(0.04f to 0.92f, 0.20f to 0.55f, 0.17f to 0.06f),
                    listOf(0.38f to 1.0f, 0.44f to 0.62f, 0.58f to 0.30f, 0.55f to 0.0f),
                    listOf(0.78f to 0.96f, 0.72f to 0.48f, 0.86f to 0.10f),
                    listOf(0.0f to 0.30f, 0.30f to 0.38f, 0.62f to 0.30f, 1.0f to 0.42f),
                    listOf(0.02f to 0.74f, 0.36f to 0.66f, 0.70f to 0.78f, 1.0f to 0.68f),
                )
                for (street in streets) {
                    val path = android.graphics.Path()
                    street.forEachIndexed { i, (fx, fy) ->
                        if (i == 0) path.moveTo(mx + mw * fx, my + mh * fy)
                        else path.lineTo(mx + mw * fx, my + mh * fy)
                    }
                    canvas.drawPath(path, p)
                }
                p.strokeWidth = h * 0.009f
                p.color = Themes.withAlpha(0xFFC79A5B.toInt(), 88)
                canvas.drawLine(mx + mw * 0.12f, my + mh, mx + mw * 0.60f, my, p)
                p.style = android.graphics.Paint.Style.FILL
                // No microtext at preview size.
                p.color = Themes.withAlpha(acc, 70)
                canvas.drawCircle(cardX + cardW * 0.62f, cardY + cardH * 0.36f,
                    h * 0.045f, p)
                p.color = acc
                canvas.drawCircle(cardX + cardW * 0.62f, cardY + cardH * 0.36f,
                    h * 0.020f, p)
                glyph("androidauto", cardX + cardW * 0.27f, cardY + cardH * 0.82f,
                    h * 0.10f, ink)
                glyph("carplay", cardX + cardW * 0.73f, cardY + cardH * 0.82f,
                    h * 0.10f, ink)
                dock(w * 0.03f, dockActions)
            }
        }
        canvas.restore()
    }
}
