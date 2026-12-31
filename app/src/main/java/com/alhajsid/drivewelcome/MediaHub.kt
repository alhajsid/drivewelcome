package com.alhajsid.drivewelcome

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/** Grants access to other apps' media sessions (now-playing + controls). */
class MediaListenerService : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification?) { MediaHub.refresh() }
    override fun onNotificationRemoved(sbn: StatusBarNotification?) { MediaHub.refresh() }
    override fun onListenerConnected() { MediaHub.refresh() }
}

data class NowPlaying(
    val title: String,
    val artist: String,
    val albumArt: Bitmap?,
    val isPlaying: Boolean,
    val source: String, // "session" | "local" | "none"
    val appLabel: String? = null,
)

data class LocalTrack(val id: Long, val title: String, val artist: String, val uri: Uri, val durationMs: Long)

/**
 * Now-playing from (a) any app's media session via notification access, or
 * (b) the built-in local player ([MusicEngine]). Controls act on whichever
 * is actually playing; if both are paused the local track wins (it is the
 * one this app can always resume). The local-player API below is kept for
 * existing callers and simply delegates to [MusicEngine].
 */
object MediaHub {
    private val main = Handler(Looper.getMainLooper())
    private var appContext: Context? = null
    private var controller: MediaController? = null
    private val listeners = mutableSetOf<() -> Unit>()
    private var engineListenerRegistered = false

    // ---- Local player (delegates to MusicEngine) ----

    val localQueue: List<LocalTrack>
        get() = MusicEngine.queue.map { it.toLocalTrack() }
    val localIndex: Int get() = MusicEngine.currentIndex
    val localPlaying: Boolean get() = MusicEngine.isPlaying
    val localPositionMs: Int get() = MusicEngine.positionMs().toInt()
    val localDurationMs: Int get() = MusicEngine.durationMs().toInt()
    val currentLocal: LocalTrack? get() = MusicEngine.currentSong?.toLocalTrack()

    private fun Song.toLocalTrack(): LocalTrack =
        LocalTrack(
            id = uri.lastPathSegment?.toLongOrNull() ?: uri.hashCode().toLong(),
            title = title, artist = displayArtist, uri = uri, durationMs = durationMs,
        )

    fun init(ctx: Context) {
        appContext = ctx.applicationContext
        MusicEngine.init(ctx)
        if (!engineListenerRegistered) {
            engineListenerRegistered = true
            MusicEngine.addListener { notifyListeners() }
        }
    }

    fun addListener(l: () -> Unit) { synchronized(listeners) { listeners.add(l) } }
    fun removeListener(l: () -> Unit) { synchronized(listeners) { listeners.remove(l) } }
    private fun notifyListeners() {
        val snapshot = synchronized(listeners) { listeners.toList() }
        main.post { snapshot.forEach { it() } }
    }

    fun hasNotificationAccess(ctx: Context): Boolean {
        return try {
            val enabled = android.provider.Settings.Secure.getString(
                ctx.contentResolver, "enabled_notification_listeners") ?: ""
            enabled.contains(ctx.packageName)
        } catch (_: Exception) { false }
    }

    fun refresh() {
        val ctx = appContext ?: return
        try {
            val msm = ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val component = ComponentName(ctx, MediaListenerService::class.java)
            val controllers = msm.getActiveSessions(component)
                .filter { it.packageName != ctx.packageName } // our own session is MusicEngine
            val chosen = controllers.firstOrNull {
                it.playbackState?.state == PlaybackState.STATE_PLAYING
            } ?: controllers.firstOrNull { it.metadata != null }
            if (chosen?.sessionToken != controller?.sessionToken) {
                controller?.unregisterCallback(callback)
                controller = chosen
                controller?.registerCallback(callback, main)
            }
        } catch (_: Exception) {
            // No notification access yet — local player still works.
        }
        notifyListeners()
    }

    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) = notifyListeners()
        override fun onMetadataChanged(metadata: MediaMetadata?) = notifyListeners()
        override fun onSessionDestroyed() { controller = null; refresh() }
    }

    private fun sessionPlaying(): Boolean =
        try { controller?.playbackState?.state == PlaybackState.STATE_PLAYING }
        catch (_: Exception) { false }

    /** "local" if controls should drive MusicEngine, "session" for other apps. */
    private fun activeSource(): String = when {
        MusicEngine.isPlaying -> "local"
        sessionPlaying() -> "session"
        MusicEngine.currentSong != null -> "local"
        try { controller?.metadata != null } catch (_: Exception) { false } -> "session"
        else -> "none"
    }

    fun nowPlaying(ctx: Context): NowPlaying {
        init(ctx)
        when (activeSource()) {
            "local" -> {
                val st = MusicEngine.state(ctx)
                if (st.hasTrack) {
                    return NowPlaying(st.title, st.artist, st.art, st.isPlaying, "local", "DriveWelcome")
                }
            }
            "session" -> {
                val c = controller
                val md = try { c?.metadata } catch (_: Exception) { null }
                if (c != null && md != null) {
                    val title = md.getString(MediaMetadata.METADATA_KEY_TITLE)
                        ?: md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: "Unknown title"
                    val artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST)
                        ?: md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) ?: ""
                    val art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                        ?: md.getBitmap(MediaMetadata.METADATA_KEY_ART)
                    return NowPlaying(title, artist, art, sessionPlaying(), "session",
                        Apps.labelOf(ctx, c.packageName))
                }
            }
        }
        return NowPlaying("Nothing playing", "Tap to open music", null, false, "none")
    }

    fun playPause() {
        val ctx = appContext ?: return
        if (activeSource() == "local") {
            MusicEngine.playPause(ctx)
            return
        }
        val c = controller ?: run { MusicEngine.playPause(ctx); return }
        try {
            if (sessionPlaying()) c.transportControls.pause()
            else c.transportControls.play()
        } catch (_: Exception) {}
    }

    fun next() {
        val ctx = appContext ?: return
        if (activeSource() == "local") { MusicEngine.next(ctx); return }
        try { controller?.transportControls?.skipToNext() } catch (_: Exception) {}
    }

    fun previous() {
        val ctx = appContext ?: return
        if (activeSource() == "local") { MusicEngine.prev(ctx); return }
        try { controller?.transportControls?.skipToPrevious() } catch (_: Exception) {}
    }

    fun seekLocalTo(ms: Int) {
        MusicEngine.seekTo(ms.toLong())
    }

    // ---- Local library (delegates) ----

    /** Synchronous scan + list; call off the UI thread. */
    fun loadLocalTracks(ctx: Context): List<LocalTrack> {
        init(ctx)
        MusicEngine.loadSongs(ctx)
        return MusicEngine.songs.map { it.toLocalTrack() }
    }

    fun playQueue(tracks: List<LocalTrack>, startIndex: Int) {
        val ctx = appContext ?: return
        // Prefer the full Song objects (album/folder/art) when we have them.
        val byUri = MusicEngine.songs.associateBy { it.uri.toString() }
        val songs = tracks.map { t ->
            byUri[t.uri.toString()]
                ?: Song(title = t.title, artist = t.artist, uri = t.uri, durationMs = t.durationMs)
        }
        MusicEngine.playQueue(ctx, songs, startIndex)
    }

    fun stopLocal() {
        MusicEngine.stopAndClear()
    }
}
