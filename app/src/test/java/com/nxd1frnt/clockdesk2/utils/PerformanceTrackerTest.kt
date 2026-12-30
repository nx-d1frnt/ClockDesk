package com.nxd1frnt.clockdesk2.utils

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class PerformanceTrackerTest {

    @Test
    fun gpuLoadUsesDynamicTargetFpsBudget() {
        val tracker = PerformanceTracker()
        tracker.isEnabled = true
        tracker.targetFps = 120f
        tracker.trackFrame(4_166_667L) // ~4.17 ms -> ~50% of 8.33 ms (120 Hz) budget

        ShadowSystemClock.advanceBy(Duration.ofMillis(1000))
        val metrics120 = tracker.updateMetrics()
        assertEquals(50f, metrics120.gpuLoadPercent, 0.5f)

        tracker.targetFps = 30f
        tracker.trackFrame(10_000_000L) // 10 ms -> 30% of 33.33 ms (30 Hz) budget

        ShadowSystemClock.advanceBy(Duration.ofMillis(1000))
        val metrics30 = tracker.updateMetrics()
        assertEquals(30f, metrics30.gpuLoadPercent, 0.5f)
    }

    @Test
    fun invalidTargetFpsFallsBackTo60Hz() {
        val tracker = PerformanceTracker()
        tracker.isEnabled = true
        tracker.targetFps = 0f
        tracker.trackFrame(8_333_333L) // ~8.33 ms -> ~50% of 16.67 ms (60 Hz) budget

        ShadowSystemClock.advanceBy(Duration.ofMillis(1000))
        val metricsZero = tracker.updateMetrics()
        assertEquals(50f, metricsZero.gpuLoadPercent, 0.5f)

        tracker.targetFps = Float.NaN
        tracker.trackFrame(16_666_667L)

        ShadowSystemClock.advanceBy(Duration.ofMillis(1000))
        val metricsNaN = tracker.updateMetrics()
        assertEquals(100f, metricsNaN.gpuLoadPercent, 0.5f)
    }
}
