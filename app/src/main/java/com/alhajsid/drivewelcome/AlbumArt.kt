package com.alhajsid.drivewelcome

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Size
import java.util.concurrent.Executors
import kotlin.math.abs

/**
 * Album art: embedded thumbnail (API 29+) or classic albumart URI,
 * with a generated premium placeholder (accent-tinted gradient + initial)
 * so every row/screen always has art — never a blank grey box.
 * Results are cached; [loadAsync] keeps MediaStore IO off the UI thread.
 */
object AlbumArt {

    private val cache = object : LinkedHashMap<String, Bitmap>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean =
            size > 96
    }
    private val inFlight = mutableSetOf<String>()
    private val executor = Executors.newFixedThreadPool(3) { r ->
        Thread(r, "album-art").apply { isDaemon = true }
    }
    private val main = Handler(Looper.getMainLooper())

    private fun key(song: Song, sizePx: Int) = "${song.uri}@$sizePx"

    /** Cached bitmap only — never does IO. Null if not loaded yet. */
    fun peek(song: Song, sizePx: Int = 256): Bitmap? =
        synchronized(cache) { cache[key(song, sizePx)] }

    /** Synchronous load (call off the UI thread for large sizes). */
    fun load(context: Context, song: Song, sizePx: Int = 256, accent: Int = 0xFF22D3EE.toInt()): Bitmap {
        peek(song, sizePx)?.let { return it }
        var bmp: Bitmap? = null
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                bmp = context.contentResolver.loadThumbnail(song.uri, Size(sizePx, sizePx), null)
            }
        } catch (_: Exception) { /* fall through */ }
        if (bmp == null && song.albumId > 0) {
            try {
                val artUri = ContentUris.withAppendedId(
                    Uri.parse("content://media/external/audio/albumart"), song.albumId,
                )
                context.contentResolver.openInputStream(artUri)?.use { input ->
                    bmp = BitmapFactory.decodeStream(input)
                }
            } catch (_: Exception) { /* placeholder below */ }
        }
        val result = bmp ?: placeholder(song, sizePx, accent)
        synchronized(cache) { cache[key(song, sizePx)] = result }
        return result
    }

    /** Load on a background pool; [onReady] runs on the main thread. */
    fun loadAsync(
        context: Context, song: Song, sizePx: Int = 256,
        accent: Int = 0xFF22D3EE.toInt(), onReady: (Bitmap) -> Unit,
    ) {
        peek(song, sizePx)?.let { onReady(it); return }
        val k = key(song, sizePx)
        val first = synchronized(inFlight) { inFlight.add(k) }
        if (!first) return // another caller is already loading it; cache will fill
        val appCtx = context.applicationContext
        executor.execute {
            val bmp = try {
                load(appCtx, song, sizePx, accent)
            } catch (_: Exception) {
                placeholder(song, sizePx, accent)
            }
            synchronized(inFlight) { inFlight.remove(k) }
            main.post { onReady(bmp) }
        }
    }

    private val placeholderCache = mutableMapOf<String, Bitmap>()

    /** Deterministic gradient + initial letter, tinted by the accent colour. */
    fun placeholder(song: Song, sizePx: Int = 256, accent: Int = 0xFF22D3EE.toInt()): Bitmap {
        val cacheKey = "${song.uri}@$sizePx@$accent"
        synchronized(placeholderCache) { placeholderCache[cacheKey]?.let { return it } }
        val bmp = drawPlaceholder(song, sizePx, accent)
        synchronized(placeholderCache) {
            if (placeholderCache.size > 32) placeholderCache.clear()
            placeholderCache[cacheKey] = bmp
        }
        return bmp
    }

    /** Generated art keyed by any string (artist name, folder name…) so
     *  artist/folder tiles never reuse the album sleeve motif. */
    fun placeholderKey(key: String, sizePx: Int = 256, accent: Int = 0xFF22D3EE.toInt()): Bitmap {
        val cacheKey = "key:$key@$sizePx@$accent"
        synchronized(placeholderCache) { placeholderCache[cacheKey]?.let { return it } }
        // Artist tiles are circle-cropped: monogram only, centred,
        // no caption for the crop to slice (v1.3.5 jury).
        val bmp = drawGenerated(key, sizePx, accent, folder = false,
            title = key.substringAfter(':'), caption = false, artist = true)
        synchronized(placeholderCache) {
            if (placeholderCache.size > 48) placeholderCache.clear()
            placeholderCache[cacheKey] = bmp
        }
        return bmp
    }

    /** Folder sleeves are their own designed family: a bold folder
     *  silhouette with a label tab over the generated colour field. */
    fun folderPlaceholder(name: String, sizePx: Int = 256, accent: Int = 0xFF22D3EE.toInt()): Bitmap {
        val cacheKey = "folder:$name@$sizePx@$accent"
        synchronized(placeholderCache) { placeholderCache[cacheKey]?.let { return it } }
        val bmp = drawGenerated("folder:$name", sizePx, accent, folder = true,
            title = name.substringAfterLast('/'))
        synchronized(placeholderCache) {
            if (placeholderCache.size > 48) placeholderCache.clear()
            placeholderCache[cacheKey] = bmp
        }
        return bmp
    }

    private fun drawPlaceholder(song: Song, sizePx: Int, accent: Int): Bitmap =
        drawGenerated(song.displayAlbum + "|" + song.displayArtist, sizePx, accent,
            folder = false, title = song.displayAlbum, subtitle = song.displayArtist)

    /**
     * Generated sleeve (v1.4.0 P1): crisp geometric poster art —
     * flat saturated colour fields, hard-edged discs/arcs/bands in
     * six seed-varied compositions. The previous soft-blob sleeves
     * read as blurry placeholders (grey Now Playing hero worst).
     * No microtext at row size; large sleeves (>=384px) carry the
     * album title as real cover typography. Folders keep their
     * glyph over the same field; artists are circle-cropped, so
     * their composition is centred with no caption to slice.
     */
    private fun drawGenerated(seedKey: String, sizePx: Int, accent: Int,
                              folder: Boolean, title: String,
                              subtitle: String = "",
                              caption: Boolean = true,
                              artist: Boolean = false): Bitmap {
        val size = sizePx.coerceIn(48, 768)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val seed = seedKey.hashCode()
        // Saturated poster palettes: deep field, vivid mid, bright pop.
        // No grey/slate palette — a grey sleeve reads as "no art".
        val palettes = listOf(
            Triple(0xFF04222B.toInt(), 0xFF0E7C86.toInt(), 0xFF5EEAD4.toInt()),
            Triple(0xFF0A1E3C.toInt(), 0xFF2563EB.toInt(), 0xFF7DD3FC.toInt()),
            Triple(0xFF06281E.toInt(), 0xFF059669.toInt(), 0xFF6EE7B7.toInt()),
            Triple(0xFF2B0A1E.toInt(), 0xFFBE185D.toInt(), 0xFFF9A8D4.toInt()),
            Triple(0xFF1E1B4B.toInt(), 0xFF6D28D9.toInt(), 0xFFC4B5FD.toInt()),
            Triple(0xFF2A1503.toInt(), 0xFFD97706.toInt(), 0xFFFCD34D.toInt()),
            Triple(0xFF0B2536.toInt(), 0xFF0891B2.toInt(), 0xFF67E8F9.toInt()),
            Triple(0xFF20082E.toInt(), 0xFF9333EA.toInt(), 0xFFE9D5FF.toInt()),
            Triple(0xFF0A2E1F.toInt(), 0xFF16A34A.toInt(), 0xFFBBF7D0.toInt()),
            Triple(0xFF300B12.toInt(), 0xFFE11D48.toInt(), 0xFFFDA4AF.toInt()),
            Triple(0xFF082F2E.toInt(), 0xFF0D9488.toInt(), 0xFF99F6E4.toInt()),
            Triple(0xFF1A0A2E.toInt(), 0xFF7C3AED.toInt(), 0xFFF0ABFC.toInt()),
        )
        // Splitmix-style hash decorrelates palette from composition
        // (v1.4.2 P1): raw hashCode made neighbouring artist names
        // land on the same green arcs / polka dots repeatedly.
        var mix = seed * -1640531527
        mix = mix xor (mix ushr 13); mix *= -2048144789
        mix = mix xor (mix ushr 16)
        val (base, mid, pop) = palettes[abs(mix) % palettes.size]
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val sf = size.toFloat()
        val rnd = kotlin.random.Random(seed)
        // Deep field with a whisper of diagonal light.
        paint.shader = LinearGradient(0f, 0f, sf, sf,
            intArrayOf(Themes.shade(base, 0.16f), base), null, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, sf, sf, paint)
        paint.shader = null
        paint.alpha = 255
        paint.style = Paint.Style.FILL
        fun disc(cx: Float, cy: Float, r: Float, col: Int) {
            paint.color = col; canvas.drawCircle(cx, cy, r, paint)
        }
        fun ring(cx: Float, cy: Float, r: Float, col: Int, wFrac: Float) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = sf * wFrac; paint.color = col
            canvas.drawCircle(cx, cy, r, paint)
            paint.style = Paint.Style.FILL
        }
        val jx = (rnd.nextFloat() - 0.5f) * 0.14f
        val jy = (rnd.nextFloat() - 0.5f) * 0.14f
        // Artists get 8 compositions incl. stripes/dot-grid so
        // circle tiles stop repeating sun/target motifs (v1.4.1 P1).
        when (if (artist) abs(mix / 11) % 8 else abs(mix / 11) % 6) {
            0 -> { // Diagonal split + sun disc
                paint.color = mid
                canvas.drawPath(Path().apply {
                    moveTo(0f, sf * 0.62f); lineTo(sf, sf * 0.30f)
                    lineTo(sf, sf); lineTo(0f, sf); close()
                }, paint)
                disc(sf * (0.68f + jx), sf * (0.34f + jy), sf * 0.21f, pop)
                ring(sf * (0.68f + jx), sf * (0.34f + jy), sf * 0.29f,
                    Themes.withAlpha(pop, 150), 0.022f)
            }
            1 -> { // Concentric arcs from bottom-left corner
                for ((r, col) in listOf(0.95f to mid, 0.74f to pop,
                        0.55f to Themes.shade(mid, 0.25f), 0.38f to pop)) {
                    disc(0f, sf, sf * r, col)
                }
                disc(sf * 0.78f, sf * 0.24f, sf * 0.09f, pop)
            }
            2 -> { // Horizon bands + disc
                val bands = listOf(mid, Themes.shade(mid, 0.22f), pop,
                    Themes.shade(mid, -0.18f))
                var y = sf * 0.52f
                for ((i, col) in bands.withIndex()) {
                    paint.color = col
                    val bh = sf * (0.075f + i * 0.028f)
                    canvas.drawRect(0f, y, sf, y + bh, paint)
                    y += bh + sf * 0.035f
                }
                disc(sf * (0.50f + jx), sf * 0.34f, sf * 0.19f, pop)
            }
            3 -> { // Big ring + diagonal band
                ring(sf * (0.42f + jx), sf * (0.42f + jy), sf * 0.30f, pop, 0.075f)
                disc(sf * (0.42f + jx), sf * (0.42f + jy), sf * 0.10f, mid)
                paint.color = Themes.withAlpha(mid, 235)
                canvas.drawPath(Path().apply {
                    moveTo(0f, sf * 0.86f); lineTo(sf, sf * 0.58f)
                    lineTo(sf, sf * 0.74f); lineTo(0f, sf); close()
                }, paint)
            }
            4 -> { // Layered ridges
                val layers = listOf(
                    Themes.withAlpha(mid, 170) to 0.46f,
                    mid to 0.60f,
                    Themes.shade(mid, -0.22f) to 0.74f)
                for ((col, baseY) in layers) {
                    paint.color = col
                    canvas.drawPath(Path().apply {
                        moveTo(0f, sf * baseY)
                        lineTo(sf * 0.34f, sf * (baseY - 0.20f))
                        lineTo(sf * 0.58f, sf * (baseY - 0.06f))
                        lineTo(sf * 0.80f, sf * (baseY - 0.24f))
                        lineTo(sf, sf * (baseY - 0.10f))
                        lineTo(sf, sf); lineTo(0f, sf); close()
                    }, paint)
                }
                disc(sf * (0.76f + jx), sf * 0.22f, sf * 0.11f, pop)
            }
            6 -> { // Diagonal stripes (artist variety)
                paint.color = mid
                var sx = -sf * 0.4f
                var band = 0
                while (sx < sf * 1.2f) {
                    paint.color = if (band % 2 == 0) mid
                        else Themes.shade(mid, 0.30f)
                    canvas.drawPath(Path().apply {
                        moveTo(sx, sf); lineTo(sx + sf * 0.30f, 0f)
                        lineTo(sx + sf * 0.46f, 0f); lineTo(sx + sf * 0.16f, sf)
                        close()
                    }, paint)
                    sx += sf * 0.30f; band++
                }
                disc(sf * 0.72f, sf * 0.30f, sf * 0.10f, pop)
            }
            7 -> { // Artist monogram disc (v1.4.2 P1: polka-dot
                // grid read as placeholder confetti)
                disc(sf * 0.5f, sf * 0.5f, sf * 0.34f, mid)
                ring(sf * 0.5f, sf * 0.5f, sf * 0.42f,
                    Themes.withAlpha(pop, 170), 0.020f)
                val initial = title.trim().firstOrNull()?.uppercase() ?: "♪"
                paint.color = pop
                paint.typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
                paint.textSize = sf * 0.40f
                paint.textAlign = Paint.Align.CENTER
                canvas.drawText(initial, sf * 0.5f, sf * 0.5f + sf * 0.145f, paint)
                paint.textAlign = Paint.Align.LEFT
            }
            else -> { // Bauhaus quarter discs
                paint.color = mid
                canvas.drawRect(sf * 0.5f, 0f, sf, sf * 0.5f, paint)
                disc(sf * 0.5f, sf * 0.5f, sf * 0.30f, pop)
                disc(sf * 0.5f, sf * 0.5f, sf * 0.17f, base)
                paint.color = Themes.shade(mid, 0.28f)
                canvas.drawRect(0f, sf * 0.78f, sf, sf, paint)
                disc(sf * 0.82f, sf * 0.78f, sf * 0.12f, pop)
            }
        }
        // Fine top sheen so the sleeve feels printed, not flat UI.
        paint.shader = LinearGradient(0f, 0f, 0f, sf,
            intArrayOf(Themes.withAlpha(0xFFFFFFFF.toInt(), 20),
                Themes.withAlpha(0xFFFFFFFF.toInt(), 0),
                Themes.withAlpha(0xFF000000.toInt(), 54)),
            floatArrayOf(0f, 0.4f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, sf, sf, paint)
        paint.shader = null
        paint.alpha = 255
        if (folder) {
            // Solid folder silhouette over a muted field (v1.4.2
            // P1): the stroked glyph + scrim chip stayed busy at
            // row size. One bold shape, pop colour, dark tab line.
            paint.style = Paint.Style.FILL
            paint.color = Themes.withAlpha(0xFF05070A.toInt(), 150)
            canvas.drawRect(0f, 0f, sf, sf, paint)
            val fx = sf * 0.16f; val fy = sf * 0.24f
            val fw = sf * 0.68f; val fh = sf * 0.52f
            paint.color = Themes.shade(mid, 0.18f)
            canvas.drawPath(Path().apply {
                moveTo(fx, fy + fh)
                lineTo(fx, fy)
                lineTo(fx + fw * 0.38f, fy)
                lineTo(fx + fw * 0.52f, fy + fh * 0.24f)
                lineTo(fx + fw, fy + fh * 0.24f)
                lineTo(fx + fw, fy + fh)
                close()
            }, paint)
            paint.color = Themes.withAlpha(pop, 235)
            canvas.drawRoundRect(fx, fy + fh * 0.40f, fx + fw, fy + fh,
                sf * 0.035f, sf * 0.035f, paint)
            paint.style = Paint.Style.FILL
        } else if (caption && size >= 384 && title.isNotBlank()) {
            // Real cover typography on large sleeves only.
            paint.color = Themes.withAlpha(0xFF05070A.toInt(), 120)
            canvas.drawRect(0f, sf * 0.80f, sf, sf, paint)
            paint.color = 0xFFF8FAFC.toInt()
            paint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            paint.textSize = sf * 0.062f
            val label = title.uppercase()
            val maxW = sf * 0.86f
            var text = label
            while (text.length > 4 && paint.measureText(text) > maxW) {
                text = text.dropLast(1)
            }
            if (text != label) text = text.trimEnd() + "…"
            canvas.drawText(text, sf * 0.07f, sf * 0.885f, paint)
            if (subtitle.isNotBlank()) {
                paint.color = Themes.withAlpha(0xFFF8FAFC.toInt(), 190)
                paint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                paint.textSize = sf * 0.042f
                canvas.drawText(subtitle, sf * 0.07f, sf * 0.945f, paint)
            }
        }
        return bmp
    }

    /** Artwork-derived aurora colours: sample a grid, keep saturated
     *  mid-bright pixels, bucket by hue, return up to 4 vivid colours. */
    fun dominantColors(bmp: Bitmap?, accent: Int): List<Int> {
        if (bmp == null) return listOf(accent, 0xFF7C6CF0.toInt(), 0xFF2DD4BF.toInt())
        val buckets = HashMap<Int, LongArray>() // hue bucket -> [r,g,b,count]
        val stepX = (bmp.width / 24).coerceAtLeast(1)
        val stepY = (bmp.height / 24).coerceAtLeast(1)
        var y = 0
        while (y < bmp.height) {
            var x = 0
            while (x < bmp.width) {
                val px = bmp.getPixel(x, y)
                val r = (px shr 16) and 0xFF; val g = (px shr 8) and 0xFF; val b = px and 0xFF
                val mx = maxOf(r, g, b); val mn = minOf(r, g, b)
                if (mx in 50..245 && mx - mn > 28) {
                    val hue = when (mx) {
                        r -> ((g - b).toFloat() / (mx - mn) + 6f) % 6f
                        g -> (b - r).toFloat() / (mx - mn) + 2f
                        else -> (r - g).toFloat() / (mx - mn) + 4f
                    }
                    val bucket = (hue * 2).toInt().coerceIn(0, 11)
                    val acc = buckets.getOrPut(bucket) { LongArray(4) }
                    acc[0] += r; acc[1] += g; acc[2] += b; acc[3]++
                }
                x += stepX
            }
            y += stepY
        }
        val colors = buckets.values.sortedByDescending { it[3] }.take(4).map { acc ->
            val n = acc[3].coerceAtLeast(1)
            val raw = (0xFF shl 24) or ((acc[0] / n).toInt() shl 16) or
                ((acc[1] / n).toInt() shl 8) or (acc[2] / n).toInt()
            // Boost saturation + value so aurora blobs glow, never muddy
            val hsv = FloatArray(3)
            android.graphics.Color.colorToHSV(raw, hsv)
            hsv[1] = (hsv[1] * 1.35f).coerceIn(0.55f, 0.85f)
            hsv[2] = (hsv[2] * 1.20f).coerceIn(0.62f, 0.92f)
            android.graphics.Color.HSVToColor(hsv)
        }
        // Always blend in accent + violet/teal so the aurora stays
        // vibrant even when the sleeve is a single muddy hue.
        return (colors + listOf(accent, 0xFF7C6CF0.toInt(), 0xFF2DD4BF.toInt()))
            .distinct().take(5)
    }
}
