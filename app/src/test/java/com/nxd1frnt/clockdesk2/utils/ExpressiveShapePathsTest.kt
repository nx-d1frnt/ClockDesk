package com.nxd1frnt.clockdesk2.utils

import android.graphics.Path
import android.graphics.RectF
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ExpressiveShapePathsTest {

    @Test
    fun `scallop clover and arch paths produce non-empty bounded geometry`() {
        val path = Path()
        val bounds = RectF()

        ExpressiveShapePaths.buildScallopPath(path, 50f, 50f, 40f)
        assertFalse(path.isEmpty)
        path.computeBounds(bounds, true)
        assertTrue(bounds.width() > 60f && bounds.height() > 60f)

        ExpressiveShapePaths.buildCloverPath(path, 50f, 50f, 40f)
        assertFalse(path.isEmpty)
        path.computeBounds(bounds, true)
        assertTrue(bounds.width() > 50f && bounds.height() > 50f)

        ExpressiveShapePaths.buildArchPath(path, RectF(0f, 0f, 80f, 100f), 12f)
        assertFalse(path.isEmpty)
        path.computeBounds(bounds, true)
        assertTrue(bounds.width() >= 79f && bounds.height() >= 99f)
    }

    @Test
    fun `connected pill radii assign outer and inner corners symmetrically`() {
        val startRadii = ExpressiveShapePaths.buildConnectedPillRadii(
            isStart = true,
            outerRadius = 24f,
            innerRadius = 4f
        )
        assertArrayEquals(
            floatArrayOf(24f, 24f, 4f, 4f, 4f, 4f, 24f, 24f),
            startRadii,
            0.001f
        )

        val endRadii = ExpressiveShapePaths.buildConnectedPillRadii(
            isStart = false,
            outerRadius = 24f,
            innerRadius = 4f
        )
        assertArrayEquals(
            floatArrayOf(4f, 4f, 24f, 24f, 24f, 24f, 4f, 4f),
            endRadii,
            0.001f
        )
    }
}
