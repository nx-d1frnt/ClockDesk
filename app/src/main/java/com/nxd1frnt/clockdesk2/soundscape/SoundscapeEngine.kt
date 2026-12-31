package com.nxd1frnt.clockdesk2.soundscape

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

interface SoundscapeAudioSink {
    fun write(samples: ShortArray, count: Int)
    fun release()
}

object SoundscapeEngine {

    private const val PREFS_NAME = "SoundscapePrefs"
    private const val KEY_PRESET = "soundscape_preset"
    private const val KEY_ACTIVE_PRESETS = "soundscape_active_presets"
    private const val KEY_VOLUME = "soundscape_volume"
    private const val CHUNK_SAMPLES = 1024 * SoundscapeSynthesizer.CHANNELS
    internal const val SLEEP_FADE_MS = 20_000L
    private const val STOP_FADE_CHUNKS = 5 // ~115 ms click-free fade-out on manual stop

    fun interface Listener {
        fun onStateChanged(state: SoundscapeState)
    }

    private class PlaybackSession(
        val synthesizer: SoundscapeSynthesizer,
        val active: AtomicBoolean = AtomicBoolean(true),
        val stopping: AtomicBoolean = AtomicBoolean(false)
    )

    internal var audioSinkFactory: (Int) -> SoundscapeAudioSink = { sampleRate ->
        createDefaultAudioSink(sampleRate)
    }

    internal var playbackServiceController: (Context, Boolean) -> Unit = { ctx, playing ->
        try {
            val intent = Intent(ctx, SoundscapePlaybackService::class.java)
            if (playing) {
                ContextCompat.startForegroundService(ctx, intent)
            } else {
                ctx.stopService(intent)
            }
        } catch (_: Throwable) {
            // Foreground service may be restricted in background or test environments; keep audio functional.
        }
    }

    private val listeners = CopyOnWriteArrayList<Listener>()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var appContext: Context? = null
    @Volatile
    private var currentSession: PlaybackSession? = null
    @Volatile
    private var sleepEndElapsedMs: Long = 0L
    @Volatile
    private var duckMultiplier: Float = 1f

    private var pausedByTransientFocusLoss = false
    private var audioFocusRequest: AudioFocusRequest? = null
    private var noisyReceiverRegistered = false

    @Volatile
    private var state = SoundscapeState()

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                pausedByTransientFocusLoss = false
                stop()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (state.isPlaying) {
                    pausedByTransientFocusLoss = true
                    stop(abandonFocus = false)
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                duckMultiplier = 0.25f
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                duckMultiplier = 1f
                if (pausedByTransientFocusLoss && !state.isPlaying) {
                    pausedByTransientFocusLoss = false
                    play()
                }
            }
        }
    }

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY && state.isPlaying) {
                stop()
            }
        }
    }

    private val sleepTickRunnable = object : Runnable {
        override fun run() {
            val current = state
            if (current.sleepTimerMinutes <= 0 || !current.isPlaying) {
                return
            }
            val remaining = (sleepEndElapsedMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
            if (remaining <= 0L) {
                stop()
                return
            }
            updateState(current.copy(sleepTimerRemainingMs = remaining))
            mainHandler.postDelayed(this, 1000L)
        }
    }

    fun init(context: Context) {
        val app = context.applicationContext
        if (appContext === app) return
        appContext = app
        val prefs = app.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedPreset = SoundscapePreset.fromId(prefs.getString(KEY_PRESET, null))
        val savedMix = prefs.getString(KEY_ACTIVE_PRESETS, null)
            ?.split(',')
            ?.mapNotNull { id -> SoundscapePreset.entries.firstOrNull { it.id == id } }
            ?.toSet()
            ?.takeIf { it.isNotEmpty() }
            ?: setOf(savedPreset)
        val savedVolume = prefs.getFloat(KEY_VOLUME, 0.65f).coerceIn(0f, 1f)
        updateState(
            state.copy(
                preset = if (savedPreset in savedMix) savedPreset else savedMix.first(),
                activePresets = savedMix,
                volume = savedVolume
            )
        )
    }

    fun getState(): SoundscapeState = state

    fun addListener(listener: Listener) {
        if (!listeners.contains(listener)) {
            listeners.add(listener)
        }
        listener.onStateChanged(state)
    }

    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    /** Selects [preset] solo, replacing any multi-layer mix. */
    fun selectPreset(preset: SoundscapePreset) {
        val nextMix = setOf(preset)
        if (state.preset == preset && state.activePresets == nextMix) return
        persistPresets(preset, nextMix)
        updateState(state.copy(preset = preset, activePresets = nextMix, errorMessage = null))
    }

    /** Layers or unlayers [preset] in the active mix (always keeps at least one preset active). */
    fun togglePresetInMix(preset: SoundscapePreset) {
        val currentMix = state.activePresets
        val nextMix = if (preset in currentMix) {
            if (currentMix.size <= 1) return else currentMix - preset
        } else {
            currentMix + preset
        }
        val nextPrimary = if (preset in nextMix) preset else nextMix.first()
        persistPresets(nextPrimary, nextMix)
        updateState(state.copy(preset = nextPrimary, activePresets = nextMix, errorMessage = null))
    }

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        if (state.volume == clamped) return
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putFloat(KEY_VOLUME, clamped)?.apply()
        updateState(state.copy(volume = clamped))
    }

    fun togglePlayPause() {
        if (state.isPlaying) stop() else play()
    }

    fun play() {
        if (state.isPlaying) return
        pausedByTransientFocusLoss = false
        duckMultiplier = 1f

        if (!requestAudioFocus()) {
            updateState(state.copy(isPlaying = false, errorMessage = "Audio focus denied"))
            return
        }

        val sink = try {
            audioSinkFactory(SoundscapeSynthesizer.SAMPLE_RATE)
        } catch (t: Throwable) {
            abandonAudioFocus()
            updateState(state.copy(isPlaying = false, errorMessage = t.message ?: "Audio error"))
            return
        }

        // Each playback session owns its own synthesizer so rapid stop/play never races on filter state.
        val session = PlaybackSession(SoundscapeSynthesizer())
        currentSession = session

        val current = state
        val remaining = if (current.sleepTimerMinutes > 0) {
            val ms = current.sleepTimerMinutes * 60_000L
            sleepEndElapsedMs = SystemClock.elapsedRealtime() + ms
            ms
        } else {
            sleepEndElapsedMs = 0L
            0L
        }

        registerNoisyReceiver()
        updateState(
            current.copy(
                isPlaying = true,
                sleepTimerRemainingMs = remaining,
                errorMessage = null
            )
        )
        appContext?.let { playbackServiceController(it, true) }

        if (current.sleepTimerMinutes > 0) {
            mainHandler.removeCallbacks(sleepTickRunnable)
            mainHandler.postDelayed(sleepTickRunnable, 1000L)
        }

        val thread = Thread({
            val buffer = ShortArray(CHUNK_SAMPLES)
            try {
                while (session.active.get()) {
                    val snapshot = state
                    val fade = computeFadeMultiplier(snapshot, SystemClock.elapsedRealtime()) * duckMultiplier
                    session.synthesizer.fillMixBuffer(snapshot.activePresets, buffer, snapshot.volume, fade)
                    sink.write(buffer, buffer.size)
                }
                if (session.stopping.get()) {
                    val snapshot = state
                    repeat(STOP_FADE_CHUNKS) {
                        session.synthesizer.fillMixBuffer(snapshot.activePresets, buffer, snapshot.volume, 0f)
                        sink.write(buffer, buffer.size)
                    }
                }
            } catch (t: Throwable) {
                if (session.active.getAndSet(false) && currentSession === session) {
                    currentSession = null
                    mainHandler.post {
                        mainHandler.removeCallbacks(sleepTickRunnable)
                        unregisterNoisyReceiver()
                        abandonAudioFocus()
                        appContext?.let { playbackServiceController(it, false) }
                        updateState(
                            state.copy(
                                isPlaying = false,
                                sleepTimerRemainingMs = 0L,
                                errorMessage = t.message ?: "Audio error"
                            )
                        )
                    }
                }
            } finally {
                try {
                    sink.release()
                } catch (_: Throwable) {
                }
            }
        }, "ClockDesk-Soundscape").apply {
            isDaemon = true
        }
        thread.start()
    }

    fun stop() {
        pausedByTransientFocusLoss = false
        stop(abandonFocus = true)
    }

    private fun stop(abandonFocus: Boolean) {
        val session = currentSession
        currentSession = null
        val wasActive = session?.active?.getAndSet(false) == true
        if (wasActive) {
            session?.stopping?.set(true)
        }
        val wasPlaying = wasActive || state.isPlaying
        mainHandler.removeCallbacks(sleepTickRunnable)
        unregisterNoisyReceiver()
        if (abandonFocus) {
            abandonAudioFocus()
        }
        duckMultiplier = 1f
        sleepEndElapsedMs = 0L
        if (wasPlaying) {
            appContext?.let { playbackServiceController(it, false) }
        }
        if (wasPlaying || state.sleepTimerRemainingMs != 0L) {
            updateState(
                state.copy(
                    isPlaying = false,
                    sleepTimerRemainingMs = 0L
                )
            )
        }
    }

    fun setSleepTimer(minutes: Int) {
        val safeMinutes = minutes.coerceAtLeast(0)
        mainHandler.removeCallbacks(sleepTickRunnable)
        if (safeMinutes == 0) {
            sleepEndElapsedMs = 0L
            updateState(state.copy(sleepTimerMinutes = 0, sleepTimerRemainingMs = 0L))
            return
        }
        val durationMs = safeMinutes * 60_000L
        sleepEndElapsedMs = if (state.isPlaying) SystemClock.elapsedRealtime() + durationMs else 0L
        updateState(
            state.copy(
                sleepTimerMinutes = safeMinutes,
                sleepTimerRemainingMs = durationMs
            )
        )
        if (state.isPlaying) {
            mainHandler.postDelayed(sleepTickRunnable, 1000L)
        }
    }

    internal fun computeFadeMultiplier(snapshot: SoundscapeState, nowElapsedMs: Long): Float {
        if (snapshot.sleepTimerMinutes <= 0 || sleepEndElapsedMs <= 0L) return 1f
        val remaining = (sleepEndElapsedMs - nowElapsedMs).coerceAtLeast(0L)
        return if (remaining < SLEEP_FADE_MS) {
            (remaining.toFloat() / SLEEP_FADE_MS.toFloat()).coerceIn(0f, 1f)
        } else {
            1f
        }
    }

    internal fun onAudioFocusChangeForTesting(focusChange: Int) {
        audioFocusListener.onAudioFocusChange(focusChange)
    }

    internal fun getDuckMultiplierForTesting(): Float = duckMultiplier

    internal fun resetForTesting() {
        stop()
        listeners.clear()
        appContext = null
        state = SoundscapeState()
    }

    private fun persistPresets(primary: SoundscapePreset, mix: Set<SoundscapePreset>) {
        val serialized = mix.joinToString(",") { it.id }
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()
            ?.putString(KEY_PRESET, primary.id)
            ?.putString(KEY_ACTIVE_PRESETS, serialized)
            ?.apply()
    }

    @Suppress("DEPRECATION")
    private fun requestAudioFocus(): Boolean {
        val ctx = appContext ?: return true
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return true
        return try {
            val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAcceptsDelayedFocusGain(false)
                    .setOnAudioFocusChangeListener(audioFocusListener, mainHandler)
                    .build()
                audioFocusRequest = req
                am.requestAudioFocus(req)
            } else {
                am.requestAudioFocus(
                    audioFocusListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN
                )
            }
            result != AudioManager.AUDIOFOCUS_REQUEST_FAILED
        } catch (_: Throwable) {
            true
        }
    }

    @Suppress("DEPRECATION")
    private fun abandonAudioFocus() {
        val ctx = appContext ?: return
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            } else {
                am.abandonAudioFocus(audioFocusListener)
            }
        } catch (_: Throwable) {
        }
    }

    private fun registerNoisyReceiver() {
        val ctx = appContext ?: return
        if (noisyReceiverRegistered) return
        try {
            ContextCompat.registerReceiver(
                ctx,
                noisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            noisyReceiverRegistered = true
        } catch (_: Throwable) {
        }
    }

    private fun unregisterNoisyReceiver() {
        val ctx = appContext ?: return
        if (!noisyReceiverRegistered) return
        try {
            ctx.unregisterReceiver(noisyReceiver)
        } catch (_: Throwable) {
        }
        noisyReceiverRegistered = false
    }

    private fun updateState(newState: SoundscapeState) {
        state = newState
        for (listener in listeners) {
            listener.onStateChanged(newState)
        }
    }

    @Suppress("DEPRECATION")
    private fun createDefaultAudioSink(sampleRate: Int): SoundscapeAudioSink {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(CHUNK_SAMPLES * 2)
        val bufferBytes = (minBuf * 2).coerceAtLeast(CHUNK_SAMPLES * 4)

        val track = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build()
                )
                .setBufferSizeInBytes(bufferBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } else {
            AudioTrack(
                AudioManager.STREAM_MUSIC,
                sampleRate,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferBytes,
                AudioTrack.MODE_STREAM
            )
        }

        track.play()
        return object : SoundscapeAudioSink {
            override fun write(samples: ShortArray, count: Int) {
                track.write(samples, 0, count)
            }

            override fun release() {
                try {
                    track.pause()
                    track.flush()
                } catch (_: Throwable) {
                }
                track.release()
            }
        }
    }
}
