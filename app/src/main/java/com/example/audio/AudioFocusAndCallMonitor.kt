package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import java.util.concurrent.Executors

/**
 * Monitors audio focus losses and Android 12+ AudioManager mode changes
 * (incoming phone call / ringtone / VoIP call) to immediately auto-pause recording
 * and save the current audio segment. Never auto-resumes.
 */
class AudioFocusAndCallMonitor(
    context: Context,
    private val onCallOrFocusInterruption: (reason: String) -> Unit
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val executor = Executors.newSingleThreadExecutor()
    private var focusRequest: AudioFocusRequest? = null
    private var isMonitoring = false

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        if (!isMonitoring) return@OnAudioFocusChangeListener
        if (focusChange == AudioManager.AUDIOFOCUS_LOSS ||
            focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT ||
            focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK
        ) {
            onCallOrFocusInterruption("Audio focus interrupted")
        }
    }

    private val modeChangedListener = AudioManager.OnModeChangedListener { mode ->
        if (!isMonitoring) return@OnModeChangedListener
        if (mode == AudioManager.MODE_RINGTONE ||
            mode == AudioManager.MODE_IN_CALL ||
            mode == AudioManager.MODE_IN_COMMUNICATION
        ) {
            onCallOrFocusInterruption("Incoming phone/voice call detected")
        }
    }

    fun startMonitoring() {
        if (isMonitoring) return
        isMonitoring = true

        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attrs)
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener(focusChangeListener)
            .build()

        focusRequest = req
        audioManager.requestAudioFocus(req)
        runCatching { audioManager.addOnModeChangedListener(executor, modeChangedListener) }
    }

    fun stopMonitoring() {
        isMonitoring = false
        focusRequest?.let { runCatching { audioManager.abandonAudioFocusRequest(it) } }
        focusRequest = null
        runCatching { audioManager.removeOnModeChangedListener(modeChangedListener) }
    }

    fun release() {
        stopMonitoring()
        executor.shutdownNow()
    }
}
