package com.alhajsid.drivewelcome

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.InputType
import android.view.Gravity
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
        val identity = card()
        identity.addView(label("Your name"))
        identity.addView(textInput(prefs.ownerName, "Your name") { prefs.ownerName = it })
        identity.addView(Ui.spacer(this, 0f, 12f))
        identity.addView(label("Your car"))
        identity.addView(textInput(prefs.carName, "Make, model, variant") { prefs.carName = it })
        content.addView(identity)

        // ---- Car look ----
        content.addView(sectionTitle("Car look"))
        val look = card()
        val preview = CarView(this).apply {
            bodyStyle = prefs.bodyStyle; carColor = prefs.carColor
            darkBg = theme.dark; accent = this@SettingsActivity.accent
            photo = if (prefs.carSource == "photo") Photos.loadCar(this@SettingsActivity) else null
            layoutParams = LinearLayout.LayoutParams(-1, Ui.dp(this@SettingsActivity, 200f))
        }
        look.addView(preview)
        look.addView(Ui.spacer(this, 0f, 8f))
        // Body styles
        val styleRow = Ui.row(this)
        for ((key, labelText) in CarView.STYLES) {
            val isSel = prefs.carSource == "library" && prefs.bodyStyle == key
            val cell = Ui.col(this).apply {
                gravity = Gravity.CENTER
                background = if (isSel) Ui.pill(this@SettingsActivity, Themes.withAlpha(accent, 46), accent)
                    else Ui.glass(this@SettingsActivity, theme, 14f)
                setPadding(Ui.dp(this@SettingsActivity, 6f), Ui.dp(this@SettingsActivity, 6f),
                    Ui.dp(this@SettingsActivity, 6f), Ui.dp(this@SettingsActivity, 6f))
                layoutParams = LinearLayout.LayoutParams(0, Ui.dp(this@SettingsActivity, 80f), 1f).apply {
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
            cell.addView(Ui.text(this, labelText, 11f, theme.subText, Ui.FONT_MED, Gravity.CENTER))
            styleRow.addView(cell)
        }
        look.addView(styleRow)
        look.addView(Ui.spacer(this, 0f, 12f))
        // Colours
        val colorScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val colorRow = Ui.row(this)
        for ((color, name) in Themes.CAR_COLORS) {
            colorRow.addView(android.view.View(this).apply {
                layoutParams = LinearLayout.LayoutParams(Ui.dp(this@SettingsActivity, 44f), Ui.dp(this@SettingsActivity, 44f)).apply {
                    marginEnd = Ui.dp(this@SettingsActivity, 10f)
                }
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(color)
                    setStroke(Ui.dp(this@SettingsActivity, if (prefs.carColor == color) 3f else 1f),
                        if (prefs.carColor == color) accent else theme.cardStroke)
                }
                contentDescription = name
                setOnClickListener {
                    prefs.carColor = color; prefs.carSource = "library"; render()
                }
            })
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
                background = if (isSel) Ui.pill(this@SettingsActivity, Themes.withAlpha(accent, 46), accent)
                    else Ui.glass(this@SettingsActivity, theme, 14f)
                setPadding(Ui.dp(this@SettingsActivity, 4f), Ui.dp(this@SettingsActivity, 8f),
                    Ui.dp(this@SettingsActivity, 4f), Ui.dp(this@SettingsActivity, 8f))
                layoutParams = LinearLayout.LayoutParams(0, Ui.dp(this@SettingsActivity, 88f), 1f).apply {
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
                layoutParams = LinearLayout.LayoutParams(Ui.dp(this@SettingsActivity, 44f), Ui.dp(this@SettingsActivity, 44f))
            })
            cell.addView(Ui.text(this, labelText, 10f, theme.subText, Ui.FONT_MED, Gravity.CENTER))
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
        content.addView(toggleRow("Welcome screen on every start", prefs.greetingEnabled) {
            prefs.greetingEnabled = it; render()
        })
        content.addView(toggleRow("Voice greeting (speaks your name)", prefs.voiceGreeting) {
            prefs.voiceGreeting = it; render()
        })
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
                background = if (isSel) Ui.pill(this@SettingsActivity, Themes.withAlpha(accent, 40), accent)
                    else Ui.glass(this@SettingsActivity, theme, 16f)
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
            cell.addView(ThemeSketch(this, t, accent).apply {
                layoutParams = LinearLayout.LayoutParams(-1, Ui.dp(this@SettingsActivity, 86f))
            })
            cell.addView(Ui.spacer(this, 0f, 8f))
            cell.addView(Ui.text(this, t.label, 15f, theme.text, Ui.FONT_MED, Gravity.CENTER))
            cell.addView(Ui.text(this, when (t.key) {
                "sport" -> "Gauges + right dock"
                "studio" -> "Light, left rail + map"
                else -> "Car hero + bottom dock"
            }, 12f, theme.subText, Ui.FONT, Gravity.CENTER))
            themeRow.addView(cell)
        }
        content.addView(themeRow)
        content.addView(Ui.spacer(this, 0f, 14f))

        // Accent colours
        content.addView(label("Accent colour"))
        content.addView(Ui.spacer(this, 0f, 8f))
        val accentScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val accentRow = Ui.row(this)
        for ((color, name) in Themes.ACCENTS) {
            accentRow.addView(android.view.View(this).apply {
                layoutParams = LinearLayout.LayoutParams(Ui.dp(this@SettingsActivity, 44f), Ui.dp(this@SettingsActivity, 44f)).apply {
                    marginEnd = Ui.dp(this@SettingsActivity, 10f)
                }
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(color)
                    setStroke(Ui.dp(this@SettingsActivity, if (prefs.accentColor == color) 3f else 1f),
                        if (prefs.accentColor == color) theme.text else theme.cardStroke)
                }
                contentDescription = name
                setOnClickListener {
                    prefs.accentColor = color
                    recreate()
                }
            })
        }
        accentScroll.addView(accentRow)
        content.addView(accentScroll)

        // Display scale
        content.addView(Ui.spacer(this, 0f, 16f))
        val scaleLabel = label("Display scale — ${prefs.uiScalePercent}% (scales the whole home screen)")
        content.addView(scaleLabel)
        val seek = SeekBar(this).apply {
            max = 50 // 80..130
            progress = prefs.uiScalePercent - 80
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    scaleLabel.text = "Display scale — ${progress + 80}% (scales the whole home screen)"
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    prefs.uiScalePercent = (sb?.progress ?: 20) + 80
                    recreate()
                }
            })
        }
        content.addView(seek)

        content.addView(toggleRow("Speed in mph (instead of km/h)", prefs.useMph) {
            prefs.useMph = it; render()
        })

        // ---- Shortcuts & OBD ----
        content.addView(sectionTitle("Shortcuts & car data"))
        content.addView(navRow("Android Auto app",
            Apps.labelOf(this, prefs.aaPackage) ?: "Auto-detect") {
            startActivity(Intent(this, AppPickerActivity::class.java).apply {
                putExtra(AppPickerActivity.EXTRA_MODE, AppPickerActivity.MODE_AA)
            })
        })
        content.addView(navRow("CarPlay app",
            Apps.labelOf(this, prefs.carplayPackage) ?: "Auto-detect") {
            startActivity(Intent(this, AppPickerActivity::class.java).apply {
                putExtra(AppPickerActivity.EXTRA_MODE, AppPickerActivity.MODE_CARPLAY)
            })
        })
        content.addView(navRow("OBD2 adapter",
            when {
                prefs.demoMode -> "Demo mode"
                prefs.adapterName != null -> prefs.adapterName!!
                else -> "Not set up"
            }) {
            startActivity(Intent(this, ObdSetupActivity::class.java))
        })
        content.addView(navRow("Run setup wizard again", "Name, car, logo, greeting, permissions") {
            startActivity(Intent(this, SetupActivity::class.java))
        })

        content.addView(Ui.spacer(this, 0f, 18f))
        content.addView(Ui.text(this,
            "DriveWelcome 1.0.0 · Free & open source · No ads, no account.\n" +
            "Your photo, name and car data stay on this device.",
            13f, theme.subText, Ui.FONT, Gravity.CENTER))
        content.addView(Ui.spacer(this, 0f, 12f))
    }

    private fun label(s: String): TextView =
        Ui.text(this, s, 13f, accent, Ui.FONT_BOLD, letterSpacing = 0.1f)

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

    private fun toggleRow(labelText: String, value: Boolean, onChange: (Boolean) -> Unit): LinearLayout {
        val row = Ui.row(this).apply {
            background = Ui.glass(this@SettingsActivity, theme, 14f)
            setPadding(Ui.dp(this@SettingsActivity, 18f), Ui.dp(this@SettingsActivity, 12f),
                Ui.dp(this@SettingsActivity, 18f), Ui.dp(this@SettingsActivity, 12f))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = Ui.dp(this@SettingsActivity, 10f)
            }
        }
        row.addView(Ui.text(this, labelText, 16f, theme.text, Ui.FONT_MED).apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        row.addView(Ui.text(this, if (value) "ON" else "OFF", 13f,
            if (value) 0xFF06121A.toInt() else theme.subText, Ui.FONT_BOLD, Gravity.CENTER).apply {
            background = Ui.pill(this@SettingsActivity, if (value) accent else theme.card, theme.cardStroke)
            setPadding(Ui.dp(this@SettingsActivity, 18f), Ui.dp(this@SettingsActivity, 8f),
                Ui.dp(this@SettingsActivity, 18f), Ui.dp(this@SettingsActivity, 8f))
            setOnClickListener { onChange(!value) }
        })
        return row
    }

    private fun navRow(title: String, value: String, onClick: () -> Unit): LinearLayout {
        val row = Ui.row(this).apply {
            background = Ui.glass(this@SettingsActivity, theme, 14f)
            setPadding(Ui.dp(this@SettingsActivity, 18f), Ui.dp(this@SettingsActivity, 14f),
                Ui.dp(this@SettingsActivity, 18f), Ui.dp(this@SettingsActivity, 14f))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = Ui.dp(this@SettingsActivity, 10f)
            }
            setOnClickListener { onClick() }
        }
        val texts = Ui.col(this).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        texts.addView(Ui.text(this, title, 16f, theme.text, Ui.FONT_MED))
        texts.addView(Ui.text(this, value, 13f, theme.subText))
        row.addView(texts)
        row.addView(Ui.text(this, "›", 24f, theme.subText, Ui.FONT_LIGHT))
        return row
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

/** Tiny layout sketch for theme picker — shows structure difference. */
class ThemeSketch(ctx: android.content.Context, private val t: DwTheme, private val accent: Int) :
    android.view.View(ctx) {
    private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: android.graphics.Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        p.shader = android.graphics.LinearGradient(0f, 0f, 0f, h, t.bgTop, t.bgBottom,
            android.graphics.Shader.TileMode.CLAMP)
        canvas.drawRoundRect(0f, 0f, w, h, 14f, 14f, p)
        p.shader = null
        fun block(x: Float, y: Float, bw: Float, bh: Float, color: Int, r: Float = 6f) {
            p.color = color
            canvas.drawRoundRect(x * w, y * h, (x + bw) * w, (y + bh) * h, r, r, p)
        }
        val cardC = if (t.dark) Themes.withAlpha(0xFFFFFFFF.toInt(), 46) else Themes.withAlpha(0xFF0F172A.toInt(), 36)
        when (t.key) {
            "sport" -> {
                block(0.05f, 0.08f, 0.55f, 0.16f, cardC)
                // gauges
                p.color = accent
                p.style = android.graphics.Paint.Style.STROKE
                p.strokeWidth = 5f
                canvas.drawCircle(w * 0.16f, h * 0.55f, h * 0.20f, p)
                canvas.drawCircle(w * 0.72f, h * 0.55f, h * 0.20f, p)
                p.style = android.graphics.Paint.Style.FILL
                block(0.30f, 0.48f, 0.28f, 0.20f, Themes.withAlpha(accent, 160), 10f)
                block(0.05f, 0.80f, 0.78f, 0.14f, cardC)
                block(0.88f, 0.08f, 0.09f, 0.86f, cardC) // right dock
            }
            "studio" -> {
                block(0.04f, 0.08f, 0.10f, 0.86f, cardC) // left rail
                block(0.19f, 0.08f, 0.45f, 0.18f, cardC)
                block(0.24f, 0.42f, 0.42f, 0.24f, Themes.withAlpha(accent, 170), 12f)
                block(0.19f, 0.78f, 0.50f, 0.16f, cardC)
                block(0.74f, 0.08f, 0.22f, 0.86f, cardC) // map panel
            }
            else -> {
                block(0.05f, 0.08f, 0.42f, 0.26f, cardC)
                block(0.55f, 0.08f, 0.40f, 0.26f, cardC)
                block(0.22f, 0.44f, 0.56f, 0.24f, Themes.withAlpha(accent, 170), 12f)
                block(0.05f, 0.76f, 0.90f, 0.09f, cardC)
                block(0.05f, 0.88f, 0.90f, 0.09f, cardC)
            }
        }
    }
}
