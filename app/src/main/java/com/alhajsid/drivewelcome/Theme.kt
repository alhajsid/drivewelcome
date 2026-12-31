package com.alhajsid.drivewelcome

/**
 * Whole-layout themes. Each variant changes structure, background and
 * geometry of the home screen — not just colours:
 *  - aurora: car hero centre, glass panels left (clock/media) + right (map),
 *    dock along the bottom, aurora gradient + horizon glow.
 *  - sport:  integrated telemetry rails, carbon-dark, red accent.
 *  - studio: light showroom, full-bleed car, telemetry rails.
 */
data class DwTheme(
    val key: String,
    val label: String,
    val bgTop: Int,
    val bgBottom: Int,
    val glow: Int,
    val card: Int,
    val cardStroke: Int,
    val text: Int,
    val subText: Int,
    val dark: Boolean,
)

object Themes {
    // Near-black neutral studio, matched to the photoreal car assets so
    // the hero blends into the background with no rectangle edge.
    val AURORA = DwTheme(
        key = "aurora", label = "Aurora",
        bgTop = 0xFF080B0D.toInt(), bgBottom = 0xFF030506.toInt(),
        glow = 0xFF0E3A3F.toInt(),
        card = 0x14FFFFFF, cardStroke = 0x24FFFFFF,
        text = 0xFFF4F7FB.toInt(), subText = 0xFF93A1B0.toInt(), dark = true,
    )
    // Sport: true black, red is edge-light only (v1.3.6: no brown fog).
    val SPORT = DwTheme(
        key = "sport", label = "Midnight Sport",
        bgTop = 0xFF070708.toInt(), bgBottom = 0xFF020203.toInt(),
        glow = 0xFF7F1D1D.toInt(),
        card = 0x14FFFFFF, cardStroke = 0x24FFFFFF,
        text = 0xFFF8FAFC.toInt(), subText = 0xFFA8B0BA.toInt(), dark = true,
    )

    /** Sport theme owns its accent: racing red everywhere on home,
     *  whatever accent the user picked for Aurora/Studio. */
    const val SPORT_ACCENT = 0xFFFF3B30.toInt()
    // Studio (v1.3.6): graphite dark studio. The intact photoreal
    // asset has a near-black backdrop; a light showroom required the
    // damaging keying, so Studio is now monochrome graphite with a
    // side rail — photo intact, no rectangle, no cutout.
    val STUDIO = DwTheme(
        key = "studio", label = "Studio",
        bgTop = 0xFF101317.toInt(), bgBottom = 0xFF05070A.toInt(),
        glow = 0xFF232B36.toInt(),
        card = 0x14FFFFFF, cardStroke = 0x24FFFFFF,
        text = 0xFFF4F7FB.toInt(), subText = 0xFF9AA7B5.toInt(), dark = true,
    )

    val ALL = listOf(AURORA, SPORT, STUDIO)
    fun byKey(key: String): DwTheme = ALL.firstOrNull { it.key == key } ?: AURORA

    // Full-saturation accents (v1.3.5 jury): a swatch must read as
    // its actual colour at a glance — no muddy near-black chips.
    val ACCENTS = listOf(
        0xFF22B8CF.toInt() to "Glacier",
        0xFF4F7FE0.toInt() to "Sapphire",
        0xFF8B6FE8.toInt() to "Iris",
        0xFFE06C9F.toInt() to "Blush",
        0xFFF0A832.toInt() to "Amber",
        0xFF2FBF8F.toInt() to "Mint",
    )

    // Curated paint palette: neutrals first, then deep automotive
    // colours. No rainbow.
    val CAR_COLORS = listOf(
        0xFFC0C6CE.toInt() to "Silver",
        0xFFF8FAFC.toInt() to "Pearl White",
        0xFF111827.toInt() to "Midnight",
        0xFF374151.toInt() to "Graphite",
        0xFFB8323E.toInt() to "Crimson",
        0xFF3E6FB0.toInt() to "Deep Blue",
        0xFF3E8570.toInt() to "British Green",
        0xFFB08A5F.toInt() to "Bronze",
    )

    fun withAlpha(color: Int, alpha: Int): Int =
        (alpha.coerceIn(0, 255) shl 24) or (color and 0x00FFFFFF)

    /** Lighten (f>0) or darken (f<0) a colour, f in -1..1. Pure bit ops. */
    fun shade(color: Int, f: Float): Int {
        fun adj(c: Int): Int = (if (f >= 0) c + (255 - c) * f else c * (1 + f))
            .toInt().coerceIn(0, 255)
        val r = adj((color shr 16) and 0xFF)
        val g = adj((color shr 8) and 0xFF)
        val b = adj(color and 0xFF)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}

/** v1.3 design tokens (jury): type floor, spacing, motion, colour restraint. */
object DwTokens {
    const val TYPE_MIN_SP = 13f
    const val TYPE_LABEL_SP = 13f
    const val TYPE_BODY_SP = 15f
    const val TYPE_TITLE_SP = 32f
    const val MARGIN_DP = 36f
    const val SPACE_DP = 8f
    const val RADIUS_DP = 16f
    const val TARGET_DP = 52f
    const val MOTION_FAST_MS = 140L
    const val MOTION_MS = 280L
    const val MOTION_SLOW_MS = 450L
    val WARN = 0xFFFBBF24.toInt()
    val DANGER = 0xFFF87171.toInt()
    val OK = 0xFF4ADE80.toInt()
}
