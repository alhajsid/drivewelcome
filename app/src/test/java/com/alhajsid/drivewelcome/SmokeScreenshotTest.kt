package com.alhajsid.drivewelcome

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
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
 * with the real Android graphics stack and walks every screen.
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

    private fun allText(root: View, into: MutableList<String> = mutableListOf()): List<String> {
        if (root is TextView) root.text?.toString()?.let { if (it.isNotBlank()) into.add(it) }
        if (root is ViewGroup) for (i in 0 until root.childCount) allText(root.getChildAt(i), into)
        return into
    }

    private fun seedCarPhoto() {
        val bmp = Bitmap.createBitmap(1200, 560, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Color.rgb(30, 41, 59); c.drawRect(0f, 0f, 1200f, 560f, p)
        p.color = Color.rgb(220, 38, 38)
        c.drawRoundRect(150f, 260f, 1050f, 420f, 60f, 60f, p)
        c.drawRoundRect(380f, 150f, 820f, 300f, 60f, 60f, p)
        p.color = Color.rgb(15, 23, 42)
        c.drawCircle(330f, 430f, 72f, p); c.drawCircle(880f, 430f, 72f, p)
        p.color = Color.rgb(203, 213, 225)
        c.drawCircle(330f, 430f, 36f, p); c.drawCircle(880f, 430f, 36f, p)
        val bytes = java.io.ByteArrayOutputStream().also {
            bmp.compress(Bitmap.CompressFormat.JPEG, 92, it)
        }.toByteArray()
        assertTrue(Photos.saveCarFromBytes(RuntimeEnvironment.getApplication(), bytes))
    }

    @Test fun smokeWalk() {
        val p = prefs()
        // ---- 1. Clean first run: setup wizard ----
        p.setupDone = false
        p.ownerName = ""; p.carName = ""
        p.themeVariant = "aurora"; p.carSource = "library"; p.demoMode = false
        var setup = Robolectric.buildActivity(SetupActivity::class.java).setup()
        shoot(setup.get(), "01-setup-identity")
        // Type name + car like a user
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

        // Finish setup state as the wizard would save it
        p.ownerName = "Alhaj"; p.carName = "Nissan Micra XV"
        p.bodyStyle = "hatch"; p.carColor = 0xFFC0C6CE.toInt()
        p.setupDone = true; p.greetingEnabled = true; p.voiceGreeting = false

        // ---- 2. Home in all three whole-layout themes ----
        for (theme in listOf("aurora", "sport", "studio")) {
            p.themeVariant = theme
            p.demoMode = theme == "sport"
            ObdEngine.stopFully()
            val c = Robolectric.buildActivity(MainActivity::class.java).setup()
            settle()
            shoot(c.get(), "06-home-$theme")
            val texts = allText(c.get().window.decorView)
            assertTrue("home shows owner name ($theme): $texts",
                texts.any { it.contains("Alhaj") })
            c.pause().stop().destroy()
        }
        p.demoMode = false
        ObdEngine.stopFully()

        // ---- 3. Greeting splash ----
        p.themeVariant = "aurora"
        val home = Robolectric.buildActivity(MainActivity::class.java).setup()
        settle()
        home.get().showGreeting(playSound = false)
        settle()
        shoot(home.get(), "07-greeting-splash")
        val greetTexts = allText(home.get().window.decorView)
        assertTrue("greeting shows name: $greetTexts",
            greetTexts.any { it.contains("Alhaj") })
        home.pause().stop().destroy()

        // ---- 4. Car library styles + colours (settings) ----
        val settings = Robolectric.buildActivity(SettingsActivity::class.java).setup()
        settle()
        shoot(settings.get(), "08-settings-top")
        settings.pause().stop().destroy()

        // ---- 5. Gauges with demo OBD ----
        p.demoMode = true
        ObdEngine.stopFully()
        val gauges = Robolectric.buildActivity(GaugesActivity::class.java).setup()
        settle()
        shoot(gauges.get(), "09-gauges-demo")
        gauges.pause().stop().destroy()
        p.demoMode = false
        ObdEngine.stopFully()

        // ---- 6. Drawer, music, map, QR upload, OBD setup, picker ----
        val drawer = Robolectric.buildActivity(DrawerActivity::class.java).setup()
        settle()
        shoot(drawer.get(), "10-app-drawer")
        drawer.pause().stop().destroy()

        val music = Robolectric.buildActivity(MusicActivity::class.java).setup()
        settle()
        shoot(music.get(), "11-music")
        music.pause().stop().destroy()

        val map = Robolectric.buildActivity(MapActivity::class.java).setup()
        settle()
        shoot(map.get(), "12-map-fullscreen")
        map.pause().stop().destroy()

        val qr = Robolectric.buildActivity(PhotoUploadActivity::class.java).setup()
        settle()
        shoot(qr.get(), "13-photo-qr-upload")
        qr.pause().stop().destroy()

        val obd = Robolectric.buildActivity(ObdSetupActivity::class.java).setup()
        settle()
        shoot(obd.get(), "14-obd-setup")
        obd.pause().stop().destroy()

        val picker = Robolectric.buildActivity(AppPickerActivity::class.java).setup()
        settle()
        shoot(picker.get(), "15-projection-picker")
        picker.pause().stop().destroy()

        // ---- 7. Own car photo on home ----
        seedCarPhoto()
        p.carSource = "photo"
        p.themeVariant = "aurora"
        val photoHome = Robolectric.buildActivity(MainActivity::class.java).setup()
        settle()
        shoot(photoHome.get(), "16-home-car-photo")
        photoHome.pause().stop().destroy()
        p.carSource = "library"

        // ---- 8. Display scale extremes on home ----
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

        // ---- 9. Every body style renders ----
        for (style in listOf("sedan", "hatch", "suv", "coupe", "pickup", "wagon")) {
            p.bodyStyle = style
            p.carColor = when (style) {
                "suv" -> 0xFF111827.toInt()
                "coupe" -> 0xFFDC2626.toInt()
                "pickup" -> 0xFFF8FAFC.toInt()
                else -> 0xFFC0C6CE.toInt()
            }
            val c = Robolectric.buildActivity(MainActivity::class.java).setup()
            settle()
            shoot(c.get(), "19-home-body-$style")
            c.pause().stop().destroy()
        }
        println("SMOKE_WALK_DONE")
    }
}
