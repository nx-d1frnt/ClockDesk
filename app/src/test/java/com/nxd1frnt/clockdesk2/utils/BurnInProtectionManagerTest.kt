package com.nxd1frnt.clockdesk2.utils

import android.app.Activity
import android.os.Looper
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@LooperMode(LooperMode.Mode.PAUSED)
class BurnInProtectionManagerTest {

    @Test
    fun startDelaysFirstShiftAndPauseHaltsShiftsUntilResumed() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val view = View(activity)
        val manager = BurnInProtectionManager(listOf(view), maxShiftPx = 10, intervalMs = 60_000L)
        val mainLooper = shadowOf(Looper.getMainLooper())

        manager.start()
        mainLooper.idle()
        assertEquals(0f, manager.currentShiftX, 0f)
        assertEquals(0f, manager.currentShiftY, 0f)

        // Pausing cancels scheduled shifts even past multiple intervals.
        manager.setPaused(true)
        mainLooper.idleFor(Duration.ofMinutes(3))
        assertEquals(0f, manager.currentShiftX, 0f)
        assertEquals(0f, manager.currentShiftY, 0f)

        // Resuming schedules the next shift after intervalMs, not immediately.
        manager.setPaused(false)
        mainLooper.idle()
        assertEquals(0f, manager.currentShiftX, 0f)
        assertEquals(0f, manager.currentShiftY, 0f)

        // Advance enough intervals so a non-zero random shift is observed (probability of 20 consecutive (0,0) is < 10^-52).
        var shifted = false
        repeat(20) {
            mainLooper.idleFor(Duration.ofMinutes(1))
            if (manager.currentShiftX != 0f || manager.currentShiftY != 0f) shifted = true
        }
        assertTrue("Expected burn-in shift to resume after unpausing", shifted)

        // Pausing resets the active shift back to 0.
        manager.setPaused(true)
        assertEquals(0f, manager.currentShiftX, 0f)
        assertEquals(0f, manager.currentShiftY, 0f)
    }

    @Test
    fun startWhilePausedDoesNotScheduleUntilUnpaused() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val manager = BurnInProtectionManager(listOf(View(activity)), maxShiftPx = 10, intervalMs = 60_000L)
        val mainLooper = shadowOf(Looper.getMainLooper())

        manager.setPaused(true)
        manager.start()
        mainLooper.idleFor(Duration.ofMinutes(3))
        assertEquals(0f, manager.currentShiftX, 0f)
        assertEquals(0f, manager.currentShiftY, 0f)

        manager.stop()
        manager.setPaused(false)
        mainLooper.idleFor(Duration.ofMinutes(3))
        assertEquals(0f, manager.currentShiftX, 0f)
        assertEquals(0f, manager.currentShiftY, 0f)
    }
}
