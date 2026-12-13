package com.nxd1frnt.clockdesk2.services

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreensaverPolicyTest {

    @Test
    fun `overnight scheduled night window wraps across midnight`() {
        assertTrue(ScreensaverPolicy.isInScheduledNightWindow(23, 23, 7))
        assertTrue(ScreensaverPolicy.isInScheduledNightWindow(0, 23, 7))
        assertTrue(ScreensaverPolicy.isInScheduledNightWindow(6, 23, 7))
        assertFalse(ScreensaverPolicy.isInScheduledNightWindow(7, 23, 7))
        assertFalse(ScreensaverPolicy.isInScheduledNightWindow(14, 23, 7))
        assertFalse(ScreensaverPolicy.isInScheduledNightWindow(22, 23, 7))
    }

    @Test
    fun `same-day scheduled night window matches half-open interval`() {
        assertFalse(ScreensaverPolicy.isInScheduledNightWindow(0, 1, 5))
        assertTrue(ScreensaverPolicy.isInScheduledNightWindow(1, 1, 5))
        assertTrue(ScreensaverPolicy.isInScheduledNightWindow(4, 1, 5))
        assertFalse(ScreensaverPolicy.isInScheduledNightWindow(5, 1, 5))
    }

    @Test
    fun `equal start and end hours disable scheduled window`() {
        assertFalse(ScreensaverPolicy.isInScheduledNightWindow(23, 23, 23))
        assertFalse(ScreensaverPolicy.isInScheduledNightWindow(0, 0, 0))
    }

    @Test
    fun `3-tier layout resolves compact portrait, compact-height landscape, and medium-expanded`() {
        assertEquals(DreamLayoutTier.COMPACT_PORTRAIT, ScreensaverPolicy.resolveLayoutTier(412, 915))
        assertEquals(DreamLayoutTier.COMPACT_PORTRAIT, ScreensaverPolicy.resolveLayoutTier(599, 480))
        assertEquals(DreamLayoutTier.COMPACT_HEIGHT_LANDSCAPE, ScreensaverPolicy.resolveLayoutTier(915, 412))
        assertEquals(DreamLayoutTier.COMPACT_HEIGHT_LANDSCAPE, ScreensaverPolicy.resolveLayoutTier(840, 479))
        assertEquals(DreamLayoutTier.MEDIUM_EXPANDED, ScreensaverPolicy.resolveLayoutTier(600, 480))
        assertEquals(DreamLayoutTier.MEDIUM_EXPANDED, ScreensaverPolicy.resolveLayoutTier(600, 720))
        assertEquals(DreamLayoutTier.MEDIUM_EXPANDED, ScreensaverPolicy.resolveLayoutTier(1280, 800))

        assertFalse(ScreensaverPolicy.shouldUseTwoColumnLayout(412, 915))
        assertTrue(ScreensaverPolicy.shouldUseTwoColumnLayout(915, 412))
        assertTrue(ScreensaverPolicy.shouldUseTwoColumnLayout(600, 480))
    }

    @Test
    fun `compact height triggers below 480 dp`() {
        assertTrue(ScreensaverPolicy.isCompactHeight(411))
        assertTrue(ScreensaverPolicy.isCompactHeight(479))
        assertFalse(ScreensaverPolicy.isCompactHeight(480))
        assertFalse(ScreensaverPolicy.isCompactHeight(800))
    }

    @Test
    fun `shift dp maps strength presets`() {
        assertEquals(4, ScreensaverPolicy.shiftDpForStrength(ScreensaverPrefs.BURN_IN_LOW))
        assertEquals(8, ScreensaverPolicy.shiftDpForStrength(ScreensaverPrefs.BURN_IN_MEDIUM))
        assertEquals(16, ScreensaverPolicy.shiftDpForStrength(ScreensaverPrefs.BURN_IN_HIGH))
        assertEquals(8, ScreensaverPolicy.shiftDpForStrength("unknown"))
    }
}
