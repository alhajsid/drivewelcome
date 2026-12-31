package com.alhajsid.drivewelcome

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** Full-screen navigation map (OSM) + hand-off to a nav app. */
class MapActivity : BaseActivity() {
    private var mapView: MapView? = null
    private var statusText: TextView? = null
    private var speedText: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = rootLayout()
        mapView = MapView(this).apply {
            theme = this@MapActivity.theme
            accent = this@MapActivity.accent
            zoom = 16
            interactive = true
            onFixChanged = { updateStatus() }
        }
        root.addView(mapView, FrameLayout.LayoutParams(-1, -1))
        // Solid glass header scrim: chrome stays legible over any map.
        root.addView(android.view.View(this).apply {
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xE6050A0F.toInt(), 0xB3050A0F.toInt(), 0x00050A0F))
        }, FrameLayout.LayoutParams(-1, Ui.dp(this, 150f)))
        root.addView(android.view.View(this).apply {
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP,
                intArrayOf(0xCC050A0F.toInt(), 0x00050A0F))
        }, FrameLayout.LayoutParams(-1, Ui.dp(this, 140f)).apply {
            gravity = Gravity.BOTTOM
        })

        // Top bar
        val top = Ui.row(this).apply {
            setPadding(Ui.dp(this@MapActivity, 28f), Ui.dp(this@MapActivity, 22f),
                Ui.dp(this@MapActivity, 28f), 0)
        }
        val back = Ui.text(this, "‹", 34f, theme.text, Ui.FONT_LIGHT, Gravity.CENTER).apply {
            background = Ui.pill(this@MapActivity, 0xB30A121A.toInt(),
                Themes.withAlpha(theme.text, 70))
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@MapActivity, 52f), Ui.dp(this@MapActivity, 52f))
            setOnClickListener { finish() }
            contentDescription = "Back"
        }
        top.addView(back)
        top.addView(Ui.spacer(this, 14f))
        // One chrome language (v1.3.6): back + search pills, place
        // name as quiet text — no competing status card.
        val statusCard = Ui.col(this).apply {
            setPadding(Ui.dp(this@MapActivity, 4f), Ui.dp(this@MapActivity, 4f),
                Ui.dp(this@MapActivity, 4f), Ui.dp(this@MapActivity, 4f))
        }
        statusCard.addView(Ui.text(this, "Navigation", 18f, theme.text, Ui.FONT_MED))
        statusText = Ui.text(this, "Finding your location…", 13f, theme.subText)
        statusCard.addView(statusText)
        top.addView(statusCard)
        top.addView(Ui.spacer(this, 14f))
        // Search pill (opens nav app search)
        val search = Ui.row(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.pill(this@MapActivity, 0xB30A121A.toInt(),
                Themes.withAlpha(theme.text, 70))
            setPadding(Ui.dp(this@MapActivity, 20f), Ui.dp(this@MapActivity, 14f),
                Ui.dp(this@MapActivity, 24f), Ui.dp(this@MapActivity, 14f))
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@MapActivity, 380f), -2)
            isClickable = true
            contentDescription = "Search destination"
            Ui.pressable(this)
            setOnClickListener { openExternalNav(Apps.navigationTarget(this@MapActivity)) }
        }
        search.addView(IconView(this).apply {
            icon = "search"; tint = theme.subText
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@MapActivity, 26f), Ui.dp(this@MapActivity, 26f))
        })
        search.addView(Ui.spacer(this, 12f))
        search.addView(Ui.text(this, "Search destination", 16f, theme.subText))
        top.addView(search)
        root.addView(top, FrameLayout.LayoutParams(-1, -2))

        // Minimal controls (v1.3.7): one grouped hairline column.
        val controls = Ui.col(this).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            background = Ui.glass(this@MapActivity, theme, 18f).apply {
                setColor(0xB30A121A.toInt()) }
            setPadding(Ui.dp(this@MapActivity, 4f), Ui.dp(this@MapActivity, 4f),
                Ui.dp(this@MapActivity, 4f), Ui.dp(this@MapActivity, 4f))
        }
        controls.addView(mapButton("+", "Zoom in") { mapView?.zoom = (mapView?.zoom ?: 16) + 1 })
        controls.addView(mapButton("−", "Zoom out") { mapView?.zoom = (mapView?.zoom ?: 16) - 1 })
        controls.addView(mapButton("◎", "Recenter, north up") { mapView?.recenter() })
        root.addView(controls, FrameLayout.LayoutParams(-2, -2).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            marginEnd = Ui.dp(this@MapActivity, 28f)
        })

        // Destination / next-turn card hierarchy (v1.3.8):
        // arrow + destination state left, speed + nav action right.
        // No fabricated ETA — routing lives in the nav app.
        val bottom = Ui.row(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dp(this@MapActivity, 28f), 0, Ui.dp(this@MapActivity, 28f),
                Ui.dp(this@MapActivity, 24f))
        }
        val destCard = Ui.row(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = Ui.glass(this@MapActivity, theme, 20f).apply {
                setColor(0xD90A121A.toInt()) }
            setPadding(Ui.dp(this@MapActivity, 20f), Ui.dp(this@MapActivity, 16f),
                Ui.dp(this@MapActivity, 24f), Ui.dp(this@MapActivity, 16f))
            isClickable = true
            contentDescription = "Choose destination"
            Ui.pressable(this)
            setOnClickListener { openExternalNav(Apps.navigationTarget(this@MapActivity)) }
        }
        destCard.addView(IconView(this).apply {
            icon = "navigate"; tint = accent
            layoutParams = LinearLayout.LayoutParams(
                Ui.dp(this@MapActivity, 40f), Ui.dp(this@MapActivity, 40f))
        })
        destCard.addView(Ui.spacer(this, 16f))
        val destTexts = Ui.col(this)
        destTexts.addView(Ui.text(this, "DESTINATION", 12f, accent,
            Ui.FONT_BOLD, letterSpacing = 0.20f))
        destTexts.addView(Ui.text(this, "Where to?", 21f,
            theme.text, Ui.FONT_MED))
        destTexts.addView(Ui.text(this,
            "Next turn, distance and ETA open in your navigation app",
            14f, theme.subText))
        destCard.addView(destTexts)
        bottom.addView(destCard)
        bottom.addView(android.view.View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })
        val navPkg = Apps.navigationTarget(this)
        val navLabel = Apps.labelOf(this, navPkg)
        val speedPill = Ui.row(this).apply {
            background = Ui.pill(this@MapActivity, 0xC20A121A.toInt(),
                Themes.withAlpha(theme.text, 70))
            setPadding(Ui.dp(this@MapActivity, 24f), Ui.dp(this@MapActivity, 12f),
                Ui.dp(this@MapActivity, 24f), Ui.dp(this@MapActivity, 12f))
            gravity = Gravity.CENTER_VERTICAL
        }
        speedText = Ui.text(this, "—", 32f, theme.text, Ui.FONT_NUM, Gravity.CENTER)
        speedPill.addView(speedText)
        speedPill.addView(Ui.spacer(this, 8f))
        speedPill.addView(Ui.text(this, if (prefs.useMph) "mph" else "km/h",
            14f, theme.subText, Ui.FONT_MED, Gravity.CENTER))
        bottom.addView(speedPill)
        bottom.addView(Ui.spacer(this, 16f))
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            bottom.addView(Ui.ghostButton(this, "Allow location", theme) {
                requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION), 41)
            })
            bottom.addView(Ui.spacer(this, 16f))
        }
        bottom.addView(Ui.primaryButton(this,
            if (navLabel != null) "Navigate with $navLabel" else "Open navigation app", accent) {
            openExternalNav(navPkg)
        })
        root.addView(bottom, FrameLayout.LayoutParams(-1, -2).apply {
            gravity = Gravity.BOTTOM
        })

        setContentView(root)

        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION), 41)
        }
        updateStatus()
    }

    private fun mapButton(glyph: String, desc: String, onClick: () -> Unit): TextView =
        Ui.text(this, glyph, 24f, theme.text, Ui.FONT_MED, Gravity.CENTER).apply {
            background = null
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@MapActivity, 52f), Ui.dp(this@MapActivity, 52f))
            contentDescription = desc
            setOnClickListener { onClick() }
        }

    private var placeName: String? = null

    private fun updateStatus() {
        val mv = mapView ?: return
        statusText?.text = when {
            mv.hasFix && mv.lat != null -> placeName ?: run {
                resolvePlaceName(mv.lat!!, mv.lon ?: MapView.FALLBACK_LON)
                "Current location"
            }
            checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED ->
                "Location permission needed for live position"
            else -> "Finding your location… (showing last area)"
        }
    }

    /** Human place name via Geocoder — never raw coordinates. */
    private fun resolvePlaceName(lat: Double, lon: Double) {
        if (placeName != null) return
        Thread {
            val name = try {
                @Suppress("DEPRECATION")
                val results = android.location.Geocoder(this, java.util.Locale.getDefault())
                    .getFromLocation(lat, lon, 1)
                val a = results?.firstOrNull()
                listOfNotNull(a?.locality, a?.adminArea)
                    .filter { it.isNotBlank() }.joinToString(", ")
                    .ifBlank { null }
            } catch (_: Exception) { null }
                // Known fallback area (Pune) when geocoding is unavailable
                ?: if (kotlin.math.abs(lat - MapView.FALLBACK_LAT) < 0.6 &&
                    kotlin.math.abs(lon - MapView.FALLBACK_LON) < 0.6)
                    "Pune, Maharashtra" else "Current location"
            runOnUiThread {
                placeName = name
                statusText?.text = name
            }
        }.apply { isDaemon = true; start() }
    }

    private fun openExternalNav(pkg: String?) {
        val mv = mapView
        // Prefer geo: intent so the user's nav app opens at current position
        try {
            val uri = if (mv?.hasFix == true && mv.lat != null) {
                Uri.parse("geo:${mv.lat},${mv.lon}?q=${mv.lat},${mv.lon}")
            } else Uri.parse("geo:0,0?q=navigation")
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                if (pkg != null) setPackage(pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
            return
        } catch (_: Exception) {}
        if (pkg != null && Apps.launch(this, pkg)) return
        toast("No navigation app found on this device")
    }

    override fun onResume() {
        super.onResume()
        val data = com.alhajsid.drivewelcome.obd.ObdEngine.data
        speedText?.text = data.speedKmh?.let {
            "%.0f".format(if (prefs.useMph) it * 0.621371 else it)
        } ?: "—"
        mapView?.startLocation()
        mapView?.refresh()
        updateStatus()
    }

    override fun onPause() {
        super.onPause()
        mapView?.stopLocation()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>,
                                            grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        mapView?.startLocation()
        updateStatus()
    }
}
