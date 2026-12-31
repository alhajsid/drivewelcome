package com.alhajsid.drivewelcome

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

/**
 * Music: now-playing from any app (media session) + built-in local player
 * for songs on the head unit / USB.
 */
class MusicActivity : BaseActivity() {
    private var titleText: TextView? = null
    private var artistText: TextView? = null
    private var artView: ImageView? = null
    private var playButton: TextView? = null
    private var seekBar: SeekBar? = null
    private var timeText: TextView? = null
    private var listContainer: LinearLayout? = null
    private var seeking = false
    private val handler = Handler(Looper.getMainLooper())

    private val mediaListener: () -> Unit = { updateNowPlaying(); renderList() }
    private val progressTick = object : Runnable {
        override fun run() {
            updateProgress()
            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MediaHub.init(this)
        val (root, content) = scaffold("Music", "Now playing + songs on this device")

        // Now playing card
        val npCard = Ui.row(this).apply {
            background = Ui.glass(this@MusicActivity, theme)
            setPadding(Ui.dp(this@MusicActivity, 20f), Ui.dp(this@MusicActivity, 16f),
                Ui.dp(this@MusicActivity, 20f), Ui.dp(this@MusicActivity, 16f))
        }
        artView = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@MusicActivity, 110f), Ui.dp(this@MusicActivity, 110f))
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = Ui.glass(this@MusicActivity, theme, 16f)
            clipToOutline = true
            setImageResource(R.mipmap.ic_launcher)
        }
        npCard.addView(artView)
        npCard.addView(Ui.spacer(this, 20f))
        val npTexts = Ui.col(this).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
        titleText = Ui.text(this, "Nothing playing", 24f, theme.text, Ui.FONT_MED).apply {
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
        }
        artistText = Ui.text(this, "", 15f, theme.subText).apply {
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
        }
        npTexts.addView(titleText)
        npTexts.addView(artistText)
        npTexts.addView(Ui.spacer(this, 0f, 8f))
        seekBar = SeekBar(this).apply {
            max = 1000
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {}
                override fun onStartTrackingTouch(sb: SeekBar?) { seeking = true }
                override fun onStopTrackingTouch(sb: SeekBar?) {
                    seeking = false
                    val dur = MediaHub.localDurationMs
                    if (dur > 0 && sb != null) MediaHub.seekLocalTo(dur * sb.progress / 1000)
                }
            })
        }
        npTexts.addView(seekBar)
        timeText = Ui.text(this, "", 12f, theme.subText)
        npTexts.addView(timeText)
        npCard.addView(npTexts)
        npCard.addView(controlButton("⏮", "Previous") { MediaHub.previous() })
        playButton = controlButton("▶", "Play or pause") { MediaHub.playPause() }
        npCard.addView(playButton)
        npCard.addView(controlButton("⏭", "Next") { MediaHub.next() })
        content.addView(npCard)

        if (!MediaHub.hasNotificationAccess(this)) {
            content.addView(Ui.spacer(this, 0f, 12f))
            val hint = Ui.row(this).apply {
                background = Ui.glass(this@MusicActivity, theme, 14f)
                setPadding(Ui.dp(this@MusicActivity, 18f), Ui.dp(this@MusicActivity, 12f),
                    Ui.dp(this@MusicActivity, 18f), Ui.dp(this@MusicActivity, 12f))
            }
            hint.addView(Ui.text(this,
                "Allow notification access to control Spotify / YouTube Music from here",
                14f, theme.subText).apply {
                layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            })
            hint.addView(Ui.primaryButton(this, "Allow", accent) {
                MainActivity.openNotificationAccess(this)
            })
            content.addView(hint)
        }

        content.addView(sectionTitle("Songs on this device"))
        listContainer = Ui.col(this)
        content.addView(listContainer)
        setContentView(root)

        if (!hasAudioPermission()) {
            val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
                else Manifest.permission.READ_EXTERNAL_STORAGE
            requestPermissions(arrayOf(perm), 51)
        }
        loadTracks()
        updateNowPlaying()
    }

    private fun controlButton(glyph: String, desc: String, onClick: () -> Unit): TextView =
        Ui.text(this, glyph, 26f, theme.text, Ui.FONT, Gravity.CENTER).apply {
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@MusicActivity, 64f), Ui.dp(this@MusicActivity, 64f))
            background = Ui.pill(this@MusicActivity, theme.card, theme.cardStroke)
            contentDescription = desc
            setOnClickListener { onClick() }
        }

    private fun hasAudioPermission(): Boolean {
        val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
            else Manifest.permission.READ_EXTERNAL_STORAGE
        return checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED
    }

    private var tracks: List<LocalTrack> = emptyList()

    private fun loadTracks() {
        Thread {
            val loaded = MediaHub.loadLocalTracks(this)
            runOnUiThread {
                tracks = loaded
                renderList()
            }
        }.apply { isDaemon = true; start() }
    }

    private fun renderList() {
        val container = listContainer ?: return
        container.removeAllViews()
        if (!hasAudioPermission()) {
            container.addView(Ui.text(this,
                "Music permission needed to list songs on this device.", 15f, theme.subText))
            container.addView(Ui.spacer(this, 0f, 10f))
            container.addView(Ui.primaryButton(this, "Allow music access", accent) {
                val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
                    else Manifest.permission.READ_EXTERNAL_STORAGE
                requestPermissions(arrayOf(perm), 51)
            })
            return
        }
        if (tracks.isEmpty()) {
            container.addView(Ui.text(this,
                "No songs found on this device yet. Copy music to the head unit or USB, " +
                "or play from Spotify / YouTube Music — it will show above.", 15f, theme.subText))
            return
        }
        for ((index, track) in tracks.withIndex()) {
            val isCurrent = MediaHub.currentLocal?.id == track.id
            val row = Ui.row(this).apply {
                background = if (isCurrent) Ui.pill(this@MusicActivity, Themes.withAlpha(accent, 40), accent)
                    else Ui.glass(this@MusicActivity, theme, 14f)
                setPadding(Ui.dp(this@MusicActivity, 18f), Ui.dp(this@MusicActivity, 11f),
                    Ui.dp(this@MusicActivity, 18f), Ui.dp(this@MusicActivity, 11f))
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                    bottomMargin = Ui.dp(this@MusicActivity, 8f)
                }
                setOnClickListener {
                    if (isCurrent) MediaHub.playPause()
                    else MediaHub.playQueue(tracks, index)
                }
            }
            row.addView(Ui.text(this, if (isCurrent && MediaHub.localPlaying) "⏸" else "▶",
                16f, accent, Ui.FONT_BOLD, Gravity.CENTER).apply {
                layoutParams = LinearLayout.LayoutParams(Ui.dp(this@MusicActivity, 36f), -2)
            })
            val texts = Ui.col(this).apply { layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
            texts.addView(Ui.text(this, track.title, 16f, theme.text, Ui.FONT_MED).apply {
                maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            })
            texts.addView(Ui.text(this, track.artist, 13f, theme.subText).apply {
                maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            })
            row.addView(texts)
            row.addView(Ui.text(this, formatMs(track.durationMs), 13f, theme.subText))
            container.addView(row)
        }
    }

    private fun formatMs(ms: Long): String {
        val totalSec = (ms / 1000).toInt()
        return "%d:%02d".format(totalSec / 60, totalSec % 60)
    }

    private fun updateNowPlaying() {
        val np = MediaHub.nowPlaying(this)
        titleText?.text = np.title
        artistText?.text = when {
            np.source == "none" -> "Play a song below or from another app"
            np.appLabel != null && np.artist.isNotBlank() -> "${np.artist} · ${np.appLabel}"
            np.artist.isNotBlank() -> np.artist
            else -> np.appLabel ?: ""
        }
        playButton?.text = if (np.isPlaying) "⏸" else "▶"
        if (np.albumArt != null) artView?.setImageBitmap(np.albumArt)
        else artView?.setImageResource(R.mipmap.ic_launcher)
        updateProgress()
    }

    private fun updateProgress() {
        val dur = MediaHub.localDurationMs
        val pos = MediaHub.localPositionMs
        if (dur > 0 && MediaHub.currentLocal != null) {
            if (!seeking) seekBar?.progress = (pos * 1000L / dur).toInt()
            seekBar?.visibility = android.view.View.VISIBLE
            timeText?.text = "${formatMs(pos.toLong())} / ${formatMs(dur.toLong())}"
        } else {
            seekBar?.progress = 0
            timeText?.text = ""
        }
    }

    override fun onResume() {
        super.onResume()
        MediaHub.addListener(mediaListener)
        MediaHub.refresh()
        handler.post(progressTick)
        updateNowPlaying()
    }

    override fun onPause() {
        super.onPause()
        MediaHub.removeListener(mediaListener)
        handler.removeCallbacks(progressTick)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>,
                                            grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        loadTracks()
    }
}
