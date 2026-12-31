package com.alhajsid.drivewelcome

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder

/**
 * Foreground playback service: keeps music alive when the driver leaves
 * home (Android Auto, maps, drawer), shows a media notification, and
 * owns the platform MediaSession so steering-wheel / headset / Bluetooth
 * media buttons control DriveWelcome. No androidx — platform APIs only.
 *
 * Manifest (parent to add):
 *   <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
 *   <uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK" />
 *   <service android:name=".MusicService" android:exported="false"
 *       android:foregroundServiceType="mediaPlayback" />
 */
class MusicService : Service() {

    private var session: MediaSession? = null
    private var noisyReceiver: BroadcastReceiver? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        session = MediaSession(this, "DriveWelcomeMusic").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() { MusicEngine.playPause(this@MusicService) }
                override fun onPause() { MusicEngine.pause() }
                override fun onSkipToNext() { MusicEngine.next(this@MusicService) }
                override fun onSkipToPrevious() { MusicEngine.prev(this@MusicService) }
                override fun onSeekTo(pos: Long) { MusicEngine.seekTo(pos) }
                override fun onStop() { MusicEngine.stopAndClear() }
            })
            isActive = true
        }
        // Headphones/USB audio unplugged: pause instead of blasting speakers.
        noisyReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                    MusicEngine.pause()
                }
            }
        }
        try {
            registerReceiver(
                noisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            )
        } catch (_: Exception) { /* ignore */ }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY_PAUSE -> MusicEngine.playPause(this)
            ACTION_NEXT -> MusicEngine.next(this)
            ACTION_PREV -> MusicEngine.prev(this)
            ACTION_STOP -> {
                MusicEngine.stopAndClear()
                stopSelf()
                return START_NOT_STICKY
            }
        }
        if (MusicEngine.currentSong == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        updateSession()
        val notification = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(NOTIF_ID, notification)
            }
        } catch (_: Exception) {
            // FGS start restrictions on some head-unit builds: playback in
            // the singleton continues; notification is best-effort.
            try {
                getSystemService(NotificationManager::class.java)
                    ?.notify(NOTIF_ID, notification)
            } catch (_: Exception) { /* ignore */ }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        noisyReceiver?.let { try { unregisterReceiver(it) } catch (_: Exception) { /* ignore */ } }
        session?.apply { isActive = false; release() }
        session = null
        super.onDestroy()
    }

    private fun createChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Music playback", NotificationManager.IMPORTANCE_LOW)
                    .apply { description = "DriveWelcome local music controls" }
            )
        }
    }

    private fun updateSession() {
        val s = session ?: return
        val song = MusicEngine.currentSong
        val state = if (MusicEngine.isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
        s.setPlaybackState(
            PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
                        PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT or
                        PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SEEK_TO or
                        PlaybackState.ACTION_STOP
                )
                .setState(state, MusicEngine.positionMs(), if (MusicEngine.isPlaying) 1f else 0f)
                .build()
        )
        if (song != null) {
            val meta = MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, song.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, song.displayArtist)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, song.displayAlbum)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, MusicEngine.durationMs())
            AlbumArt.peek(song, 256)?.let {
                meta.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, it)
            } ?: AlbumArt.loadAsync(this, song, 256) { refresh(this) }
            s.setMetadata(meta.build())
        }
    }

    private fun actionIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, MusicService::class.java).setAction(action)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getService(this, requestCode, intent, flags)
    }

    private fun buildNotification(): Notification {
        val song = MusicEngine.currentSong
        val openIntent = PendingIntent.getActivity(
            this, 10,
            Intent(this, MusicActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = Notification.Builder(this, CHANNEL_ID)
        builder
            .setContentTitle(song?.title ?: "DriveWelcome Music")
            .setContentText(song?.displayArtist ?: "")
            .setSubText(song?.displayAlbum ?: "")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(openIntent)
            .setDeleteIntent(actionIntent(ACTION_STOP, 14))
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOnlyAlertOnce(true)
            .setOngoing(MusicEngine.isPlaying)
            .addAction(android.R.drawable.ic_media_previous, "Previous", actionIntent(ACTION_PREV, 11))
            .addAction(
                if (MusicEngine.isPlaying) android.R.drawable.ic_media_pause
                else android.R.drawable.ic_media_play,
                if (MusicEngine.isPlaying) "Pause" else "Play",
                actionIntent(ACTION_PLAY_PAUSE, 12),
            )
            .addAction(android.R.drawable.ic_media_next, "Next", actionIntent(ACTION_NEXT, 13))
        if (song != null) {
            AlbumArt.peek(song, 256)?.let { builder.setLargeIcon(it) }
        }
        session?.sessionToken?.let { token ->
            builder.setStyle(
                Notification.MediaStyle()
                    .setMediaSession(token)
                    .setShowActionsInCompactView(0, 1, 2)
            )
        }
        return builder.build()
    }

    companion object {
        private const val CHANNEL_ID = "drivewelcome_music"
        private const val NOTIF_ID = 421
        const val ACTION_PLAY_PAUSE = "com.alhajsid.drivewelcome.music.PLAY_PAUSE"
        const val ACTION_NEXT = "com.alhajsid.drivewelcome.music.NEXT"
        const val ACTION_PREV = "com.alhajsid.drivewelcome.music.PREV"
        const val ACTION_STOP = "com.alhajsid.drivewelcome.music.STOP"

        /** Start/update the foreground service to mirror player state. */
        fun refresh(context: Context) {
            if (MusicEngine.currentSong == null) return
            val intent = Intent(context, MusicService::class.java)
            try {
                context.startForegroundService(intent)
            } catch (_: Exception) {
                // Background-start restriction: singleton playback continues.
            }
        }

        fun stop(context: Context) {
            try { context.stopService(Intent(context, MusicService::class.java)) }
            catch (_: Exception) { /* ignore */ }
        }
    }
}
