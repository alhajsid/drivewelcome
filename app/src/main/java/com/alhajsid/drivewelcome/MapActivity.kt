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

        // Top bar
        val top = Ui.row(this).apply {
            setPadding(Ui.dp(this@MapActivity, 18f), Ui.dp(this@MapActivity, 16f),
                Ui.dp(this@MapActivity, 18f), 0)
        }
        val back = Ui.text(this, "‹", 34f, theme.text, Ui.FONT_LIGHT, Gravity.CENTER).apply {
            background = Ui.pill(this@MapActivity, theme.card, theme.cardStroke)
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@MapActivity, 52f), Ui.dp(this@MapActivity, 52f))
            setOnClickListener { finish() }
            contentDescription = "Back"
        }
        top.addView(back)
        top.addView(Ui.spacer(this, 14f))
        val statusCard = Ui.col(this).apply {
            background = Ui.glass(this@MapActivity, theme, 16f)
            setPadding(Ui.dp(this@MapActivity, 18f), Ui.dp(this@MapActivity, 10f),
                Ui.dp(this@MapActivity, 18f), Ui.dp(this@MapActivity, 10f))
        }
        statusCard.addView(Ui.text(this, "Navigation", 18f, theme.text, Ui.FONT_MED))
        statusText = Ui.text(this, "Finding your location…", 13f, theme.subText)
        statusCard.addView(statusText)
        top.addView(statusCard)
        root.addView(top, FrameLayout.LayoutParams(-1, -2))

        // Right controls
        val controls = Ui.col(this).apply { gravity = Gravity.CENTER_HORIZONTAL }
        controls.addView(mapButton("+", "Zoom in") { mapView?.zoom = (mapView?.zoom ?: 16) + 1 })
        controls.addView(Ui.spacer(this, 0f, 10f))
        controls.addView(mapButton("−", "Zoom out") { mapView?.zoom = (mapView?.zoom ?: 16) - 1 })
        controls.addView(Ui.spacer(this, 0f, 10f))
        controls.addView(mapButton("◎", "Recenter") { mapView?.recenter() })
        root.addView(controls, FrameLayout.LayoutParams(-2, -2).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            marginEnd = Ui.dp(this@MapActivity, 18f)
        })

        // Bottom: open in nav app
        val bottom = Ui.row(this).apply {
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, Ui.dp(this@MapActivity, 20f))
        }
        val navPkg = Apps.navigationTarget(this)
        val navLabel = Apps.labelOf(this, navPkg)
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
            background = Ui.pill(this@MapActivity, theme.card, theme.cardStroke)
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@MapActivity, 54f), Ui.dp(this@MapActivity, 54f))
            contentDescription = desc
            setOnClickListener { onClick() }
        }

    private fun updateStatus() {
        val mv = mapView ?: return
        statusText?.text = if (mv.hasFix && mv.lat != null) {
            "%.5f, %.5f".format(mv.lat, mv.lon)
        } else if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            "Location permission needed for live position"
        } else {
            "Finding your location… (showing last area)"
        }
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
