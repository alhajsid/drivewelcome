package com.alhajsid.drivewelcome

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import com.alhajsid.drivewelcome.obd.ObdEngine
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/**
 * Clean-install user-style smoke walk rendered with Robolectric native
 * graphics at head-unit size (1280x720 landscape). This sandbox has no
 * KVM, so the x86 emulator cannot boot; this renders the real activities
 * with the real Android graphics stack and walks every screen/sub-state:
 * setup, home themes (Micra body), greeting, settings (top/middle/bottom),
 * gauges, drawer (seeded apps), music library tabs + album drill +
 * now-playing + queue + equalizer (seeded songs), map, QR upload, OBD
 * setup, projection picker, own-photo home, display-scale extremes and
 * every body style.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1280dp-h720dp-land-mdpi")
class SmokeScreenshotTest {

    private val outDir = File(
        System.getProperty("smoke.out.dir")
            ?: "/home/hatch/workspace/drivewelcome/play-store/screenshots-raw",
    ).apply { mkdirs() }

    private fun shoot(activity: Activity, name: String, w: Int = 1280, h: Int = 720) {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val decor = activity.window.decorView
        decor.measure(
            View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
        )
        decor.layout(0, 0, w, h)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        decor.draw(Canvas(bmp))
        FileOutputStream(File(outDir, "$name.png")).use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        println("SMOKE_SHOT $name")
    }

    private fun prefs() = Prefs(RuntimeEnvironment.getApplication())

    private fun settle() {
        repeat(3) {
            Thread.sleep(250)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun findButton(root: View, text: String): Button? {
        if (root is Button && root.text?.toString() == text) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                findButton(root.getChildAt(i), text)?.let { return it }
            }
        }
        return null
    }

    /** First TextView with exactly this text (tabs/chips are TextViews). */
    private fun findText(root: View, text: String): TextView? {
        if (root is TextView && root.text?.toString() == text) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                findText(root.getChildAt(i), text)?.let { return it }
            }
        }
        return null
    }

    private fun findByDescription(root: View, description: String): View? {
        if (root.contentDescription?.toString() == description) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                findByDescription(root.getChildAt(i), description)?.let { return it }
            }
        }
        return null
    }

    private fun <T : View> findFirst(root: View, type: Class<T>): T? {
        if (type.isInstance(root)) return type.cast(root)
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                findFirst(root.getChildAt(i), type)?.let { return it }
            }
        }
        return null
    }

    private fun allText(root: View, into: MutableList<String> = mutableListOf()): List<String> {
        if (root is TextView) root.text?.toString()?.let { if (it.isNotBlank()) into.add(it) }
        if (root is ViewGroup) for (i in 0 until root.childCount) allText(root.getChildAt(i), into)
        return into
    }

    /** Poll (background threads render drawer/library) until text appears. */
    private fun waitForText(activity: Activity, text: String, timeoutMs: Long = 6_000): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (allText(activity.window.decorView).any { it.contains(text) }) return true
            Thread.sleep(200)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        return allText(activity.window.decorView).any { it.contains(text) }
    }

    /**
     * Own-photo seed that looks like a real car photo: the actual Micra
     * CarView render composited onto a dusk-gradient backdrop with a
     * ground plane, instead of a flat red blob.
     */
    private fun seedCarPhoto() {
        val app = RuntimeEnvironment.getApplication()
        val bmp = Bitmap.createBitmap(1400, 720, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        // Dusk sky
        p.shader = LinearGradient(
            0f, 0f, 0f, 720f,
            intArrayOf(
                Color.rgb(6, 24, 34), Color.rgb(10, 62, 72),
                Color.rgb(32, 120, 110), Color.rgb(10, 22, 26),
            ),
            floatArrayOf(0f, 0.55f, 0.76f, 1f),
            Shader.TileMode.CLAMP,
        )
        c.drawRect(0f, 0f, 1400f, 720f, p)
        p.shader = null
        // Distant skyline silhouette
        p.color = Color.argb(150, 6, 10, 22)
        val skyline = floatArrayOf(
            0f, 470f, 120f, 470f, 120f, 410f, 210f, 410f, 210f, 455f,
            330f, 455f, 330f, 380f, 430f, 380f, 430f, 470f, 1400f, 470f,
            1400f, 720f, 0f, 720f,
        )
        val path = android.graphics.Path().apply {
            moveTo(skyline[0], skyline[1])
            var i = 2
            while (i < skyline.size) { lineTo(skyline[i], skyline[i + 1]); i += 2 }
            close()
        }
        c.drawPath(path, p)
        // Ground plane
        p.shader = LinearGradient(
            0f, 540f, 0f, 720f,
            Color.rgb(16, 22, 38), Color.rgb(4, 6, 12), Shader.TileMode.CLAMP,
        )
        c.drawRect(0f, 540f, 1400f, 720f, p)
        p.shader = null
        // Warm glow behind the car
        p.shader = RadialGradient(
            700f, 430f, 620f,
            Color.argb(110, 45, 212, 191), Color.argb(0, 45, 212, 191),
            Shader.TileMode.CLAMP,
        )
        c.drawRect(0f, 0f, 1400f, 720f, p)
        p.shader = null
        // The real Micra render
        val car = CarView(app).apply {
            bodyStyle = "micra" // his car photo; label stays Nissan Micra XV
            carColor = 0xFFC0C6CE.toInt()
            darkBg = true
            accent = prefs().accentColor
        }
        car.measure(
            View.MeasureSpec.makeMeasureSpec(1260, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(504, View.MeasureSpec.EXACTLY),
        )
        car.layout(0, 0, 1260, 504)
        c.save()
        c.translate(70f, 150f)
        car.draw(c)
        c.restore()
        val bytes = java.io.ByteArrayOutputStream().also {
            bmp.compress(Bitmap.CompressFormat.JPEG, 92, it)
        }.toByteArray()
        assertTrue(Photos.saveCarFromBytes(app, bytes))
    }

    /**
     * Seed the shadow PackageManager with a realistic head-unit app set so
     * the drawer (and projection picker) render populated. Non-system
     * packages are listed by Apps.allApps even without a launcher entry.
     */
    private fun seedFakeApps() {
        val app = RuntimeEnvironment.getApplication()
        val shadowPm = Shadows.shadowOf(app.packageManager)
        val fakeApps = listOf(
            "Maps" to "com.google.android.apps.maps",
            "YouTube Music" to "com.google.android.apps.youtube.music",
            "Spotify" to "com.spotify.music",
            "WhatsApp" to "com.whatsapp",
            "Chrome" to "com.android.chrome",
            "Play Store" to "com.android.vending",
            "Camera" to "com.android.camera2",
            "Gallery" to "com.android.gallery3d",
            "Phone" to "com.android.dialer",
            "FM Radio" to "com.android.fmradio",
            "Files" to "com.android.documentsui",
            "Settings" to "com.android.settings",
            "Android Auto" to "com.google.android.projection.gearhead",
            "CarPlay Link" to "com.zlink.carplay",
            "ApplePlay" to "com.imotor.phoneconnect",
        )
        for ((label, pkg) in fakeApps) {
            runCatching {
                val ai = ApplicationInfo().apply {
                    packageName = pkg
                    name = "$pkg.MainActivity"
                    nonLocalizedLabel = label
                    enabled = true
                    flags = 0 // user app: always listed by Apps.allApps
                }
                val pi = PackageInfo().apply {
                    packageName = pkg
                    applicationInfo = ai
                    if (pkg == "com.imotor.phoneconnect") {
                        activities = arrayOf(
                            "Carplay" to "com.imotor.phoneconnect.Carplay",
                            "AndroidAuto" to "com.imotor.phoneconnect.AndroidAuto",
                            "AndroidLink" to "com.imotor.phoneconnect.AndroidLink",
                            "Airplay" to "com.imotor.phoneconnect.Airplay",
                        ).map { (actLabel, cls) ->
                            android.content.pm.ActivityInfo().apply {
                                packageName = pkg; name = cls; exported = true
                                nonLocalizedLabel = actLabel
                                applicationInfo = ai
                            }
                        }.toTypedArray()
                    }
                }
                shadowPm.addPackage(pi)
            }.onFailure { println("SMOKE_NOTE seedFakeApps $pkg failed: $it") }
        }
    }

    // MusicEngine state has private setters (real state comes from a
    // MediaStore scan, empty under Robolectric), so seed by reflection.
    private fun setEngineField(name: String, value: Any?) {
        val field = MusicEngine::class.java.getDeclaredField(name)
        field.isAccessible = true
        field.set(MusicEngine, value)
    }

    private fun setEngineFieldQuietly(name: String, value: Any?) {
        runCatching { setEngineField(name, value) }
            .onFailure { println("SMOKE_NOTE MusicEngine.$name not seeded: $it") }
    }

    /**
     * Populate MusicEngine with a realistic 12-song library: songs, queue,
     * current track (Kesariya, mid-play), play order, EQ preset, plus
     * favourites/recents in the engine's own prefs file
     * ("drivewelcome_music", keys "favorites"/"recents" — see MusicEngine).
     * Album art is pre-warmed synchronously so rows/now-playing show the
     * generated placeholder art instead of the generic tile.
     */
    private fun seedMusicLibrary() {
        val app = RuntimeEnvironment.getApplication()
        fun song(
            id: Long, title: String, artist: String, album: String,
            folder: String, durationMs: Long, albumId: Long, addedDaysAgo: Long,
        ) = Song(
            title = title, artist = artist,
            uri = Uri.parse("content://media/external/audio/media/$id"),
            durationMs = durationMs, album = album, albumId = albumId,
            folder = folder,
            dateAddedSec = 1_767_225_600L - addedDaysAgo * 86_400L,
        )
        val songs = listOf(
            song(1001, "Tum Hi Ho", "Arijit Singh", "Aashiqui 2", "Music/Bollywood", 262_000, 501, 2),
            song(1002, "Kesariya", "Arijit Singh", "Brahmastra", "Music/Bollywood", 268_000, 502, 5),
            song(1003, "Raataan Lambiyan", "Jubin Nautiyal", "Shershaah", "Music/Bollywood", 230_000, 503, 9),
            song(1004, "Agar Tum Saath Ho", "Alka Yagnik, Arijit Singh", "Tamasha", "Music/Bollywood", 341_000, 504, 14),
            song(1005, "Chaiyya Chaiyya", "Sukhwinder Singh", "Dil Se", "Music/Classics", 414_000, 505, 21),
            song(1006, "Pehla Nasha", "Udit Narayan", "Jo Jeeta Wohi Sikandar", "Music/Classics", 289_000, 506, 30),
            song(1007, "Blinding Lights", "The Weeknd", "After Hours", "Music/English", 200_000, 507, 3),
            song(1008, "Shape of You", "Ed Sheeran", "÷ (Divide)", "Music/English", 233_000, 508, 7),
            song(1009, "Levitating", "Dua Lipa", "Future Nostalgia", "Music/English", 203_000, 509, 11),
            song(1010, "Midnight Drive", "LoFi Beats", "Night Roads", "Music/LoFi", 167_000, 510, 1),
            song(1011, "Highway Rain", "Aarav Mehta", "Monsoon Miles", "Download", 216_000, 511, 4),
            song(1012, "Dil Diyan Gallan", "Atif Aslam", "Tiger Zinda Hai", "Music/Bollywood", 260_000, 512, 17),
        )
        val current = 1 // Kesariya
        setEngineField("songs", songs)
        setEngineField("queue", songs)
        setEngineField("currentIndex", current)
        setEngineField("libraryLoaded", true)
        setEngineFieldQuietly("playOrder", songs.indices.toList())
        setEngineFieldQuietly("orderPos", current)
        setEngineFieldQuietly("isPlaying", true)
        setEngineFieldQuietly("pendingSeekMs", 83_000L) // ~1:23 into the track
        setEngineFieldQuietly("eqPresetName", "Rock")
        setEngineFieldQuietly("eqEnabled", true)
        setEngineFieldQuietly("eqLevelsMb", listOf(500, 200, -100, 200, 500))

        // Favourites + recents (engine reads these from its prefs file).
        val musicPrefs = app.getSharedPreferences("drivewelcome_music", android.content.Context.MODE_PRIVATE)
        musicPrefs.edit()
            .putStringSet("favorites", setOf(songs[0], songs[4], songs[6]).map { it.uri.toString() }.toSet())
            .putString(
                "recents",
                listOf(songs[1], songs[0], songs[10], songs[6]).joinToString("\n") { it.uri.toString() },
            )
            .commit()

        // Pre-warm art cache (row 160px, queue 128px, now-playing 720px).
        val accent = prefs().accentColor
        for (s in songs) {
            runCatching { AlbumArt.load(app, s, 160, accent) }
            runCatching { AlbumArt.load(app, s, 128, accent) }
        }
        runCatching { AlbumArt.load(app, songs[current], 720, accent) }
        runCatching { AlbumArt.load(app, songs[current], 512, accent) }
    }


    /** Seed real cached OSM tiles (z15 home card + z16 map) + GPS fix
     *  so home map card and map screen show a real dark-styled map. */
    private fun seedMapTilesAndLocation() {
        val app = RuntimeEnvironment.getApplication()
        try {
            val dir = java.io.File(app.cacheDir, "tiles").apply { mkdirs() }
            var seeded = 0
            for (z in listOf(15, 16)) {
                val cx = MapView.tileX(MapView.FALLBACK_LON, z).toInt()
                val cy = MapView.tileY(MapView.FALLBACK_LAT, z).toInt()
                for (dy in -2..2) for (dx in -3..3) {
                    val name = "${z}_${cx + dx}_${cy + dy}.png"
                    val res = javaClass.classLoader?.getResourceAsStream("tiles/$name")
                    if (res != null) {
                        res.use { input ->
                            java.io.File(dir, name).writeBytes(input.readBytes())
                        }
                        seeded++
                    }
                }
            }
            println("SMOKE_TILES seeded=$seeded")
        } catch (e: Exception) {
            println("SMOKE_TILES seed failed: $e")
        }
        Shadows.shadowOf(app).grantPermissions(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        )
        runCatching {
            val lm = app.getSystemService(android.content.Context.LOCATION_SERVICE)
                as android.location.LocationManager
            val loc = android.location.Location(android.location.LocationManager.GPS_PROVIDER).apply {
                latitude = MapView.FALLBACK_LAT
                longitude = MapView.FALLBACK_LON
                time = System.currentTimeMillis()
            }
            Shadows.shadowOf(lm).setLastKnownLocation(
                android.location.LocationManager.GPS_PROVIDER, loc)
            Shadows.shadowOf(lm).setLastKnownLocation(
                android.location.LocationManager.NETWORK_PROVIDER, loc)
        }.onFailure { println("SMOKE_NOTE location seed failed: $it") }
    }

    @Test fun smokeWalk() {
        val p = prefs()
        // ---- 1. Clean first run: setup wizard ----
        p.setupDone = false
        p.ownerName = ""; p.carName = ""
        p.themeVariant = "aurora"; p.carSource = "library"; p.demoMode = false
        p.bodyStyle = "micra"
        var setup = Robolectric.buildActivity(SetupActivity::class.java).setup()
        // Type name + car like a user (identity seed consistent
        // with every later screen — v1.3.7 jury)
        val decor = setup.get().window.decorView
        val edits = mutableListOf<android.widget.EditText>()
        fun collect(v: View) {
            if (v is android.widget.EditText) edits.add(v)
            if (v is ViewGroup) for (i in 0 until v.childCount) collect(v.getChildAt(i))
        }
        collect(decor)
        assertTrue("setup has name+car inputs", edits.size >= 2)
        edits[0].setText("Alhaj")
        edits[1].setText("Nissan Micra XV")
        shoot(setup.get(), "01-setup-identity")
        findButton(decor, "Continue")!!.performClick()
        settle()
        shoot(setup.get(), "02-setup-car-look")
        findButton(setup.get().window.decorView, "Continue")!!.performClick()
        settle()
        shoot(setup.get(), "03-setup-logo")
        findButton(setup.get().window.decorView, "Continue")!!.performClick()
        settle()
        shoot(setup.get(), "04-setup-greeting")
        findButton(setup.get().window.decorView, "Continue")!!.performClick()
        settle()
        shoot(setup.get(), "05-setup-permissions")
        setup.pause().stop().destroy()

        // Finish setup state as the wizard would save it (Micra = his car)
        p.ownerName = "Alhaj"; p.carName = "Nissan Micra XV"
        p.bodyStyle = "micra"; p.carColor = 0xFFC0C6CE.toInt()
        p.setupDone = true; p.greetingEnabled = true; p.voiceGreeting = false

        // ---- 2. Home in all three whole-layout themes ----
        // Seed a living home: demo telemetry (numeric speed/RPM/coolant/
        // battery/fuel/gear), music playing, projection apps Ready.
        seedFakeApps()
        seedMusicLibrary()
        seedMapTilesAndLocation()
        p.aaPackage = "com.google.android.projection.gearhead"
        p.carplayPackage = "com.zlink.carplay"
        for (theme in listOf("aurora", "sport", "studio")) {
            p.themeVariant = theme
            p.demoMode = true
            ObdEngine.stopFully()
            val c = Robolectric.buildActivity(MainActivity::class.java).setup()
            settle()
            shoot(c.get(), "06-home-$theme")
            val texts = allText(c.get().window.decorView)
            assertTrue("home shows owner name ($theme): $texts",
                texts.any { it.contains("Alhaj") })
            c.pause().stop().destroy()
        }
        p.demoMode = true
        p.themeVariant = "aurora"

        // ---- 3. Greeting splash (Micra hero) ----
        val home = Robolectric.buildActivity(MainActivity::class.java).setup()
        settle()
        home.get().showGreeting(playSound = false)
        settle()
        shoot(home.get(), "07-greeting-splash")
        val greetTexts = allText(home.get().window.decorView)
        assertTrue("greeting shows name: $greetTexts",
            greetTexts.any { it.contains("Alhaj") })
        home.pause().stop().destroy()

        // ---- 3b. Brand greeting variant: Hyundai Creta owner ----
        p.carMake = "Hyundai"; p.carModel = "Creta"; p.carVariant = "SX"
        p.carName = "Hyundai Creta SX"; p.bodyStyle = "suv"
        val hyundai = Robolectric.buildActivity(MainActivity::class.java).setup()
        settle()
        hyundai.get().showGreeting(playSound = false)
        settle()
        shoot(hyundai.get(), "07b-greeting-hyundai")
        val hyundaiTexts = allText(hyundai.get().window.decorView)
        assertTrue("brand greeting: $hyundaiTexts",
            hyundaiTexts.any { it.contains("Welcome to Hyundai, Alhaj") })
        hyundai.pause().stop().destroy()
        // Restore alhaj's Micra for every later shot.
        p.carMake = "Nissan"; p.carModel = "Micra XV"; p.carVariant = ""
        p.carName = "Nissan Micra XV"; p.bodyStyle = "micra"

        // ---- 4. Settings: top, middle and bottom (scrolled) ----
        val settings = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        settle()
        shoot(settings.get(), "08-settings-top")
        val settingsScroll = findFirst(settings.get().window.decorView, ScrollView::class.java)
        assertTrue("settings has a ScrollView", settingsScroll != null)
        val scrollChild = settingsScroll!!.getChildAt(0)
        val maxScroll = (scrollChild.height - settingsScroll.height).coerceAtLeast(0)
        assertTrue("settings content taller than screen (maxScroll=$maxScroll)", maxScroll > 0)
        // Scroll to section boundaries so no element is sliced
        // under the header in the stills (v1.3.5 jury).
        fun scrollToSection(label: String, dy: Int = 4) {
            val target = findText(settings.get().window.decorView, label)
            assertTrue("settings section '$label' present", target != null)
            var y = 0
            var v: View? = target
            while (v != null && v !== scrollChild) { y += v.top; v = v.parent as? View }
            settingsScroll.scrollTo(0, (y + dy).coerceIn(0, maxScroll))
            settle()
        }
        scrollToSection("WELCOME GREETING", dy = -16)
        shoot(settings.get(), "08b-settings-middle")
        assertTrue("settings scrolled to middle (scrollY=${settingsScroll.scrollY})",
            settingsScroll.scrollY > 0)
        scrollToSection("ACCENT COLOUR", dy = -16)
        shoot(settings.get(), "08c-settings-bottom")
        settings.pause().stop().destroy()

        // ---- 5. Gauges with demo OBD ----
        p.demoMode = true
        ObdEngine.stopFully()
        val gauges = Robolectric.buildActivity(GaugesActivity::class.java).setup()
        settle()
        shoot(gauges.get(), "09-gauges-demo")
        gauges.pause().stop().destroy()
        p.demoMode = true

        // ---- 6. Drawer with seeded apps ----
        seedFakeApps()
        val drawer = Robolectric.buildActivity(DrawerActivity::class.java).setup()
        settle()
        val drawerPopulated = waitForText(drawer.get(), "Maps")
        shoot(drawer.get(), "10-app-drawer")
        // Long-press app options (Uninstall / App info)
        val spotifyCell = findByDescription(drawer.get().window.decorView, "Spotify")
        if (spotifyCell != null) {
            spotifyCell.performLongClick()
            settle()
            shoot(drawer.get(), "10b-drawer-long-press")
        }
        assertTrue("drawer lists seeded apps: ${allText(drawer.get().window.decorView)}",
            drawerPopulated)
        drawer.pause().stop().destroy()

        // ---- 7. Music: seeded library tabs, drill, now-playing, queue, EQ ----
        // Grant audio permission so the library renders populated (not the
        // permission empty-state). MusicActivity kicks off a MediaStore
        // scan on create which would overwrite seeded songs with the empty
        // Robolectric library, so seed only after that scan has finished
        // (libraryLoaded), then tap a tab to force a refresh.
        val app = RuntimeEnvironment.getApplication()
        Shadows.shadowOf(app).grantPermissions(
            MusicEngine.requiredPermission(),
            Manifest.permission.READ_EXTERNAL_STORAGE,
        )
        assertTrue("audio permission granted for music shots",
            MusicEngine.hasPermission(app))

        val music = Robolectric.buildActivity(MusicActivity::class.java).setup()
        settle()
        val scanDeadline = System.currentTimeMillis() + 6_000
        while (!MusicEngine.libraryLoaded && System.currentTimeMillis() < scanDeadline) {
            Thread.sleep(200)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }
        settle() // let the scan callback land before seeding over it
        seedMusicLibrary()

        fun tapMusicTab(label: String) {
            val chip = findText(music.get().window.decorView, label)
            assertTrue("music tab '$label' present", chip != null)
            chip!!.performClick()
            settle()
        }

        tapMusicTab("Songs")
        shoot(music.get(), "11-music-library-songs")
        val songTexts = allText(music.get().window.decorView)
        assertTrue("music library lists seeded songs: $songTexts",
            songTexts.any { it.contains("Tum Hi Ho") } &&
                songTexts.any { it.contains("12 songs") })

        tapMusicTab("Albums")
        shoot(music.get(), "11b-music-albums")
        val albumTexts = allText(music.get().window.decorView)
        assertTrue("albums tab lists seeded albums: $albumTexts",
            albumTexts.any { it.contains("Aashiqui 2") })

        // Drill into the first album row.
        val albumList = findFirst(music.get().window.decorView, ListView::class.java)
        assertTrue("album list present with rows",
            albumList != null && albumList.childCount > 0)
        albumList!!.performItemClick(albumList.getChildAt(0), 0, 0L)
        settle()
        shoot(music.get(), "11c-music-album-drill")

        tapMusicTab("Artists")
        shoot(music.get(), "11d-music-artists")

        tapMusicTab("Folders")
        shoot(music.get(), "11e-music-folders")

        tapMusicTab("Favourites")
        shoot(music.get(), "11f-music-favourites")

        tapMusicTab("Recent")
        shoot(music.get(), "11g-music-recent")
        music.pause().stop().destroy()

        // Now playing (queue/current survive the create-time rescan: the
        // engine keeps the queue and re-anchors the index).
        val nowIntent = Intent(app, MusicActivity::class.java)
            .putExtra(MusicActivity.EXTRA_TAB, "now")
        val nowPlaying = Robolectric.buildActivity(MusicActivity::class.java, nowIntent).setup()
        settle()
        shoot(nowPlaying.get(), "11h-music-now-playing")
        val nowTexts = allText(nowPlaying.get().window.decorView)
        assertTrue("now-playing shows current song: $nowTexts",
            nowTexts.any { it.contains("Kesariya") })

        // Up-next queue overlay.
        val queueButton = findByDescription(nowPlaying.get().window.decorView, "Up next queue")
        assertTrue("queue button present", queueButton != null)
        queueButton!!.performClick()
        settle()
        shoot(nowPlaying.get(), "11i-music-queue")
        val queueTexts = allText(nowPlaying.get().window.decorView)
        assertTrue("queue overlay open: $queueTexts",
            queueTexts.any { it.contains("Up next") } &&
                queueTexts.any { it.contains("Raataan Lambiyan") })
        nowPlaying.pause().stop().destroy()

        // Equalizer (Rock preset seeded).
        val eqIntent = Intent(app, MusicActivity::class.java)
            .putExtra(MusicActivity.EXTRA_TAB, "eq")
        val equalizer = Robolectric.buildActivity(MusicActivity::class.java, eqIntent).setup()
        settle()
        shoot(equalizer.get(), "11j-music-equalizer")
        val eqTexts = allText(equalizer.get().window.decorView)
        assertTrue("equalizer shows Rock preset: $eqTexts",
            eqTexts.any { it.contains("Equalizer") } &&
                eqTexts.any { it.contains("Preset: Rock") })
        equalizer.pause().stop().destroy()

        // Restore seeded library (create-time rescans emptied `songs`) so
        // the remaining home shots show the now-playing track too.
        seedMusicLibrary()

        // ---- 8. Map, QR upload, OBD setup, projection picker ----
        seedMapTilesAndLocation()
        val map = Robolectric.buildActivity(MapActivity::class.java).setup()
        // Give the tile executor time to decode seeded cached tiles
        repeat(8) { Thread.sleep(500); Shadows.shadowOf(Looper.getMainLooper()).idle() }
        shoot(map.get(), "12-map-fullscreen")
        map.pause().stop().destroy()

        // Seed Wi-Fi on: a real QR for a LAN upload URL renders.
        PhotoUploadActivity.testOverrideUrl = "http://192.168.1.42:8765/u/a1b2c3d4e5f6"
        val qr = Robolectric.buildActivity(PhotoUploadActivity::class.java).setup()
        settle()
        shoot(qr.get(), "13-photo-qr-upload")
        qr.pause().stop().destroy()
        PhotoUploadActivity.testOverrideUrl = null

        val obd = Robolectric.buildActivity(ObdSetupActivity::class.java).setup()
        settle()
        shoot(obd.get(), "14-obd-setup")
        obd.pause().stop().destroy()

        val picker = Robolectric.buildActivity(AppPickerActivity::class.java).setup()
        settle()
        waitForText(picker.get(), "Maps")
        shoot(picker.get(), "15-projection-picker")
        // Step 2: tap ApplePlay -> choose its inner screens
        val applePlayRow = findText(picker.get().window.decorView, "ApplePlay")
        var step2Shown = false
        if (applePlayRow != null) {
            var v: View? = applePlayRow
            while (v != null && !v.hasOnClickListeners()) v = v.parent as? View
            v?.performClick()
            settle()
            step2Shown = allText(picker.get().window.decorView)
                .any { it.contains("STEP 2") }
            shoot(picker.get(), "15b-picker-step2-activities")
        }
        println("SMOKE_NOTE picker step2 shown=$step2Shown")
        picker.pause().stop().destroy()

        // Make-your-own-car-render flow (prompt + upload preview)
        val render = Robolectric.buildActivity(RenderPromptActivity::class.java).setup()
        settle()
        shoot(render.get(), "20-make-your-own-render")
        val renderTexts = allText(render.get().window.decorView)
        assertTrue("render prompt visible: $renderTexts",
            renderTexts.any { it.contains("Photorealistic studio render") })
        render.pause().stop().destroy()

        // ---- 9. Own car photo on home (Micra render as the photo) ----
        p.demoMode = true
        seedMusicLibrary()
        seedCarPhoto()
        p.carSource = "photo"
        p.themeVariant = "aurora"
        val photoHome = Robolectric.buildActivity(MainActivity::class.java).setup()
        settle()
        shoot(photoHome.get(), "16-home-car-photo")
        photoHome.pause().stop().destroy()
        p.carSource = "library"
        p.bodyStyle = "micra"

        // ---- 10. Display scale extremes on home ----
        p.uiScalePercent = 130
        val big = Robolectric.buildActivity(MainActivity::class.java).setup()
        settle()
        shoot(big.get(), "17-home-scale-130")
        big.pause().stop().destroy()
        p.uiScalePercent = 80
        val small = Robolectric.buildActivity(MainActivity::class.java).setup()
        settle()
        shoot(small.get(), "18-home-scale-80")
        small.pause().stop().destroy()
        p.uiScalePercent = 100

        // ---- 11. Every body style renders (Micra first) ----
        for (style in listOf("micra", "sedan", "hatch", "suv", "coupe", "pickup", "wagon")) {
            p.bodyStyle = style
            // Silver for every body (normalised set) and the header
            // name matches the selected body.
            p.carColor = 0xFFC0C6CE.toInt()
            p.carName = when (style) {
                "micra" -> "Nissan Micra XV"
                "hatch" -> "Hatchback"
                "suv" -> "SUV"
                else -> style.replaceFirstChar { it.uppercase() }
            }
            val c = Robolectric.buildActivity(MainActivity::class.java).setup()
            settle()
            shoot(c.get(), "19-home-body-$style")
            c.pause().stop().destroy()
        }
        p.bodyStyle = "micra"; p.carName = "Nissan Micra XV"
        println("SMOKE_WALK_DONE")
    }
}
