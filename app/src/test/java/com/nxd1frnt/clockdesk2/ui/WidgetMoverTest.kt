package com.nxd1frnt.clockdesk2.ui

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.constraintlayout.widget.ConstraintLayout
import com.nxd1frnt.clockdesk2.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
class WidgetMoverTest {
    @Test fun dragFollowsFingerAtDesktopScalesWithHighlightedWidget() {
        for (scale in listOf(1f, 0.92f, 0.85f, 0.65f)) {
            withFixture { fixture ->
                fixture.desktop.scaleX = scale
                fixture.desktop.scaleY = scale
                fixture.desktop.translationX = 40f
                fixture.desktop.translationY = 30f
                fixture.send(MotionEvent.ACTION_DOWN, 150f, 150f)
                fixture.widget.animate().cancel()
                fixture.widget.scaleX = 1.05f
                fixture.widget.scaleY = 1.05f
                fixture.send(MotionEvent.ACTION_MOVE, 200f, 170f)
                fixture.send(MotionEvent.ACTION_MOVE, 250f, 190f)

                assertEquals("X at scale $scale", 200f, fixture.widget.translationX, 0.01f)
                assertEquals("Y at scale $scale", 140f, fixture.widget.translationY, 0.01f)

                fixture.send(MotionEvent.ACTION_UP, 250f, 190f)
                assertEquals(200f, fixture.prefs.getFloat("time_text_x", -1f), 0.01f)
                assertEquals(140f, fixture.prefs.getFloat("time_text_y", -1f), 0.01f)
                assertEquals(0, fixture.clicks)
            }
        }
    }

    @Test fun oversizedWidgetCanBeDraggedWithoutInvalidBounds() {
        withFixture(oversized = true) { fixture ->
            assertTrue(fixture.widget.width > fixture.desktop.width)
            assertTrue(fixture.widget.height > fixture.desktop.height)
            fixture.send(MotionEvent.ACTION_DOWN, 150f, 150f)
            fixture.send(MotionEvent.ACTION_MOVE, 200f, 200f)
            fixture.send(MotionEvent.ACTION_MOVE, 250f, 250f)
            fixture.send(MotionEvent.ACTION_UP, 250f, 250f)
            assertEquals(0f, fixture.widget.translationX, 0f)
            assertEquals(0f, fixture.widget.translationY, 0f)
        }
    }

    @Test fun cancelledDragRestoresPositionWithoutSavingOrClicking() {
        withFixture { fixture ->
            fixture.send(MotionEvent.ACTION_DOWN, 150f, 150f)
            fixture.send(MotionEvent.ACTION_MOVE, 250f, 250f)
            assertTrue(fixture.widget.translationX > 100f)
            fixture.send(MotionEvent.ACTION_CANCEL, 250f, 250f)
            shadowOf(Looper.getMainLooper()).idle()

            assertEquals(100f, fixture.widget.translationX, 0.01f)
            assertEquals(100f, fixture.widget.translationY, 0.01f)
            assertEquals(100f, fixture.prefs.getFloat("time_text_x", -1f), 0f)
            assertEquals(100f, fixture.prefs.getFloat("time_text_y", -1f), 0f)
            assertEquals(0, fixture.clicks)
            assertEquals(listOf(true, false), fixture.interactions)
        }
    }

    @Test fun cancelledTapDoesNotClickButNextTapStillWorks() {
        withFixture { fixture ->
            fixture.send(MotionEvent.ACTION_DOWN, 150f, 150f)
            fixture.send(MotionEvent.ACTION_CANCEL, 150f, 150f)
            assertEquals(0, fixture.clicks)
            fixture.send(MotionEvent.ACTION_DOWN, 150f, 150f)
            fixture.send(MotionEvent.ACTION_UP, 150f, 150f)
            assertEquals(1, fixture.clicks)
        }
    }

    @Test fun leavingEditModeCancelsUnfinishedDrag() {
        withFixture { fixture ->
            fixture.send(MotionEvent.ACTION_DOWN, 150f, 150f)
            fixture.send(MotionEvent.ACTION_MOVE, 250f, 250f)
            fixture.mover.setEditMode(false)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(100f, fixture.prefs.getFloat("time_text_x", -1f), 0f)
            assertEquals(100f, fixture.widget.translationX, 0.01f)
            assertEquals(listOf(true, false), fixture.interactions)
            assertEquals(0, fixture.clicks)
        }
    }

    @Test fun switchingBetweenWidgetDesksPreservesTextAlignmentAndLayoutAlignment() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val activity = controller.get()
            val desk1Prefs = activity.getSharedPreferences("WidgetPositions_desk1", Context.MODE_PRIVATE)
            desk1Prefs.edit().clear()
                .putBoolean("is_layout_initialized", true)
                .putInt("widget_mover_layout_version", 2)
                .putInt("time_text_internal_gravity", 2) // GRAVITY_END
                .putInt("date_text_internal_gravity", 2) // GRAVITY_END
                .apply()

            val desk2Prefs = activity.getSharedPreferences("WidgetPositions_desk2", Context.MODE_PRIVATE)
            desk2Prefs.edit().clear()
                .putBoolean("is_layout_initialized", true)
                .putInt("widget_mover_layout_version", 2)
                .putInt("time_text_internal_gravity", 0) // GRAVITY_START
                .putInt("date_text_internal_gravity", 1) // GRAVITY_CENTER
                .apply()

            val desktop = ConstraintLayout(activity)
            val timeView = com.nxd1frnt.clockdesk2.ui.view.ClockTextView(activity).apply {
                id = R.id.time_text
                text = "12:34"
            }
            val dateView = com.nxd1frnt.clockdesk2.ui.view.DateTextView(activity).apply {
                id = R.id.date_text
                dateStyle = com.nxd1frnt.clockdesk2.utils.DateStyle.TWO_LINE
                text = "MON\nOCT 18"
            }
            desktop.addView(timeView, ConstraintLayout.LayoutParams(400, 120))
            desktop.addView(dateView, ConstraintLayout.LayoutParams(400, 120))
            activity.setContentView(desktop)
            shadowOf(Looper.getMainLooper()).idle()

            val mover = WidgetMover(activity, listOf(timeView, dateView), desktop, "WidgetPositions_desk1")
            shadowOf(Looper.getMainLooper()).idle()

            assertEquals(View.TEXT_ALIGNMENT_VIEW_END, timeView.textAlignment)
            assertEquals(View.TEXT_ALIGNMENT_VIEW_END, dateView.textAlignment)
            assertTrue(timeView.layout.alignment.name in setOf("ALIGN_OPPOSITE", "ALIGN_RIGHT"))
            assertTrue(dateView.layout.alignment.name in setOf("ALIGN_OPPOSITE", "ALIGN_RIGHT"))

            // Switch to desk 2
            mover.setPositionPreferences("WidgetPositions_desk2")
            dateView.dateStyle = com.nxd1frnt.clockdesk2.utils.DateStyle.TWO_LINE
            dateView.isTwoLineMode = true
            mover.setViews(listOf(timeView, dateView))
            shadowOf(Looper.getMainLooper()).idle()

            assertEquals(View.TEXT_ALIGNMENT_VIEW_START, timeView.textAlignment)
            assertEquals(View.TEXT_ALIGNMENT_CENTER, dateView.textAlignment)
            assertTrue(timeView.layout.alignment.name in setOf("ALIGN_NORMAL", "ALIGN_LEFT"))
            assertEquals(android.text.Layout.Alignment.ALIGN_CENTER, dateView.layout.alignment)

            // Switch back to desk 1
            mover.setPositionPreferences("WidgetPositions_desk1")
            dateView.dateStyle = com.nxd1frnt.clockdesk2.utils.DateStyle.TWO_LINE
            dateView.isTwoLineMode = true
            mover.setViews(listOf(timeView, dateView))
            shadowOf(Looper.getMainLooper()).idle()

            assertEquals(View.TEXT_ALIGNMENT_VIEW_END, timeView.textAlignment)
            assertEquals(View.TEXT_ALIGNMENT_VIEW_END, dateView.textAlignment)
            assertTrue(timeView.layout.alignment.name in setOf("ALIGN_OPPOSITE", "ALIGN_RIGHT"))
            assertTrue(dateView.layout.alignment.name in setOf("ALIGN_OPPOSITE", "ALIGN_RIGHT"))
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test fun deskPreviewCaptureHasTransparentBackground() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val activity = controller.get()
            val container = FrameLayout(activity)
            activity.setContentView(container)
            shadowOf(Looper.getMainLooper()).idle()

            val store = com.nxd1frnt.clockdesk2.desks.ui.DeskPreviewStore(activity)
            val desk = com.nxd1frnt.clockdesk2.desks.DeskItem(
                id = "test_desk_transparent",
                type = com.nxd1frnt.clockdesk2.desks.DeskType.WIDGETS,
                title = "Widgets",
                order = 0
            )
            store.capture(desk.id, container)
            val bmp = store.get(desk)
            assertEquals(android.graphics.Color.TRANSPARENT, bmp.getPixel(0, 0))
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test fun magneticSnapGuidesAlignToScreenCenterAndSiblingsAndClearOnDrop() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val activity = controller.get()
            val prefs = activity.getSharedPreferences("WidgetPositions", Context.MODE_PRIVATE)
            prefs.edit().clear()
                .putBoolean("is_layout_initialized", true)
                .putInt("widget_mover_layout_version", 2)
                .putBoolean("time_text_individual_free_mode", true)
                .putBoolean("time_text_has_user_saved_pos", true)
                .putFloat("time_text_x", 100f)
                .putFloat("time_text_y", 100f)
                .putBoolean("date_text_individual_free_mode", true)
                .putBoolean("date_text_has_user_saved_pos", true)
                .putFloat("date_text_x", 700f)
                .putFloat("date_text_y", 250f)
                .apply()

            val root = FrameLayout(activity)
            val desktop = ConstraintLayout(activity)
            root.addView(desktop, FrameLayout.LayoutParams(-1, -1))
            val timeView = View(activity).apply { id = R.id.time_text }
            val dateView = View(activity).apply { id = R.id.date_text }
            desktop.addView(timeView, ConstraintLayout.LayoutParams(100, 100))
            desktop.addView(dateView, ConstraintLayout.LayoutParams(100, 100))
            activity.setContentView(root)
            shadowOf(Looper.getMainLooper()).idle()

            val mover = WidgetMover(activity, listOf(timeView, dateView), desktop)
            mover.setGridSnapEnabled(true)
            mover.setCollisionCheckEnabled(false)
            mover.setEditMode(true)
            shadowOf(Looper.getMainLooper()).idle()

            var latestGuide = WidgetMover.DragGuideState()
            mover.onDragGuideChanged = { latestGuide = it }

            val fixture = Fixture(root, desktop, timeView, prefs, mover)
            // Drag timeView (starts at 100,100) so centerX is near 500 (450 + 50 = 500) and top is near dateView.top (250).
            fixture.send(MotionEvent.ACTION_DOWN, 150f, 150f)
            fixture.send(MotionEvent.ACTION_MOVE, 496f, 297f) // target ~ (446, 247) -> snaps to (450, 250)

            assertTrue(latestGuide.isDragging)
            assertTrue(latestGuide.showGridDots)
            assertEquals(500f, latestGuide.verticalGuideX!!, 0.01f)
            assertEquals(250f, latestGuide.horizontalGuideY!!, 0.01f)
            assertEquals(450f, timeView.translationX, 0.01f)
            assertEquals(250f, timeView.translationY, 0.01f)

            fixture.send(MotionEvent.ACTION_UP, 496f, 297f)
            assertEquals(WidgetMover.DragGuideState(), latestGuide)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test fun stackModeVerticalDragReordersLiveAndCancelRestoresOrder() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val activity = controller.get()
            val prefs = activity.getSharedPreferences("WidgetPositions", Context.MODE_PRIVATE)
            prefs.edit().clear()
                .putBoolean("is_layout_initialized", true)
                .putInt("widget_mover_layout_version", 2)
                .putBoolean("date_text_individual_free_mode", false)
                .putInt("date_text_order_index", 0)
                .putInt("date_text_align_v", 1)
                .putBoolean("time_text_individual_free_mode", false)
                .putInt("time_text_order_index", 1)
                .putInt("time_text_align_v", 1)
                .apply()

            val root = FrameLayout(activity)
            val desktop = ConstraintLayout(activity)
            root.addView(desktop, FrameLayout.LayoutParams(-1, -1))
            val dateView = View(activity).apply { id = R.id.date_text }
            val timeView = View(activity).apply { id = R.id.time_text }
            desktop.addView(dateView, ConstraintLayout.LayoutParams(200, 80))
            desktop.addView(timeView, ConstraintLayout.LayoutParams(200, 80))
            activity.setContentView(root)
            shadowOf(Looper.getMainLooper()).idle()

            val mover = WidgetMover(activity, listOf(dateView, timeView), desktop)
            mover.setEditMode(true)
            shadowOf(Looper.getMainLooper()).idle()

            val fixture = Fixture(root, desktop, dateView, prefs, mover)
            val startX = dateView.left + dateView.width / 2f
            val startY = dateView.top + dateView.height / 2f
            val belowTimeY = timeView.top + timeView.height + 40f

            // Drag dateView (index 0) below timeView (index 1) -> swaps to (1, 0).
            fixture.send(MotionEvent.ACTION_DOWN, startX, startY)
            fixture.send(MotionEvent.ACTION_MOVE, startX, startY + 20f)
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200))
            fixture.send(MotionEvent.ACTION_MOVE, startX, belowTimeY)
            assertEquals(1, prefs.getInt("date_text_order_index", -1))
            assertEquals(0, prefs.getInt("time_text_order_index", -1))

            // Cancel restores original order (0, 1).
            fixture.send(MotionEvent.ACTION_CANCEL, startX, belowTimeY)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(0, prefs.getInt("date_text_order_index", -1))
            assertEquals(1, prefs.getInt("time_text_order_index", -1))

            // Drag again and drop -> commits swapped order (1, 0).
            fixture.send(MotionEvent.ACTION_DOWN, startX, startY)
            fixture.send(MotionEvent.ACTION_MOVE, startX, startY + 20f)
            shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200))
            fixture.send(MotionEvent.ACTION_MOVE, startX, belowTimeY)
            fixture.send(MotionEvent.ACTION_UP, startX, belowTimeY)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(1, prefs.getInt("date_text_order_index", -1))
            assertEquals(0, prefs.getInt("time_text_order_index", -1))
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test fun freeModeHorizontalAlignmentPreservedAcrossDeskSwitch() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val activity = controller.get()
            val desk1Prefs = activity.getSharedPreferences("WidgetPositions_align_desk1", Context.MODE_PRIVATE)
            desk1Prefs.edit().clear()
                .putBoolean("is_layout_initialized", true)
                .putInt("widget_mover_layout_version", 2)
                .putBoolean("time_text_individual_free_mode", true)
                .putFloat("time_text_x", 0f)
                .putFloat("time_text_y", 50f)
                .apply()
            val desk2Prefs = activity.getSharedPreferences("WidgetPositions_align_desk2", Context.MODE_PRIVATE)
            desk2Prefs.edit().clear()
                .putBoolean("is_layout_initialized", true)
                .putInt("widget_mover_layout_version", 2)
                .putBoolean("time_text_individual_free_mode", true)
                .putFloat("time_text_x", 20f)
                .putFloat("time_text_y", 20f)
                .apply()

            val desktop = ConstraintLayout(activity)
            val widget = View(activity).apply { id = R.id.time_text }
            desktop.addView(widget, ConstraintLayout.LayoutParams(200, 100).apply {
                topToTop = ConstraintLayout.LayoutParams.PARENT_ID
                startToStart = ConstraintLayout.LayoutParams.PARENT_ID
            })
            activity.setContentView(desktop)
            shadowOf(Looper.getMainLooper()).idle()

            val mover = WidgetMover(activity, listOf(widget), desktop, "WidgetPositions_align_desk1")
            shadowOf(Looper.getMainLooper()).idle()

            val expectedCenterX = (desktop.width - widget.width) / 2f
            mover.alignViewHorizontal(widget, mover.ALIGN_H_CENTER)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(expectedCenterX, widget.translationX, 0.5f)

            val expectedRightX = (desktop.width - widget.width).toFloat()
            mover.alignViewHorizontal(widget, mover.ALIGN_H_RIGHT)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(expectedRightX, widget.translationX, 0.5f)

            // Switch to desk 2, then back to desk 1
            mover.setPositionPreferences("WidgetPositions_align_desk2")
            mover.setViews(listOf(widget))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(20f, widget.translationX, 0.5f)

            mover.setPositionPreferences("WidgetPositions_align_desk1")
            mover.setViews(listOf(widget))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(expectedRightX, widget.translationX, 0.5f)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test fun lyricsTemplateTextGravityAndFixedContainerWidth() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val activity = controller.get()
            activity.setTheme(R.style.Theme_ClockDesk)
            val desktop = ConstraintLayout(activity)
            val lyricsRoot = activity.layoutInflater.inflate(R.layout.widget_lyrics_template, desktop, false)
            desktop.addView(lyricsRoot)
            activity.setContentView(desktop)
            shadowOf(Looper.getMainLooper()).idle()

            val mover = WidgetMover(activity, listOf(lyricsRoot), desktop, "WidgetPositions_lyrics_test")
            shadowOf(Looper.getMainLooper()).idle()

            val focusContainer = lyricsRoot.findViewById<View>(R.id.lyrics_focus_container)
            val initialWidth = focusContainer.width
            assertTrue("Focus container width should be fixed > 0", initialWidth > 0)

            val singleText = lyricsRoot.findViewById<android.widget.TextView>(R.id.lyrics_single_text)
            val prevText = lyricsRoot.findViewById<android.widget.TextView>(R.id.lyrics_prev_text)
            val currentText = lyricsRoot.findViewById<android.widget.TextView>(R.id.lyrics_current_text)
            val nextText = lyricsRoot.findViewById<android.widget.TextView>(R.id.lyrics_next_text)
            val plainText = lyricsRoot.findViewById<android.widget.TextView>(R.id.lyrics_plain_text)
            val recyclerView = lyricsRoot.findViewById<View>(R.id.lyrics_recycler_view)

            mover.setTextGravity(lyricsRoot, mover.GRAVITY_START)
            assertEquals(mover.GRAVITY_START, recyclerView.getTag(R.id.lyrics_recycler_view))
            listOf(singleText, prevText, currentText, nextText, plainText).forEach { tv ->
                assertEquals(View.TEXT_ALIGNMENT_VIEW_START, tv.textAlignment)
            }

            mover.setTextGravity(lyricsRoot, mover.GRAVITY_END)
            assertEquals(mover.GRAVITY_END, recyclerView.getTag(R.id.lyrics_recycler_view))
            listOf(singleText, prevText, currentText, nextText, plainText).forEach { tv ->
                assertEquals(View.TEXT_ALIGNMENT_VIEW_END, tv.textAlignment)
            }

            currentText.text = "Hi"
            desktop.measure(
                View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY)
            )
            desktop.layout(0, 0, 1000, 1000)
            val shortLineWidth = focusContainer.width

            currentText.text = "A much longer lyric line that spans across the container"
            desktop.measure(
                View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY)
            )
            desktop.layout(0, 0, 1000, 1000)
            assertEquals(shortLineWidth, focusContainer.width)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test fun freeModeLyricsDeskSwitchDoesNotClampAgainstPreviousDeskHeight() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val activity = controller.get()
            val desk1Prefs = activity.getSharedPreferences("WidgetPositions_lyrics_desk1", Context.MODE_PRIVATE)
            desk1Prefs.edit().clear()
                .putBoolean("is_layout_initialized", true)
                .putInt("widget_mover_layout_version", 2)
                .putBoolean("lyrics_layout_individual_free_mode", true)
                .putBoolean("lyrics_layout_has_user_saved_pos", true)
                .putFloat("lyrics_layout_x", 100f)
                .putFloat("lyrics_layout_y", 200f)
                .apply()

            val desk2Prefs = activity.getSharedPreferences("WidgetPositions_lyrics_desk2", Context.MODE_PRIVATE)
            desk2Prefs.edit().clear()
                .putBoolean("is_layout_initialized", true)
                .putInt("widget_mover_layout_version", 2)
                .putBoolean("lyrics_layout_individual_free_mode", true)
                .putBoolean("lyrics_layout_has_user_saved_pos", true)
                .putFloat("lyrics_layout_x", 100f)
                .putFloat("lyrics_layout_y", 850f)
                .apply()

            val desktop = ConstraintLayout(activity)
            val lyricsView = FrameLayout(activity).apply { id = R.id.lyrics_layout }
            desktop.addView(lyricsView, ConstraintLayout.LayoutParams(300, 220))
            activity.setContentView(desktop)
            shadowOf(Looper.getMainLooper()).idle()

            val mover = WidgetMover(activity, listOf(lyricsView), desktop, "WidgetPositions_lyrics_desk1")
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(200f, lyricsView.translationY, 0.5f)

            // Switch to Desk 2 where lyrics_layout shrinks to 60px tall and sits at y = 850f.
            // Without waiting for layout, the stale 220px height from Desk 1 would clamp y to 780f.
            mover.setPositionPreferences("WidgetPositions_lyrics_desk2")
            lyricsView.layoutParams = ConstraintLayout.LayoutParams(300, 60)
            lyricsView.requestLayout()
            mover.setViews(listOf(lyricsView))
            shadowOf(Looper.getMainLooper()).idle()

            assertEquals(850f, lyricsView.translationY, 0.5f)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test fun attachmentSidesAndAlignmentsPositionCorrectly() {
        withMultiWidgetFixture { activity, desktop, timeView, dateView, _, mover ->
            // timeView is 200x100 at (300, 300), dateView is 100x50
            assertTrue(mover.setAttachment(dateView, timeView, mover.ATTACH_BOTTOM, mover.ATTACH_ALIGN_CENTER, 12f))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(350f, dateView.x, 0.5f) // 300 + (200 - 100)/2
            assertEquals(412f, dateView.y, 0.5f) // 300 + 100 + 12

            assertTrue(mover.setAttachment(dateView, timeView, mover.ATTACH_TOP, mover.ATTACH_ALIGN_START, 10f))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(300f, dateView.x, 0.5f)
            assertEquals(240f, dateView.y, 0.5f) // 300 - 10 - 50

            assertTrue(mover.setAttachment(dateView, timeView, mover.ATTACH_LEFT, mover.ATTACH_ALIGN_END, 8f))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(192f, dateView.x, 0.5f) // 300 - 8 - 100
            assertEquals(350f, dateView.y, 0.5f) // 300 + 100 - 50

            assertTrue(mover.setAttachment(dateView, timeView, mover.ATTACH_RIGHT, mover.ATTACH_ALIGN_START, 16f))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(516f, dateView.x, 0.5f) // 300 + 200 + 16
            assertEquals(300f, dateView.y, 0.5f)
        }
    }

    @Test fun chainedAttachmentAndCyclePrevention() {
        withMultiWidgetFixture { _, _, timeView, dateView, weatherView, mover ->
            assertTrue(mover.setAttachment(dateView, timeView, mover.ATTACH_BOTTOM, mover.ATTACH_ALIGN_START, 10f))
            assertTrue(mover.setAttachment(weatherView, dateView, mover.ATTACH_RIGHT, mover.ATTACH_ALIGN_CENTER, 10f))
            shadowOf(Looper.getMainLooper()).idle()

            assertEquals(300f, dateView.x, 0.5f)
            assertEquals(410f, dateView.y, 0.5f)
            assertEquals(410f, weatherView.x, 0.5f) // dateView(300 + 100) + 10
            assertEquals(410f, weatherView.y, 0.5f) // dateView(410) + (50 - 50)/2

            // Cycle C -> B -> A -> C must be rejected
            assertTrue(mover.wouldCreateCycle(timeView, weatherView))
            assertFalse(mover.setAttachment(timeView, weatherView, mover.ATTACH_BOTTOM, mover.ATTACH_ALIGN_CENTER, 10f))
            assertNull(mover.getAttachment(timeView))
        }
    }

    @Test fun anchorResizeRepositionsAttachedChild() {
        withMultiWidgetFixture { _, _, timeView, dateView, _, mover ->
            assertTrue(mover.setAttachment(dateView, timeView, mover.ATTACH_BOTTOM, mover.ATTACH_ALIGN_CENTER, 12f))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(412f, dateView.y, 0.5f)

            timeView.layoutParams = ConstraintLayout.LayoutParams(240, 160).apply {
                topToTop = ConstraintLayout.LayoutParams.PARENT_ID
                startToStart = ConstraintLayout.LayoutParams.PARENT_ID
            }
            timeView.requestLayout()
            shadowOf(Looper.getMainLooper()).idle()

            assertEquals(370f, dateView.x, 0.5f) // 300 + (240 - 100)/2
            assertEquals(472f, dateView.y, 0.5f) // 300 + 160 + 12
        }
    }

    @Test fun anchorGoneFallsBackAndResnapsWhenVisible() {
        withMultiWidgetFixture { _, _, timeView, dateView, _, mover ->
            assertTrue(mover.setAttachment(dateView, timeView, mover.ATTACH_BOTTOM, mover.ATTACH_ALIGN_START, 12f))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(300f, dateView.x, 0.5f)
            assertEquals(412f, dateView.y, 0.5f)

            // Anchor becomes GONE -> child stays at last known fallback position
            timeView.visibility = View.GONE
            mover.restoreOrderAndPositions()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(300f, dateView.x, 0.5f)
            assertEquals(412f, dateView.y, 0.5f)

            // Move anchor while GONE, then restore VISIBLE -> child re-snaps
            mover.setAttachment(dateView, timeView, mover.ATTACH_BOTTOM, mover.ATTACH_ALIGN_START, 20f)
            timeView.visibility = View.VISIBLE
            mover.restoreOrderAndPositions()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(420f, dateView.y, 0.5f)
        }
    }

    @Test fun removeAnchorDetachesChildrenAtCurrentPosition() {
        withMultiWidgetFixture { _, _, timeView, dateView, _, mover ->
            assertTrue(mover.setAttachment(dateView, timeView, mover.ATTACH_BOTTOM, mover.ATTACH_ALIGN_START, 12f))
            shadowOf(Looper.getMainLooper()).idle()

            mover.removeView(timeView)
            shadowOf(Looper.getMainLooper()).idle()

            assertNull(mover.getAttachment(dateView))
            assertEquals(300f, dateView.x, 0.5f)
            assertEquals(412f, dateView.y, 0.5f)
        }
    }

    @Test fun dragToDockRespectsAutoAttachToggle() {
        withMultiWidgetFixture { _, desktop, timeView, dateView, _, mover ->
            mover.setEditMode(true)
            shadowOf(Looper.getMainLooper()).idle()

            // dateView starts at (100, 100), size 100x50. timeView is 200x100 at (300, 300).
            // Drag dateView close to bottom edge of timeView (around x=350, y=412)
            val downTime = SystemClock.uptimeMillis()
            fun dispatch(action: Int, x: Float, y: Float, offset: Long) {
                val ev = MotionEvent.obtain(downTime, downTime + offset, action, x, y, 0)
                desktop.dispatchTouchEvent(ev)
                ev.recycle()
            }

            mover.setAutoAttachEnabled(false)
            dispatch(MotionEvent.ACTION_DOWN, 150f, 125f, 0)
            dispatch(MotionEvent.ACTION_MOVE, 350f, 435f, 16)
            dispatch(MotionEvent.ACTION_UP, 350f, 435f, 32)
            shadowOf(Looper.getMainLooper()).idle()
            assertNull("Must not auto-attach when disabled", mover.getAttachment(dateView))

            // Now enable auto-attach, move away, and drag near bottom of timeView
            mover.setAutoAttachEnabled(true)
            val startX = dateView.x + 50f
            val startY = dateView.y + 25f
            dispatch(MotionEvent.ACTION_DOWN, startX, startY, 48)
            dispatch(MotionEvent.ACTION_MOVE, startX, startY + 60f, 64)
            dispatch(MotionEvent.ACTION_MOVE, 350f, 437f, 80)
            dispatch(MotionEvent.ACTION_UP, 350f, 437f, 96)
            shadowOf(Looper.getMainLooper()).idle()

            val attachment = mover.getAttachment(dateView)
            assertNotNull("Must auto-attach when enabled", attachment)
            assertEquals("time_text", attachment?.targetIdName)
            assertEquals(mover.ATTACH_BOTTOM, attachment?.side)
        }
    }

    @Test fun draggingAnchorMovesChildrenLiveAndDraggingChildDetaches() {
        withMultiWidgetFixture { _, desktop, timeView, dateView, _, mover ->
            assertTrue(mover.setAttachment(dateView, timeView, mover.ATTACH_BOTTOM, mover.ATTACH_ALIGN_START, 10f))
            mover.setEditMode(true)
            shadowOf(Looper.getMainLooper()).idle()

            val downTime = SystemClock.uptimeMillis()
            fun dispatch(action: Int, x: Float, y: Float, offset: Long) {
                val ev = MotionEvent.obtain(downTime, downTime + offset, action, x, y, 0)
                desktop.dispatchTouchEvent(ev)
                ev.recycle()
            }

            // Drag anchor timeView by (+50, +50)
            dispatch(MotionEvent.ACTION_DOWN, 350f, 350f, 0)
            dispatch(MotionEvent.ACTION_MOVE, 400f, 400f, 16)
            assertEquals(350f, timeView.x, 0.5f)
            assertEquals(350f, dateView.x, 0.5f)
            assertEquals(460f, dateView.y, 0.5f)
            dispatch(MotionEvent.ACTION_UP, 400f, 400f, 32)
            shadowOf(Looper.getMainLooper()).idle()
            assertNotNull(mover.getAttachment(dateView))

            // Drag attached child dateView far away -> detaches on drop
            dispatch(MotionEvent.ACTION_DOWN, 380f, 480f, 48)
            dispatch(MotionEvent.ACTION_MOVE, 100f, 100f, 64)
            dispatch(MotionEvent.ACTION_UP, 100f, 100f, 80)
            shadowOf(Looper.getMainLooper()).idle()
            assertNull(mover.getAttachment(dateView))
        }
    }

    @Test fun collisionCheckSkipsAttachedPairAtZeroGapAndClampsToScreen() {
        withMultiWidgetFixture { _, _, timeView, dateView, _, mover ->
            mover.setCollisionCheckEnabled(true)
            assertTrue(mover.setAttachment(dateView, timeView, mover.ATTACH_BOTTOM, mover.ATTACH_ALIGN_START, 0f))
            shadowOf(Looper.getMainLooper()).idle()

            // Verify 0dp gap does not falsely collide when anchor is moved slightly
            mover.setEditMode(true)
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(400f, dateView.y, 0.5f)

            // Attach to right of timeView at 900x1000 -> clamped to desktop width (1000 - 100 = 900)
            val prefs = timeView.context.getSharedPreferences("WidgetPositions_attach", Context.MODE_PRIVATE)
            prefs.edit().putFloat("time_text_x", 800f).putFloat("time_text_y", 300f).apply()
            assertTrue(mover.setAttachment(dateView, timeView, mover.ATTACH_RIGHT, mover.ATTACH_ALIGN_START, 20f))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(900f, dateView.x, 0.5f)
        }
    }

    @Test fun childResizeUpdatesOwnAttachedPosition() {
        withMultiWidgetFixture { _, _, timeView, dateView, _, mover ->
            // timeView is 200x100 at (300, 300), dateView is 100x50
            assertTrue(mover.setAttachment(dateView, timeView, mover.ATTACH_BOTTOM, mover.ATTACH_ALIGN_CENTER, 12f))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(350f, dateView.x, 0.5f)
            assertEquals(412f, dateView.y, 0.5f)

            // Resize attached child itself -> should re-center horizontally on anchor
            dateView.layoutParams = ConstraintLayout.LayoutParams(160, 80).apply {
                topToTop = ConstraintLayout.LayoutParams.PARENT_ID
                startToStart = ConstraintLayout.LayoutParams.PARENT_ID
            }
            dateView.requestLayout()
            shadowOf(Looper.getMainLooper()).idle()

            assertEquals(320f, dateView.x, 0.5f) // 300 + (200 - 160)/2
            assertEquals(412f, dateView.y, 0.5f)
        }
    }

    @Test fun animatedBoundsChangeWithoutLayoutChangeUpdatesAttachedChildViaPreDraw() {
        withMultiWidgetFixture { _, desktop, timeView, dateView, _, mover ->
            assertTrue(mover.setAttachment(dateView, timeView, mover.ATTACH_BOTTOM, mover.ATTACH_ALIGN_CENTER, 12f))
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(350f, dateView.x, 0.5f)
            assertEquals(412f, dateView.y, 0.5f)

            // Simulate ChangeBounds updating left/top/right/bottom directly without firing OnLayoutChangeListener
            timeView.right = timeView.left + 260
            timeView.bottom = timeView.top + 140
            desktop.viewTreeObserver.dispatchOnPreDraw()

            assertEquals(380f, dateView.x, 0.5f) // 300 + (260 - 100)/2
            assertEquals(452f, dateView.y, 0.5f) // 300 + 140 + 12
        }
    }

    private fun withMultiWidgetFixture(
        block: (Activity, ConstraintLayout, View, View, View, WidgetMover) -> Unit
    ) {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val activity = controller.get()
            val prefs = activity.getSharedPreferences("WidgetPositions_attach", Context.MODE_PRIVATE)
            prefs.edit().clear()
                .putBoolean("is_layout_initialized", true)
                .putInt("widget_mover_layout_version", 2)
                .putBoolean("time_text_individual_free_mode", true)
                .putBoolean("time_text_has_user_saved_pos", true)
                .putFloat("time_text_x", 300f)
                .putFloat("time_text_y", 300f)
                .putBoolean("date_text_individual_free_mode", true)
                .putBoolean("date_text_has_user_saved_pos", true)
                .putFloat("date_text_x", 100f)
                .putFloat("date_text_y", 100f)
                .putBoolean("weather_layout_individual_free_mode", true)
                .putBoolean("weather_layout_has_user_saved_pos", true)
                .putFloat("weather_layout_x", 100f)
                .putFloat("weather_layout_y", 600f)
                .apply()

            val root = FrameLayout(activity)
            val desktop = ConstraintLayout(activity)
            root.addView(desktop, FrameLayout.LayoutParams(-1, -1))

            val timeView = View(activity).apply { id = R.id.time_text }
            val dateView = View(activity).apply { id = R.id.date_text }
            val weatherView = View(activity).apply { id = R.id.weather_layout }

            desktop.addView(timeView, ConstraintLayout.LayoutParams(200, 100).apply {
                topToTop = ConstraintLayout.LayoutParams.PARENT_ID
                startToStart = ConstraintLayout.LayoutParams.PARENT_ID
            })
            desktop.addView(dateView, ConstraintLayout.LayoutParams(100, 50).apply {
                topToTop = ConstraintLayout.LayoutParams.PARENT_ID
                startToStart = ConstraintLayout.LayoutParams.PARENT_ID
            })
            desktop.addView(weatherView, ConstraintLayout.LayoutParams(100, 50).apply {
                topToTop = ConstraintLayout.LayoutParams.PARENT_ID
                startToStart = ConstraintLayout.LayoutParams.PARENT_ID
            })

            activity.setContentView(root)
            shadowOf(Looper.getMainLooper()).idle()

            val mover = WidgetMover(
                activity,
                listOf(timeView, dateView, weatherView),
                desktop,
                positionPreferencesName = "WidgetPositions_attach"
            )
            mover.setGridSnapEnabled(false)
            mover.setCollisionCheckEnabled(false)
            shadowOf(Looper.getMainLooper()).idle()

            block(activity, desktop, timeView, dateView, weatherView, mover)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private fun withFixture(oversized: Boolean = false, block: (Fixture) -> Unit) {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        try {
            val activity = controller.get()
            val prefs = activity.getSharedPreferences("WidgetPositions", Context.MODE_PRIVATE)
            prefs.edit().clear()
                .putBoolean("is_layout_initialized", true)
                .putInt("widget_mover_layout_version", 2)
                .putBoolean("time_text_individual_free_mode", true)
                .putBoolean("time_text_has_user_saved_pos", true)
                .putFloat("time_text_x", 100f)
                .putFloat("time_text_y", 100f)
                .apply()
            val root = FrameLayout(activity)
            val desktop = ConstraintLayout(activity)
            root.addView(desktop, FrameLayout.LayoutParams(-1, -1))
            val widget = View(activity).apply { id = R.id.time_text }
            val size = if (oversized) 2000 else 100
            desktop.addView(widget, ConstraintLayout.LayoutParams(size, size).apply {
                topToTop = ConstraintLayout.LayoutParams.PARENT_ID
                startToStart = ConstraintLayout.LayoutParams.PARENT_ID
            })
            activity.setContentView(root)
            shadowOf(Looper.getMainLooper()).idle()
            assertTrue("Desktop must be laid out", desktop.width > 0 && desktop.height > 0)
            val mover = WidgetMover(activity, listOf(widget), desktop)
            mover.setGridSnapEnabled(false)
            mover.setCollisionCheckEnabled(false)
            mover.setEditMode(true)
            shadowOf(Looper.getMainLooper()).idle()
            val fixture = Fixture(root, desktop, widget, prefs, mover)
            widget.setOnClickListener { fixture.clicks++ }
            mover.setOnInteractionListener { fixture.interactions.add(it) }
            block(fixture)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private class Fixture(
        val root: FrameLayout,
        val desktop: ConstraintLayout,
        val widget: View,
        val prefs: SharedPreferences,
        val mover: WidgetMover
    ) {
        var clicks = 0
        val interactions = mutableListOf<Boolean>()
        private val downTime = SystemClock.uptimeMillis()
        private var eventTime = downTime

        fun send(action: Int, desktopX: Float, desktopY: Float) {
            val point = floatArrayOf(desktopX, desktopY)
            desktop.matrix.mapPoints(point)
            val event = MotionEvent.obtain(
                downTime, eventTime, action, point[0] + desktop.left, point[1] + desktop.top, 0
            )
            eventTime += 16
            try {
                assertTrue("Touch event must be handled", root.dispatchTouchEvent(event))
            } finally {
                event.recycle()
            }
        }
    }
}
