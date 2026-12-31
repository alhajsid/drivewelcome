package com.alhajsid.drivewelcome

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable

data class AppEntry(
    val label: String,
    val pkg: String,
    val icon: Drawable?,
    val isSystem: Boolean,
    val hasLauncher: Boolean,
)

/** App enumeration incl. system / no-launcher-entry apps, and launching. */
object Apps {
    fun allApps(ctx: Context): List<AppEntry> {
        val pm = ctx.packageManager
        val launcherPkgs = HashSet<String>()
        try {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            for (ri in pm.queryIntentActivities(intent, 0)) {
                launcherPkgs.add(ri.activityInfo.packageName)
            }
        } catch (_: Exception) {}

        val entries = ArrayList<AppEntry>()
        val seen = HashSet<String>()
        try {
            @Suppress("DEPRECATION")
            val installed = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            for (ai in installed) {
                if (ai.packageName == ctx.packageName) continue
                if (!ai.enabled) continue
                if (!seen.add(ai.packageName)) continue
                val isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val hasLauncher = launcherPkgs.contains(ai.packageName)
                // Skip pure background system packages with nothing to open
                if (isSystem && !hasLauncher && !hasExportedMain(pm, ai.packageName)) continue
                val label = try { pm.getApplicationLabel(ai).toString() } catch (_: Exception) { ai.packageName }
                if (label.isBlank()) continue
                val icon = try { pm.getApplicationIcon(ai) } catch (_: Exception) { null }
                entries.add(AppEntry(label, ai.packageName, icon, isSystem, hasLauncher))
            }
        } catch (_: Exception) {}
        // User apps first, then system; alphabetical inside each group
        return entries.sortedWith(compareBy({ it.isSystem }, { it.label.lowercase() }))
    }

    private fun hasExportedMain(pm: PackageManager, pkg: String): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_MAIN).setPackage(pkg)
            pm.queryIntentActivities(intent, 0).any { it.activityInfo.exported }
        } catch (_: Exception) { false }
    }

    /** Launch by package: launcher intent, else any exported MAIN activity. */
    fun launch(ctx: Context, pkg: String): Boolean {
        val pm = ctx.packageManager
        try {
            pm.getLaunchIntentForPackage(pkg)?.let {
                it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(it)
                return true
            }
        } catch (_: Exception) {}
        return try {
            val intent = Intent(Intent.ACTION_MAIN).setPackage(pkg)
            val candidates = pm.queryIntentActivities(intent, 0)
                .filter { it.activityInfo.exported }
                .sortedByDescending { it.activityInfo.name.contains("Main", true) }
            val first = candidates.firstOrNull() ?: return false
            val launch = Intent(Intent.ACTION_MAIN).apply {
                component = ComponentName(pkg, first.activityInfo.name)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(launch)
            true
        } catch (_: Exception) { false }
    }

    fun labelOf(ctx: Context, pkg: String?): String? {
        if (pkg.isNullOrBlank()) return null
        return try {
            val pm = ctx.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (_: Exception) { null }
    }

    fun isInstalled(ctx: Context, pkg: String?): Boolean {
        if (pkg.isNullOrBlank()) return false
        return try { ctx.packageManager.getPackageInfo(pkg, 0); true } catch (_: Exception) { false }
    }

    // ---- Projection (Android Auto / CarPlay receiver) detection ----

    private val AA_HINTS = listOf(
        "androidauto", "android.auto", "carplay", "autolink", "zlink", "tlink",
        "easyconnect", "phone link", "phonelink", "carlink", "autokit",
        "headunit", "head unit", "carbit", "speedplay", "carletter",
    )

    /** Ranked projection-app candidates found on this device. */
    fun projectionCandidates(ctx: Context): List<AppEntry> {
        return allApps(ctx).filter { e ->
            val hay = (e.pkg + " " + e.label).lowercase()
            AA_HINTS.any { hay.contains(it.replace(" ", "")) || hay.contains(it) }
        }.sortedByDescending { e ->
            val hay = (e.pkg + " " + e.label).lowercase()
            when {
                hay.contains("androidauto") || hay.contains("android auto") -> 100
                hay.contains("carplay") -> 90
                hay.contains("zlink") || hay.contains("tlink") -> 80
                else -> 50
            }
        }
    }

    /**
     * Resolve the Android Auto / CarPlay shortcut target:
     * user-picked package if still installed, else best auto-detected.
     */
    fun projectionTarget(ctx: Context, prefs: Prefs, carplay: Boolean): String? {
        val picked = if (carplay) prefs.carplayPackage else prefs.aaPackage
        if (isInstalled(ctx, picked)) return picked
        val candidates = projectionCandidates(ctx)
        val match = if (carplay) {
            candidates.firstOrNull { (it.pkg + it.label).lowercase().contains("carplay") }
                ?: candidates.firstOrNull()
        } else {
            candidates.firstOrNull { !(it.pkg + it.label).lowercase().contains("carplay") }
                ?: candidates.firstOrNull()
        }
        return match?.pkg
    }

    /** Navigation apps (for full-screen nav shortcut fallback ranking). */
    fun navigationTarget(ctx: Context): String? {
        val known = listOf(
            "com.google.android.apps.maps",
            "com.waze",
            "app.organicmaps",
            "net.osmand",
            "com.here.app.maps",
            "com.sygic.aura",
        )
        return known.firstOrNull { isInstalled(ctx, it) }
    }
}
