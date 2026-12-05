package com.nxd1frnt.clockdesk2.ui.view

import android.animation.ValueAnimator
import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.provider.Settings
import android.view.View
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.utils.ClockDigitAnimation
import org.junit.Assert.*
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.android.controller.ActivityController
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowSystemClock
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.util.ReflectionHelpers
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class ClockTextViewTest {
    private lateinit var activity: ActivityController<Activity>
    private lateinit var view: ClockTextView

    @Before fun setup() {
        val context = RuntimeEnvironment.getApplication()
        context.setTheme(R.style.Theme_ClockDesk)
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        view = ClockTextView(context).apply {
            textSize = 40f
            text = "12:34"
            digitAnimationsEnabled = true
        }
        activity = Robolectric.buildActivity(Activity::class.java).setup().visible()
        activity.get().setContentView(view)
    }

    @After fun cleanup() {
        activity.pause().stop().destroy()
    }

    private fun draw() {
        val width = View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY)
        val height = View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY)
        view.measure(width, height)
        view.layout(0, 0, 400, 100)
        val bitmap = Bitmap.createBitmap(400, 100, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        bitmap.recycle()
    }

    private fun animator(): ValueAnimator? = ReflectionHelpers.getField(view, "digitAnimator")

    @Test fun delayedFirstFrameDoesNotConsumeAnyEffect() {
        for (effect in ClockDigitAnimation.entries) {
            view.digitAnimationsEnabled = false
            view.text = "12:34"
            view.digitAnimation = effect
            view.digitAnimationsEnabled = true
            view.text = "12:35"
            // Even an update before the first layout must be animated when it is shown.
            ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
            assertNull(animator())
            draw()
            assertNotNull("Missing animation for $effect", animator())
            assertEquals(0f, ReflectionHelpers.getField<Float>(view, "digitProgress"), 0.001f)
            view.digitAnimationsEnabled = false
        }
    }

    @Test fun repeatedIdenticalUpdatesKeepTheRunningAnimation() {
        draw()
        view.text = "12:35"
        draw()
        val running = animator()
        assertNotNull(running)
        view.text = "12:35"
        draw()
        assertSame(running, animator())
    }

    @Test fun disablingAnimationsBeforeFirstFrameCancelsPendingTransition() {
        view.text = "12:35"
        view.digitAnimationsEnabled = false
        draw()
        assertNull(animator())
        assertNull(ReflectionHelpers.getField<String?>(view, "outgoingText"))
    }

    @Test fun numberOverlapModeMeasuresAndDrawsWithoutDigitAnimation() {
        view.isNumberOverlapMode = true
        view.text = "09\n30"
        val wrapW = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        val wrapH = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        view.measure(wrapW, wrapH)
        assertTrue(view.measuredWidth > 40)
        assertTrue(view.measuredHeight > 40)

        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val bitmap = Bitmap.createBitmap(view.measuredWidth, view.measuredHeight, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        bitmap.recycle()
        assertNull(animator())
    }

    @Test fun inflateModeMeasuresAndDrawsWithoutDigitAnimation() {
        view.isInflateMode = true
        view.text = "09\n30"
        val wrapW = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        val wrapH = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        view.measure(wrapW, wrapH)
        assertTrue(view.measuredWidth > 40)
        assertTrue(view.measuredHeight > 40)

        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val bitmap = Bitmap.createBitmap(view.measuredWidth, view.measuredHeight, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        bitmap.recycle()
        assertNull(animator())
    }

    @Test fun singleLineOverlapAndInflateMeasureWiderThanTall() {
        val wrapW = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        val wrapH = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)

        view.isSingleLineGridMode = true
        view.isNumberOverlapMode = true
        view.text = "09\n30"
        view.measure(wrapW, wrapH)
        assertTrue(view.measuredWidth > view.measuredHeight * 2)
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val overlapBitmap = Bitmap.createBitmap(view.measuredWidth, view.measuredHeight, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(overlapBitmap))
        overlapBitmap.recycle()

        view.isNumberOverlapMode = false
        view.isInflateMode = true
        view.measure(wrapW, wrapH)
        assertTrue(view.measuredWidth > view.measuredHeight * 2)
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val inflateBitmap = Bitmap.createBitmap(view.measuredWidth, view.measuredHeight, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(inflateBitmap))
        inflateBitmap.recycle()
    }

    @Test fun drawingAtLowViewAlphaDoesNotBakeLowAlphaIntoPaint() {
        view.isNumberOverlapMode = true
        view.setTextColor(android.graphics.Color.WHITE)
        view.text = "09\n30"
        view.alpha = 0.01f
        draw()
        val numberPaint = ReflectionHelpers.getField<android.graphics.Paint>(view, "numberPaint")
        assertEquals(255, android.graphics.Color.alpha(numberPaint.color))
    }

    @Test
    @Config(sdk = [23], application = Application::class)
    fun customClockModesDrawSafelyOnApi23() {
        val wrapW = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        val wrapH = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        view.customFontVariationSettings = null
        view.text = "09\n30"

        val cases = listOf(
            Triple(true, false, false), // Number Overlap 2-line grid
            Triple(true, false, true),  // Number Overlap single-line grid
            Triple(false, true, false), // Inflate 2-line grid
            Triple(false, true, true),  // Inflate single-line grid
            Triple(false, false, false) // Analog mode
        )

        for ((overlap, inflate, singleLineGrid) in cases) {
            view.isNumberOverlapMode = overlap
            view.isInflateMode = inflate
            view.isAnalogMode = !overlap && !inflate
            view.isSingleLineGridMode = singleLineGrid
            view.customFontVariationSettings = null

            view.measure(wrapW, wrapH)
            assertTrue(view.measuredWidth > 0)
            assertTrue(view.measuredHeight > 0)
            view.layout(0, 0, view.measuredWidth, view.measuredHeight)
            val bitmap = Bitmap.createBitmap(view.measuredWidth, view.measuredHeight, Bitmap.Config.ARGB_8888)
            try {
                view.draw(Canvas(bitmap))
            } finally {
                bitmap.recycle()
            }
        }
    }
}
