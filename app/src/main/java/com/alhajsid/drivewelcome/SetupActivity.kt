package com.alhajsid.drivewelcome

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * First-run setup wizard (also re-runnable from Settings):
 * 1 You & your car · 2 Car look & colour · 3 Startup logo ·
 * 4 Welcome greeting · 5 Permissions & home screen
 */
class SetupActivity : BaseActivity() {
    private var step = 0
    private val totalSteps = 5
    private lateinit var content: LinearLayout
    private lateinit var progress: LinearLayout
    private var nameInput: EditText? = null
    private var carInput: EditText? = null
    private var carPreview: CarView? = null
    private var logoPreview: LogoView? = null
    private var backBtn: android.widget.Button? = null

    companion object {
        private const val NEXT_ID = 4242
        private const val REQ_PHOTO = 21
        private const val REQ_LOGO = 22
        private const val REQ_SOUND = 23
        val CAR_PRESETS = listOf(
            "Nissan Micra", "Honda Civic", "Honda City", "Toyota Corolla",
            "Toyota Fortuner", "Hyundai Creta", "Hyundai i20", "Kia Seltos",
            "Maruti Swift", "Maruti Baleno", "Mahindra Scorpio", "Mahindra Thar",
            "Tata Nexon", "Volkswagen Polo", "Skoda Octavia", "Ford EcoSport",
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = rootLayout()
        val outer = Ui.col(this).apply {
            setPadding(Ui.dp(this@SetupActivity, 32f), Ui.dp(this@SetupActivity, 22f),
                Ui.dp(this@SetupActivity, 32f), Ui.dp(this@SetupActivity, 18f))
        }
        val header = Ui.row(this)
        header.addView(Ui.text(this, "DriveWelcome", 22f, theme.text, Ui.FONT_MED))
        header.addView(Ui.spacer(this, 12f))
        header.addView(Ui.text(this, "SETUP", 12f, accent, Ui.FONT_BOLD, letterSpacing = 0.2f))
        outer.addView(header)
        outer.addView(Ui.spacer(this, 0f, 12f))
        progress = Ui.row(this)
        outer.addView(progress)
        outer.addView(Ui.spacer(this, 0f, 14f))

        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            isVerticalFadingEdgeEnabled = true
            setFadingEdgeLength(Ui.dp(this@SetupActivity, 40f))
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        }
        content = Ui.col(this).apply {
            setPadding(0, 0, 0, Ui.dp(this@SetupActivity, 44f))
        }
        scroll.addView(content)
        outer.addView(scroll)

        val nav = Ui.row(this).apply { gravity = Gravity.CENTER_VERTICAL }
        backBtn = Ui.ghostButton(this, "Back", theme) {
            if (step > 0) { saveStep(); step--; render() } else finish()
        }
        nav.addView(backBtn)
        nav.addView(Ui.spacer(this, 12f).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        })
        val skipBtn = Ui.ghostButton(this, "Skip setup", theme) { finishSetup() }
        nav.addView(skipBtn)
        nav.addView(Ui.spacer(this, 12f))
        val nextBtn = Ui.primaryButton(this, "Continue", accent) {
            saveStep()
            if (step < totalSteps - 1) { step++; render() } else finishSetup()
        }
        nextBtn.id = NEXT_ID
        nav.addView(nextBtn)
        outer.addView(Ui.spacer(this, 0f, 10f))
        outer.addView(nav)
        root.addView(outer, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        render()
    }

    private fun render() {
        // Progress dots
        progress.removeAllViews()
        for (i in 0 until totalSteps) {
            val dot = android.view.View(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    Ui.dp(this@SetupActivity, if (i == step) 34f else 18f),
                    Ui.dp(this@SetupActivity, 6f)).apply {
                    marginEnd = Ui.dp(this@SetupActivity, 6f)
                }
                background = Ui.pill(this@SetupActivity,
                    if (i <= step) accent else Themes.withAlpha(theme.text, 40))
            }
            progress.addView(dot)
        }
        findViewById<android.widget.Button>(NEXT_ID)?.text =
            if (step == totalSteps - 1) "Finish" else "Continue"
        // No Back on the first step — there is nowhere to go back to.
        backBtn?.visibility = if (step == 0) android.view.View.INVISIBLE
            else android.view.View.VISIBLE

        content.removeAllViews()
        when (step) {
            0 -> stepIdentity()
            1 -> stepCarLook()
            2 -> stepLogo()
            3 -> stepGreeting()
            else -> stepPermissions()
        }
    }

    private fun title(s: String, sub: String) {
        content.addView(Ui.text(this, s, 38f, theme.text, Ui.FONT_DISPLAY))
        content.addView(Ui.spacer(this, 0f, 4f))
        content.addView(Ui.text(this, sub, 16f, theme.subText))
        content.addView(Ui.spacer(this, 0f, 12f))
    }

    private fun input(hint: String, value: String): EditText = EditText(this).apply {
        setHint(hint)
        setText(value)
        setTextColor(theme.text)
        setHintTextColor(theme.subText)
        textSize = 18f
        typeface = Ui.FONT
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        background = Ui.glass(this@SetupActivity, theme, 14f)
        setPadding(Ui.dp(this@SetupActivity, 18f), Ui.dp(this@SetupActivity, 14f),
            Ui.dp(this@SetupActivity, 18f), Ui.dp(this@SetupActivity, 14f))
        layoutParams = LinearLayout.LayoutParams(-1, -2)
    }

    /** Quiet text suggestions wrapped in rows — never a sliced
     *  half-word at a scroll edge (v1.3.5 jury). */
    private fun chipRow(items: List<String>, selected: String?, onPick: (String) -> Unit): LinearLayout {
        val wrap = Ui.col(this).apply { clipChildren = false; clipToPadding = false }
        for (chunk in items.chunked(3)) {
        // v1.4.2 P0: baseline alignment shifted chips up into the
        // row's clipping top edge (flat-cut top corners).
        val row = Ui.row(this).apply {
            gravity = Gravity.TOP; isBaselineAligned = false
            clipChildren = false; clipToPadding = false
            setPadding(0, Ui.dp(this@SetupActivity, 2f), 0, 0)
        }
        for (item in chunk) {
            val chip = Ui.chip(this, item, item == selected, accent, theme).apply {
                layoutParams = LinearLayout.LayoutParams(
                    -2, Ui.dp(this@SetupActivity, 48f)).apply {
                    marginEnd = Ui.dp(this@SetupActivity, 10f)
                    bottomMargin = Ui.dp(this@SetupActivity, 10f)
                }
                setOnClickListener { onPick(item) }
            }
            row.addView(chip)
        }
        wrap.addView(row)
        }
        return wrap
    }

    // ---- Steps ----

    private fun stepIdentity() {
        title("You and your car", "Your car will greet you by name on every start.")
        content.addView(Ui.spacer(this, 0f, 2f))
        // Two columns: fields left, seamless car preview right —
        // no cavernous full-width fields, no void under the car.
        val row = Ui.row(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val fields = Ui.col(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        fields.addView(Ui.text(this, "YOUR NAME", 11f, theme.subText, Ui.FONT_MED, letterSpacing = 0.16f))
        fields.addView(Ui.spacer(this, 0f, 6f))
        nameInput = input("e.g. Alhaj", prefs.ownerName)
        fields.addView(nameInput)
        fields.addView(Ui.spacer(this, 0f, 10f))
        fields.addView(Ui.text(this, "YOUR CAR", 11f, theme.subText, Ui.FONT_MED, letterSpacing = 0.16f))
        fields.addView(Ui.spacer(this, 0f, 6f))
        carInput = input("Make, model, variant — e.g. Nissan Micra XV", prefs.carName)
        fields.addView(carInput)
        fields.addView(Ui.spacer(this, 0f, 8f))
        fields.addView(Ui.text(this, "YOUR CAR'S MAKE — FOR YOUR BRAND WELCOME",
            11f, theme.subText, Ui.FONT_MED, letterSpacing = 0.16f))
        fields.addView(Ui.spacer(this, 0f, 8f))
        // Make selection drives the startup brand greeting
        // ("Welcome to Hyundai, <name>") — typography + initial
        // emblem only, no trademark artwork (alhaj 2027-01-01).
        // Wrapped rows, never a sliced chip at a scroll edge (P0 jury).
        val makeWrap = Ui.col(this).apply { clipChildren = false; clipToPadding = false }
        val makeChips = mutableMapOf<String, android.widget.TextView>()
        fun styleMakeChip(make: String, sel: Boolean) {
            val chip = makeChips[make] ?: return
            chip.text = if (sel) "✓  $make" else make
            chip.setTextColor(if (sel) 0xFF06121A.toInt() else theme.text)
            chip.typeface = if (sel) Ui.FONT_BOLD else Ui.FONT_MED
            chip.background = Ui.pill(this@SetupActivity,
                if (sel) accent else Themes.withAlpha(theme.text, 14),
                if (sel) accent else Themes.withAlpha(theme.text, 70))
        }
        for (chunk in Brands.MAKES.chunked(4)) {
        val makeRow = Ui.row(this).apply {
            gravity = Gravity.TOP; isBaselineAligned = false
            clipChildren = false; clipToPadding = false
            setPadding(0, Ui.dp(this@SetupActivity, 2f), 0, 0)
        }
        for (make in chunk) {
            val isSel = prefs.carMake.equals(make, ignoreCase = true) ||
                Brands.detectMake(carInput?.text?.toString() ?: "")
                    .equals(make, ignoreCase = true)
            val chipView = Ui.chip(this, make, isSel, accent, theme).apply {
                layoutParams = LinearLayout.LayoutParams(
                    -2, Ui.dp(this@SetupActivity, 44f)).apply {
                    marginEnd = Ui.dp(this@SetupActivity, 9f)
                    bottomMargin = Ui.dp(this@SetupActivity, 7f)
                }
                setOnClickListener {
                    prefs.carMake = make
                    val model = Brands.modelOf(carInput?.text?.toString() ?: "", prefs.carMake)
                    val full = listOf(make, model).filter { it.isNotBlank() }
                        .joinToString(" ")
                    prefs.carName = full
                    prefs.carModel = model
                    if (full.contains("Micra", ignoreCase = true)) {
                        prefs.bodyStyle = "micra"; prefs.carSource = "library"
                    }
                    render()
                }
            }
            makeChips[make] = chipView
            makeRow.addView(chipView)
        }
        makeWrap.addView(makeRow)
        }
        // Typing "Nissan Micra XV" selects the Nissan chip live —
        // the chip row must reflect the typed car (v1.4.0 P1).
        carInput?.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(e: android.text.Editable?) {
                val detected = Brands.detectMake(e?.toString() ?: "")
                for (make in Brands.MAKES) styleMakeChip(make,
                    make.equals(detected, ignoreCase = true) ||
                    (detected.isBlank() &&
                        prefs.carMake.equals(make, ignoreCase = true)))
            }
            override fun beforeTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
            override fun onTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
        })
        fields.addView(makeWrap)
        fields.addView(Ui.spacer(this, 0f, 6f))
        fields.addView(Ui.text(this,
            "Optional — you can change these later in Settings.",
            13.5f, theme.subText).apply { setLineSpacing(0f, 1.3f) })
        row.addView(fields)
        row.addView(Ui.spacer(this, 36f))
        val preview = carPreviewView().apply {
            widthFraction = 1f
            layoutParams = LinearLayout.LayoutParams(0, Ui.dp(this@SetupActivity, 360f), 1.25f)
        }
        row.addView(preview)
        content.addView(row)
    }

    private fun carPreviewView(): CarView = CarView(this).apply {
        bodyStyle = prefs.bodyStyle
        carColor = prefs.carColor
        darkBg = theme.dark
        accent = this@SetupActivity.accent
        photo = if (prefs.carSource == "photo") Photos.loadCar(this@SetupActivity) else null
        carPreview = this
    }

    private fun stepCarLook() {
        title("Your car's look", "Pick a body style and colour — or use a photo of your real car.")
        val preview = carPreviewView()
        preview.layoutParams = LinearLayout.LayoutParams(-1, Ui.dp(this, 188f))
        content.addView(preview)
        content.addView(Ui.spacer(this, 0f, 8f))

        // Body styles
        val styleRow = Ui.row(this)
        for ((key, label) in CarView.STYLES) {
            val isSel = prefs.carSource == "library" && prefs.bodyStyle == key
            val cell = Ui.col(this).apply {
                gravity = Gravity.CENTER
                background = null
                setPadding(Ui.dp(this@SetupActivity, 6f), Ui.dp(this@SetupActivity, 6f),
                    Ui.dp(this@SetupActivity, 6f), Ui.dp(this@SetupActivity, 6f))
                layoutParams = LinearLayout.LayoutParams(0, Ui.dp(this@SetupActivity, 96f), 1f).apply {
                    marginEnd = Ui.dp(this@SetupActivity, 8f)
                }
                setOnClickListener {
                    prefs.bodyStyle = key
                    prefs.carSource = "library"
                    render()
                }
            }
            val mini = CarView(this).apply {
                bodyStyle = key; carColor = prefs.carColor
                darkBg = theme.dark; accent = this@SetupActivity.accent
                layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
            }
            cell.addView(mini)
            cell.addView(Ui.text(this, label, 12f,
                if (isSel) theme.text else theme.subText, Ui.FONT_MED, Gravity.CENTER))
            cell.addView(Ui.spacer(this, 0f, 5f))
            cell.addView(android.view.View(this).apply {
                layoutParams = LinearLayout.LayoutParams(Ui.dp(this@SetupActivity, 26f), Ui.dp(this@SetupActivity, 3f))
                background = Ui.pill(this@SetupActivity,
                    if (isSel) accent else 0x00000000)
            })
            styleRow.addView(cell)
        }
        content.addView(styleRow)
        content.addView(Ui.spacer(this, 0f, 10f))

        // Colours
        val colorScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; isHorizontalFadingEdgeEnabled = false }
        val colorRow = Ui.row(this)
        for ((color, name) in Themes.CAR_COLORS) {
            val cell = Ui.col(this).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(Ui.dp(this@SetupActivity, 104f), -2).apply {
                    marginEnd = Ui.dp(this@SetupActivity, 6f)
                }
                contentDescription = name
                Ui.pressable(this)
                setOnClickListener {
                    prefs.carColor = color
                    prefs.carSource = "library"
                    render()
                }
            }
            cell.addView(PaintChipView(this, color, prefs.carColor == color, theme.text).apply {
                layoutParams = LinearLayout.LayoutParams(
                    Ui.dp(this@SetupActivity, 46f), Ui.dp(this@SetupActivity, 46f))
            })
            cell.addView(Ui.spacer(this, 0f, 5f))
            cell.addView(Ui.text(this, name, 13f,
                if (prefs.carColor == color) theme.text else theme.subText,
                Ui.FONT_MED, Gravity.CENTER))
            colorRow.addView(cell)
        }
        colorScroll.addView(colorRow)
        content.addView(colorScroll)
        content.addView(Ui.spacer(this, 0f, 10f))

        val photoRow = Ui.row(this)
        photoRow.addView(Ui.primaryButton(this, "Upload my car photo (QR)", accent) {
            startActivity(Intent(this, PhotoUploadActivity::class.java))
        })
        photoRow.addView(Ui.spacer(this, 12f))
        photoRow.addView(Ui.text(this, "Choose from this device", 15f, accent,
            Ui.FONT_MED, Gravity.CENTER).apply {
            setPadding(Ui.dp(this@SetupActivity, 16f), Ui.dp(this@SetupActivity, 14f),
                Ui.dp(this@SetupActivity, 16f), Ui.dp(this@SetupActivity, 14f))
            minHeight = Ui.dp(this@SetupActivity, 52f)
            isClickable = true
            Ui.pressable(this)
            setOnClickListener { pickFile(REQ_PHOTO, "image/*") }
        })
        if (prefs.carSource == "photo") {
            photoRow.addView(Ui.spacer(this, 12f))
            photoRow.addView(Ui.ghostButton(this, "Use drawn car instead", theme) {
                prefs.carSource = "library"; render()
            })
        }
        photoRow.addView(Ui.spacer(this, 12f))
        photoRow.addView(Ui.ghostButton(this, "Make your own car render", theme) {
            startActivity(Intent(this, RenderPromptActivity::class.java))
        })
        photoRow.addView(android.view.View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        })
        photoRow.addView(Ui.text(this, "Your photo stays on this device.",
            13.5f, theme.subText))
        content.addView(photoRow)
    }

    private fun stepLogo() {
        title("Startup logo", "Shown on the welcome screen every time you start the car.")
        val row = Ui.row(this).apply { gravity = Gravity.CENTER_VERTICAL }
        // Balanced mini welcome context: logo + greeting + car composed
        // as on the splash — no giant floating initials in a void.
        val preview = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@SetupActivity, 520f),
                Ui.dp(this@SetupActivity, 404f))
        }
        preview.addView(carPreviewView().apply {
            widthFraction = 0.94f
        }, FrameLayout.LayoutParams(-1, Ui.dp(this@SetupActivity, 250f),
            Gravity.BOTTOM))
        val overlay = Ui.col(this).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            setPadding(0, Ui.dp(this@SetupActivity, 6f), 0, 0)
        }
        logoPreview = LogoView(this).apply {
            style = prefs.logoStyle
            initials = initials()
            accent = this@SetupActivity.accent
            photo = if (prefs.logoStyle == "photo") Photos.loadLogo(this@SetupActivity) else null
            layoutParams = LinearLayout.LayoutParams(
                Ui.dp(this@SetupActivity, 104f), Ui.dp(this@SetupActivity, 104f))
        }
        overlay.addView(logoPreview)
        overlay.addView(Ui.spacer(this, 0f, 10f))
        overlay.addView(Ui.text(this, Greeting.greetingLine(prefs.ownerName),
            21f, theme.text, Ui.FONT_LIGHT, Gravity.CENTER))
        overlay.addView(Ui.text(this, prefs.carName.ifBlank { "Your car" }.uppercase(),
            11f, accent, Ui.FONT_MED, Gravity.CENTER, letterSpacing = 0.20f))
        preview.addView(overlay, FrameLayout.LayoutParams(-1, -2))
        row.addView(preview)
        row.addView(Ui.spacer(this, 30f))
        val options = Ui.col(this).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        // Uniform tiles: two rows (4 + 3), identical size/logo/label
        // geometry for every emblem (v1.3.4 jury).
        val grid = Ui.col(this)
        LogoView.STYLES.chunked(4).forEach { chunk ->
            val gridRow = Ui.row(this)
            for ((key, label) in chunk) {
                val isSel = prefs.logoStyle == key
                val cell = Ui.col(this).apply {
                    gravity = Gravity.CENTER
                    background = null
                    setPadding(Ui.dp(this@SetupActivity, 4f), Ui.dp(this@SetupActivity, 10f),
                        Ui.dp(this@SetupActivity, 4f), Ui.dp(this@SetupActivity, 8f))
                    layoutParams = LinearLayout.LayoutParams(
                        0, Ui.dp(this@SetupActivity, 118f), 1f).apply {
                        marginEnd = Ui.dp(this@SetupActivity, 10f)
                        bottomMargin = Ui.dp(this@SetupActivity, 10f)
                    }
                    setOnClickListener {
                        prefs.logoStyle = key
                        if (key == "photo" && Photos.loadLogo(this@SetupActivity) == null) {
                            pickFile(REQ_LOGO, "image/*")
                        }
                        render()
                    }
                }
                val mini = LogoView(this).apply {
                    style = key; initials = initials(); accent = this@SetupActivity.accent
                    photo = if (key == "photo") Photos.loadLogo(this@SetupActivity) else null
                    layoutParams = LinearLayout.LayoutParams(
                        Ui.dp(this@SetupActivity, 64f), Ui.dp(this@SetupActivity, 64f))
                }
                cell.addView(mini)
                cell.addView(Ui.spacer(this, 0f, 6f))
                cell.addView(Ui.text(this, label, 12.5f,
                    if (isSel) theme.text else theme.subText,
                    Ui.FONT_MED, Gravity.CENTER))
                cell.addView(Ui.spacer(this, 0f, 6f))
                cell.addView(android.view.View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(Ui.dp(this@SetupActivity, 28f), Ui.dp(this@SetupActivity, 3f))
                    background = Ui.pill(this@SetupActivity,
                        if (isSel) accent else 0x00000000)
                })
                gridRow.addView(cell)
            }
            // Pad short row so tiles stay the same width as row one.
            repeat(4 - chunk.size) {
                gridRow.addView(android.view.View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 1, 1f).apply {
                        marginEnd = Ui.dp(this@SetupActivity, 10f)
                    }
                })
            }
            grid.addView(gridRow)
        }
        options.addView(grid)
        options.addView(Ui.spacer(this, 0f, 18f))
        options.addView(Ui.ghostButton(this, "Upload my own logo image", theme) {
            pickFile(REQ_LOGO, "image/*")
        })
        options.addView(Ui.spacer(this, 0f, 14f))
        options.addView(Ui.text(this,
            "Your logo appears above your name on the welcome screen.",
            14.5f, theme.subText))
        row.addView(options)
        content.addView(row)
    }

    private fun stepGreeting() {
        title("Welcome greeting", "Every start: your logo, your name, your car — with voice.")
        // Live greeting preview: your car, logo and name composed as
        // they will appear on start.
        val previewCard = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, Ui.dp(this@SetupActivity, 168f))
        }
        // Car shifted right and shrunk; greeting text sits clear of
        // the nose/wheel on the left, like the splash composition.
        previewCard.addView(carPreviewView().apply {
            widthFraction = 0.66f; offsetXFraction = 0.17f
        }, FrameLayout.LayoutParams(-1, -1))
        val overlay = Ui.col(this).apply {
            gravity = Gravity.BOTTOM
            layoutParams = FrameLayout.LayoutParams(
                Ui.dp(this@SetupActivity, 470f), -1)
            setPadding(Ui.dp(this@SetupActivity, 8f), 0, 0,
                Ui.dp(this@SetupActivity, 22f))
        }
        overlay.addView(LogoView(this).apply {
            style = prefs.logoStyle; initials = initials(); accent = this@SetupActivity.accent
            photo = if (prefs.logoStyle == "photo") Photos.loadLogo(this@SetupActivity) else null
            layoutParams = LinearLayout.LayoutParams(
                Ui.dp(this@SetupActivity, 54f), Ui.dp(this@SetupActivity, 54f))
        })
        overlay.addView(Ui.spacer(this, 0f, 8f))
        overlay.addView(Ui.text(this, Greeting.greetingLine(prefs.ownerName),
            34f, theme.text, Ui.FONT_LIGHT))
        overlay.addView(Ui.text(this, prefs.carName.ifBlank { "Your car" }.uppercase(),
            12.5f, accent, Ui.FONT_MED, letterSpacing = 0.20f))
        previewCard.addView(overlay)
        content.addView(previewCard)
        content.addView(Ui.spacer(this, 0f, 10f))
        // One connected panel: toggles + sound + preview (v1.3.6).
        val greetPanel = Ui.col(this).apply {
            background = Ui.glass(this@SetupActivity, theme, 20f)
            setPadding(Ui.dp(this@SetupActivity, 20f), Ui.dp(this@SetupActivity, 4f),
                Ui.dp(this@SetupActivity, 20f), Ui.dp(this@SetupActivity, 14f))
        }
        greetPanel.addView(toggleRow("Welcome screen on start", prefs.greetingEnabled,
            "Your logo, name and car greet you every time the screen wakes.") {
            prefs.greetingEnabled = it; render()
        })
        greetPanel.addView(toggleRow("Voice greeting (speaks your name)", prefs.voiceGreeting,
            "A short spoken welcome, using your car's speakers.") {
            prefs.voiceGreeting = it; render()
        })
        greetPanel.addView(Ui.spacer(this, 0f, 8f))

        val soundRow = Ui.row(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val soundLabel = prefs.welcomeSoundName
        soundRow.addView(Ui.ghostButton(this,
            if (soundLabel != null) "Welcome sound: $soundLabel" else "Set custom welcome sound", theme) {
            pickFile(REQ_SOUND, "audio/*")
        })
        if (soundLabel != null) {
            soundRow.addView(Ui.spacer(this, 12f))
            soundRow.addView(Ui.ghostButton(this, "Remove sound", theme) {
                prefs.welcomeSoundUri = null; prefs.welcomeSoundName = null; render()
            })
        }
        soundRow.addView(Ui.spacer(this, 12f))
        soundRow.addView(Ui.primaryButton(this, "Preview greeting", accent) {
            val g = Greeter(this)
            if (prefs.welcomeSoundUri != null) g.playCustomSound(prefs.welcomeSoundUri)
            else if (prefs.voiceGreeting) g.speak(Greeting.spokenLine(prefs.ownerName, prefs.carName))
            toast(Greeting.greetingLine(prefs.ownerName))
        })
        greetPanel.addView(soundRow)
        content.addView(greetPanel)
    }

    fun toggleRow(label: String, value: Boolean, desc: String? = null,
                  onChange: (Boolean) -> Unit): LinearLayout {
        // Hairline row on the background — no card stack (v1.3.3).
        val wrap = Ui.col(this)
        val row = Ui.row(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@SetupActivity, 2f), Ui.dp(this@SetupActivity, 10f),
                Ui.dp(this@SetupActivity, 2f), Ui.dp(this@SetupActivity, 10f))
        }
        val texts = Ui.col(this).apply {
            // Label takes the width, toggle right-aligns (jury).
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        texts.addView(Ui.text(this, label, 17f, theme.text, Ui.FONT_MED))
        if (desc != null) {
            texts.addView(Ui.spacer(this, 0f, 3f))
            texts.addView(Ui.text(this, desc, 14f, theme.subText))
        }
        row.addView(texts)
        row.addView(Ui.spacer(this, 28f))
        row.addView(Ui.switchView(this, theme, accent, value) { onChange(it) })
        wrap.addView(row)
        wrap.addView(hairline())
        return wrap
    }

    private fun hairline(): android.view.View = android.view.View(this).apply {
        layoutParams = LinearLayout.LayoutParams(-1, 1)
        setBackgroundColor(Themes.withAlpha(theme.text, 26))
    }

    private fun stepPermissions() {
        title("Almost done", "Allow these so everything works on your car screen. All optional, all on-device.")
        // Hero rhythm (v1.3.8): logo + readiness line + hairline,
        // so the list reads as a composed final step, not a void.
        val hero = Ui.row(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@SetupActivity, 4f), Ui.dp(this@SetupActivity, 2f),
                Ui.dp(this@SetupActivity, 4f), Ui.dp(this@SetupActivity, 10f))
        }
        hero.addView(LogoView(this).apply {
            style = prefs.logoStyle; initials = initials()
            accent = this@SetupActivity.accent
            photo = if (prefs.logoStyle == "photo") Photos.loadLogo(this@SetupActivity) else null
            layoutParams = LinearLayout.LayoutParams(
                Ui.dp(this@SetupActivity, 58f), Ui.dp(this@SetupActivity, 58f))
        })
        hero.addView(Ui.spacer(this, 16f))
        val heroTexts = Ui.col(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        heroTexts.addView(Ui.text(this, Greeting.greetingLine(prefs.ownerName),
            24f, theme.text, Ui.FONT_LIGHT))
        heroTexts.addView(Ui.text(this,
            prefs.carName.ifBlank { "Your car" } + "  ·  ready when you are",
            14f, theme.subText))
        hero.addView(heroTexts)
        content.addView(hero)
        content.addView(hairline())
        content.addView(permissionRow(
            "Bluetooth (OBD cluster)",
            "Connects to your ELM327 adapter for speed, RPM and engine data.",
            hasBluetoothPermission()) { requestBluetooth() })
        content.addView(permissionRow(
            "Location (live map)",
            "Shows your position on the map tile. Never leaves the car.",
            checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION), 31)
        })
        content.addView(permissionRow(
            "Music library",
            "Plays songs stored on this head unit / USB.",
            hasAudioPermission()) { requestAudio() })
        content.addView(permissionRow(
            "Now playing from other apps",
            "Shows and controls Spotify / YouTube Music etc. on the home screen.",
            MediaHub.hasNotificationAccess(this)) {
            MainActivity.openNotificationAccess(this)
        })
        content.addView(permissionRow(
            "Make DriveWelcome the home screen",
            "So the welcome screen appears on every start.",
            isDefaultHome()) { requestHomeRole() })
        content.addView(Ui.spacer(this, 0f, 12f))
        content.addView(Ui.text(this,
            "Everything here is optional and can be changed later in Settings. " +
            "Nothing leaves this device.",
            14.5f, theme.subText))
    }

    private fun permissionRow(title: String, desc: String, granted: Boolean,
                              onAllow: () -> Unit): LinearLayout {
        val wrap = Ui.col(this)
        val row = Ui.row(this).apply {
            setPadding(Ui.dp(this@SetupActivity, 4f), Ui.dp(this@SetupActivity, 8f),
                Ui.dp(this@SetupActivity, 4f), Ui.dp(this@SetupActivity, 8f))
        }
        val iconName = when {
            title.startsWith("Bluetooth") -> "bluetooth"
            title.startsWith("Location") -> "navigate"
            title.startsWith("Music") -> "music"
            title.startsWith("Now playing") -> "play"
            else -> "home"
        }
        if (title.startsWith("Make DriveWelcome")) {
            // Home-screen row carries the app's own logo mark, in style
            row.addView(LogoView(this).apply {
                style = prefs.logoStyle; initials = initials()
                accent = this@SetupActivity.accent
                layoutParams = LinearLayout.LayoutParams(
                    Ui.dp(this@SetupActivity, 34f), Ui.dp(this@SetupActivity, 34f))
            })
        } else {
            row.addView(IconView(this).apply {
                icon = iconName; tint = theme.subText
                layoutParams = LinearLayout.LayoutParams(Ui.dp(this@SetupActivity, 30f), Ui.dp(this@SetupActivity, 30f))
            })
        }
        row.addView(Ui.spacer(this, 16f))
        val texts = Ui.col(this).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        texts.addView(Ui.text(this, title, 17f, theme.text, Ui.FONT_MED))
        texts.addView(Ui.text(this, desc, 14f, theme.subText))
        row.addView(texts)
        if (granted) {
            row.addView(IconView(this).apply {
                icon = "check"; tint = accent
                layoutParams = LinearLayout.LayoutParams(
                    Ui.dp(this@SetupActivity, 22f), Ui.dp(this@SetupActivity, 22f))
            })
            row.addView(Ui.spacer(this, 6f))
            row.addView(Ui.text(this, "Allowed", 14.5f, accent, Ui.FONT_BOLD))
        } else {
            // Quiet outline Allow — five heavy filled buttons read
            // as pressure, not choice (v1.3.6 jury).
            // Quieter permissions (v1.3.7): plain accent text action,
            // no pill pressure.
            row.addView(Ui.text(this, "Allow", 15f, accent, Ui.FONT_MED,
                Gravity.CENTER).apply {
                minHeight = Ui.dp(this@SetupActivity, 48f)
                minWidth = Ui.dp(this@SetupActivity, 88f)
                setPadding(Ui.dp(this@SetupActivity, 16f), Ui.dp(this@SetupActivity, 13f),
                    Ui.dp(this@SetupActivity, 16f), Ui.dp(this@SetupActivity, 13f))
                isClickable = true
                Ui.pressable(this)
                setOnClickListener { onAllow() }
            })
        }
        wrap.addView(row)
        wrap.addView(hairline())
        return wrap
    }

    private fun hasBluetoothPermission(): Boolean =
        Build.VERSION.SDK_INT < 31 ||
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    private fun requestBluetooth() {
        if (Build.VERSION.SDK_INT >= 31) {
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN), 32)
        }
    }

    private fun hasAudioPermission(): Boolean {
        val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
            else Manifest.permission.READ_EXTERNAL_STORAGE
        return checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestAudio() {
        val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
            else Manifest.permission.READ_EXTERNAL_STORAGE
        requestPermissions(arrayOf(perm), 33)
    }

    private fun isDefaultHome(): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val resolve = packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
            resolve?.activityInfo?.packageName == packageName
        } catch (_: Exception) { false }
    }

    private fun requestHomeRole() {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                val rm = getSystemService(RoleManager::class.java)
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                    @Suppress("DEPRECATION")
                    startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), 34)
                    return
                }
            }
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        } catch (_: Exception) {
            try { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) } catch (_: Exception) {}
        }
    }

    // ---- Saving / files ----

    private fun saveStep() {
        if (step == 0) {
            nameInput?.text?.toString()?.let { prefs.ownerName = it }
            carInput?.text?.toString()?.let {
                prefs.carName = it
                if (prefs.carMake.isBlank()) prefs.carMake = Brands.detectMake(it)
                prefs.carModel = Brands.modelOf(it, prefs.carMake)
            }
        }
    }

    private fun finishSetup() {
        saveStep()
        prefs.setupDone = true
        toast("Welcome to DriveWelcome")
        finish()
        // Show the greeting once so the user sees the result immediately
        startActivity(Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(Greeting.EXTRA_GREET, true)
        })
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

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>,
                                            grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        render()
    }

    override fun onResume() {
        super.onResume()
        // Returning from QR upload / notification settings: refresh step
        if (::content.isInitialized) render()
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
