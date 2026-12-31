package com.alhajsid.drivewelcome

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout

/**
 * Long-press app options (alhaj real-car feedback): Uninstall +
 * App info (+ choose opening screen for projection apps), as an
 * in-app bottom sheet over the current screen.
 */
object AppOptions {
    fun show(
        activity: Activity,
        pkg: String,
        label: String,
        accent: Int,
        theme: DwTheme,
        onChooseActivity: (() -> Unit)? = null,
    ) {
        val root = activity.window.decorView
            .findViewById<FrameLayout>(android.R.id.content)
            ?.getChildAt(0) as? FrameLayout ?: return
        val dim = FrameLayout(activity).apply {
            setBackgroundColor(0x99000000.toInt())
            isClickable = true
            contentDescription = "App options for $label"
        }
        fun dismiss() { root.removeView(dim) }
        dim.setOnClickListener { dismiss() }
        val sheet = Ui.col(activity).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                cornerRadius = Ui.dp(activity, 24f).toFloat()
                setColor(if (theme.dark) 0xF20C1219.toInt() else 0xF2FFFFFF.toInt())
                setStroke(Ui.dp(activity, 1f).coerceAtLeast(1),
                    Themes.withAlpha(theme.text, 52))
            }
            setPadding(Ui.dp(activity, 28f), Ui.dp(activity, 22f),
                Ui.dp(activity, 28f), Ui.dp(activity, 22f))
            isClickable = true
        }
        sheet.addView(Ui.text(activity, label, 24f, theme.text, Ui.FONT_MED))
        sheet.addView(Ui.spacer(activity, 0f, 4f))
        sheet.addView(Ui.text(activity, pkg, 13f, theme.subText))
        sheet.addView(Ui.spacer(activity, 0f, 18f))
        fun option(icon: String, text: String, action: () -> Unit) {
            val row = Ui.row(activity).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(Ui.dp(activity, 6f), Ui.dp(activity, 14f),
                    Ui.dp(activity, 6f), Ui.dp(activity, 14f))
                isClickable = true
                contentDescription = text
                Ui.pressable(this)
                setOnClickListener { dismiss(); action() }
            }
            row.addView(IconView(activity).apply {
                this.icon = icon; tint = accent
                layoutParams = LinearLayout.LayoutParams(
                    Ui.dp(activity, 28f), Ui.dp(activity, 28f))
            })
            row.addView(Ui.spacer(activity, 16f))
            row.addView(Ui.text(activity, text, 17f, theme.text, Ui.FONT_MED))
            sheet.addView(row)
            sheet.addView(android.view.View(activity).apply {
                layoutParams = LinearLayout.LayoutParams(-1, 1)
                setBackgroundColor(Themes.withAlpha(theme.text, 26))
            })
        }
        if (onChooseActivity != null) {
            option("androidauto", "Choose opening screen") { onChooseActivity() }
        }
        option("info", "App info") {
            try {
                activity.startActivity(Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:$pkg")))
            } catch (_: Exception) {}
        }
        option("trash", "Uninstall") {
            try {
                activity.startActivity(Intent(Intent.ACTION_DELETE,
                    Uri.parse("package:$pkg")))
            } catch (_: Exception) {}
        }
        sheet.addView(Ui.spacer(activity, 0f, 14f))
        sheet.addView(Ui.ghostButton(activity, "Cancel", theme) { dismiss() }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2)
        })
        dim.addView(sheet, FrameLayout.LayoutParams(
            Ui.dp(activity, 520f), -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
            .apply { bottomMargin = Ui.dp(activity, 28f) })
        root.addView(dim, FrameLayout.LayoutParams(-1, -1))
        dim.alpha = 0f
        dim.animate().alpha(1f).setDuration(DwTokens.MOTION_MS).start()
    }
}
