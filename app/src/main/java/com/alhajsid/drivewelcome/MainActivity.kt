package com.alhajsid.drivewelcome

import android.Manifest
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.alhajsid.drivewelcome.obd.ObdData
import com.alhajsid.drivewelcome.obd.ObdEngine
import com.alhajsid.drivewelcome.obd.ObdState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Home screen. Three whole-layout themes (aurora / sport / studio),
 * greeting splash overlay, live clock, map tile, media card, OBD stats,
 * dock with apps / navigation / Android Auto / CarPlay / gauges / music.
 */
class MainActivity : BaseActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private var clockText: TextView? = null
    private var dateText: TextView? = null
    private var mediaTitle: TextView? = null
    private var mediaArtist: TextView? = null
    private var mediaArt: ImageView? = null
    private var playButton: TextView? = null
    private var obdStats: TextView? = null
    private var mapView: MapView? = null
    private var speedGauge: GaugeView? = null
    private var rpmGauge: GaugeView? = null
    private var greetingOverlay: View? = null
    private var greeter: Greeter? = null
    private var builtThemeKey: String? = null
    private var builtScale: Int = -1
    private var lastPausedMs: Long = 0L
    private var firstResume = true

    private val tick = object : Runnable {
        override fun run() {
            updateClock()
            handler.postDelayed(this, 1000)
        }
    }

    private val obdListener: (ObdData) -> Unit = { data -> updateObd(data) }
    private val mediaListener: () -> Unit = { updateMedia() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MediaHub.init(this)
        if (!prefs.setupDone) {
            startActivity(Intent(this, SetupActivity::class.java))
        }
        buildHome()
        handleGreetingIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleGreetingIntent(intent)
    }

    private fun handleGreetingIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(Greeting.EXTRA_GREET, false) == true) {
            intent.removeExtra(Greeting.EXTRA_GREET)
            handler.postDelayed({ showGreeting(playSound = true) }, 350)
        }
    }

    override fun onResume() {
        super.onResume()
        // Rebuild if theme/scale changed in settings
        if (builtThemeKey != prefs.themeVariant || builtScale != prefs.uiScalePercent) {
            recreate()
            return
        }
        buildHome() // refresh name/car/photo/media after returning
        handler.post(tick)
        ObdEngine.addListener(obdListener)
        ObdEngine.resume(this)
        MediaHub.addListener(mediaListener)
        MediaHub.refresh()
        updateMedia()
        mapView?.startLocation()

        // Cold-start / long-away greeting (debounced inside Greeting logic)
        val now = System.currentTimeMillis()
        if (!firstResume && lastPausedMs > 0 && now - lastPausedMs > 10 * 60_000L) {
            if (Greeting.shouldGreet(now, prefs.lastGreetingMs, lastPausedMs,
                    force = true, enabled = prefs.greetingEnabled, setupDone = prefs.setupDone)) {
                prefs.lastGreetingMs = now
                handler.postDelayed({ showGreeting(playSound = true) }, 400)
            }
        }
        firstResume = false
    }

    override fun onPause() {
        super.onPause()
        lastPausedMs = System.currentTimeMillis()
        handler.removeCallbacks(tick)
        ObdEngine.removeListener(obdListener)
        ObdEngine.pause() // polling pauses off home
        MediaHub.removeListener(mediaListener)
        mapView?.stopLocation()
    }

    override fun onDestroy() {
        greeter?.release()
        super.onDestroy()
    }

    @Deprecated("deprecated")
    override fun onBackPressed() {
        // Launcher: back does nothing on home (dismiss greeting if shown)
        if (greetingOverlay != null) dismissGreeting()
    }

    // ---------------- Home construction ----------------

    private fun buildHome() {
        greetingOverlay = null
        builtThemeKey = prefs.themeVariant
        builtScale = prefs.uiScalePercent
        val root = rootLayout()
        when (theme.key) {
            "sport" -> buildSport(root)
            "studio" -> buildStudio(root)
            else -> buildAurora(root)
        }
        // Settings corner icon (aurora only; sport/studio have it in the dock)
        if (theme.key == "aurora") {
            val settings = Ui.text(this, "⚙", 22f, theme.text, Ui.FONT, Gravity.CENTER).apply {
                background = Ui.pill(this@MainActivity, theme.card, theme.cardStroke)
                contentDescription = "Settings"
                setOnClickListener {
                    startActivity(Intent(this@MainActivity, SettingsActivity::class.java))
                }
            }
            val lp = FrameLayout.LayoutParams(Ui.dp(this, 48f), Ui.dp(this, 48f)).apply {
                gravity = Gravity.TOP or Gravity.END
                topMargin = Ui.dp(this@MainActivity, 14f)
                marginEnd = Ui.dp(this@MainActivity, 14f)
            }
            root.addView(settings, lp)
        }
        setContentView(root)
        updateClock()
        updateObd(ObdEngine.data)
    }

    private fun carView(): CarView = CarView(this).apply {
        bodyStyle = prefs.bodyStyle
        carColor = prefs.carColor
        darkBg = theme.dark
        accent = this@MainActivity.accent
        photo = if (prefs.carSource == "photo") Photos.loadCar(this@MainActivity) else null
        contentDescription = prefs.carName.ifBlank { "Your car" }
    }

    private fun welcomeBlock(alignStart: Boolean = true): LinearLayout {
        val col = Ui.col(this)
        val gravity = if (alignStart) Gravity.START else Gravity.CENTER
        val name = prefs.ownerName
        col.addView(Ui.text(this,
            if (name.isBlank()) "Welcome" else "Welcome back,",
            15f, accent, Ui.FONT_MED, gravity, letterSpacing = 0.14f))
        if (name.isNotBlank()) {
            col.addView(Ui.text(this, name, 40f, theme.text, Ui.FONT_LIGHT, gravity))
        }
        val car = prefs.carName
        if (car.isNotBlank()) {
            col.addView(Ui.text(this, car.uppercase(), 13f, theme.subText,
                Ui.FONT_MED, gravity, letterSpacing = 0.18f))
        }
        return col
    }

    private fun clockBlock(big: Boolean = true): LinearLayout {
        val col = Ui.col(this)
        clockText = Ui.text(this, "--:--", if (big) 44f else 30f, theme.text, Ui.FONT_LIGHT)
        dateText = Ui.text(this, "", 14f, theme.subText, Ui.FONT_MED)
        col.addView(clockText)
        col.addView(dateText)
        return col
    }

    private fun mediaCard(): LinearLayout {
        val card = Ui.row(this).apply {
            background = Ui.glass(this@MainActivity, theme)
            setPadding(Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 12f),
                Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 12f))
        }
        mediaArt = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 56f), Ui.dp(this@MainActivity, 56f))
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = Ui.glass(this@MainActivity, theme, 12f)
            clipToOutline = true
            setImageResource(R.mipmap.ic_launcher)
        }
        card.addView(mediaArt)
        card.addView(Ui.spacer(this, 12f))
        val texts = Ui.col(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        mediaTitle = Ui.text(this, "Nothing playing", 16f, theme.text, Ui.FONT_MED).apply {
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
        }
        mediaArtist = Ui.text(this, "Tap to open music", 13f, theme.subText).apply {
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
        }
        texts.addView(mediaTitle)
        texts.addView(mediaArtist)
        card.addView(texts)
        card.addView(mediaButton("⏮", "Previous") { MediaHub.previous() })
        playButton = mediaButton("▶", "Play or pause") { MediaHub.playPause() }
        card.addView(playButton)
        card.addView(mediaButton("⏭", "Next") { MediaHub.next() })
        card.setOnClickListener { startActivity(Intent(this, MusicActivity::class.java)) }
        return card
    }

    private fun mediaButton(glyph: String, desc: String, onClick: () -> Unit): TextView =
        Ui.text(this, glyph, 20f, theme.text, Ui.FONT, Gravity.CENTER).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 48f), Ui.dp(this@MainActivity, 48f))
            contentDescription = desc
            setOnClickListener { onClick() }
        }

    private fun mapCard(): FrameLayout {
        val frame = FrameLayout(this).apply {
            background = Ui.glass(this@MainActivity, theme)
            clipToOutline = true
        }
        mapView = MapView(this).apply {
            theme = this@MainActivity.theme
            accent = this@MainActivity.accent
            zoom = 15
        }
        frame.addView(mapView, FrameLayout.LayoutParams(-1, -1))
        val label = Ui.text(this, "  NAVIGATE  ", 11f, 0xFF06121A.toInt(), Ui.FONT_BOLD,
            Gravity.CENTER, letterSpacing = 0.12f).apply {
            background = Ui.pill(this@MainActivity, accent)
            setPadding(Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 5f),
                Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 5f))
        }
        frame.addView(label, FrameLayout.LayoutParams(-2, -2).apply {
            gravity = Gravity.BOTTOM or Gravity.START
            leftMargin = Ui.dp(this@MainActivity, 10f)
            bottomMargin = Ui.dp(this@MainActivity, 10f)
        })
        frame.setOnClickListener { openNavigation() }
        frame.contentDescription = "Map. Tap for navigation"
        return frame
    }

    private fun obdStrip(): LinearLayout {
        val card = Ui.row(this).apply {
            background = Ui.glass(this@MainActivity, theme)
            setPadding(Ui.dp(this@MainActivity, 16f), Ui.dp(this@MainActivity, 10f),
                Ui.dp(this@MainActivity, 16f), Ui.dp(this@MainActivity, 10f))
            gravity = Gravity.CENTER_VERTICAL
        }
        val dot = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 9f), Ui.dp(this@MainActivity, 9f))
            background = Ui.pill(this@MainActivity, accent)
        }
        card.addView(dot)
        card.addView(Ui.spacer(this, 10f))
        obdStats = Ui.text(this, "OBD not connected — tap to set up", 14f, theme.subText, Ui.FONT_MED)
        card.addView(obdStats)
        card.setOnClickListener {
            if (ObdEngine.data.state == ObdState.LIVE || ObdEngine.data.state == ObdState.DEMO) {
                startActivity(Intent(this, GaugesActivity::class.java))
            } else {
                startActivity(Intent(this, ObdSetupActivity::class.java))
            }
        }
        return card
    }

    private fun dockButton(glyph: String, label: String, onClick: () -> Unit): LinearLayout {
        val col = Ui.col(this).apply {
            gravity = Gravity.CENTER
            background = Ui.glass(this@MainActivity, theme, 16f)
            setPadding(Ui.dp(this@MainActivity, 6f), Ui.dp(this@MainActivity, 8f),
                Ui.dp(this@MainActivity, 6f), Ui.dp(this@MainActivity, 6f))
            isClickable = true
            contentDescription = label
            setOnClickListener { onClick() }
        }
        col.addView(Ui.text(this, glyph, 22f, theme.text, Ui.FONT, Gravity.CENTER))
        col.addView(Ui.text(this, label, 10f, theme.subText, Ui.FONT_MED, Gravity.CENTER))
        return col
    }

    private fun dockRow(): LinearLayout {
        val row = Ui.row(this).apply { gravity = Gravity.CENTER }
        val items: List<Triple<String, String, () -> Unit>> = listOf(
            Triple("▦", "Apps") { startActivity(Intent(this, DrawerActivity::class.java)) },
            Triple("➤", "Navigate") { openNavigation() },
            Triple("◉", "Gauges") { startActivity(Intent(this, GaugesActivity::class.java)) },
            Triple("♫", "Music") { startActivity(Intent(this, MusicActivity::class.java)) },
            Triple("AA", "Auto") { openProjection(carplay = false) },
            Triple("CP", "CarPlay") { openProjection(carplay = true) },
        )
        for ((glyph, label, action) in items) {
            val btn = dockButton(glyph, label, action)
            btn.layoutParams = LinearLayout.LayoutParams(0, Ui.dp(this, 68f), 1f).apply {
                marginStart = Ui.dp(this@MainActivity, 5f)
                marginEnd = Ui.dp(this@MainActivity, 5f)
            }
            row.addView(btn)
        }
        return row
    }

    private fun dockColumn(): LinearLayout {
        val col = Ui.col(this).apply { gravity = Gravity.CENTER }
        val items: List<Triple<String, String, () -> Unit>> = listOf(
            Triple("▦", "Apps") { startActivity(Intent(this, DrawerActivity::class.java)) },
            Triple("➤", "Navigate") { openNavigation() },
            Triple("◉", "Gauges") { startActivity(Intent(this, GaugesActivity::class.java)) },
            Triple("♫", "Music") { startActivity(Intent(this, MusicActivity::class.java)) },
            Triple("AA", "Auto") { openProjection(carplay = false) },
            Triple("CP", "CarPlay") { openProjection(carplay = true) },
            Triple("⚙", "Settings") { startActivity(Intent(this, SettingsActivity::class.java)) },
        )
        for ((glyph, label, action) in items) {
            val btn = dockButton(glyph, label, action)
            btn.layoutParams = LinearLayout.LayoutParams(Ui.dp(this, 84f), 0, 1f).apply {
                topMargin = Ui.dp(this@MainActivity, 4f)
                bottomMargin = Ui.dp(this@MainActivity, 4f)
            }
            col.addView(btn)
        }
        return col
    }

    // ---- Theme layouts ----

    private fun buildAurora(root: FrameLayout) {
        val outer = Ui.col(this).apply {
            setPadding(Ui.dp(this@MainActivity, 24f), Ui.dp(this@MainActivity, 18f),
                Ui.dp(this@MainActivity, 24f), Ui.dp(this@MainActivity, 14f))
        }
        val top = Ui.row(this)
        val left = Ui.col(this).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1.1f) }
        left.addView(welcomeBlock())
        left.addView(Ui.spacer(this, 0f, 6f))
        left.addView(clockBlock())
        top.addView(left)
        val map = mapCard()
        map.layoutParams = LinearLayout.LayoutParams(0, Ui.dp(this, 168f), 1f)
        top.addView(map)
        outer.addView(top)

        val car = carView()
        car.layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        outer.addView(car)

        val bottom = Ui.row(this)
        val media = mediaCard()
        media.layoutParams = LinearLayout.LayoutParams(0, -2, 1.25f)
        bottom.addView(media)
        bottom.addView(Ui.spacer(this, 12f))
        val obd = obdStrip()
        obd.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        bottom.addView(obd)
        outer.addView(bottom)
        outer.addView(Ui.spacer(this, 0f, 10f))
        outer.addView(dockRow())
        root.addView(outer, FrameLayout.LayoutParams(-1, -1))
    }

    private fun buildSport(root: FrameLayout) {
        val outer = Ui.row(this).apply {
            setPadding(Ui.dp(this@MainActivity, 20f), Ui.dp(this@MainActivity, 14f),
                Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 14f))
        }
        val main = Ui.col(this).apply { layoutParams = LinearLayout.LayoutParams(0, -1, 1f) }
        // Top strip: welcome + clock
        val strip = Ui.row(this)
        val welcome = welcomeBlock()
        welcome.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        strip.addView(welcome)
        strip.addView(clockBlock(big = false))
        main.addView(strip)

        // Gauges flanking car
        val mid = Ui.row(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
            gravity = Gravity.CENTER_VERTICAL
        }
        speedGauge = GaugeView(this).apply {
            label = "Speed"; unit = if (prefs.useMph) "mph" else "km/h"
            minValue = 0.0; maxValue = if (prefs.useMph) 140.0 else 220.0
            accent = this@MainActivity.accent; theme = this@MainActivity.theme
            layoutParams = LinearLayout.LayoutParams(0, -1, 0.85f)
        }
        mid.addView(speedGauge)
        val car = carView()
        car.layoutParams = LinearLayout.LayoutParams(0, -1, 1.7f)
        mid.addView(car)
        rpmGauge = GaugeView(this).apply {
            label = "Engine"; unit = "rpm x1000"
            minValue = 0.0; maxValue = 8.0; redlineFrom = 6.5
            accent = 0xFFF87171.toInt(); theme = this@MainActivity.theme
            valueFormat = { "%.1f".format(it) }
            layoutParams = LinearLayout.LayoutParams(0, -1, 0.85f)
        }
        mid.addView(rpmGauge)
        main.addView(mid)

        val bottom = Ui.row(this)
        val media = mediaCard()
        media.layoutParams = LinearLayout.LayoutParams(0, -2, 1.3f)
        bottom.addView(media)
        bottom.addView(Ui.spacer(this, 12f))
        val map = mapCard()
        map.layoutParams = LinearLayout.LayoutParams(0, Ui.dp(this, 84f), 1f)
        bottom.addView(map)
        main.addView(bottom)
        outer.addView(main)
        outer.addView(Ui.spacer(this, 10f))
        val dock = dockColumn()
        dock.layoutParams = LinearLayout.LayoutParams(Ui.dp(this, 84f), -1)
        outer.addView(dock)
        root.addView(outer, FrameLayout.LayoutParams(-1, -1))
    }

    private fun buildStudio(root: FrameLayout) {
        val outer = Ui.row(this).apply {
            setPadding(Ui.dp(this@MainActivity, 16f), Ui.dp(this@MainActivity, 16f),
                Ui.dp(this@MainActivity, 24f), Ui.dp(this@MainActivity, 16f))
        }
        val rail = dockColumn()
        rail.layoutParams = LinearLayout.LayoutParams(Ui.dp(this, 88f), -1)
        outer.addView(rail)
        outer.addView(Ui.spacer(this, 16f))

        val main = Ui.col(this).apply { layoutParams = LinearLayout.LayoutParams(0, -1, 1f) }
        val top = Ui.row(this)
        val welcome = welcomeBlock()
        welcome.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        top.addView(welcome)
        top.addView(clockBlock())
        main.addView(top)

        val car = carView()
        car.layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        main.addView(car)

        val bottom = Ui.row(this)
        val media = mediaCard()
        media.layoutParams = LinearLayout.LayoutParams(0, -2, 1.2f)
        bottom.addView(media)
        bottom.addView(Ui.spacer(this, 12f))
        val obd = obdStrip()
        obd.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        bottom.addView(obd)
        main.addView(bottom)
        outer.addView(main)

        outer.addView(Ui.spacer(this, 16f))
        val map = mapCard()
        map.layoutParams = LinearLayout.LayoutParams(Ui.dp(this, 250f), -1)
        outer.addView(map)
        root.addView(outer, FrameLayout.LayoutParams(-1, -1))
    }

    // ---------------- Updates ----------------

    private fun updateClock() {
        val now = Date()
        clockText?.text = SimpleDateFormat("h:mm a", Locale.getDefault()).format(now)
        dateText?.text = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(now)
    }

    private fun updateMedia() {
        val np = MediaHub.nowPlaying(this)
        mediaTitle?.text = np.title
        mediaArtist?.text = when {
            np.source == "none" -> "Tap to open music"
            np.appLabel != null && np.artist.isNotBlank() -> "${np.artist} · ${np.appLabel}"
            np.artist.isNotBlank() -> np.artist
            else -> np.appLabel ?: ""
        }
        playButton?.text = if (np.isPlaying) "⏸" else "▶"
        val art: Bitmap? = np.albumArt
        if (art != null) mediaArt?.setImageBitmap(art)
        else mediaArt?.setImageResource(R.mipmap.ic_launcher)
    }

    private fun updateObd(data: ObdData) {
        val speed = data.speedKmh?.let { if (prefs.useMph) it * 0.621371 else it }
        speedGauge?.value = speed
        rpmGauge?.value = data.rpm?.div(1000.0)
        obdStats?.text = when (data.state) {
            ObdState.LIVE, ObdState.DEMO -> {
                val s = speed?.let { "%.0f %s".format(it, if (prefs.useMph) "mph" else "km/h") } ?: "—"
                val r = data.rpm?.let { "%.0f rpm".format(it) } ?: "—"
                val c = data.coolantC?.let { "%.0f°C".format(it) } ?: "—"
                val v = data.voltage?.let { "%.1fV".format(it) } ?: "—"
                val demo = if (data.state == ObdState.DEMO) "DEMO · " else ""
                "$demo$s  ·  $r  ·  $c  ·  $v  ·  Gear ${data.gear}"
            }
            ObdState.SEARCHING -> "Connecting to OBD adapter…"
            ObdState.WAITING_IGNITION -> "Adapter connected — turn ignition on"
            ObdState.BLUETOOTH_OFF -> "Bluetooth is off — tap to set up OBD"
            ObdState.NO_PERMISSION -> "Bluetooth permission needed — tap to allow"
            ObdState.DISCONNECTED -> "OBD disconnected — reconnecting…"
            ObdState.NO_ADAPTER -> "OBD not connected — tap to set up"
        }
        obdStats?.setTextColor(
            if (data.state == ObdState.LIVE || data.state == ObdState.DEMO) theme.text else theme.subText)
    }

    // ---------------- Actions ----------------

    private fun openNavigation() {
        // Full-screen in-app map first (always works); long-press style
        // external nav is offered inside MapActivity.
        startActivity(Intent(this, MapActivity::class.java))
    }

    private fun openProjection(carplay: Boolean) {
        val target = Apps.projectionTarget(this, prefs, carplay)
        if (target != null && Apps.launch(this, target)) return
        toast(if (carplay) "No CarPlay app found — pick yours" else "No Android Auto app found — pick yours")
        startActivity(Intent(this, AppPickerActivity::class.java).apply {
            putExtra(AppPickerActivity.EXTRA_MODE,
                if (carplay) AppPickerActivity.MODE_CARPLAY else AppPickerActivity.MODE_AA)
        })
    }

    // ---------------- Greeting splash ----------------

    fun showGreeting(playSound: Boolean) {
        if (!prefs.setupDone || greetingOverlay != null) return
        val root = window.decorView.findViewById<FrameLayout>(android.R.id.content)
            ?.getChildAt(0) as? FrameLayout ?: return

        val overlay = FrameLayout(this).apply {
            setBackgroundColor(0xFF04070F.toInt())
            isClickable = true
            setOnClickListener { dismissGreeting() }
        }
        overlay.addView(BackgroundView(this, Themes.AURORA, accent), FrameLayout.LayoutParams(-1, -1))

        val col = Ui.col(this).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(Ui.dp(this@MainActivity, 40f), Ui.dp(this@MainActivity, 24f),
                Ui.dp(this@MainActivity, 40f), Ui.dp(this@MainActivity, 24f))
        }
        if (prefs.logoStyle != "none") {
            val logo = LogoView(this).apply {
                style = prefs.logoStyle
                initials = initials()
                accent = this@MainActivity.accent
                photo = if (prefs.logoStyle == "photo") Photos.loadLogo(this@MainActivity) else null
                layoutParams = LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 104f), Ui.dp(this@MainActivity, 104f))
            }
            col.addView(logo)
            col.addView(Ui.spacer(this, 0f, 10f))
        }
        col.addView(Ui.text(this, Greeting.greetingLine(prefs.ownerName), 42f,
            0xFFF4F7FB.toInt(), Ui.FONT_LIGHT, Gravity.CENTER))
        if (prefs.carName.isNotBlank()) {
            col.addView(Ui.spacer(this, 0f, 4f))
            col.addView(Ui.text(this, prefs.carName.uppercase(), 14f, accent,
                Ui.FONT_MED, Gravity.CENTER, letterSpacing = 0.22f))
        }
        val car = CarView(this).apply {
            bodyStyle = prefs.bodyStyle
            carColor = prefs.carColor
            darkBg = true
            accent = this@MainActivity.accent
            photo = if (prefs.carSource == "photo") Photos.loadCar(this@MainActivity) else null
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
        }
        col.addView(car)
        col.addView(Ui.text(this, "Have a safe drive", 15f, 0xFF9FB0C3.toInt(),
            Ui.FONT, Gravity.CENTER))
        overlay.addView(col, FrameLayout.LayoutParams(-1, -1))

        overlay.alpha = 0f
        root.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        greetingOverlay = overlay
        overlay.animate().alpha(1f).setDuration(450).start()

        if (playSound) {
            val g = greeter ?: Greeter(this).also { greeter = it }
            if (prefs.welcomeSoundUri != null) {
                g.playCustomSound(prefs.welcomeSoundUri)
            } else if (prefs.voiceGreeting) {
                g.speak(Greeting.spokenLine(prefs.ownerName, prefs.carName))
            }
        }
        handler.postDelayed({ dismissGreeting() }, 5200)
    }

    private fun dismissGreeting() {
        val overlay = greetingOverlay ?: return
        greetingOverlay = null
        overlay.animate().alpha(0f).setDuration(500)
            .setListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    (overlay.parent as? FrameLayout)?.removeView(overlay)
                }
            }).start()
    }

    fun requestHomePermissions() {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 31 &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.BLUETOOTH_CONNECT)
            needed.add(Manifest.permission.BLUETOOTH_SCAN)
        }
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if (needed.isNotEmpty()) requestPermissions(needed.toTypedArray(), 10)
    }

    companion object {
        fun openNotificationAccess(ctx: android.content.Context) {
            try {
                ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {}
        }
    }
}
