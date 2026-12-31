package com.alhajsid.drivewelcome

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.MediaMetadata
import android.media.MediaPlayer
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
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
 * (b) the built-in local music player. Controls act on whichever is active.
 */
object MediaHub {
    private val main = Handler(Looper.getMainLooper())
    private var appContext: Context? = null
    private var controller: MediaController? = null
    private val listeners = mutableSetOf<() -> Unit>()

    // Local player
    private var player: MediaPlayer? = null
    var localQueue: List<LocalTrack> = emptyList()
        private set
    var localIndex: Int = -1
        private set
    val localPlaying: Boolean get() = try { player?.isPlaying == true } catch (_: Exception) { false }
    val localPositionMs: Int get() = try { player?.currentPosition ?: 0 } catch (_: Exception) { 0 }
    val localDurationMs: Int get() = try { player?.duration ?: 0 } catch (_: Exception) { 0 }
    val currentLocal: LocalTrack? get() = localQueue.getOrNull(localIndex)

    fun init(ctx: Context) { appContext = ctx.applicationContext }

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

    fun nowPlaying(ctx: Context): NowPlaying {
        currentLocal?.let { track ->
            if (player != null) {
                return NowPlaying(track.title, track.artist, null, localPlaying, "local", "DriveWelcome")
            }
        }
        val c = controller
        val md = try { c?.metadata } catch (_: Exception) { null }
        if (c != null && md != null) {
            val title = md.getString(MediaMetadata.METADATA_KEY_TITLE)
                ?: md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: "Unknown title"
            val artist = md.getString(MediaMetadata.METADATA_KEY_ARTIST)
                ?: md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) ?: ""
            val art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: md.getBitmap(MediaMetadata.METADATA_KEY_ART)
            val playing = c.playbackState?.state == PlaybackState.STATE_PLAYING
            return NowPlaying(title, artist, art, playing, "session", Apps.labelOf(ctx, c.packageName))
        }
        return NowPlaying("Nothing playing", "Tap to open music", null, false, "none")
    }

    fun playPause() {
        if (player != null && currentLocal != null) {
            try {
                if (player!!.isPlaying) player!!.pause() else player!!.start()
            } catch (_: Exception) {}
            notifyListeners(); return
        }
        val c = controller ?: return
        try {
            if (c.playbackState?.state == PlaybackState.STATE_PLAYING) c.transportControls.pause()
            else c.transportControls.play()
        } catch (_: Exception) {}
    }

    fun next() {
        if (player != null && localQueue.isNotEmpty()) { playLocal((localIndex + 1) % localQueue.size); return }
        try { controller?.transportControls?.skipToNext() } catch (_: Exception) {}
    }

    fun previous() {
        if (player != null && localQueue.isNotEmpty()) {
            if (localPositionMs > 4000) { player?.seekTo(0); notifyListeners() }
            else playLocal((localIndex - 1 + localQueue.size) % localQueue.size)
            return
        }
        try { controller?.transportControls?.skipToPrevious() } catch (_: Exception) {}
    }

    fun seekLocalTo(ms: Int) {
        try { player?.seekTo(ms) } catch (_: Exception) {}
        notifyListeners()
    }

    // ---- Local library ----

    fun loadLocalTracks(ctx: Context): List<LocalTrack> {
        val tracks = ArrayList<LocalTrack>()
        try {
            val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            val projection = arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.DURATION,
            )
            val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
            ctx.contentResolver.query(collection, projection, selection, null,
                "${MediaStore.Audio.Media.TITLE} ASC")?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    tracks.add(LocalTrack(
                        id = id,
                        title = cursor.getString(titleCol) ?: "Unknown",
                        artist = cursor.getString(artistCol) ?: "Unknown artist",
                        uri = Uri.withAppendedPath(collection, id.toString()),
                        durationMs = cursor.getLong(durCol),
                    ))
                }
            }
        } catch (_: Exception) {}
        return tracks
    }

    fun playQueue(tracks: List<LocalTrack>, startIndex: Int) {
        localQueue = tracks
        playLocal(startIndex)
    }

    private fun playLocal(index: Int) {
        val ctx = appContext ?: return
        val track = localQueue.getOrNull(index) ?: return
        localIndex = index
        try {
            player?.release()
            player = MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build())
                setDataSource(ctx, track.uri)
                setOnPreparedListener { it.start(); notifyListeners() }
                setOnCompletionListener { next() }
                setOnErrorListener { _, _, _ -> notifyListeners(); true }
                prepareAsync()
            }
        } catch (_: Exception) {}
        notifyListeners()
    }

    fun stopLocal() {
        try { player?.release() } catch (_: Exception) {}
        player = null
        localIndex = -1
        notifyListeners()
    }
}
