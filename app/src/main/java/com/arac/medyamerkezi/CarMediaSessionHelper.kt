package com.arac.medyamerkezi

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent

class CarMediaSessionHelper(
    context: Context,
    private val onNext: () -> Unit,
    private val onPrev: () -> Unit,
    private val onPlay: () -> Unit,
    private val onPause: () -> Unit,
    private val onTogglePlayPause: () -> Unit
) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val session: MediaSession = MediaSession(context.applicationContext, "OscarMediaSession")

    private var hasAudioFocus = false
    private var resumeOnFocusGain = false

    private val focusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                hasAudioFocus = false
                resumeOnFocusGain = false
                mainHandler.post { onPause() }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                hasAudioFocus = false
                resumeOnFocusGain = true
                mainHandler.post { onPause() }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                if (resumeOnFocusGain) {
                    resumeOnFocusGain = false
                    mainHandler.post { onPlay() }
                }
            }
        }
    }

    private val audioFocusRequest: AudioFocusRequest =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAcceptsDelayedFocusGain(true)
            .setWillPauseWhenDucked(false)
            .setOnAudioFocusChangeListener(focusListener, mainHandler)
            .build()

    private val supportedActions: Long =
        PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_STOP

    init {
        @Suppress("DEPRECATION")
        session.setFlags(
            MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or
                MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS
        )
        session.setCallback(object : MediaSession.Callback() {
            override fun onSkipToNext() {
                mainHandler.post { onNext() }
            }

            override fun onSkipToPrevious() {
                mainHandler.post { onPrev() }
            }

            override fun onPlay() {
                mainHandler.post { onPlay() }
            }

            override fun onPause() {
                mainHandler.post { onPause() }
            }

            override fun onStop() {
                mainHandler.post { onPause() }
            }

            override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
                val event: KeyEvent? = if (Build.VERSION.SDK_INT >= 33) {
                    mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
                }
                if (event != null && handleKeyEvent(event)) {
                    return true
                }
                return super.onMediaButtonEvent(mediaButtonIntent)
            }
        }, mainHandler)
    }

    private fun requestMediaAudioFocus() {
        if (hasAudioFocus) return
        try {
            val res = audioManager.requestAudioFocus(audioFocusRequest)
            hasAudioFocus = res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } catch (_: Throwable) {}
    }

    private fun abandonMediaAudioFocus() {
        resumeOnFocusGain = false
        if (!hasAudioFocus) return
        hasAudioFocus = false
        try {
            audioManager.abandonAudioFocusRequest(audioFocusRequest)
        } catch (_: Throwable) {}
    }

    fun handleKeyEvent(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) return false
        return when (event.keyCode) {
            KeyEvent.KEYCODE_MEDIA_NEXT,
            KeyEvent.KEYCODE_CHANNEL_UP -> {
                mainHandler.post { onNext() }
                true
            }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                mainHandler.post { onPrev() }
                true
            }
            KeyEvent.KEYCODE_MEDIA_PLAY -> {
                mainHandler.post { onPlay() }
                true
            }
            KeyEvent.KEYCODE_MEDIA_PAUSE,
            KeyEvent.KEYCODE_MEDIA_STOP -> {
                mainHandler.post { onPause() }
                true
            }
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_HEADSETHOOK -> {
                mainHandler.post { onTogglePlayPause() }
                true
            }
            else -> false
        }
    }

    fun updatePlayback(
        isPlaying: Boolean,
        title: String,
        subtitle: String,
        requestFocus: Boolean = true
    ) {
        try {
            if (isPlaying && requestFocus) {
                requestMediaAudioFocus()
            } else if (!requestFocus) {
                abandonMediaAudioFocus()
            }

            val meta = MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, subtitle)
                .putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, subtitle)
                .build()
            session.setMetadata(meta)

            val state = PlaybackState.Builder()
                .setActions(supportedActions)
                .setState(
                    if (isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    PlaybackState.PLAYBACK_POSITION_UNKNOWN,
                    if (isPlaying) 1f else 0f
                )
                .build()
            session.setPlaybackState(state)
            if (!session.isActive) session.isActive = true
        } catch (_: Throwable) {}
    }

    fun setInactive() {
        try {
            abandonMediaAudioFocus()
            val state = PlaybackState.Builder()
                .setActions(supportedActions)
                .setState(PlaybackState.STATE_STOPPED, 0L, 0f)
                .build()
            session.setPlaybackState(state)
            session.isActive = false
        } catch (_: Throwable) {}
    }

    fun release() {
        try {
            abandonMediaAudioFocus()
            session.isActive = false
            session.release()
        } catch (_: Throwable) {}
    }
}
