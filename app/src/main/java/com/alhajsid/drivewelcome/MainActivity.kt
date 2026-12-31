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
 * telemetry rails, glass dock (music, Android Auto / CarPlay, apps).
 */
class MainActivity : BaseActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private var clockText: TextView? = null
    private var dateText: TextView? = null
    private var mediaTitle: TextView? = null
    private var mediaArtist: TextView? = null
    private var mediaArt: ImageView? = null
    private var playButton: IconView? = null
    private var mediaProgress: View? = null
    private var projDotAa: View? = null
    private var projDotCp: View? = null
    private var obdStats: TextView? = null
    private var mapView: MapView? = null
    private var visualizer: VisualizerView? = null
    private var telSpeed: TextView? = null
    private var telRpm: TextView? = null
    private var telGear: TextView? = null
    private var telCoolant: TextView? = null
    private var telVoltage: TextView? = null
    private var telFuel: TextView? = null
    private var greetingOverlay: View? = null
    private var greeter: Greeter? = null
    private var builtThemeKey: String? = null
    private var builtScale: Int = -1
    /** Sport owns a racing-red accent on home (v1.3.2 jury: Sport was
     *  pixel-identical to Aurora). Other themes use the user's accent. */
    private val sport: Boolean get() = theme.key == "sport"
    private val homeAccent: Int get() = if (sport) Themes.SPORT_ACCENT else accent
    private val uiScale: Float get() = prefs.uiScalePercent / 100f
    /** At large display scale the dock drops secondary labels instead
     *  of ellipsising the song title/artist to dots. */
    private val dockCompact: Boolean get() = uiScale >= 1.15f
    private var lastPausedMs: Long = 0L
    private var firstResume = true

    private val tick = object : Runnable {
        override fun run() {
            updateClock()
            updateMediaProgress()
            handler.postDelayed(this, 500)
        }
    }

    private val obdListener: (ObdData) -> Unit = { data -> updateObd(data) }
    private val mediaListener: () -> Unit = { updateMedia() }
    private val musicListener: () -> Unit = { updateMedia() }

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
        MusicEngine.addListener(musicListener)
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
        MusicEngine.removeListener(musicListener)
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
        buildHomeLayout(root)
        setContentView(root)
        updateClock()
        updateObd(ObdEngine.data)
        updateProjectionStatus()
    }

    private fun carView(): CarView = CarView(this).apply {
        bodyStyle = prefs.bodyStyle
        carColor = prefs.carColor
        darkBg = theme.dark
        accent = homeAccent
        // Long bodies shrink so telemetry rails clear the bodywork;
        // at 80% display scale the car shrinks with everything else
        // instead of staying full-bleed huge.
        val bodyW = when (prefs.bodyStyle) {
            "coupe" -> 1.02f
            "pickup", "wagon", "sedan" -> 0.98f
            "suv" -> 0.96f
            else -> 1f
        }
        // Whole-layout scale (v1.3.6 jury): density scales telemetry,
        // dock and spacing; the car scales by the SAME factor around
        // the centred composition, so 80/100/130 are one layout at
        // three sizes — no ad-hoc caps, metadata stays consistent.
        // Scale extremes stay composed (v1.3.7): car factor is
        // damped so 130% metadata/dock never swamp the hero and
        // 80% keeps the car present.
        // v1.3.9 rebalance (alhaj): car prominent but NOT the whole
        // home — ~0.70 of frame, left-of-centre, leaving real space
        // for the projection+map card, telemetry and music.
        // Scale-130: car shrinks further so big telemetry never
        // overlaps bodywork (P0).
        val scaleCap = when {
            uiScale >= 1.15f -> 0.86f
            // 80%: chrome shrinks with density; shrinking the car
            // too left a bottom void (v1.4.2 P1) — keep it present.
            uiScale < 1f -> 1.0f
            else -> 1f
        }
        widthFraction = bodyW * scaleCap * when (theme.key) {
            "sport" -> 0.60f
            "studio" -> 0.62f
            else -> 0.62f
        }
        offsetXFraction = when (theme.key) {
            "studio" -> -0.09f
            else -> -0.11f
        }
        offsetYFraction = (when { sport -> -0.10f; theme.key == "studio" -> -0.07f; else -> -0.045f }) +
            if (uiScale < 1f) 0.035f else 0f
        floorGlow = if (sport) Themes.SPORT_ACCENT else 0
        photo = if (prefs.carSource == "photo") Photos.loadCar(this@MainActivity) else null
        photoZoom = prefs.photoZoom; photoOffsetY = prefs.photoOffsetY
        contentDescription = prefs.carName.ifBlank { "Your car" }
    }

    /**
     * Radical clean home (all themes): photoreal car hero full-bleed in
     * the centre with generous negative space, small refined welcome +
     * clock at the top, one slim bottom bar (music, Android Auto /
     * CarPlay pills, icon actions). No dock boxes, no competing cards.
     * Sport/Studio share the same telemetry-rail layout.
     */
    private fun buildHomeLayout(root: FrameLayout) {
        // Discrete aurora blobs BEHIND the car (v1.3.4 jury): orbs in
        // the negative space around the silhouette, paint/wheels
        // masked clean by the car's own opaque centre. One visualizer
        // per screen, low behind the dock.
        // Distinct saturated orbs BEHIND the backdrop-keyed car
        // (v1.3.5 jury): teal / violet / amber with visible
        // separation; Sport keeps red as accent orbs only.
        visualizer = VisualizerView(this, homeAccent,
            // v1.4.1 P0: aurora OVER the car plate, not behind it.
            // Behind, the field stopped at the plate feather and
            // the tone step read as a rectangle; over, the same
            // field falls on backdrop and paint alike (aurora
            // light on the bodywork), continuous everywhere.
            alphaScale = when (theme.key) {
                "sport" -> 0.30f; "studio" -> 0.26f
                else -> if (uiScale < 1f) 0.42f else 0.52f
            }, fadeTop = false)
            .apply {
                intensity = 0.95f
                // Restrained teal/violet ribbons; Sport red edge-light
                // only. No amber/brown/gold anywhere (v1.3.6 jury).
                colors = when {
                    sport -> listOf(Themes.SPORT_ACCENT, 0xFFDC2626.toInt(),
                        Themes.SPORT_ACCENT, 0xFF991B1B.toInt(),
                        Themes.SPORT_ACCENT)
                    theme.key == "studio" -> listOf(0xFF64748B.toInt(),
                        0xFF475569.toInt(), 0xFF14C8B4.toInt(),
                        0xFF475569.toInt(), 0xFF64748B.toInt())
                    else -> listOf(0xFF14C8B4.toInt(), 0xFF7C6FE0.toInt(),
                        0xFF2DD4BF.toInt(), 0xFF8B5CF6.toInt(),
                        0xFF14C8B4.toInt())
                }
            }
        // Layered luminous ribbons BEHIND the feathered plate
        // (v1.3.7): depth teal/violet around the silhouette, the
        // photograph itself intact and unkeyed.
        root.addView(carView(), FrameLayout.LayoutParams(-1, -1))
        root.addView(visualizer, FrameLayout.LayoutParams(-1, -1))
        if (theme.key == "aurora") {
            // Rail scrims: soft pools behind telemetry (Aurora only;
            // Sport/Studio telemetry sits clear of the bodywork).
            for (end in listOf(false, true)) {
                root.addView(android.view.View(this).apply {
                    background = android.graphics.drawable.GradientDrawable(
                        if (end) android.graphics.drawable.GradientDrawable.Orientation.RIGHT_LEFT
                        else android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                        intArrayOf(0x5A000000.toInt(), 0x00000000))
                }, FrameLayout.LayoutParams(Ui.dp(this, 240f), -1).apply {
                    gravity = (if (end) Gravity.END else Gravity.START) or Gravity.CENTER_VERTICAL
                })
            }
        }
        when (theme.key) {
            "sport" -> buildSportHome(root)
            "studio" -> buildStudioHome(root)
            else -> buildAuroraHome(root)
        }
    }

    /** Aurora (unchanged composition): telemetry rails flanking the
     *  car hero, glass dock along the bottom. */
    private fun buildAuroraHome(root: FrameLayout) {
        val outer = Ui.col(this).apply {
            setPadding(Ui.dp(this@MainActivity, DwTokens.MARGIN_DP), Ui.dp(this@MainActivity, 24f),
                Ui.dp(this@MainActivity, DwTokens.MARGIN_DP), Ui.dp(this@MainActivity, 20f))
        }
        outer.addView(topBar())
        val hero = Ui.row(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
            gravity = Gravity.CENTER_VERTICAL
        }
        hero.addView(leftRail())
        hero.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
        })
        // Right column: projection+map card over coolant/battery/fuel
        // mini-row — the card alhaj asked back (v1.3.9).
        val rightCol = Ui.col(this).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 352f), -2)
        }
        rightCol.addView(projectionMapCard())
        rightCol.addView(Ui.spacer(this, 0f, 14f))
        rightCol.addView(miniTelemetryRow())
        hero.addView(rightCol)
        outer.addView(hero)
        outer.addView(bottomBar())
        root.addView(outer, FrameLayout.LayoutParams(-1, -1))
    }

    /** Sport whole-layout: car raised, NO side rails — a telemetry
     *  strip across the bottom with an oversized speed numeral, and a
     *  squared dock where projection joins the action row. */
    private fun buildSportHome(root: FrameLayout) {
        val outer = Ui.col(this).apply {
            setPadding(Ui.dp(this@MainActivity, DwTokens.MARGIN_DP), Ui.dp(this@MainActivity, 24f),
                Ui.dp(this@MainActivity, DwTokens.MARGIN_DP), Ui.dp(this@MainActivity, 18f))
        }
        outer.addView(topBar())
        val sportHero = Ui.row(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
            gravity = Gravity.TOP
        }
        sportHero.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
        })
        sportHero.addView(projectionMapCard().apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 352f), -2)
        })
        outer.addView(sportHero)
        outer.addView(sportTelemetryStrip())
        outer.addView(Ui.spacer(this, 0f, 12f))
        outer.addView(bottomBar())
        root.addView(outer, FrameLayout.LayoutParams(-1, -1))
    }

    private fun sportTelemetryStrip(): LinearLayout {
        val strip = Ui.row(this).apply {
            gravity = Gravity.BOTTOM
            isClickable = true
            contentDescription = "Telemetry. Tap for cluster"
            Ui.pressable(this)
            setOnClickListener { railClick()() }
            setPadding(Ui.dp(this@MainActivity, 4f), Ui.dp(this@MainActivity, 10f),
                Ui.dp(this@MainActivity, 4f), Ui.dp(this@MainActivity, 2f))
        }
        fun cell(label: String, size: Float, unit: String?, weight: Float):
            Pair<LinearLayout, TextView> {
            val block = telemetryBlock(label, size, end = false, unit = unit)
            block.first.layoutParams = LinearLayout.LayoutParams(0, -2, weight)
            return block
        }
        fun divider() = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(1, Ui.dp(this@MainActivity, 64f)).apply {
                leftMargin = Ui.dp(this@MainActivity, 18f)
                rightMargin = Ui.dp(this@MainActivity, 18f)
                gravity = Gravity.BOTTOM
            }
            setBackgroundColor(Themes.withAlpha(theme.text, 34))
        }
        val speed = cell("SPEED", 84f, if (prefs.useMph) "mph" else "km/h", 1.6f)
        telSpeed = speed.second; strip.addView(speed.first)
        strip.addView(divider())
        val rpm = cell("RPM", 40f, null, 1.2f)
        telRpm = rpm.second; strip.addView(rpm.first)
        strip.addView(divider())
        val gear = cell("GEAR", 40f, null, 0.7f)
        telGear = gear.second; strip.addView(gear.first)
        strip.addView(divider())
        val coolant = cell("COOLANT", 40f, null, 1f)
        telCoolant = coolant.second; strip.addView(coolant.first)
        strip.addView(divider())
        val voltage = cell("BATTERY", 40f, null, 1f)
        telVoltage = voltage.second; strip.addView(voltage.first)
        strip.addView(divider())
        val fuel = cell("FUEL", 40f, null, 0.8f)
        telFuel = fuel.second; strip.addView(fuel.first)
        return strip
    }

    /** Studio whole-layout: light showroom, vertical dock rail down
     *  the left edge, telemetry as a quiet row under the clock, music
     *  bar bottom-right. Car shifted right, clear of the rail. */
    private fun buildStudioHome(root: FrameLayout) {
        val row = Ui.row(this)
        // Vertical dock rail
        val rail = Ui.col(this).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                setColor(0xCC0A0E13.toInt())
                setStroke(1, Themes.withAlpha(theme.text, 36))
            }
            setPadding(Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 22f),
                Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 18f))
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 96f), -1)
        }
        val railActions: List<Triple<String, String, () -> Unit>> = listOf(
            Triple("apps", "Apps") { startActivity(Intent(this, DrawerActivity::class.java)) },
            Triple("navigate", "Navigate") { openNavigation() },
            Triple("gauge", "Gauges") {
                startActivity(Intent(this, GaugesActivity::class.java)) },
            Triple("music", "Music") { startActivity(Intent(this, MusicActivity::class.java)) },
        )
        // Even rhythm down the whole rail — no void cluster above
        // Settings (v1.3.5 jury): weighted spacers share the height.
        for ((icon, label, action) in railActions) {
            rail.addView(iconAction(icon, label) { action() }.apply {
                layoutParams = LinearLayout.LayoutParams(-1, Ui.dp(this@MainActivity, 72f))
            })
            rail.addView(View(this).apply {
                layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
            })
        }
        rail.addView(iconAction("settings", "Settings") {
            startActivity(Intent(this, SettingsActivity::class.java))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, Ui.dp(this@MainActivity, 72f))
        })
        row.addView(rail)

        val outer = Ui.col(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
            setPadding(Ui.dp(this@MainActivity, 30f), Ui.dp(this@MainActivity, 24f),
                Ui.dp(this@MainActivity, DwTokens.MARGIN_DP), Ui.dp(this@MainActivity, 20f))
        }
        outer.addView(topBar())
        val studioHero = Ui.row(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
            gravity = Gravity.TOP
        }
        studioHero.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, -1, 1f)
        })
        studioHero.addView(projectionMapCard().apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 352f), -2)
        })
        outer.addView(studioHero)
        // Calm telemetry band under the car (v1.3.8) — never
        // across the roofline; hairlines above/below the band.
        outer.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 1)
            setBackgroundColor(Themes.withAlpha(theme.text, 26))
        })
        outer.addView(studioTelemetryRow())
        outer.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, 1).apply {
                bottomMargin = Ui.dp(this@MainActivity, 12f)
            }
            setBackgroundColor(Themes.withAlpha(theme.text, 26))
        })
        outer.addView(bottomBar())
        row.addView(outer)
        root.addView(row, FrameLayout.LayoutParams(-1, -1))
    }

    /** Studio telemetry: typographic row under the welcome —
     *  labels, numerals and hairline dividers, NO boxed card
     *  (v1.3.5 jury). */
    private fun studioTelemetryRow(): LinearLayout {
        val strip = Ui.row(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            contentDescription = "Telemetry. Tap for cluster"
            Ui.pressable(this)
            setOnClickListener { railClick()() }
            setPadding(Ui.dp(this@MainActivity, 2f), Ui.dp(this@MainActivity, 12f),
                Ui.dp(this@MainActivity, 2f), Ui.dp(this@MainActivity, 12f))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = Ui.dp(this@MainActivity, 10f)
            }
        }
        fun cell(label: String, size: Float, unit: String? = null):
            Pair<LinearLayout, TextView> {
            val block = telemetryBlock(label, size, end = false, unit = unit)
            block.first.layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            return block
        }
        fun divider() = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(1, Ui.dp(this@MainActivity, 52f)).apply {
                leftMargin = Ui.dp(this@MainActivity, 16f)
                rightMargin = Ui.dp(this@MainActivity, 16f)
            }
            setBackgroundColor(Themes.withAlpha(theme.text, 30))
        }
        val speed = cell("SPEED", 44f, if (prefs.useMph) "mph" else "km/h")
        telSpeed = speed.second; strip.addView(speed.first); strip.addView(divider())
        val rpm = cell("RPM", 32f); telRpm = rpm.second; strip.addView(rpm.first); strip.addView(divider())
        val gear = cell("GEAR", 32f); telGear = gear.second; strip.addView(gear.first); strip.addView(divider())
        val coolant = cell("COOLANT", 32f); telCoolant = coolant.second; strip.addView(coolant.first); strip.addView(divider())
        val voltage = cell("BATTERY", 32f); telVoltage = voltage.second; strip.addView(voltage.first); strip.addView(divider())
        val fuel = cell("FUEL", 32f); telFuel = fuel.second; strip.addView(fuel.first)
        return strip
    }

    private fun railClick(): () -> Unit = {
        if (ObdEngine.data.state == ObdState.LIVE || ObdEngine.data.state == ObdState.DEMO) {
            startActivity(Intent(this, GaugesActivity::class.java))
        } else {
            startActivity(Intent(this, ObdSetupActivity::class.java))
        }
    }

    private fun railLabel(text: String, end: Boolean = false): TextView =
        Ui.text(this, text, 12f, theme.subText, Ui.FONT_MED,
            if (end) Gravity.END else Gravity.START, letterSpacing = 0.14f).apply {
            // Never wrap mid-word at 80% scale ("COOLAN/T" P0).
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }

    /**
     * ONE telemetry language both rails (v1.3.1 jury): caps label with
     * a short accent tick, light tabular numeral, hairline separator.
     * No cards, no pills, no bare-text mix — left and right identical.
     * Disconnected shows a single dim em dash, never "--".
     */
    private fun telemetryBlock(
        label: String, valueSize: Float, end: Boolean, unit: String? = null,
    ): Pair<LinearLayout, TextView> {
        val block = Ui.col(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2)
            if (end) gravity = Gravity.END
        }
        val labelRow = Ui.row(this).apply {
            gravity = Gravity.CENTER_VERTICAL or if (end) Gravity.END else Gravity.START
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply {
                if (end) gravity = Gravity.END
            }
        }
        val tick = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                Ui.dp(this@MainActivity, if (sport) 26f else 16f),
                Ui.dp(this@MainActivity, if (sport) 4f else 2.5f))
            background = Ui.pill(this@MainActivity, homeAccent)
        }
        val lab = railLabel(label, end)
        if (end) { labelRow.addView(lab); labelRow.addView(Ui.spacer(this, 8f)); labelRow.addView(tick) }
        else { labelRow.addView(tick); labelRow.addView(Ui.spacer(this, 8f)); labelRow.addView(lab) }
        block.addView(labelRow)
        block.addView(Ui.spacer(this, 0f, 5f))
        val valueRow = Ui.row(this).apply {
            gravity = Gravity.BOTTOM or if (end) Gravity.END else Gravity.START
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply {
                if (end) gravity = Gravity.END
            }
        }
        // Sport telemetry: heavier numerals, tighter feel.
        val value = Ui.text(this, "—", valueSize, theme.subText,
            Ui.FONT_NUM,
            if (end) Gravity.END else Gravity.START)
        valueRow.addView(value)
        if (unit != null) {
            valueRow.addView(Ui.spacer(this, 6f))
            valueRow.addView(Ui.text(this, unit, 13f, theme.subText, Ui.FONT_MED).apply {
                setPadding(0, 0, 0, Ui.dp(this@MainActivity, 7f))
            })
        }
        block.addView(valueRow)
        return block to value
    }

    /** Short hairline that stops well before the bodywork — never
     *  crossing the car's nose or tail (v1.3.3 jury). */
    private fun railHairline(end: Boolean = false): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 96f), 1).apply {
            topMargin = Ui.dp(this@MainActivity, 12f)
            bottomMargin = Ui.dp(this@MainActivity, 12f)
            gravity = if (end) Gravity.END else Gravity.START
        }
        setBackgroundColor(
            if (sport) Themes.withAlpha(Themes.SPORT_ACCENT, 90)
            else Themes.withAlpha(theme.text, 26))
    }

    /** Left rail: big direct speed, RPM, gear — numerals, no gauges. */
    private fun leftRail(): LinearLayout = Ui.col(this).apply {
        layoutParams = LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 182f), -2)
        isClickable = true
        contentDescription = "Speed, RPM and gear. Tap for cluster"
        Ui.pressable(this)
        setOnClickListener { railClick()() }
        val speed = telemetryBlock("SPEED", 68f, end = false,
            unit = if (prefs.useMph) "mph" else "km/h")
        telSpeed = speed.second; addView(speed.first)
        addView(railHairline())
        val rpm = telemetryBlock("RPM", 34f, end = false)
        telRpm = rpm.second; addView(rpm.first)
        addView(railHairline())
        val gear = telemetryBlock("GEAR", 34f, end = false)
        telGear = gear.second; addView(gear.first)
    }

    /** Right rail: coolant / battery / fuel, same language as left. */
    private fun rightRail(): LinearLayout = Ui.col(this).apply {
        layoutParams = LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 168f), -2)
        isClickable = true
        contentDescription = "Coolant, battery and fuel. Tap for cluster"
        Ui.pressable(this)
        setOnClickListener { railClick()() }
        val coolant = telemetryBlock("COOLANT", 34f, end = true)
        telCoolant = coolant.second; addView(coolant.first)
        addView(railHairline(end = true))
        val voltage = telemetryBlock("BATTERY", 34f, end = true)
        telVoltage = voltage.second; addView(voltage.first)
        addView(railHairline(end = true))
        val fuel = telemetryBlock("FUEL", 34f, end = true)
        telFuel = fuel.second; addView(fuel.first)
    }

    /** Top chrome: welcome + car name left, clock + date + tiny OBD right. */
    private fun topBar(): LinearLayout {
        val row = Ui.row(this).apply {
            gravity = Gravity.TOP
            layoutParams = LinearLayout.LayoutParams(-1, -2)
        }
        val left = Ui.col(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        val name = prefs.ownerName
        left.addView(Ui.text(this,
            if (name.isBlank()) "WELCOME" else "WELCOME BACK",
            12f, theme.subText, Ui.FONT_MED, letterSpacing = 0.24f))
        left.addView(Ui.spacer(this, 0f, 3f))
        left.addView(Ui.text(this, name.ifBlank { "DriveWelcome" },
            34f, theme.text, Ui.FONT_LIGHT))
        val carName = prefs.carName
        if (carName.isNotBlank()) {
            left.addView(Ui.spacer(this, 0f, 4f))
            left.addView(Ui.text(this, carName.uppercase(), 12f, theme.subText,
                Ui.FONT_MED, letterSpacing = 0.20f))
        }
        if (sport) {
            left.addView(Ui.spacer(this, 0f, 8f))
            left.addView(Ui.text(this, "MIDNIGHT SPORT", 12f, Themes.SPORT_ACCENT,
                Ui.FONT_BOLD, letterSpacing = 0.30f))
        }
        row.addView(left)

        val right = Ui.col(this).apply {
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(-2, -2)
        }
        clockText = Ui.text(this, "--:--", 40f, theme.text, Ui.FONT_NUM, Gravity.END).apply {
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.END }
        }
        dateText = Ui.text(this, "", 12.5f, theme.subText, Ui.FONT_MED, Gravity.END).apply {
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.END }
        }
        right.addView(clockText)
        right.addView(Ui.spacer(this, 0f, 2f))
        right.addView(dateText)
        // Tiny OBD status — a dot and one quiet line, not a strip
        val obdRow = Ui.row(this).apply {
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.END }
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            setPadding(Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 7f),
                0, Ui.dp(this@MainActivity, 4f))
            isClickable = true
            contentDescription = "OBD status"
            Ui.pressable(this)
            setOnClickListener {
                if (ObdEngine.data.state == ObdState.LIVE ||
                    ObdEngine.data.state == ObdState.DEMO) {
                    startActivity(Intent(this@MainActivity, GaugesActivity::class.java))
                } else {
                    startActivity(Intent(this@MainActivity, ObdSetupActivity::class.java))
                }
            }
        }
        obdRow.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                Ui.dp(this@MainActivity, 7f), Ui.dp(this@MainActivity, 7f))
            background = Ui.pill(this@MainActivity, homeAccent)
        })
        obdRow.addView(Ui.spacer(this, 7f))
        obdStats = Ui.text(this, "OBD", 12.5f, theme.subText, Ui.FONT_MED).apply {
            layoutParams = LinearLayout.LayoutParams(-2, -2)
        }
        obdRow.addView(obdStats)
        right.addView(obdRow)
        row.addView(right)
        return row
    }


    /**
     * Projection + location card (alhaj 2027-01-01, restored): live
     * map tile with your position on top, Android Auto / CarPlay
     * launch buttons with ready dots below. Tap map = full map.
     * This is a first-class home widget again — not dock icons.
     */
    private fun projectionMapCard(): LinearLayout {
        val card = Ui.col(this).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                cornerRadius = Ui.dp(this@MainActivity, 22f).toFloat()
                setColor(if (theme.dark) 0xD90C1219.toInt() else 0xE6FFFFFF.toInt())
                setStroke(Ui.dp(this@MainActivity, 1f).coerceAtLeast(1),
                    Themes.withAlpha(theme.text, 52))
            }
            clipToOutline = true
            outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
            elevation = Ui.dp(this@MainActivity, 10f).toFloat()
            contentDescription = "Map and phone projection"
        }
        val mapFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, Ui.dp(this@MainActivity, if (prefs.uiScalePercent > 115) 104f else 168f))
            isClickable = true
            contentDescription = "Map. Tap to open navigation"
            Ui.pressable(this)
            setOnClickListener { openNavigation() }
        }
        val mv = MapView(this).apply {
            theme = this@MainActivity.theme
            accent = homeAccent
            zoom = 16
            interactive = false
            // Puck low-right, clear of the location text even when
            // the card compresses at 130% scale (v1.4.0 P1).
            // At 130% the card compresses; puck sits centre-right
            // and higher so it never slides under the attribution
            // pill at bottom-right (v1.4.1 P1).
            puckOffsetX = if (prefs.uiScalePercent > 115) 0.16f else 0.20f
            puckOffsetY = if (prefs.uiScalePercent > 115) 0.02f else 0.18f
        }
        mapView = mv
        mapFrame.addView(mv, FrameLayout.LayoutParams(-1, -1))
        mapFrame.addView(android.view.View(this).apply {
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0x00050A0F, 0x00050A0F, 0xB3050A0F.toInt()))
        }, FrameLayout.LayoutParams(-1, -1))
        val locRow = Ui.row(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@MainActivity, 16f), Ui.dp(this@MainActivity, 12f),
                Ui.dp(this@MainActivity, 16f), 0)
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xB3050A0F.toInt(), 0x00050A0F))
        }
        locRow.addView(IconView(this).apply {
            icon = "navigate"; tint = homeAccent
            layoutParams = LinearLayout.LayoutParams(
                Ui.dp(this@MainActivity, 22f), Ui.dp(this@MainActivity, 22f))
        })
        locRow.addView(Ui.spacer(this, 8f))
        val locTexts = Ui.col(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        locTexts.addView(Ui.text(this, "NAVIGATION", 11f, homeAccent,
            Ui.FONT_BOLD, letterSpacing = 0.18f))
        locTexts.addView(Ui.text(this, "Open map & directions", 15f, theme.text, Ui.FONT_MED))
        locRow.addView(locTexts)
        locRow.addView(Ui.text(this, "›", 26f, theme.subText, Ui.FONT_LIGHT))
        mapFrame.addView(locRow, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))
        card.addView(mapFrame)

        val projRow = Ui.row(this).apply {
            setPadding(Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 10f),
                Ui.dp(this@MainActivity, 10f), Ui.dp(this@MainActivity, 12f))
        }
        fun projButton(icon: String, label: String, carplay: Boolean): LinearLayout {
            val btn = Ui.col(this).apply {
                gravity = Gravity.CENTER
                background = Ui.glass(this@MainActivity, theme, 16f)
                setPadding(Ui.dp(this@MainActivity, 8f), Ui.dp(this@MainActivity, 12f),
                    Ui.dp(this@MainActivity, 8f), Ui.dp(this@MainActivity, 10f))
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
                isClickable = true
                contentDescription = label
                Ui.pressable(this)
                setOnClickListener { openProjection(carplay) }
                setOnLongClickListener {
                    val pkg = Apps.projectionTarget(this@MainActivity, prefs, carplay)
                    if (pkg != null) {
                        AppOptions.show(this@MainActivity, pkg,
                            Apps.labelOf(this@MainActivity, pkg) ?: label,
                            homeAccent, theme) {
                            startActivity(Intent(this@MainActivity,
                                AppPickerActivity::class.java).apply {
                                putExtra(AppPickerActivity.EXTRA_MODE,
                                    if (carplay) AppPickerActivity.MODE_CARPLAY
                                    else AppPickerActivity.MODE_AA)
                            })
                        }
                    }
                    true
                }
            }
            btn.addView(IconView(this).apply {
                this.icon = icon; tint = theme.text
                layoutParams = LinearLayout.LayoutParams(
                    Ui.dp(this@MainActivity, 34f), Ui.dp(this@MainActivity, 34f))
            })
            btn.addView(Ui.spacer(this, 0f, 6f))
            val labelRow = Ui.row(this).apply {
                gravity = Gravity.CENTER_VERTICAL or Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(-2, -2)
            }
            val dot = android.view.View(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    Ui.dp(this@MainActivity, 7f), Ui.dp(this@MainActivity, 7f))
                background = Ui.pill(this@MainActivity, homeAccent)
            }
            if (carplay) projDotCp = dot else projDotAa = dot
            labelRow.addView(dot)
            labelRow.addView(Ui.spacer(this, 6f))
            labelRow.addView(Ui.text(this, label, 14.5f, theme.text,
                Ui.FONT_MED, Gravity.CENTER).apply { maxLines = 1 })
            btn.addView(labelRow)
            return btn
        }
        projRow.addView(projButton("androidauto", "Android Auto", false))
        projRow.addView(Ui.spacer(this, 10f))
        projRow.addView(projButton("carplay", "CarPlay", true))
        card.addView(projRow)
        return card
    }

    /** Coolant / battery / fuel as a compact row under the map card. */
    private fun miniTelemetryRow(): LinearLayout {
        val row = Ui.row(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            contentDescription = "Coolant, battery and fuel. Tap for cluster"
            Ui.pressable(this)
            setOnClickListener { railClick()() }
            setPadding(Ui.dp(this@MainActivity, 4f), Ui.dp(this@MainActivity, 2f),
                Ui.dp(this@MainActivity, 4f), Ui.dp(this@MainActivity, 2f))
        }
        fun cell(label: String): Pair<LinearLayout, TextView> {
            // 80% scale: type floor widens labels relative to the
            // cell, so ticks collided with the next label
            // (v1.4.1 P1). Shorter labels + cell gap at <100%.
            val shown = if (uiScale < 1f) when (label) {
                "COOLANT" -> "TEMP"; "BATTERY" -> "VOLTS"; else -> label
            } else label
            val block = telemetryBlock(shown, 27f, end = false)
            block.first.layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply {
                marginEnd = Ui.dp(this@MainActivity, 10f)
            }
            return block
        }
        val coolant = cell("COOLANT"); telCoolant = coolant.second; row.addView(coolant.first)
        val voltage = cell("BATTERY"); telVoltage = voltage.second; row.addView(voltage.first)
        val fuel = cell("FUEL"); telFuel = fuel.second; row.addView(fuel.first)
        return row
    }

    /** Glass dock: music cluster + essential actions (projection lives in the map card). */
    private fun bottomBar(): LinearLayout {
        // One bounded progress line spanning the dock's full inner
        // width at its base (v1.3.6 jury) — no double line, no
        // unfinished stub under the music cluster alone.
        val dockFrame = Ui.col(this).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                cornerRadius = Ui.dp(this@MainActivity, if (sport) 16f else 24f).toFloat()
                // Sport dock is neutral graphite, never a red slab
                // (v1.3.7): red lives in floor glow/progress/play.
                setColor(if (theme.dark) 0x8C161C24.toInt() else 0xD9FFFFFF.toInt())
                setStroke(Ui.dp(this@MainActivity, 1f).coerceAtLeast(1),
                    Themes.withAlpha(theme.text, 44))
            }
            setPadding(Ui.dp(this@MainActivity, if (dockCompact) 12f else 18f),
                Ui.dp(this@MainActivity, 12f),
                Ui.dp(this@MainActivity, if (dockCompact) 12f else 18f),
                Ui.dp(this@MainActivity, 10f))
        }
        val dock = Ui.row(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val music = musicCluster()
        music.layoutParams = LinearLayout.LayoutParams(0, -2, 1.7f)
        dock.addView(music)
        if (theme.key == "studio") {
            // Rail owns navigation (v1.3.8): dock is music only —
            // no duplicated Navigate/Gauges/Apps.
            dockFrame.addView(dock); dockFrame.addView(dockProgress())
            return dockFrame
        }
        dock.addView(Ui.spacer(this, if (dockCompact) 10f else 18f))
        dock.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(1, Ui.dp(this@MainActivity, 48f))
            setBackgroundColor(Themes.withAlpha(theme.text, 30))
        })
        dock.addView(Ui.spacer(this, 6f))
        // One dock language on every theme (v1.3.4 jury): icon +
        // label actions; projection carries a quiet status line
        // under its label instead of a separate pill design.
        val actions: List<Triple<String, String, () -> Unit>> = listOf(
            Triple("apps", "Apps") { startActivity(Intent(this, DrawerActivity::class.java)) },
            Triple("navigate", "Navigate") { openNavigation() },
            Triple("music", "Music") { startActivity(Intent(this, MusicActivity::class.java)) },
            Triple("settings", "Settings") {
                startActivity(Intent(this, SettingsActivity::class.java)) },
        )
        for ((icon, label, action) in actions) {
            // Ready state is a small dot beside the label — never a
            // second text line the dock can slice (v1.3.5 jury).
            val dot: View? = when (icon) {
                "androidauto", "carplay" -> View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        Ui.dp(this@MainActivity, 7f), Ui.dp(this@MainActivity, 7f))
                    background = Ui.pill(this@MainActivity, homeAccent)
                }
                else -> null
            }
            if (icon == "androidauto") projDotAa = dot
            if (icon == "carplay") projDotCp = dot
            dock.addView(iconAction(icon, label, dot, action))
        }
        dockFrame.addView(dock)
        dockFrame.addView(dockProgress())
        return dockFrame
    }

    private fun dockProgress(): FrameLayout {
        val track = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, Ui.dp(this@MainActivity, 3f)).apply {
                topMargin = Ui.dp(this@MainActivity, 10f)
            }
            background = Ui.pill(this@MainActivity, Themes.withAlpha(theme.text, 30))
            clipToOutline = true
            outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
        }
        mediaProgress = View(this).apply {
            background = Ui.pill(this@MainActivity, homeAccent)
            layoutParams = FrameLayout.LayoutParams(0, -1)
        }
        track.addView(mediaProgress)
        return track
    }

    private fun iconAction(iconName: String, label: String,
                           statusDot: View? = null,
                           onClick: () -> Unit): LinearLayout =
        Ui.col(this).apply {
            gravity = Gravity.CENTER
            // Content-driven height at every display scale — a fixed
            // 60dp box sliced the label/status (v1.3.5 jury P0).
            // Widths sized so "Android Auto" never ellipsises, even
            // at 80% where the type floor widens text relatively.
            layoutParams = LinearLayout.LayoutParams(
                Ui.dp(this@MainActivity, when {
                    label == "Android Auto" -> if (dockCompact) 88f else 102f
                    label == "CarPlay" -> if (dockCompact) 70f else 80f
                    label == "Navigate" -> if (dockCompact) 68f else 78f
                    label == "Settings" -> if (dockCompact) 68f else 78f
                    dockCompact -> 56f
                    else -> 64f
                }),
                LinearLayout.LayoutParams.WRAP_CONTENT)
            minimumHeight = Ui.dp(this@MainActivity, 62f)
            setPadding(Ui.dp(this@MainActivity, 2f), Ui.dp(this@MainActivity, 5f),
                Ui.dp(this@MainActivity, 2f), Ui.dp(this@MainActivity, 5f))
            isClickable = true
            contentDescription = label
            Ui.pressable(this)
            setOnClickListener { onClick() }
            addView(IconView(this@MainActivity).apply {
                icon = iconName; tint = theme.text
                val iconDp = if (dockCompact) 23f else 28f
                layoutParams = LinearLayout.LayoutParams(
                    Ui.dp(this@MainActivity, iconDp), Ui.dp(this@MainActivity, iconDp))
            })
            addView(Ui.spacer(this@MainActivity, 0f, 4f))
            val labelRow = Ui.row(this@MainActivity).apply {
                gravity = Gravity.CENTER_VERTICAL or Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(-2, -2)
            }
            if (statusDot != null) {
                labelRow.addView(statusDot)
                labelRow.addView(Ui.spacer(this@MainActivity, 5f))
            }
            labelRow.addView(Ui.text(this@MainActivity, label,
                12.5f, theme.subText,
                Ui.FONT_MED, Gravity.CENTER).apply {
                maxLines = 1
                // 80% labels stay legible (v1.3.7): compensate the
                // density shrink; 130% trims so dock stays slim.
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP,
                    when { dockCompact -> 11f; uiScale < 1f -> 14.5f; else -> 12.5f })
            })
            addView(labelRow)
        }

    private fun updateProjectionStatus() {
        val aa = Apps.projectionTarget(this, prefs, carplay = false)
        val cp = Apps.projectionTarget(this, prefs, carplay = true)
        projDotAa?.background = Ui.pill(this,
            if (aa != null) homeAccent else Themes.withAlpha(theme.text, 70))
        projDotAa?.contentDescription =
            if (aa != null) "Android Auto ready" else "Android Auto not connected"
        projDotCp?.background = Ui.pill(this,
            if (cp != null) homeAccent else Themes.withAlpha(theme.text, 70))
        projDotCp?.contentDescription =
            if (cp != null) "CarPlay ready" else "CarPlay not connected"
    }

    /** Slim music cluster: art, title/artist, prev/play/next, hairline
     *  progress. Controls local player or external session; tap opens
     *  the full player. */
    private fun musicCluster(): LinearLayout {
        val col = Ui.col(this).apply {
            isClickable = true
            contentDescription = "Music. Tap to open player"
            setOnClickListener {
                startActivity(Intent(this@MainActivity, MusicActivity::class.java)) }
        }
        val row = Ui.row(this).apply { gravity = Gravity.CENTER_VERTICAL }
        mediaArt = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                Ui.dp(this@MainActivity, if (dockCompact) 46f else 64f),
                Ui.dp(this@MainActivity, if (dockCompact) 46f else 64f))
            scaleType = ImageView.ScaleType.CENTER_CROP
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height,
                        Ui.dp(this@MainActivity, 12f).toFloat())
                }
            }
            clipToOutline = true
            setImageBitmap(AlbumArt.placeholder(
                Song("Music", "", android.net.Uri.EMPTY, 0), 160, homeAccent))
        }
        row.addView(mediaArt)
        row.addView(Ui.spacer(this, 13f))
        val texts = Ui.col(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            minimumWidth = Ui.dp(this@MainActivity, 110f)
        }
        mediaTitle = Ui.text(this, "Your music", 16.5f, theme.text, Ui.FONT_MED).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        texts.addView(mediaTitle)
        mediaArtist = Ui.text(this, "Tap to browse your library", 13f, theme.subText).apply {
            // Always ellipsise visibly — never silent truncation.
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        texts.addView(mediaArtist)
        row.addView(texts)
        row.addView(mediaButton("prev", "Previous") { musicPrev() })
        playButton = mediaButton("play", "Play or pause") { musicPlayPause() }.apply {
            background = Ui.pill(this@MainActivity, homeAccent)
            tint = if (sport) 0xFFFFFFFF.toInt() else 0xFF06121A.toInt()
            layoutParams = LinearLayout.LayoutParams(
                Ui.dp(this@MainActivity, if (dockCompact) 48f else 52f),
                Ui.dp(this@MainActivity, if (dockCompact) 48f else 52f))
            setPadding(Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 14f),
                Ui.dp(this@MainActivity, 14f), Ui.dp(this@MainActivity, 14f))
        }
        row.addView(playButton)
        row.addView(mediaButton("next", "Next") { musicNext() })
        col.addView(row)
        return col
    }

    private fun musicPlayPause() {
        val st = MusicEngine.state(this)
        if (st.hasTrack) MusicEngine.playPause(this)
        else if (MediaHub.nowPlaying(this).source != "none") MediaHub.playPause()
        else MusicEngine.playAll(this)
        handler.postDelayed({ updateMedia() }, 250)
    }
    private fun musicNext() {
        if (MusicEngine.state(this).hasTrack) MusicEngine.next(this) else MediaHub.next()
        handler.postDelayed({ updateMedia() }, 250)
    }
    private fun musicPrev() {
        if (MusicEngine.state(this).hasTrack) MusicEngine.prev(this) else MediaHub.previous()
        handler.postDelayed({ updateMedia() }, 250)
    }

    private fun mediaButton(iconName: String, desc: String, onClick: () -> Unit): IconView =
        IconView(this).apply {
            icon = iconName; tint = theme.text
            layoutParams = LinearLayout.LayoutParams(
                Ui.dp(this@MainActivity, if (dockCompact) 40f else 46f),
                Ui.dp(this@MainActivity, if (dockCompact) 40f else 46f))
            setPadding(Ui.dp(this@MainActivity, 11f), Ui.dp(this@MainActivity, 11f),
                Ui.dp(this@MainActivity, 11f), Ui.dp(this@MainActivity, 11f))
            contentDescription = desc
            isClickable = true
            Ui.pressable(this)
            setOnClickListener { onClick() }
        }

    // ---------------- Updates ----------------

    private fun updateClock() {
        val now = Date()
        clockText?.text = SimpleDateFormat("h:mm a", Locale.getDefault()).format(now)
        dateText?.text = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(now)
    }

    private fun updateMedia() {
        val local = MusicEngine.state(this)
        visualizer?.playing = local.isPlaying ||
            MediaHub.nowPlaying(this).isPlaying
        if (local.hasTrack) {
            mediaTitle?.text = local.title
            mediaArtist?.text = if (dockCompact) {
                local.artist.ifBlank { "DriveWelcome Music" }
            } else {
                listOf(local.artist, local.album)
                    .filter { it.isNotBlank() }.joinToString(" · ")
                    .ifBlank { "DriveWelcome Music" }
            }
            playButton?.icon = if (local.isPlaying) "pause" else "play"
            val artBmp = local.art ?: AlbumArt.placeholder(
                Song(local.title, local.artist, android.net.Uri.EMPTY, 0), 160, homeAccent)
            mediaArt?.setImageBitmap(artBmp)
            // Home orbs keep the theme palette (v1.3.5 jury) — album
            // colours turned Aurora into brown fog. Now Playing still
            // follows the artwork.
            updateMediaProgress()
            return
        }
        val np = MediaHub.nowPlaying(this)
        mediaTitle?.text = if (np.source == "none") "Your music" else np.title
        mediaArtist?.text = when {
            np.source == "none" -> "Tap to browse your library"
            np.appLabel != null && np.artist.isNotBlank() -> "${np.artist} · ${np.appLabel}"
            np.artist.isNotBlank() -> np.artist
            else -> np.appLabel ?: ""
        }
        playButton?.icon = if (np.isPlaying) "pause" else "play"
        mediaArt?.setImageBitmap(np.albumArt ?: AlbumArt.placeholder(
            Song("Music", "", android.net.Uri.EMPTY, 0), 160, homeAccent))
        updateMediaProgress()
    }

    private fun updateMediaProgress() {
        val bar = mediaProgress ?: return
        val parent = bar.parent as? View ?: return
        val local = MusicEngine.state(this)
        val frac = if (local.hasTrack && local.durationMs > 0)
            (local.positionMs.toFloat() / local.durationMs).coerceIn(0f, 1f) else 0f
        val w = parent.width
        if (w > 0) {
            bar.layoutParams = FrameLayout.LayoutParams((w * frac).toInt(), -1)
        }
    }

    private fun updateObd(data: ObdData) {
        val live = data.state == ObdState.LIVE || data.state == ObdState.DEMO
        val speed = data.speedKmh?.let { if (prefs.useMph) it * 0.621371 else it }
        telSpeed?.text = if (live && speed != null) "%.0f".format(speed) else "—"
        telSpeed?.setTextColor(when {
            !live -> theme.subText
            sport -> Themes.SPORT_ACCENT
            else -> theme.text
        })
        telRpm?.text = if (live && data.rpm != null) "%,.0f".format(data.rpm) else "—"
        telRpm?.setTextColor(when { !live -> theme.subText; (data.rpm ?: 0.0) > 6000 -> DwTokens.DANGER; else -> theme.text })
        telGear?.text = if (live) data.gear else "—"
        telGear?.setTextColor(if (live) theme.text else theme.subText)
        telCoolant?.text = if (live && data.coolantC != null) "%.0f°C".format(data.coolantC) else "—"
        telCoolant?.setTextColor(when {
            live && (data.coolantC ?: 0.0) > 105 -> DwTokens.DANGER
            live && (data.coolantC ?: 0.0) > 98 -> DwTokens.WARN
            else -> if (live) theme.text else theme.subText
        })
        telVoltage?.text = if (live && data.voltage != null) "%.1f V".format(data.voltage) else "—"
        telVoltage?.setTextColor(when {
            live && data.voltage != null && (data.voltage < 11.8 || data.voltage > 15.2) -> DwTokens.DANGER
            live && data.voltage != null && data.voltage < 12.4 -> DwTokens.WARN
            else -> if (live) theme.text else theme.subText
        })
        telFuel?.text = if (live && data.fuelPct != null) "%.0f%%".format(data.fuelPct) else "—"
        telFuel?.setTextColor(
            when { !live -> theme.subText; data.fuelPct != null && data.fuelPct < 15 -> DwTokens.WARN; else -> theme.text })
        obdStats?.text = when (data.state) {
            ObdState.LIVE -> "OBD · Live"
            ObdState.DEMO -> "OBD · Demo"
            ObdState.SEARCHING -> "OBD · Connecting"
            ObdState.WAITING_IGNITION -> "OBD · Ignition?"
            ObdState.BLUETOOTH_OFF -> "OBD · Bluetooth off"
            ObdState.NO_PERMISSION -> "OBD · Permission"
            ObdState.DISCONNECTED -> "OBD · Reconnecting"
            ObdState.NO_ADAPTER -> "OBD"
        }
        obdStats?.setTextColor(if (live) theme.text else theme.subText)
    }

    // ---------------- Actions ----------------

    private fun openNavigation() {
        // Full-screen in-app map first (always works); long-press style
        // external nav is offered inside MapActivity.
        startActivity(Intent(this, MapActivity::class.java))
    }

    private fun openProjection(carplay: Boolean) {
        // Assigned opening activity wins (single-app receivers like
        // ApplePlay); fallback is the package launch intent.
        val assigned = if (carplay) prefs.carplayComponent else prefs.aaComponent
        if (Apps.launchComponent(this, assigned)) return
        val target = Apps.projectionTarget(this, prefs, carplay)
        // Verified iMotor auto-map: .Carplay / .AndroidAuto defaults.
        if (Apps.launchComponent(this,
                Apps.defaultComponent(this, target, carplay))) return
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
            setBackgroundColor(0xFF030506.toInt())
            isClickable = true
            setOnClickListener { dismissGreeting() }
        }
        // Full-bleed photoreal hero, edges melting into black
        val car = CarView(this).apply {
            bodyStyle = prefs.bodyStyle
            carColor = prefs.carColor
            darkBg = true
            accent = this@MainActivity.accent
            photo = if (prefs.carSource == "photo") Photos.loadCar(this@MainActivity) else null
        }
        // Aurora sweep behind the feathered car (v1.3.7): the top
        // of the greeting is designed, not a void.
        car.widthFraction = 0.94f
        car.offsetYFraction = -0.03f
        overlay.addView(car, FrameLayout.LayoutParams(-1, -1))
        // Aurora over the plate (v1.4.1 P0, as home): one field
        // across backdrop + paint, no plate rectangle.
        overlay.addView(BlobAuroraView(this, accent, alphaScale = 0.58f).apply {
            intensity = 0.95f
            colors = listOf(0xFF14C8B4.toInt(), 0xFF7C6FE0.toInt(),
                0xFF2DD4BF.toInt(), 0xFF8B5CF6.toInt(), 0xFF14C8B4.toInt())
        }, FrameLayout.LayoutParams(-1, -1))
        // Aurora floor pool under the car (v1.3.8) — designed
        // ground, not black void.
        overlay.addView(View(this).apply {
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP,
                intArrayOf(0x5922D3EE.toInt(), 0x1F7C6FE0.toInt(), 0x00000000))
        }, FrameLayout.LayoutParams(-1, Ui.dp(this, 190f)).apply {
            gravity = Gravity.BOTTOM
        })
        // Integrated top lockup: logo + wordmark left, clock right.
        val lockup = Ui.row(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@MainActivity, 52f), Ui.dp(this@MainActivity, 34f),
                Ui.dp(this@MainActivity, 52f), 0)
        }
        // Brand lockup first (alhaj): make emblem + wordmark appear
        // at startup like a factory welcome. Initial-in-ring only —
        // no bundled trademark artwork; uploaded logo wins if set.
        val make = prefs.carMake
        if (prefs.logoStyle != "none") {
            lockup.addView(LogoView(this).apply {
                style = if (prefs.logoStyle == "photo") "photo" else "initials"
                initials = if (make.isNotBlank()) Brands.emblemInitial(make) else initials()
                accent = this@MainActivity.accent
                photo = if (prefs.logoStyle == "photo") Photos.loadLogo(this@MainActivity) else null
                layoutParams = LinearLayout.LayoutParams(
                    Ui.dp(this@MainActivity, 54f), Ui.dp(this@MainActivity, 54f))
            })
            lockup.addView(Ui.spacer(this, 14f))
        }
        lockup.addView(Ui.text(this,
            if (make.isNotBlank()) make.uppercase() else "DriveWelcome",
            24f, theme.text, Ui.FONT_MED, letterSpacing = 0.14f))
        lockup.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        lockup.addView(Ui.text(this,
            SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date()),
            30f, theme.text, Ui.FONT_NUM, Gravity.END))
        overlay.addView(lockup, FrameLayout.LayoutParams(-1, -2))
        // Cinematic scrims: top for logo, bottom for typography
        overlay.addView(View(this).apply {
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xB3000000.toInt(), 0x00000000, 0x00000000, 0xD9000000.toInt()))
        }, FrameLayout.LayoutParams(-1, -1))

        val col = Ui.col(this).apply {
            gravity = Gravity.BOTTOM
            setPadding(Ui.dp(this@MainActivity, 52f), Ui.dp(this@MainActivity, 30f),
                Ui.dp(this@MainActivity, 52f), Ui.dp(this@MainActivity, 40f))
        }
        // Logo integrated with the greeting line (v1.3.7), not an
        // orphan floating above it.
        val greetRow = Ui.row(this).apply { gravity = Gravity.CENTER_VERTICAL }
        // One logo only (v1.3.8): the top lockup carries it.
        greetRow.addView(Ui.text(this,
            Brands.welcomeLine(prefs.ownerName, prefs.carMake), 58f,
            0xFFF4F7FB.toInt(), Ui.FONT_DISPLAY))
        col.addView(greetRow)
        if (prefs.carName.isNotBlank()) {
            col.addView(Ui.spacer(this, 0f, 6f))
            col.addView(Ui.text(this, prefs.carName.uppercase(), 13f, theme.subText,
                Ui.FONT_MED, letterSpacing = 0.26f))
        }
        col.addView(Ui.spacer(this, 0f, 10f))
        col.addView(Ui.text(this, "Have a safe drive", 17f, 0xFFB7C2CF.toInt()))
        overlay.addView(col, FrameLayout.LayoutParams(-1, -1))

        overlay.alpha = 0f
        root.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        greetingOverlay = overlay
        overlay.animate().alpha(1f).setDuration(450).start()
        val kids = (0 until col.childCount).map { col.getChildAt(it) }
        Ui.enterStagger(kids, baseDelayMs = 120)

        if (playSound) {
            val g = greeter ?: Greeter(this).also { greeter = it }
            if (prefs.welcomeSoundUri != null) {
                g.playCustomSound(prefs.welcomeSoundUri)
            } else if (prefs.voiceGreeting) {
                g.speak(Brands.spokenLine(prefs.ownerName, prefs.carMake,
                    listOf(prefs.carModel, prefs.carVariant)
                        .filter { it.isNotBlank() }.joinToString(" ")))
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
