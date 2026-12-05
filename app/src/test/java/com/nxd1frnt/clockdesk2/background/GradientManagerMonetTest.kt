package com.nxd1frnt.clockdesk2.background

import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class GradientManagerMonetTest {

    @Test
    fun deriveMonetSeed_returnsOpaqueBlendedColor() {
        val top = Color.argb(128, 20, 40, 100)
        val bottom = Color.argb(200, 180, 100, 120)

        val seed = GradientManager.deriveMonetSeed(top, bottom)

        assertEquals(255, Color.alpha(seed))
        assertTrue(Color.red(seed) in 21..179)
    }

    @Test
    fun shouldEmitSeed_throttlesSmallDeltasAndEmitsSignificantChanges() {
        val base = Color.rgb(100, 120, 140)

        assertTrue(GradientManager.shouldEmitSeed(null, base))
        assertFalse(GradientManager.shouldEmitSeed(base, Color.rgb(103, 122, 138)))
        assertTrue(GradientManager.shouldEmitSeed(base, Color.rgb(106, 120, 140)))
    }
}
