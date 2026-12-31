package com.nxd1frnt.clockdesk2.soundscape

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

interface SoundscapeAudioSink {
    fun write(samples: ShortArray, count: Int)
    fun release()
}

object SoundscapeEngine {

    private const val PREFS_NAME = "SoundscapePrefs"
    private const val KEY_PRESET = "soundscape_preset"
    private const val KEY_VOLUME = "soundscape_volume"
    private const val CHUNK_SAMPLES = 1024 * SoundscapeSynthesizer.CHANNELS

    fun interface Listener {
        fun onStateChanged(state: SoundscapeState)
    }

    internal var audioSinkFactory: (Int) -> SoundscapeAudioSink = { sampleRate ->
        createDefaultAudioSink(sampleRate)
    }

    private val listeners = CopyOnWriteArrayList<Listener>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val synthesizer = SoundscapeSynthesizer()
    private val running = AtomicBoolean(false)

    private var appContext: Context? = null
    private var playbackThread: Thread? = null
    private var sleepEndElapsedMs: Long = 0L

    @Volatile
    private var state = SoundscapeState()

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
        val savedVolume = prefs.getFloat(KEY_VOLUME, 0.65f).coerceIn(0f, 1f)
        updateState(state.copy(preset = savedPreset, volume = savedVolume))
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

    fun selectPreset(preset: SoundscapePreset) {
        if (state.preset == preset) return
        appContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            ?.edit()?.putString(KEY_PRESET, preset.id)?.apply()
        updateState(state.copy(preset = preset, errorMessage = null))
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
        val sink = try {
            audioSinkFactory(SoundscapeSynthesizer.SAMPLE_RATE)
        } catch (t: Throwable) {
            updateState(state.copy(isPlaying = false, errorMessage = t.message ?: "Audio error"))
            return
        }

        synthesizer.reset()
        running.set(true)

        val current = state
        val remaining = if (current.sleepTimerMinutes > 0) {
            val ms = current.sleepTimerMinutes * 60_000L
            sleepEndElapsedMs = SystemClock.elapsedRealtime() + ms
            ms
        } else {
            sleepEndElapsedMs = 0L
            0L
        }

        updateState(
            current.copy(
                isPlaying = true,
                sleepTimerRemainingMs = remaining,
                errorMessage = null
            )
        )

        if (current.sleepTimerMinutes > 0) {
            mainHandler.removeCallbacks(sleepTickRunnable)
            mainHandler.postDelayed(sleepTickRunnable, 1000L)
        }

        val thread = Thread({
            val buffer = ShortArray(CHUNK_SAMPLES)
            try {
                while (running.get()) {
                    val snapshot = state
                    synthesizer.fillBuffer(snapshot.preset, buffer, snapshot.volume, 1f)
                    sink.write(buffer, buffer.size)
                }
            } catch (t: Throwable) {
                if (running.getAndSet(false)) {
                    mainHandler.post {
                        mainHandler.removeCallbacks(sleepTickRunnable)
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
        playbackThread = thread
        thread.start()
    }

    fun stop() {
        val wasPlaying = running.getAndSet(false) || state.isPlaying
        mainHandler.removeCallbacks(sleepTickRunnable)
        playbackThread = null
        sleepEndElapsedMs = 0L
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
                sleepTimerRemainingMs = if (state.isPlaying) durationMs else durationMs
            )
        )
        if (state.isPlaying) {
            mainHandler.postDelayed(sleepTickRunnable, 1000L)
        }
    }

    internal fun resetForTesting() {
        stop()
        listeners.clear()
        appContext = null
        state = SoundscapeState()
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
                android.media.AudioManager.STREAM_MUSIC,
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
