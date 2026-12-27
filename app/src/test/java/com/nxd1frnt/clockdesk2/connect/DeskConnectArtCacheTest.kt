package com.nxd1frnt.clockdesk2.connect

import org.junit.Assert.assertEquals
import org.junit.Test

class DeskConnectArtCacheTest {

    @Test
    fun calculateInSampleSizeCapsDimensionsAtMaxDim() {
        assertEquals(1, DeskConnectArtCache.calculateInSampleSize(512, 512, 512))
        assertEquals(2, DeskConnectArtCache.calculateInSampleSize(898, 898, 512))
        assertEquals(2, DeskConnectArtCache.calculateInSampleSize(1024, 1024, 512))
        assertEquals(4, DeskConnectArtCache.calculateInSampleSize(2048, 1024, 512))
        assertEquals(1, DeskConnectArtCache.calculateInSampleSize(0, 0, 512))
    }
}
