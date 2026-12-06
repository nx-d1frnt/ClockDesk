package com.nxd1frnt.clockdesk2.widgets.base

import android.os.Handler
import android.os.Looper
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@LooperMode(LooperMode.Mode.PAUSED)
class PlaybackPositionTrackerTest {

    @Test
    fun interpolatesWhilePlayingAndClampsToDuration() {
        var nowMs = 1_000L
        val tracker = PlaybackPositionTracker(
            pauseTimeoutMs = 30_000L,
            handler = Handler(Looper.getMainLooper()),
            elapsedRealtimeProvider = { nowMs }
        )

        tracker.markPlaying()
        tracker.updateSample(
            positionMs = 10_000L,
            durationMs = 25_000L,
            updatedAtMs = 1_000L,
            playbackSpeed = 1.5f,
            isPlaying = true
        )

        assertTrue(tracker.hasValidPosition)
        assertEquals(10_000L, tracker.estimatedPositionMs())

        nowMs = 5_000L // +4,000 ms * 1.5 = +6,000 ms
        assertEquals(16_000L, tracker.estimatedPositionMs())

        nowMs = 20_000L // would exceed 25,000 ms
        assertEquals(25_000L, tracker.estimatedPositionMs())
    }

    @Test
    fun freezesPositionWhenPausedAndFiresTimeoutOnceUnlessResumed() {
        var nowMs = 2_000L
        val looper = Looper.getMainLooper()
        val tracker = PlaybackPositionTracker(
            pauseTimeoutMs = 30_000L,
            handler = Handler(looper),
            elapsedRealtimeProvider = { nowMs }
        )

        tracker.markPlaying()
        tracker.updateSample(
            positionMs = 12_000L,
            durationMs = 60_000L,
            updatedAtMs = 2_000L,
            playbackSpeed = 1f,
            isPlaying = true
        )

        var timeoutCount = 0
        tracker.markPaused { timeoutCount++ }
        tracker.updateSample(
            positionMs = 12_000L,
            durationMs = 60_000L,
            updatedAtMs = 2_000L,
            playbackSpeed = 1f,
            isPlaying = false
        )

        nowMs = 10_000L
        assertEquals(12_000L, tracker.estimatedPositionMs())
        assertTrue(tracker.hasPendingPauseTimeout)
        assertFalse(tracker.isPausedTimedOut)

        // Repeated markPaused should not reset or duplicate timeout
        tracker.markPaused { timeoutCount++ }
        shadowOf(looper).idleFor(29_999L, TimeUnit.MILLISECONDS)
        assertEquals(0, timeoutCount)
        assertFalse(tracker.isPausedTimedOut)

        shadowOf(looper).idleFor(1L, TimeUnit.MILLISECONDS)
        assertEquals(1, timeoutCount)
        assertTrue(tracker.isPausedTimedOut)
        assertFalse(tracker.hasPendingPauseTimeout)

        // Resuming clears timeout state; cancelling prevents firing
        tracker.markPlaying()
        assertFalse(tracker.isPausedTimedOut)
        tracker.markPaused { timeoutCount++ }
        assertTrue(tracker.hasPendingPauseTimeout)
        tracker.reset()
        shadowOf(looper).idleFor(30_000L, TimeUnit.MILLISECONDS)
        assertEquals(1, timeoutCount)
        assertFalse(tracker.hasValidPosition)
    }
}
