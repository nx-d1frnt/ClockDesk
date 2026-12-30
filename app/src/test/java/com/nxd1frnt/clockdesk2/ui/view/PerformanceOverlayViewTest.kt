package com.nxd1frnt.clockdesk2.ui.view

import org.junit.Assert.assertEquals
import org.junit.Test

class PerformanceOverlayViewTest {

    @Test
    fun formatsCurrentInMilliampsAndHandlesUnsupported() {
        assertEquals("N/A", PerformanceOverlayView.formatCurrentMa(Int.MIN_VALUE))
        assertEquals("-450 mA", PerformanceOverlayView.formatCurrentMa(-450_000))
        assertEquals("+1200 mA", PerformanceOverlayView.formatCurrentMa(1_200_000))
        assertEquals("+0 mA", PerformanceOverlayView.formatCurrentMa(0))
    }
}
