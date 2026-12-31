package com.alhajsid.drivewelcome

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import kotlin.math.roundToInt
import kotlin.random.Random

/** One local song from MediaStore (internal storage or removable/USB). */
data class Song(
    val title: String,
    val artist: String,
    val uri: Uri,
    val durationMs: Long,
    val album: String = "",
    val albumId: Long = -1L,
    val folder: String = "",
    val dateAddedSec: Long = 0L,
) {
    val displayTitle: String
        get() = if (artist.isBlank() || artist == "<unknown>") title else "$title — $artist"
    val displayArtist: String
        get() = if (artist.isBlank() || artist == "<unknown>") "Unknown artist" else artist
    val displayAlbum: String
        get() = if (album.isBlank() || album == "<unknown>") "Unknown album" else album
    val displayFolder: String
        get() = folder.trim('/').ifBlank { "Internal storage" }
}

enum class RepeatMode { OFF, ALL, ONE }
enum class SongSort { TITLE, ARTIST, ALBUM, DURATION, RECENTLY_ADDED }

/** Pure library logic (no Android media), ported from OpenCluster. */
object MusicLogic {
    fun formatDuration(ms: Long): String {
        if (ms <= 0) return "0:00"
        val totalSec = ms / 1000
        val h = totalSec / 3600; val m = (totalSec % 3600) / 60; val s = totalSec % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    fun sortSongs(songs: List<Song>, sort: SongSort): List<Song> = when (sort) {
        SongSort.TITLE -> songs.sortedBy { it.title.lowercase() }
        SongSort.ARTIST -> songs.sortedWith(compareBy({ it.displayArtist.lowercase() }, { it.title.lowercase() }))
        SongSort.ALBUM -> songs.sortedWith(compareBy({ it.displayAlbum.lowercase() }, { it.title.lowercase() }))
        SongSort.DURATION -> songs.sortedByDescending { it.durationMs }
        SongSort.RECENTLY_ADDED -> songs.sortedByDescending { it.dateAddedSec }
    }

    fun filterSongs(songs: List<Song>, query: String): List<Song> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return songs
        return songs.filter {
            it.title.lowercase().contains(q) || it.displayArtist.lowercase().contains(q) ||
                it.displayAlbum.lowercase().contains(q) || it.displayFolder.lowercase().contains(q)
        }
    }

    /** Group preserving first-seen order; groups sorted by name. */
    fun groupSongs(songs: List<Song>, key: (Song) -> String): List<Pair<String, List<Song>>> =
        songs.groupBy(key).entries.sortedBy { it.key.lowercase() }.map { it.key to it.value }

    /** Shuffle order over queue indices, current song first (never lost). */
    fun shuffleOrder(size: Int, current: Int, random: Random = Random.Default): List<Int> {
        if (size <= 0) return emptyList()
        val rest = (0 until size).filter { it != current }.shuffled(random)
        return if (current in 0 until size) listOf(current) + rest else rest
    }

    /**
     * Index to play when a song finishes by itself, or -1 to stop.
     * [order] is the play order (identity when shuffle is off).
     */
    fun autoNextIndex(order: List<Int>, orderPos: Int, repeat: RepeatMode): Int = when {
        order.isEmpty() -> -1
        repeat == RepeatMode.ONE -> order.getOrElse(orderPos) { order.first() }
        orderPos + 1 < order.size -> order[orderPos + 1]
        repeat == RepeatMode.ALL -> order.first()
        else -> -1
    }
}

/** Equalizer shape for one band layout, read from the device effect. */
data class EqBandInfo(
    val bandCount: Int,
    val centerFreqHz: List<Int>,
    val minLevelMb: Int,
    val maxLevelMb: Int,
)

/**
 * Full local music player core: platform MediaPlayer + MediaStore,
 * zero dependencies. Process-wide singleton; [MusicService] keeps it
 * alive in the background with a media session + notification so
 * steering-wheel / headset buttons work. Audio focus pauses politely
 * for projection/navigation. Next track is pre-prepared and handed to
 * MediaPlayer.setNextMediaPlayer for gapless-ish transitions.
 *
 * Music state (favourites / recents / resume / modes / EQ) lives in its
 * own SharedPreferences file so this file never needs Prefs.kt changes.
 *
 * Home-widget contract:
 *   MusicEngine.state(ctx): State
 *   MusicEngine.playPause(ctx) / next(ctx) / prev(ctx)
 *   MusicEngine.playAll(ctx, shuffle)
 *   MusicEngine.addListener(l) / removeListener(l)  (called on main thread)
 */
object MusicEngine {

    /** Snapshot for the home widget / mini player. */
    data class State(
        val title: String,
        val artist: String,
        val album: String,
        val isPlaying: Boolean,
        val positionMs: Long,
        val durationMs: Long,
        val art: Bitmap?,
        val hasTrack: Boolean,
        val source: String, // "local" | "none"
    )

    /** Whole library as loaded from MediaStore. */
    var songs: List<Song> = emptyList()
        private set
    /** Current play queue (may be an album/artist/folder/favourites subset). */
    var queue: List<Song> = emptyList()
        private set
    var currentIndex: Int = -1
        private set
    var isPlaying: Boolean = false
        private set
    var lastError: String? = null
        private set
    var shuffle: Boolean = false
        private set
    var repeatMode: RepeatMode = RepeatMode.ALL
        private set
    var sort: SongSort = SongSort.TITLE
        private set
    var sleepTimerEndsAtMs: Long = 0L
        private set
    var eqPresetName: String = "Flat"
        private set
    var eqEnabled: Boolean = true
        private set
    /** True once a MediaStore scan has finished (even if it found nothing). */
    var libraryLoaded: Boolean = false
        private set

    private val listeners = mutableSetOf<() -> Unit>()
    fun addListener(l: () -> Unit) { synchronized(listeners) { listeners.add(l) } }
    fun removeListener(l: () -> Unit) { synchronized(listeners) { listeners.remove(l) } }

    private var player: MediaPlayer? = null
    private var nextPlayer: MediaPlayer? = null
    private var preparedNextIndex: Int = -1
    private var equalizer: Equalizer? = null
    private var eqLevelsMb: List<Int> = emptyList()
    private var cachedEqInfo: EqBandInfo? = null
    private var appContext: Context? = null
    private var sp: SharedPreferences? = null
    private var resumeOnFocusGain = false
    private var focusRequest: AudioFocusRequest? = null
    private var playOrder: List<Int> = emptyList()
    private var orderPos: Int = -1
    private var pendingSeekMs: Long = 0L
    private var loadInFlight = false
    private val handler = Handler(Looper.getMainLooper())
    private var sleepRunnable: Runnable? = null

    // Persist resume position quietly while playing (process death / sleep).
    private val positionSaver = object : Runnable {
        override fun run() {
            if (isPlaying) {
                savePosition()
                handler.postDelayed(this, 5000)
            }
        }
    }

    val currentSong: Song? get() = queue.getOrNull(currentIndex)
    val favorites: Set<String>
        get() = sp?.getStringSet(KEY_FAVORITES, emptySet()) ?: emptySet()
    val recents: List<Song>
        get() {
            val byUri = songs.associateBy { it.uri.toString() }
            val stored = sp?.getString(KEY_RECENTS, "")?.split("\n")?.filter { it.isNotBlank() }
                ?: emptyList()
            return stored.mapNotNull { byUri[it] }
        }
    fun isFavorite(song: Song): Boolean = song.uri.toString() in favorites
    fun favoriteSongs(): List<Song> = songs.filter { isFavorite(it) }

    // ---- Init / permission ----

    fun requiredPermission(sdk: Int = Build.VERSION.SDK_INT): String =
        if (sdk >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    fun hasPermission(context: Context): Boolean =
        context.checkSelfPermission(requiredPermission()) == PackageManager.PERMISSION_GRANTED

    /**
     * Remember context + restore modes. If we have permission and the
     * library has not been scanned yet, scan on a background thread and
     * notify listeners when done (restores last song, paused, for home).
     */
    fun init(context: Context) {
        ensurePrefs(context)
        if (!libraryLoaded && !loadInFlight && hasPermission(context)) {
            loadSongsAsync(context)
        }
    }

    private fun ensurePrefs(context: Context) {
        appContext = context.applicationContext
        if (sp == null) {
            val prefs = context.applicationContext
                .getSharedPreferences("drivewelcome_music", Context.MODE_PRIVATE)
            sp = prefs
            shuffle = prefs.getBoolean(KEY_SHUFFLE, false)
            repeatMode = runCatching { RepeatMode.valueOf(prefs.getString(KEY_REPEAT, "ALL")!!) }
                .getOrDefault(RepeatMode.ALL)
            sort = runCatching { SongSort.valueOf(prefs.getString(KEY_SORT, "TITLE")!!) }
                .getOrDefault(SongSort.TITLE)
            eqPresetName = prefs.getString(KEY_EQ_PRESET, "Flat") ?: "Flat"
            eqEnabled = prefs.getBoolean(KEY_EQ_ENABLED, true)
            eqLevelsMb = prefs.getString(KEY_EQ_LEVELS, "")
                ?.split(",")?.mapNotNull { it.trim().toIntOrNull() } ?: emptyList()
        }
    }

    // ---- Home-widget facade ----

    fun state(ctx: Context): State {
        init(ctx)
        val song = currentSong
        if (song == null) {
            return State("", "", "", false, 0L, 0L, null, hasTrack = false, source = "none")
        }
        var art = AlbumArt.peek(song, ART_WIDGET_PX)
        if (art == null) {
            // Load off-thread; listeners fire again when the bitmap lands.
            AlbumArt.loadAsync(ctx, song, ART_WIDGET_PX) { notifyChanged() }
            art = AlbumArt.placeholder(song, ART_WIDGET_PX, Prefs(ctx).accentColor)
        }
        return State(
            title = song.title,
            artist = song.displayArtist,
            album = song.displayAlbum,
            isPlaying = isPlaying,
            positionMs = positionMs(),
            durationMs = durationMs(),
            art = art,
            hasTrack = true,
            source = "local",
        )
    }

    fun playPause(ctx: Context) {
        ensurePrefs(ctx)
        when {
            player != null && isPlaying -> pause()
            player != null && currentSong != null -> resumePlayer(ctx)
            currentSong != null -> startCurrent() // restored last song + position
            songs.isNotEmpty() -> playQueue(ctx, songs, 0)
            else -> playAll(ctx)
        }
    }

    fun next(ctx: Context) {
        ensurePrefs(ctx)
        if (queue.isEmpty()) return
        val idx = stepIndex(+1) ?: return
        savePosition()
        currentIndex = idx
        pendingSeekMs = 0L
        startCurrent()
    }

    fun prev(ctx: Context) {
        ensurePrefs(ctx)
        if (queue.isEmpty()) return
        // Standard behaviour: >3 s in, prev restarts the song.
        if (player != null && positionMs() > 3000 && currentIndex in queue.indices) {
            seekTo(0L)
            return
        }
        val idx = stepIndex(-1) ?: return
        savePosition()
        currentIndex = idx
        pendingSeekMs = 0L
        startCurrent()
    }

    /** Home "play my music": scan first if needed; no permission -> open player. */
    fun playAll(ctx: Context, shuffle: Boolean = false) {
        ensurePrefs(ctx)
        if (songs.isNotEmpty()) {
            if (shuffle) shuffleAll(ctx, songs) else playAllList(ctx, songs)
            return
        }
        if (!hasPermission(ctx)) {
            try { ctx.startActivity(openIntent(ctx)) } catch (_: Exception) { /* ignore */ }
            return
        }
        loadSongsAsync(ctx) {
            if (songs.isNotEmpty()) {
                if (shuffle) shuffleAll(ctx, songs) else playAllList(ctx, songs)
            } else {
                try { ctx.startActivity(openIntent(ctx)) } catch (_: Exception) { /* ignore */ }
            }
        }
    }

    fun openIntent(ctx: Context): Intent =
        Intent(ctx, MusicActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    // ---- Library ----

    private val loadCallbacks = mutableListOf<() -> Unit>()

    fun loadSongsAsync(context: Context, onDone: (() -> Unit)? = null) {
        ensurePrefs(context)
        if (onDone != null) synchronized(loadCallbacks) { loadCallbacks.add(onDone) }
        if (loadInFlight) return
        loadInFlight = true
        val appCtx = context.applicationContext
        Thread {
            try { loadSongs(appCtx) } catch (_: Exception) { /* loadSongs guards itself */ }
            loadInFlight = false
            val callbacks = synchronized(loadCallbacks) {
                val copy = loadCallbacks.toList(); loadCallbacks.clear(); copy
            }
            if (callbacks.isNotEmpty()) handler.post { callbacks.forEach { it() } }
        }.apply { isDaemon = true; name = "music-library-scan"; start() }
    }

    /** Synchronous MediaStore scan (call off the UI thread). Returns song count. */
    fun loadSongs(context: Context): Int {
        ensurePrefs(context)
        if (!hasPermission(context)) {
            libraryLoaded = false
            notifyChanged()
            return songs.size
        }
        val found = mutableListOf<Song>()
        val uris = mutableListOf(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI)
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                MediaStore.getExternalVolumeNames(context).forEach { volume ->
                    val u = MediaStore.Audio.Media.getContentUri(volume)
                    if (u !in uris) uris.add(u)
                }
            } catch (_: Exception) { /* external URI above still covers internal */ }
        }
        val projection = mutableListOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DATE_ADDED,
        )
        if (Build.VERSION.SDK_INT >= 29) projection.add(MediaStore.Audio.Media.RELATIVE_PATH)
        else @Suppress("DEPRECATION") projection.add(MediaStore.Audio.Media.DATA)
        // Longer than 10 s: real songs, not ringtones/notification blips.
        // Deliberately not IS_MUSIC-only — files copied to a head unit or
        // USB stick are not always flagged as music by the media scanner.
        val selection = "${MediaStore.Audio.Media.DURATION} > 10000"
        for (base in uris) {
            try {
                context.contentResolver.query(base, projection.toTypedArray(), selection, null, null)
                    ?.use { c ->
                        fun col(name: String) = c.getColumnIndex(name)
                        val idCol = col(MediaStore.Audio.Media._ID)
                        val titleCol = col(MediaStore.Audio.Media.TITLE)
                        val artistCol = col(MediaStore.Audio.Media.ARTIST)
                        val durCol = col(MediaStore.Audio.Media.DURATION)
                        val albumCol = col(MediaStore.Audio.Media.ALBUM)
                        val albumIdCol = col(MediaStore.Audio.Media.ALBUM_ID)
                        val addedCol = col(MediaStore.Audio.Media.DATE_ADDED)
                        val pathCol = col(
                            if (Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.RELATIVE_PATH
                            else @Suppress("DEPRECATION") MediaStore.Audio.Media.DATA
                        )
                        while (c.moveToNext()) {
                            val title = c.getString(titleCol)?.takeIf { it.isNotBlank() } ?: continue
                            val rawPath = if (pathCol >= 0) c.getString(pathCol) ?: "" else ""
                            val folder = if (Build.VERSION.SDK_INT >= 29) rawPath.trim('/')
                            else rawPath.substringBeforeLast('/', "").substringAfterLast('/')
                            found.add(
                                Song(
                                    title = title,
                                    artist = if (artistCol >= 0) c.getString(artistCol) ?: "" else "",
                                    uri = ContentUris.withAppendedId(base, c.getLong(idCol)),
                                    durationMs = c.getLong(durCol),
                                    album = if (albumCol >= 0) c.getString(albumCol) ?: "" else "",
                                    albumId = if (albumIdCol >= 0) c.getLong(albumIdCol) else -1L,
                                    folder = folder,
                                    dateAddedSec = if (addedCol >= 0) c.getLong(addedCol) else 0L,
                                )
                            )
                        }
                    }
            } catch (_: Exception) {
                // One unreadable volume must not hide the others.
            }
        }
        val deduped = MusicLogic.sortSongs(found.distinctBy { it.uri.toString() }, sort)
        val currentUri = currentSong?.uri
        songs = deduped
        libraryLoaded = true
        if (currentUri != null) {
            // Keep queue as-is (it may be a subset); just re-anchor the index.
            val qi = queue.indexOfFirst { it.uri == currentUri }
            if (qi >= 0) currentIndex = qi
        } else if (deduped.isNotEmpty()) {
            restoreLastSong()
        }
        rebuildOrder()
        notifyChanged()
        return songs.size
    }

    /** Resume where the driver left off: last song + position, paused. */
    private fun restoreLastSong() {
        val prefs = sp ?: return
        val lastUri = prefs.getString(KEY_LAST_URI, null) ?: run {
            if (queue.isEmpty()) queue = songs
            return
        }
        val idx = songs.indexOfFirst { it.uri.toString() == lastUri }
        if (idx < 0) {
            if (queue.isEmpty()) queue = songs
            return
        }
        queue = songs
        currentIndex = idx
        pendingSeekMs = prefs.getLong(KEY_LAST_POS, 0L)
    }

    // ---- Modes / prefs-backed state ----

    fun setShuffle(context: Context, on: Boolean) {
        ensurePrefs(context)
        shuffle = on
        sp?.edit()?.putBoolean(KEY_SHUFFLE, on)?.apply()
        rebuildOrder()
        invalidatePreparedNext()
        prepareNext()
        notifyChanged()
    }

    fun cycleRepeat(context: Context): RepeatMode {
        ensurePrefs(context)
        repeatMode = when (repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        sp?.edit()?.putString(KEY_REPEAT, repeatMode.name)?.apply()
        invalidatePreparedNext(); prepareNext()
        notifyChanged()
        return repeatMode
    }

    fun setSort(context: Context, newSort: SongSort) {
        ensurePrefs(context)
        sort = newSort
        sp?.edit()?.putString(KEY_SORT, newSort.name)?.apply()
        songs = MusicLogic.sortSongs(songs, sort)
        notifyChanged()
    }

    fun toggleFavorite(context: Context, song: Song): Boolean {
        ensurePrefs(context)
        val key = song.uri.toString()
        val cur = favorites.toMutableSet()
        val nowFav = if (key in cur) { cur.remove(key); false } else { cur.add(key); true }
        sp?.edit()?.putStringSet(KEY_FAVORITES, cur)?.apply()
        notifyChanged()
        return nowFav
    }

    fun setSleepTimer(minutes: Int) {
        sleepRunnable?.let { handler.removeCallbacks(it) }
        sleepRunnable = null
        sleepTimerEndsAtMs = if (minutes > 0) System.currentTimeMillis() + minutes * 60_000L else 0L
        if (minutes > 0) {
            val r = Runnable {
                sleepTimerEndsAtMs = 0L
                pause()
            }
            sleepRunnable = r
            handler.postDelayed(r, minutes * 60_000L)
        }
        notifyChanged()
    }

    // ---- Equalizer ----

    /**
     * Named presets as gain curves in dB across 5 reference bands
     * (bass -> treble); interpolated to whatever band count the device has.
     */
    val EQ_PRESETS: List<Pair<String, List<Float>>> = listOf(
        "Flat" to listOf(0f, 0f, 0f, 0f, 0f),
        "Bass" to listOf(6f, 4f, 1f, 0f, 0f),
        "Vocal" to listOf(-2f, 1f, 4f, 3f, 1f),
        "Rock" to listOf(5f, 2f, -1f, 2f, 5f),
        "Pop" to listOf(2f, 3f, 1f, 2f, 3f),
        "Jazz" to listOf(3f, 2f, 0f, 2f, 4f),
        "Classical" to listOf(3f, 1f, 0f, 1f, 3f),
        "Dance" to listOf(6f, 3f, 0f, 2f, 4f),
        "Acoustic" to listOf(3f, 2f, 1f, 2f, 2f),
        "Treble" to listOf(0f, 0f, 1f, 4f, 6f),
    )

    /**
     * Band layout of this device's equalizer. Reads the live effect when a
     * track is loaded, otherwise probes the output mix; falls back to the
     * common 5-band layout so the EQ screen always renders. Settings are
     * persisted either way and applied to the player session on play.
     */
    fun eqBandInfo(context: Context): EqBandInfo {
        ensurePrefs(context)
        cachedEqInfo?.let { return it }
        val info = readEqInfo(equalizer) ?: probeEqInfo() ?: DEFAULT_EQ_INFO
        cachedEqInfo = info
        return info
    }

    private fun readEqInfo(eq: Equalizer?): EqBandInfo? {
        if (eq == null) return null
        return try {
            val count = eq.numberOfBands.toInt()
            if (count <= 0) return null
            val range = eq.bandLevelRange // [min, max] millibels
            EqBandInfo(
                bandCount = count,
                centerFreqHz = (0 until count).map { eq.getCenterFreq(it.toShort()) / 1000 },
                minLevelMb = range[0].toInt(),
                maxLevelMb = range[1].toInt(),
            )
        } catch (_: Exception) { null }
    }

    private fun probeEqInfo(): EqBandInfo? {
        var probe: Equalizer? = null
        return try {
            val session = try { player?.audioSessionId ?: 0 } catch (_: Exception) { 0 }
            probe = Equalizer(0, session)
            readEqInfo(probe)
        } catch (_: Exception) {
            null
        } finally {
            try { probe?.release() } catch (_: Exception) { /* ignore */ }
        }
    }

    /** Current band levels in millibels, sized to [info]. */
    fun eqLevels(context: Context, info: EqBandInfo = eqBandInfo(context)): List<Int> {
        val stored = eqLevelsMb
        if (stored.size == info.bandCount) {
            return stored.map { it.coerceIn(info.minLevelMb, info.maxLevelMb) }
        }
        val preset = EQ_PRESETS.firstOrNull { it.first == eqPresetName }
        if (preset != null) return presetLevels(preset.second, info)
        // Custom levels from a different band count: resample by position.
        return (0 until info.bandCount).map { i ->
            val src = if (stored.isEmpty() || info.bandCount <= 1) 0
            else (i.toFloat() / (info.bandCount - 1) * (stored.size - 1)).roundToInt()
            (stored.getOrNull(src) ?: 0).coerceIn(info.minLevelMb, info.maxLevelMb)
        }
    }

    private fun presetLevels(curveDb: List<Float>, info: EqBandInfo): List<Int> =
        (0 until info.bandCount).map { i ->
            val pos = if (info.bandCount <= 1) 0f
            else i.toFloat() / (info.bandCount - 1) * (curveDb.size - 1)
            val lo = pos.toInt().coerceIn(0, curveDb.size - 1)
            val hi = (lo + 1).coerceAtMost(curveDb.size - 1)
            val frac = pos - lo
            val db = curveDb[lo] + (curveDb[hi] - curveDb[lo]) * frac
            (db * 100).roundToInt().coerceIn(info.minLevelMb, info.maxLevelMb)
        }

    fun setEqPreset(context: Context, name: String) {
        ensurePrefs(context)
        val preset = EQ_PRESETS.firstOrNull { it.first == name } ?: return
        eqPresetName = name
        eqLevelsMb = presetLevels(preset.second, eqBandInfo(context))
        persistEq()
        applyEqToLive()
        notifyChanged()
    }

    fun setEqBand(context: Context, band: Int, levelMb: Int) {
        ensurePrefs(context)
        val info = eqBandInfo(context)
        if (band !in 0 until info.bandCount) return
        val levels = eqLevels(context, info).toMutableList()
        levels[band] = levelMb.coerceIn(info.minLevelMb, info.maxLevelMb)
        eqLevelsMb = levels
        eqPresetName = "Custom"
        persistEq()
        applyEqToLive()
        notifyChanged()
    }

    fun setEqEnabled(context: Context, on: Boolean) {
        ensurePrefs(context)
        eqEnabled = on
        persistEq()
        applyEqToLive()
        notifyChanged()
    }

    private fun persistEq() {
        sp?.edit()
            ?.putString(KEY_EQ_PRESET, eqPresetName)
            ?.putBoolean(KEY_EQ_ENABLED, eqEnabled)
            ?.putString(KEY_EQ_LEVELS, eqLevelsMb.joinToString(","))
            ?.apply()
    }

    /** Push persisted EQ into the live effect (creating it if needed). */
    private fun applyEqToLive() {
        val p = player ?: return
        try {
            val eq = equalizer ?: Equalizer(0, p.audioSessionId).also { equalizer = it }
            readEqInfo(eq)?.let { cachedEqInfo = it }
            val info = cachedEqInfo ?: DEFAULT_EQ_INFO
            val levels = eqLevels(appContext ?: return, info)
            for (band in 0 until minOf(info.bandCount, eq.numberOfBands.toInt())) {
                eq.setBandLevel(band.toShort(), levels[band].toShort())
            }
            eq.enabled = eqEnabled
        } catch (_: Exception) {
            // Many head units have no usable effect; settings stay saved.
        }
    }

    /** (Re)attach the equalizer to a fresh player session. */
    private fun attachEq() {
        try { equalizer?.release() } catch (_: Exception) { /* ignore */ }
        equalizer = null
        applyEqToLive()
    }

    fun audioSessionId(): Int = try { player?.audioSessionId ?: 0 } catch (_: Exception) { 0 }

    // ---- Playback ----

    /** Play [index] from the whole library. */
    fun play(context: Context, index: Int) {
        if (index !in songs.indices) return
        playQueue(context, songs, index)
    }

    /** Play [list] as the queue starting at [index] — album/artist/folder/favourites. */
    fun playQueue(context: Context, list: List<Song>, index: Int, shuffleStart: Boolean = false) {
        if (list.isEmpty() || index !in list.indices) return
        ensurePrefs(context)
        savePosition()
        queue = list
        currentIndex = index
        if (shuffleStart && !shuffle) {
            shuffle = true
            sp?.edit()?.putBoolean(KEY_SHUFFLE, true)?.apply()
        }
        rebuildOrder()
        pendingSeekMs = 0L
        startCurrent()
    }

    fun playAllList(context: Context, list: List<Song>) {
        if (list.isEmpty()) return
        if (shuffle) setShuffle(context, false)
        playQueue(context, list, 0)
    }

    fun shuffleAll(context: Context, list: List<Song> = songs) {
        if (list.isEmpty()) return
        ensurePrefs(context)
        queue = list
        currentIndex = Random.nextInt(list.size)
        shuffle = true
        sp?.edit()?.putBoolean(KEY_SHUFFLE, true)?.apply()
        rebuildOrder()
        pendingSeekMs = 0L
        startCurrent()
    }

    /** Jump to a queue position (up-next list tap). */
    fun playQueueIndex(context: Context, index: Int) {
        if (index !in queue.indices) return
        ensurePrefs(context)
        savePosition()
        currentIndex = index
        rebuildOrder()
        pendingSeekMs = 0L
        startCurrent()
    }

    private fun resumePlayer(context: Context) {
        val p = player ?: return
        if (requestFocus()) {
            try {
                p.start(); isPlaying = true
            } catch (_: Exception) {
                startCurrent(); return
            }
        }
        handler.removeCallbacks(positionSaver)
        handler.postDelayed(positionSaver, 5000)
        MusicService.refresh(context)
        notifyChanged()
    }

    fun pause() {
        val p = player ?: run { isPlaying = false; notifyChanged(); return }
        savePosition()
        try { p.pause() } catch (_: Exception) { /* already stopped */ }
        isPlaying = false
        resumeOnFocusGain = false
        handler.removeCallbacks(positionSaver)
        appContext?.let { MusicService.refresh(it) }
        notifyChanged()
    }

    fun seekTo(ms: Long) {
        val p = player
        if (p == null) { pendingSeekMs = ms; notifyChanged(); return }
        try {
            p.seekTo(ms.coerceIn(0L, durationMs().coerceAtLeast(0L)).toInt())
            pendingSeekMs = 0L
        } catch (_: Exception) { /* not prepared */ }
        savePosition()
        appContext?.let { MusicService.refresh(it) }
        notifyChanged()
    }

    fun positionMs(): Long {
        val p = player
        if (p != null) {
            try { return p.currentPosition.toLong() } catch (_: Exception) { /* fall through */ }
        }
        return pendingSeekMs
    }

    fun durationMs(): Long {
        val p = player
        if (p != null) {
            try {
                val d = p.duration.toLong()
                if (d > 0) return d
            } catch (_: Exception) { /* fall through */ }
        }
        return currentSong?.durationMs ?: 0L
    }

    /** Upcoming queue indices in play order (up-next list). */
    fun upNextIndices(limit: Int = 50): List<Int> {
        if (playOrder.isEmpty()) return emptyList()
        val out = mutableListOf<Int>()
        var pos = orderPos
        while (out.size < limit && out.size < playOrder.size) {
            pos = if (pos + 1 < playOrder.size) pos + 1
                  else if (repeatMode == RepeatMode.OFF) break else 0
            if (playOrder[pos] == currentIndex && out.isNotEmpty()) break
            out.add(playOrder[pos])
            if (pos == orderPos) break
        }
        return out
    }

    /** Toggle-off / shutdown: stop playback and release everything. */
    fun stopAndClear() {
        savePosition()
        releasePlayers()
        abandonFocus()
        isPlaying = false
        resumeOnFocusGain = false
        lastError = null
        handler.removeCallbacks(positionSaver)
        setSleepTimer(0)
        appContext?.let { MusicService.stop(it) }
        notifyChanged()
    }

    // ---- Order handling ----

    private fun rebuildOrder() {
        playOrder = when {
            queue.isEmpty() -> emptyList()
            shuffle -> MusicLogic.shuffleOrder(queue.size, currentIndex)
            else -> queue.indices.toList()
        }
        orderPos = playOrder.indexOf(currentIndex)
        if (orderPos < 0 && playOrder.isNotEmpty()) orderPos = 0
    }

    private fun stepIndex(delta: Int): Int? {
        if (playOrder.isEmpty()) rebuildOrder()
        if (playOrder.isEmpty()) return null
        orderPos = (orderPos + delta).mod(playOrder.size)
        return playOrder[orderPos]
    }

    private fun onTrackFinished() {
        val idx = MusicLogic.autoNextIndex(playOrder, orderPos, repeatMode)
        if (idx < 0) {
            isPlaying = false
            savePosition()
            handler.removeCallbacks(positionSaver)
            appContext?.let { MusicService.refresh(it) }
            notifyChanged()
            return
        }
        if (idx == currentIndex && repeatMode == RepeatMode.ONE) {
            pendingSeekMs = 0L
            startCurrent()
            return
        }
        // Gapless hand-off: pre-prepared next player is already rolling.
        val prepared = nextPlayer
        if (prepared != null && preparedNextIndex == idx) {
            val old = player
            player = prepared
            nextPlayer = null
            preparedNextIndex = -1
            try { old?.release() } catch (_: Exception) { /* ignore */ }
            currentIndex = idx
            orderPos = playOrder.indexOf(idx)
            isPlaying = true
            attachListeners(player!!)
            attachEq()
            recordPlayed()
            prepareNext()
            appContext?.let { MusicService.refresh(it) }
            notifyChanged()
            return
        }
        currentIndex = idx
        orderPos = playOrder.indexOf(idx)
        pendingSeekMs = 0L
        startCurrent()
    }

    private fun startCurrent() {
        val ctx = appContext ?: return
        val song = currentSong ?: return
        lastError = null
        releasePlayers()
        if (!requestFocus()) {
            lastError = "Another app is using audio right now."
            isPlaying = false
            notifyChanged()
            return
        }
        try {
            player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(ctx, song.uri)
                prepare()
                if (pendingSeekMs > 0) {
                    try { seekTo(pendingSeekMs.toInt()) } catch (_: Exception) { /* ignore */ }
                    pendingSeekMs = 0L
                }
                start()
            }
            attachListeners(player!!)
            attachEq()
            isPlaying = true
            recordPlayed()
            prepareNext()
            handler.removeCallbacks(positionSaver)
            handler.postDelayed(positionSaver, 5000)
            MusicService.refresh(ctx)
        } catch (_: Exception) {
            lastError = "Couldn't play \"${song.title}\"."
            isPlaying = false
            releasePlayers()
        }
        notifyChanged()
    }

    private fun attachListeners(p: MediaPlayer) {
        p.setOnCompletionListener { onTrackFinished() }
        p.setOnErrorListener { _, _, _ ->
            lastError = "Couldn't play \"${currentSong?.title ?: "song"}\"."
            isPlaying = false
            releasePlayers()
            appContext?.let { MusicService.refresh(it) }
            notifyChanged()
            true
        }
    }

    /** Pre-prepare the auto-next track for a gapless-ish transition. */
    private fun prepareNext() {
        val ctx = appContext ?: return
        val p = player ?: return
        invalidatePreparedNext()
        val idx = MusicLogic.autoNextIndex(playOrder, orderPos, repeatMode)
        if (idx < 0 || idx == currentIndex) return
        val song = queue.getOrNull(idx) ?: return
        try {
            val np = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(ctx, song.uri)
                prepare()
            }
            p.setNextMediaPlayer(np)
            nextPlayer = np
            preparedNextIndex = idx
        } catch (_: Exception) {
            // Gapless is a bonus; normal startCurrent() path still works.
            nextPlayer = null
            preparedNextIndex = -1
        }
    }

    private fun invalidatePreparedNext() {
        try { player?.setNextMediaPlayer(null) } catch (_: Exception) { /* ignore */ }
        try { nextPlayer?.release() } catch (_: Exception) { /* ignore */ }
        nextPlayer = null
        preparedNextIndex = -1
    }

    private fun recordPlayed() {
        val song = currentSong ?: return
        val prefs = sp ?: return
        val key = song.uri.toString()
        val recents = prefs.getString(KEY_RECENTS, "")?.split("\n")?.filter { it.isNotBlank() }
            ?: emptyList()
        prefs.edit()
            .putString(KEY_LAST_URI, key)
            .putLong(KEY_LAST_POS, 0L)
            .putString(KEY_RECENTS, (listOf(key) + recents.filter { it != key }).take(50).joinToString("\n"))
            .apply()
    }

    private fun savePosition() {
        val song = currentSong ?: return
        val prefs = sp ?: return
        prefs.edit()
            .putString(KEY_LAST_URI, song.uri.toString())
            .putLong(KEY_LAST_POS, positionMs())
            .apply()
    }

    private fun releasePlayers() {
        invalidatePreparedNext()
        try { equalizer?.release() } catch (_: Exception) { /* ignore */ }
        equalizer = null
        try { player?.stop() } catch (_: Exception) { /* not started */ }
        try { player?.release() } catch (_: Exception) { /* already gone */ }
        player = null
    }

    // ---- Audio focus: projection/nav apps win, we pause politely ----

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        val p = player ?: return@OnAudioFocusChangeListener
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                if (isPlaying) {
                    savePosition()
                    try { p.pause() } catch (_: Exception) { /* ignore */ }
                    isPlaying = false
                }
                resumeOnFocusGain = false
                appContext?.let { MusicService.refresh(it) }
                notifyChanged()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (isPlaying) {
                    try { p.pause() } catch (_: Exception) { /* ignore */ }
                    isPlaying = false
                    resumeOnFocusGain = true
                }
                appContext?.let { MusicService.refresh(it) }
                notifyChanged()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                try { p.setVolume(0.25f, 0.25f) } catch (_: Exception) { /* ignore */ }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                try { p.setVolume(1f, 1f) } catch (_: Exception) { /* ignore */ }
                if (resumeOnFocusGain && currentSong != null) {
                    try { p.start(); isPlaying = true } catch (_: Exception) { /* ignore */ }
                }
                resumeOnFocusGain = false
                appContext?.let { MusicService.refresh(it) }
                notifyChanged()
            }
        }
    }

    private fun requestFocus(): Boolean {
        val ctx = appContext ?: return true
        val am = ctx.getSystemService(AudioManager::class.java) ?: return true
        return try {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setOnAudioFocusChangeListener(focusListener, handler)
                .build()
            focusRequest = req
            am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } catch (_: Exception) {
            true // Never let a focus quirk silence the player entirely.
        }
    }

    private fun abandonFocus() {
        val ctx = appContext ?: return
        val am = ctx.getSystemService(AudioManager::class.java) ?: return
        try { focusRequest?.let { am.abandonAudioFocusRequest(it) } } catch (_: Exception) { /* ignore */ }
        focusRequest = null
    }

    private fun notifyChanged() {
        val snapshot = synchronized(listeners) { listeners.toList() }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            snapshot.forEach { try { it.invoke() } catch (_: Exception) { /* UI gone */ } }
        } else {
            handler.post {
                snapshot.forEach { try { it.invoke() } catch (_: Exception) { /* UI gone */ } }
            }
        }
    }

    private const val ART_WIDGET_PX = 192
    private const val KEY_FAVORITES = "favorites"
    private const val KEY_RECENTS = "recents"
    private const val KEY_SHUFFLE = "shuffle"
    private const val KEY_REPEAT = "repeat"
    private const val KEY_SORT = "sort"
    private const val KEY_LAST_URI = "last_uri"
    private const val KEY_LAST_POS = "last_pos"
    private const val KEY_EQ_PRESET = "eq_preset"
    private const val KEY_EQ_ENABLED = "eq_enabled"
    private const val KEY_EQ_LEVELS = "eq_levels"
    private val DEFAULT_EQ_INFO = EqBandInfo(
        bandCount = 5,
        centerFreqHz = listOf(60, 230, 910, 3600, 14000),
        minLevelMb = -1500,
        maxLevelMb = 1500,
    )
}
