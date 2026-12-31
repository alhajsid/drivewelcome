package com.alhajsid.drivewelcome

import android.content.Context
import android.content.SharedPreferences
import com.alhajsid.drivewelcome.obd.GearConfig

/** All DriveWelcome settings. Local only — nothing leaves the device. */
class Prefs(context: Context) {
    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("drivewelcome", Context.MODE_PRIVATE)

    private fun str(key: String, def: String? = null) = sp.getString(key, def)
    private fun putStr(key: String, v: String?) =
        sp.edit().apply { if (v == null) remove(key) else putString(key, v) }.apply()

    // ---- Setup / identity ----
    var setupDone: Boolean
        get() = sp.getBoolean("setupDone", false)
        set(v) = sp.edit().putBoolean("setupDone", v).apply()

    var ownerName: String
        get() = str("ownerName", "") ?: ""
        set(v) = putStr("ownerName", v.trim())

    var carName: String
        get() = str("carName", "") ?: ""
        set(v) = putStr("carName", v.trim())

    /** Brand-aware startup: make/model/variant drive the greeting. */
    var carMake: String
        get() = str("carMake", "")?.ifBlank { Brands.detectMake(carName) } ?: ""
        set(v) = putStr("carMake", v.trim())

    var carModel: String
        get() = str("carModel", "")?.ifBlank { Brands.modelOf(carName, carMake) } ?: ""
        set(v) = putStr("carModel", v.trim())

    var carVariant: String
        get() = str("carVariant", "") ?: ""
        set(v) = putStr("carVariant", v.trim())

    /** Uploaded render crop-fit adjustment (make-your-own-render). */
    var photoZoom: Float
        get() = sp.getFloat("photoZoom", 1f).coerceIn(0.7f, 1.4f)
        set(v) = sp.edit().putFloat("photoZoom", v.coerceIn(0.7f, 1.4f)).apply()

    var photoOffsetY: Float
        get() = sp.getFloat("photoOffsetY", 0f).coerceIn(-0.18f, 0.18f)
        set(v) = sp.edit().putFloat("photoOffsetY", v.coerceIn(-0.18f, 0.18f)).apply()

    /** Body style key: micra, sedan, hatch, suv, coupe, pickup, wagon */
    var bodyStyle: String
        get() = str("bodyStyle", "micra") ?: "micra"
        set(v) = putStr("bodyStyle", v)

    var carColor: Int
        get() = sp.getInt("carColor", 0xFFC0C6CE.toInt())
        set(v) = sp.edit().putInt("carColor", v).apply()

    /** "library" (drawn car) or "photo" (user's own car photo) */
    var carSource: String
        get() = str("carSource", "library") ?: "library"
        set(v) = putStr("carSource", v)

    // ---- Startup logo / greeting ----
    /** emblem key: ring, wing, bolt, shield, initials, photo, none */
    var logoStyle: String
        get() = str("logoStyle", "ring") ?: "ring"
        set(v) = putStr("logoStyle", v)

    var greetingEnabled: Boolean
        get() = sp.getBoolean("greetingEnabled", true)
        set(v) = sp.edit().putBoolean("greetingEnabled", v).apply()

    var voiceGreeting: Boolean
        get() = sp.getBoolean("voiceGreeting", true)
        set(v) = sp.edit().putBoolean("voiceGreeting", v).apply()

    /** Custom welcome sound content URI (persisted permission), or null. */
    var welcomeSoundUri: String?
        get() = str("welcomeSoundUri")
        set(v) = putStr("welcomeSoundUri", v)

    var welcomeSoundName: String?
        get() = str("welcomeSoundName")
        set(v) = putStr("welcomeSoundName", v)

    var lastGreetingMs: Long
        get() = sp.getLong("lastGreetingMs", 0L)
        set(v) = sp.edit().putLong("lastGreetingMs", v).apply()

    var lastScreenOffMs: Long
        get() = sp.getLong("lastScreenOffMs", 0L)
        set(v) = sp.edit().putLong("lastScreenOffMs", v).apply()

    // ---- Appearance ----
    /** aurora | sport | studio */
    var themeVariant: String
        get() = str("themeVariant", "aurora") ?: "aurora"
        set(v) = putStr("themeVariant", v)

    var accentColor: Int
        // Older accent values map to the full-saturation v1.3.5 set.
        get() = when (val v = sp.getInt("accentColor", 0xFF22B8CF.toInt())) {
            0xFF22D3EE.toInt(), 0xFF5E93A3.toInt() -> 0xFF22B8CF.toInt()
            0xFF5B8DEF.toInt(), 0xFF64799C.toInt() -> 0xFF4F7FE0.toInt()
            0xFF9B8CF2.toInt(), 0xFF857CA6.toInt() -> 0xFF8B6FE8.toInt()
            0xFFE08BB0.toInt(), 0xFFA87A8C.toInt() -> 0xFFE06C9F.toInt()
            0xFFF0B35E.toInt(), 0xFFAE8A5C.toInt() -> 0xFFF0A832.toInt()
            0xFF5FD3A5.toInt(), 0xFF639C82.toInt() -> 0xFF2FBF8F.toInt()
            else -> v
        }
        set(v) = sp.edit().putInt("accentColor", v).apply()

    /** Whole-home display scale, percent 80..130. */
    var uiScalePercent: Int
        get() = sp.getInt("uiScalePercent", 100).coerceIn(80, 130)
        set(v) = sp.edit().putInt("uiScalePercent", v.coerceIn(80, 130)).apply()

    var useMph: Boolean
        get() = sp.getBoolean("useMph", false)
        set(v) = sp.edit().putBoolean("useMph", v).apply()

    // ---- OBD (fields the reused OBD engine expects) ----
    var adapterMac: String?
        get() = str("adapterMac")
        set(v) = putStr("adapterMac", v)

    var adapterName: String?
        get() = str("adapterName")
        set(v) = putStr("adapterName", v)

    var demoMode: Boolean
        get() = sp.getBoolean("demoMode", false)
        set(v) = sp.edit().putBoolean("demoMode", v).apply()

    var fuelCalib: Double
        get() = sp.getFloat("fuelCalib", 1.0f).toDouble()
        set(v) = sp.edit().putFloat("fuelCalib", v.toFloat()).apply()

    var tripDistanceKm: Double
        get() = sp.getFloat("tripDistanceKm", 0f).toDouble()
        set(v) = sp.edit().putFloat("tripDistanceKm", v.toFloat()).apply()

    var tripFuelL: Double
        get() = sp.getFloat("tripFuelL", 0f).toDouble()
        set(v) = sp.edit().putFloat("tripFuelL", v.toFloat()).apply()

    fun resetTrip() {
        sp.edit().remove("tripDistanceKm").remove("tripFuelL").apply()
    }

    fun gearConfig(): GearConfig {
        val ratios = str("gearRatios")?.split(",")?.mapNotNull { it.toDoubleOrNull() }
        return if (ratios != null && ratios.size >= 3) {
            GearConfig(
                ratios = ratios,
                finalDrive = sp.getFloat("finalDrive", 4.07f).toDouble(),
                tyreWidthMm = sp.getInt("tyreWidth", 175),
                tyreAspect = sp.getInt("tyreAspect", 65),
                rimInches = sp.getInt("rimInches", 14),
            )
        } else GearConfig.MICRA
    }

    // ---- Projection shortcuts ----
    var aaPackage: String?
        get() = str("aaPackage")
        set(v) = putStr("aaPackage", v)

    var carplayPackage: String?
        get() = str("carplayPackage")
        set(v) = putStr("carplayPackage", v)

    /** Assigned opening activity per mode ("pkg/class"), for
     *  single-app projection receivers (e.g. ApplePlay) where one
     *  package handles both CarPlay and Android Auto. */
    var aaComponent: String?
        get() = str("aaComponent")
        set(v) = putStr("aaComponent", v)

    var carplayComponent: String?
        get() = str("carplayComponent")
        set(v) = putStr("carplayComponent", v)

    fun forgetAdapter() {
        sp.edit().remove("adapterMac").remove("adapterName").apply()
    }
}
