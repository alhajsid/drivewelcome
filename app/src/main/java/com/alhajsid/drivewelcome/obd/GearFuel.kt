package com.alhajsid.drivewelcome.obd

import kotlin.math.abs

/**
 * Current-gear estimation + average fuel consumption. Pure logic,
 * unit-tested. No gear-position sensor on most cars — gear is inferred
 * from the rpm/speed ratio vs overall gear ratios.
 */

data class GearConfig(
    val ratios: List<Double> = MICRA_RATIOS,
    val finalDrive: Double = 3.733,
    val tyreWidthMm: Int = 165,
    val tyreAspect: Int = 70,
    val rimInches: Int = 14,
) {
    /** Tyre circumference in metres. */
    val circumferenceM: Double
        get() {
            val diameterMm = rimInches * 25.4 + 2.0 * tyreWidthMm * tyreAspect / 100.0
            return Math.PI * diameterMm / 1000.0
        }

    /** Engine rpm per km/h in [gear] (1-based). */
    fun rpmPerKmh(gear: Int): Double {
        val overall = ratios[gear - 1] * finalDrive
        return overall * 1000.0 / (circumferenceM * 60.0)
    }

    companion object {
        /** 2015 Nissan Micra 1.2 petrol 5MT (researched preset, editable). */
        val MICRA_RATIOS = listOf(3.727, 2.048, 1.393, 1.097, 0.892)
        val MICRA = GearConfig()
    }
}

/**
 * Gear detector with hysteresis + debounce so the display never flickers:
 * a candidate gear must match within [entryTolerance] and stay stable for
 * [stableMs] before the displayed gear changes; the current gear is held
 * while within the wider [exitTolerance]. Clutch-in / shifting (ratio
 * matches no gear) shows blank; standstill shows N.
 */
class GearDetector(
    var config: GearConfig = GearConfig.MICRA,
    private val entryTolerance: Double = 0.12,
    private val exitTolerance: Double = 0.18,
    private val stableMs: Long = 400,
) {
    var displayedGear: Int? = null // null = blank, 0 = neutral
        private set
    private var candidate: Int? = null
    private var candidateSince: Long = 0

    fun reset() {
        displayedGear = null
        candidate = null
    }

    /** Feed one sample; returns display string ("1".."6", "N", or "–"). */
    fun update(rpm: Double?, speedKmh: Double?, nowMs: Long): String {
        if (rpm == null || speedKmh == null) {
            displayedGear = null; candidate = null
            return "–"
        }
        if (speedKmh < 2.0) {
            displayedGear = 0; candidate = null
            return "N"
        }
        val ratio = rpm / speedKmh // rpm per km/h
        // Hold current gear within wider exit tolerance (hysteresis).
        val current = displayedGear
        if (current != null && current >= 1) {
            val expected = config.rpmPerKmh(current)
            if (abs(ratio - expected) / expected <= exitTolerance) {
                candidate = null
                return current.toString()
            }
        }
        // Find best matching gear within entry tolerance.
        var best: Int? = null
        var bestErr = Double.MAX_VALUE
        for (g in 1..config.ratios.size) {
            val expected = config.rpmPerKmh(g)
            val err = abs(ratio - expected) / expected
            if (err < bestErr) { bestErr = err; best = g }
        }
        if (best == null || bestErr > entryTolerance) {
            // Clutch in / mid-shift: blank, don't guess.
            displayedGear = null; candidate = null
            return "–"
        }
        if (best == current) {
            candidate = null
            return best.toString()
        }
        if (candidate != best) {
            candidate = best
            candidateSince = nowMs
            return displayString()
        }
        if (nowMs - candidateSince >= stableMs) {
            displayedGear = best
            candidate = null
        }
        return displayString()
    }

    fun displayString(): String = when (val g = displayedGear) {
        null -> "–"
        0 -> "N"
        else -> g.toString()
    }
}

/**
 * Trip average fuel consumption for petrol.
 *
 * From MAF (PID 0x10, g/s): fuel mass flow = MAF / stoichiometric AFR
 * (14.7), volume via petrol density 0.745 kg/L. Or directly from
 * fuel-rate PID 0x5E (L/h) when the car reports it. Distance and fuel
 * are integrated over the trip; AVG = distance / fuel (km/L).
 * Accumulated values persist across restarts (caller saves/loads).
 */
class FuelComputer(
    var calibration: Double = 1.0,
    initialDistanceKm: Double = 0.0,
    initialFuelL: Double = 0.0,
) {
    var distanceKm: Double = initialDistanceKm
        private set
    var fuelL: Double = initialFuelL
        private set
    private var lastMs: Long = -1

    fun reset() {
        distanceKm = 0.0
        fuelL = 0.0
        lastMs = -1
    }

    /** Restore persisted accumulation. */
    fun restore(distanceKm: Double, fuelL: Double) {
        this.distanceKm = distanceKm
        this.fuelL = fuelL
        lastMs = -1
    }

    /**
     * Feed one sample. Provide [mafGramsPerSec] and/or [fuelRateLph]
     * (fuel rate wins when both present). Returns trip AVG km/L or null
     * until enough distance/fuel has accumulated to be meaningful.
     */
    fun update(
        speedKmh: Double?,
        mafGramsPerSec: Double?,
        fuelRateLph: Double?,
        nowMs: Long,
    ): Double? {
        if (lastMs < 0) {
            lastMs = nowMs
            return avgKmPerL()
        }
        val dtSec = ((nowMs - lastMs) / 1000.0).coerceIn(0.0, 5.0)
        lastMs = nowMs
        if (dtSec <= 0) return avgKmPerL()
        if (speedKmh != null && speedKmh > 0) {
            distanceKm += speedKmh * dtSec / 3600.0
        }
        val litresPerSec = when {
            fuelRateLph != null -> fuelRateLph / 3600.0
            mafGramsPerSec != null ->
                (mafGramsPerSec / STOICH_AFR) / (PETROL_DENSITY_KG_L * 1000.0)
            else -> null
        }
        if (litresPerSec != null) {
            fuelL += litresPerSec * dtSec * calibration
        }
        return avgKmPerL()
    }

    fun avgKmPerL(): Double? =
        if (distanceKm >= 0.1 && fuelL >= 0.01) distanceKm / fuelL else null

    companion object {
        const val STOICH_AFR = 14.7
        const val PETROL_DENSITY_KG_L = 0.745

        /** Instantaneous km/L from MAF + speed (for tests / sanity). */
        fun instantKmPerL(speedKmh: Double, mafGramsPerSec: Double): Double? {
            if (speedKmh <= 0 || mafGramsPerSec <= 0) return null
            val litresPerHour = (mafGramsPerSec / STOICH_AFR) /
                (PETROL_DENSITY_KG_L * 1000.0) * 3600.0
            return speedKmh / litresPerHour
        }

        /** PID 0x5E fuel rate: (256A+B)/20 L/h. */
        fun fuelRateLph(data: List<Int>): Double? =
            if (data.size >= 2) (256.0 * data[0] + data[1]) / 20.0 else null
    }
}
