package com.alhajsid.drivewelcome

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import java.util.Calendar
import java.util.Locale

/**
 * Reliable welcome greeting — the thing Ignis users complain about
 * ("voice not working", "not on every start").
 *
 * Triggers, all funnelled through one debounce:
 *  - BOOT_COMPLETED / QUICKBOOT_POWERON (manifest receiver)
 *  - SCREEN_ON after the screen was off >= 20s (head-unit sleep/wake)
 *  - USER_PRESENT after a long off period
 *  - Cold start of the launcher after >= 10 min away
 * Duplicate events within 15s collapse into one greeting.
 */
object Greeting {
    const val EXTRA_GREET = "dw_greet"
    private const val DEBOUNCE_MS = 15_000L
    private const val MIN_OFF_MS = 20_000L

    fun greetingLine(name: String): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val part = when (hour) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            in 17..21 -> "Good evening"
            else -> "Welcome back"
        }
        return if (name.isBlank()) part else "$part, $name"
    }

    fun spokenLine(name: String, carName: String): String {
        val base = greetingLine(name)
        return if (carName.isBlank()) "$base. Have a safe drive."
        else "$base. Your $carName is ready. Have a safe drive."
    }

    /** Should a greeting fire now? Pure logic, unit-tested. */
    fun shouldGreet(
        nowMs: Long,
        lastGreetingMs: Long,
        screenOffMs: Long,
        force: Boolean,
        enabled: Boolean,
        setupDone: Boolean,
    ): Boolean {
        if (!enabled || !setupDone) return false
        if (nowMs - lastGreetingMs < DEBOUNCE_MS) return false
        if (force) return true
        // Screen was off long enough to count as a fresh start
        return screenOffMs > 0 && nowMs - screenOffMs >= MIN_OFF_MS
    }

    /**
     * Ask the launcher to greet. If MainActivity is alive it shows the
     * splash; otherwise we launch it (boot / wake from sleep).
     */
    fun requestGreeting(ctx: Context, force: Boolean) {
        val prefs = Prefs(ctx)
        val now = System.currentTimeMillis()
        if (!shouldGreet(now, prefs.lastGreetingMs, prefs.lastScreenOffMs,
                force, prefs.greetingEnabled, prefs.setupDone)) return
        prefs.lastGreetingMs = now
        prefs.lastScreenOffMs = 0L
        val intent = Intent(ctx, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(EXTRA_GREET, true)
        }
        try { ctx.startActivity(intent) } catch (_: Exception) {}
    }
}

/** Speaks the greeting (TTS) and/or plays the user's custom welcome sound. */
class Greeter(private val ctx: Context) {
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingSpeak: String? = null
    private var soundPlayer: MediaPlayer? = null

    fun speak(text: String) {
        if (tts == null) {
            pendingSpeak = text
            tts = TextToSpeech(ctx.applicationContext) { status ->
                ttsReady = status == TextToSpeech.SUCCESS
                if (ttsReady) {
                    try {
                        val result = tts?.setLanguage(Locale.getDefault())
                        if (result == TextToSpeech.LANG_MISSING_DATA ||
                            result == TextToSpeech.LANG_NOT_SUPPORTED) {
                            tts?.setLanguage(Locale.US)
                        }
                        tts?.setSpeechRate(0.96f)
                    } catch (_: Exception) {}
                    pendingSpeak?.let { doSpeak(it) }
                    pendingSpeak = null
                }
            }
        } else if (ttsReady) {
            doSpeak(text)
        } else {
            pendingSpeak = text
        }
    }

    private fun doSpeak(text: String) {
        try {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "dw-greeting")
        } catch (_: Exception) {}
    }

    fun playCustomSound(uriString: String?) {
        if (uriString.isNullOrBlank()) return
        try {
            soundPlayer?.release()
            soundPlayer = MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build())
                setDataSource(ctx, Uri.parse(uriString))
                setOnPreparedListener { it.start() }
                setOnCompletionListener { it.release(); if (soundPlayer === it) soundPlayer = null }
                setOnErrorListener { mp, _, _ -> mp.release(); true }
                prepareAsync()
            }
        } catch (_: Exception) {}
    }

    fun release() {
        try { tts?.stop(); tts?.shutdown() } catch (_: Exception) {}
        tts = null; ttsReady = false
        try { soundPlayer?.release() } catch (_: Exception) {}
        soundPlayer = null
    }
}

/** Manifest receiver: boot / quick-boot. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED,
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON" -> {
                // Give the head unit a moment to settle audio/display.
                Handler(Looper.getMainLooper()).postDelayed({
                    Greeting.requestGreeting(context.applicationContext, force = true)
                }, 1200)
            }
        }
    }
}

/**
 * Application: registers SCREEN_ON/OFF + USER_PRESENT dynamically
 * (manifest receivers can't get these) for as long as the process lives,
 * and forwards wake events to the OBD engine for auto-reconnect.
 */
class DriveWelcomeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        MediaHub.init(this)
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            // OpenCluster wake behaviour (alhaj): adapter ACL link
            // coming back / Bluetooth turning on after sleep must
            // also trigger OBD auto-reconnect — no tap, no restart.
            addAction(android.bluetooth.BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(android.bluetooth.BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(android.bluetooth.BluetoothAdapter.ACTION_STATE_CHANGED)
        }
        registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        Prefs(context).lastScreenOffMs = System.currentTimeMillis()
                        com.alhajsid.drivewelcome.obd.ObdEngine.pause()
                    }
                    Intent.ACTION_SCREEN_ON -> {
                        com.alhajsid.drivewelcome.obd.ObdEngine.onWakeEvent()
                        Greeting.requestGreeting(context, force = false)
                    }
                    Intent.ACTION_USER_PRESENT -> {
                        com.alhajsid.drivewelcome.obd.ObdEngine.onWakeEvent()
                        Greeting.requestGreeting(context, force = false)
                    }
                    android.bluetooth.BluetoothDevice.ACTION_ACL_CONNECTED,
                    android.bluetooth.BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                        com.alhajsid.drivewelcome.obd.ObdEngine.onWakeEvent()
                    }
                    android.bluetooth.BluetoothAdapter.ACTION_STATE_CHANGED -> {
                        val state = intent.getIntExtra(
                            android.bluetooth.BluetoothAdapter.EXTRA_STATE,
                            android.bluetooth.BluetoothAdapter.STATE_OFF)
                        if (state == android.bluetooth.BluetoothAdapter.STATE_ON) {
                            com.alhajsid.drivewelcome.obd.ObdEngine.onWakeEvent()
                        }
                    }
                }
            }
        }, filter)
    }
}
