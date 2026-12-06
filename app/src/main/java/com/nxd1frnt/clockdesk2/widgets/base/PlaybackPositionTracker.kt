package com.nxd1frnt.clockdesk2.widgets.base

import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/**
 * Tracks interpolated media playback position and pause-timeout state for widgets.
 */
class PlaybackPositionTracker(
    private val pauseTimeoutMs: Long,
    private val handler: Handler = Handler(Looper.getMainLooper()),
    private val elapsedRealtimeProvider: () -> Long = { SystemClock.elapsedRealtime() }
) {
    var isPlaying: Boolean = false
        private set

    var isPausedTimedOut: Boolean = false
        private set

    var hasValidPosition: Boolean = false
        private set

    var durationMs: Long = 0L
        private set

    var playbackSpeed: Float = 1f
        private set

    private var positionSampleMs: Long = 0L
    private var positionSampleAt: Long = 0L
    private var pauseTimeoutRunnable: Runnable? = null

    val hasPendingPauseTimeout: Boolean
        get() = pauseTimeoutRunnable != null

    fun updateSample(
        positionMs: Long?,
        durationMs: Long?,
        updatedAtMs: Long?,
        playbackSpeed: Float,
        isPlaying: Boolean
    ) {
        this.durationMs = durationMs ?: 0L
        this.hasValidPosition = positionMs != null && durationMs != null && durationMs > 0L
        if (positionMs != null) {
            positionSampleMs = positionMs
            positionSampleAt = updatedAtMs ?: elapsedRealtimeProvider()
        } else {
            positionSampleMs = 0L
            positionSampleAt = elapsedRealtimeProvider()
        }
        this.playbackSpeed = if (isPlaying) playbackSpeed.coerceAtLeast(0f) else 0f
    }

    fun estimatedPositionMs(nowElapsedMs: Long = elapsedRealtimeProvider()): Long {
        val raw = if (isPlaying && playbackSpeed > 0f) {
            val elapsed = (nowElapsedMs - positionSampleAt).coerceAtLeast(0L)
            positionSampleMs + (elapsed * playbackSpeed.toDouble()).toLong()
        } else {
            positionSampleMs
        }
        return if (durationMs > 0L) raw.coerceIn(0L, durationMs) else raw.coerceAtLeast(0L)
    }

    fun markPlaying() {
        cancelPauseTimeout()
        isPausedTimedOut = false
        isPlaying = true
    }

    fun markPausedWithoutTimeout() {
        isPlaying = false
    }

    fun markPaused(
        shouldTriggerTimeout: () -> Boolean = { true },
        onTimeout: () -> Unit
    ) {
        isPlaying = false
        if (!isPausedTimedOut && pauseTimeoutRunnable == null) {
            val runnable = Runnable {
                pauseTimeoutRunnable = null
                if (shouldTriggerTimeout()) {
                    isPausedTimedOut = true
                    onTimeout()
                }
            }
            pauseTimeoutRunnable = runnable
            handler.postDelayed(runnable, pauseTimeoutMs)
        }
    }

    fun cancelPauseTimeout() {
        pauseTimeoutRunnable?.let { handler.removeCallbacks(it) }
        pauseTimeoutRunnable = null
    }

    fun reset() {
        cancelPauseTimeout()
        isPlaying = false
        isPausedTimedOut = false
        hasValidPosition = false
        durationMs = 0L
        playbackSpeed = 1f
        positionSampleMs = 0L
        positionSampleAt = 0L
    }
}
