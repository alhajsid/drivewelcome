package com.alhajsid.drivewelcome

/**
 * Whole-layout themes. Each variant changes structure, background and
 * geometry of the home screen — not just colours:
 *  - aurora: car hero centre, glass panels left (clock/media) + right (map),
 *    dock along the bottom, aurora gradient + horizon glow.
 *  - sport:  twin gauges flank a lower car, carbon-dark background with a
 *    diagonal accent slash, top status strip, dock on the right edge.
 *  - studio: light showroom, car on a lit floor disc, left rail navigation,
 *    cards stacked on the right.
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
    val AURORA = DwTheme(
        key = "aurora", label = "Aurora",
        bgTop = 0xFF0A1226.toInt(), bgBottom = 0xFF04070F.toInt(),
        glow = 0xFF155E75.toInt(),
        card = 0x2EFFFFFF, cardStroke = 0x33FFFFFF,
        text = 0xFFF4F7FB.toInt(), subText = 0xFF9FB0C3.toInt(), dark = true,
    )
    val SPORT = DwTheme(
        key = "sport", label = "Midnight Sport",
        bgTop = 0xFF14161A.toInt(), bgBottom = 0xFF050607.toInt(),
        glow = 0xFF7F1D1D.toInt(),
        card = 0x26FFFFFF, cardStroke = 0x2EFFFFFF,
        text = 0xFFF8FAFC.toInt(), subText = 0xFF94A3B8.toInt(), dark = true,
    )
    val STUDIO = DwTheme(
        key = "studio", label = "Studio Light",
        bgTop = 0xFFF2F5F9.toInt(), bgBottom = 0xFFD9E2EC.toInt(),
        glow = 0xFFBFDBFE.toInt(),
        card = 0xB3FFFFFF.toInt(), cardStroke = 0x1A0F172A,
        text = 0xFF0F172A.toInt(), subText = 0xFF52657A.toInt(), dark = false,
    )

    val ALL = listOf(AURORA, SPORT, STUDIO)
    fun byKey(key: String): DwTheme = ALL.firstOrNull { it.key == key } ?: AURORA

    val ACCENTS = listOf(
        0xFF22D3EE.toInt() to "Cyan",
        0xFF38BDF8.toInt() to "Sky",
        0xFF818CF8.toInt() to "Indigo",
        0xFFA78BFA.toInt() to "Violet",
        0xFFF472B6.toInt() to "Pink",
        0xFFF87171.toInt() to "Red",
        0xFFFB923C.toInt() to "Orange",
        0xFFFACC15.toInt() to "Amber",
        0xFF4ADE80.toInt() to "Green",
        0xFF2DD4BF.toInt() to "Teal",
    )

    val CAR_COLORS = listOf(
        0xFFC0C6CE.toInt() to "Silver",
        0xFFF8FAFC.toInt() to "Pearl White",
        0xFF111827.toInt() to "Midnight Black",
        0xFF374151.toInt() to "Graphite",
        0xFFDC2626.toInt() to "Racing Red",
        0xFF1D4ED8.toInt() to "Deep Blue",
        0xFF0EA5E9.toInt() to "Sky Blue",
        0xFF047857.toInt() to "British Green",
        0xFFF59E0B.toInt() to "Sunset Orange",
        0xFF7C3AED.toInt() to "Violet",
        0xFF92400E.toInt() to "Bronze",
        0xFF9D174D.toInt() to "Wine",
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
