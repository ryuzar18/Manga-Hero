package com.ishar.mangahero.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import com.ishar.mangahero.R

/** Owns the optional music used while a mirrored reader is visible. */
internal class MirrorBackgroundAudio(context: Context) : AutoCloseable {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()
    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        // Audio focus callbacks are requested on the main handler, but keeping this
        // posted also protects us from unusual/shadow AudioManager implementations.
        if (Looper.myLooper() == Looper.getMainLooper()) handleFocusChange(change)
        else mainHandler.post { handleFocusChange(change) }
    }
    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener(focusListener, mainHandler)
        .build()

    private var desired = false
    private var closed = false
    private var focusHeld = false
    private var playbackAllowed = false
    private var focusBlocked = false
    private var player: MediaPlayer? = null

    fun update(enabled: Boolean, mirroring: Boolean, foreground: Boolean) {
        runOnMain {
            if (closed) return@runOnMain
            val shouldPlay = enabled && mirroring && foreground
            desired = shouldPlay
            if (!shouldPlay) {
                focusBlocked = false
                stopAndRelease()
            } else if (player == null) {
                startIfPossible()
            } else if (focusHeld && playbackAllowed) {
                startPlayer()
            }
        }
    }

    override fun close() {
        runOnMain {
            if (closed) return@runOnMain
            closed = true
            desired = false
            stopAndRelease()
        }
    }

    private fun startIfPossible() {
        if (!desired || closed || player != null) return
        val manager = audioManager ?: return
        if (focusBlocked) return

        val result = try {
            manager.requestAudioFocus(focusRequest)
        } catch (_: RuntimeException) {
            return
        }
        if (result != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return
        focusHeld = true
        playbackAllowed = true

        val created = try {
            MediaPlayer.create(appContext, R.raw.mirror_classical, attributes, 0)
        } catch (_: RuntimeException) {
            null
        }
        if (created == null) {
            abandonFocus()
            return
        }
        player = created
        try {
            created.isLooping = true
            created.setOnErrorListener { _, _, _ ->
                stopAndRelease()
                true
            }
            // Unity is the app's level; this never changes the system media volume.
            created.setVolume(1f, 1f)
            startPlayer()
        } catch (_: RuntimeException) {
            stopAndRelease()
        }
    }

    private fun startPlayer() {
        val current = player ?: return
        if (!desired || !focusHeld || current.isPlaying) return
        try {
            current.start()
        } catch (_: RuntimeException) {
            stopAndRelease()
        }
    }

    private fun handleFocusChange(change: Int) {
        if (closed) return
        val current = player ?: return
        try {
            when (change) {
                AudioManager.AUDIOFOCUS_GAIN -> {
                    playbackAllowed = true
                    current.setVolume(1f, 1f)
                    if (desired) startPlayer()
                }
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                    // Keep gentle music under spoken/navigation audio.
                    if (current.isPlaying) current.setVolume(DUCK_VOLUME, DUCK_VOLUME)
                }
                AudioManager.AUDIOFOCUS_LOSS,
                AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                    playbackAllowed = false
                    current.pause()
                    if (change == AudioManager.AUDIOFOCUS_LOSS) {
                        focusBlocked = true
                        abandonFocus()
                    }
                }
            }
        } catch (_: RuntimeException) {
            // A focus callback can race with teardown on some platform versions.
        }
    }

    private fun stopAndRelease() {
        val current = player
        player = null
        if (current != null) {
            try {
                current.stop()
            } catch (_: RuntimeException) {
                // It may already be stopped or in an error state.
            }
            try {
                current.release()
            } catch (_: RuntimeException) {
                // Release is best effort; audio must never take down the reader.
            }
        }
        abandonFocus()
    }

    private fun abandonFocus() {
        if (!focusHeld) return
        try {
            audioManager?.abandonAudioFocusRequest(focusRequest)
        } catch (_: RuntimeException) {
            // Audio focus is advisory and can fail while the audio service restarts.
        } finally {
            focusHeld = false
            playbackAllowed = false
        }
    }

    private inline fun runOnMain(crossinline action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) action()
        else mainHandler.post { action() }
    }

    private companion object {
        const val DUCK_VOLUME = 0.2f
    }
}
