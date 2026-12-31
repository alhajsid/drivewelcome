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
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        }
        content = Ui.col(this)
        scroll.addView(content)
        outer.addView(scroll)

        val nav = Ui.row(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val backBtn = Ui.ghostButton(this, "Back", theme) {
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
        content.addView(Ui.text(this, s, 30f, theme.text, Ui.FONT_LIGHT))
        content.addView(Ui.spacer(this, 0f, 4f))
        content.addView(Ui.text(this, sub, 15f, theme.subText))
        content.addView(Ui.spacer(this, 0f, 18f))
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

    private fun chipRow(items: List<String>, selected: String?, onPick: (String) -> Unit): HorizontalScrollView {
        val row = Ui.row(this)
        for (item in items) {
            val isSel = item == selected
            val chip = Ui.text(this, item, 14f,
                if (isSel) 0xFF06121A.toInt() else theme.text,
                Ui.FONT_MED, Gravity.CENTER).apply {
                background = Ui.pill(this@SetupActivity,
                    if (isSel) accent else theme.card, theme.cardStroke)
                setPadding(Ui.dp(this@SetupActivity, 16f), Ui.dp(this@SetupActivity, 9f),
                    Ui.dp(this@SetupActivity, 16f), Ui.dp(this@SetupActivity, 9f))
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply {
                    marginEnd = Ui.dp(this@SetupActivity, 8f)
                }
                setOnClickListener { onPick(item) }
            }
            row.addView(chip)
        }
        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
    }

    // ---- Steps ----

    private fun stepIdentity() {
        title("You and your car", "Your car will greet you by name on every start.")
        content.addView(Ui.text(this, "YOUR NAME", 12f, accent, Ui.FONT_BOLD, letterSpacing = 0.14f))
        content.addView(Ui.spacer(this, 0f, 6f))
        nameInput = input("e.g. Alhaj", prefs.ownerName)
        content.addView(nameInput)
        content.addView(Ui.spacer(this, 0f, 18f))
        content.addView(Ui.text(this, "YOUR CAR", 12f, accent, Ui.FONT_BOLD, letterSpacing = 0.14f))
        content.addView(Ui.spacer(this, 0f, 6f))
        carInput = input("Make, model, variant — e.g. Nissan Micra XV", prefs.carName)
        content.addView(carInput)
        content.addView(Ui.spacer(this, 0f, 12f))
        content.addView(chipRow(CAR_PRESETS, prefs.carName) { picked ->
            carInput?.setText(picked)
            prefs.carName = picked
            render()
        })
        content.addView(Ui.spacer(this, 0f, 16f))
        val preview = carPreviewView()
        preview.layoutParams = LinearLayout.LayoutParams(-1, Ui.dp(this, 190f))
        content.addView(preview)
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
        preview.layoutParams = LinearLayout.LayoutParams(-1, Ui.dp(this, 220f))
        content.addView(preview)
        content.addView(Ui.spacer(this, 0f, 8f))

        // Body styles
        val styleRow = Ui.row(this)
        for ((key, label) in CarView.STYLES) {
            val isSel = prefs.carSource == "library" && prefs.bodyStyle == key
            val cell = Ui.col(this).apply {
                gravity = Gravity.CENTER
                background = if (isSel) Ui.pill(this@SetupActivity, Themes.withAlpha(accent, 46), accent)
                    else Ui.glass(this@SetupActivity, theme, 14f)
                setPadding(Ui.dp(this@SetupActivity, 6f), Ui.dp(this@SetupActivity, 6f),
                    Ui.dp(this@SetupActivity, 6f), Ui.dp(this@SetupActivity, 6f))
                layoutParams = LinearLayout.LayoutParams(0, Ui.dp(this@SetupActivity, 84f), 1f).apply {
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
            cell.addView(Ui.text(this, label, 11f, theme.subText, Ui.FONT_MED, Gravity.CENTER))
            styleRow.addView(cell)
        }
        content.addView(styleRow)
        content.addView(Ui.spacer(this, 0f, 14f))

        // Colours
        val colorScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val colorRow = Ui.row(this)
        for ((color, name) in Themes.CAR_COLORS) {
            val swatch = android.view.View(this).apply {
                layoutParams = LinearLayout.LayoutParams(Ui.dp(this@SetupActivity, 46f), Ui.dp(this@SetupActivity, 46f)).apply {
                    marginEnd = Ui.dp(this@SetupActivity, 10f)
                }
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(color)
                    setStroke(Ui.dp(this@SetupActivity, if (prefs.carColor == color) 3f else 1f),
                        if (prefs.carColor == color) accent else theme.cardStroke)
                }
                contentDescription = name
                setOnClickListener {
                    prefs.carColor = color
                    prefs.carSource = "library"
                    render()
                }
            }
            colorRow.addView(swatch)
        }
        colorScroll.addView(colorRow)
        content.addView(colorScroll)
        content.addView(Ui.spacer(this, 0f, 16f))

        val photoRow = Ui.row(this)
        photoRow.addView(Ui.primaryButton(this, "Upload my car photo (QR)", accent) {
            startActivity(Intent(this, PhotoUploadActivity::class.java))
        })
        photoRow.addView(Ui.spacer(this, 12f))
        photoRow.addView(Ui.ghostButton(this, "Choose from this device", theme) {
            pickFile(REQ_PHOTO, "image/*")
        })
        if (prefs.carSource == "photo") {
            photoRow.addView(Ui.spacer(this, 12f))
            photoRow.addView(Ui.ghostButton(this, "Use drawn car instead", theme) {
                prefs.carSource = "library"; render()
            })
        }
        content.addView(photoRow)
    }

    private fun stepLogo() {
        title("Startup logo", "Shown on the welcome screen every time you start the car.")
        val row = Ui.row(this).apply { gravity = Gravity.CENTER_VERTICAL }
        logoPreview = LogoView(this).apply {
            style = prefs.logoStyle
            initials = initials()
            accent = this@SetupActivity.accent
            photo = if (prefs.logoStyle == "photo") Photos.loadLogo(this@SetupActivity) else null
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@SetupActivity, 170f), Ui.dp(this@SetupActivity, 170f))
        }
        row.addView(logoPreview)
        row.addView(Ui.spacer(this, 24f))
        val options = Ui.col(this).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        val grid = Ui.row(this)
        for ((key, label) in LogoView.STYLES) {
            val isSel = prefs.logoStyle == key
            val cell = Ui.col(this).apply {
                gravity = Gravity.CENTER
                background = if (isSel) Ui.pill(this@SetupActivity, Themes.withAlpha(accent, 46), accent)
                    else Ui.glass(this@SetupActivity, theme, 14f)
                setPadding(Ui.dp(this@SetupActivity, 4f), Ui.dp(this@SetupActivity, 8f),
                    Ui.dp(this@SetupActivity, 4f), Ui.dp(this@SetupActivity, 8f))
                layoutParams = LinearLayout.LayoutParams(0, Ui.dp(this@SetupActivity, 96f), 1f).apply {
                    marginEnd = Ui.dp(this@SetupActivity, 8f)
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
                layoutParams = LinearLayout.LayoutParams(Ui.dp(this@SetupActivity, 52f), Ui.dp(this@SetupActivity, 52f))
            }
            cell.addView(mini)
            cell.addView(Ui.text(this, label, 11f, theme.subText, Ui.FONT_MED, Gravity.CENTER))
            grid.addView(cell)
        }
        options.addView(grid)
        options.addView(Ui.spacer(this, 0f, 14f))
        options.addView(Ui.ghostButton(this, "Upload my own logo image", theme) {
            pickFile(REQ_LOGO, "image/*")
        })
        row.addView(options)
        content.addView(row)
    }

    private fun stepGreeting() {
        title("Welcome greeting", "Every start: your logo, your name, your car — with voice.")
        val previewCard = card()
        val previewRow = Ui.row(this)
        val logo = LogoView(this).apply {
            style = prefs.logoStyle; initials = initials(); accent = this@SetupActivity.accent
            photo = if (prefs.logoStyle == "photo") Photos.loadLogo(this@SetupActivity) else null
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@SetupActivity, 64f), Ui.dp(this@SetupActivity, 64f))
        }
        previewRow.addView(logo)
        previewRow.addView(Ui.spacer(this, 16f))
        val texts = Ui.col(this)
        texts.addView(Ui.text(this, Greeting.greetingLine(prefs.ownerName), 24f, theme.text, Ui.FONT_LIGHT))
        texts.addView(Ui.text(this, prefs.carName.ifBlank { "Your car" }, 13f, accent,
            Ui.FONT_MED, letterSpacing = 0.16f))
        previewRow.addView(texts)
        previewCard.addView(previewRow)
        content.addView(previewCard)
        content.addView(Ui.spacer(this, 0f, 16f))

        content.addView(toggleRow("Welcome screen on start", prefs.greetingEnabled) {
            prefs.greetingEnabled = it; render()
        })
        content.addView(toggleRow("Voice greeting (speaks your name)", prefs.voiceGreeting) {
            prefs.voiceGreeting = it; render()
        })
        content.addView(Ui.spacer(this, 0f, 10f))

        val soundRow = Ui.row(this)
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
        content.addView(soundRow)
        content.addView(Ui.spacer(this, 0f, 14f))
        content.addView(Ui.primaryButton(this, "Preview greeting", accent) {
            val g = Greeter(this)
            if (prefs.welcomeSoundUri != null) g.playCustomSound(prefs.welcomeSoundUri)
            else if (prefs.voiceGreeting) g.speak(Greeting.spokenLine(prefs.ownerName, prefs.carName))
            toast(Greeting.greetingLine(prefs.ownerName))
        })
    }

    fun toggleRow(label: String, value: Boolean, onChange: (Boolean) -> Unit): LinearLayout {
        val row = Ui.row(this).apply {
            background = Ui.glass(this@SetupActivity, theme, 14f)
            setPadding(Ui.dp(this@SetupActivity, 18f), Ui.dp(this@SetupActivity, 12f),
                Ui.dp(this@SetupActivity, 18f), Ui.dp(this@SetupActivity, 12f))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = Ui.dp(this@SetupActivity, 10f)
            }
        }
        row.addView(Ui.text(this, label, 16f, theme.text, Ui.FONT_MED).apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        val toggle = Ui.text(this, if (value) "ON" else "OFF", 13f,
            if (value) 0xFF06121A.toInt() else theme.subText, Ui.FONT_BOLD, Gravity.CENTER).apply {
            background = Ui.pill(this@SetupActivity, if (value) accent else theme.card, theme.cardStroke)
            setPadding(Ui.dp(this@SetupActivity, 18f), Ui.dp(this@SetupActivity, 8f),
                Ui.dp(this@SetupActivity, 18f), Ui.dp(this@SetupActivity, 8f))
            setOnClickListener { onChange(!value) }
        }
        row.addView(toggle)
        return row
    }

    private fun stepPermissions() {
        title("Almost done", "Allow these so everything works on your car screen. All optional, all on-device.")
        content.addView(permissionRow(
            "Bluetooth (OBD gauges)",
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
    }

    private fun permissionRow(title: String, desc: String, granted: Boolean,
                              onAllow: () -> Unit): LinearLayout {
        val row = Ui.row(this).apply {
            background = Ui.glass(this@SetupActivity, theme, 14f)
            setPadding(Ui.dp(this@SetupActivity, 18f), Ui.dp(this@SetupActivity, 12f),
                Ui.dp(this@SetupActivity, 18f), Ui.dp(this@SetupActivity, 12f))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = Ui.dp(this@SetupActivity, 10f)
            }
        }
        val texts = Ui.col(this).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        texts.addView(Ui.text(this, title, 16f, theme.text, Ui.FONT_MED))
        texts.addView(Ui.text(this, desc, 13f, theme.subText))
        row.addView(texts)
        if (granted) {
            row.addView(Ui.text(this, "✓ Allowed", 14f, accent, Ui.FONT_BOLD))
        } else {
            row.addView(Ui.primaryButton(this, "Allow", accent, onAllow))
        }
        return row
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
            carInput?.text?.toString()?.let { prefs.carName = it }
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
