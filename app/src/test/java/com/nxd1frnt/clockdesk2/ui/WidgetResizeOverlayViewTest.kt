package com.nxd1frnt.clockdesk2.ui

import android.app.Activity
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ScrollView
import androidx.constraintlayout.widget.ConstraintLayout
import com.nxd1frnt.clockdesk2.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "w1000dp-h1000dp-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
class WidgetResizeOverlayViewTest {

    @Test
    fun cornerDragScalesUpAndDownClampedAtDesktopScales() {
        for (scale in listOf(1f, 0.92f, 0.65f)) {
            withFixture { f ->
                f.desktop.scaleX = scale
                f.desktop.scaleY = scale
                f.currentSize = 40f
                f.overlay.setTarget(f.widget, supportsMaxWidth = false, minSize = 12f, maxSize = 100f)

                // Widget rect is [200, 200, 400, 400], center = (300, 300), bottom-right = (400, 400).
                f.send(MotionEvent.ACTION_DOWN, 400f, 400f)
                // Double the radial distance from center (300, 300) -> (500, 500) => 80f.
                f.send(MotionEvent.ACTION_MOVE, 500f, 500f)
                assertEquals("Scale up at desktop scale $scale", 80f, f.currentSize, 0.5f)

                // Drag way past maxSize -> clamped to 100f.
                f.send(MotionEvent.ACTION_MOVE, 900f, 900f)
                assertEquals("Clamp max at desktop scale $scale", 100f, f.currentSize, 0.01f)

                // Drag inward past minSize -> clamped to 12f.
                f.send(MotionEvent.ACTION_MOVE, 305f, 305f)
                assertEquals("Clamp min at desktop scale $scale", 12f, f.currentSize, 0.01f)

                f.send(MotionEvent.ACTION_UP, 305f, 305f)
                assertEquals(listOf(true, false), f.interactions)
                assertEquals(0, f.widgetClicks)
            }
        }
    }

    @Test
    fun edgeDragUpdatesMaxWidthOnlyWhenSupported() {
        withFixture { f ->
            // Unsupported: side handle should pass touch through and not resize.
            f.currentMaxWidth = 50
            f.overlay.setTarget(f.widget, supportsMaxWidth = false, minSize = 8f, maxSize = 150f)
            f.send(MotionEvent.ACTION_DOWN, 400f, 300f)
            f.send(MotionEvent.ACTION_MOVE, 500f, 300f)
            f.send(MotionEvent.ACTION_UP, 500f, 300f)
            assertEquals(50, f.currentMaxWidth)
            assertTrue(f.interactions.isEmpty())

            // Supported: right edge at (400, 300). Desktop width = 1000, base = 50% (500px).
            f.overlay.setTarget(f.widget, supportsMaxWidth = true, minSize = 8f, maxSize = 150f)
            f.send(MotionEvent.ACTION_DOWN, 400f, 300f)
            f.send(MotionEvent.ACTION_MOVE, 600f, 300f) // +200px => 70%
            assertEquals(70, f.currentMaxWidth)

            // Clamp to 100%
            f.send(MotionEvent.ACTION_MOVE, 990f, 300f)
            assertEquals(100, f.currentMaxWidth)

            // Drag left past minimum -> clamp to 15%
            f.send(MotionEvent.ACTION_MOVE, 0f, 300f)
            assertEquals(15, f.currentMaxWidth)

            f.send(MotionEvent.ACTION_UP, 0f, 300f)
            assertEquals(listOf(true, false), f.interactions)
        }
    }

    @Test
    fun touchOutsideHandlesPassesThroughToUnderlyingWidget() {
        withFixture { f ->
            f.overlay.setTarget(f.widget, supportsMaxWidth = true, minSize = 8f, maxSize = 150f)

            // Center of widget (300, 300) is far from corners and side handles.
            assertTrue(f.send(MotionEvent.ACTION_DOWN, 300f, 300f))
            assertTrue(f.send(MotionEvent.ACTION_UP, 300f, 300f))
            shadowOf(Looper.getMainLooper()).idle()

            assertEquals(1, f.widgetClicks)
            assertTrue(f.interactions.isEmpty())
        }
    }

    @Test
    fun cancelAndClearTargetMidDragRestoreStartingValues() {
        withFixture { f ->
            // 1. ACTION_CANCEL restores starting size.
            f.currentSize = 48f
            f.overlay.setTarget(f.widget, supportsMaxWidth = true, minSize = 8f, maxSize = 150f)
            f.send(MotionEvent.ACTION_DOWN, 400f, 400f)
            f.send(MotionEvent.ACTION_MOVE, 500f, 500f)
            assertTrue(f.currentSize > 48f)

            f.send(MotionEvent.ACTION_CANCEL, 500f, 500f)
            assertEquals(48f, f.currentSize, 0.01f)
            assertEquals(listOf(true, false), f.interactions)

            // 2. clearTarget() mid-drag restores starting maxWidth and hides overlay.
            f.interactions.clear()
            f.currentMaxWidth = 60
            f.send(MotionEvent.ACTION_DOWN, 400f, 300f)
            f.send(MotionEvent.ACTION_MOVE, 550f, 300f)
            assertTrue(f.currentMaxWidth > 60)

            f.overlay.clearTarget()
            assertEquals(60, f.currentMaxWidth)
            assertEquals(View.GONE, f.overlay.visibility)
            assertEquals(listOf(true, false), f.interactions)
            assertFalse(f.overlay.dispatchTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 400f, 300f, 0)))
        }
    }

    @Test
    fun smartChipContainerUsesParentScrollViewBounds() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val activity = controller.get()
            val root = FrameLayout(activity)
            val desktop = ConstraintLayout(activity)
            root.addView(desktop, FrameLayout.LayoutParams(-1, -1))

            val scrollView = ScrollView(activity).apply { id = R.id.smart_chip_scrollview }
            val chipContainer = ConstraintLayout(activity).apply { id = R.id.smart_chip_container }
            // Give container smaller height than scrollView so bottom-right corner differs.
            scrollView.addView(chipContainer, FrameLayout.LayoutParams(160, 40))

            desktop.addView(scrollView, ConstraintLayout.LayoutParams(160, 160).apply {
                topToTop = ConstraintLayout.LayoutParams.PARENT_ID
                startToStart = ConstraintLayout.LayoutParams.PARENT_ID
                leftMargin = 500
                topMargin = 100
            })

            val overlay = WidgetResizeOverlayView(activity)
            desktop.addView(overlay, ConstraintLayout.LayoutParams(0, 0).apply {
                topToTop = ConstraintLayout.LayoutParams.PARENT_ID
                bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
                startToStart = ConstraintLayout.LayoutParams.PARENT_ID
                endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
            })

            activity.setContentView(root)
            shadowOf(Looper.getMainLooper()).idle()

            var size = 14f
            overlay.sizeProvider = { size }
            overlay.onResizeSize = { _, newSize -> size = newSize }
            overlay.setTarget(chipContainer, supportsMaxWidth = false, minSize = 8f, maxSize = 60f)

            // Bottom-right corner of scrollView is (500 + 160, 100 + 160) = (660, 260),
            // whereas chipContainer bottom is 140. Hitting (660, 260) must grab the corner handle.
            val downTime = SystemClock.uptimeMillis()
            val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, 660f, 260f, 0)
            val move = MotionEvent.obtain(downTime, downTime + 16, MotionEvent.ACTION_MOVE, 740f, 340f, 0)
            val up = MotionEvent.obtain(downTime, downTime + 32, MotionEvent.ACTION_UP, 740f, 340f, 0)
            try {
                root.dispatchTouchEvent(down)
                root.dispatchTouchEvent(move)
                root.dispatchTouchEvent(up)
            } finally {
                down.recycle()
                move.recycle()
                up.recycle()
            }

            assertTrue("Expected size to grow from 14f, got $size", size > 20f)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun toolbarAnchorEmitsOnSelectionHidesDuringDragAndClearsOnDeselect() {
        withFixture { f ->
            val events = mutableListOf<Pair<android.graphics.RectF?, Boolean>>()
            f.overlay.onActionToolbarAnchorChanged = { rect, visible ->
                events.add(rect to visible)
            }

            assertFalse(f.overlay.isTarget(f.widget))
            assertNull(f.overlay.currentBadgeText())

            f.currentSize = 40f
            f.overlay.setTarget(f.widget, supportsMaxWidth = false, minSize = 8f, maxSize = 150f, showHint = true)
            assertTrue(f.overlay.isTarget(f.widget))
            assertNull(f.overlay.currentBadgeText())
            assertEquals(true, events.last().second)
            assertEquals(200f, events.last().first!!.left, 0.01f)
            assertEquals(400f, events.last().first!!.right, 0.01f)

            f.send(MotionEvent.ACTION_DOWN, 400f, 400f)
            assertEquals(false, events.last().second)
            assertNull(events.last().first)

            f.send(MotionEvent.ACTION_MOVE, 500f, 500f)
            assertEquals("80 sp", f.overlay.currentBadgeText())

            f.send(MotionEvent.ACTION_UP, 500f, 500f)
            assertNull(f.overlay.currentBadgeText())
            assertEquals(true, events.last().second)

            f.overlay.setTarget(f.widget, supportsMaxWidth = false, minSize = 8f, maxSize = 150f, showHint = false)
            assertTrue(f.overlay.isTarget(f.widget))
            assertEquals(false, events.last().second)

            f.overlay.clearTarget()
            assertFalse(f.overlay.isTarget(f.widget))
            assertEquals(false, events.last().second)
        }
    }

    @Test
    fun defaultSizeDetentSnapsNearDefaultValue() {
        withFixture { f ->
            f.currentSize = 30f
            f.overlay.defaultSizeProvider = { 40f }
            f.overlay.setTarget(f.widget, supportsMaxWidth = false, minSize = 8f, maxSize = 150f)

            // Center=(300,300), bottom-right=(400,400), startDist=sqrt(2)*100.
            // Target size 40.5f is within 4% of 40f -> ratio = 40.5 / 30 = 1.35 -> (435, 435).
            f.send(MotionEvent.ACTION_DOWN, 400f, 400f)
            f.send(MotionEvent.ACTION_MOVE, 435f, 435f)
            assertEquals(40f, f.currentSize, 0.01f)
            f.send(MotionEvent.ACTION_UP, 435f, 435f)
        }
    }

    @Test
    fun floatingPositionClampsInsideBoundsForOversizedWidgets() {
        val gap = 12f
        val margin = 8f
        val itemW = 220f
        val itemH = 48f
        val containerW = 1000f
        val containerH = 600f

        // Normal widget -> placed above
        val (nx, ny) = WidgetResizeOverlayView.computeFloatingPosition(
            android.graphics.RectF(300f, 200f, 700f, 350f),
            itemW, itemH, containerW, containerH, gap, margin
        )
        assertEquals(390f, nx, 0.01f)
        assertEquals(140f, ny, 0.01f)

        // Near top edge -> flips below
        val (tx, ty) = WidgetResizeOverlayView.computeFloatingPosition(
            android.graphics.RectF(300f, 10f, 700f, 120f),
            itemW, itemH, containerW, containerH, gap, margin
        )
        assertEquals(390f, tx, 0.01f)
        assertEquals(132f, ty, 0.01f)

        // Oversized widget exceeding screen edges -> clamped strictly inside [margin, container - item - margin]
        val (ox, oy) = WidgetResizeOverlayView.computeFloatingPosition(
            android.graphics.RectF(-50f, -20f, 1100f, 650f),
            itemW, itemH, containerW, containerH, gap, margin
        )
        assertTrue(ox in margin..(containerW - itemW - margin))
        assertTrue(oy in margin..(containerH - itemH - margin))
    }

    @Test
    fun sizeLabelFormatterCustomizesCornerDragBadgeText() {
        withFixture { f ->
            f.currentSize = 19f
            f.overlay.sizeLabelFormatter = { _, size -> String.format(java.util.Locale.US, "%.1fx", size / 19f) }
            f.overlay.setTarget(f.widget, supportsMaxWidth = false, minSize = 8f, maxSize = 150f, showHint = true)

            f.send(MotionEvent.ACTION_DOWN, 400f, 400f)
            f.send(MotionEvent.ACTION_MOVE, 500f, 500f) // doubles radial distance -> 38f -> 2.0x
            assertEquals("2.0x", f.overlay.currentBadgeText())
            f.send(MotionEvent.ACTION_UP, 500f, 500f)
        }
    }

    @Test
    fun shortWidgetSideHandleBeatsCornerWhenCloser() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val activity = controller.get()
            val root = FrameLayout(activity)
            val desktop = ConstraintLayout(activity)
            root.addView(desktop, FrameLayout.LayoutParams(-1, -1))

            // 40px-tall widget: (right, centerY) is only 20px (< 24dp hitRadius) from TOP_RIGHT and BOTTOM_RIGHT.
            val widget = View(activity).apply { id = R.id.lastfm_layout }
            desktop.addView(widget, ConstraintLayout.LayoutParams(200, 40).apply {
                topToTop = ConstraintLayout.LayoutParams.PARENT_ID
                startToStart = ConstraintLayout.LayoutParams.PARENT_ID
                leftMargin = 200
                topMargin = 200
            })

            val overlay = WidgetResizeOverlayView(activity)
            desktop.addView(overlay, ConstraintLayout.LayoutParams(0, 0).apply {
                topToTop = ConstraintLayout.LayoutParams.PARENT_ID
                bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
                startToStart = ConstraintLayout.LayoutParams.PARENT_ID
                endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
            })

            activity.setContentView(root)
            shadowOf(Looper.getMainLooper()).idle()

            var size = 19f
            var maxWidth = 50
            overlay.sizeProvider = { size }
            overlay.maxWidthProvider = { maxWidth }
            overlay.isCenteredProvider = { false }
            overlay.onResizeSize = { _, s -> size = s }
            overlay.onResizeMaxWidth = { _, p -> maxWidth = p }
            overlay.setTarget(widget, supportsMaxWidth = true, minSize = 8f, maxSize = 150f)

            val downTime = SystemClock.uptimeMillis()
            val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, 400f, 220f, 0)
            val move = MotionEvent.obtain(downTime, downTime + 16, MotionEvent.ACTION_MOVE, 600f, 220f, 0)
            val up = MotionEvent.obtain(downTime, downTime + 32, MotionEvent.ACTION_UP, 600f, 220f, 0)
            try {
                root.dispatchTouchEvent(down)
                root.dispatchTouchEvent(move)
                root.dispatchTouchEvent(up)
            } finally {
                down.recycle()
                move.recycle()
                up.recycle()
            }

            assertEquals(70, maxWidth)
            assertEquals(19f, size, 0.01f)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private fun withFixture(block: (Fixture) -> Unit) {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val activity = controller.get()
            val root = FrameLayout(activity)
            val desktop = ConstraintLayout(activity)
            root.addView(desktop, FrameLayout.LayoutParams(-1, -1))

            val widget = View(activity).apply { id = R.id.lastfm_layout }
            desktop.addView(widget, ConstraintLayout.LayoutParams(200, 200).apply {
                topToTop = ConstraintLayout.LayoutParams.PARENT_ID
                startToStart = ConstraintLayout.LayoutParams.PARENT_ID
                leftMargin = 200
                topMargin = 200
            })

            val overlay = WidgetResizeOverlayView(activity)
            desktop.addView(overlay, ConstraintLayout.LayoutParams(0, 0).apply {
                topToTop = ConstraintLayout.LayoutParams.PARENT_ID
                bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
                startToStart = ConstraintLayout.LayoutParams.PARENT_ID
                endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
            })

            activity.setContentView(root)
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue("Desktop must be laid out", desktop.width == 1000 && desktop.height == 1000)

            val fixture = Fixture(root, desktop, widget, overlay)
            overlay.sizeProvider = { fixture.currentSize }
            overlay.maxWidthProvider = { fixture.currentMaxWidth }
            overlay.isCenteredProvider = { false }
            overlay.onResizeSize = { _, s -> fixture.currentSize = s }
            overlay.onResizeMaxWidth = { _, p -> fixture.currentMaxWidth = p }
            overlay.onResizeInteraction = { active -> fixture.interactions.add(active) }
            widget.setOnClickListener { fixture.widgetClicks++ }

            block(fixture)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private class Fixture(
        val root: FrameLayout,
        val desktop: ConstraintLayout,
        val widget: View,
        val overlay: WidgetResizeOverlayView
    ) {
        var currentSize = 32f
        var currentMaxWidth = 50
        var widgetClicks = 0
        val interactions = mutableListOf<Boolean>()
        private val downTime = SystemClock.uptimeMillis()
        private var eventTime = downTime

        fun send(action: Int, desktopX: Float, desktopY: Float): Boolean {
            val point = floatArrayOf(desktopX, desktopY)
            desktop.matrix.mapPoints(point)
            val event = MotionEvent.obtain(
                downTime, eventTime, action, point[0] + desktop.left, point[1] + desktop.top, 0
            )
            eventTime += 16
            return try {
                root.dispatchTouchEvent(event)
            } finally {
                event.recycle()
            }
        }
    }
}
